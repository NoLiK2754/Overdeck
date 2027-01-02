package com.overdeck.lavaplayer;

import com.overdeck.core.client.audio.RadioStreamChannel;
import com.overdeck.core.client.audio.YoutubeMusicPlayer;
import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.DirectStreamResolver;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.event.AudioEventAdapter;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioPlaylist;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackEndReason;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.SocketTimeoutException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * {@link RadioStreamChannel} backed by LavaPlayer + {@code youtube-source} streaming into {@link OpenAlStreamSink},
 * with automatic stream recovery on transient HTTP 403 / timeout errors during seeking or playback.
 */
public final class LavaPlayerChannel implements RadioStreamChannel {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");
    private static final int MAX_STREAM_RECOVERIES = 3;
    private static final long STABLE_PLAYBACK_RESET_MS = 8_000L;

    private static final AtomicInteger RESOLVER_SEQ = new AtomicInteger(0);
    private static final ExecutorService DIRECT_RESOLVE_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "overdeck-lava-resolve-" + RESOLVER_SEQ.incrementAndGet());
        t.setDaemon(true);
        return t;
    });

    private final AtomicLong requestSeq = new AtomicLong(0L);
    @Nullable
    private volatile AudioPlayer player;
    @Nullable
    private volatile AudioTrack activeTrack;
    @Nullable
    private volatile OpenAlStreamSink sink;
    @Nullable
    private volatile Future<Void> pendingLoad;

    private volatile boolean loading = false;
    private volatile boolean desiredPaused = false;
    private volatile long desiredStartPositionMs = 0L;
    private volatile long trackStartedAtMs = 0L;
    private volatile long lastSeekTargetMs = -1L;
    private volatile long lastSeekIssuedMs = 0L;
    private volatile int streamRecoveries = 0;
    private volatile int prematureEndRecoveries = 0;
    private volatile float targetVolume = 0.10F;
    private volatile String activeUrl = "";
    private volatile String activeTitle = "";
    @Nullable
    private volatile StatusCallback activeCallback;
    @Nullable
    private volatile Runnable activeFatalFallback;

    public LavaPlayerChannel() {
    }

    @Override
    public synchronized void load(String url,
                                  boolean startPaused,
                                  long startPositionMs,
                                  float initialVolume,
                                  StatusCallback callback,
                                  @Nullable Runnable onFatalFallback) {
        stop();
        long reqId = requestSeq.incrementAndGet();
        targetVolume = Mth.clamp(initialVolume, 0.0F, 1.0F);
        desiredPaused = startPaused;
        desiredStartPositionMs = Math.max(0L, startPositionMs);
        trackStartedAtMs = 0L;
        lastSeekTargetMs = -1L;
        lastSeekIssuedMs = 0L;
        streamRecoveries = 0;
        prematureEndRecoveries = 0;
        totalRecoveriesThisTrack = 0;
        activeUrl = url != null ? url : "";
        activeTitle = activeUrl;
        activeCallback = callback;
        activeFatalFallback = onFatalFallback;
        loading = true;

        AudioPlayer ap = LavaPlayerEngine.createPlayer();
        if (ap == null) {
            loading = false;
            notifyStatus(reqId, callback, YoutubeMusicPlayer.Status.ERROR, 1, "",
                    AudioErrorClassifier.ErrorKind.UNKNOWN, "LavaPlayer engine unavailable");
            runFatal(reqId, onFatalFallback);
            return;
        }

        ap.setPaused(startPaused);
        ap.addListener(new TrackLifecycleListener(reqId));

        player = ap;
        activeTrack = null;
        sink = null;

        notifyStatus(reqId, callback, YoutubeMusicPlayer.Status.LOADING, 1, activeTitle,
                AudioErrorClassifier.ErrorKind.NONE, "");

        startLoadAttempt(reqId, activeUrl, 1, false, 0);
    }

    private void startLoadAttempt(long reqId,
                                  String targetUrl,
                                  int attempt,
                                  boolean resolvedDirect,
                                  int clientProfile) {
        if (requestSeq.get() != reqId) {
            return;
        }
        AudioLoadResultHandler handler = new AudioLoadResultHandler() {
            @Override
            public void trackLoaded(AudioTrack track) {
                onTrackReady(reqId, track, attempt);
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                AudioTrack chosen = playlist.getSelectedTrack();
                if (chosen == null && !playlist.getTracks().isEmpty()) {
                    chosen = playlist.getTracks().get(0);
                }
                if (chosen != null) {
                    onTrackReady(reqId, chosen, attempt);
                } else {
                    onAttemptFailed(reqId, attempt, resolvedDirect, null, "Playlist contains no playable tracks");
                }
            }

            @Override
            public void noMatches() {
                onAttemptFailed(reqId, attempt, resolvedDirect, null, "No playable audio found");
            }

            @Override
            public void loadFailed(FriendlyException exception) {
                onAttemptFailed(reqId, attempt, resolvedDirect, exception,
                        exception.getMessage() != null ? exception.getMessage() : exception.toString());
            }
        };
        Future<Void> future = LavaPlayerEngine.loadItemWithProfile(targetUrl, handler, clientProfile);
        pendingLoad = future;
        if (future == null) {
            onAttemptFailed(reqId, attempt, resolvedDirect, null, "LavaPlayer manager unavailable");
        }
    }

    private static final int MAX_TOTAL_RECOVERIES_PER_TRACK = 6;
    private volatile int totalRecoveriesThisTrack = 0;

    private synchronized void onTrackReady(long reqId, AudioTrack track, int attempt) {
        if (requestSeq.get() != reqId) {
            return;
        }
        AudioPlayer ap = player;
        if (ap == null) {
            return;
        }
        OpenAlStreamSink alSink = sink;
        if (alSink == null) {
            alSink = new OpenAlStreamSink(ap);
            sink = alSink;
            alSink.start();
        }

        String title = (track.getInfo() != null && track.getInfo().title != null && !track.getInfo().title.isBlank())
                ? track.getInfo().title
                : activeUrl;
        activeTitle = title;

        long effectiveStartMs = 0L;
        long seekTarget = desiredStartPositionMs;
        if (seekTarget > 1500L && track.isSeekable()) {
            long dur = track.getDuration();
            if (dur > 0L && dur != Long.MAX_VALUE) {
                effectiveStartMs = seekTarget % dur;
            } else {
                effectiveStartMs = seekTarget;
            }
        }

        boolean pausedNow = desiredPaused;
        ap.setPaused(pausedNow);
        alSink.setVolume(targetVolume);
        alSink.setMuted(pausedNow || targetVolume <= 0.0F);
        if (effectiveStartMs > 1500L) {
            final long deferredPos = effectiveStartMs;
            // Defer track.setPosition until a working client connects & decodes its first frame,
            // so YoutubeAudioTrack's BAD_STREAM_POSITION_THRESHOLD_MS (3s) doesn't abort client fallback on 403.
            alSink.notifyDeferredSeek(deferredPos, () -> {
                if (requestSeq.get() == reqId && activeTrack == track) {
                    track.setPosition(deferredPos);
                }
            });
        } else {
            alSink.resetAudiblePosition(0L);
            alSink.requestFlush();
        }
        activeTrack = track;
        ap.startTrack(track, false);
        if (effectiveStartMs > 1500L) {
            alSink.requestFlush();
        }
        trackStartedAtMs = System.currentTimeMillis();
        loading = false;

        YoutubeMusicPlayer.Status status = pausedNow
                ? YoutubeMusicPlayer.Status.PAUSED
                : YoutubeMusicPlayer.Status.PLAYING;
        notifyStatus(reqId, activeCallback, status, attempt, title, AudioErrorClassifier.ErrorKind.NONE, "");
        LOGGER.info("LavaPlayer/OpenAL started '{}' (title='{}', duration={}ms, live={}, startPos={}ms)",
                activeUrl, title, track.getDuration(), track.getInfo() != null && track.getInfo().isStream, seekTarget);
    }

    private void onAttemptFailed(long reqId,
                                 int attempt,
                                 boolean resolvedDirect,
                                 @Nullable Throwable ex,
                                 String detail) {
        if (requestSeq.get() != reqId) {
            return;
        }
        // For non-YouTube URLs (e.g. .m3u / .pls / redirects), resolve direct stream once via DirectStreamResolver
        if (!resolvedDirect && !YoutubeUrlValidator.isYouTubeUrl(activeUrl)) {
            notifyStatus(reqId, activeCallback, YoutubeMusicPlayer.Status.RETRYING, 2, activeTitle,
                    AudioErrorClassifier.ErrorKind.NONE, "");
            DIRECT_RESOLVE_EXECUTOR.execute(() -> {
                if (requestSeq.get() != reqId) {
                    return;
                }
                DirectStreamResolver.ResolutionResult res = DirectStreamResolver.resolve(
                        activeUrl,
                        com.overdeck.core.client.OverdeckClientConfig.isAllowLocalNetworkRadioStreams());
                if (requestSeq.get() != reqId) {
                    return;
                }
                if (res.success() && res.finalUri() != null) {
                    startLoadAttempt(reqId, res.finalUri().toString(), 2, true, 0);
                } else {
                    failFinal(reqId, 2, ex, res.errorDetail().isEmpty() ? detail : res.errorDetail(), res.httpStatus());
                }
            });
            return;
        }
        failFinal(reqId, attempt, ex, detail, 0);
    }

    private synchronized void failFinal(long reqId, int attempt, @Nullable Throwable ex, String detail, int httpStatus) {
        if (requestSeq.get() != reqId) {
            return;
        }
        loading = false;
        RadioStreamChannel.StatusCallback cb = activeCallback;
        Runnable fatalCb = activeFatalFallback;

        // Release OpenAL sink, thread, and AudioPlayer immediately so failed loads never leak resources.
        OpenAlStreamSink alSink = sink;
        sink = null;
        if (alSink != null) {
            alSink.close();
        }
        AudioPlayer ap = player;
        player = null;
        activeTrack = null;
        if (ap != null) {
            try {
                ap.stopTrack();
                ap.destroy();
            } catch (Throwable ignored) {
            }
        }

        AudioErrorClassifier.ErrorKind kind = AudioErrorClassifier.classify(ex, detail, httpStatus);
        String summary = summarizeDetail(detail);
        LOGGER.warn("LavaPlayer playback failed for '{}': {}", activeUrl, summary);
        notifyStatus(reqId, cb, YoutubeMusicPlayer.Status.ERROR, attempt, "", kind, summary);
        runFatal(reqId, fatalCb);
    }

    @Override
    public boolean seek(long targetPositionMs) {
        long clamped = Math.max(0L, targetPositionMs);
        AudioPlayer ap = player;
        OpenAlStreamSink alSink = sink;
        if (ap == null) {
            return false;
        }
        AudioTrack track = ap.getPlayingTrack();
        if (track == null) {
            if (loading) {
                lastSeekTargetMs = clamped;
                lastSeekIssuedMs = System.currentTimeMillis();
                desiredStartPositionMs = clamped;
                if (alSink != null) {
                    alSink.notifySeek(clamped);
                }
                return true;
            }
            return false;
        }
        if (!track.isSeekable()) {
            return false;
        }
        long dur = track.getDuration();
        if (dur > 0L && dur != Long.MAX_VALUE) {
            clamped = Math.min(Math.max(0L, dur - 250L), clamped);
        }
        lastSeekTargetMs = clamped;
        lastSeekIssuedMs = System.currentTimeMillis();
        desiredStartPositionMs = clamped;
        try {
            if (alSink != null && alSink.hasUnfiredDeferredSeek() && clamped > 1500L) {
                final long reqSnapshot = requestSeq.get();
                final long deferredTarget = clamped;
                alSink.notifyDeferredSeek(deferredTarget, () -> {
                    if (requestSeq.get() == reqSnapshot && activeTrack == track) {
                        track.setPosition(deferredTarget);
                    }
                });
                return true;
            }
            if (alSink != null) {
                alSink.notifySeek(clamped);
            }
            track.setPosition(clamped);
            if (alSink != null) {
                alSink.requestFlush();
            }
            return true;
        } catch (Throwable t) {
            LOGGER.debug("LavaPlayer seek failed: {}", t.toString());
            return false;
        }
    }

    @Override
    public void applyControl(boolean paused, long targetPositionMs, boolean isSeek) {
        desiredPaused = paused;
        if (isSeek || targetPositionMs >= 0L) {
            desiredStartPositionMs = Math.max(0L, targetPositionMs);
        }
        AudioPlayer ap = player;
        OpenAlStreamSink alSink = sink;
        if (ap == null) {
            return;
        }
        if (alSink != null) {
            alSink.setVolume(targetVolume);
            alSink.setMuted(paused || targetVolume <= 0.0F);
        }
        if (isSeek) {
            seek(targetPositionMs);
            return;
        }
        boolean wasPaused = ap.isPaused();
        ap.setPaused(paused);
        long now = System.currentTimeMillis();
        boolean inStartupGrace = loading
                || (trackStartedAtMs > 0L && (now - trackStartedAtMs) < 4500L)
                || (lastSeekIssuedMs > 0L && (now - lastSeekIssuedMs) < 4000L);
        if (!paused && targetPositionMs >= 0L && !inStartupGrace) {
            AudioTrack track = ap.getPlayingTrack();
            if (track != null && track.isSeekable()) {
                long dur = track.getDuration();
                long effectiveTarget = (dur > 0L && dur != Long.MAX_VALUE)
                        ? (targetPositionMs % dur)
                        : targetPositionMs;
                if (Math.abs(getTimeMs() - effectiveTarget) > 3500L) {
                    seek(effectiveTarget);
                }
            }
        }
        if (wasPaused != paused && ap.getPlayingTrack() != null) {
            long reqId = requestSeq.get();
            YoutubeMusicPlayer.Status nextStatus = paused
                    ? YoutubeMusicPlayer.Status.PAUSED
                    : YoutubeMusicPlayer.Status.PLAYING;
            notifyStatus(reqId, activeCallback, nextStatus, 1, activeTitle, AudioErrorClassifier.ErrorKind.NONE, "");
        }
    }

    @Override
    public void pauseLocal() {
        desiredPaused = true;
        AudioPlayer ap = player;
        OpenAlStreamSink alSink = sink;
        if (ap != null) {
            ap.setPaused(true);
        }
        if (alSink != null) {
            alSink.setMuted(true);
        }
    }

    @Override
    public void setVolume(float volume) {
        targetVolume = Mth.clamp(volume, 0.0F, 1.0F);
        OpenAlStreamSink alSink = sink;
        if (alSink != null) {
            alSink.setVolume(targetVolume);
            alSink.setMuted(desiredPaused || targetVolume <= 0.0F);
        }
    }

    @Override
    public long getTimeMs() {
        if (loading) {
            return Math.max(0L, desiredStartPositionMs);
        }
        OpenAlStreamSink alSink = sink;
        if (alSink != null) {
            long audible = alSink.getAudiblePositionMs();
            if (audible >= 0L) {
                return audible;
            }
        }
        AudioPlayer ap = player;
        if (ap == null) {
            return 0L;
        }
        AudioTrack track = ap.getPlayingTrack();
        return track != null ? Math.max(0L, track.getPosition()) : 0L;
    }

    @Override
    public long getDurationMs() {
        AudioPlayer ap = player;
        if (ap == null) {
            return 0L;
        }
        AudioTrack track = ap.getPlayingTrack();
        if (track == null) {
            return 0L;
        }
        if (track.getInfo() != null && track.getInfo().isStream) {
            return 0L;
        }
        long dur = track.getDuration();
        return (dur > 0L && dur != Long.MAX_VALUE) ? dur : 0L;
    }

    @Override
    public boolean canSeek() {
        AudioPlayer ap = player;
        if (ap == null) {
            return false;
        }
        AudioTrack track = ap.getPlayingTrack();
        return track != null && track.isSeekable() && !(track.getInfo() != null && track.getInfo().isStream);
    }

    @Override
    public boolean isLive() {
        AudioPlayer ap = player;
        if (ap == null) {
            return false;
        }
        AudioTrack track = ap.getPlayingTrack();
        return track != null && track.getInfo() != null && track.getInfo().isStream;
    }

    @Override
    public boolean isAlive() {
        if (loading) {
            return true;
        }
        AudioPlayer ap = player;
        return ap != null && ap.getPlayingTrack() != null;
    }

    @Override
    public synchronized void stop() {
        requestSeq.incrementAndGet();
        loading = false;
        trackStartedAtMs = 0L;
        lastSeekTargetMs = -1L;
        lastSeekIssuedMs = 0L;
        streamRecoveries = 0;
        prematureEndRecoveries = 0;
        activeTitle = "";
        activeCallback = null;
        activeFatalFallback = null;

        Future<Void> pending = pendingLoad;
        pendingLoad = null;
        if (pending != null) {
            pending.cancel(true);
        }

        OpenAlStreamSink alSink = sink;
        sink = null;
        if (alSink != null) {
            alSink.close();
        }

        AudioPlayer ap = player;
        player = null;
        activeTrack = null;
        if (ap != null) {
            try {
                ap.stopTrack();
                ap.destroy();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public String engineId() {
        return "lavaplayer";
    }

    private final class TrackLifecycleListener extends AudioEventAdapter {
        private final long reqId;

        TrackLifecycleListener(long reqId) {
            this.reqId = reqId;
        }

        private void resetRecoveryCountersIfStable() {
            OpenAlStreamSink alSink = sink;
            if (alSink != null && alSink.getStablePlaybackMs() >= STABLE_PLAYBACK_RESET_MS) {
                streamRecoveries = 0;
                prematureEndRecoveries = 0;
            }
        }

        @Override
        public void onTrackEnd(AudioPlayer ap, AudioTrack track, AudioTrackEndReason endReason) {
            if (requestSeq.get() != reqId || player != ap) {
                return;
            }
            AudioTrack current = activeTrack;
            if (current != null && current != track) {
                return;
            }
            if (endReason == AudioTrackEndReason.FINISHED) {
                resetRecoveryCountersIfStable();
                boolean isStream = track.getInfo() != null && track.getInfo().isStream;
                long dur = track.getDuration();
                boolean recentSeek = lastSeekTargetMs >= 0L
                        && (System.currentTimeMillis() - lastSeekIssuedMs) < 12_000L;
                long audiblePos = Math.max(0L, getTimeMs());
                long pos = recentSeek ? lastSeekTargetMs : Math.max(track.getPosition(), audiblePos);
                boolean endedEarly = !isStream
                        && dur > 15_000L
                        && dur != Long.MAX_VALUE
                        && pos < dur - 5_000L
                        && track.isSeekable()
                        && !activeUrl.isEmpty();
                if (endedEarly) {
                    if (prematureEndRecoveries < MAX_STREAM_RECOVERIES
                            && totalRecoveriesThisTrack < MAX_TOTAL_RECOVERIES_PER_TRACK) {
                        int recoveryAttempt = ++prematureEndRecoveries;
                        totalRecoveriesThisTrack++;
                        long resumePos = Math.max(0L, pos);
                        desiredStartPositionMs = resumePos;
                        loading = true;
                        int nextProfile = recoveryAttempt % 2;
                        LOGGER.warn("LavaPlayer ended prematurely at {}ms/{}ms for '{}'; resuming in place (attempt {}/{}, clientProfile={})",
                                resumePos, dur, activeUrl, recoveryAttempt, MAX_STREAM_RECOVERIES, nextProfile);
                        OpenAlStreamSink alSink = sink;
                        if (alSink != null) {
                            alSink.notifySeek(resumePos);
                        }
                        startLoadAttempt(reqId, activeUrl, recoveryAttempt + 1, false, nextProfile);
                        return;
                    }
                    failFinal(reqId, prematureEndRecoveries + 1, null,
                            "Stream ended prematurely at " + pos + "ms / " + dur + "ms", 0);
                    return;
                }
                try {
                    prematureEndRecoveries = 0;
                    streamRecoveries = 0;
                    desiredStartPositionMs = 0L;
                    lastSeekTargetMs = -1L;
                    AudioTrack clone = track.makeClone();
                    activeTrack = clone;
                    OpenAlStreamSink alSink = sink;
                    if (alSink != null) {
                        alSink.resetAudiblePosition(0L);
                        alSink.requestFlush();
                    }
                    ap.startTrack(clone, false);
                    trackStartedAtMs = System.currentTimeMillis();
                } catch (Throwable t) {
                    LOGGER.debug("LavaPlayer loop restart failed: {}", t.toString());
                }
            }
        }

        @Override
        public void onTrackException(AudioPlayer ap, AudioTrack track, FriendlyException exception) {
            if (requestSeq.get() != reqId || player != ap) {
                return;
            }
            AudioTrack current = activeTrack;
            if (current != null && current != track) {
                return;
            }
            resetRecoveryCountersIfStable();
            if (isRecoverableStreamError(exception)
                    && streamRecoveries < MAX_STREAM_RECOVERIES
                    && totalRecoveriesThisTrack < MAX_TOTAL_RECOVERIES_PER_TRACK
                    && !activeUrl.isEmpty()) {
                int recoveryAttempt = ++streamRecoveries;
                totalRecoveriesThisTrack++;
                boolean recentSeek = lastSeekTargetMs >= 0L && (System.currentTimeMillis() - lastSeekIssuedMs) < 12_000L;
                long resumePos = recentSeek ? lastSeekTargetMs : Math.max(0L, getTimeMs());
                int nextProfile = recoveryAttempt % 2;
                desiredStartPositionMs = resumePos;
                loading = true;
                LOGGER.warn("LavaPlayer stream hit recoverable error ({}) for '{}'; recovering at {}ms (attempt {}/{}, clientProfile={})",
                        summarizeRootCause(exception), activeUrl, resumePos, recoveryAttempt, MAX_STREAM_RECOVERIES, nextProfile);
                notifyStatus(reqId, activeCallback, YoutubeMusicPlayer.Status.RETRYING, recoveryAttempt + 1, activeTitle,
                        AudioErrorClassifier.ErrorKind.NONE, "");
                OpenAlStreamSink alSink = sink;
                if (alSink != null) {
                    alSink.notifySeek(resumePos);
                }
                startLoadAttempt(reqId, activeUrl, recoveryAttempt + 1, false, nextProfile);
                return;
            }
            String msg = exception.getMessage() != null ? exception.getMessage() : exception.toString();
            failFinal(reqId, Math.max(1, streamRecoveries + 1), exception, msg, 0);
        }
    }

    private static boolean isRecoverableStreamError(@Nullable Throwable ex) {
        Throwable cur = ex;
        int depth = 0;
        while (cur != null && depth < 12) {
            if (cur instanceof SocketTimeoutException) {
                return true;
            }
            String className = cur.getClass().getSimpleName();
            if (className.contains("ScriptExtraction") || className.contains("AllClientsFailed")) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("403")
                        || lower.contains("400")
                        || lower.contains("500")
                        || lower.contains("503")
                        || lower.contains("not success status code")
                        || lower.contains("sig function")
                        || lower.contains("sabr")
                        || lower.contains("timed out")
                        || lower.contains("connection reset")
                        || lower.contains("reset by peer")
                        || lower.contains("premature end")
                        || lower.contains("unexpected end")
                        || lower.contains("stream closed")
                        || lower.contains("socket closed")
                        || lower.contains("broken pipe")) {
                    return true;
                }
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

    private static String summarizeRootCause(@Nullable Throwable ex) {
        Throwable cur = ex;
        Throwable last = ex;
        int depth = 0;
        while (cur != null && depth < 12) {
            last = cur;
            Throwable next = cur.getCause();
            if (next == cur) {
                break;
            }
            cur = next;
            depth++;
        }
        if (last == null) {
            return "unknown";
        }
        return last.getMessage() != null ? last.getMessage() : last.getClass().getSimpleName();
    }

    private void notifyStatus(long reqId,
                              @Nullable StatusCallback callback,
                              YoutubeMusicPlayer.Status status,
                              int attempt,
                              String title,
                              AudioErrorClassifier.ErrorKind kind,
                              String detail) {
        if (callback == null) {
            return;
        }
        scheduleOnClient(() -> {
            if (requestSeq.get() == reqId) {
                callback.onUpdate(status, attempt, title, kind, detail);
            }
        });
    }

    private void runFatal(long reqId, @Nullable Runnable onFatalFallback) {
        if (onFatalFallback == null) {
            return;
        }
        scheduleOnClient(() -> {
            if (requestSeq.get() == reqId) {
                onFatalFallback.run();
            }
        });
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
