package com.overdeck.core.card;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * Reusable playing-card deck utility (pure Java, Minecraft-free).
 */
public final class Deck {
    private static final SecureRandom DEFAULT_RANDOM = new SecureRandom();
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

    /**
     * Shuffles this deck in place using a cryptographically strong {@link SecureRandom}
     * and an unbiased Fisher-Yates shuffle.
     */
    public void shuffle() {
        fisherYatesShuffle(cards, DEFAULT_RANDOM);
    }

    public void shuffle(Random random) {
        fisherYatesShuffle(cards, random);
    }

    public void shuffle(RandomGenerator random) {
        fisherYatesShuffle(cards, random);
    }

    /**
     * Performs an unbiased in-place Fisher-Yates (Knuth) shuffle.
     * Uses a shared CSPRNG {@link SecureRandom} when {@code random} is {@code null}.
     */
    public static <T> void fisherYatesShuffle(List<T> list, RandomGenerator random) {
        if (list == null || list.size() <= 1) {
            return;
        }
        RandomGenerator rng = random != null ? random : DEFAULT_RANDOM;
        for (int i = list.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            if (i != j) {
                Collections.swap(list, i, j);
            }
        }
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
