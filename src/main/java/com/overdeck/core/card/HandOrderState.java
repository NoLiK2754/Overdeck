package com.overdeck.core.card;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure Java client-local hand order and manual drag-and-drop sorting state shared across all card games.
 * Preserves the player's chosen card order across server snapshot updates, appends newly drawn cards
 * without reshuffling existing ones, and supports one-shot auto-sorting.
 */
public final class HandOrderState {
    private final List<Integer> orderedIds = new ArrayList<>();
    private boolean sortModeActive = false;
    private int draggingCardId = -1;

    public boolean isSortModeActive() {
        return sortModeActive;
    }

    public boolean toggleSortMode() {
        sortModeActive = !sortModeActive;
        if (!sortModeActive) {
            draggingCardId = -1;
        }
        return sortModeActive;
    }

    public void setSortModeActive(boolean active) {
        this.sortModeActive = active;
        if (!active) {
            this.draggingCardId = -1;
        }
    }

    public int getDraggingCardId() {
        return draggingCardId;
    }

    public boolean isDragging() {
        return sortModeActive && draggingCardId >= 0;
    }

    public void reset() {
        orderedIds.clear();
        sortModeActive = false;
        draggingCardId = -1;
    }

    /**
     * Synchronizes local order with the latest authoritative server hand without auto-sorting.
     * Removed cards are dropped; newly drawn cards are appended at the end in server order.
     */
    public List<Card> syncAndOrder(List<Card> serverHand) {
        if (serverHand == null || serverHand.isEmpty()) {
            orderedIds.clear();
            draggingCardId = -1;
            return List.of();
        }
        Map<Integer, Card> byId = new HashMap<>(serverHand.size() * 2);
        for (Card c : serverHand) {
            byId.put(c.getId(), c);
        }
        orderedIds.removeIf(id -> !byId.containsKey(id));
        for (Card c : serverHand) {
            int id = c.getId();
            if (!orderedIds.contains(id)) {
                orderedIds.add(id);
            }
        }
        if (draggingCardId >= 0 && !byId.containsKey(draggingCardId)) {
            draggingCardId = -1;
        }
        List<Card> result = new ArrayList<>(orderedIds.size());
        for (int id : orderedIds) {
            Card c = byId.get(id);
            if (c != null) {
                result.add(c);
            }
        }
        return result;
    }

    /**
     * Performs a one-shot auto-sort of the local hand order by rank only (ignoring suits),
     * without enabling persistent auto-sorting.
     * When {@code trumpSuit} is non-null (Durak), trump cards are placed on the right side ascending by rank.
     */
    public void autoSort(List<Card> serverHand, Suit trumpSuit) {
        if (serverHand == null || serverHand.isEmpty()) {
            orderedIds.clear();
            return;
        }
        List<Card> sorted = new ArrayList<>(syncAndOrder(serverHand));
        if (trumpSuit != null) {
            sorted.sort((a, b) -> {
                boolean aTrump = a.suit() == trumpSuit;
                boolean bTrump = b.suit() == trumpSuit;
                if (aTrump != bTrump) {
                    return aTrump ? 1 : -1;
                }
                return Integer.compare(a.rank().getValue(), b.rank().getValue());
            });
        } else {
            sorted.sort(Comparator.comparingInt(c -> c.rank().getValue()));
        }
        orderedIds.clear();
        for (Card c : sorted) {
            orderedIds.add(c.getId());
        }
    }

    public boolean beginDrag(int cardId) {
        if (!sortModeActive || cardId < 0 || !orderedIds.contains(cardId)) {
            return false;
        }
        draggingCardId = cardId;
        return true;
    }

    /**
     * Moves the currently dragged card to the slot currently occupied by {@code targetCardId}.
     *
     * @return {@code true} if the card order actually changed
     */
    public boolean dragOver(int targetCardId) {
        if (!sortModeActive || draggingCardId < 0 || targetCardId < 0 || targetCardId == draggingCardId) {
            return false;
        }
        int fromIdx = orderedIds.indexOf(draggingCardId);
        int toIdx = orderedIds.indexOf(targetCardId);
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) {
            return false;
        }
        orderedIds.remove(fromIdx);
        orderedIds.add(toIdx, draggingCardId);
        return true;
    }

    public void endDrag() {
        draggingCardId = -1;
    }
}
