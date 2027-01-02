package com.overdeck.compat.watermedia;

import com.overdeck.core.media.DirectStreamResolver;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.watermedia.WaterMedia;
import org.watermedia.api.platform.Platform;
import org.watermedia.api.platform.PlatformAPI;
import org.watermedia.api.platform.PlatformException;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Scoped WATERMeDIA {@link Platform} handling only Overdeck's synthetic query parameters:
 * <ul>
 *     <li>{@code overdeck_audio=1} — Attempt 1 YouTube audio-first yt-dlp resolver.</li>
 *     <li>{@code overdeck_alt=<token>} — Attempt 2 fallback (yt-dlp fallback clients or browser HTTP headers).</li>
 *     <li>{@code overdeck_direct=<token>} — Attempt 3 direct URI resolved by {@link DirectStreamResolver}.</li>
 * </ul>
 * All other URIs return {@code null} so WATERMeDIA's built-in platforms and other mods remain untouched.
 */
final class OverdeckAudioPlatform implements Platform {
    private static final Logger LOGGER = LoggerFactory.getLogger("overdeck");

    static final String OVERDECK_AUDIO_PARAM = "overdeck_audio=1";
    static final String OVERDECK_ALT_KEY = "overdeck_alt";
    static final String OVERDECK_DIRECT_KEY = "overdeck_direct";

    private static final Pattern EXPIRE_PATTERN = Pattern.compile("[?&/]expire[=/](\\d{9,12})");
    private static final int MAX_PROBE_CANDIDATES = 8;
    private static final int PROBE_TIMEOUT_MS = 3000;
    private static final int MAX_PLAYLIST_CHARS = 65_536;
    private static final long ROUTE_TTL_MS = 120_000L;
    private static final int MAX_ROUTES = 64;

    private static final AtomicLong TOKEN_SEQ = new AtomicLong(0L);
    private static final ConcurrentHashMap<String, RouteSpec> ROUTES = new ConcurrentHashMap<>();

    private enum RouteMode {
        ALT_YOUTUBE,
        ALT_HTTP,
        DIRECT_HTTP
    }

    private record RouteSpec(
            RouteMode mode,
            URI targetUri,
            String displayTitle,
            long createdAtMs
    ) {
    }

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

    static String appendOverdeckAudioParam(String url) {
        if (url.contains(OVERDECK_AUDIO_PARAM) || !YoutubeUrlValidator.isYouTubeUrl(url)) {
            return url;
        }
        return appendQueryParam(url, OVERDECK_AUDIO_PARAM);
    }

    static String registerAltRoute(String originalUrl, boolean isYouTube) {
        pruneRoutes();
        String token = "a" + TOKEN_SEQ.incrementAndGet();
        URI targetUri = URI.create(originalUrl);
        ROUTES.put(token, new RouteSpec(
                isYouTube ? RouteMode.ALT_YOUTUBE : RouteMode.ALT_HTTP,
                targetUri,
                originalUrl,
                System.currentTimeMillis()));
        return appendQueryParam(originalUrl, OVERDECK_ALT_KEY + "=" + token);
    }

    static String registerDirectRoute(URI resolvedUri, String originalUrl) {
        pruneRoutes();
        String token = "d" + TOKEN_SEQ.incrementAndGet();
        ROUTES.put(token, new RouteSpec(
                RouteMode.DIRECT_HTTP,
                resolvedUri,
                originalUrl,
                System.currentTimeMillis()));
        return appendQueryParam(resolvedUri.toString(), OVERDECK_DIRECT_KEY + "=" + token);
    }

    private static String appendQueryParam(String url, String param) {
        int hashIdx = url.indexOf('#');
        String base = hashIdx >= 0 ? url.substring(0, hashIdx) : url;
        String fragment = hashIdx >= 0 ? url.substring(hashIdx) : "";
        String sep = base.contains("?") ? (base.endsWith("?") || base.endsWith("&") ? "" : "&") : "?";
        return base + sep + param + fragment;
    }

