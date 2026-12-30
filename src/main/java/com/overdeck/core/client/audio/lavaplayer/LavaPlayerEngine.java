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
import dev.lavalink.youtube.clients.Android;
import dev.lavalink.youtube.clients.AndroidMusic;
import dev.lavalink.youtube.clients.AndroidVr;
import dev.lavalink.youtube.clients.Ios;
import dev.lavalink.youtube.clients.MWeb;
import dev.lavalink.youtube.clients.Music;
import dev.lavalink.youtube.clients.Tv;
import dev.lavalink.youtube.clients.TvHtml5Simply;
import dev.lavalink.youtube.clients.Web;
import dev.lavalink.youtube.clients.WebEmbedded;
import dev.lavalink.youtube.clients.skeleton.Client;
import org.apache.http.client.config.RequestConfig;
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
    private static final int HTTP_TIMEOUT_MS = 12_000;

    private static final AtomicBoolean INIT_ATTEMPTED = new AtomicBoolean(false);
    @Nullable
    private static volatile AudioPlayerManager manager;
    @Nullable
    private static volatile AudioPlayerManager fallbackManager;
    private static volatile boolean available = false;

    private LavaPlayerEngine() {
    }

    private static DefaultAudioPlayerManager buildManager(Client... ytClients) {
        DefaultAudioPlayerManager pm = new DefaultAudioPlayerManager();
        boolean bigEndian = (ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN);
        pm.getConfiguration().setOutputFormat(
                new Pcm16AudioDataFormat(CHANNELS, SAMPLE_RATE, FRAME_SAMPLE_COUNT, bigEndian));
        pm.getConfiguration().setResamplingQuality(AudioConfiguration.ResamplingQuality.MEDIUM);
        pm.getConfiguration().setOpusEncodingQuality(AudioConfiguration.OPUS_QUALITY_MAX);
        pm.setFrameBufferDuration(1000);
        pm.setItemLoaderThreadPoolSize(4);

        YoutubeAudioSourceManager ytSource = new YoutubeAudioSourceManager(true, ytClients);
        ytSource.getHttpInterfaceManager().configureRequests(config -> RequestConfig.copy(config)
                .setConnectTimeout(HTTP_TIMEOUT_MS)
                .setSocketTimeout(HTTP_TIMEOUT_MS)
                .setConnectionRequestTimeout(HTTP_TIMEOUT_MS)
                .build());
        pm.registerSourceManager(ytSource);

        // Register Bandcamp, SoundCloud, Twitch, Vimeo, direct HTTP streams, etc.
        // Exclude LavaPlayer's deprecated built-in YouTube source.
        @SuppressWarnings("deprecation")
        Class<? extends AudioSourceManager> legacyYoutubeClass =
                com.sedmelluq.discord.lavaplayer.source.youtube.YoutubeAudioSourceManager.class;
        AudioSourceManagers.registerRemoteSources(pm, legacyYoutubeClass);

        pm.setHttpRequestConfigurator(config -> RequestConfig.copy(config)
                .setConnectTimeout(HTTP_TIMEOUT_MS)
                .setSocketTimeout(HTTP_TIMEOUT_MS)
                .setConnectionRequestTimeout(HTTP_TIMEOUT_MS)
                .build());
        return pm;
    }

    public static boolean init() {
        if (INIT_ATTEMPTED.compareAndSet(false, true)) {
            try {
                manager = buildManager(
                        new Android(),
                        new Ios(),
                        new AndroidVr(),
                        new Tv(),
                        new TvHtml5Simply(),
                        new MWeb(),
                        new AndroidMusic(),
                        new Web(),
                        new WebEmbedded(),
                        new Music()
                );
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

    @Nullable
    private static synchronized AudioPlayerManager getOrCreateFallbackManager() {
        if (!init()) {
            return null;
        }
        if (fallbackManager == null) {
            try {
                // Prioritize IOS (seek-friendly M4A/MP4) & non-Android clients when Android rejects Range seeks with 403
                fallbackManager = buildManager(
                        new Ios(),
                        new AndroidVr(),
                        new Tv(),
                        new TvHtml5Simply(),
                        new MWeb(),
                        new Web(),
                        new WebEmbedded(),
                        new Android(),
                        new AndroidMusic(),
                        new Music()
                );
            } catch (Throwable t) {
                LOGGER.warn("Failed to initialize LavaPlayer fallback manager: {}", t.toString());
                return manager;
            }
        }
        return fallbackManager;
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

    @Nullable
    public static Future<Void> loadItemFallback(String identifier, AudioLoadResultHandler handler) {
        AudioPlayerManager pm = getOrCreateFallbackManager();
        if (pm == null) {
            return null;
        }
        return pm.loadItem(identifier, handler);
    }

    public static void shutdown() {
        AudioPlayerManager pm = manager;
        AudioPlayerManager fb = fallbackManager;
        manager = null;
        fallbackManager = null;
        available = false;
        INIT_ATTEMPTED.set(false);
        if (pm != null) {
            try {
                pm.shutdown();
            } catch (Throwable ignored) {
            }
        }
        if (fb != null) {
            try {
                fb.shutdown();
            } catch (Throwable ignored) {
            }
        }
    }
}
