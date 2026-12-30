package com.overdeck.core.client.audio;

import com.overdeck.core.media.AudioErrorClassifier;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Composite {@link RadioStreamChannel} used in {@code AUTO} mode:
 * attempts playback on the primary backend (LavaPlayer/OpenAL) first, and seamlessly
 * falls back to the secondary backend (WATERMeDIA) if the primary fails.
 */
final class AutoFallbackChannel implements RadioStreamChannel {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");

    private final Supplier<RadioStreamChannel> primaryFactory;
    private final Supplier<RadioStreamChannel> secondaryFactory;
    private final AtomicLong requestSeq = new AtomicLong(0L);

    @Nullable
    private volatile RadioStreamChannel current;
    private volatile boolean desiredPaused = false;
    private volatile long desiredPositionMs = 0L;
    private volatile float desiredVolume = 0.10F;

    AutoFallbackChannel(Supplier<RadioStreamChannel> primaryFactory,
                        Supplier<RadioStreamChannel> secondaryFactory) {
        this.primaryFactory = primaryFactory;
        this.secondaryFactory = secondaryFactory;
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
        desiredPaused = startPaused;
        desiredPositionMs = Math.max(0L, startPositionMs);
        desiredVolume = initialVolume;

        RadioStreamChannel primary = safeCreate(primaryFactory);
        if (primary == null) {
            startSecondary(reqId, url, callback, onFatalFallback);
            return;
        }

        current = primary;
        AtomicBoolean fellBack = new AtomicBoolean(false);
        primary.load(url, startPaused, startPositionMs, initialVolume,
                (status, attempt, title, errorKind, errorDetail) -> {
                    if (requestSeq.get() != reqId) {
                        return;
                    }
                    if (status == YoutubeMusicPlayer.Status.ERROR) {
                        if (fellBack.compareAndSet(false, true)) {
                            LOGGER.info("Auto radio mode: primary backend failed for '{}' ({}), falling back to WATERMeDIA",
                                    url, errorDetail);
                            callback.onUpdate(YoutubeMusicPlayer.Status.RETRYING, 2, "",
                                    AudioErrorClassifier.ErrorKind.NONE, "");
                            startSecondary(reqId, url, callback, onFatalFallback);
                        }
                        return;
                    }
                    callback.onUpdate(status, attempt, title, errorKind, errorDetail);
                },
                null);
    }

    private synchronized void startSecondary(long reqId,
                                             String url,
                                             StatusCallback callback,
                                             @Nullable Runnable onFatalFallback) {
        if (requestSeq.get() != reqId) {
            return;
        }
        RadioStreamChannel prev = current;
        current = null;
        if (prev != null) {
            try {
                prev.stop();
            } catch (Throwable ignored) {
            }
        }

        RadioStreamChannel secondary = safeCreate(secondaryFactory);
        if (secondary == null) {
            callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, 2, "",
                    AudioErrorClassifier.ErrorKind.UNKNOWN, "No fallback audio backend available");
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
            return;
        }

        current = secondary;
        secondary.load(url, desiredPaused, desiredPositionMs, desiredVolume,
                (status, attempt, title, errorKind, errorDetail) -> {
                    if (requestSeq.get() != reqId) {
                        return;
                    }
                    callback.onUpdate(status, Math.max(2, attempt), title, errorKind, errorDetail);
                },
                onFatalFallback);
    }

    @Nullable
    private static RadioStreamChannel safeCreate(Supplier<RadioStreamChannel> factory) {
        try {
            return factory != null ? factory.get() : null;
        } catch (Throwable t) {
            LOGGER.warn("Failed to instantiate radio audio backend channel: {}", t.toString());
            return null;
        }
    }

    @Override
    public boolean seek(long targetPositionMs) {
        desiredPositionMs = Math.max(0L, targetPositionMs);
        RadioStreamChannel ch = current;
        return ch != null && ch.seek(targetPositionMs);
    }

    @Override
    public void applyControl(boolean paused, long targetPositionMs, boolean isSeek) {
        desiredPaused = paused;
        if (isSeek || targetPositionMs >= 0L) {
            desiredPositionMs = Math.max(0L, targetPositionMs);
        }
        RadioStreamChannel ch = current;
        if (ch != null) {
            ch.applyControl(paused, targetPositionMs, isSeek);
        }
    }

    @Override
    public void pauseLocal() {
        desiredPaused = true;
        RadioStreamChannel ch = current;
        if (ch != null) {
            ch.pauseLocal();
        }
    }

    @Override
    public void setVolume(float volume) {
        desiredVolume = volume;
        RadioStreamChannel ch = current;
        if (ch != null) {
            ch.setVolume(volume);
        }
    }

    @Override
    public long getTimeMs() {
        RadioStreamChannel ch = current;
        return ch != null ? ch.getTimeMs() : 0L;
    }

    @Override
    public long getDurationMs() {
        RadioStreamChannel ch = current;
        return ch != null ? ch.getDurationMs() : 0L;
    }

    @Override
    public boolean canSeek() {
        RadioStreamChannel ch = current;
        return ch != null && ch.canSeek();
    }

    @Override
    public boolean isLive() {
        RadioStreamChannel ch = current;
        return ch != null && ch.isLive();
    }

    @Override
    public boolean isAlive() {
        RadioStreamChannel ch = current;
        return ch != null && ch.isAlive();
    }

    @Override
    public synchronized void stop() {
        requestSeq.incrementAndGet();
        RadioStreamChannel ch = current;
        current = null;
        if (ch != null) {
            try {
                ch.stop();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public String engineId() {
        RadioStreamChannel ch = current;
        return ch != null ? ch.engineId() : "";
    }
}
