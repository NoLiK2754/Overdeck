package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Per-player seat state during a Kozel match.
 */
public final class KozelPlayerSeatState {
    private UUID uuid;
    private String name;
    private int chairSlotIndex;
    private int teamIndex;
    private final List<Card> hand = new ArrayList<>();
    private int tricksWon = 0;
    private int pointsWon = 0;
    private boolean leftTable = false;

    public KozelPlayerSeatState(UUID uuid, String name, int chairSlotIndex, int teamIndex) {
        this.uuid = uuid;
        this.name = name;
        this.chairSlotIndex = chairSlotIndex;
        this.teamIndex = teamIndex;
    }

    public UUID getUuid() {
        return uuid;
    }

    public void setUuid(UUID uuid) {
        this.uuid = uuid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getChairSlotIndex() {
        return chairSlotIndex;
    }

    public void setChairSlotIndex(int chairSlotIndex) {
        this.chairSlotIndex = chairSlotIndex;
    }

    public int getTeamIndex() {
        return teamIndex;
    }

    public void setTeamIndex(int teamIndex) {
        this.teamIndex = teamIndex;
    }

    public List<Card> getHand() {
        return hand;
    }

    public List<Card> getHandView() {
        return Collections.unmodifiableList(hand);
    }

    public int getTricksWon() {
        return tricksWon;
    }

    public void setTricksWon(int tricksWon) {
        this.tricksWon = Math.max(0, tricksWon);
    }

    public void addTrick(int points) {
        this.tricksWon++;
        this.pointsWon += Math.max(0, points);
    }

    public int getPointsWon() {
        return pointsWon;
    }

    public void setPointsWon(int pointsWon) {
        this.pointsWon = Math.max(0, pointsWon);
    }

    public boolean isLeftTable() {
        return leftTable;
    }

    public void setLeftTable(boolean leftTable) {
        this.leftTable = leftTable;
    }

    public void resetForRound() {
        hand.clear();
        tricksWon = 0;
        pointsWon = 0;
    }
}
