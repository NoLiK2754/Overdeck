package com.overdeck.games.chest.engine;

/**
 * Authoritative phase state machine for Sunduchok (Chest).
 */
public enum ChestPhase {
    LOBBY,
    DEALING,
    CHOOSE_QUERY,
    GUESS_COUNT,
    GUESS_SUITS,
    RESOLVE_RESULT,
    PAUSED,
    ROUND_END;

    public boolean isInMatch() {
        return this != LOBBY;
    }

    public boolean isActivePlay() {
        return this == DEALING
                || this == CHOOSE_QUERY
                || this == GUESS_COUNT
                || this == GUESS_SUITS
                || this == RESOLVE_RESULT;
    }

    public boolean isInteractiveTurn() {
        return this == CHOOSE_QUERY
                || this == GUESS_COUNT
                || this == GUESS_SUITS;
    }

    public static ChestPhase fromOrdinal(int ordinal) {
        ChestPhase[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return LOBBY;
        }
        return vals[ordinal];
    }
}
