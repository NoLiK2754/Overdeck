package com.overdeck.games.poker.engine;

import com.overdeck.core.card.Card;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Mutable per-seat state during a Texas Hold'em poker match.
 */
public final class PokerPlayerSeatState {
    private UUID uuid;
    private String name;
    private boolean bot;
    private int chairSlotIndex;
    private final List<Card> holeCards = new ArrayList<>(2);

    private int chips;
    private int streetBet;
    private int totalHandContribution;
    private boolean folded;
    private boolean allIn;
    private boolean busted;
    private boolean actedThisStreet;

    private PokerLastAction lastAction = PokerLastAction.NONE;
    private int lastActionAmount = 0;
    private PokerBotPersonality personality;

    private int handsWon = 0;
    private int biggestPotWon = 0;
    private int eliminationOrder = 0; // 0 = still alive; 1 = first busted, etc.

    public PokerPlayerSeatState(UUID uuid,
                                String name,
                                boolean bot,
                                int chairSlotIndex,
                                int startingChips) {
        this.uuid = Objects.requireNonNull(uuid, "uuid");
        this.name = Objects.requireNonNull(name, "name");
        this.bot = bot;
        this.chairSlotIndex = chairSlotIndex;
        this.chips = Math.max(0, startingChips);
        this.personality = PokerBotPersonality.CALCULATED;
    }

    public UUID getUuid() { return uuid; }
    public String getName() { return name; }
    public boolean isBot() { return bot; }
    public int getChairSlotIndex() { return chairSlotIndex; }
    public void setChairSlotIndex(int chairSlotIndex) { this.chairSlotIndex = chairSlotIndex; }

    public List<Card> getHoleCards() { return Collections.unmodifiableList(holeCards); }
    public List<Card> getMutableHoleCards() { return holeCards; }

    public int getChips() { return chips; }
    public void setChips(int chips) { this.chips = Math.max(0, chips); }

    public int getStreetBet() { return streetBet; }
    public void setStreetBet(int streetBet) { this.streetBet = Math.max(0, streetBet); }

    public int getTotalHandContribution() { return totalHandContribution; }
    public void setTotalHandContribution(int totalHandContribution) {
        this.totalHandContribution = Math.max(0, totalHandContribution);
    }

    public boolean isFolded() { return folded; }
    public void setFolded(boolean folded) { this.folded = folded; }

    public boolean isAllIn() { return allIn; }
    public void setAllIn(boolean allIn) { this.allIn = allIn; }

    public boolean isBusted() { return busted; }
    public void setBusted(boolean busted) { this.busted = busted; }

    public boolean hasActedThisStreet() { return actedThisStreet; }
    public void setActedThisStreet(boolean actedThisStreet) { this.actedThisStreet = actedThisStreet; }

    public PokerLastAction getLastAction() { return lastAction; }
    public int getLastActionAmount() { return lastActionAmount; }

    public void setLastAction(PokerLastAction action, int amount) {
        this.lastAction = action == null ? PokerLastAction.NONE : action;
        this.lastActionAmount = Math.max(0, amount);
    }

    public PokerBotPersonality getPersonality() { return personality; }
    public void setPersonality(PokerBotPersonality personality) {
        this.personality = personality == null ? PokerBotPersonality.CALCULATED : personality;
    }

    public int getHandsWon() { return handsWon; }
    public void setHandsWon(int handsWon) { this.handsWon = Math.max(0, handsWon); }

    public int getBiggestPotWon() { return biggestPotWon; }
    public void setBiggestPotWon(int biggestPotWon) { this.biggestPotWon = Math.max(0, biggestPotWon); }

    public int getEliminationOrder() { return eliminationOrder; }
    public void setEliminationOrder(int eliminationOrder) { this.eliminationOrder = Math.max(0, eliminationOrder); }

    /**
     * Commits up to {@code requestedAmount} chips from this seat's stack into the pot.
     * Returns the actual number of chips committed.
     */
    public int commitChips(int requestedAmount) {
        int actual = Math.max(0, Math.min(requestedAmount, chips));
        chips -= actual;
        streetBet += actual;
        totalHandContribution += actual;
        if (chips == 0 && totalHandContribution > 0) {
            allIn = true;
        }
        return actual;
    }

    public void awardChips(int amount, boolean countAsWin) {
        if (amount > 0) {
            chips += amount;
            if (countAsWin) {
                handsWon++;
                if (amount > biggestPotWon) {
                    biggestPotWon = amount;
                }
            }
        }
    }

    public void resetForNewHand() {
        holeCards.clear();
        streetBet = 0;
        totalHandContribution = 0;
        folded = busted || chips <= 0;
        allIn = false;
        actedThisStreet = false;
        lastAction = PokerLastAction.NONE;
        lastActionAmount = 0;
    }

    public void resetForNewStreet() {
        streetBet = 0;
        actedThisStreet = false;
        if (!folded && !allIn && !busted) {
            lastAction = PokerLastAction.NONE;
            lastActionAmount = 0;
        }
    }

    public boolean isInCurrentHand() {
        return !busted && !folded && !holeCards.isEmpty();
    }

    public boolean canActInBetting() {
        return isInCurrentHand() && !allIn && chips > 0;
    }

    public void replaceIdentity(UUID newUuid, String newName, boolean isBot, PokerBotPersonality newPersonality) {
        this.uuid = Objects.requireNonNull(newUuid, "newUuid");
        this.name = Objects.requireNonNull(newName, "newName");
        this.bot = isBot;
        if (isBot && newPersonality != null) {
            this.personality = newPersonality;
        }
    }
}
