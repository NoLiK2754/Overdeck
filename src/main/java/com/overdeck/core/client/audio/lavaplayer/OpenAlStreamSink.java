package com.overdeck.core.client.audio.lavaplayer;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.track.playback.AudioFrame;
import net.minecraft.util.Mth;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Streams 48 kHz 16-bit stereo PCM frames from a LavaPlayer {@link AudioPlayer}
 * directly into an LWJGL OpenAL source using a ring buffer on a dedicated daemon thread.
 * Automatically recovers if Minecraft reloads its OpenAL context (e.g. F3+T or audio device switch).
 */
final class OpenAlStreamSink {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");
    private static final AtomicInteger THREAD_SEQ = new AtomicInteger(0);

    private static final int NUM_BUFFERS = 8;
    private static final int FRAMES_PER_BUFFER = 3; // 60 ms per OpenAL buffer (~480 ms total ring)
    private static final int FRAME_BYTES = LavaPlayerEngine.FRAME_SAMPLE_COUNT * LavaPlayerEngine.CHANNELS * 2;
    private static final int BUFFER_BYTES = FRAME_BYTES * FRAMES_PER_BUFFER;

    private final AudioPlayer player;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean flushRequested = new AtomicBoolean(false);

    private volatile float volume = 0.10F;
    private volatile boolean muted = false;
    private volatile Thread streamThread;

    OpenAlStreamSink(AudioPlayer player) {
        this.player = player;
    }

