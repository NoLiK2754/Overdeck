package com.overdeck.lavaplayer;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.track.playback.MutableAudioFrame;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.SOFTDirectChannels;
import org.lwjgl.openal.SOFTDirectChannelsRemix;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Streams 48 kHz 16-bit stereo PCM frames from a LavaPlayer {@link AudioPlayer}
 * directly into an LWJGL OpenAL source using a ring buffer on a dedicated daemon thread.
 * Tracks the exact audible playback timecode via OpenAL's {@code AL_SEC_OFFSET} so the UI progress bar
 * stays tightly synchronized with the audio actually coming out of the speakers.
 * Automatically recovers if Minecraft reloads its OpenAL context (e.g. F3+T or audio device switch).
 */
final class OpenAlStreamSink {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");
    private static final AtomicInteger THREAD_SEQ = new AtomicInteger(0);

    private static final int NUM_BUFFERS = 8;
    private static final int FRAMES_PER_BUFFER = 3; // 60 ms per OpenAL buffer (~480 ms total ring)
    private static final int BYTES_PER_SAMPLE_FRAME = LavaPlayerEngine.CHANNELS * 2;
    private static final int FRAME_BYTES = LavaPlayerEngine.FRAME_SAMPLE_COUNT * BYTES_PER_SAMPLE_FRAME;
    private static final int BUFFER_BYTES = FRAME_BYTES * FRAMES_PER_BUFFER;

    private record QueuedChunk(int bufferId, long startTimecodeMs, long durationMs) {
    }

    private record FilledChunk(int byteCount, long startTimecodeMs, long durationMs) {
    }

    private final AudioPlayer player;
    private final Object wakeLock = new Object();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean flushRequested = new AtomicBoolean(false);
    private final AtomicLong seekEpoch = new AtomicLong(0L);

    private volatile float volume = 0.10F;
    private volatile boolean muted = false;
    private volatile long audiblePositionMs = -1L;
    private volatile long pendingSeekMs = -1L;
    private volatile long pendingSeekSetAtMs = 0L;
    private volatile long stablePlaybackMs = 0L;
    @Nullable
    private volatile Runnable deferredSeekAction;
    private volatile long deferredSeekTargetMs = -1L;
    private volatile long lastDeferredSeekTriggeredAtMs = 0L;
    private volatile int deferredSeekTriggers = 0;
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

    private void wake() {
        synchronized (wakeLock) {
            wakeLock.notifyAll();
        }
    }

    void setVolume(float vol) {
        volume = Mth.clamp(vol, 0.0F, 1.0F);
        wake();
    }

    void setMuted(boolean mute) {
        muted = mute;
        wake();
    }

    void requestFlush() {
        flushRequested.set(true);
        wake();
    }

    void notifySeek(long targetPositionMs) {
        long clamped = Math.max(0L, targetPositionMs);
        deferredSeekAction = null;
        deferredSeekTargetMs = -1L;
        lastDeferredSeekTriggeredAtMs = 0L;
        deferredSeekTriggers = 0;
        pendingSeekMs = clamped;
        pendingSeekSetAtMs = System.currentTimeMillis();
        audiblePositionMs = clamped;
        stablePlaybackMs = 0L;
        seekEpoch.incrementAndGet();
        flushRequested.set(true);
    }

    /**
     * Registers a seek to be executed only after the track has connected to a working client and
     * produced its first decoded audio frame, preventing {@code YoutubeAudioTrack}'s
     * {@code BAD_STREAM_POSITION_THRESHOLD_MS} guard from aborting client fallback on initial connect.
     */
    void notifyDeferredSeek(long targetPositionMs, Runnable seekAction) {
        long clamped = Math.max(0L, targetPositionMs);
        deferredSeekTargetMs = clamped;
        deferredSeekAction = seekAction;
        lastDeferredSeekTriggeredAtMs = 0L;
        deferredSeekTriggers = 0;
        pendingSeekMs = clamped;
        pendingSeekSetAtMs = System.currentTimeMillis();
        audiblePositionMs = clamped;
        stablePlaybackMs = 0L;
        seekEpoch.incrementAndGet();
        flushRequested.set(true);
    }

