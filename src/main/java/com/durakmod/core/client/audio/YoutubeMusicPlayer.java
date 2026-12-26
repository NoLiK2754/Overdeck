package com.durakmod.core.client.audio;

import com.durakmod.compat.watermedia.WaterMediaBridge;
import com.durakmod.core.media.AudioErrorClassifier;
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
        RETRYING,
        PLAYING,
        PAUSED,
        ERROR
    }

    private static final String WATERMEDIA_MOD_ID = "watermedia";

    private static volatile Status status = Status.IDLE;
    private static volatile int attemptNumber = 0;
    private static volatile String currentTitle = "";
    private static volatile AudioErrorClassifier.ErrorKind errorKind = AudioErrorClassifier.ErrorKind.NONE;
    private static volatile String errorDetail = "";
    private static volatile boolean errorVisible = false;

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

    public static int getAttemptNumber() {
        return attemptNumber;
    }

    public static AudioErrorClassifier.ErrorKind getErrorKind() {
        return errorKind;
    }

    public static boolean isErrorVisible() {
        return status == Status.ERROR && errorVisible;
    }

    public static void clearError() {
        errorVisible = false;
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
        attemptNumber = 0;
        currentTitle = "";
        errorKind = AudioErrorClassifier.ErrorKind.NONE;
        errorDetail = "";
        errorVisible = false;
    }

    public static void load(int trackId,
                            String youtubeUrl,
                            boolean startPaused,
                            long startPosMs,
                            float initialVolume,
                            @Nullable Runnable onFatalFallback) {
        if (!isBackendAvailable()) {
            status = Status.ERROR;
            attemptNumber = 0;
            currentTitle = "";
            errorKind = AudioErrorClassifier.ErrorKind.UNKNOWN;
            errorDetail = "WATERMeDIA not installed";
            errorVisible = true;
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
            return;
        }
        status = Status.LOADING;
        attemptNumber = 1;
        currentTitle = "";
        errorKind = AudioErrorClassifier.ErrorKind.NONE;
        errorDetail = "";
        errorVisible = false;
        try {
            WaterMediaBridge.load(
                    youtubeUrl,
                    startPaused,
                    startPosMs,
                    initialVolume,
                    (nextStatus, attempt, title, kind, err) -> {
                        status = nextStatus;
                        attemptNumber = attempt;
                        currentTitle = title;
                        errorKind = kind != null ? kind : AudioErrorClassifier.ErrorKind.NONE;
                        errorDetail = err != null ? err : "";
                        errorVisible = (nextStatus == Status.ERROR);
                    },
                    onFatalFallback
            );
        } catch (Throwable t) {
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            status = Status.ERROR;
            attemptNumber = 1;
            currentTitle = "";
            errorKind = AudioErrorClassifier.classify(t, msg, 0);
            errorDetail = msg;
            errorVisible = true;
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
        }
    }
}
