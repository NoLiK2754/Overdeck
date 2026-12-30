package com.overdeck.core.client.audio;

import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.RadioAudioBackend;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-side facade for streaming radio playback, delegating to the server-selected
 * {@link RadioAudioBackend} (LavaPlayer + OpenAL, Auto, or optional WATERMeDIA).
 * Contains ZERO direct {@code org.watermedia.*} or LavaPlayer references.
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

    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck-radio");
    private static final Instance DEFAULT_INSTANCE = new Instance();

    private YoutubeMusicPlayer() {
    }

    public static boolean isBackendAvailable() {
        return RadioBackendState.isActiveBackendAvailable();
    }

    public static RadioAudioBackend getActiveBackend() {
        return RadioBackendState.getActiveBackend();
    }

    public static String getActiveEngineId() {
        return DEFAULT_INSTANCE.getActiveEngineId();
    }

    public static Status getStatus() {
        return DEFAULT_INSTANCE.getStatus();
    }

    public static int getAttemptNumber() {
        return DEFAULT_INSTANCE.getAttemptNumber();
    }

    public static AudioErrorClassifier.ErrorKind getErrorKind() {
        return DEFAULT_INSTANCE.getErrorKind();
    }

    public static boolean isErrorVisible() {
        return DEFAULT_INSTANCE.isErrorVisible();
    }

    public static void clearError() {
        DEFAULT_INSTANCE.clearError();
    }

    public static boolean isIdle() {
        return DEFAULT_INSTANCE.isIdle();
    }

    public static boolean isPlayerAlive() {
        return DEFAULT_INSTANCE.isPlayerAlive();
    }

    public static String getCurrentTitle() {
        return DEFAULT_INSTANCE.getCurrentTitle();
    }

    public static String getErrorDetail() {
        return DEFAULT_INSTANCE.getErrorDetail();
    }

    public static long getTimeMs() {
        return DEFAULT_INSTANCE.getTimeMs();
    }

    public static long getDurationMs() {
        return DEFAULT_INSTANCE.getDurationMs();
    }

    public static boolean canSeek() {
        return DEFAULT_INSTANCE.canSeek();
    }

    public static boolean isLive() {
        return DEFAULT_INSTANCE.isLive();
    }

    public static void setVolume(float volume) {
        DEFAULT_INSTANCE.setVolume(volume);
    }

    public static void pauseLocally() {
        DEFAULT_INSTANCE.pauseLocally();
    }

    public static void applyControl(boolean paused, long targetPosMs, boolean isSeek) {
        DEFAULT_INSTANCE.applyControl(paused, targetPosMs, isSeek);
    }

    public static void stop() {
        DEFAULT_INSTANCE.stop();
    }

    public static void resetChannel() {
        DEFAULT_INSTANCE.resetChannel();
    }

    public static void load(int trackId,
                            String youtubeUrl,
                            boolean startPaused,
                            long startPosMs,
                            float initialVolume,
                            @Nullable Runnable onFatalFallback) {
        DEFAULT_INSTANCE.load(trackId, youtubeUrl, startPaused, startPosMs, initialVolume, onFatalFallback);
    }

    /**
     * Independent per-radio player instance backed by a dedicated {@link RadioStreamChannel}
     * created for the currently active server-synchronized {@link RadioAudioBackend}.
     */
    public static final class Instance {
        @Nullable
        private volatile RadioStreamChannel channel;
        @Nullable
        private volatile RadioAudioBackend channelBackend;
        private volatile Status status = Status.IDLE;
        private volatile int attemptNumber = 0;
        private volatile String currentTitle = "";
        private volatile AudioErrorClassifier.ErrorKind errorKind = AudioErrorClassifier.ErrorKind.NONE;
        private volatile String errorDetail = "";
        private volatile boolean errorVisible = false;

        public Instance() {
        }

        @Nullable
        private synchronized RadioStreamChannel getOrCreateChannel() {
            RadioAudioBackend desired = RadioBackendState.getActiveBackend();
            if (!RadioBackendState.isBackendAvailable(desired)) {
                return null;
            }
            if (channel != null && channelBackend != desired) {
                try {
                    channel.stop();
                } catch (Throwable ignored) {
                }
                channel = null;
                channelBackend = null;
            }
            if (channel == null) {
                channel = RadioBackendState.createChannelForActiveBackend();
                channelBackend = channel != null ? desired : null;
            }
            return channel;
        }

        public String getActiveEngineId() {
            RadioStreamChannel ch = channel;
            if (ch != null) {
                String id = ch.engineId();
                if (id != null && !id.isEmpty()) {
                    return id;
                }
            }
            return RadioBackendState.getActiveBackend().id();
        }

        public Status getStatus() {
            return status;
        }

        public int getAttemptNumber() {
            return attemptNumber;
        }

        public String getCurrentTitle() {
            return currentTitle;
        }

        public AudioErrorClassifier.ErrorKind getErrorKind() {
            return errorKind;
        }

        public String getErrorDetail() {
            return errorDetail;
        }

        public boolean isErrorVisible() {
            return status == Status.ERROR && errorVisible;
        }

        public void clearError() {
            errorVisible = false;
        }

        public boolean isIdle() {
            return status == Status.IDLE;
        }

        public boolean isPlayerAlive() {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return false;
            }
            try {
                return ch.isAlive();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public long getTimeMs() {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return 0L;
            }
            try {
                return ch.getTimeMs();
            } catch (Throwable ignored) {
                return 0L;
            }
        }

        public long getDurationMs() {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return 0L;
            }
            try {
                return ch.getDurationMs();
            } catch (Throwable ignored) {
                return 0L;
            }
        }

        public boolean canSeek() {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return false;
            }
            try {
                return ch.canSeek();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public boolean isLive() {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return false;
            }
            try {
                return ch.isLive();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public void setVolume(float volume) {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return;
            }
            try {
                ch.setVolume(volume);
            } catch (Throwable t) {
                LOGGER.debug("Radio channel setVolume failed: {}", t.getMessage());
            }
        }

        public void pauseLocally() {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return;
            }
            try {
                ch.pauseLocal();
            } catch (Throwable t) {
                LOGGER.debug("Radio channel pauseLocal failed: {}", t.getMessage());
            }
        }

        public void applyControl(boolean paused, long targetPosMs, boolean isSeek) {
            RadioStreamChannel ch = channel;
            if (ch == null) {
                return;
            }
            try {
                ch.applyControl(paused, targetPosMs, isSeek);
            } catch (Throwable t) {
                LOGGER.debug("Radio channel applyControl failed: {}", t.getMessage());
            }
        }

        public synchronized void stop() {
            RadioStreamChannel ch = channel;
            if (ch != null) {
                try {
                    ch.stop();
                } catch (Throwable t) {
                    LOGGER.debug("Radio channel stop failed: {}", t.getMessage());
                }
            }
            status = Status.IDLE;
            attemptNumber = 0;
            currentTitle = "";
            errorKind = AudioErrorClassifier.ErrorKind.NONE;
            errorDetail = "";
            errorVisible = false;
        }

        public synchronized void resetChannel() {
            stop();
            channel = null;
            channelBackend = null;
        }

        public void load(int trackId,
                         String url,
                         boolean startPaused,
                         long startPosMs,
                         float initialVolume,
                         @Nullable Runnable onFatalFallback) {
            if (!isBackendAvailable()) {
                status = Status.ERROR;
                attemptNumber = 0;
                currentTitle = "";
                errorKind = AudioErrorClassifier.ErrorKind.UNKNOWN;
                errorDetail = RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA
                        ? "WATERMeDIA not installed"
                        : "Audio backend unavailable";
                errorVisible = true;
                if (onFatalFallback != null) {
                    onFatalFallback.run();
                }
                return;
            }
            RadioStreamChannel ch = getOrCreateChannel();
            if (ch == null) {
                status = Status.ERROR;
                attemptNumber = 0;
                currentTitle = "";
                errorKind = AudioErrorClassifier.ErrorKind.UNKNOWN;
                errorDetail = "Audio backend unavailable";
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
                ch.load(
                        url,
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
}
