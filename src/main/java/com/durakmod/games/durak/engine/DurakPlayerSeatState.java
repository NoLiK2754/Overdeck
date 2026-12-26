package com.durakmod.games.durak.engine;

import com.durakmod.core.card.Card;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DurakPlayerSeatState {
    private final UUID uuid;
    private String name;
    private final List<Card> hand = new ArrayList<>();
    private boolean finished;
    private boolean leftTable;

    public DurakPlayerSeatState(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    public UUID getUuid() {
        return uuid;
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
}
