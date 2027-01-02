package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DurakPlayerSeatState {
    private final UUID uuid;
    private String name;
    private int chairSlotIndex;
    private final List<Card> hand = new ArrayList<>();
    private boolean finished;
    private boolean leftTable;
    private int teamIndex = -1;

    public DurakPlayerSeatState(UUID uuid, String name) {
        this(uuid, name, -1);
    }

    public DurakPlayerSeatState(UUID uuid, String name, int chairSlotIndex) {
        this.uuid = uuid;
        this.name = name;
        this.chairSlotIndex = chairSlotIndex;
    }

    public UUID getUuid() {
        return uuid;
    }

    public int getChairSlotIndex() {
        return chairSlotIndex;
    }

    public void setChairSlotIndex(int chairSlotIndex) {
        this.chairSlotIndex = chairSlotIndex;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<Card> getHand() {
        return hand;
    }

    public boolean isFinished() {
        return finished;
    }

    public void setFinished(boolean finished) {
        this.finished = finished;
    }

    public boolean isLeftTable() {
        return leftTable;
    }

    public void setLeftTable(boolean leftTable) {
        this.leftTable = leftTable;
    }

    public boolean isActive() {
        return !finished && !leftTable;
    }

    public int getTeamIndex() {
        return teamIndex;
    }

    public void setTeamIndex(int teamIndex) {
        this.teamIndex = teamIndex;
    }
}