    boolean hasUnfiredDeferredSeek() {
        return deferredSeekAction != null && deferredSeekTriggers == 0;
    }

    void resetAudiblePosition(long positionMs) {
        long clamped = Math.max(0L, positionMs);
        deferredSeekAction = null;
        deferredSeekTargetMs = -1L;
        lastDeferredSeekTriggeredAtMs = 0L;
        deferredSeekTriggers = 0;
        pendingSeekMs = -1L;
        audiblePositionMs = clamped;
        stablePlaybackMs = 0L;
        seekEpoch.incrementAndGet();
    }

    /**
     * Returns how many milliseconds of uninterrupted post-seek audio have been queued to OpenAL.
     */
    long getStablePlaybackMs() {
        return stablePlaybackMs;
    }

    /**
     * Returns the exact audible playback timestamp in milliseconds, or {@code -1L} if no audio has played yet.
     */
    long getAudiblePositionMs() {
        return audiblePositionMs;
    }

    void close() {
        running.set(false);
        wake();
        Thread t = streamThread;
        streamThread = null;
        if (t != null) {
            t.interrupt();
            if (t != Thread.currentThread()) {
                try {
                    t.join(150L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void streamLoop() {
        int sourceId = 0;
        int[] buffers = new int[NUM_BUFFERS];
        boolean[] bufferInUse = new boolean[NUM_BUFFERS];
        Deque<QueuedChunk> queuedChunks = new ArrayDeque<>(NUM_BUFFERS);
        boolean alInitialized = false;
        long observedContext = 0L;

        ByteBuffer pcmScratch = MemoryUtil.memAlloc(BUFFER_BYTES);
        ByteBuffer frameCopyBuf = ByteBuffer.allocate(FRAME_BYTES);
        MutableAudioFrame mutableFrame = new MutableAudioFrame();
        mutableFrame.setBuffer(frameCopyBuf);
        try {
            while (running.get()) {
                long ctx = safeCurrentContext();
                if (ctx == 0L) {
                    alInitialized = false;
                    sourceId = 0;
                    queuedChunks.clear();
                    sleepQuietly(100L);
                    continue;
                }

                if (!alInitialized || ctx != observedContext || !AL10.alIsSource(sourceId)) {
                    if (alInitialized && ctx == observedContext) {
                        cleanupAl(sourceId, buffers);
                    }
                    AL10.alGetError(); // clear stale error
                    sourceId = AL10.alGenSources();
                    if (sourceId == 0 || AL10.alGetError() != AL10.AL_NO_ERROR) {
                        sourceId = 0;
                        alInitialized = false;
                        sleepQuietly(200L);
                        continue;
                    }
                    AL10.alGenBuffers(buffers);
                    if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                        cleanupAl(sourceId, buffers);
                        sourceId = 0;
                        alInitialized = false;
                        sleepQuietly(200L);
                        continue;
                    }
                    for (int i = 0; i < NUM_BUFFERS; i++) {
                        bufferInUse[i] = false;
                    }
                    queuedChunks.clear();
                    AL10.alSourcei(sourceId, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                    AL10.alSource3f(sourceId, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
                    AL10.alSourcef(sourceId, AL10.AL_ROLLOFF_FACTOR, 0.0F);
                    AL10.alSourcef(sourceId, AL10.AL_PITCH, 1.0F);
                    AL10.alSourcef(sourceId, AL10.AL_GAIN, effectiveGain());
                    enableDirectStereoChannels(sourceId);
                    observedContext = ctx;
                    alInitialized = true;
                }

                if (flushRequested.compareAndSet(true, false)) {
                    AL10.alSourceStop(sourceId);
                    unqueueAll(sourceId, buffers, bufferInUse);
                    queuedChunks.clear();
                }

                AL10.alSourcef(sourceId, AL10.AL_GAIN, effectiveGain());

                // Reclaim finished OpenAL buffers FIRST so AL_SEC_OFFSET is relative to the current head buffer
                int processed = AL10.alGetSourcei(sourceId, AL10.AL_BUFFERS_PROCESSED);
                while (processed-- > 0) {
                    int reclaimed = AL10.alSourceUnqueueBuffers(sourceId);
                    markBufferFree(reclaimed, buffers, bufferInUse);
                    removeQueuedChunk(queuedChunks, reclaimed);
                }

                updateAudibleClock(sourceId, queuedChunks);

                if (player.isPaused() || player.getPlayingTrack() == null) {
                    int state = AL10.alGetSourcei(sourceId, AL10.AL_SOURCE_STATE);
                    if (state == AL10.AL_PLAYING) {
                        AL10.alSourcePause(sourceId);
                    }
                    synchronized (wakeLock) {
                        if (running.get() && !flushRequested.get()
                                && (player.isPaused() || player.getPlayingTrack() == null)) {
                            try {
                                wakeLock.wait(250L);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                break;
                            }
                        }
                    }
                    continue;
                }

                int freeSlot = findFreeBufferSlot(bufferInUse);
                if (freeSlot < 0) {
                    ensurePlaying(sourceId);
                    sleepQuietly(10L);
                    continue;
                }

                long epochBeforeRead = seekEpoch.get();
                FilledChunk filled = fillPcmChunk(pcmScratch, mutableFrame, frameCopyBuf, epochBeforeRead);
                if (filled.byteCount() > 0) {
                    if (seekEpoch.get() != epochBeforeRead || flushRequested.get()) {
                        continue;
                    }
                    // Execute deferred initial seek once a working client actually starts producing frames
                    Runnable pendingAction = deferredSeekAction;
                    long defTarget = deferredSeekTargetMs;
                    if (pendingAction != null && defTarget > 1500L) {
                        long tc = filled.startTimecodeMs();
                        if (tc >= 0L && Math.abs(tc - defTarget) <= 4500L) {
                            deferredSeekAction = null;
                            deferredSeekTargetMs = -1L;
                            pendingSeekMs = -1L;
                        } else if (deferredSeekTriggers == 0
                                || (tc >= 0L && tc < 2500L && deferredSeekTriggers < 3
                                && System.currentTimeMillis() - lastDeferredSeekTriggeredAtMs >= 1200L)) {
                            deferredSeekTriggers++;
                            lastDeferredSeekTriggeredAtMs = System.currentTimeMillis();
                            pendingSeekSetAtMs = System.currentTimeMillis();
                            try {
                                pendingAction.run();
                            } catch (Throwable ignored) {
                            }
                            sleepQuietly(5L);
                            continue;
                        }
                    }

                    // If a seek is pending, drop any stale pre-seek frames that slipped through before seek took effect
                    long seekTarget = pendingSeekMs;
                    if (seekTarget >= 0L && filled.startTimecodeMs() >= 0L) {
                        long elapsedSinceSeek = System.currentTimeMillis() - pendingSeekSetAtMs;
                        if (Math.abs(filled.startTimecodeMs() - seekTarget) <= 4500L || elapsedSinceSeek > 6000L) {
                            pendingSeekMs = -1L;
                            deferredSeekAction = null;
                            deferredSeekTargetMs = -1L;
                        } else {
                            // Still stale pre-seek frame; discard without queueing to OpenAL
                            sleepQuietly(2L);
                            continue;
                        }
                    }

                    pcmScratch.position(0);
                    pcmScratch.limit(filled.byteCount());
                    int bufId = buffers[freeSlot];
                    AL10.alBufferData(bufId, AL10.AL_FORMAT_STEREO16, pcmScratch, LavaPlayerEngine.SAMPLE_RATE);
                    AL10.alSourceQueueBuffers(sourceId, bufId);
                    bufferInUse[freeSlot] = true;
                    queuedChunks.addLast(new QueuedChunk(bufId, filled.startTimecodeMs(), filled.durationMs()));
                    if (pendingSeekMs < 0L) {
                        stablePlaybackMs += filled.durationMs();
                    }
                    ensurePlaying(sourceId);
                    updateAudibleClock(sourceId, queuedChunks);
                } else {
                    ensurePlaying(sourceId);
                    sleepQuietly(12L);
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

    private void updateAudibleClock(int sourceId, Deque<QueuedChunk> queuedChunks) {
        if (pendingSeekMs >= 0L) {
            if (!player.isPaused() && System.currentTimeMillis() - pendingSeekSetAtMs > 5500L) {
                pendingSeekMs = -1L;
            } else {
                audiblePositionMs = pendingSeekMs;
                return;
            }
        }
        QueuedChunk head = queuedChunks.peekFirst();
        if (head == null || head.startTimecodeMs() < 0L) {
            return;
        }
        float secOffset = AL10.alGetSourcef(sourceId, AL11.AL_SEC_OFFSET);
        long offsetMs = 0L;
        if (Float.isFinite(secOffset) && secOffset > 0.0F) {
            offsetMs = Math.min(head.durationMs(), Math.round(secOffset * 1000.0F));
        }
        audiblePositionMs = Math.max(0L, head.startTimecodeMs() + offsetMs);
    }

    private FilledChunk fillPcmChunk(ByteBuffer dst,
                                     MutableAudioFrame mutableFrame,
                                     ByteBuffer frameCopyBuf,
                                     long expectedEpoch) {
        dst.clear();
        int totalBytes = 0;
        long firstTimecode = -1L;
        for (int i = 0; i < FRAMES_PER_BUFFER; i++) {
            if (!running.get() || flushRequested.get() || seekEpoch.get() != expectedEpoch || player.isPaused()) {
                break;
            }
            frameCopyBuf.clear();
            if (!player.provide(mutableFrame)) {
                break;
            }
            int len = mutableFrame.getDataLength();
            if (len <= 0) {
                continue;
            }
            if (totalBytes + len > dst.capacity()) {
                break;
            }
            if (firstTimecode < 0L) {
                long tc = mutableFrame.getTimecode();
                if (tc >= 0L) {
                    firstTimecode = tc;
                }
            }
            frameCopyBuf.position(0);
            frameCopyBuf.limit(len);
            dst.put(frameCopyBuf);
            totalBytes += len;
        }
        long durationMs = totalBytes > 0
                ? ((long) (totalBytes / BYTES_PER_SAMPLE_FRAME) * 1000L) / LavaPlayerEngine.SAMPLE_RATE
                : 0L;
        return new FilledChunk(totalBytes, firstTimecode, durationMs);
    }

    private float effectiveGain() {
        return (muted || player.isPaused()) ? 0.0F : volume;
    }

    private static void removeQueuedChunk(Deque<QueuedChunk> queue, int bufferId) {
        QueuedChunk first = queue.peekFirst();
        if (first != null && first.bufferId() == bufferId) {
            queue.pollFirst();
            return;
        }
        Iterator<QueuedChunk> it = queue.iterator();
        while (it.hasNext()) {
            if (it.next().bufferId() == bufferId) {
                it.remove();
                return;
            }
        }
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

    private static void enableDirectStereoChannels(int sourceId) {
        try {
            if (AL10.alIsExtensionPresent("AL_SOFT_direct_channels_remix")) {
                AL10.alSourcei(sourceId, SOFTDirectChannels.AL_DIRECT_CHANNELS_SOFT,
                        SOFTDirectChannelsRemix.AL_REMIX_UNMATCHED_SOFT);
                AL10.alGetError();
            } else if (AL10.alIsExtensionPresent("AL_SOFT_direct_channels")) {
                AL10.alSourcei(sourceId, SOFTDirectChannels.AL_DIRECT_CHANNELS_SOFT, AL10.AL_TRUE);
                AL10.alGetError();
            }
        } catch (Throwable ignored) {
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
