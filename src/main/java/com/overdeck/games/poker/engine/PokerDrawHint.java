package com.overdeck.games.poker.engine;

/**
 * Live Hand Helper draw hints shown on Flop/Turn to help beginners spot strong draws.
 */
public enum PokerDrawHint {
    NONE(""),
    FLUSH_DRAW("gui.overdeck.poker.draw.flush"),
    OPEN_ENDED_STRAIGHT_DRAW("gui.overdeck.poker.draw.open_straight"),
    GUTSHOT_STRAIGHT_DRAW("gui.overdeck.poker.draw.gutshot_straight"),
    COMBO_DRAW("gui.overdeck.poker.draw.combo");

    private final String translationKey;

    PokerDrawHint(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public static PokerDrawHint fromOrdinal(int ordinal) {
        PokerDrawHint[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : NONE;
    }
}
