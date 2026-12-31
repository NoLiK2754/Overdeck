package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Supported deck sizes for Russian "Sunduchok" (Chest / Go Fish).
 */
public enum ChestDeckSize {
    DECK_36(36, 9, 6),
    DECK_52(52, 13, 2);

    private final int cardCount;
    private final int totalChests;
    private final int minRankValue;

    ChestDeckSize(int cardCount, int totalChests, int minRankValue) {
        this.cardCount = cardCount;
        this.totalChests = totalChests;
        this.minRankValue = minRankValue;
    }

    public int getCardCount() {
        return cardCount;
    }

    public int getTotalChests() {
        return totalChests;
    }

    public int getMinRankValue() {
        return minRankValue;
    }

    public ChestDeckSize toggle() {
        return this == DECK_36 ? DECK_52 : DECK_36;
    }

    public List<Card> buildShuffledDeck(Random random) {
        Deck deck = this == DECK_36 ? Deck.standard36() : Deck.standard52();
        deck.shuffle(random);
        return new ArrayList<>(deck.asList());
    }

    public static ChestDeckSize fromOrdinal(int ordinal) {
        ChestDeckSize[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return DECK_36;
        }
        return vals[ordinal];
    }
}
