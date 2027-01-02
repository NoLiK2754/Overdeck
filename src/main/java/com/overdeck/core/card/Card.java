package com.overdeck.core.card;

import java.util.Comparator;

public record Card(Suit suit, Rank rank) {
    public static final int RANKS_PER_SUIT = Rank.values().length;
    public static final int TOTAL_CARDS = Suit.values().length * RANKS_PER_SUIT;
    private static final Card[] CACHE = new Card[TOTAL_CARDS];

    static {
        Suit[] suits = Suit.values();
        Rank[] ranks = Rank.values();
        for (Suit s : suits) {
            for (Rank r : ranks) {
                CACHE[s.ordinal() * RANKS_PER_SUIT + r.ordinal()] = new Card(s, r);
            }
        }
    }

    public int getId() {
        return suit.ordinal() * RANKS_PER_SUIT + rank.ordinal();
    }

    public static Card of(Suit suit, Rank rank) {
        return CACHE[suit.ordinal() * RANKS_PER_SUIT + rank.ordinal()];
    }

    public static Card fromId(int id) {
        if (id < 0 || id >= TOTAL_CARDS) {
            throw new IllegalArgumentException("Invalid card id: " + id);
        }
        return CACHE[id];
    }

    public boolean isSameColor(Card other) {
        return this.suit.isRed() == other.suit.isRed();
    }

    public String getTextureName() {
        return suit.getTextureKey() + "_" + rank.getTextureKey();
    }

    /**
     * Sort comparator for hand display: grouped by suit (black suits first, then red suits),
     * ascending by rank within each suit from left to right.
     */
    public static Comparator<Card> handDisplayComparator() {
        return (a, b) -> {
            if (a.suit != b.suit) {
                return Integer.compare(suitSortOrder(a.suit), suitSortOrder(b.suit));
            }
            return Integer.compare(a.rank.getValue(), b.rank.getValue());
        };
    }

    private static int suitSortOrder(Suit suit) {
        return switch (suit) {
            case SPADES -> 0;
            case CLUBS -> 1;
            case HEARTS -> 2;
            case DIAMONDS -> 3;
        };
    }

    @Override
    public String toString() {
        return rank.getShortLabel() + suit.getSymbol();
    }
}
