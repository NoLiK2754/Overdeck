package com.overdeck.games.poker.engine;

/**
 * Poker table format selectable in the lobby.
 */
public enum PokerGameMode {
    /** Fixed blinds; busted players can rebuy and keep playing indefinitely. */
    CASH_GAME("gui.overdeck.poker.mode.cash"),
    /** Sit & Go elimination tournament; blinds escalate every few hands until one champion remains. */
    TOURNAMENT("gui.overdeck.poker.mode.tournament");

    private final String translationKey;

    PokerGameMode(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public PokerGameMode next() {
        PokerGameMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static PokerGameMode fromOrdinal(int ordinal) {
        PokerGameMode[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : CASH_GAME;
    }
}
