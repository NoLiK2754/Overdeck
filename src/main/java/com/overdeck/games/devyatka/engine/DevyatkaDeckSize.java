package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.Rank;

import java.util.ArrayList;
import java.util.List;

/**
 * Supported deck sizes for Devyatka (Nines): classic 36-card or full 52-card deck.
 */
public enum DevyatkaDeckSize {
    DECK_36(36, Rank.SIX, "gui.overdeck.setting.deck_36"),
    DECK_52(52, Rank.TWO, "gui.overdeck.setting.deck_52");

    private final int cardCount;
    private final Rank minRank;
    private final String translationKey;

    DevyatkaDeckSize(int cardCount, Rank minRank, String translationKey) {
        this.cardCount = cardCount;
        this.minRank = minRank;
        this.translationKey = translationKey;
    }

    public int getCardCount() {
        return cardCount;
    }

    public Rank getMinRank() {
        return minRank;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public DevyatkaDeckSize toggle() {
        return this == DECK_36 ? DECK_52 : DECK_36;
    }

    public List<Card> buildDeck() {
        Deck deck = (this == DECK_36) ? Deck.standard36() : Deck.standard52();
        return new ArrayList<>(deck.asList());
    }

    public static DevyatkaDeckSize fromOrdinal(int ordinal) {
        DevyatkaDeckSize[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return DECK_36;
        }
        return values[ordinal];
    }
}
