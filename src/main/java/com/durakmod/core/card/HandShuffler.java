package com.durakmod.core.card;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/**
 * Pure Java helper that shuffles a player's hand in place while guaranteeing
 * the order actually changes whenever at least two distinct cards are present.
 */
public final class HandShuffler {
    private HandShuffler() {
    }

    public static <T> boolean shuffleGuaranteedChange(List<T> hand, Random random) {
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
        Random rng = random != null ? random : new Random();
        for (int attempt = 0; attempt < 8; attempt++) {
            Collections.shuffle(hand, rng);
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
