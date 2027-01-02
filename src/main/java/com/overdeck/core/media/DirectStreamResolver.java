package com.overdeck.core.media;

import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure Java direct audio stream resolver (Attempt 3 fallback).
 * Follows HTTP redirects manually (up to 8 hops) with an 8-second timeout,
 * inspects response headers without downloading large binary payloads,
 * and parses {@code .m3u}, {@code .m3u8}, and {@code .pls} playlists.
 */
public final class DirectStreamResolver {
    public static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    private static final int MAX_REDIRECTS = 8;
    private static final int MAX_PLAYLIST_BYTES = 65_536;
    private static final Pattern PLS_FILE_PATTERN =
            Pattern.compile("^file(\\d+)\\s*=\\s*(.+)$", Pattern.CASE_INSENSITIVE);

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public record ResolutionResult(
            boolean success,
            @Nullable URI finalUri,
            int httpStatus,
            String contentType,
            String errorDetail,
            AudioErrorClassifier.ErrorKind errorKind
    ) {
        static ResolutionResult ok(URI finalUri, int httpStatus, String contentType) {
            return new ResolutionResult(true, finalUri, httpStatus, contentType, "",
                    AudioErrorClassifier.ErrorKind.NONE);
        }

        static ResolutionResult fail(int httpStatus, String detail, AudioErrorClassifier.ErrorKind kind) {
            return new ResolutionResult(false, null, httpStatus, "", detail, kind);
        }
    }

    private static final long CACHE_TTL_MS = 120_000L;
    private static final int CACHE_MAX_ENTRIES = 32;
    private static final long BODY_READ_TIMEOUT_MS = 5_000L;

    private record CachedResolution(ResolutionResult result, long expiresAtMs) {
    }

