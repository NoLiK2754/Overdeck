package com.overdeck.core.card;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Reusable playing-card deck utility (pure Java, Minecraft-free).
 */
public final class Deck {
    private final List<Card> cards;

    private Deck(List<Card> cards) {
        this.cards = cards;
    }

    public static Deck standard24() {
        return withMinRankValue(9, 24);
    }

    public static Deck standard36() {
        return withMinRankValue(6, 36);
    }

    public static Deck standard52() {
        return withMinRankValue(2, 52);
    }

    private static Deck withMinRankValue(int minRankValue, int expectedCapacity) {
        List<Card> list = new ArrayList<>(expectedCapacity);
        for (Suit s : Suit.values()) {
            for (Rank r : Rank.values()) {
                if (r.getValue() >= minRankValue) {
                    list.add(new Card(s, r));
                }
            }
        }
        return new Deck(list);
    }

    public static Deck fromCards(List<Card> source) {
        return new Deck(new ArrayList<>(source));
    }

    public void shuffle(Random random) {
        Collections.shuffle(cards, random);
    }

    public Card draw() {
        if (cards.isEmpty()) {
            return null;
        }
        return cards.remove(0);
    }

    public Card peekBottom() {
        if (cards.isEmpty()) {
            return null;
        }
        return cards.get(cards.size() - 1);
    }

    public int size() {
        return cards.size();
    }

    public boolean isEmpty() {
        return cards.isEmpty();
    }

    public void clear() {
        cards.clear();
    }

    public List<Card> asList() {
        return Collections.unmodifiableList(cards);
    }
}
