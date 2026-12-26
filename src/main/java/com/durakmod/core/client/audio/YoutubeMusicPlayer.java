package com.durakmod.core.client.audio;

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
        PAUSED,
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

    public static boolean isPlayerAlive() {
        if (!isBackendAvailable()) {
            return false;
        }
        try {
            return WaterMediaBridge.isAlive();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String getCurrentTitle() {
        return currentTitle;
    }

    public static String getErrorDetail() {
        return errorDetail;
    }

    public static long getTimeMs() {
        if (!isBackendAvailable()) return 0L;
        try {
            return WaterMediaBridge.getTimeMs();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static long getDurationMs() {
        if (!isBackendAvailable()) return 0L;
        try {
            return WaterMediaBridge.getDurationMs();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static boolean canSeek() {
        if (!isBackendAvailable()) return false;
        try {
            return WaterMediaBridge.canSeek();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isLive() {
        if (!isBackendAvailable()) return false;
        try {
            return WaterMediaBridge.isLive();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void setVolume(float volume) {
        if (!isBackendAvailable()) return;
        try {
            WaterMediaBridge.setVolume(volume);
        } catch (Throwable ignored) {
        }
    }

    public static void pauseLocally() {
        if (!isBackendAvailable()) return;
        try {
            WaterMediaBridge.pauseLocal();
        } catch (Throwable ignored) {
        }
    }

    public static void applyControl(boolean paused, long targetPosMs, boolean isSeek) {
        if (!isBackendAvailable()) return;
        try {
            WaterMediaBridge.applyControl(paused, targetPosMs, isSeek);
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

    public static void load(int trackId,
                            String youtubeUrl,
                            boolean startPaused,
                            long startPosMs,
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
            WaterMediaBridge.load(
                    youtubeUrl,
                    startPaused,
                    startPosMs,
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
