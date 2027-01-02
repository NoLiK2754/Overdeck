package com.overdeck.games.poker.engine;

/**
 * Lifecycle phases of a Texas Hold'em poker table.
 */
public enum PokerPhase {
    LOBBY,
    DEALING,
    PREFLOP,
    FLOP,
    TURN,
    RIVER,
    ALL_IN_RUNOUT,
    HAND_SHOWDOWN,
    PAUSED_MISSING_PLAYER,
    MATCH_END;

    public boolean isInMatch() {
        return this != LOBBY && this != MATCH_END;
    }

    public boolean isBettingStreet() {
        return this == PREFLOP || this == FLOP || this == TURN || this == RIVER;
    }

    public boolean isRevealPhase() {
        return this == ALL_IN_RUNOUT || this == HAND_SHOWDOWN;
    }

    public static PokerPhase fromOrdinal(int ordinal) {
        PokerPhase[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : LOBBY;
    }
}
