package com.overdeck.games.kozel.engine;

/**
 * Penalty point limit to lose a Kozel match ("become the Kozel").
 */
public enum KozelScoreLimit {
    LIMIT_12(12, "gui.overdeck.setting.kozel_limit_12"),
    LIMIT_8(8, "gui.overdeck.setting.kozel_limit_8");

    private final int points;
    private final String langKey;

    KozelScoreLimit(int points, String langKey) {
        this.points = points;
        this.langKey = langKey;
    }

    public int getPoints() {
        return points;
    }

    public String getLangKey() {
        return langKey;
    }

    public KozelScoreLimit toggle() {
        return this == LIMIT_12 ? LIMIT_8 : LIMIT_12;
    }

    public static KozelScoreLimit fromOrdinal(int ordinal) {
        KozelScoreLimit[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return LIMIT_12;
        }
        return vals[ordinal];
    }
}
