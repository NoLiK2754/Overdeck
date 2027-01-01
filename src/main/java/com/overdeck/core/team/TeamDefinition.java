package com.overdeck.core.team;

/**
 * Immutable metadata for a single team (index, optional custom name, and palette color index).
 */
public record TeamDefinition(
        int index,
        String customName,
        int colorIndex
) {
    public static final int MAX_NAME_LENGTH = 18;

    public TeamDefinition {
        index = Math.max(0, index);
        customName = sanitizeName(customName);
        colorIndex = Math.floorMod(colorIndex, TeamColorPalette.count());
    }

    public static String sanitizeName(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().replaceAll("[\\r\\n\\t]+", " ");
        if (trimmed.length() > MAX_NAME_LENGTH) {
            return trimmed.substring(0, MAX_NAME_LENGTH).trim();
        }
        return trimmed;
    }
}
