package com.durakmod.client;

import com.durakmod.compat.watermedia.WaterMediaBridge;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * Client-side facade for optional YouTube/web music playback via WATERMeDIA.
 * Contains ZERO direct {@code org.watermedia.*} references so the mod runs cleanly without WATERMeDIA.
 */
public final class YoutubeMusicPlayer {
    public enum Status {
        IDLE,
        LOADING,
        PLAYING,
        ERROR
    }

    private static final String WATERMEDIA_MOD_ID = "watermedia";

    private static volatile Status status = Status.IDLE;
    private static volatile String currentTitle = "";
    private static volatile String errorDetail = "";

    private YoutubeMusicPlayer() {
    }

    public static boolean isBackendAvailable() {
        try {
            return ModList.get().isLoaded(WATERMEDIA_MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Status getStatus() {
        return status;
    }

    public static boolean isIdle() {
        return status == Status.IDLE;
    }

    public static String getCurrentTitle() {
        return currentTitle;
    }

    public static String getErrorDetail() {
        return errorDetail;
    }

    public static void setVolume(float volume) {
        if (!isBackendAvailable()) {
            return;
        }
        try {
            WaterMediaBridge.setVolume(volume);
        } catch (Throwable ignored) {
        }
    }

    public static void stop() {
        if (isBackendAvailable()) {
            try {
                WaterMediaBridge.stop();
            } catch (Throwable ignored) {
            }
        }
        status = Status.IDLE;
        currentTitle = "";
        errorDetail = "";
    }

    public static void play(int trackId,
                            String youtubeUrl,
                            long startedAtEpochMs,
                            float initialVolume,
                            @Nullable Runnable onFatalFallback) {
        if (!isBackendAvailable()) {
            status = Status.ERROR;
            currentTitle = "";
            errorDetail = "WATERMeDIA not installed";
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
            return;
        }
        status = Status.LOADING;
        currentTitle = "";
        errorDetail = "";
        try {
            WaterMediaBridge.play(
                    youtubeUrl,
                    startedAtEpochMs,
                    initialVolume,
                    (nextStatus, title, err) -> {
                        status = nextStatus;
                        currentTitle = title;
                        errorDetail = err;
                    },
                    onFatalFallback
            );
        } catch (Throwable t) {
            status = Status.ERROR;
            currentTitle = "";
            errorDetail = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
        }
    }
}
