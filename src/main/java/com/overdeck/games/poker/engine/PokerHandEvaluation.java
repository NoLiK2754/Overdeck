package com.overdeck.games.poker.engine;

import com.overdeck.core.card.Card;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Immutable result of evaluating a Texas Hold'em hand (2 to 7 cards).
 * Implements {@link Comparable} strictly by official poker hand strength.
 */
public final class PokerHandEvaluation implements Comparable<PokerHandEvaluation> {
    private final PokerHandRank rank;
    private final int[] tiebreakers;
    private final List<Card> bestFiveCards;
    private final PokerDrawHint drawHint;

    public PokerHandEvaluation(PokerHandRank rank,
                               int[] tiebreakers,
                               List<Card> bestFiveCards,
                               PokerDrawHint drawHint) {
        this.rank = Objects.requireNonNull(rank, "rank");
        this.tiebreakers = tiebreakers == null ? new int[0] : Arrays.copyOf(tiebreakers, tiebreakers.length);
        this.bestFiveCards = bestFiveCards == null ? List.of() : List.copyOf(bestFiveCards);
        this.drawHint = drawHint == null ? PokerDrawHint.NONE : drawHint;
    }

    public PokerHandRank rank() {
        return rank;
    }

    public int[] tiebreakers() {
        return Arrays.copyOf(tiebreakers, tiebreakers.length);
    }

    public int primaryRankValue() {
        return tiebreakers.length > 0 ? tiebreakers[0] : 0;
    }

    public int secondaryRankValue() {
        return tiebreakers.length > 1 ? tiebreakers[1] : 0;
    }

    public List<Card> bestFiveCards() {
        return bestFiveCards;
    }

    public PokerDrawHint drawHint() {
        return drawHint;
    }

    public PokerHandEvaluation withDrawHint(PokerDrawHint hint) {
        return new PokerHandEvaluation(rank, tiebreakers, bestFiveCards, hint);
    }

    @Override
    public int compareTo(PokerHandEvaluation other) {
        if (other == null) {
            return 1;
        }
        int cmp = Integer.compare(this.rank.ordinal(), other.rank.ordinal());
        if (cmp != 0) {
            return cmp;
        }
        int len = Math.min(this.tiebreakers.length, other.tiebreakers.length);
        for (int i = 0; i < len; i++) {
            cmp = Integer.compare(this.tiebreakers[i], other.tiebreakers[i]);
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(this.tiebreakers.length, other.tiebreakers.length);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PokerHandEvaluation that)) {
            return false;
        }
        return rank == that.rank && Arrays.equals(tiebreakers, that.tiebreakers);
    }

    @Override
    public int hashCode() {
        int result = rank.hashCode();
        result = 31 * result + Arrays.hashCode(tiebreakers);
        return result;
    }

    @Override
    public String toString() {
        return rank.name() + Arrays.toString(tiebreakers);
    }
}
