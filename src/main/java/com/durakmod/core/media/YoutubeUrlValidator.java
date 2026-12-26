package com.durakmod.core.media;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure Java validator and canonicalizer for YouTube video URLs and bare 11-char video IDs.
 */
public final class YoutubeUrlValidator {
    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final int MAX_RAW_LENGTH = 256;

    private YoutubeUrlValidator() {
    }

    /**
     * Validates and normalizes a user-supplied YouTube URL or video ID.
     *
     * @return {@code ""} if input is null/blank (meaning reset to default music),
     *         canonical {@code "https://www.youtube.com/watch?v=<id>"} if valid,
     *         or {@code null} if invalid / non-YouTube.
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
        if (VIDEO_ID_PATTERN.matcher(trimmed).matches()) {
            return canonicalUrl(trimmed);
        }

        String candidate = trimmed;
        if (!candidate.contains("://")) {
            candidate = "https://" + candidate;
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
        String host = uri.getHost();
        if (host == null) {
            return null;
        }
        host = host.toLowerCase(Locale.ROOT);
        if (host.startsWith("www.")) {
            host = host.substring(4);
        }

        String videoId = null;
        String path = uri.getPath() == null ? "" : uri.getPath();

        if (host.equals("youtu.be")) {
            videoId = firstPathSegment(path);
        } else if (host.equals("youtube.com") || host.equals("m.youtube.com") || host.equals("music.youtube.com")
                || host.equals("youtube-nocookie.com")) {
            if (path.equals("/watch") || path.equals("/watch/")) {
                videoId = extractQueryParam(uri.getRawQuery(), "v");
            } else if (path.startsWith("/shorts/")) {
                videoId = firstPathSegment(path.substring("/shorts/".length()));
            } else if (path.startsWith("/live/")) {
                videoId = firstPathSegment(path.substring("/live/".length()));
            } else if (path.startsWith("/embed/")) {
                videoId = firstPathSegment(path.substring("/embed/".length()));
            }
        } else {
            return null;
        }

        if (videoId == null || !VIDEO_ID_PATTERN.matcher(videoId).matches()) {
            return null;
        }
        return canonicalUrl(videoId);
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
