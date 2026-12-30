package com.overdeck.core.client.audio;

import com.overdeck.core.media.AudioErrorClassifier;
import org.jetbrains.annotations.Nullable;

/**
 * Unified client-side streaming audio channel interface implemented by each audio backend
 * (e.g. WATERMeDIA, LavaPlayer + OpenAL, or Auto-fallback wrapper).
 */
public interface RadioStreamChannel {

    @FunctionalInterface
    interface StatusCallback {
        void onUpdate(YoutubeMusicPlayer.Status status,
                      int attempt,
                      String title,
                      AudioErrorClassifier.ErrorKind errorKind,
                      String errorDetail);
    }

    void load(String url,
              boolean startPaused,
              long startPositionMs,
              float initialVolume,
              StatusCallback callback,
              @Nullable Runnable onFatalFallback);

    boolean seek(long targetPositionMs);

    void applyControl(boolean paused, long targetPositionMs, boolean isSeek);

    void pauseLocal();

    void setVolume(float volume);

    long getTimeMs();

    long getDurationMs();

    boolean canSeek();

    boolean isLive();

    boolean isAlive();

    void stop();

    /**
     * Short identifier of the concrete engine currently producing audio (e.g. "lavaplayer" or "watermedia").
     */
    default String engineId() {
        return "";
    }
}
