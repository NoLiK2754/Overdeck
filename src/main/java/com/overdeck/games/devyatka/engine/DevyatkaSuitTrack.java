package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.Objects;

/**
 * Contiguous rank track for a single suit on the Devyatka table, anchored at {@link Rank#NINE}.
 */
public final class DevyatkaSuitTrack {
    public static final Rank ANCHOR_RANK = Rank.NINE;
    public static final Rank MAX_RANK = Rank.ACE;

    private final Suit suit;
    private final Rank minRank;
    private boolean opened;
    private Rank low;
    private Rank high;

    public DevyatkaSuitTrack(Suit suit, Rank minRank) {
        this.suit = Objects.requireNonNull(suit, "suit");
        this.minRank = Objects.requireNonNull(minRank, "minRank");
    }

    public DevyatkaSuitTrack(Suit suit, Rank minRank, boolean opened, Rank low, Rank high) {
        this.suit = Objects.requireNonNull(suit, "suit");
        this.minRank = Objects.requireNonNull(minRank, "minRank");
        this.opened = opened;
        this.low = opened ? low : null;
        this.high = opened ? high : null;
    }

    public Suit getSuit() {
        return suit;
    }

    public Rank getMinRank() {
        return minRank;
    }

    public boolean isOpened() {
        return opened;
    }

    public Rank getLow() {
        return low;
    }

    public Rank getHigh() {
        return high;
    }

    public Rank getNextLowRank() {
        if (!opened || low == null || low.getValue() <= minRank.getValue()) {
            return null;
        }
        return Rank.fromOrdinal(low.ordinal() - 1);
    }

    public Rank getNextHighRank() {
        if (!opened || high == null || high.getValue() >= MAX_RANK.getValue()) {
            return null;
        }
        return Rank.fromOrdinal(high.ordinal() + 1);
    }

    public boolean canPlay(Rank rank) {
        if (rank == null || rank.getValue() < minRank.getValue() || rank.getValue() > MAX_RANK.getValue()) {
            return false;
        }
        if (!opened) {
            return rank == ANCHOR_RANK;
        }
        return rank == getNextLowRank() || rank == getNextHighRank();
    }

    public boolean play(Rank rank) {
        if (!canPlay(rank)) {
            return false;
        }
        if (!opened) {
            opened = true;
            low = ANCHOR_RANK;
            high = ANCHOR_RANK;
            return true;
        }
        if (rank == getNextLowRank()) {
            low = rank;
            return true;
        }
        if (rank == getNextHighRank()) {
            high = rank;
            return true;
        }
        return false;
    }

    public int cardCount() {
        if (!opened || low == null || high == null) {
            return 0;
        }
        return high.getValue() - low.getValue() + 1;
    }

    public void reset() {
        opened = false;
        low = null;
        high = null;
    }

    public void restore(boolean opened, Rank low, Rank high) {
        this.opened = opened;
        this.low = opened ? low : null;
        this.high = opened ? high : null;
    }

    public DevyatkaSuitTrack copy() {
        return new DevyatkaSuitTrack(suit, minRank, opened, low, high);
    }
}
