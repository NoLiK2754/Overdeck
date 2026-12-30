package com.overdeck.core.card;

import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DeckShuffleTest {

    @Test
    void deckShuffle_preservesExactCardSetWithoutLossOrDuplicates() {
        for (Deck deck : List.of(Deck.standard24(), Deck.standard36(), Deck.standard52())) {
            int expectedSize = deck.size();
            Set<Card> before = new HashSet<>(deck.asList());
            assertEquals(expectedSize, before.size());

            deck.shuffle();
            assertEquals(expectedSize, deck.size());
            Set<Card> after = new HashSet<>(deck.asList());
            assertEquals(before, after);
        }
    }

    @Test
    void deckShuffle_defaultSecureRandomProducesDistinctPermutations() {
        Deck d1 = Deck.standard36();
        Deck d2 = Deck.standard36();
        d1.shuffle();
        d2.shuffle();
        assertNotEquals(d1.asList(), d2.asList());
    }

    @Test
    void deckShuffle_deterministicRandomOverloadIsReproducible() {
        Deck d1 = Deck.standard36();
        Deck d2 = Deck.standard36();
        d1.shuffle(new Random(42L));
        d2.shuffle(new Random(42L));
        assertEquals(d1.asList(), d2.asList());
    }

    @Test
    void fisherYatesShuffle_positionDistributionIsUniform() {
        final int n = 8;
        final int trials = 24_000;
        int[][] counts = new int[n][n]; // counts[cardIdx][pos]
        List<Integer> base = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            base.add(i);
        }

        SecureRandom rng = new SecureRandom();
        for (int t = 0; t < trials; t++) {
            List<Integer> list = new ArrayList<>(base);
            Deck.fisherYatesShuffle(list, rng);
            assertEquals(n, list.size());
            for (int pos = 0; pos < n; pos++) {
                counts[list.get(pos)][pos]++;
            }
        }

        // Expected count per cell is trials / n = 3000; std dev = sqrt(3000 * 7/8) ~= 51.2.
        // Using a generous +/- 6 sigma tolerance (~350) prevents flakiness while catching any real bias.
        double expected = (double) trials / n;
        for (int card = 0; card < n; card++) {
            for (int pos = 0; pos < n; pos++) {
                assertTrue(Math.abs(counts[card][pos] - expected) < 350.0,
                        "Biased shuffle detected for card " + card + " at pos " + pos
                                + ": count=" + counts[card][pos] + " expected=" + expected);
            }
        }
    }

    @Test
    void handShuffler_alwaysChangesOrderAndPreservesCards() {
        Card c1 = new Card(Suit.SPADES, Rank.QUEEN);
        Card c2 = new Card(Suit.HEARTS, Rank.ACE);
        Card c3 = new Card(Suit.CLUBS, Rank.TEN);

        // Edge cases
        assertFalse(HandShuffler.shuffleGuaranteedChange(new ArrayList<>()));
        assertFalse(HandShuffler.shuffleGuaranteedChange(new ArrayList<>(List.of(c1))));
        assertFalse(HandShuffler.shuffleGuaranteedChange(new ArrayList<>(List.of(c1, c1))));

        // 2 cards must always swap
        List<Card> two = new ArrayList<>(List.of(c1, c2));
        for (int i = 0; i < 50; i++) {
            List<Card> before = List.copyOf(two);
            assertTrue(HandShuffler.shuffleGuaranteedChange(two));
            assertNotEquals(before, two);
            assertEquals(Set.of(c1, c2), new HashSet<>(two));
        }

        // 3 cards always change order and preserve exact set
        List<Card> three = new ArrayList<>(List.of(c1, c2, c3));
        for (int i = 0; i < 50; i++) {
            List<Card> before = List.copyOf(three);
            assertTrue(HandShuffler.shuffleGuaranteedChange(three));
            assertNotEquals(before, three);
            assertEquals(Set.of(c1, c2, c3), new HashSet<>(three));
        }
    }
}
