package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Card;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-seat mutable match state for a player or bot in Devyatka (Nines).
 */
public final class DevyatkaPlayerSeatState {
    private final UUID uuid;
    private String name;
    private int chairSlotIndex;
    private final List<Card> hand = new ArrayList<>();
    private int finishPlace = 0; // 0 = still active, 1..N = finished place
    private boolean leftTable = false;
    private boolean passedLastTurn = false;

    public DevyatkaPlayerSeatState(UUID uuid, String name, int chairSlotIndex) {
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

    public int getFinishPlace() {
        return finishPlace;
    }

    public void setFinishPlace(int finishPlace) {
        this.finishPlace = Math.max(0, finishPlace);
    }

    public boolean isFinished() {
        return finishPlace > 0;
    }

    public boolean isLeftTable() {
        return leftTable;
    }

    public void setLeftTable(boolean leftTable) {
        this.leftTable = leftTable;
    }

    public boolean isPassedLastTurn() {
        return passedLastTurn;
    }

    public void setPassedLastTurn(boolean passedLastTurn) {
        this.passedLastTurn = passedLastTurn;
    }

    public int getRemainingRankSum() {
        int sum = 0;
        for (Card c : hand) {
            sum += c.rank().getValue();
        }
        return sum;
    }
}
