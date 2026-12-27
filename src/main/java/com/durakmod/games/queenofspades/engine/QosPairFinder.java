package com.durakmod.games.queenofspades.engine;

import com.durakmod.core.card.Card;
import com.durakmod.core.card.Deck;
import com.durakmod.core.card.Rank;
import com.durakmod.core.card.Suit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure Java deck builder and pair-matching utility for Queen of Spades.
 * Guarantees mathematically that ♠Q is the sole unpaired card in every supported mode.
 */
public final class QosPairFinder {
    public static final Card QUEEN_OF_SPADES = new Card(Suit.SPADES, Rank.QUEEN);
    public static final Card QUEEN_OF_CLUBS = new Card(Suit.CLUBS, Rank.QUEEN);
    public static final Card QUEEN_OF_HEARTS = new Card(Suit.HEARTS, Rank.QUEEN);
    public static final Card QUEEN_OF_DIAMONDS = new Card(Suit.DIAMONDS, Rank.QUEEN);

    private QosPairFinder() {
    }

    public static List<Card> buildDeck(QosDeckSize deckSize, QosPairRule pairRule) {
        Deck base = switch (deckSize) {
            case DECK_24 -> Deck.standard24();
            case DECK_36 -> Deck.standard36();
            case DECK_52 -> Deck.standard52();
        };
        List<Card> result = new ArrayList<>(base.asList());
        if (pairRule == QosPairRule.BY_COLOR) {
            result.remove(QUEEN_OF_CLUBS);
        } else {
            result.remove(QUEEN_OF_CLUBS);
            result.remove(QUEEN_OF_HEARTS);
            result.remove(QUEEN_OF_DIAMONDS);
        }
        return result;
    }

    public static boolean isPair(Card a, Card b, QosPairRule rule) {
        if (a == null || b == null || a.equals(b)) {
            return false;
        }
        if (a.rank() != b.rank()) {
            return false;
        }
        return rule == QosPairRule.ANY_SUIT || a.isSameColor(b);
    }

    /**
     * Finds the first matching pair in the hand, or {@code null} if none exists.
     * When 3 cards of the same rank exist in {@link QosPairRule#ANY_SUIT}, returns strictly 2 cards.
     */
    public static Card[] findFirstPair(List<Card> hand, QosPairRule rule) {
        int n = hand.size();
        for (int i = 0; i < n; i++) {
            Card a = hand.get(i);
            for (int j = i + 1; j < n; j++) {
                Card b = hand.get(j);
                if (isPair(a, b, rule)) {
                    return new Card[]{a, b};
                }
            }
        }
        return null;
    }

    /**
     * Finds a valid pair containing the card with {@code cardId}, or {@code null} if it has no pair.
     */
    public static Card[] findPairContaining(List<Card> hand, int cardId, QosPairRule rule) {
        Card target = null;
        for (Card c : hand) {
            if (c.getId() == cardId) {
                target = c;
                break;
            }
        }
        if (target == null) {
            return null;
        }
        for (Card other : hand) {
            if (!other.equals(target) && isPair(target, other, rule)) {
                return new Card[]{target, other};
            }
        }
        return null;
    }

    public static boolean hasAnyPair(List<Card> hand, QosPairRule rule) {
        return findFirstPair(hand, rule) != null;
    }

    public static Set<Integer> getPairableCardIds(List<Card> hand, QosPairRule rule) {
        Set<Integer> ids = new HashSet<>();
        int n = hand.size();
        for (int i = 0; i < n; i++) {
            Card a = hand.get(i);
            for (int j = i + 1; j < n; j++) {
                Card b = hand.get(j);
                if (isPair(a, b, rule)) {
                    ids.add(a.getId());
                    ids.add(b.getId());
                }
            }
        }
        return ids;
    }
}
