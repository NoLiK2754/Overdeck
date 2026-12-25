package com.durakmod.compat.watermedia;

import com.durakmod.client.YoutubeMusicPlayer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.watermedia.api.player.MRL;
import org.watermedia.api.player.MediaPlayer;
import org.watermedia.api.player.PlayerAPI;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Optional client-side bridge to WATERMeDIA 3.x Multimedia API.
 * This is the ONLY class in the mod that references {@code org.watermedia.*},
 * preventing {@link NoClassDefFoundError} when WATERMeDIA is not installed.
 */
public final class WaterMediaBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("durakmod");

    @FunctionalInterface
    public interface StatusCallback {
        void onUpdate(YoutubeMusicPlayer.Status status, String title, String errorDetail);
    }

    @Nullable
    private static volatile MediaPlayer activePlayer;
    private static volatile float targetVolume = 0.45F;

    private WaterMediaBridge() {
    }

    public static synchronized void play(String url,
                                         long startedAtEpochMs,
                                         float initialVolume,
                                         StatusCallback callback,
                                         @Nullable Runnable onFatalFallback) {
        stop();
        targetVolume = Mth.clamp(initialVolume, 0.0F, 1.0F);
        int volPercent = Math.round(targetVolume * 100.0F);

        try {
            MRL mrl = PlayerAPI.mrl(url);
            MediaPlayer player = PlayerAPI.player(
                    mrl,
                    PlayerAPI::headlessEngine,
                    () -> PlayerAPI.alEngine(false)
            );
            activePlayer = player;
            player.repeat(true);
            player.volume(volPercent);
            player.mute(volPercent <= 0);

            AtomicBoolean initialSyncDone = new AtomicBoolean(false);
            AtomicBoolean fallbackFired = new AtomicBoolean(false);

            player.onStatus((mp, prev, next) -> {
                if (activePlayer != mp) {
                    return;
                }
                switch (next) {
                    case WAITING, LOADING, BUFFERING ->
                            callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, "", "");
                    case PLAYING -> {
                        String title = url;
                        try {
                            MRL.Source src = mp.source();
                            if (src != null && src.metadata() != null
                                    && src.metadata().title() != null
                                    && !src.metadata().title().isBlank()) {
                                title = src.metadata().title();
                            }
                        } catch (Throwable ignored) {
                        }
                        if (initialSyncDone.compareAndSet(false, true)) {
                            try {
                                long duration = mp.duration();
                                if (mp.canSeek() && duration > 0L) {
                                    long elapsedMs = Math.max(0L, System.currentTimeMillis() - startedAtEpochMs);
                                    if (elapsedMs > 1500L) {
                                        mp.seek(elapsedMs % duration);
                                    }
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        callback.onUpdate(YoutubeMusicPlayer.Status.PLAYING, title, "");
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
                    case STOPPED, ENDED, PAUSED -> {
                        // Handled by repeat(true) or explicit stop()
                    }
                }
            });

            callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, "", "");
            if (!player.start()) {
                throw new IllegalStateException("WATERMeDIA failed to start playback");
            }
        } catch (Throwable t) {
            LOGGER.warn("WATERMeDIA playback initialization error for '{}': {}", url, t.toString());
            stop();
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
        }
    }

    public static void setVolume(float volume) {
        targetVolume = Mth.clamp(volume, 0.0F, 1.0F);
        MediaPlayer mp = activePlayer;
        if (mp != null) {
            try {
                int volPercent = Math.round(targetVolume * 100.0F);
                mp.volume(volPercent);
                mp.mute(volPercent <= 0);
            } catch (Throwable ignored) {
            }
        }
    }

    public static synchronized void stop() {
        MediaPlayer mp = activePlayer;
        activePlayer = null;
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
}
