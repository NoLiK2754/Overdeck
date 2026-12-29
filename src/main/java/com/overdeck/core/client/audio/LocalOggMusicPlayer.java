package com.overdeck.core.client.audio;

import com.overdeck.OverdeckMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Optional;

/**
 * Lightweight seekable OGG Vorbis player for the built-in table theme ({@code village_theme.ogg}).
 * Decodes once via LWJGL {@link STBVorbis} and streams 16-bit PCM to a JDK {@link SourceDataLine}
 * with live volume scaling, exact time/duration reporting, pause/resume, instant seek, and looping.
 */
public final class LocalOggMusicPlayer {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");
    private static final ResourceLocation THEME_RESOURCE =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "sounds/music/village_theme.ogg");
    private static final String THEME_CLASSPATH = "/assets/overdeck/sounds/music/village_theme.ogg";
    private static final long FALLBACK_DURATION_MS = 45_100L;
    private static final int CHUNK_FRAMES = 1024;
    private static final int LINE_BUFFER_BYTES = 16_384;

    private static final Object LOCK = new Object();

    @Nullable
    private static volatile short[] pcmSamples;
    private static volatile int sampleRate = 44_100;
    private static volatile int channels = 2;
    private static volatile int totalFrames = 0;
    private static volatile boolean decodeStarted = false;
    private static volatile boolean decodeFailed = false;

    private static volatile boolean paused = true;
    private static volatile float volume = 0.10F;
    private static volatile int frameCursor = 0;
    private static volatile long seekEpoch = 0L;
    private static volatile boolean shutdown = false;

    @Nullable
    private static Thread playbackThread;

    private LocalOggMusicPlayer() {
    }

    public static void preloadAsync() {
        synchronized (LOCK) {
            if (decodeStarted || pcmSamples != null || decodeFailed) {
                return;
            }
            decodeStarted = true;
        }
        Thread loader = new Thread(LocalOggMusicPlayer::decodeTheme, "overdeck-local-music-loader");
        loader.setDaemon(true);
        loader.start();
    }

    public static void setVolume(float vol) {
        synchronized (LOCK) {
            volume = Mth.clamp(vol, 0.0F, 1.0F);
            LOCK.notifyAll();
        }
    }

    public static void applyControl(boolean targetPaused, long positionMs, boolean forceSeek) {
        if (!targetPaused) {
            preloadAsync();
        }
        synchronized (LOCK) {
            boolean wasPaused = paused;
            paused = targetPaused;
            if (positionMs >= 0L) {
                long currentMs = getTimeMsLocked();
                boolean shouldSeek = forceSeek
                        || (wasPaused != targetPaused && Math.abs(currentMs - positionMs) > 1500L);
                if (shouldSeek) {
                    setCursorMsLocked(positionMs);
                }
            }
            if (!paused && !decodeFailed) {
                ensureThreadStartedLocked();
            }
            LOCK.notifyAll();
        }
    }

    public static void pauseLocally() {
        synchronized (LOCK) {
            paused = true;
            LOCK.notifyAll();
        }
    }

    public static void stop() {
        synchronized (LOCK) {
            paused = true;
            frameCursor = 0;
            seekEpoch++;
            LOCK.notifyAll();
        }
    }

    public static void release() {
        Thread toInterrupt;
        synchronized (LOCK) {
            paused = true;
            frameCursor = 0;
            seekEpoch++;
            shutdown = true;
            toInterrupt = playbackThread;
            playbackThread = null;
            LOCK.notifyAll();
        }
        if (toInterrupt != null) {
            toInterrupt.interrupt();
        }
    }

    public static boolean isPaused() {
        return paused;
    }

    public static long getDurationMs() {
        int frames = totalFrames;
        int sr = sampleRate;
        if (frames <= 0 || sr <= 0) {
            return FALLBACK_DURATION_MS;
        }
        return (frames * 1000L) / sr;
    }

    public static long getTimeMs() {
        synchronized (LOCK) {
            return getTimeMsLocked();
        }
    }

    private static long getTimeMsLocked() {
        int frames = totalFrames;
        int sr = sampleRate;
        if (frames <= 0 || sr <= 0) {
            return 0L;
        }
        int cursor = Math.max(0, Math.min(frameCursor, frames));
        return (cursor * 1000L) / sr;
    }

    private static void setCursorMsLocked(long positionMs) {
        long clampedMs = Math.max(0L, positionMs);
        int sr = sampleRate;
        int frames = totalFrames;
        if (frames > 0 && sr > 0) {
            long targetFrame = (clampedMs * sr) / 1000L;
            frameCursor = (int) (targetFrame % frames);
        } else {
            long fallbackFrame = (clampedMs * sr) / 1000L;
            frameCursor = (int) Math.min(Integer.MAX_VALUE, fallbackFrame);
        }
        seekEpoch++;
    }

    private static void ensureThreadStartedLocked() {
        if (playbackThread != null && playbackThread.isAlive()) {
            return;
        }
        shutdown = false;
        Thread t = new Thread(LocalOggMusicPlayer::playbackLoop, "overdeck-local-music");
        t.setDaemon(true);
        playbackThread = t;
        t.start();
    }

    private static void decodeTheme() {
        byte[] bytes = readThemeBytes();
        if (bytes == null || bytes.length == 0) {
            synchronized (LOCK) {
                decodeFailed = true;
                LOCK.notifyAll();
            }
            return;
        }

        ByteBuffer encoded = null;
        IntBuffer errorBuf = null;
        ShortBuffer chunkBuf = null;
        STBVorbisInfo info = null;
        long decoder = 0L;
        try {
            encoded = MemoryUtil.memAlloc(bytes.length);
            encoded.put(bytes).flip();
            errorBuf = MemoryUtil.memAllocInt(1);
            decoder = STBVorbis.stb_vorbis_open_memory(encoded, errorBuf, null);
            if (decoder == 0L) {
                LOGGER.warn("Failed to open village_theme.ogg via STBVorbis (error={})", errorBuf.get(0));
                synchronized (LOCK) {
                    decodeFailed = true;
                    LOCK.notifyAll();
                }
                return;
            }

            info = STBVorbisInfo.malloc();
            STBVorbis.stb_vorbis_get_info(decoder, info);
            int ch = Math.max(1, info.channels());
            int sr = Math.max(8_000, info.sample_rate());
            int estFrames = Math.max(0, STBVorbis.stb_vorbis_stream_length_in_samples(decoder));

            int capacitySamples = estFrames > 0 ? (estFrames + 4096) * ch : sr * ch * 60;
            short[] pcm = new short[capacitySamples];
            int writeSamples = 0;

            int chunkFrames = 4096;
            chunkBuf = MemoryUtil.memAllocShort(chunkFrames * ch);
            while (true) {
                chunkBuf.clear();
                int decodedFrames = STBVorbis.stb_vorbis_get_samples_short_interleaved(decoder, ch, chunkBuf);
                if (decodedFrames <= 0) {
                    break;
                }
                int countSamples = decodedFrames * ch;
                if (writeSamples + countSamples > pcm.length) {
                    int newLen = Math.max(pcm.length * 2, writeSamples + countSamples);
                    short[] grown = new short[newLen];
                    System.arraycopy(pcm, 0, grown, 0, writeSamples);
                    pcm = grown;
                }
                chunkBuf.position(0);
                chunkBuf.get(pcm, writeSamples, countSamples);
                writeSamples += countSamples;
            }

            if (writeSamples <= 0) {
                synchronized (LOCK) {
                    decodeFailed = true;
                    LOCK.notifyAll();
                }
                return;
            }

            if (writeSamples != pcm.length) {
                short[] exact = new short[writeSamples];
                System.arraycopy(pcm, 0, exact, 0, writeSamples);
                pcm = exact;
            }

            int frames = writeSamples / ch;
            synchronized (LOCK) {
                channels = ch;
                sampleRate = sr;
                totalFrames = frames;
                pcmSamples = pcm;
                if (frameCursor >= frames) {
                    frameCursor = frames > 0 ? frameCursor % frames : 0;
                }
                LOCK.notifyAll();
            }
        } catch (Throwable t) {
            LOGGER.warn("Error decoding village_theme.ogg: {}", t.toString());
            synchronized (LOCK) {
                decodeFailed = true;
                LOCK.notifyAll();
            }
        } finally {
            if (decoder != 0L) {
                STBVorbis.stb_vorbis_close(decoder);
            }
            if (info != null) {
                info.free();
            }
            if (chunkBuf != null) {
                MemoryUtil.memFree(chunkBuf);
            }
            if (errorBuf != null) {
                MemoryUtil.memFree(errorBuf);
            }
            if (encoded != null) {
                MemoryUtil.memFree(encoded);
            }
        }
    }

    @Nullable
    private static byte[] readThemeBytes() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getResourceManager() != null) {
                Optional<Resource> res = mc.getResourceManager().getResource(THEME_RESOURCE);
                if (res.isPresent()) {
                    try (InputStream in = res.get().open()) {
                        return in.readAllBytes();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try (InputStream in = LocalOggMusicPlayer.class.getResourceAsStream(THEME_CLASSPATH)) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (Throwable t) {
            LOGGER.warn("Could not read built-in music resource: {}", t.toString());
        }
        return null;
    }

    private static void playbackLoop() {
        SourceDataLine line = null;
        int lineSampleRate = -1;
        int lineChannels = -1;
        long observedSeekEpoch = -1L;
        byte[] outBuf = new byte[0];

        try {
            while (true) {
                short[] pcm;
                int ch;
                int sr;
                int frames;
                float vol;
                int cursor;
                long epoch;

                synchronized (LOCK) {
                    while (!shutdown && (paused || volume <= 0.001F || pcmSamples == null)) {
                        if (line != null) {
                            closeLine(line);
                            line = null;
                        }
                        if (decodeFailed) {
                            return;
                        }
                        LOCK.wait();
                    }
                    if (shutdown) {
                        return;
                    }
                    pcm = pcmSamples;
                    ch = channels;
                    sr = sampleRate;
                    frames = totalFrames;
                    vol = volume;
                    cursor = frameCursor;
                    epoch = seekEpoch;
                }

                if (pcm == null || frames <= 0) {
                    continue;
                }

                if (line == null || lineSampleRate != sr || lineChannels != ch) {
                    if (line != null) {
                        closeLine(line);
                    }
                    AudioFormat format = new AudioFormat(sr, 16, ch, true, false);
                    try {
                        line = AudioSystem.getSourceDataLine(format);
                        line.open(format, LINE_BUFFER_BYTES);
                        line.start();
                        lineSampleRate = sr;
                        lineChannels = ch;
                        observedSeekEpoch = epoch;
                    } catch (Throwable t) {
                        LOGGER.warn("Could not open audio line for local table music: {}", t.toString());
                        synchronized (LOCK) {
                            paused = true;
                            LOCK.notifyAll();
                        }
                        continue;
                    }
                }

                if (observedSeekEpoch != epoch) {
                    line.flush();
                    observedSeekEpoch = epoch;
                }

                int framesToWrite = Math.min(CHUNK_FRAMES, frames - cursor);
                if (framesToWrite <= 0) {
                    synchronized (LOCK) {
                        frameCursor = 0;
                    }
                    continue;
                }

                int sampleCount = framesToWrite * ch;
                int byteCount = sampleCount * 2;
                if (outBuf.length < byteCount) {
                    outBuf = new byte[byteCount];
                }

                int srcIdx = cursor * ch;
                for (int i = 0; i < sampleCount; i++) {
                    int scaled = Math.round(pcm[srcIdx + i] * vol);
                    if (scaled > Short.MAX_VALUE) {
                        scaled = Short.MAX_VALUE;
                    } else if (scaled < Short.MIN_VALUE) {
                        scaled = Short.MIN_VALUE;
                    }
                    int outIdx = i * 2;
                    outBuf[outIdx] = (byte) (scaled & 0xFF);
                    outBuf[outIdx + 1] = (byte) ((scaled >>> 8) & 0xFF);
                }

                line.write(outBuf, 0, byteCount);

                synchronized (LOCK) {
                    if (seekEpoch == epoch) {
                        int nextCursor = cursor + framesToWrite;
                        if (nextCursor >= frames) {
                            nextCursor = 0;
                        }
                        frameCursor = nextCursor;
                    }
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            LOGGER.warn("Local table music playback stopped unexpectedly: {}", t.toString());
        } finally {
            if (line != null) {
                closeLine(line);
            }
            synchronized (LOCK) {
                if (playbackThread == Thread.currentThread()) {
                    playbackThread = null;
                }
            }
        }
    }

    private static void closeLine(SourceDataLine line) {
        try {
            line.stop();
        } catch (Throwable ignored) {
        }
        try {
            line.flush();
        } catch (Throwable ignored) {
        }
        try {
            line.close();
        } catch (Throwable ignored) {
        }
    }
}
