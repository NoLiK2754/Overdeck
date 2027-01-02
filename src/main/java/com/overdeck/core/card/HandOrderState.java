package com.overdeck.core.card;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Pure Java client-local hand order and manual drag-and-drop sorting state shared across all card games.
 * Preserves the player's chosen card order across server snapshot updates, appends newly drawn cards
 * without reshuffling existing ones, and supports one-shot auto-sorting.
 */
public final class HandOrderState {
    private final List<Integer> orderedIds = new ArrayList<>();
    private boolean sortModeActive = false;
    private int draggingCardId = -1;
    private int[] cachedServerIds = null;
    private List<Card> cachedOrdered = List.of();
    private boolean cacheValid = false;

    private void invalidateCache() {
        cacheValid = false;
    }

    public boolean isSortModeActive() {
        return sortModeActive;
    }

    public boolean toggleSortMode() {
        if (!sortModeActive && orderedIds.size() <= 1) {
            return false;
        }
        sortModeActive = !sortModeActive;
        if (!sortModeActive) {
            draggingCardId = -1;
        }
        return sortModeActive;
    }

    public void setSortModeActive(boolean active) {
        if (active && orderedIds.size() <= 1) {
            this.sortModeActive = false;
            this.draggingCardId = -1;
            return;
        }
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
        cachedServerIds = null;
        cachedOrdered = List.of();
        cacheValid = false;
    }

    /**
     * Synchronizes local order with the latest authoritative server hand without auto-sorting.
     * Removed cards are dropped; newly drawn cards are appended at the end in server order.
     */
    public List<Card> syncAndOrder(List<Card> serverHand) {
        if (serverHand == null || serverHand.isEmpty()) {
            orderedIds.clear();
            sortModeActive = false;
            draggingCardId = -1;
            cachedServerIds = null;
            cachedOrdered = List.of();
            cacheValid = true;
            return List.of();
        }
        int sz = serverHand.size();
        if (cacheValid && cachedServerIds != null && cachedServerIds.length == sz) {
            boolean same = true;
            for (int i = 0; i < sz; i++) {
                if (cachedServerIds[i] != serverHand.get(i).getId()) {
                    same = false;
                    break;
                }
            }
            if (same) {
                return cachedOrdered;
            }
        }

        int[] newServerIds = new int[sz];
        long presentMask = 0L;
        for (int i = 0; i < sz; i++) {
            int id = serverHand.get(i).getId();
            newServerIds[i] = id;
            if (id >= 0 && id < 64) {
                presentMask |= (1L << id);
            }
        }

        final long mask = presentMask;
        orderedIds.removeIf(id -> id < 0 || id >= 64 || (mask & (1L << id)) == 0L);

        long orderedMask = 0L;
        for (int i = 0; i < orderedIds.size(); i++) {
            int id = orderedIds.get(i);
            if (id >= 0 && id < 64) {
                orderedMask |= (1L << id);
            }
        }
        for (int i = 0; i < sz; i++) {
            int id = newServerIds[i];
            if (id >= 0 && id < 64 && (orderedMask & (1L << id)) == 0L) {
                orderedIds.add(id);
                orderedMask |= (1L << id);
            }
        }

        if (orderedIds.size() <= 1) {
            sortModeActive = false;
            draggingCardId = -1;
        } else if (draggingCardId >= 0 && (draggingCardId >= 64 || (presentMask & (1L << draggingCardId)) == 0L)) {
            draggingCardId = -1;
        }

        List<Card> result = new ArrayList<>(orderedIds.size());
        for (int i = 0; i < orderedIds.size(); i++) {
            result.add(Card.fromId(orderedIds.get(i)));
        }
        cachedServerIds = newServerIds;
        cachedOrdered = List.copyOf(result);
        cacheValid = true;
        return cachedOrdered;
    }

    /**
     * Performs a one-shot auto-sort of the local hand order by rank,
     * without enabling persistent auto-sorting.
     * When {@code trumpSuit} is non-null (Durak), trump cards are placed on the right side ascending by rank.
     * When {@code trumpSuit} is null (e.g. Queen of Spades), cards are sorted ascending by rank with same-color
     * suits grouped together so matching pairs sit adjacent.
     */
    public void autoSort(List<Card> serverHand, Suit trumpSuit) {
        draggingCardId = -1;
        invalidateCache();
        if (serverHand == null || serverHand.isEmpty()) {
            orderedIds.clear();
            sortModeActive = false;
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
                int rankCmp = Integer.compare(a.rank().getValue(), b.rank().getValue());
                if (rankCmp != 0) {
                    return rankCmp;
                }
                return Integer.compare(a.suit().ordinal(), b.suit().ordinal());
            });
        } else {
            sorted.sort((a, b) -> {
                int rankCmp = Integer.compare(a.rank().getValue(), b.rank().getValue());
                if (rankCmp != 0) {
                    return rankCmp;
                }
                int colorCmp = Boolean.compare(a.suit().isRed(), b.suit().isRed());
                if (colorCmp != 0) {
                    return colorCmp;
                }
                return Integer.compare(a.suit().ordinal(), b.suit().ordinal());
            });
        }
        orderedIds.clear();
        for (Card c : sorted) {
            orderedIds.add(c.getId());
        }
        if (orderedIds.size() <= 1) {
            sortModeActive = false;
        }
        invalidateCache();
    }

    /**
     * Performs a one-shot random shuffle of the local hand order (guaranteeing the visual order
     * actually changes whenever at least two cards are held). Used by Queen of Spades.
     */
    public void randomShuffle(List<Card> serverHand) {
        randomShuffle(serverHand, null);
    }

    public void randomShuffle(List<Card> serverHand, RandomGenerator random) {
        draggingCardId = -1;
        sortModeActive = false;
        invalidateCache();
        if (serverHand == null || serverHand.isEmpty()) {
            orderedIds.clear();
            return;
        }
        syncAndOrder(serverHand);
        if (orderedIds.size() >= 2) {
            if (random != null) {
                HandShuffler.shuffleGuaranteedChange(orderedIds, random);
            } else {
                HandShuffler.shuffleGuaranteedChange(orderedIds);
            }
        }
        invalidateCache();
    }

    public boolean beginDrag(int cardId) {
        if (!sortModeActive || orderedIds.size() <= 1 || cardId < 0 || !orderedIds.contains(cardId)) {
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
        invalidateCache();
        return true;
    }

    public void endDrag() {
        draggingCardId = -1;
    }
}
