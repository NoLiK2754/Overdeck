package com.durakmod.compat.watermedia;

import com.durakmod.core.client.audio.YoutubeMusicPlayer;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.watermedia.WaterMedia;
import org.watermedia.api.platform.Platform;
import org.watermedia.api.platform.PlatformAPI;
import org.watermedia.api.platform.PlatformException;
import org.watermedia.api.player.MRL;
import org.watermedia.api.player.MediaPlayer;
import org.watermedia.api.player.PlayerAPI;
import org.watermedia.api.util.HttpHeaders;
import org.watermedia.api.util.MediaType;
import org.watermedia.api.util.Metadata;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Optional client-side bridge to WATERMeDIA 3.x Multimedia API.
 * This is the ONLY class in the mod that references {@code org.watermedia.*},
 * preventing {@link NoClassDefFoundError} when WATERMeDIA is not installed.
 *
 * <p>Registers a scoped {@link DurakAudioPlatform} (matching only URLs tagged with {@code durak_audio=1})
 * so YouTube music selects a verified HTTP 200/206 audio-bearing stream instead of WATERMeDIA's default
 * video-only 1440p HLS + separate 403 audio track.
 */
public final class WaterMediaBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("durakmod");
    private static final AtomicInteger LOAD_GEN = new AtomicInteger(0);
    private static final AtomicBoolean PLATFORM_REGISTER_ATTEMPTED = new AtomicBoolean(false);
    private static volatile boolean audioPlatformRegistered = false;

    private static final String DURAK_AUDIO_KEY = "durak_audio";
    private static final String DURAK_AUDIO_PARAM = DURAK_AUDIO_KEY + "=1";
    private static final Pattern EXPIRE_PATTERN = Pattern.compile("[?&/]expire[=/](\\d{9,12})");
    private static final int MAX_PROBE_CANDIDATES = 8;
    private static final int PROBE_TIMEOUT_MS = 3000;
    private static final int MAX_PLAYLIST_CHARS = 65_536;

    @FunctionalInterface
    public interface StatusCallback {
        void onUpdate(YoutubeMusicPlayer.Status status, String title, String errorDetail);
    }

    @Nullable
    private static volatile MediaPlayer activePlayer;
    private static volatile boolean fetchingMrl = false;
    private static volatile boolean desiredPaused = false;
    private static volatile long desiredStartPositionMs = 0L;
    private static volatile float targetVolume = 0.45F;
    private static volatile String lastKnownTitle = "";

    private WaterMediaBridge() {
    }

    private static void ensureAudioPlatformRegistered() {
        if (PLATFORM_REGISTER_ATTEMPTED.compareAndSet(false, true)) {
            try {
                PlatformAPI.register(new DurakAudioPlatform());
                audioPlatformRegistered = true;
                LOGGER.info("Registered scoped DurakAudioPlatform for WATERMeDIA YouTube audio");
            } catch (Throwable t) {
                audioPlatformRegistered = false;
                LOGGER.warn("Could not register DurakAudioPlatform: {}", t.toString());
            }
        }
    }

    private static String appendDurakAudioParam(String url) {
        if (url.contains(DURAK_AUDIO_PARAM)) {
            return url;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        boolean isYouTube = lower.contains("youtube.com/") || lower.contains("youtu.be/");
        if (!isYouTube) {
            return url;
        }
        int hashIdx = url.indexOf('#');
        String base = hashIdx >= 0 ? url.substring(0, hashIdx) : url;
        String fragment = hashIdx >= 0 ? url.substring(hashIdx) : "";
        String sep = base.contains("?") ? (base.endsWith("?") || base.endsWith("&") ? "" : "&") : "?";
        return base + sep + DURAK_AUDIO_PARAM + fragment;
    }

    private static String stripDurakAudioParam(String url) {
        String result = url
                .replace("?" + DURAK_AUDIO_PARAM + "&", "?")
                .replace("&" + DURAK_AUDIO_PARAM, "")
                .replace("?" + DURAK_AUDIO_PARAM, "");
        return result;
    }

    public static synchronized void load(String url,
                                         boolean startPaused,
                                         long startPositionMs,
                                         float initialVolume,
                                         StatusCallback callback,
                                         @Nullable Runnable onFatalFallback) {
        stop();
        ensureAudioPlatformRegistered();
        int gen = LOAD_GEN.incrementAndGet();
        targetVolume = Mth.clamp(initialVolume, 0.0F, 1.0F);
        desiredPaused = startPaused;
        desiredStartPositionMs = Math.max(0L, startPositionMs);
        lastKnownTitle = url;
        fetchingMrl = true;
        callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, url, "");

        try {
            String mrlUrl = audioPlatformRegistered ? appendDurakAudioParam(url) : url;
            MRL mrl = PlayerAPI.mrl(mrlUrl);
            if (mrl == null) {
                throw new IllegalStateException("WATERMeDIA returned null MRL");
            }
            MRL.Status mrlStatus = mrl.status();
            if (mrlStatus == MRL.Status.EXPIRED || mrlStatus == MRL.Status.ERROR || mrlStatus == MRL.Status.FORGOTTEN) {
                mrl = mrl.reload();
                if (mrl == null) {
                    throw new IllegalStateException("WATERMeDIA failed to reload MRL");
                }
            }
            mrl.subscribe(resolved -> scheduleOnClient(
                    () -> finishLoadAfterMrl(gen, url, resolved, callback, onFatalFallback)));
        } catch (Throwable t) {
            if (LOAD_GEN.get() != gen) {
                return;
            }
            fetchingMrl = false;
            LOGGER.warn("WATERMeDIA playback initialization error for '{}': {}", url, t.toString());
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
        }
    }

    private static synchronized void finishLoadAfterMrl(int gen,
                                                        String url,
                                                        MRL resolved,
                                                        StatusCallback callback,
                                                        @Nullable Runnable onFatalFallback) {
        if (LOAD_GEN.get() != gen) {
            return;
        }
        fetchingMrl = false;

        try {
            if (resolved == null || !resolved.status().loaded() || resolved.sourceCount() <= 0 || resolved.source(0) == null) {
                Throwable ex = resolved != null ? resolved.exception() : null;
                String msg = (ex != null && ex.getMessage() != null)
                        ? ex.getMessage()
                        : (resolved != null ? "MRL status: " + resolved.status().name() : "MRL resolution failed");
                LOGGER.warn("WATERMeDIA failed to resolve '{}': {}", url, msg);
                callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
                if (onFatalFallback != null) {
                    onFatalFallback.run();
                }
                return;
            }

            MediaPlayer player = PlayerAPI.player(
                    resolved,
                    PlayerAPI::headlessEngine,
                    () -> {
                        try {
                            return PlayerAPI.jsEngine();
                        } catch (Throwable t) {
                            LOGGER.warn("WATERMeDIA JSEngine unavailable, falling back to ALEngine: {}", t.toString());
                            return PlayerAPI.alEngine(false);
                        }
                    }
            );
            if (player == null) {
                String msg = "WATERMeDIA returned null MediaPlayer (status " + resolved.status().name() + ")";
                LOGGER.warn("WATERMeDIA failed to create player for '{}': {}", url, msg);
                callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
                if (onFatalFallback != null) {
                    onFatalFallback.run();
                }
                return;
            }

            boolean startPausedNow = desiredPaused;
            long startPosNow = desiredStartPositionMs;
            int volPercent = Math.round(targetVolume * 100.0F);

            activePlayer = player;
            player.volume(volPercent);
            player.mute(volPercent <= 0 || startPausedNow);

            AtomicBoolean initialSyncDone = new AtomicBoolean(false);
            AtomicBoolean fallbackFired = new AtomicBoolean(false);

            player.onStatus((mp, prev, next) -> {
                if (activePlayer != mp) {
                    return;
                }
                switch (next) {
                    case WAITING, LOADING, BUFFERING ->
                            callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, lastKnownTitle, "");
                    case PLAYING -> {
                        String title = readTitle(mp, url);
                        lastKnownTitle = title;
                        callback.onUpdate(YoutubeMusicPlayer.Status.PLAYING, title, "");
                        if (initialSyncDone.compareAndSet(false, true)) {
                            scheduleOnClient(() -> {
                                if (activePlayer != mp) return;
                                try {
                                    mp.repeat(true);
                                    boolean pauseTarget = desiredPaused;
                                    long seekTarget = desiredStartPositionMs;
                                    int v = Math.round(targetVolume * 100.0F);
                                    mp.volume(v);
                                    mp.mute(v <= 0 || pauseTarget);
                                    long duration = mp.duration();
                                    if (seekTarget > 1500L && mp.canSeek() && duration > 0L) {
                                        mp.seek(seekTarget % duration);
                                    }
                                    if (pauseTarget) {
                                        mp.pause(true);
                                    }
                                    LOGGER.info("WATERMeDIA started '{}' (title='{}', duration={}ms, audio={}, volume={}, mute={}, audioTracks={})",
                                            url, title, duration, mp.audio(), mp.volume(), mp.mute(), mp.audioTracks().size());
                                } catch (Throwable ignored) {
                                }
                            });
                        }
                    }
                    case PAUSED -> {
                        String title = readTitle(mp, url);
                        lastKnownTitle = title;
                        callback.onUpdate(YoutubeMusicPlayer.Status.PAUSED, title, "");
                        if (initialSyncDone.compareAndSet(false, true)) {
                            scheduleOnClient(() -> {
                                if (activePlayer != mp) return;
                                try {
                                    mp.repeat(true);
                                    long seekTarget = desiredStartPositionMs;
                                    if (seekTarget > 1500L) {
                                        long duration = mp.duration();
                                        if (mp.canSeek() && duration > 0L) {
                                            mp.seek(seekTarget % duration);
                                        }
                                    }
                                    if (!desiredPaused) {
                                        int v = Math.round(targetVolume * 100.0F);
                                        mp.volume(v);
                                        mp.mute(v <= 0);
                                        mp.pause(false);
                                    }
                                } catch (Throwable ignored) {
                                }
                            });
                        }
                    }
                    case ENDED -> {
                        // Fallback repeat if stream container did not auto-loop
                        scheduleOnClient(() -> {
                            if (activePlayer != mp) return;
                            try {
                                if (mp.canSeek()) {
                                    mp.seek(0L);
                                }
                                mp.resume();
                            } catch (Throwable ignored) {
                            }
                        });
                    }
                    case ERROR -> {
                        Throwable ex = mp.exception();
                        String msg = (ex != null && ex.getMessage() != null)
                                ? ex.getMessage()
                                : (ex != null ? ex.getClass().getSimpleName() : "WATERMeDIA playback error");
                        LOGGER.warn("WATERMeDIA failed to play '{}': {}", url, msg);
                        callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
                        if (onFatalFallback != null && fallbackFired.compareAndSet(false, true)) {
                            onFatalFallback.run();
                        }
                    }
                    case STOPPED -> {
                        // Explicit stop()
                    }
                }
            });

            callback.onUpdate(YoutubeMusicPlayer.Status.LOADING, url, "");
            boolean started = startPausedNow ? player.startPaused() : player.start();
            if (!started) {
                throw new IllegalStateException("WATERMeDIA failed to start playback");
            }
            // repeat(true) requires armed == true (after start/startPaused)
            player.repeat(true);
            if (startPosNow > 1500L && player.canSeek() && player.duration() > 0L) {
                player.seek(startPosNow % player.duration());
            }
        } catch (Throwable t) {
            if (LOAD_GEN.get() != gen) {
                return;
            }
            LOGGER.warn("WATERMeDIA playback start error for '{}': {}", url, t.toString());
            stop();
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            callback.onUpdate(YoutubeMusicPlayer.Status.ERROR, "", msg);
            if (onFatalFallback != null) {
                onFatalFallback.run();
            }
        }
    }

    public static boolean seek(long targetPositionMs) {
        MediaPlayer mp = activePlayer;
        if (mp == null) {
            return false;
        }
        try {
            if (!mp.canSeek()) {
                LOGGER.debug("WATERMeDIA seek ignored: source not seekable");
                return false;
            }
            long duration = mp.duration();
            long clamped = Math.max(0L, targetPositionMs);
            if (duration > 0L) {
                clamped = Math.min(Math.max(0L, duration - 250L), clamped);
            }
            boolean accepted = mp.seek(clamped);
            if (!accepted) {
                LOGGER.debug("WATERMeDIA rejected seek to {}ms (status={}, duration={})", clamped, mp.status(), duration);
            }
            return accepted;
        } catch (Throwable t) {
            LOGGER.debug("WATERMeDIA seek failed: {}", t.toString());
            return false;
        }
    }

    public static void applyControl(boolean paused, long targetPositionMs, boolean isSeek) {
        desiredPaused = paused;
        if (isSeek || targetPositionMs >= 0L) {
            desiredStartPositionMs = Math.max(0L, targetPositionMs);
        }
        MediaPlayer mp = activePlayer;
        if (mp == null) {
            return;
        }
        try {
            int volPercent = Math.round(targetVolume * 100.0F);
            mp.volume(volPercent);
            mp.mute(volPercent <= 0 || paused);
            if (isSeek) {
                // Seek directly without redundantly toggling pause state
                seek(targetPositionMs);
                return;
            }
            if (mp.paused() != paused) {
                mp.pause(paused);
            }
            if (!paused && mp.canSeek() && targetPositionMs >= 0L && Math.abs(mp.time() - targetPositionMs) > 3000L) {
                seek(targetPositionMs);
            }
        } catch (Throwable t) {
            LOGGER.debug("WATERMeDIA control call failed: {}", t.toString());
        }
    }

    public static void pauseLocal() {
        desiredPaused = true;
        MediaPlayer mp = activePlayer;
        if (mp == null) {
            return;
        }
        try {
            mp.pause(true);
            mp.mute(true);
        } catch (Throwable ignored) {
        }
    }

    public static void setVolume(float volume) {
        targetVolume = Mth.clamp(volume, 0.0F, 1.0F);
        MediaPlayer mp = activePlayer;
        if (mp != null) {
            try {
                int volPercent = Math.round(targetVolume * 100.0F);
                mp.volume(volPercent);
                mp.mute(volPercent <= 0 || desiredPaused);
            } catch (Throwable ignored) {
            }
        }
    }

    public static long getTimeMs() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return 0L;
        try {
            return Math.max(0L, mp.time());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static long getDurationMs() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return 0L;
        try {
            return Math.max(0L, mp.duration());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static boolean canSeek() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return false;
        try {
            return mp.canSeek();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isLive() {
        MediaPlayer mp = activePlayer;
        if (mp == null) return false;
        try {
            return mp.live();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isAlive() {
        if (fetchingMrl) {
            return true;
        }
        MediaPlayer mp = activePlayer;
        if (mp == null) return false;
        try {
            MediaPlayer.Status st = mp.status();
            return st != MediaPlayer.Status.ERROR && st != MediaPlayer.Status.STOPPED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static synchronized void stop() {
        LOAD_GEN.incrementAndGet();
        fetchingMrl = false;
        MediaPlayer mp = activePlayer;
        activePlayer = null;
        lastKnownTitle = "";
        if (mp != null) {
            try {
                mp.stop();
            } catch (Throwable ignored) {
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String readTitle(MediaPlayer mp, String fallbackUrl) {
        try {
            MRL.Source src = mp.source();
            if (src != null && src.metadata() != null
                    && src.metadata().title() != null
                    && !src.metadata().title().isBlank()) {
                return src.metadata().title();
            }
        } catch (Throwable ignored) {
        }
        return fallbackUrl;
    }

    private static void scheduleOnClient(Runnable task) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(task);
        } else {
            task.run();
        }
    }

    /**
     * Scoped WATERMeDIA platform that resolves only {@code durak_audio=1}-tagged YouTube URLs.
     * Picks the best reachable (HTTP 200/206) audio-bearing format directly so FFmpeg never opens
     * a video-only 1440p stream paired with a 403 Forbidden separate audio track.
     */
    private static final class DurakAudioPlatform implements Platform {

        private record AudioCandidate(
                String formatId,
                String url,
                boolean isHls,
                boolean hasVideo,
                int width,
                int height,
                double bitrate,
                boolean isVisionOs,
                @Nullable JsonObject headers
        ) {
            int tier() {
                if (!hasVideo && isHls) return 0;
                if (hasVideo && !isHls) return 1;
                if (!hasVideo && !isHls && !isVisionOs) return 2;
                if (hasVideo && isHls) return 3;
                return 4;
            }
        }

        private record ProbeResult(@Nullable AudioCandidate chosen, boolean probed) {
        }

        @Override
        public String name() {
            return "durak-audio";
        }

        @Override
        @Nullable
        public Platform.Resolution resolve(URI uri) throws PlatformException {
            if (uri == null) {
                return null;
            }
            String query = uri.getQuery();
            if (query == null || !query.contains(DURAK_AUDIO_PARAM)) {
                return null;
            }
            String cleanUrl = stripDurakAudioParam(uri.toString());
            URI cleanUri = URI.create(cleanUrl);

            JsonObject chosenRoot = null;
            List<AudioCandidate> chosenCandidates = List.of();
            AudioCandidate chosen = null;
            boolean probedOk = false;

            // Attempt 1: default yt-dlp clients via WATERMeDIA's bundled yt-dlp
            try {
                JsonObject root = runYtDlpInfo(cleanUrl, List.of("--no-playlist"));
                if (root != null) {
                    List<AudioCandidate> candidates = extractAudioCandidates(root);
                    if (!candidates.isEmpty()) {
                        chosenRoot = root;
                        chosenCandidates = candidates;
                        ProbeResult pr = pickFirstReachable(candidates);
                        if (pr.probed() && pr.chosen() != null) {
                            chosen = pr.chosen();
                            probedOk = true;
                        }
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("DurakAudioPlatform primary yt-dlp resolve failed for '{}': {}", cleanUrl, t.toString());
            }

            // Attempt 2: fallback clients (ios, mweb, tv_embedded) if primary failed or all probed 403
            if (chosen == null) {
                try {
                    JsonObject root = runYtDlpInfo(cleanUrl, List.of(
                            "--no-playlist",
                            "--extractor-args",
                            "youtube:player_client=ios,mweb,tv_embedded"));
                    if (root != null) {
                        List<AudioCandidate> candidates = extractAudioCandidates(root);
                        if (!candidates.isEmpty()) {
                            if (chosenRoot == null) {
                                chosenRoot = root;
                                chosenCandidates = candidates;
                            }
                            ProbeResult pr = pickFirstReachable(candidates);
                            if (pr.probed() && pr.chosen() != null) {
                                chosenRoot = root;
                                chosenCandidates = candidates;
                                chosen = pr.chosen();
                                probedOk = true;
                            } else if (chosen == null) {
                                chosenRoot = root;
                                chosenCandidates = candidates;
                            }
                        }
                    }
                } catch (Throwable t) {
                    LOGGER.warn("DurakAudioPlatform fallback yt-dlp resolve failed for '{}': {}", cleanUrl, t.toString());
                }
            }

            // If probing couldn't confirm one, still try the highest-tier candidate before delegating
            if (chosen == null && !chosenCandidates.isEmpty()) {
                chosen = chosenCandidates.get(0);
            }

            if (chosen == null || chosenRoot == null) {
                LOGGER.warn("DurakAudioPlatform found no audio candidates for '{}'; delegating to WATERMeDIA default", cleanUrl);
                return PlatformAPI.fetch(cleanUri);
            }

            String title = jsonString(chosenRoot, "title");
            if (title == null || title.isBlank()) {
                title = cleanUrl;
            }
            String author = jsonString(chosenRoot, "uploader");
            if (author == null || author.isBlank()) {
                author = jsonString(chosenRoot, "channel");
            }
            double durationSec = jsonDouble(chosenRoot, "duration");
            long durationMs = durationSec > 0.0 ? Math.round(durationSec * 1000.0) : -1L;

            HttpHeaders headers = buildHeaders(chosen.headers(), cleanUri);
            Instant expires = computeExpiry(chosen.url());
            Metadata metadata = new Metadata(title, null, null, durationMs, author);
            Platform.Quality quality = new Platform.Quality(
                    URI.create(chosen.url()),
                    Math.max(0, chosen.width()),
                    Math.max(0, chosen.height()),
                    0.0F);
            MediaType mediaType = chosen.hasVideo() ? MediaType.VIDEO : MediaType.AUDIO;
            Platform.Source source = new Platform.Source(
                    mediaType, null, metadata, headers, List.of(quality), List.of(), List.of());

            LOGGER.info("DurakModAudio selected format '{}' (hls={}, hasVideo={}, height={}p, probed={}) for '{}'",
                    chosen.formatId(), chosen.isHls(), chosen.hasVideo(), chosen.height(), probedOk, cleanUrl);
            return new Platform.Resolution(expires, source);
        }

        private static Path resolveYtDlpExecutable() throws Exception {
            try {
                Class<?> cls = Class.forName("org.watermedia.binaries.YtDlpBinary");
                Object bin = cls.getConstructor().newInstance();
                Object res = cls.getMethod("executable").invoke(bin);
                if (res instanceof Path path && Files.isRegularFile(path)) {
                    return path;
                }
            } catch (Throwable ignored) {
            }

            Path ytDir = WaterMedia.tmp().resolve("yt-dlp");
            Path directExe = ytDir.resolve("yt-dlp.exe");
            if (Files.isRegularFile(directExe)) {
                return directExe;
            }
            Path directBin = ytDir.resolve("yt-dlp");
            if (Files.isRegularFile(directBin)) {
                return directBin;
            }
            if (Files.isDirectory(ytDir)) {
                try (Stream<Path> walk = Files.walk(ytDir, 3)) {
                    Path found = walk
                            .filter(Files::isRegularFile)
                            .filter(p -> {
                                String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                                return name.equals("yt-dlp.exe") || name.equals("yt-dlp");
                            })
                            .findFirst()
                            .orElse(null);
                    if (found != null) {
                        return found;
                    }
                }
            }
            throw new IOException("Could not locate WATERMeDIA yt-dlp executable");
        }

        private static JsonObject runYtDlpInfo(String cleanUrl, List<String> extraArgs) throws Exception {
            Path exe = resolveYtDlpExecutable();
            Path cacheDir = WaterMedia.tmp().resolve("yt-dlp").resolve("cache");
            List<String> cmd = new ArrayList<>();
            cmd.add(exe.toString());
            cmd.add("-J");
            cmd.add("--no-warnings");
            cmd.add("--ignore-config");
            cmd.add("--cache-dir");
            cmd.add(cacheDir.toString());
            cmd.add("--socket-timeout");
            cmd.add("15");
            cmd.addAll(extraArgs);
            cmd.add("--");
            cmd.add(cleanUrl);

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process proc = pb.start();

            AtomicReference<byte[]> stdoutRef = new AtomicReference<>(new byte[0]);
            Thread reader = new Thread(() -> {
                try (InputStream in = proc.getInputStream()) {
                    stdoutRef.set(in.readAllBytes());
                } catch (IOException ignored) {
                }
            }, "durakmod-ytdlp-stdout");
            reader.setDaemon(true);
            reader.start();

            boolean finished = proc.waitFor(25, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                throw new IOException("yt-dlp timed out after 25s");
            }
            reader.join(2000);
            int exit = proc.exitValue();
            String stdout = new String(stdoutRef.get(), StandardCharsets.UTF_8);
            if (exit != 0 || stdout.isBlank()) {
                throw new IOException("yt-dlp exited with code " + exit);
            }
            return JsonParser.parseString(stdout).getAsJsonObject();
        }

        private static List<AudioCandidate> extractAudioCandidates(JsonObject root) {
            List<AudioCandidate> out = new ArrayList<>();
            if (root == null || !root.has("formats") || !root.get("formats").isJsonArray()) {
                return out;
            }
            JsonArray formats = root.getAsJsonArray("formats");
            for (JsonElement elem : formats) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                JsonObject f = elem.getAsJsonObject();
                String url = jsonString(f, "url");
                if (url == null || url.isBlank()) {
                    continue;
                }
                String protocol = jsonString(f, "protocol");
                if ("mhtml".equalsIgnoreCase(protocol)) {
                    continue;
                }
                String acodec = jsonString(f, "acodec");
                if (acodec == null || "none".equalsIgnoreCase(acodec)) {
                    continue;
                }
                String vcodec = jsonString(f, "vcodec");
                boolean hasVideo = vcodec != null && !"none".equalsIgnoreCase(vcodec);
                boolean isHls = (protocol != null && protocol.toLowerCase(Locale.ROOT).contains("m3u8"))
                        || url.toLowerCase(Locale.ROOT).contains(".m3u8");
                boolean isVisionOs = url.contains("c=VISIONOS");
                String formatId = jsonString(f, "format_id");
                if (formatId == null) {
                    formatId = "?";
                }
                int width = Math.max(0, jsonInt(f, "width"));
                int height = Math.max(0, jsonInt(f, "height"));
                double abr = jsonDouble(f, "abr");
                double tbr = jsonDouble(f, "tbr");
                double bitrate = abr > 0.0 ? abr : tbr;
                JsonObject headers = (f.has("http_headers") && f.get("http_headers").isJsonObject())
                        ? f.getAsJsonObject("http_headers")
                        : null;
                out.add(new AudioCandidate(formatId, url, isHls, hasVideo, width, height, bitrate, isVisionOs, headers));
            }
            out.sort(Comparator
                    .comparingInt(AudioCandidate::tier)
                    .thenComparing((AudioCandidate a, AudioCandidate b) -> {
                        int t = a.tier();
                        if (t == 1 || t == 3) {
                            int ha = a.height() > 0 ? a.height() : Integer.MAX_VALUE;
                            int hb = b.height() > 0 ? b.height() : Integer.MAX_VALUE;
                            int cmp = Integer.compare(ha, hb);
                            if (cmp != 0) return cmp;
                        }
                        return Double.compare(b.bitrate(), a.bitrate());
                    }));
            return out;
        }

        private static ProbeResult pickFirstReachable(List<AudioCandidate> candidates) {
            int limit = Math.min(MAX_PROBE_CANDIDATES, candidates.size());
            for (int i = 0; i < limit; i++) {
                AudioCandidate c = candidates.get(i);
                if (probeCandidate(c)) {
                    return new ProbeResult(c, true);
                }
                LOGGER.debug("DurakModAudio probe rejected format '{}' (hls={}, hasVideo={})",
                        c.formatId(), c.isHls(), c.hasVideo());
            }
            return new ProbeResult(null, false);
        }

        private static boolean probeCandidate(AudioCandidate c) {
            try {
                if (c.isHls()) {
                    return probeHls(c.url(), c.headers());
                }
                return probeByteRange(c.url(), c.headers(), "bytes=0-1023");
            } catch (Throwable t) {
                return false;
            }
        }

        private static boolean probeByteRange(String urlStr, @Nullable JsonObject headers, String range) {
            HttpURLConnection conn = null;
            try {
                conn = openGet(urlStr, headers);
                conn.setRequestProperty("Range", range);
                int code = conn.getResponseCode();
                return code == HttpURLConnection.HTTP_OK || code == HttpURLConnection.HTTP_PARTIAL;
            } catch (Throwable t) {
                return false;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }

        private static boolean probeHls(String urlStr, @Nullable JsonObject headers) {
            HttpURLConnection conn = null;
            String firstMediaUri = null;
            try {
                conn = openGet(urlStr, headers);
                int code = conn.getResponseCode();
                if (code != HttpURLConnection.HTTP_OK) {
                    return false;
                }
                try (InputStream in = conn.getInputStream();
                     BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    StringBuilder sample = new StringBuilder();
                    URI baseUri = URI.create(urlStr);
                    String line;
                    boolean sawHeader = false;
                    while ((line = reader.readLine()) != null && sample.length() < MAX_PLAYLIST_CHARS) {
                        sample.append(line).append('\n');
                        String trimmed = line.trim();
                        if (trimmed.isEmpty()) {
                            continue;
                        }
                        if (trimmed.startsWith("#EXTM3U")) {
                            sawHeader = true;
                            continue;
                        }
                        if (!trimmed.startsWith("#")) {
                            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                                firstMediaUri = trimmed;
                            } else {
                                firstMediaUri = baseUri.resolve(trimmed).toString();
                            }
                            break;
                        }
                    }
                    if (!sawHeader || firstMediaUri == null) {
                        return false;
                    }
                }
            } catch (Throwable t) {
                return false;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
            // Verify first media segment is actually readable (not 403)
            return probeByteRange(firstMediaUri, headers, "bytes=0-511");
        }

        private static HttpURLConnection openGet(String urlStr, @Nullable JsonObject headers) throws Exception {
            HttpURLConnection conn = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(PROBE_TIMEOUT_MS);
            conn.setReadTimeout(PROBE_TIMEOUT_MS);
            if (headers != null) {
                for (Map.Entry<String, JsonElement> entry : headers.entrySet()) {
                    String key = entry.getKey();
                    if (key == null || entry.getValue() == null || !entry.getValue().isJsonPrimitive()) {
                        continue;
                    }
                    String val = entry.getValue().getAsString();
                    if (val != null && !val.isEmpty()) {
                        conn.setRequestProperty(key, val);
                    }
                }
            }
            return conn;
        }

        private static HttpHeaders buildHeaders(@Nullable JsonObject jsonHeaders, URI fallbackUri) {
            if (jsonHeaders == null || jsonHeaders.size() == 0) {
                return HttpHeaders.defaults(fallbackUri);
            }
            HttpHeaders out = new HttpHeaders();
            for (Map.Entry<String, JsonElement> entry : jsonHeaders.entrySet()) {
                String k = entry.getKey();
                if (k != null && entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                    String v = entry.getValue().getAsString();
                    if (v != null && !v.isEmpty()) {
                        out.set(k, v);
                    }
                }
            }
            return out.empty() ? HttpHeaders.defaults(fallbackUri) : out;
        }

        private static Instant computeExpiry(String urlStr) {
            Instant now = Instant.now();
            Matcher m = EXPIRE_PATTERN.matcher(urlStr);
            if (m.find()) {
                try {
                    long epochSec = Long.parseLong(m.group(1));
                    Instant exp = Instant.ofEpochSecond(epochSec).minus(Duration.ofMinutes(5));
                    Instant min = now.plus(Duration.ofMinutes(5));
                    Instant max = now.plus(Duration.ofHours(5));
                    if (exp.isBefore(min)) return min;
                    if (exp.isAfter(max)) return max;
                    return exp;
                } catch (NumberFormatException ignored) {
                }
            }
            return now.plus(Duration.ofHours(2));
        }

        @Nullable
        private static String jsonString(JsonObject obj, String key) {
            if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
                return null;
            }
            return obj.get(key).getAsString();
        }

        private static int jsonInt(JsonObject obj, String key) {
            if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
                return 0;
            }
            try {
                return obj.get(key).getAsInt();
            } catch (Throwable ignored) {
                return 0;
            }
        }

        private static double jsonDouble(JsonObject obj, String key) {
            if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
                return 0.0;
            }
            try {
                return obj.get(key).getAsDouble();
            } catch (Throwable ignored) {
                return 0.0;
            }
        }
    }
}
