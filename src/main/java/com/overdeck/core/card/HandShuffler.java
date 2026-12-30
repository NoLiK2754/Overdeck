package com.overdeck.core.card;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * Pure Java helper that shuffles a player's hand in place while guaranteeing
 * the order actually changes whenever at least two distinct cards are present.
 */
public final class HandShuffler {
    private static final SecureRandom DEFAULT_RANDOM = new SecureRandom();

    private HandShuffler() {
    }

    public static <T> boolean shuffleGuaranteedChange(List<T> hand) {
        return shuffleGuaranteedChange(hand, (RandomGenerator) DEFAULT_RANDOM);
    }

    public static <T> boolean shuffleGuaranteedChange(List<T> hand, Random random) {
        return shuffleGuaranteedChange(hand, (RandomGenerator) random);
    }

    public static <T> boolean shuffleGuaranteedChange(List<T> hand, RandomGenerator random) {
        if (hand == null || hand.size() < 2) {
            return false;
        }
        T first = hand.get(0);
        boolean allEqual = true;
        for (int i = 1; i < hand.size(); i++) {
            if (!Objects.equals(first, hand.get(i))) {
                allEqual = false;
                break;
            }
        }
        if (allEqual) {
            return false;
        }

        List<T> before = new ArrayList<>(hand);
        RandomGenerator rng = random != null ? random : DEFAULT_RANDOM;
        for (int attempt = 0; attempt < 8; attempt++) {
            Deck.fisherYatesShuffle(hand, rng);
            if (!hand.equals(before)) {
                return true;
            }
        }
        for (int i = 1; i < hand.size(); i++) {
            if (!Objects.equals(hand.get(0), hand.get(i))) {
                Collections.swap(hand, 0, i);
                return true;
            }
        }
        return false;
    }
}
