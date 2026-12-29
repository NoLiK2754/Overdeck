package com.overdeck.core.util;

import java.util.regex.Pattern;

/**
 * Pure Java formatting helper for compact tabletop rim nameplates.
 * Produces clean player/bot names paired with a short status label and never includes card counts.
 */
public final class RimNameplateFormat {
    private static final Pattern BOT_TAG_PATTERN =
            Pattern.compile("\\s*\\[\\s*(?:бот|bot)\\s*]\\s*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private RimNameplateFormat() {
    }

    /**
     * Trims the display name and removes any verbose {@code [Бот]} / {@code [Bot]} bracket tags.
     */
    public static String stripBotPrefixOrSuffix(String rawName) {
        if (rawName == null) {
            return "";
        }
        String cleaned = BOT_TAG_PATTERN.matcher(rawName).replaceAll(" ").trim();
        return cleaned.replaceAll("\\s{2,}", " ");
    }

    /**
     * Formats a compact 1-line rim label: {@code Name • Status}, or just {@code Name} if status is blank.
     * Never includes card counts.
     */
    public static String formatCompactLine(String rawName, String statusLabel) {
        String pureName = stripBotPrefixOrSuffix(rawName);
        if (pureName.isEmpty()) {
            return "";
        }
        if (statusLabel == null || statusLabel.isBlank()) {
            return pureName;
        }
        return pureName + " • " + statusLabel.trim();
    }
}
