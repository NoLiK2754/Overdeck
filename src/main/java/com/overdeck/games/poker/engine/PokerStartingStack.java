package com.overdeck.games.poker.engine;

/**
 * Starting chip stack presets per player in Texas Hold'em.
 */
public enum PokerStartingStack {
    STACK_500(500, "gui.overdeck.poker.stack.500"),
    STACK_1000(1000, "gui.overdeck.poker.stack.1000"),
    STACK_2500(2500, "gui.overdeck.poker.stack.2500");

    private final int chips;
    private final String translationKey;

    PokerStartingStack(int chips, String translationKey) {
        this.chips = chips;
        this.translationKey = translationKey;
    }

    public int chips() {
        return chips;
    }

    public String translationKey() {
        return translationKey;
    }

    public PokerStartingStack next() {
        PokerStartingStack[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static PokerStartingStack fromOrdinal(int ordinal) {
        PokerStartingStack[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : STACK_1000;
    }
}
