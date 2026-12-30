package com.overdeck.games.devyatka.engine;

/**
 * Lifecycle phases of a Devyatka (Nines) match.
 */
public enum DevyatkaPhase {
    LOBBY,
    DEALING,
    PLAYING,
    PAUSED,
    ROUND_END;

    public boolean isInMatch() {
        return this != LOBBY;
    }

    public boolean isActivePlay() {
        return this == DEALING || this == PLAYING;
    }

    public static DevyatkaPhase fromOrdinal(int ordinal) {
        DevyatkaPhase[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return LOBBY;
        }
        return values[ordinal];
    }
}
