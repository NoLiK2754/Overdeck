package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.ArrayList;
import java.util.List;

/**
 * Four-suit board state for Devyatka (Nines), enforcing the mandatory 9♦ opening move.
 */
public final class DevyatkaBoardState {
    public static final Card STARTING_CARD = new Card(Suit.DIAMONDS, Rank.NINE);

    private final DevyatkaSuitTrack[] tracks;
    private final Rank minRank;

    public DevyatkaBoardState(DevyatkaDeckSize deckSize) {
        this(deckSize != null ? deckSize.getMinRank() : Rank.SIX);
    }

    public DevyatkaBoardState(Rank minRank) {
        this.minRank = minRank != null ? minRank : Rank.SIX;
        Suit[] suits = Suit.values();
        this.tracks = new DevyatkaSuitTrack[suits.length];
        for (int i = 0; i < suits.length; i++) {
            this.tracks[i] = new DevyatkaSuitTrack(suits[i], this.minRank);
        }
    }

    public Rank getMinRank() {
        return minRank;
    }

    public DevyatkaSuitTrack getTrack(Suit suit) {
        return tracks[suit.ordinal()];
    }

    public boolean isEmpty() {
        for (DevyatkaSuitTrack track : tracks) {
            if (track.isOpened()) {
                return false;
            }
        }
        return true;
    }

    public int totalCardsOnBoard() {
        int sum = 0;
        for (DevyatkaSuitTrack track : tracks) {
            sum += track.cardCount();
        }
        return sum;
    }

    public boolean canPlay(Card card) {
        if (card == null) {
            return false;
        }
        if (isEmpty()) {
            return card.equals(STARTING_CARD);
        }
        return tracks[card.suit().ordinal()].canPlay(card.rank());
    }

    public boolean play(Card card) {
        if (!canPlay(card)) {
            return false;
        }
        return tracks[card.suit().ordinal()].play(card.rank());
    }

    public List<Card> getLegalCards(List<Card> hand) {
        List<Card> legal = new ArrayList<>();
        if (hand == null || hand.isEmpty()) {
            return legal;
        }
        for (Card c : hand) {
            if (canPlay(c)) {
                legal.add(c);
            }
        }
        return legal;
    }

    public void reset() {
        for (DevyatkaSuitTrack track : tracks) {
            track.reset();
        }
    }

    public DevyatkaBoardState copy() {
        DevyatkaBoardState clone = new DevyatkaBoardState(minRank);
        for (int i = 0; i < tracks.length; i++) {
            DevyatkaSuitTrack src = tracks[i];
            clone.tracks[i].restore(src.isOpened(), src.getLow(), src.getHigh());
        }
        return clone;
    }
}
