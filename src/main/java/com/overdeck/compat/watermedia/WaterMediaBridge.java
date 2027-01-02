package com.overdeck.compat.watermedia;

import com.overdeck.core.client.audio.RadioStreamChannel;
import com.overdeck.core.client.audio.YoutubeMusicPlayer;
import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.DirectStreamResolver;
import com.overdeck.core.media.YoutubeUrlValidator;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.watermedia.api.platform.PlatformAPI;
import org.watermedia.api.player.MRL;
import org.watermedia.api.player.MediaPlayer;
import org.watermedia.api.player.PlayerAPI;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Optional client-side bridge to WATERMeDIA 3.0.4 Multimedia API.
 * Only {@code com.overdeck.compat.watermedia.*} imports {@code org.watermedia.*},
 * preventing {@link NoClassDefFoundError} when WATERMeDIA is not installed.
 *
 * <p>Supports multiple independent {@link Channel} instances (e.g., table radio + standalone radios),
 * each with its own 3-stage playback fallback state machine, instant cancellation on new request/stop,
 * and shared off-thread asynchronous player release to avoid {@code wm_err:1020} and Render-thread stalls.
 */
public final class WaterMediaBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");
    private static final int MAX_ATTEMPTS = 3;

    private static final AtomicBoolean PLATFORM_REGISTER_ATTEMPTED = new AtomicBoolean(false);
    private static volatile boolean audioPlatformRegistered = false;
    private static volatile boolean jsEngineFailed = false;
    private static final Set<String> FAILED_MRL_URLS = ConcurrentHashMap.newKeySet();

    private static final ExecutorService CLEANUP_EXECUTOR =
            Executors.newFixedThreadPool(2, daemonFactory("overdeck-audio-cleanup"));
    private static final ExecutorService NETWORK_EXECUTOR =
            Executors.newFixedThreadPool(2, daemonFactory("overdeck-audio-net"));

    private static final Channel DEFAULT_CHANNEL = new Channel();

    @FunctionalInterface
    public interface StatusCallback extends RadioStreamChannel.StatusCallback {
    }

    private WaterMediaBridge() {
    }

    public static Channel createChannel() {
        return new Channel();
    }

    private static ThreadFactory daemonFactory(String prefix) {
        AtomicInteger idx = new AtomicInteger(0);
        return r -> {
            Thread t = new Thread(r, prefix + "-" + idx.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }

    private static void ensureAudioPlatformRegistered() {
        if (PLATFORM_REGISTER_ATTEMPTED.compareAndSet(false, true)) {
            try {
                PlatformAPI.register(new OverdeckAudioPlatform());
                audioPlatformRegistered = true;
                LOGGER.info("Registered scoped OverdeckAudioPlatform for WATERMeDIA audio");
            } catch (Throwable t) {
                audioPlatformRegistered = false;
                LOGGER.warn("Could not register OverdeckAudioPlatform: {}", t.toString());
            }
        }
    }

    // ---- Static delegates to DEFAULT_CHANNEL (backwards-compatible for TableMusicManager) ----

    public static void load(String url,
                            boolean startPaused,
                            long startPositionMs,
                            float initialVolume,
                            RadioStreamChannel.StatusCallback callback,
                            @Nullable Runnable onFatalFallback) {
        DEFAULT_CHANNEL.load(url, startPaused, startPositionMs, initialVolume, callback, onFatalFallback);
    }

    public static boolean seek(long targetPositionMs) {
        return DEFAULT_CHANNEL.seek(targetPositionMs);
    }

    public static void applyControl(boolean paused, long targetPositionMs, boolean isSeek) {
        DEFAULT_CHANNEL.applyControl(paused, targetPositionMs, isSeek);
    }

    public static void pauseLocal() {
        DEFAULT_CHANNEL.pauseLocal();
    }

    public static void setVolume(float volume) {
        DEFAULT_CHANNEL.setVolume(volume);
    }

    public static long getTimeMs() {
        return DEFAULT_CHANNEL.getTimeMs();
    }

    public static long getDurationMs() {
        return DEFAULT_CHANNEL.getDurationMs();
    }

    public static boolean canSeek() {
        return DEFAULT_CHANNEL.canSeek();
    }

    public static boolean isLive() {
        return DEFAULT_CHANNEL.isLive();
    }

    public static boolean isAlive() {
        return DEFAULT_CHANNEL.isAlive();
    }

    public static void stop() {
        DEFAULT_CHANNEL.stop();
    }

    // ---- Independent multi-channel player instance ----

    public static final class Channel implements RadioStreamChannel {
        private final AtomicLong requestIdCounter = new AtomicLong(0L);
        @Nullable
        private volatile MediaPlayer activePlayer;
        private volatile boolean fetchingMrl = false;
        private volatile boolean desiredPaused = false;
        private volatile long desiredStartPositionMs = 0L;
        private volatile float targetVolume = 0.10F;
        private volatile String lastKnownTitle = "";

        public Channel() {
        }

        @Override
        public synchronized void load(String url,
                                      boolean startPaused,
                                      long startPositionMs,
                                      float initialVolume,
                                      RadioStreamChannel.StatusCallback callback,
                                      @Nullable Runnable onFatalFallback) {
            stop();
            ensureAudioPlatformRegistered();
            long requestId = requestIdCounter.incrementAndGet();
            targetVolume = Mth.clamp(initialVolume, 0.0F, 1.0F);
            desiredPaused = startPaused;
            desiredStartPositionMs = Math.max(0L, startPositionMs);
            lastKnownTitle = url;
            fetchingMrl = true;

            startAttempt(requestId, 1, url, callback, onFatalFallback);
        }

        private void startAttempt(long requestId,
                                  int attempt,
                                  String originalUrl,
                                  RadioStreamChannel.StatusCallback callback,
                                  @Nullable Runnable onFatalFallback) {
            if (requestIdCounter.get() != requestId) {
                return;
            }
            fetchingMrl = true;
            YoutubeMusicPlayer.Status pendingStatus = (attempt <= 1)
                    ? YoutubeMusicPlayer.Status.LOADING
                    : YoutubeMusicPlayer.Status.RETRYING;
            notifyStatus(requestId, callback, pendingStatus, attempt, lastKnownTitle,
                    AudioErrorClassifier.ErrorKind.NONE, "");

            if (attempt == 1) {
                boolean isYt = YoutubeUrlValidator.isYouTubeUrl(originalUrl);
                String mrlUrl = (isYt && audioPlatformRegistered)
                        ? OverdeckAudioPlatform.appendOverdeckAudioParam(originalUrl)
                        : originalUrl;
                fetchMrlAndPlay(requestId, 1, originalUrl, mrlUrl, callback, onFatalFallback);
                return;
            }

            if (attempt == 2) {
                try {
                    boolean isYt = YoutubeUrlValidator.isYouTubeUrl(originalUrl);
                    String mrlUrl = audioPlatformRegistered
                            ? OverdeckAudioPlatform.registerAltRoute(originalUrl, isYt)
                            : originalUrl;
                    fetchMrlAndPlay(requestId, 2, originalUrl, mrlUrl, callback, onFatalFallback);
                } catch (Throwable t) {
                    handleAttemptFailure(requestId, 2, originalUrl, t, safeMessage(t), 0, false, callback, onFatalFallback);
                }
                return;
            }

            // Attempt 3: Native WATERMeDIA platform for YouTube URLs; DirectStreamResolver for non-YouTube URLs
            if (YoutubeUrlValidator.isYouTubeUrl(originalUrl)) {
                fetchMrlAndPlay(requestId, 3, originalUrl, originalUrl, callback, onFatalFallback);
                return;
            }

            NETWORK_EXECUTOR.execute(() -> {
                if (requestIdCounter.get() != requestId) {
                    return;
                }
                DirectStreamResolver.ResolutionResult res = DirectStreamResolver.resolve(
                        originalUrl,
                        com.overdeck.core.client.OverdeckClientConfig.isAllowLocalNetworkRadioStreams());
                if (requestIdCounter.get() != requestId) {
                    return;
                }
                if (!res.success() || res.finalUri() == null) {
                    handleAttemptFailure(
                            requestId, 3, originalUrl, null, res.errorDetail(), res.httpStatus(), true,
                            callback, onFatalFallback);
                    return;
                }
                try {
                    String directUrl = audioPlatformRegistered
                            ? OverdeckAudioPlatform.registerDirectRoute(res.finalUri(), originalUrl)
                            : res.finalUri().toString();
                    scheduleOnClient(() -> fetchMrlAndPlay(requestId, 3, originalUrl, directUrl, callback, onFatalFallback));
                } catch (Throwable t) {
                    handleAttemptFailure(requestId, 3, originalUrl, t, safeMessage(t), res.httpStatus(), true,
                            callback, onFatalFallback);
                }
            });
        }

        private void fetchMrlAndPlay(long requestId,
                                     int attempt,
                                     String originalUrl,
                                     String mrlUrl,
                                     RadioStreamChannel.StatusCallback callback,
                                     @Nullable Runnable onFatalFallback) {
            if (requestIdCounter.get() != requestId) {
                return;
            }
            AtomicBoolean attemptFinished = new AtomicBoolean(false);
            try {
                MRL mrl = PlayerAPI.mrl(mrlUrl);
                if (mrl == null) {
                    throw new IllegalStateException("WATERMeDIA returned null MRL");
                }
                MRL.Status mrlStatus = mrl.status();
                boolean forceReload = FAILED_MRL_URLS.remove(mrlUrl);
                if (forceReload || mrlStatus == MRL.Status.EXPIRED || mrlStatus == MRL.Status.ERROR || mrlStatus == MRL.Status.FORGOTTEN) {
                    mrl = mrl.reload();
                    if (mrl == null) {
                        throw new IllegalStateException("WATERMeDIA failed to reload MRL");
                    }
                }
                AtomicBoolean mrlHandled = new AtomicBoolean(false);
                mrl.subscribe(resolved -> {
                    if (!mrlHandled.compareAndSet(false, true)) {
                        return;
                    }
                    scheduleOnClient(() -> finishLoadAfterMrl(
                            requestId, attempt, originalUrl, mrlUrl, resolved, attemptFinished, callback, onFatalFallback));
                });
            } catch (Throwable t) {
                if (attemptFinished.compareAndSet(false, true)) {
                    handleAttemptFailure(requestId, attempt, originalUrl, t, safeMessage(t), 0,
                            isNonRetryable(t, null), callback, onFatalFallback);
                }
            }
        }

        private synchronized void finishLoadAfterMrl(long requestId,
                                                     int attempt,
                                                     String originalUrl,
                                                     String mrlUrl,
                                                     @Nullable MRL resolved,
                                                     AtomicBoolean attemptFinished,
                                                     RadioStreamChannel.StatusCallback callback,
                                                     @Nullable Runnable onFatalFallback) {
            if (requestIdCounter.get() != requestId) {
                return;
            }
            fetchingMrl = false;

            try {
                if (resolved == null || !resolved.status().loaded() || resolved.sourceCount() <= 0 || resolved.source(0) == null) {
                    Throwable ex = resolved != null ? resolved.exception() : null;
                    MRL.Status mrlStatus = resolved != null ? resolved.status() : null;
                    String msg = (ex != null && ex.getMessage() != null)
                            ? ex.getMessage()
                            : (mrlStatus != null ? "MRL status: " + mrlStatus.name() : "MRL resolution failed");
                    if (attemptFinished.compareAndSet(false, true)) {
                        handleAttemptFailure(requestId, attempt, originalUrl, ex, msg, 0,
                                isNonRetryable(ex, mrlStatus), callback, onFatalFallback);
                    }
                    return;
                }

                boolean preferAl = (attempt >= 2 && jsEngineFailed);
                MediaPlayer player = PlayerAPI.player(
                        resolved,
                        PlayerAPI::headlessEngine,
                        () -> {
                            if (preferAl) {
                                return PlayerAPI.alEngine(false);
                            }
                            try {
                                return PlayerAPI.jsEngine();
                            } catch (Throwable t) {
                                jsEngineFailed = true;
                                LOGGER.warn("WATERMeDIA JSEngine unavailable, falling back to ALEngine: {}", safeMessage(t));
                                return PlayerAPI.alEngine(false);
                            }
                        }
                );
                if (player == null) {
                    String msg = "WATERMeDIA returned null MediaPlayer (status " + resolved.status().name() + ")";
                    if (attemptFinished.compareAndSet(false, true)) {
                        handleAttemptFailure(requestId, attempt, originalUrl, null, msg, 0, false, callback, onFatalFallback);
                    }
                    return;
                }

                boolean startPausedNow = desiredPaused;
                long startPosNow = desiredStartPositionMs;
                int volPercent = Math.round(targetVolume * 100.0F);

                MediaPlayer old = activePlayer;
                activePlayer = player;
                if (old != null && old != player) {
                    releasePlayerAsync(old);
                }

                player.volume(volPercent);
                player.mute(volPercent <= 0 || startPausedNow);

                AtomicBoolean initialSyncDone = new AtomicBoolean(false);
                AtomicBoolean playbackStarted = new AtomicBoolean(false);

                player.onStatus((mp, prev, next) -> {
                    if (requestIdCounter.get() != requestId || activePlayer != mp) {
                        return;
                    }
                    switch (next) {
                        case WAITING, LOADING, BUFFERING -> {
                            YoutubeMusicPlayer.Status st = (attempt <= 1)
                                    ? YoutubeMusicPlayer.Status.LOADING
                                    : YoutubeMusicPlayer.Status.RETRYING;
                            notifyStatus(requestId, callback, st, attempt, lastKnownTitle,
                                    AudioErrorClassifier.ErrorKind.NONE, "");
                        }
                        case PLAYING -> {
                            playbackStarted.set(true);
                            FAILED_MRL_URLS.remove(mrlUrl);
                            String title = readTitle(mp, originalUrl);
                            lastKnownTitle = title;
                            notifyStatus(requestId, callback, YoutubeMusicPlayer.Status.PLAYING, attempt, title,
                                    AudioErrorClassifier.ErrorKind.NONE, "");
                            if (initialSyncDone.compareAndSet(false, true)) {
                                scheduleOnClient(() -> {
                                    if (requestIdCounter.get() != requestId || activePlayer != mp) return;
                                    try {
                                        mp.repeat(true);
                                        boolean pauseTarget = desiredPaused;
                                        long seekTarget = desiredStartPositionMs;
                                        int v = Math.round(targetVolume * 100.0F);
                                        mp.volume(v);
                                        mp.mute(v <= 0 || pauseTarget);
                                        long duration = mp.duration();
                                        if (seekTarget > 1500L && mp.canSeek() && duration > 0L) {
                                            mp.seek(seekTarget % duration);
                                        }
                                        if (pauseTarget) {
                                            mp.pause(true);
                                        }
                                        LOGGER.info("WATERMeDIA started '{}' (attempt {}/{}, title='{}', duration={}ms)",
                                                originalUrl, attempt, MAX_ATTEMPTS, title, duration);
                                    } catch (Throwable ignored) {
                                    }
                                });
                            }
                        }
                        case PAUSED -> {
                            playbackStarted.set(true);
                            String title = readTitle(mp, originalUrl);
                            lastKnownTitle = title;
                            notifyStatus(requestId, callback, YoutubeMusicPlayer.Status.PAUSED, attempt, title,
                                    AudioErrorClassifier.ErrorKind.NONE, "");
                            if (initialSyncDone.compareAndSet(false, true)) {
                                scheduleOnClient(() -> {
                                    if (requestIdCounter.get() != requestId || activePlayer != mp) return;
                                    try {
                                        mp.repeat(true);
                                        long seekTarget = desiredStartPositionMs;
                                        if (seekTarget > 1500L) {
                                            long duration = mp.duration();
                                            if (mp.canSeek() && duration > 0L) {
                                                mp.seek(seekTarget % duration);
                                            }
                                        }
                                        if (!desiredPaused) {
                                            int v = Math.round(targetVolume * 100.0F);
                                            mp.volume(v);
                                            mp.mute(v <= 0);
                                            mp.pause(false);
                                        }
                                    } catch (Throwable ignored) {
                                    }
                                });
                            }
                        }
                        case ENDED -> scheduleOnClient(() -> {
                            if (requestIdCounter.get() != requestId || activePlayer != mp) return;
                            try {
                                if (mp.canSeek()) {
                                    mp.seek(0L);
                                }
                                mp.resume();
                            } catch (Throwable ignored) {
                            }
                        });
                        case ERROR -> {
                            if (FAILED_MRL_URLS.size() > 128) {
                                FAILED_MRL_URLS.clear();
                            }
                            FAILED_MRL_URLS.add(mrlUrl);
                            Throwable ex = mp.exception();
                            String msg = (ex != null && ex.getMessage() != null)
                                    ? ex.getMessage()
                                    : (ex != null ? ex.getClass().getSimpleName() : "WATERMeDIA playback error");
                            if (attemptFinished.compareAndSet(false, true)) {
                                boolean nonRetryable = playbackStarted.get() || isNonRetryable(ex, null);
                                scheduleOnClient(() -> handleAttemptFailure(
                                        requestId, attempt, originalUrl, ex, msg, 0, nonRetryable,
                                        callback, onFatalFallback));
                            }
                        }
                        case STOPPED -> {
                            // Explicit stop()
                        }
                    }
                });

                boolean started = startPausedNow ? player.startPaused() : player.start();
                if (!started) {
                    throw new IllegalStateException("WATERMeDIA failed to start playback");
                }
                player.repeat(true);
                if (startPosNow > 1500L && player.canSeek() && player.duration() > 0L) {
                    player.seek(startPosNow % player.duration());
                }
            } catch (Throwable t) {
                if (requestIdCounter.get() != requestId) {
                    return;
                }
                if (attemptFinished.compareAndSet(false, true)) {
                    handleAttemptFailure(requestId, attempt, originalUrl, t, safeMessage(t), 0,
                            isNonRetryable(t, null), callback, onFatalFallback);
                }
            }
        }

        private void handleAttemptFailure(long requestId,
                                          int attempt,
                                          String originalUrl,
                                          @Nullable Throwable ex,
                                          String detail,
                                          int httpStatus,
                                          boolean nonRetryable,
                                          RadioStreamChannel.StatusCallback callback,
                                          @Nullable Runnable onFatalFallback) {
            if (requestIdCounter.get() != requestId) {
                return;
            }
            detachAndReleaseActivePlayer();

            AudioErrorClassifier.ErrorKind kind = AudioErrorClassifier.classify(ex, detail, httpStatus);
            String code = AudioErrorClassifier.extractShortCode(ex, detail, httpStatus);
            String summary = summarizeDetail(detail);

            if (!nonRetryable && attempt < MAX_ATTEMPTS) {
                LOGGER.warn("Radio playback attempt {}/{} failed for '{}': [{}] {}",
                        attempt, MAX_ATTEMPTS, originalUrl, code, summary);
                startAttempt(requestId, attempt + 1, originalUrl, callback, onFatalFallback);
                return;
            }

            fetchingMrl = false;
            LOGGER.warn("Radio playback failed for '{}' after {} attempts: [{}] {}",
                    originalUrl, attempt, code, summary);
            notifyStatus(requestId, callback, YoutubeMusicPlayer.Status.ERROR, attempt, "", kind, summary);
            if (onFatalFallback != null) {
                scheduleOnClient(() -> {
                    if (requestIdCounter.get() == requestId) {
                        onFatalFallback.run();
                    }
                });
            }
        }

        private synchronized void detachAndReleaseActivePlayer() {
            MediaPlayer mp = activePlayer;
            activePlayer = null;
            if (mp != null) {
                releasePlayerAsync(mp);
            }
        }

        public boolean seek(long targetPositionMs) {
            MediaPlayer mp = activePlayer;
            if (mp == null) {
                return false;
            }
            try {
                if (!mp.canSeek()) {
                    return false;
                }
                long duration = mp.duration();
                long clamped = Math.max(0L, targetPositionMs);
                if (duration > 0L) {
                    clamped = Math.min(Math.max(0L, duration - 250L), clamped);
                }
                return mp.seek(clamped);
            } catch (Throwable t) {
                LOGGER.debug("WATERMeDIA seek failed: {}", t.toString());
                return false;
            }
        }

        public void applyControl(boolean paused, long targetPositionMs, boolean isSeek) {
            desiredPaused = paused;
            if (isSeek || targetPositionMs >= 0L) {
                desiredStartPositionMs = Math.max(0L, targetPositionMs);
            }
            MediaPlayer mp = activePlayer;
            if (mp == null) {
                return;
            }
            try {
                int volPercent = Math.round(targetVolume * 100.0F);
                mp.volume(volPercent);
                mp.mute(volPercent <= 0 || paused);
                if (isSeek) {
                    seek(targetPositionMs);
                    return;
                }
                if (mp.paused() != paused) {
                    mp.pause(paused);
                }
                if (!paused && mp.canSeek() && targetPositionMs >= 0L && Math.abs(mp.time() - targetPositionMs) > 3000L) {
                    seek(targetPositionMs);
                }
            } catch (Throwable t) {
                LOGGER.debug("WATERMeDIA control call failed: {}", t.toString());
            }
        }

        public void pauseLocal() {
            desiredPaused = true;
            MediaPlayer mp = activePlayer;
            if (mp == null) {
                return;
            }
            try {
                mp.pause(true);
                mp.mute(true);
            } catch (Throwable ignored) {
            }
        }

        private int lastAppliedVolPercent = -1;
        private boolean lastAppliedMuted = false;

        public void setVolume(float volume) {
            targetVolume = Mth.clamp(volume, 0.0F, 1.0F);
            MediaPlayer mp = activePlayer;
            if (mp != null) {
                int volPercent = Math.round(targetVolume * 100.0F);
                boolean mute = volPercent <= 0 || desiredPaused;
                if (volPercent == lastAppliedVolPercent && mute == lastAppliedMuted) {
                    return;
                }
                lastAppliedVolPercent = volPercent;
                lastAppliedMuted = mute;
                try {
                    mp.volume(volPercent);
                    mp.mute(mute);
                } catch (Throwable ignored) {
                }
            }
        }

        public long getTimeMs() {
            MediaPlayer mp = activePlayer;
            if (mp == null) return 0L;
            try {
                return Math.max(0L, mp.time());
            } catch (Throwable ignored) {
                return 0L;
            }
        }

        public long getDurationMs() {
            MediaPlayer mp = activePlayer;
            if (mp == null) return 0L;
            try {
                return Math.max(0L, mp.duration());
            } catch (Throwable ignored) {
                return 0L;
            }
        }

        public boolean canSeek() {
            MediaPlayer mp = activePlayer;
            if (mp == null) return false;
            try {
                return mp.canSeek();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public boolean isLive() {
            MediaPlayer mp = activePlayer;
            if (mp == null) return false;
            try {
                return mp.live();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public boolean isAlive() {
            if (fetchingMrl) {
                return true;
            }
            MediaPlayer mp = activePlayer;
            if (mp == null) return false;
            try {
                MediaPlayer.Status st = mp.status();
                return st != MediaPlayer.Status.ERROR && st != MediaPlayer.Status.STOPPED;
            } catch (Throwable ignored) {
                return false;
            }
        }

        public synchronized void stop() {
            requestIdCounter.incrementAndGet();
            fetchingMrl = false;
            lastKnownTitle = "";
            lastAppliedVolPercent = -1;
            lastAppliedMuted = false;
            OverdeckAudioPlatform.cancelActiveProcesses();
            MediaPlayer mp = activePlayer;
            activePlayer = null;
            if (mp != null) {
                releasePlayerAsync(mp);
            }
        }

        @Override
        public String engineId() {
            return "watermedia";
        }

        private void notifyStatus(long requestId,
                                  RadioStreamChannel.StatusCallback callback,
                                  YoutubeMusicPlayer.Status status,
                                  int attempt,
                                  String title,
                                  AudioErrorClassifier.ErrorKind errorKind,
                                  String errorDetail) {
            scheduleOnClient(() -> {
                if (requestIdCounter.get() == requestId) {
                    callback.onUpdate(status, attempt, title, errorKind, errorDetail);
                }
            });
        }
    }

    // ---- Shared static utilities ----

    private static void releasePlayerAsync(@Nullable MediaPlayer mp) {
        if (mp == null) {
            return;
        }
        try {
            mp.mute(true);
        } catch (Throwable ignored) {
        }
        CLEANUP_EXECUTOR.execute(() -> {
            try {
                mp.stop();
            } catch (Throwable ignored) {
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
        });
    }

    private static boolean isNonRetryable(@Nullable Throwable ex, @Nullable MRL.Status mrlStatus) {
        if (mrlStatus == MRL.Status.BLOCKED) {
            return true;
        }
        Throwable cur = ex;
        int depth = 0;
        while (cur != null && depth < 12) {
            String name = cur.getClass().getSimpleName();
            if ("BlacklistException".equals(name) || "WhitelistException".equals(name)) {
                return true;
            }
            Throwable next = cur.getCause();
            if (next == cur) {
                break;
            }
            cur = next;
            depth++;
        }
        return false;
    }

    private static String readTitle(MediaPlayer mp, String fallbackUrl) {
        try {
            MRL.Source src = mp.source();
            if (src != null && src.metadata() != null
                    && src.metadata().title() != null
                    && !src.metadata().title().isBlank()) {
                return src.metadata().title();
            }
        } catch (Throwable ignored) {
        }
        return fallbackUrl;
    }

    private static String safeMessage(@Nullable Throwable t) {
        if (t == null) return "Unknown error";
        String msg = t.getMessage();
        return (msg != null && !msg.isBlank()) ? msg : t.getClass().getSimpleName();
    }

    private static String summarizeDetail(@Nullable String detail) {
        if (detail == null || detail.isBlank()) {
            return "Playback error";
        }
        String singleLine = detail.replace('\r', ' ').replace('\n', ' ').trim();
        return singleLine.length() > 180 ? singleLine.substring(0, 177) + "..." : singleLine;
    }

    private static void scheduleOnClient(Runnable task) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(task);
        } else {
            task.run();
        }
    }
}
