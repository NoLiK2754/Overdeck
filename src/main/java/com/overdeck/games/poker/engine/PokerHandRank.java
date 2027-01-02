package com.overdeck.games.poker.engine;

/**
 * Standard 10-tier Texas Hold'em hand rankings, ordered weakest to strongest.
 */
public enum PokerHandRank {
    HIGH_CARD("gui.overdeck.poker.hand.high_card"),
    ONE_PAIR("gui.overdeck.poker.hand.one_pair"),
    TWO_PAIR("gui.overdeck.poker.hand.two_pair"),
    THREE_OF_A_KIND("gui.overdeck.poker.hand.three_of_a_kind"),
    STRAIGHT("gui.overdeck.poker.hand.straight"),
    FLUSH("gui.overdeck.poker.hand.flush"),
    FULL_HOUSE("gui.overdeck.poker.hand.full_house"),
    FOUR_OF_A_KIND("gui.overdeck.poker.hand.four_of_a_kind"),
    STRAIGHT_FLUSH("gui.overdeck.poker.hand.straight_flush"),
    ROYAL_FLUSH("gui.overdeck.poker.hand.royal_flush");

    private final String translationKey;

    PokerHandRank(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public static PokerHandRank fromOrdinal(int ordinal) {
        PokerHandRank[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : HIGH_CARD;
    }
}
