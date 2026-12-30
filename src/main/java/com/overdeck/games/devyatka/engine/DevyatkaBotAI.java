package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Pure Java heuristic AI for Devyatka (Nines) bots.
 * Prioritizes unblocking deep own branches, holds "stopper" cards that block opponents,
 * handles edge cards cleanly, and adds light tie-breaking randomness for natural play.
 */
public final class DevyatkaBotAI {
    private static final double TIE_EPSILON = 1.5;

    private DevyatkaBotAI() {
    }

    /**
     * Selects a card to play from {@code hand}, or returns {@code null} when no legal play exists.
     */
    public static Card chooseCard(DevyatkaBoardState board, List<Card> hand, Random random) {
        List<Card> legal = board.getLegalCards(hand);
        if (legal.isEmpty()) {
            return null;
        }
        if (legal.size() == 1) {
            return legal.get(0);
        }

        Rank minRank = board.getMinRank();
        double bestScore = Double.NEGATIVE_INFINITY;
        double[] scores = new double[legal.size()];

        for (int i = 0; i < legal.size(); i++) {
            double score = evaluateMove(legal.get(i), hand, minRank);
            scores[i] = score;
            if (score > bestScore) {
                bestScore = score;
            }
        }

        List<Card> topCandidates = new ArrayList<>();
        for (int i = 0; i < legal.size(); i++) {
            if (scores[i] >= bestScore - TIE_EPSILON) {
                topCandidates.add(legal.get(i));
            }
        }

        if (topCandidates.size() == 1 || random == null) {
            return topCandidates.get(0);
        }
        return topCandidates.get(random.nextInt(topCandidates.size()));
    }

    static double evaluateMove(Card candidate, List<Card> hand, Rank minRank) {
        Rank rank = candidate.rank();
        int nineVal = Rank.NINE.getValue();
        int candVal = rank.getValue();

        // 1. Opening a new suit with a 9
        if (rank == Rank.NINE) {
            int ownLowCount = 0;
            int ownHighCount = 0;
            int maxDist = 0;
            for (Card c : hand) {
                if (c.suit() == candidate.suit() && c.rank() != Rank.NINE) {
                    int dist = Math.abs(c.rank().getValue() - nineVal);
                    if (dist > maxDist) {
                        maxDist = dist;
                    }
                    if (c.rank().getValue() < nineVal) {
                        ownLowCount++;
                    } else {
                        ownHighCount++;
                    }
                }
            }
            int totalOwnSuit = ownLowCount + ownHighCount;
            if (totalOwnSuit == 0) {
                // Don't help opponents open a suit we hold nothing in
                return -14.0;
            }
            return totalOwnSuit * 4.5 + maxDist * 2.5 + (ownLowCount > 0 && ownHighCount > 0 ? 3.0 : 0.0);
        }

        // 2. Edge cards (minRank or ACE): unblock nobody, block nobody
        if (rank == minRank || rank == Rank.ACE) {
            return 2.0;
        }

        // 3. Intermediate card on low (<9) or high (>9) branch
        boolean lowBranch = candVal < nineVal;
        int ownBeyondCount = 0;
        int maxDistFromNine = 0;
        for (Card c : hand) {
            if (c.suit() != candidate.suit()) {
                continue;
            }
            int v = c.rank().getValue();
            boolean isBeyond = lowBranch ? (v < candVal) : (v > candVal);
            if (isBeyond) {
                ownBeyondCount++;
                int dist = Math.abs(v - nineVal);
                if (dist > maxDistFromNine) {
                    maxDistFromNine = dist;
                }
            }
        }

        if (ownBeyondCount > 0) {
            // High priority: unlock own deeper cards in this branch
            return 10.0 + ownBeyondCount * 6.0 + maxDistFromNine * 3.0;
        }

        // Stopper card: we hold no deeper cards in this branch, so playing it only helps opponents.
        // Closer to 9 means it blocks more cards behind it, so stronger penalty for giving it up.
        int remainingBehind = lowBranch
                ? (candVal - minRank.getValue())
                : (Rank.ACE.getValue() - candVal);
        return -6.0 - remainingBehind * 2.5;
    }
}
