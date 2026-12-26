package com.durakmod.core.media;

import org.jetbrains.annotations.Nullable;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure Java classifier mapping playback/network exceptions, HTTP status codes,
 * and WATERMeDIA/FFmpeg error strings to user-facing localized error categories.
 */
public final class AudioErrorClassifier {
    private static final Pattern CODE_403 = Pattern.compile("(?<!\\d)403(?!\\d)");
    private static final Pattern CODE_404 = Pattern.compile("(?<!\\d)404(?!\\d)");
    private static final Pattern WM_ERR_PATTERN = Pattern.compile("wm_err:\\d+", Pattern.CASE_INSENSITIVE);

    public enum ErrorKind {
        NONE(""),
        HTTP_403("gui.durakmod.music.err.403"),
        HTTP_404("gui.durakmod.music.err.404"),
        TIMEOUT_NETWORK("gui.durakmod.music.err.timeout"),
        UNSUPPORTED_CODEC("gui.durakmod.music.err.codec"),
        UNKNOWN("gui.durakmod.music.err.generic");

        private final String translationKey;

        ErrorKind(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return translationKey;
        }
    }

    private AudioErrorClassifier() {
    }

    public static ErrorKind classify(@Nullable Throwable throwable, @Nullable String message, int httpStatus) {
        if (httpStatus == 403) {
            return ErrorKind.HTTP_403;
        }
        if (httpStatus == 404 || httpStatus == 410) {
            return ErrorKind.HTTP_404;
        }
        if (httpStatus == 408 || httpStatus == 504) {
            return ErrorKind.TIMEOUT_NETWORK;
        }

        boolean networkException = false;
        StringBuilder combined = new StringBuilder();
        if (message != null && !message.isBlank()) {
            combined.append(message).append(' ');
        }

        Throwable cur = throwable;
        int depth = 0;
        while (cur != null && depth < 12) {
            if (cur instanceof SocketTimeoutException
                    || cur instanceof HttpTimeoutException
                    || cur instanceof ConnectException
                    || cur instanceof UnknownHostException
                    || cur instanceof NoRouteToHostException
                    || cur instanceof SocketException) {
                networkException = true;
            }
            combined.append(cur.getClass().getSimpleName()).append(' ');
            if (cur.getMessage() != null && !cur.getMessage().isBlank()) {
                combined.append(cur.getMessage()).append(' ');
            }
            Throwable next = cur.getCause();
            if (next == cur) {
                break;
            }
            cur = next;
            depth++;
        }

        String text = combined.toString().toLowerCase(Locale.ROOT);

        if (text.contains("forbidden") || text.contains("http 403") || CODE_403.matcher(text).find()) {
            return ErrorKind.HTTP_403;
        }
        if (text.contains("not found") || text.contains("http 404") || text.contains("http 410")
                || text.contains("410 gone") || CODE_404.matcher(text).find()) {
            return ErrorKind.HTTP_404;
        }
        if (isCodecError(text)) {
            return ErrorKind.UNSUPPORTED_CODEC;
        }
        if (networkException || isNetworkOrTimeoutText(text)) {
            return ErrorKind.TIMEOUT_NETWORK;
        }
        if (text.contains("wm_err:4560") || text.contains("wm_err:4561")) {
            return ErrorKind.TIMEOUT_NETWORK;
        }
        return ErrorKind.UNKNOWN;
    }

    public static String extractShortCode(@Nullable Throwable throwable, @Nullable String message, int httpStatus) {
        if (httpStatus > 0) {
            return "HTTP " + httpStatus;
        }
        String wmCode = findWmErrorCode(message);
        if (wmCode != null) {
            return wmCode;
        }
        Throwable cur = throwable;
        int depth = 0;
        while (cur != null && depth < 12) {
            wmCode = findWmErrorCode(cur.getMessage());
            if (wmCode != null) {
                return wmCode;
            }
            Throwable next = cur.getCause();
            if (next == cur) {
                break;
            }
            cur = next;
            depth++;
        }
        if (throwable != null) {
            return throwable.getClass().getSimpleName();
        }
        return classify(null, message, 0).name();
    }

    private static boolean isCodecError(String text) {
        return text.contains("wm_err:4565")
                || text.contains("wm_err:4566")
                || text.contains("wm_err:4567")
                || text.contains("wm_err:4577")
                || text.contains("wm_err:4578")
                || text.contains("wm_err:4579")
                || text.contains("wm_err:4580")
                || text.contains("codec")
                || text.contains("decode")
                || text.contains("unsupported format")
                || text.contains("invalid data")
                || text.contains("non multimedia content")
                || text.contains("no audio stream")
                || text.contains("moov atom not found");
    }

    private static boolean isNetworkOrTimeoutText(String text) {
        return text.contains("timeout")
                || text.contains("timed out")
                || text.contains("connection refused")
                || text.contains("connection reset")
                || text.contains("unknownhost")
                || text.contains("unknown host")
                || text.contains("unreachable")
                || text.contains("network")
                || text.contains("broken pipe")
                || text.contains("could not resolve")
                || text.contains("i/o error")
                || text.contains("io error");
    }

    @Nullable
    private static String findWmErrorCode(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        Matcher m = WM_ERR_PATTERN.matcher(text);
        return m.find() ? m.group().toLowerCase(Locale.ROOT) : null;
    }
}
