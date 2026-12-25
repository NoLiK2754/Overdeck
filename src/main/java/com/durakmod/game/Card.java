package com.durakmod.game;

import java.util.Comparator;

public record Card(Suit suit, Rank rank) {
    public static final int TOTAL_CARDS = 36;

    public int getId() {
        return suit.ordinal() * 9 + rank.ordinal();
    }

    public static Card fromId(int id) {
        if (id < 0 || id >= TOTAL_CARDS) {
            throw new IllegalArgumentException("Invalid card id: " + id);
        }
        Suit suit = Suit.fromId(id / 9);
        Rank rank = Rank.fromOrdinal(id % 9);
        return new Card(suit, rank);
    }

    public boolean canBeat(Card attack, Suit trumpSuit) {
        if (this.suit == attack.suit) {
            return this.rank.getValue() > attack.rank.getValue();
        }
        return this.suit == trumpSuit && attack.suit != trumpSuit;
    }

    public String getTextureName() {
        return suit.getTextureKey() + "_" + rank.getTextureKey();
    }

    /**
     * Sort comparator for hand display: non-trumps grouped by suit (alternating color), trumps on the right,
     * ascending by rank within each suit.
     */
    public static Comparator<Card> handDisplayComparator(Suit trumpSuit) {
        return (a, b) -> {
            boolean aTrump = a.suit == trumpSuit;
            boolean bTrump = b.suit == trumpSuit;
            if (aTrump != bTrump) {
                return aTrump ? 1 : -1;
            }
            if (a.suit != b.suit) {
                return Integer.compare(suitSortOrder(a.suit), suitSortOrder(b.suit));
            }
            return Integer.compare(a.rank.getValue(), b.rank.getValue());
        };
    }

    private static int suitSortOrder(Suit suit) {
        return switch (suit) {
            case SPADES -> 0;
            case HEARTS -> 1;
            case CLUBS -> 2;
            case DIAMONDS -> 3;
        };
    }

    @Override
    public String toString() {
        return rank.getShortLabel() + suit.getSymbol();
    }
}
