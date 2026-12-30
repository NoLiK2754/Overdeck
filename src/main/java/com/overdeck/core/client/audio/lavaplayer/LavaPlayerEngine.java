package com.overdeck.core.client.audio.lavaplayer;

import com.sedmelluq.discord.lavaplayer.format.Pcm16AudioDataFormat;
import com.sedmelluq.discord.lavaplayer.player.AudioConfiguration;
import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManagers;
import dev.lavalink.youtube.YoutubeAudioSourceManager;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteOrder;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Shared client-side singleton managing the LavaPlayer {@link AudioPlayerManager}
 * configured with {@code lavalink-devs/youtube-source} and standard remote HTTP/audio sources,
 * outputting 48 kHz 16-bit native-endian stereo PCM for {@link OpenAlStreamSink}.
 */
public final class LavaPlayerEngine {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");

    public static final int SAMPLE_RATE = 48_000;
    public static final int CHANNELS = 2;
    public static final int FRAME_SAMPLE_COUNT = 960; // 20 ms at 48 kHz

    private static final AtomicBoolean INIT_ATTEMPTED = new AtomicBoolean(false);
    @Nullable
    private static volatile AudioPlayerManager manager;
    private static volatile boolean available = false;

    private LavaPlayerEngine() {
    }

    public static boolean init() {
        if (INIT_ATTEMPTED.compareAndSet(false, true)) {
            try {
                DefaultAudioPlayerManager pm = new DefaultAudioPlayerManager();
                boolean bigEndian = (ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN);
                pm.getConfiguration().setOutputFormat(
                        new Pcm16AudioDataFormat(CHANNELS, SAMPLE_RATE, FRAME_SAMPLE_COUNT, bigEndian));
                pm.getConfiguration().setResamplingQuality(AudioConfiguration.ResamplingQuality.MEDIUM);
                pm.getConfiguration().setOpusEncodingQuality(AudioConfiguration.OPUS_QUALITY_MAX);
                pm.setFrameBufferDuration(2500);
                pm.setItemLoaderThreadPoolSize(4);

                YoutubeAudioSourceManager ytSource = new YoutubeAudioSourceManager(true);
                pm.registerSourceManager(ytSource);

                // Register Bandcamp, SoundCloud, Twitch, Vimeo, direct HTTP streams, etc.
                // Exclude LavaPlayer's deprecated built-in YouTube source.
                @SuppressWarnings("deprecation")
                Class<? extends AudioSourceManager> legacyYoutubeClass =
                        com.sedmelluq.discord.lavaplayer.source.youtube.YoutubeAudioSourceManager.class;
                AudioSourceManagers.registerRemoteSources(pm, legacyYoutubeClass);

                manager = pm;
                available = true;
                LOGGER.info("Initialized Overdeck LavaPlayer + youtube-source OpenAL audio engine");
            } catch (Throwable t) {
                manager = null;
                available = false;
                LOGGER.warn("Failed to initialize LavaPlayer audio engine: {}", t.toString());
            }
        }
        return available;
    }

    public static boolean isAvailable() {
        return available && manager != null;
    }

    @Nullable
    public static AudioPlayer createPlayer() {
        if (!init()) {
            return null;
        }
        AudioPlayerManager pm = manager;
        if (pm == null) {
            return null;
        }
        return pm.createPlayer();
    }

    @Nullable
    public static Future<Void> loadItem(String identifier, AudioLoadResultHandler handler) {
        if (!init()) {
            return null;
        }
        AudioPlayerManager pm = manager;
        if (pm == null) {
            return null;
        }
        return pm.loadItem(identifier, handler);
    }

    public static void shutdown() {
        AudioPlayerManager pm = manager;
        manager = null;
        available = false;
        INIT_ATTEMPTED.set(false);
        if (pm != null) {
            try {
                pm.shutdown();
            } catch (Throwable ignored) {
            }
        }
    }
}
