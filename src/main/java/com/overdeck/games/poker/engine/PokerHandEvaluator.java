package com.overdeck.games.poker.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Pure Java Texas Hold'em hand evaluator (2–7 cards) and Flop/Turn draw detector.
 */
public final class PokerHandEvaluator {
    private static final Comparator<Card> DESC_BY_RANK =
            (a, b) -> Integer.compare(b.rank().getValue(), a.rank().getValue());

    private PokerHandEvaluator() {
    }

    /**
     * Evaluates the strongest hand from 2 to 7 cards.
     * For 2 cards (Preflop), evaluates High Card or One Pair.
     * For 5–7 cards, evaluates all C(n, 5) combinations and returns the maximum.
     */
    public static PokerHandEvaluation evaluate(List<Card> cards) {
        if (cards == null || cards.isEmpty()) {
            return new PokerHandEvaluation(PokerHandRank.HIGH_CARD, new int[0], List.of(), PokerDrawHint.NONE);
        }
        int n = cards.size();
        if (n < 5) {
            return evaluatePartial(cards);
        }
        if (n == 5) {
            return evaluateFive(cards.get(0), cards.get(1), cards.get(2), cards.get(3), cards.get(4));
        }

        PokerHandEvaluation best = null;
        for (int i = 0; i < n - 4; i++) {
            for (int j = i + 1; j < n - 3; j++) {
                for (int k = j + 1; k < n - 2; k++) {
                    for (int l = k + 1; l < n - 1; l++) {
                        for (int m = l + 1; m < n; m++) {
                            PokerHandEvaluation eval = evaluateFive(
                                    cards.get(i), cards.get(j), cards.get(k), cards.get(l), cards.get(m));
                            if (best == null || eval.compareTo(best) > 0) {
                                best = eval;
                            }
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * Evaluates a player's hole cards together with the current community cards,
     * attaching a beginner-friendly {@link PokerDrawHint} on Flop (3 board cards) and Turn (4 board cards).
     */
    public static PokerHandEvaluation evaluateWithDrawHint(List<Card> holeCards, List<Card> communityCards) {
        List<Card> combined = new ArrayList<>(
                (holeCards == null ? 0 : holeCards.size()) + (communityCards == null ? 0 : communityCards.size()));
        if (holeCards != null) {
            combined.addAll(holeCards);
        }
        if (communityCards != null) {
            combined.addAll(communityCards);
        }
        PokerHandEvaluation eval = evaluate(combined);
        if (holeCards == null || holeCards.isEmpty() || communityCards == null) {
            return eval;
        }
        int boardSize = communityCards.size();
        if (boardSize == 3 || boardSize == 4) {
            PokerDrawHint hint = detectDrawHint(combined, eval.rank());
            if (hint != PokerDrawHint.NONE) {
                return eval.withDrawHint(hint);
            }
        }
        return eval;
    }

    private static PokerHandEvaluation evaluatePartial(List<Card> cards) {
        List<Card> sorted = new ArrayList<>(cards);
        sorted.sort(DESC_BY_RANK);
        int[] counts = new int[15];
        for (Card c : sorted) {
            counts[c.rank().getValue()]++;
        }
        int pairRank = 0;
        for (int r = 14; r >= 2; r--) {
            if (counts[r] >= 2) {
                pairRank = r;
                break;
            }
        }
        if (pairRank > 0) {
            List<Integer> tb = new ArrayList<>();
            tb.add(pairRank);
            for (Card c : sorted) {
                if (c.rank().getValue() != pairRank) {
                    tb.add(c.rank().getValue());
                }
            }
            return new PokerHandEvaluation(PokerHandRank.ONE_PAIR, toIntArray(tb), sorted, PokerDrawHint.NONE);
        }
        int[] tb = new int[sorted.size()];
        for (int i = 0; i < sorted.size(); i++) {
            tb[i] = sorted.get(i).rank().getValue();
        }
        return new PokerHandEvaluation(PokerHandRank.HIGH_CARD, tb, sorted, PokerDrawHint.NONE);
    }

    private static PokerHandEvaluation evaluateFive(Card c0, Card c1, Card c2, Card c3, Card c4) {
        Card[] arr = {c0, c1, c2, c3, c4};
        Arrays.sort(arr, DESC_BY_RANK);

        boolean flush = arr[0].suit() == arr[1].suit()
                && arr[1].suit() == arr[2].suit()
                && arr[2].suit() == arr[3].suit()
                && arr[3].suit() == arr[4].suit();

        int r0 = arr[0].rank().getValue();
        int r1 = arr[1].rank().getValue();
        int r2 = arr[2].rank().getValue();
        int r3 = arr[3].rank().getValue();
        int r4 = arr[4].rank().getValue();

        int straightHigh = 0;
        boolean wheel = false;
        if (r0 != r1 && r1 != r2 && r2 != r3 && r3 != r4) {
            if (r0 - r4 == 4) {
                straightHigh = r0;
            } else if (r0 == 14 && r1 == 5 && r2 == 4 && r3 == 3 && r4 == 2) {
                straightHigh = 5;
                wheel = true;
            }
        }

        if (flush && straightHigh > 0) {
            List<Card> ordered = wheel
                    ? List.of(arr[1], arr[2], arr[3], arr[4], arr[0])
                    : List.of(arr[0], arr[1], arr[2], arr[3], arr[4]);
            PokerHandRank rank = (straightHigh == 14) ? PokerHandRank.ROYAL_FLUSH : PokerHandRank.STRAIGHT_FLUSH;
            return new PokerHandEvaluation(rank, new int[]{straightHigh}, ordered, PokerDrawHint.NONE);
        }

        // Count rank frequencies (ranks 2..14)
        int[] counts = new int[15];
        counts[r0]++;
        counts[r1]++;
        counts[r2]++;
        counts[r3]++;
        counts[r4]++;

        int quadRank = 0;
        int tripsRank = 0;
        int highPair = 0;
        int lowPair = 0;
        for (int r = 14; r >= 2; r--) {
            int cnt = counts[r];
            if (cnt == 4) {
                quadRank = r;
            } else if (cnt == 3) {
                tripsRank = r;
            } else if (cnt == 2) {
                if (highPair == 0) {
                    highPair = r;
                } else {
                    lowPair = r;
                }
            }
        }

        if (quadRank > 0) {
            int kicker = (r0 == quadRank) ? r4 : r0;
            return new PokerHandEvaluation(
                    PokerHandRank.FOUR_OF_A_KIND,
                    new int[]{quadRank, kicker},
                    orderByGroups(arr, quadRank, kicker),
                    PokerDrawHint.NONE);
        }

        if (tripsRank > 0 && highPair > 0) {
            return new PokerHandEvaluation(
                    PokerHandRank.FULL_HOUSE,
                    new int[]{tripsRank, highPair},
                    orderByGroups(arr, tripsRank, highPair),
                    PokerDrawHint.NONE);
        }

        if (flush) {
            return new PokerHandEvaluation(
                    PokerHandRank.FLUSH,
                    new int[]{r0, r1, r2, r3, r4},
                    List.of(arr[0], arr[1], arr[2], arr[3], arr[4]),
                    PokerDrawHint.NONE);
        }

        if (straightHigh > 0) {
            List<Card> ordered = wheel
                    ? List.of(arr[1], arr[2], arr[3], arr[4], arr[0])
                    : List.of(arr[0], arr[1], arr[2], arr[3], arr[4]);
            return new PokerHandEvaluation(
                    PokerHandRank.STRAIGHT,
                    new int[]{straightHigh},
                    ordered,
                    PokerDrawHint.NONE);
        }

        if (tripsRank > 0) {
            int k1 = 0;
            int k2 = 0;
            for (Card c : arr) {
                int v = c.rank().getValue();
                if (v != tripsRank) {
                    if (k1 == 0) k1 = v;
                    else k2 = v;
                }
            }
            return new PokerHandEvaluation(
                    PokerHandRank.THREE_OF_A_KIND,
                    new int[]{tripsRank, k1, k2},
                    orderByGroups(arr, tripsRank, 0),
                    PokerDrawHint.NONE);
        }

        if (highPair > 0 && lowPair > 0) {
            int kicker = 0;
            for (Card c : arr) {
                int v = c.rank().getValue();
                if (v != highPair && v != lowPair) {
                    kicker = v;
                    break;
                }
            }
            return new PokerHandEvaluation(
                    PokerHandRank.TWO_PAIR,
                    new int[]{highPair, lowPair, kicker},
                    orderByGroups(arr, highPair, lowPair),
                    PokerDrawHint.NONE);
        }

        if (highPair > 0) {
            int[] tb = new int[4];
            tb[0] = highPair;
            int idx = 1;
            for (Card c : arr) {
                int v = c.rank().getValue();
                if (v != highPair) {
                    tb[idx++] = v;
                }
            }
            return new PokerHandEvaluation(
                    PokerHandRank.ONE_PAIR,
                    tb,
                    orderByGroups(arr, highPair, 0),
                    PokerDrawHint.NONE);
        }

        return new PokerHandEvaluation(
                PokerHandRank.HIGH_CARD,
                new int[]{r0, r1, r2, r3, r4},
                List.of(arr[0], arr[1], arr[2], arr[3], arr[4]),
                PokerDrawHint.NONE);
    }

    private static List<Card> orderByGroups(Card[] descSorted, int primaryRank, int secondaryRank) {
        List<Card> ordered = new ArrayList<>(5);
        for (Card c : descSorted) {
            if (c.rank().getValue() == primaryRank) {
                ordered.add(c);
            }
        }
        if (secondaryRank > 0) {
            for (Card c : descSorted) {
                if (c.rank().getValue() == secondaryRank) {
                    ordered.add(c);
                }
            }
        }
        for (Card c : descSorted) {
            int v = c.rank().getValue();
            if (v != primaryRank && v != secondaryRank) {
                ordered.add(c);
            }
        }
        return ordered;
    }

    private static PokerDrawHint detectDrawHint(List<Card> combined, PokerHandRank currentRank) {
        // Don't distract players who already made a Flush or better
        if (currentRank.ordinal() >= PokerHandRank.FLUSH.ordinal()) {
            return PokerDrawHint.NONE;
        }

        boolean flushDraw = false;
        int[] suitCounts = new int[Suit.values().length];
        for (Card c : combined) {
            suitCounts[c.suit().ordinal()]++;
        }
        for (int cnt : suitCounts) {
            if (cnt == 4) {
                flushDraw = true;
                break;
            }
        }

        boolean openEndedStraightDraw = false;
        boolean gutshotStraightDraw = false;
        if (currentRank.ordinal() < PokerHandRank.STRAIGHT.ordinal()) {
            // Bitmask over ranks 1..14 (bit 1 = Ace low, bit 14 = Ace high)
            int mask = 0;
            for (Card c : combined) {
                int v = c.rank().getValue();
                mask |= (1 << v);
                if (v == 14) {
                    mask |= (1 << 1);
                }
            }
            // Count how many distinct single missing ranks complete a 5-card straight
            int completingRanks = 0;
            for (int candidate = 2; candidate <= 14; candidate++) {
                if ((mask & (1 << candidate)) != 0) {
                    continue;
                }
                int testMask = mask | (1 << candidate);
                if (candidate == 14) {
                    testMask |= (1 << 1);
                }
                if (hasStraightInMask(testMask)) {
                    completingRanks++;
                }
            }
            if (completingRanks >= 2) {
                openEndedStraightDraw = true;
            } else if (completingRanks == 1) {
                gutshotStraightDraw = true;
            }
        }

        boolean anyStraightDraw = openEndedStraightDraw || gutshotStraightDraw;
        if (flushDraw && anyStraightDraw) {
            return PokerDrawHint.COMBO_DRAW;
        }
        if (flushDraw) {
            return PokerDrawHint.FLUSH_DRAW;
        }
        if (openEndedStraightDraw) {
            return PokerDrawHint.OPEN_ENDED_STRAIGHT_DRAW;
        }
        if (gutshotStraightDraw) {
            return PokerDrawHint.GUTSHOT_STRAIGHT_DRAW;
        }
        return PokerDrawHint.NONE;
    }

    private static boolean hasStraightInMask(int mask) {
        for (int low = 1; low <= 10; low++) {
            int fiveMask = 0b11111 << low;
            if ((mask & fiveMask) == fiveMask) {
                return true;
            }
        }
        return false;
    }

    private static int[] toIntArray(List<Integer> list) {
        int[] arr = new int[list.size()];
        for (int i = 0; i < list.size(); i++) {
            arr[i] = list.get(i);
        }
        return arr;
    }
}
