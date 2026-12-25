package com.durakmod.compat.watermedia;

import com.durakmod.client.YoutubeMusicPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.watermedia.api.player.MRL;
import org.watermedia.api.player.MediaPlayer;
import org.watermedia.api.player.PlayerAPI;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Optional client-side bridge to WATERMeDIA 3.x Multimedia API.
 * This is the ONLY class in the mod that references {@code org.watermedia.*},
 * preventing {@link NoClassDefFoundError} when WATERMeDIA is not installed.
 */
public final class WaterMediaBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("durakmod");
    private static final AtomicInteger LOAD_GEN = new AtomicInteger(0);

    @FunctionalInterface
    public interface StatusCallback {
        void onUpdate(YoutubeMusicPlayer.Status status, String title, String errorDetail);
    }

    @Nullable
    private static volatile MediaPlayer activePlayer;
    private static volatile boolean fetchingMrl = false;
    private static volatile boolean desiredPaused = false;
    private static volatile long desiredStartPositionMs = 0L;
    private static volatile float targetVolume = 0.45F;
    private static volatile String lastKnownTitle = "";

    private WaterMediaBridge() {
    }

    public static synchronized void load(String url,
                                         boolean startPaused,
                                         long startPositionMs,
                                         float initialVolume,
                                         StatusCallback callback,
                                         @Nullable Runnable onFatalFallback) {
        stop();
        int gen = LOAD_GEN.incrementAndGet();
        targetVolume = Mth.clamp(initialVolume, 0.0F, 1.0F);
        desiredPaused = startPaused;
        desiredStartPositionMs = Math.max(0L, startPositionMs);
        lastKnownTitle = url;
        fetchingMrl = true;
        callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, url, "");

        try {
            MRL mrl = PlayerAPI.mrl(url);
            if (mrl == null) {
                throw new IllegalStateException("WATERMeDIA returned null MRL");
            }
            MRL.Status mrlStatus = mrl.status();
            if (mrlStatus == MRL.Status.EXPIRED || mrlStatus == MRL.Status.ERROR || mrlStatus == MRL.Status.FORGOTTEN) {
                mrl = mrl.reload();
                if (mrl == null) {
                    throw new IllegalStateException("WATERMeDIA failed to reload MRL");
                }
            }
            mrl.subscribe(resolved -> scheduleOnClient(
                    () -> finishLoadAfterMrl(gen, url, resolved, callback, onFatalFallback)));
        } catch (Throwable t) {
            if (LOAD_GEN.get() != gen) {
                return;
            }
            fetchingMrl = false;
            LOGGER.warn("WATERMeDIA playback initialization error for '{}': {}", url, t.toString());
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
        }
    }

    private static synchronized void finishLoadAfterMrl(int gen,
                                                        String url,
                                                        MRL resolved,
                                                        StatusCallback callback,
                                                        @Nullable Runnable onFatalFallback) {
        if (LOAD_GEN.get() != gen) {
            return;
        }
        fetchingMrl = false;

        try {
            if (resolved == null || !resolved.status().loaded() || resolved.sourceCount() <= 0 || resolved.source(0) == null) {
                Throwable ex = resolved != null ? resolved.exception() : null;
                String msg = (ex != null && ex.getMessage() != null)
                        ? ex.getMessage()
                        : (resolved != null ? "MRL status: " + resolved.status().name() : "MRL resolution failed");
                LOGGER.warn("WATERMeDIA failed to resolve '{}': {}", url, msg);
                callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
                if (onFatalFallback != null) {
                    onFatalFallback.run();
                }
                return;
            }

            MediaPlayer player = PlayerAPI.player(
                    resolved,
                    PlayerAPI::headlessEngine,
                    () -> {
                        try {
                            return PlayerAPI.jsEngine();
                        } catch (Throwable t) {
                            LOGGER.warn("WATERMeDIA JSEngine unavailable, falling back to ALEngine: {}", t.toString());
                            return PlayerAPI.alEngine(false);
                        }
                    }
            );
            if (player == null) {
                String msg = "WATERMeDIA returned null MediaPlayer (status " + resolved.status().name() + ")";
                LOGGER.warn("WATERMeDIA failed to create player for '{}': {}", url, msg);
                callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
                if (onFatalFallback != null) {
                    onFatalFallback.run();
                }
                return;
            }

            boolean startPausedNow = desiredPaused;
            long startPosNow = desiredStartPositionMs;
            int volPercent = Math.round(targetVolume * 100.0F);

            activePlayer = player;
            player.volume(volPercent);
            player.mute(volPercent <= 0 || startPausedNow);

            AtomicBoolean initialSyncDone = new AtomicBoolean(false);
            AtomicBoolean fallbackFired = new AtomicBoolean(false);

            player.onStatus((mp, prev, next) -> {
                if (activePlayer != mp) {
                    return;
                }
                switch (next) {
                    case WAITING, LOADING, BUFFERING ->
                            callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, lastKnownTitle, "");
                    case PLAYING -> {
                        String title = readTitle(mp, url);
                        lastKnownTitle = title;
                        callback.onUpdate(YoutubeMusicPlayer.Status.PLAYING, title, "");
                        if (initialSyncDone.compareAndSet(false, true)) {
                            scheduleOnClient(() -> {
                                if (activePlayer != mp) return;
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
                                    LOGGER.info("WATERMeDIA started '{}' (title='{}', duration={}ms, audio={}, volume={}, mute={}, audioTracks={})",
                                            url, title, duration, mp.audio(), mp.volume(), mp.mute(), mp.audioTracks().size());
                                } catch (Throwable ignored) {
                                }
                            });
                        }
                    }
                    case PAUSED -> {
                        String title = readTitle(mp, url);
                        lastKnownTitle = title;
                        callback.onUpdate(YoutubeMusicPlayer.Status.PAUSED, title, "");
                        if (initialSyncDone.compareAndSet(false, true)) {
                            scheduleOnClient(() -> {
                                if (activePlayer != mp) return;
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
                    case ENDED -> {
                        // Fallback repeat if stream container did not auto-loop
                        scheduleOnClient(() -> {
                            if (activePlayer != mp) return;
                            try {
                                if (mp.canSeek()) {
                                    mp.seek(0L);
                                }
                                mp.resume();
                            } catch (Throwable ignored) {
                            }
                        });
                    }
                    case ERROR -> {
                        Throwable ex = mp.exception();
                        String msg = (ex != null && ex.getMessage() != null)
                                ? ex.getMessage()
                                : (ex != null ? ex.getClass().getSimpleName() : "WATERMeDIA playback error");
                        LOGGER.warn("WATERMeDIA failed to play '{}': {}", url, msg);
                        callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
                        if (onFatalFallback != null && fallbackFired.compareAndSet(false, true)) {
                            onFatalFallback.run();
                        }
                    }
                    case STOPPED -> {
                        // Explicit stop()
                    }
                }
            });

            callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, url, "");
            boolean started = startPausedNow ? player.startPaused() : player.start();
            if (!started) {
                throw new IllegalStateException("WATERMeDIA failed to start playback");
            }
            // repeat(true) requires armed == true (after start/startPaused)
            player.repeat(true);
            if (startPosNow > 1500L && player.canSeek() && player.duration() > 0L) {
                player.seek(startPosNow % player.duration());
            }
        } catch (Throwable t) {
            if (LOAD_GEN.get() != gen) {
                return;
            }
            LOGGER.warn("WATERMeDIA playback start error for '{}': {}", url, t.toString());
            stop();
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
        }
    }

    public static boolean seek(long targetPositionMs) {
        MediaPlayer mp = activePlayer;
        if (mp == null) {
            return false;
        }
        try {
            if (!mp.canSeek()) {
                LOGGER.debug("WATERMeDIA seek ignored: source not seekable");
                return false;
            }
            long duration = mp.duration();
            long clamped = Math.max(0L, targetPositionMs);
            if (duration > 0L) {
                clamped = Math.min(Math.max(0L, duration - 250L), clamped);
            }
            boolean accepted = mp.seek(clamped);
            if (!accepted) {
                LOGGER.debug("WATERMeDIA rejected seek to {}ms (status={}, duration={})", clamped, mp.status(), duration);
            }
            return accepted;
        } catch (Throwable t) {
            LOGGER.debug("WATERMeDIA seek failed: {}", t.toString());
            return false;
        }
    }

    public static void applyControl(boolean paused, long targetPositionMs, boolean isSeek) {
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
                // Seek directly without redundantly toggling pause state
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

    public static void pauseLocal() {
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

    public static void setVolume(float volume) {
        targetVolume = Mth.clamp(volume, 0.0F, 1.0F);
        MediaPlayer mp = activePlayer;
        if (mp != null) {
            try {
                int volPercent = Math.round(targetVolume * 100.0F);
                mp.volume(volPercent);
                mp.mute(volPercent <= 0 || desiredPaused);
            } catch (Throwable ignored) {
            }
        }
    }

    public static long getTimeMs() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return 0L;
        try {
            return Math.max(0L, mp.time());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static long getDurationMs() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return 0L;
        try {
            return Math.max(0L, mp.duration());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static boolean canSeek() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return false;
        try {
            return mp.canSeek();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isLive() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return false;
        try {
            return mp.live();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isAlive() {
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

    public static synchronized void stop() {
        LOAD_GEN.incrementAndGet();
        fetchingMrl = false;
        MediaPlayer mp = activePlayer;
        activePlayer = null;
        lastKnownTitle = "";
        if (mp != null) {
            try {
                mp.stop();
            } catch (Throwable ignored) {
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
        }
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

    private static void scheduleOnClient(Runnable task) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(task);
        } else {
            task.run();
        }
    }
}
