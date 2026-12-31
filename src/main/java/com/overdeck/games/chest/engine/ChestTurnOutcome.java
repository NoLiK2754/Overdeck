package com.overdeck.games.chest.engine;

/**
 * Public outcome of the current or most recent interrogation step in Sunduchok (Chest).
 */
public enum ChestTurnOutcome {
    NONE,
    ASKED_HAS_RANK,
    COUNT_CONFIRMED,
    HIT_TRANSFER,
    MISS_NO_RANK,
    MISS_WRONG_COUNT,
    MISS_WRONG_SUITS,
    LUCKY_DRAW_BONUS;

    public boolean isMiss() {
        return this == MISS_NO_RANK
                || this == MISS_WRONG_COUNT
                || this == MISS_WRONG_SUITS;
    }

    public static ChestTurnOutcome fromOrdinal(int ordinal) {
        ChestTurnOutcome[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return NONE;
        }
        return vals[ordinal];
    }
}
