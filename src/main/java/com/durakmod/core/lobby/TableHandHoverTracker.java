package com.durakmod.core.lobby;

import java.util.Arrays;

/**
 * Pure Java per-table tracker of each seated participant's hovered hand card index.
 * Strictly stores only positional indices (0..handSize-1 or -1), never card identities.
 */
public final class TableHandHoverTracker {
    private final int[] hoveredBySeat = new int[SeatRing.SEAT_COUNT];

    public TableHandHoverTracker() {
        Arrays.fill(hoveredBySeat, -1);
    }

    public int getHoveredIndex(int seatIndex) {
        if (seatIndex < 0 || seatIndex >= hoveredBySeat.length) {
            return -1;
        }
        return hoveredBySeat[seatIndex];
    }

    public boolean setHoveredIndex(int seatIndex, int cardIndex, int handSize) {
        if (seatIndex < 0 || seatIndex >= hoveredBySeat.length) {
            return false;
        }
        int validated = (cardIndex >= 0 && cardIndex < handSize) ? cardIndex : -1;
        if (hoveredBySeat[seatIndex] == validated) {
            return false;
        }
        hoveredBySeat[seatIndex] = validated;
        return true;
    }

    public boolean clearSeat(int seatIndex) {
        if (seatIndex < 0 || seatIndex >= hoveredBySeat.length) {
            return false;
        }
        if (hoveredBySeat[seatIndex] == -1) {
            return false;
        }
        hoveredBySeat[seatIndex] = -1;
        return true;
    }

    public void clearAll() {
        Arrays.fill(hoveredBySeat, -1);
    }
}