    private static String stripOverdeckAudioParam(String url) {
        return url
                .replace("?" + OVERDECK_AUDIO_PARAM + "&", "?")
                .replace("&" + OVERDECK_AUDIO_PARAM, "")
                .replace("?" + OVERDECK_AUDIO_PARAM, "");
    }

    private static void pruneRoutes() {
        long now = System.currentTimeMillis();
        ROUTES.entrySet().removeIf(e -> now - e.getValue().createdAtMs() > ROUTE_TTL_MS);
        int overflow = ROUTES.size() - MAX_ROUTES;
        if (overflow > 0) {
            ROUTES.entrySet().stream()
                    .sorted(Comparator.comparingLong(e -> e.getValue().createdAtMs()))
                    .limit(overflow)
                    .map(Map.Entry::getKey)
                    .toList()
                    .forEach(ROUTES::remove);
        }
    }

    @Nullable
    private static String extractQueryParam(@Nullable String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }
        String prefix = key + "=";
        for (String pair : rawQuery.split("&")) {
            if (pair.startsWith(prefix)) {
                return pair.substring(prefix.length());
            }
        }
        return null;
    }

    @Override
    public String name() {
        return "overdeck-audio";
    }

    @Override
    @Nullable
    public Platform.Resolution resolve(URI uri) throws PlatformException {
        if (uri == null) {
            return null;
        }
        String rawQuery = uri.getRawQuery();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }

        String directToken = extractQueryParam(rawQuery, OVERDECK_DIRECT_KEY);
        if (directToken != null) {
            RouteSpec spec = ROUTES.get(directToken);
            if (spec == null) {
                throw new PlatformException(name(), "Expired direct audio route token");
            }
            return buildDirectHttpResolution(spec.targetUri(), spec.displayTitle());
        }

        String altToken = extractQueryParam(rawQuery, OVERDECK_ALT_KEY);
        if (altToken != null) {
            RouteSpec spec = ROUTES.get(altToken);
            if (spec == null) {
                throw new PlatformException(name(), "Expired fallback audio route token");
            }
            if (spec.mode() == RouteMode.ALT_YOUTUBE) {
                return resolveYouTubeFallbackOnly(spec.targetUri());
            }
            return buildDirectHttpResolution(spec.targetUri(), spec.displayTitle());
        }

        if (rawQuery.contains(OVERDECK_AUDIO_PARAM)) {
            String cleanUrl = stripOverdeckAudioParam(uri.toString());
            return resolveYouTubePrimary(URI.create(cleanUrl));
        }

        return null;
    }

    private static Platform.Resolution buildDirectHttpResolution(URI targetUri, String displayTitle) {
        HttpHeaders headers = buildBrowserHeaders(targetUri);
        String title = (displayTitle == null || displayTitle.isBlank()) ? targetUri.toString() : displayTitle;
        Metadata metadata = new Metadata(title, null, null, -1L, null);
        Platform.Quality quality = new Platform.Quality(targetUri, 0, 0, 0.0F);
        Platform.Source source = new Platform.Source(
                MediaType.AUDIO, null, metadata, headers, List.of(quality), List.of(), List.of());
        return new Platform.Resolution(Instant.now().plus(Duration.ofHours(2)), source);
    }

    private static HttpHeaders buildBrowserHeaders(URI uri) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("User-Agent", DirectStreamResolver.BROWSER_USER_AGENT);
        headers.set("Accept", "*/*");
        headers.set("Connection", "keep-alive");
        String origin = DirectStreamResolver.originOf(uri);
        if (origin != null) {
            headers.set("Referer", origin);
        }
        return headers;
    }

    private static Platform.Resolution resolveYouTubePrimary(URI cleanUri) throws PlatformException {
        String cleanUrl = cleanUri.toString();
        JsonObject chosenRoot = null;
        List<AudioCandidate> chosenCandidates = List.of();
        AudioCandidate chosen = null;
        boolean probedOk = false;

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
            LOGGER.warn("OverdeckAudioPlatform primary yt-dlp resolve failed for '{}': {}", cleanUrl, t.getMessage());
        }

        if (chosen == null && !chosenCandidates.isEmpty()) {
            chosen = chosenCandidates.get(0);
        }

        if (chosen != null && !probedOk && chosen.isVisionOs()) {
            throw new PlatformException("overdeck-audio", "Primary YouTube formats unreachable (VISIONOS-only)");
        }

        if (chosen == null || chosenRoot == null) {
            return PlatformAPI.fetch(cleanUri);
        }

        return toYoutubeResolution(cleanUri, chosenRoot, chosen, false, probedOk);
    }

    private static Platform.Resolution resolveYouTubeFallbackOnly(URI cleanUri) throws PlatformException {
        String cleanUrl = cleanUri.toString();
        List<String> profiles = List.of(
                "youtube:player_client=android_vr,tv",
                "youtube:player_client=web_safari,tv_simply",
                "youtube:player_client=android,ios,mweb"
        );
        JsonObject bestRoot = null;
        AudioCandidate bestCandidate = null;
        Throwable lastError = null;

        for (String profile : profiles) {
            try {
                JsonObject root = runYtDlpInfo(cleanUrl, List.of(
                        "--no-playlist",
                        "--extractor-args",
                        profile));
                if (root != null) {
                    List<AudioCandidate> candidates = extractAudioCandidates(root);
                    if (!candidates.isEmpty()) {
                        ProbeResult pr = pickFirstReachable(candidates);
                        if (pr.probed() && pr.chosen() != null) {
                            return toYoutubeResolution(cleanUri, root, pr.chosen(), true, true);
                        }
                        AudioCandidate first = candidates.get(0);
                        if (bestCandidate == null || (bestCandidate.isVisionOs() && !first.isVisionOs())) {
                            bestRoot = root;
                            bestCandidate = first;
                        }
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("OverdeckAudioPlatform fallback yt-dlp ({}) failed for '{}': {}", profile, cleanUrl, t.getMessage());
                lastError = t;
            }
        }

        if (bestCandidate != null && bestRoot != null) {
            return toYoutubeResolution(cleanUri, bestRoot, bestCandidate, true, false);
        }
        throw new PlatformException("overdeck-audio",
                "Fallback yt-dlp resolve failed: " + (lastError != null ? lastError.getMessage() : "no playable formats"),
                lastError);
    }

    private static Platform.Resolution toYoutubeResolution(URI cleanUri,
                                                           JsonObject root,
                                                           AudioCandidate chosen,
                                                           boolean mergeBrowserHeaders,
                                                           boolean probedOk) {
        String cleanUrl = cleanUri.toString();
        String title = jsonString(root, "title");
        if (title == null || title.isBlank()) {
            title = cleanUrl;
        }
        String author = jsonString(root, "uploader");
        if (author == null || author.isBlank()) {
            author = jsonString(root, "channel");
        }
        double durationSec = jsonDouble(root, "duration");
        long durationMs = durationSec > 0.0 ? Math.round(durationSec * 1000.0) : -1L;

        HttpHeaders headers = buildHeaders(chosen.headers(), cleanUri, mergeBrowserHeaders);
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

        LOGGER.info("OverdeckAudio selected format '{}' (hls={}, hasVideo={}, height={}p, probed={}) for '{}'",
                chosen.formatId(), chosen.isHls(), chosen.hasVideo(), chosen.height(), probedOk, cleanUrl);
        return new Platform.Resolution(expires, source);
    }

    @Nullable
    private static volatile Path cachedYtDlpPath;
    private static final java.util.Set<Process> ACTIVE_YT_DLP_PROCESSES =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void cancelActiveProcesses() {
        for (Process p : ACTIVE_YT_DLP_PROCESSES) {
            try {
                p.destroyForcibly();
            } catch (Throwable ignored) {
            }
        }
        ACTIVE_YT_DLP_PROCESSES.clear();
    }

    private static Path resolveYtDlpExecutable() throws Exception {
        Path cached = cachedYtDlpPath;
        if (cached != null && Files.isRegularFile(cached)) {
            return cached;
        }
        Path resolved = locateYtDlpExecutable();
        cachedYtDlpPath = resolved;
        return resolved;
    }

    private static Path locateYtDlpExecutable() throws Exception {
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
        Process proc = pb.start();
        ACTIVE_YT_DLP_PROCESSES.add(proc);

        AtomicReference<byte[]> stdoutRef = new AtomicReference<>(new byte[0]);
        Thread reader = new Thread(() -> {
            try (InputStream in = proc.getInputStream()) {
                stdoutRef.set(in.readAllBytes());
            } catch (IOException ignored) {
            }
        }, "overdeck-ytdlp-stdout");
        reader.setDaemon(true);
        reader.start();

        AtomicReference<String> stderrRef = new AtomicReference<>("");
        Thread errReader = new Thread(() -> {
            try (InputStream in = proc.getErrorStream()) {
                byte[] buf = new byte[4096];
                int total = 0;
                byte[] tmp = new byte[1024];
                int n;
                while ((n = in.read(tmp)) >= 0) {
                    if (total < buf.length) {
                        int copy = Math.min(n, buf.length - total);
                        System.arraycopy(tmp, 0, buf, total, copy);
                        total += copy;
                    }
                }
                if (total > 0) {
                    stderrRef.set(new String(buf, 0, total, StandardCharsets.UTF_8));
                }
            } catch (IOException ignored) {
            }
        }, "overdeck-ytdlp-stderr");
        errReader.setDaemon(true);
        errReader.start();

        boolean finished;
        try {
            finished = proc.waitFor(25, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                throw new IOException("yt-dlp timed out after 25s");
            }
            reader.join(2000);
            errReader.join(1000);
        } catch (InterruptedException e) {
            proc.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("yt-dlp interrupted", e);
        } finally {
            ACTIVE_YT_DLP_PROCESSES.remove(proc);
        }
        int exit = proc.exitValue();
        String stdout = new String(stdoutRef.get(), StandardCharsets.UTF_8);
        if (exit != 0 || stdout.isBlank()) {
            String errSnippet = summarizeStderr(stderrRef.get());
            String msg = "yt-dlp exited with code " + exit + (errSnippet.isEmpty() ? "" : ": " + errSnippet);
            throw new IOException(msg);
        }
        return JsonParser.parseString(stdout).getAsJsonObject();
    }

    private static String summarizeStderr(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String collapsed = raw.replace('\r', '\n').trim();
        String[] lines = collapsed.split("\\n+");
        StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, lines.length - 2); i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(" | ");
            }
            sb.append(line);
        }
        String out = sb.toString().trim();
        return out.length() > 240 ? out.substring(0, 237) + "..." : out;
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
            boolean ok = code == HttpURLConnection.HTTP_OK || code == HttpURLConnection.HTTP_PARTIAL;
            try (InputStream stream = ok ? conn.getInputStream() : conn.getErrorStream()) {
                if (stream != null) {
                    byte[] drain = new byte[1024];
                    stream.read(drain);
                }
            } catch (IOException ignored) {
            }
            return ok;
        } catch (Throwable t) {
            if (conn != null) {
                conn.disconnect();
            }
            return false;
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

    private static HttpHeaders buildHeaders(@Nullable JsonObject jsonHeaders, URI fallbackUri, boolean mergeBrowser) {
        HttpHeaders out = mergeBrowser ? buildBrowserHeaders(fallbackUri) : new HttpHeaders();
        if (jsonHeaders != null && jsonHeaders.size() > 0) {
            for (Map.Entry<String, JsonElement> entry : jsonHeaders.entrySet()) {
                String k = entry.getKey();
                if (k != null && entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                    String v = entry.getValue().getAsString();
                    if (v != null && !v.isEmpty()) {
                        out.set(k, v);
                    }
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
