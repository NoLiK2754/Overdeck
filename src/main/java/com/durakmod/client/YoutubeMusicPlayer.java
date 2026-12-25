package com.durakmod.client;

import com.sedmelluq.discord.lavaplayer.format.AudioDataFormat;
import com.sedmelluq.discord.lavaplayer.format.StandardAudioDataFormats;
import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioPlaylist;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.playback.AudioFrame;
import dev.lavalink.youtube.YoutubeAudioSourceManager;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client-only streaming YouTube audio player backed by LavaPlayer + Lavalink YouTube source manager.
 * Outputs decoded 48 kHz 16-bit signed stereo PCM directly to a Java {@link SourceDataLine}.
 */
public final class YoutubeMusicPlayer {
    public enum Status {
        IDLE,
        LOADING,
        PLAYING,
        ERROR
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("durakmod");
    private static final AudioDataFormat PCM_FORMAT = StandardAudioDataFormats.COMMON_PCM_S16_LE;
    private static final AudioFormat JAVA_AUDIO_FORMAT =
            new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, 48000, 16, 2, 4, 48000, false);

    private static final AtomicInteger GENERATION = new AtomicInteger(0);
    private static volatile Status status = Status.IDLE;
    private static volatile String currentTitle = "";
    private static volatile String errorDetail = "";
    private static volatile float targetVolume = 0.45F;

    @Nullable
    private static AudioPlayerManager playerManager;
    @Nullable
    private static volatile AudioPlayer activePlayer;

    private YoutubeMusicPlayer() {
    }

    public static Status getStatus() {
        return status;
    }

    public static boolean isIdle() {
        return status == Status.IDLE;
    }

    public static String getCurrentTitle() {
        return currentTitle;
    }

    public static String getErrorDetail() {
        return errorDetail;
    }

    public static void setVolume(float volume) {
        targetVolume = Mth.clamp(volume, 0.0F, 1.0F);
        AudioPlayer p = activePlayer;
        if (p != null) {
            p.setVolume(Math.round(targetVolume * 100.0F));
        }
    }

    public static void stop() {
        GENERATION.incrementAndGet();
        AudioPlayer p = activePlayer;
        activePlayer = null;
        if (p != null) {
            try {
                p.stopTrack();
                p.destroy();
            } catch (Throwable ignored) {
            }
        }
        status = Status.IDLE;
        currentTitle = "";
        errorDetail = "";
    }

    public static void play(int trackId,
                            String youtubeUrl,
                            long startedAtEpochMs,
                            float initialVolume,
                            @Nullable Runnable onFatalFallback) {
        int myGen = GENERATION.incrementAndGet();
        targetVolume = Mth.clamp(initialVolume, 0.0F, 1.0F);

        AudioPlayer prev = activePlayer;
        activePlayer = null;
        if (prev != null) {
            try {
                prev.stopTrack();
                prev.destroy();
            } catch (Throwable ignored) {
            }
        }

        status = Status.LOADING;
        currentTitle = "";
        errorDetail = "";

        Thread worker = new Thread(() -> runStream(myGen, youtubeUrl, startedAtEpochMs, onFatalFallback),
                "Durak-YT-Audio-" + trackId);
        worker.setDaemon(true);
        worker.start();
    }

    private static synchronized AudioPlayerManager getOrCreateManager() {
        if (playerManager == null) {
            DefaultAudioPlayerManager mgr = new DefaultAudioPlayerManager();
            mgr.getConfiguration().setOutputFormat(PCM_FORMAT);
            mgr.registerSourceManager(new YoutubeAudioSourceManager(true));
            playerManager = mgr;
        }
        return playerManager;
    }

    private static void runStream(int myGen,
                                  String youtubeUrl,
                                  long startedAtEpochMs,
                                  @Nullable Runnable onFatalFallback) {
        AudioPlayer player = null;
        SourceDataLine line = null;
        try {
            AudioPlayerManager mgr = getOrCreateManager();
            if (GENERATION.get() != myGen) {
                return;
            }

            CompletableFuture<AudioTrack> trackFuture = new CompletableFuture<>();
            mgr.loadItem(youtubeUrl, new AudioLoadResultHandler() {
                @Override
                public void trackLoaded(AudioTrack track) {
                    trackFuture.complete(track);
                }

                @Override
                public void playlistLoaded(AudioPlaylist playlist) {
                    AudioTrack selected = playlist.getSelectedTrack();
                    if (selected == null && !playlist.getTracks().isEmpty()) {
                        selected = playlist.getTracks().get(0);
                    }
                    if (selected != null) {
                        trackFuture.complete(selected);
                    } else {
                        trackFuture.completeExceptionally(new RuntimeException("Empty playlist"));
                    }
                }

                @Override
                public void noMatches() {
                    trackFuture.completeExceptionally(new RuntimeException("No YouTube track found"));
                }

                @Override
                public void loadFailed(FriendlyException exception) {
                    trackFuture.completeExceptionally(exception);
                }
            });

            AudioTrack loadedTrack = trackFuture.get(15, TimeUnit.SECONDS);
            if (GENERATION.get() != myGen) {
                return;
            }

            String title = loadedTrack.getInfo().title != null ? loadedTrack.getInfo().title : youtubeUrl;
            currentTitle = title;

            DataLine.Info info = new DataLine.Info(SourceDataLine.class, JAVA_AUDIO_FORMAT);
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(JAVA_AUDIO_FORMAT, 16384);
            line.start();

            player = mgr.createPlayer();
            player.setVolume(Math.round(targetVolume * 100.0F));
            activePlayer = player;

            AudioTrack templateTrack = loadedTrack.makeClone();
            long elapsedMs = Math.max(0L, System.currentTimeMillis() - startedAtEpochMs);
            if (loadedTrack.isSeekable() && loadedTrack.getDuration() > 0L) {
                loadedTrack.setPosition(elapsedMs % loadedTrack.getDuration());
            }

            player.playTrack(loadedTrack);
            status = Status.PLAYING;

            boolean trackHasStarted = false;
            while (GENERATION.get() == myGen) {
                AudioFrame frame = player.provide(50, TimeUnit.MILLISECONDS);
                if (frame != null) {
                    trackHasStarted = true;
                    byte[] pcm = frame.getData();
                    if (pcm != null && pcm.length > 0) {
                        line.write(pcm, 0, pcm.length);
                    }
                } else if (player.getPlayingTrack() == null) {
                    if (!trackHasStarted) {
                        throw new IllegalStateException("Audio stream ended before producing frames");
                    }
                    // Seamlessly loop the YouTube track for all players at the table
                    AudioTrack loopCopy = templateTrack.makeClone();
                    player.playTrack(loopCopy);
                    trackHasStarted = false;
                }
            }
        } catch (Throwable t) {
            if (GENERATION.get() == myGen) {
                LOGGER.warn("Failed to play custom YouTube music '{}': {}", youtubeUrl, t.toString());
                status = Status.ERROR;
                errorDetail = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                if (onFatalFallback != null) {
                    onFatalFallback.run();
                }
            }
        } finally {
            if (player != null) {
                if (activePlayer == player) {
                    activePlayer = null;
                }
                try {
                    player.stopTrack();
                    player.destroy();
                } catch (Throwable ignored) {
                }
            }
            if (line != null) {
                try {
                    line.stop();
                    line.flush();
                    line.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
