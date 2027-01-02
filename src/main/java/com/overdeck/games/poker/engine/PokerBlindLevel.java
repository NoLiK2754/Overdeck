package com.overdeck.games.poker.engine;

/**
 * Base Small Blind / Big Blind presets for Texas Hold'em.
 */
public enum PokerBlindLevel {
    BLINDS_5_10(5, 10, "gui.overdeck.poker.blinds.5_10"),
    BLINDS_10_20(10, 20, "gui.overdeck.poker.blinds.10_20"),
    BLINDS_25_50(25, 50, "gui.overdeck.poker.blinds.25_50");

    private static final int[] TOURNAMENT_MULTIPLIERS = {1, 2, 3, 4, 6, 8, 12, 16, 24, 32};

    private final int smallBlind;
    private final int bigBlind;
    private final String translationKey;

    PokerBlindLevel(int smallBlind, int bigBlind, String translationKey) {
        this.smallBlind = smallBlind;
        this.bigBlind = bigBlind;
        this.translationKey = translationKey;
    }

    public int smallBlind() {
        return smallBlind;
    }

    public int bigBlind() {
        return bigBlind;
    }

    public String translationKey() {
        return translationKey;
    }

    public int effectiveSmallBlind(int escalationLevel) {
        return smallBlind * multiplierFor(escalationLevel);
    }

    public int effectiveBigBlind(int escalationLevel) {
        return bigBlind * multiplierFor(escalationLevel);
    }

    private static int multiplierFor(int level) {
        int clamped = Math.max(0, Math.min(level, TOURNAMENT_MULTIPLIERS.length - 1));
        return TOURNAMENT_MULTIPLIERS[clamped];
    }

    public PokerBlindLevel next() {
        PokerBlindLevel[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static PokerBlindLevel fromOrdinal(int ordinal) {
        PokerBlindLevel[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : BLINDS_10_20;
    }
}
