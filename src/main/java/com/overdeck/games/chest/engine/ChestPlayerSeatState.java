package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-seat mutable match state for a player or bot in Sunduchok (Chest).
 */
public final class ChestPlayerSeatState {
    public static final int MAX_QUESTION_HISTORY = 2;

    private final UUID uuid;
    private String name;
    private int chairSlotIndex;
    private final List<Card> hand = new ArrayList<>();
    private final List<Rank> collectedChests = new ArrayList<>();
    private final List<ChestQuestionRecord> recentQuestions = new ArrayList<>(MAX_QUESTION_HISTORY);
    private boolean leftTable = false;

    public ChestPlayerSeatState(UUID uuid, String name, int chairSlotIndex) {
        this.uuid = Objects.requireNonNull(uuid, "uuid");
        this.name = name != null ? name : "";
        this.chairSlotIndex = chairSlotIndex;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name != null ? name : "";
    }

    public int getChairSlotIndex() {
        return chairSlotIndex;
    }

    public void setChairSlotIndex(int chairSlotIndex) {
        this.chairSlotIndex = chairSlotIndex;
    }

    public List<Card> getHand() {
        return hand;
    }

    public List<Rank> getCollectedChests() {
        return collectedChests;
    }

    public int getChestCount() {
        return collectedChests.size();
    }

    public List<ChestQuestionRecord> getRecentQuestions() {
        return recentQuestions;
    }

    public void recordQuestion(ChestQuestionRecord record) {
        if (record == null) return;
        recentQuestions.add(0, record);
        while (recentQuestions.size() > MAX_QUESTION_HISTORY) {
            recentQuestions.remove(recentQuestions.size() - 1);
        }
    }

    public boolean isLeftTable() {
        return leftTable;
    }

    public void setLeftTable(boolean leftTable) {
        this.leftTable = leftTable;
    }

    public int countRank(Rank rank) {
        if (rank == null) return 0;
        int count = 0;
        for (Card c : hand) {
            if (c.rank() == rank) {
                count++;
            }
        }
        return count;
    }

    public boolean hasRank(Rank rank) {
        return countRank(rank) > 0;
    }

    public int getSuitMaskForRank(Rank rank) {
        if (rank == null) return 0;
        int mask = 0;
        for (Card c : hand) {
            if (c.rank() == rank) {
                mask |= (1 << c.suit().ordinal());
            }
        }
        return mask;
    }

    public List<Card> removeCardsOfRank(Rank rank) {
        List<Card> removed = new ArrayList<>(4);
        if (rank == null) return removed;
        Iterator<Card> it = hand.iterator();
        while (it.hasNext()) {
            Card c = it.next();
            if (c.rank() == rank) {
                removed.add(c);
                it.remove();
            }
        }
        return removed;
    }

    public static int suitBit(Suit suit) {
        return 1 << suit.ordinal();
    }
}