    private static final java.util.Map<String, CachedResolution> RESOLUTION_CACHE =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(32, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, CachedResolution> eldest) {
                    return size() > CACHE_MAX_ENTRIES;
                }
            });

    private static final java.util.concurrent.ScheduledExecutorService BODY_WATCHDOG =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "overdeck-stream-watchdog");
                t.setDaemon(true);
                return t;
            });

    private DirectStreamResolver() {
    }

    public static ResolutionResult resolve(String rawUrl) {
        return resolve(rawUrl, true);
    }

    public static ResolutionResult resolve(String rawUrl, boolean allowLocalNetwork) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return ResolutionResult.fail(0, "Empty URL", AudioErrorClassifier.ErrorKind.UNKNOWN);
        }
        String trimmedUrl = rawUrl.trim();
        String cacheKey = (allowLocalNetwork ? "1|" : "0|") + trimmedUrl;
        CachedResolution cached = RESOLUTION_CACHE.get(cacheKey);
        if (cached != null && System.currentTimeMillis() < cached.expiresAtMs()) {
            return cached.result();
        }
        URI currentUri;
        try {
            currentUri = URI.create(trimmedUrl);
        } catch (IllegalArgumentException e) {
            return ResolutionResult.fail(0, "Invalid URI: " + e.getMessage(), AudioErrorClassifier.ErrorKind.UNKNOWN);
        }
        if (!isHttpOrHttps(currentUri)) {
            return ResolutionResult.fail(0, "Unsupported URI scheme", AudioErrorClassifier.ErrorKind.UNKNOWN);
        }
        if (!allowLocalNetwork && YoutubeUrlValidator.isLocalOrPrivateHost(currentUri.getHost())) {
            return ResolutionResult.fail(0, "Local/private network radio streams are disabled in client config",
                    AudioErrorClassifier.ErrorKind.HTTP_403);
        }

        try {
            boolean sendRange = true;
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(currentUri)
                        .timeout(TIMEOUT)
                        .GET()
                        .header("User-Agent", BROWSER_USER_AGENT)
                        .header("Accept", "*/*");

                String origin = originOf(currentUri);
                if (origin != null) {
                    reqBuilder.header("Referer", origin);
                }
                if (sendRange) {
                    reqBuilder.header("Range", "bytes=0-16383");
                }

                HttpResponse<InputStream> response = HTTP_CLIENT.send(
                        reqBuilder.build(), HttpResponse.BodyHandlers.ofInputStream());

                int status = response.statusCode();
                String contentType = response.headers().firstValue("Content-Type").orElse("");

                try (InputStream bodyStream = response.body()) {
                    if (isRedirect(status)) {
                        String location = response.headers().firstValue("Location").orElse(null);
                        if (location == null || location.isBlank()) {
                            return ResolutionResult.fail(status, "Redirect without Location header",
                                    AudioErrorClassifier.ErrorKind.UNKNOWN);
                        }
                        if (hop == MAX_REDIRECTS) {
                            return ResolutionResult.fail(status, "Too many redirects",
                                    AudioErrorClassifier.ErrorKind.TIMEOUT_NETWORK);
                        }
                        URI nextUri = currentUri.resolve(location.trim());
                        if (!isHttpOrHttps(nextUri)) {
                            return ResolutionResult.fail(status, "Redirect to non-HTTP URI",
                                    AudioErrorClassifier.ErrorKind.UNKNOWN);
                        }
                        if (!allowLocalNetwork && YoutubeUrlValidator.isLocalOrPrivateHost(nextUri.getHost())) {
                            return ResolutionResult.fail(status, "Redirect to local/private network address blocked",
                                    AudioErrorClassifier.ErrorKind.HTTP_403);
                        }
                        currentUri = nextUri;
                        continue;
                    }

                    if (status == 416 && sendRange) {
                        sendRange = false;
                        hop--;
                        continue;
                    }

                    if (status < 200 || status >= 300) {
                        String detail = "HTTP " + status;
                        return ResolutionResult.fail(status, detail,
                                AudioErrorClassifier.classify(null, detail, status));
                    }

                    PlaylistKind playlistKind = detectPlaylistKind(currentUri, contentType);
                    if (playlistKind != PlaylistKind.NONE) {
                        String body = readLimitedUtf8WithTimeout(bodyStream, MAX_PLAYLIST_BYTES);
                        URI extracted = extractFromPlaylist(playlistKind, body, currentUri);
                        if (extracted != null) {
                            if (!allowLocalNetwork && YoutubeUrlValidator.isLocalOrPrivateHost(extracted.getHost())) {
                                return ResolutionResult.fail(status, "Playlist targets local/private network address",
                                        AudioErrorClassifier.ErrorKind.HTTP_403);
                            }
                            ResolutionResult ok = ResolutionResult.ok(extracted, status, contentType);
                            RESOLUTION_CACHE.put(cacheKey, new CachedResolution(ok, System.currentTimeMillis() + CACHE_TTL_MS));
                            return ok;
                        }
                        if (playlistKind != PlaylistKind.TEXT_PLAIN) {
                            return ResolutionResult.fail(status, "Playlist contains no playable HTTP stream",
                                    AudioErrorClassifier.ErrorKind.UNSUPPORTED_CODEC);
                        }
                    }

                    String lowerCt = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
                    if (lowerCt.startsWith("text/html") || lowerCt.startsWith("application/xhtml")) {
                        return ResolutionResult.fail(status, "Non multimedia content (" + contentType + ")",
                                AudioErrorClassifier.ErrorKind.UNSUPPORTED_CODEC);
                    }

                    ResolutionResult ok = ResolutionResult.ok(currentUri, status, contentType);
                    RESOLUTION_CACHE.put(cacheKey, new CachedResolution(ok, System.currentTimeMillis() + CACHE_TTL_MS));
                    return ok;
                }
            }
            return ResolutionResult.fail(0, "Too many redirects", AudioErrorClassifier.ErrorKind.TIMEOUT_NETWORK);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResolutionResult.fail(0, "Request interrupted", AudioErrorClassifier.ErrorKind.TIMEOUT_NETWORK);
        } catch (Exception e) {
            String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return ResolutionResult.fail(0, detail, AudioErrorClassifier.classify(e, detail, 0));
        }
    }

    /**
     * Parses an M3U/M3U8 playlist body and returns the first playable HTTP(S) stream URI.
     * If the playlist is an HLS stream (contains {@code #EXT-X-}), returns {@code baseUri}
     * directly so FFmpeg handles HLS natively.
     */
    @Nullable
    public static URI parseM3uFirstStream(@Nullable String body, URI baseUri) {
        if (body == null || body.isBlank() || baseUri == null) {
            return null;
        }
        String[] lines = body.split("\\r?\\n");
        for (String rawLine : lines) {
            String trimmed = rawLine.trim();
            if (trimmed.startsWith("#EXT-X-")) {
                return isHttpOrHttps(baseUri) ? baseUri : null;
            }
        }
        for (String rawLine : lines) {
            String trimmed = rawLine.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            URI resolved = resolveHttpUri(baseUri, trimmed);
            if (resolved != null) {
                return resolved;
            }
        }
        return null;
    }

    /**
     * Parses a PLS playlist body and returns the first valid HTTP(S) {@code File<n>=...} URI.
     */
    @Nullable
    public static URI parsePlsFirstStream(@Nullable String body, URI baseUri) {
        if (body == null || body.isBlank() || baseUri == null) {
            return null;
        }
        URI firstAny = null;
        String[] lines = body.split("\\r?\\n");
        for (String rawLine : lines) {
            String trimmed = rawLine.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher m = PLS_FILE_PATTERN.matcher(trimmed);
            if (!m.matches()) {
                continue;
            }
            String index = m.group(1);
            String value = m.group(2).trim();
            URI resolved = resolveHttpUri(baseUri, value);
            if (resolved == null) {
                continue;
            }
            if ("1".equals(index)) {
                return resolved;
            }
            if (firstAny == null) {
                firstAny = resolved;
            }
        }
        return firstAny;
    }

    private enum PlaylistKind {
        NONE,
        M3U,
        PLS,
        TEXT_PLAIN
    }

    private static PlaylistKind detectPlaylistKind(URI uri, String contentType) {
        String ct = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
        if (ct.contains("mpegurl") || ct.contains("m3u") || path.endsWith(".m3u") || path.endsWith(".m3u8")) {
            return PlaylistKind.M3U;
        }
        if (ct.contains("scpls") || ct.contains("x-pls") || path.endsWith(".pls")) {
            return PlaylistKind.PLS;
        }
        if (ct.startsWith("text/plain")) {
            return PlaylistKind.TEXT_PLAIN;
        }
        return PlaylistKind.NONE;
    }

    @Nullable
    private static URI extractFromPlaylist(PlaylistKind kind, String body, URI baseUri) {
        return switch (kind) {
            case M3U -> parseM3uFirstStream(body, baseUri);
            case PLS -> parsePlsFirstStream(body, baseUri);
            case TEXT_PLAIN -> {
                String trimmed = body.trim();
                String lower = trimmed.toLowerCase(Locale.ROOT);
                if (lower.startsWith("[playlist]")) {
                    yield parsePlsFirstStream(body, baseUri);
                }
                if (trimmed.startsWith("#EXTM3U") || lower.startsWith("http://") || lower.startsWith("https://")) {
                    yield parseM3uFirstStream(body, baseUri);
                }
                yield null;
            }
            case NONE -> null;
        };
    }

    private static String readLimitedUtf8WithTimeout(InputStream in, int maxBytes) throws IOException {
        java.util.concurrent.ScheduledFuture<?> watchdog = BODY_WATCHDOG.schedule(() -> {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }, BODY_READ_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        try {
            return readLimitedUtf8(in, maxBytes);
        } finally {
            watchdog.cancel(false);
        }
    }

    private static String readLimitedUtf8(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(4096, maxBytes));
        byte[] buf = new byte[4096];
        int total = 0;
        while (total < maxBytes) {
            int toRead = Math.min(buf.length, maxBytes - total);
            int n = in.read(buf, 0, toRead);
            if (n < 0) {
                break;
            }
            out.write(buf, 0, n);
            total += n;
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    @Nullable
    private static URI resolveHttpUri(URI baseUri, String raw) {
        try {
            URI candidate = baseUri.resolve(raw);
            return isHttpOrHttps(candidate) ? candidate : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static boolean isHttpOrHttps(@Nullable URI uri) {
        if (uri == null || uri.getScheme() == null) {
            return false;
        }
        String scheme = uri.getScheme();
        return (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                && uri.getHost() != null && !uri.getHost().isBlank();
    }

    @Nullable
    public static String originOf(URI uri) {
        if (uri == null || uri.getScheme() == null || uri.getHost() == null) {
            return null;
        }
        int port = uri.getPort();
        return port > 0
                ? uri.getScheme() + "://" + uri.getHost() + ":" + port + "/"
                : uri.getScheme() + "://" + uri.getHost() + "/";
    }
}
