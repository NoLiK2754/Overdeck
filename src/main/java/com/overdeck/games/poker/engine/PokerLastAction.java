package com.overdeck.games.poker.engine;

/**
 * Short action badge rendered beside each seated player on the 3D table and HUD.
 */
public enum PokerLastAction {
    NONE(""),
    SMALL_BLIND("gui.overdeck.poker.badge.sb"),
    BIG_BLIND("gui.overdeck.poker.badge.bb"),
    CHECK("gui.overdeck.poker.badge.check"),
    CALL("gui.overdeck.poker.badge.call"),
    BET("gui.overdeck.poker.badge.bet"),
    RAISE("gui.overdeck.poker.badge.raise"),
    ALL_IN("gui.overdeck.poker.badge.all_in"),
    FOLD("gui.overdeck.poker.badge.fold"),
    WIN("gui.overdeck.poker.badge.win");

    private final String translationKey;

    PokerLastAction(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public static PokerLastAction fromOrdinal(int ordinal) {
        PokerLastAction[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : NONE;
    }
}
