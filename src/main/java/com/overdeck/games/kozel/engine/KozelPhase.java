package com.overdeck.games.kozel.engine;

/**
 * Lifecycle phases of a Kozel (24-card) match.
 */
public enum KozelPhase {
    LOBBY,
    DEALING,
    PLAYING,
    TRICK_PAUSE,
    ROUND_SUMMARY,
    PAUSED,
    MATCH_END;

    public boolean isInMatch() {
        return this != LOBBY;
    }

    public boolean isActivePlay() {
        return this == DEALING
                || this == PLAYING
                || this == TRICK_PAUSE
                || this == ROUND_SUMMARY;
    }

    public static KozelPhase fromOrdinal(int ordinal) {
        KozelPhase[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return LOBBY;
        }
        return vals[ordinal];
    }
}
