package com.overdeck.games.queenofspades.engine;

import com.overdeck.core.card.Card;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure Java mutable state for a single seated participant in Queen of Spades.
 */
public final class QosPlayerSeatState {
    private final UUID uuid;
    private final String name;
    private int chairSlotIndex;
    private final List<Card> hand = new ArrayList<>();
    private boolean safe = false;
    private boolean leftTable = false;
    private int shuffleCount = 0;

    public QosPlayerSeatState(UUID uuid, String name, int chairSlotIndex) {
        this.uuid = Objects.requireNonNull(uuid);
        this.name = name != null ? name : "Player";
        this.chairSlotIndex = chairSlotIndex;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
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

    public boolean isSafe() {
        return safe;
    }

    public void setSafe(boolean safe) {
        this.safe = safe;
    }

    public boolean isLeftTable() {
        return leftTable;
    }

    public void setLeftTable(boolean leftTable) {
        this.leftTable = leftTable;
    }

    public int getShuffleCount() {
        return shuffleCount;
    }

    public void setShuffleCount(int shuffleCount) {
        this.shuffleCount = shuffleCount;
    }

    public void incrementShuffleCount() {
        this.shuffleCount++;
    }
}
