package com.overdeck.core.media;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure Java validator and canonicalizer for YouTube URLs, bare 11-char video IDs,
 * and direct HTTP(S) audio stream URLs.
 */
public final class YoutubeUrlValidator {
    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final int MAX_RAW_LENGTH = 256;

    private YoutubeUrlValidator() {
    }

    /**
     * Validates and normalizes a user-supplied YouTube URL, bare video ID, or direct HTTP(S) media URL.
     *
     * @return {@code ""} if input is null/blank (meaning reset to default music),
     *         canonical {@code "https://www.youtube.com/watch?v=<id>"} for YouTube,
     *         the trimmed direct {@code http://}/{@code https://} URL if valid,
     *         or {@code null} if invalid or unsafe.
     */
    public static String normalizeOrNull(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.length() > MAX_RAW_LENGTH) {
            return null;
        }
        if (containsControlOrWhitespace(trimmed)) {
            return null;
        }
        if (VIDEO_ID_PATTERN.matcher(trimmed).matches()) {
            return canonicalUrl(trimmed);
        }

        String candidate = trimmed;
        if (!candidate.contains("://")) {
            if (looksLikeSchemelessYouTube(candidate)) {
                candidate = "https://" + candidate;
            } else {
                return null;
            }
        }

        URI uri;
        try {
            uri = URI.create(candidate);
        } catch (IllegalArgumentException e) {
            return null;
        }

        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("http"))) {
            return null;
        }
        String rawHost = uri.getHost();
        if (!isValidHost(rawHost)) {
            return null;
        }

        String host = normalizeHost(rawHost);
        if (isYouTubeHost(host)) {
            String videoId = extractYouTubeVideoId(host, uri);
            if (videoId == null || !VIDEO_ID_PATTERN.matcher(videoId).matches()) {
                return null;
            }
            return canonicalUrl(videoId);
        }

        return candidate;
    }

    /**
     * Returns {@code true} if the given URL points to a recognized YouTube host.
     */
    public static boolean isYouTubeUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String trimmed = url.trim();
        if (VIDEO_ID_PATTERN.matcher(trimmed).matches()) {
            return true;
        }
        String candidate = trimmed.contains("://") ? trimmed : "https://" + trimmed;
        try {
            URI uri = URI.create(candidate);
            String host = uri.getHost();
            return host != null && isYouTubeHost(normalizeHost(host));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean containsControlOrWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= 0x20 || c == 0x7F || Character.isWhitespace(c)) {
                return true;
            }
        }
        return false;
    }

    private static boolean looksLikeSchemelessYouTube(String s) {
        String lower = s.toLowerCase(Locale.ROOT);
        return lower.startsWith("youtu.be/")
                || lower.startsWith("www.youtu.be/")
                || lower.startsWith("youtube.com/")
                || lower.startsWith("www.youtube.com/")
                || lower.startsWith("m.youtube.com/")
                || lower.startsWith("music.youtube.com/")
                || lower.startsWith("youtube-nocookie.com/")
                || lower.startsWith("www.youtube-nocookie.com/");
    }

    private static boolean isValidHost(String host) {
        if (host == null || host.isEmpty() || !host.contains(".")) {
            return false;
        }
        if (host.startsWith(".") || host.endsWith(".") || host.contains("..")) {
            return false;
        }
        return true;
    }

    private static String normalizeHost(String host) {
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("www.") ? lower.substring(4) : lower;
    }

    private static boolean isYouTubeHost(String normalizedHost) {
        return normalizedHost.equals("youtu.be")
                || normalizedHost.equals("youtube.com")
                || normalizedHost.equals("m.youtube.com")
                || normalizedHost.equals("music.youtube.com")
                || normalizedHost.equals("youtube-nocookie.com");
    }

    private static String extractYouTubeVideoId(String normalizedHost, URI uri) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (normalizedHost.equals("youtu.be")) {
            return firstPathSegment(path);
        }
        if (path.equals("/watch") || path.equals("/watch/")) {
            return extractQueryParam(uri.getRawQuery(), "v");
        }
        if (path.startsWith("/shorts/")) {
            return firstPathSegment(path.substring("/shorts/".length()));
        }
        if (path.startsWith("/live/")) {
            return firstPathSegment(path.substring("/live/".length()));
        }
        if (path.startsWith("/embed/")) {
            return firstPathSegment(path.substring("/embed/".length()));
        }
        return null;
    }

    private static String canonicalUrl(String videoId) {
        return "https://www.youtube.com/watch?v=" + videoId;
    }

    private static String firstPathSegment(String path) {
        String s = path.startsWith("/") ? path.substring(1) : path;
        int slash = s.indexOf('/');
        return slash >= 0 ? s.substring(0, slash) : s;
    }

    private static String extractQueryParam(String rawQuery, String key) {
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
}
