package com.overdeck.games.poker.engine;

/**
 * In-match assistance level selectable in the Poker lobby.
 */
public enum PokerHelperMode {
    /** No hand hints or coaching (hardcore). */
    OFF("gui.overdeck.poker.helper.off"),
    /** Shows current made hand, draw hints, and highlights best 5 cards. */
    STANDARD("gui.overdeck.poker.helper.standard"),
    /** Full beginner coach: hand strength meter, live action advice, street explanations, and button tooltips. */
    NOOB("gui.overdeck.poker.helper.noob");

    private final String translationKey;

    PokerHelperMode(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public boolean showsHandHelper() {
        return this == STANDARD || this == NOOB;
    }

    public boolean isNoobCoach() {
        return this == NOOB;
    }

    public PokerHelperMode next() {
        PokerHelperMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static PokerHelperMode fromOrdinal(int ordinal) {
        PokerHelperMode[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : STANDARD;
    }
}