    void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(this::streamLoop, "overdeck-openal-stream-" + THREAD_SEQ.incrementAndGet());
        t.setDaemon(true);
        streamThread = t;
        t.start();
    }

    void setVolume(float vol) {
        volume = Mth.clamp(vol, 0.0F, 1.0F);
    }

    void setMuted(boolean mute) {
        muted = mute;
    }

    void requestFlush() {
        flushRequested.set(true);
    }

    void close() {
        running.set(false);
        Thread t = streamThread;
        streamThread = null;
        if (t != null) {
            t.interrupt();
        }
    }

    private void streamLoop() {
        int sourceId = 0;
        int[] buffers = new int[NUM_BUFFERS];
        boolean[] bufferInUse = new boolean[NUM_BUFFERS];
        boolean alInitialized = false;
        long observedContext = 0L;

        ByteBuffer pcmScratch = MemoryUtil.memAlloc(BUFFER_BYTES);
        try {
            while (running.get()) {
                long ctx = safeCurrentContext();
                if (ctx == 0L) {
                    alInitialized = false;
                    sourceId = 0;
                    sleepQuietly(100L);
                    continue;
                }

                if (!alInitialized || ctx != observedContext || !AL10.alIsSource(sourceId)) {
                    if (alInitialized && ctx == observedContext) {
                        cleanupAl(sourceId, buffers);
                    }
                    sourceId = AL10.alGenSources();
                    AL10.alGenBuffers(buffers);
                    for (int i = 0; i < NUM_BUFFERS; i++) {
                        bufferInUse[i] = false;
                    }
                    AL10.alSourcei(sourceId, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                    AL10.alSource3f(sourceId, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
                    AL10.alSourcef(sourceId, AL10.AL_ROLLOFF_FACTOR, 0.0F);
                    AL10.alSourcef(sourceId, AL10.AL_PITCH, 1.0F);
                    AL10.alSourcef(sourceId, AL10.AL_GAIN, effectiveGain());
                    observedContext = ctx;
                    alInitialized = true;
                }

                if (flushRequested.compareAndSet(true, false)) {
                    AL10.alSourceStop(sourceId);
                    unqueueAll(sourceId, buffers, bufferInUse);
                }

                AL10.alSourcef(sourceId, AL10.AL_GAIN, effectiveGain());

                // Reclaim finished OpenAL buffers
                int processed = AL10.alGetSourcei(sourceId, AL10.AL_BUFFERS_PROCESSED);
                while (processed-- > 0) {
                    int reclaimed = AL10.alSourceUnqueueBuffers(sourceId);
                    markBufferFree(reclaimed, buffers, bufferInUse);
                }

                if (player.isPaused() || player.getPlayingTrack() == null) {
                    int state = AL10.alGetSourcei(sourceId, AL10.AL_SOURCE_STATE);
                    if (state == AL10.AL_PLAYING) {
                        AL10.alSourcePause(sourceId);
                    }
                    sleepQuietly(25L);
                    continue;
                }

                int freeSlot = findFreeBufferSlot(bufferInUse);
                if (freeSlot < 0) {
                    ensurePlaying(sourceId);
                    sleepQuietly(12L);
                    continue;
                }

                int bytesFilled = fillPcmChunk(pcmScratch);
                if (bytesFilled > 0) {
                    pcmScratch.position(0);
                    pcmScratch.limit(bytesFilled);
                    int bufId = buffers[freeSlot];
                    AL10.alBufferData(bufId, AL10.AL_FORMAT_STEREO16, pcmScratch, LavaPlayerEngine.SAMPLE_RATE);
                    AL10.alSourceQueueBuffers(sourceId, bufId);
                    bufferInUse[freeSlot] = true;
                    ensurePlaying(sourceId);
                } else {
                    ensurePlaying(sourceId);
                    sleepQuietly(15L);
                }
            }
        } catch (Throwable t) {
            if (running.get()) {
                LOGGER.warn("OpenAL stream sink stopped unexpectedly: {}", t.toString());
            }
        } finally {
            if (alInitialized && safeCurrentContext() == observedContext && observedContext != 0L) {
                cleanupAl(sourceId, buffers);
            }
            MemoryUtil.memFree(pcmScratch);
        }
    }

    private int fillPcmChunk(ByteBuffer dst) {
        dst.clear();
        int totalBytes = 0;
        for (int i = 0; i < FRAMES_PER_BUFFER; i++) {
            if (!running.get() || flushRequested.get() || player.isPaused()) {
                break;
            }
            AudioFrame frame = player.provide();
            if (frame == null) {
                break;
            }
            byte[] data = frame.getData();
            if (data == null || data.length == 0) {
                continue;
            }
            if (totalBytes + data.length > dst.capacity()) {
                break;
            }
            dst.put(data);
            totalBytes += data.length;
        }
        return totalBytes;
    }

    private float effectiveGain() {
        return (muted || player.isPaused()) ? 0.0F : volume;
    }

    private static void ensurePlaying(int sourceId) {
        int queued = AL10.alGetSourcei(sourceId, AL10.AL_BUFFERS_QUEUED);
        if (queued > 0) {
            int state = AL10.alGetSourcei(sourceId, AL10.AL_SOURCE_STATE);
            if (state != AL10.AL_PLAYING) {
                AL10.alSourcePlay(sourceId);
            }
        }
    }

    private static void unqueueAll(int sourceId, int[] buffers, boolean[] bufferInUse) {
        int queued = AL10.alGetSourcei(sourceId, AL10.AL_BUFFERS_QUEUED);
        while (queued-- > 0) {
            AL10.alSourceUnqueueBuffers(sourceId);
        }
        for (int i = 0; i < bufferInUse.length; i++) {
            bufferInUse[i] = false;
        }
    }

    private static int findFreeBufferSlot(boolean[] bufferInUse) {
        for (int i = 0; i < bufferInUse.length; i++) {
            if (!bufferInUse[i]) {
                return i;
            }
        }
        return -1;
    }

    private static void markBufferFree(int bufferId, int[] buffers, boolean[] bufferInUse) {
        for (int i = 0; i < buffers.length; i++) {
            if (buffers[i] == bufferId) {
                bufferInUse[i] = false;
                return;
            }
        }
    }

    private static long safeCurrentContext() {
        try {
            return ALC10.alcGetCurrentContext();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static void cleanupAl(int sourceId, int[] buffers) {
        try {
            if (sourceId != 0 && AL10.alIsSource(sourceId)) {
                AL10.alSourceStop(sourceId);
                int queued = AL10.alGetSourcei(sourceId, AL10.AL_BUFFERS_QUEUED);
                while (queued-- > 0) {
                    AL10.alSourceUnqueueBuffers(sourceId);
                }
                AL10.alDeleteSources(sourceId);
            }
        } catch (Throwable ignored) {
        }
        try {
            for (int buf : buffers) {
                if (buf != 0 && AL10.alIsBuffer(buf)) {
                    AL10.alDeleteBuffers(buf);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
