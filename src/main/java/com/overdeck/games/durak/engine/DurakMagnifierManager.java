package com.overdeck.games.durak.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-Java manager for the 3D bluff-inspection magnifier dispenser, active holders (humans & bots),
 * seat-indexed miss/reputation counters, canonical tabletop coordinates, and transient event queue.
 */
final class DurakMagnifierManager {
    static final float BASE_X = -0.92F;
    static final float BASE_Z = 0.32F;
    private static final float COORD_LIMIT = 1.55F;

    private static final float SLOT_SPACING_X = 0.48F;
    private static final float SLOT_SPACING_Z = 0.56F;
    private static final float DEFENSE_OFFSET_X = 0.065F;
    private static final float DEFENSE_OFFSET_Z = 0.070F;

    record HeldPosition(float tableX, float tableZ) {
    }

    private final Map<UUID, HeldPosition> activeHolders = new LinkedHashMap<>();
    private final Map<UUID, HeldPosition> pendingCursorMoves = new LinkedHashMap<>();
    private final Map<Integer, Integer> missesBySeat = new HashMap<>();
    private final Map<Integer, Integer> caughtBluffsBySeat = new HashMap<>();
    private final List<DurakEvent> pendingEvents = new ArrayList<>();
    private boolean positionDirty = false;

    static HeldPosition computeSlotCardCoords(int slotIndex, int slotCount, boolean isDefenseCard) {
        if (slotCount <= 0 || slotIndex < 0 || slotIndex >= slotCount) {
            return new HeldPosition(0.0F, 0.0F);
        }
        int cols = slotCount <= 3 ? slotCount : (slotCount == 4 ? 2 : 3);
        int rows = (slotCount + cols - 1) / cols;
        int row = slotIndex / cols;
        int col = slotIndex % cols;
        int rowCount = (row == rows - 1) ? (slotCount - row * cols) : cols;

        float sx = (col - (rowCount - 1) * 0.5F) * SLOT_SPACING_X;
        float sz = (row - (rows - 1) * 0.5F) * SLOT_SPACING_Z;
        if (isDefenseCard) {
            sx += DEFENSE_OFFSET_X;
            sz += DEFENSE_OFFSET_Z;
        }
        return new HeldPosition(sx, sz);
    }

    boolean isHolding(UUID playerUuid) {
        return playerUuid != null && activeHolders.containsKey(playerUuid);
    }

    HeldPosition getHeldPosition(UUID playerUuid) {
        return playerUuid != null ? activeHolders.get(playerUuid) : null;
    }

    Map<UUID, HeldPosition> getActiveHoldersView() {
        return Collections.unmodifiableMap(activeHolders);
    }

    int getMissesForSeat(int seatIndex) {
        return seatIndex >= 0 ? missesBySeat.getOrDefault(seatIndex, 0) : 0;
    }

    void setMissesForSeat(int seatIndex, int misses) {
        if (seatIndex < 0) {
            return;
        }
        int clamped = Math.max(0, Math.min(DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME, misses));
        if (clamped == 0) {
            missesBySeat.remove(seatIndex);
        } else {
            missesBySeat.put(seatIndex, clamped);
        }
    }

    int incrementMissesForSeat(int seatIndex) {
        if (seatIndex < 0) {
            return 0;
        }
        int next = Math.min(DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME, getMissesForSeat(seatIndex) + 1);
        missesBySeat.put(seatIndex, next);
        return next;
    }

    Map<Integer, Integer> getMissesBySeatView() {
        return Collections.unmodifiableMap(missesBySeat);
    }

    int getCaughtBluffsForSeat(int seatIndex) {
        return seatIndex >= 0 ? caughtBluffsBySeat.getOrDefault(seatIndex, 0) : 0;
    }

    void setCaughtBluffsForSeat(int seatIndex, int count) {
        if (seatIndex < 0) {
            return;
        }
        int clamped = Math.max(0, count);
        if (clamped == 0) {
            caughtBluffsBySeat.remove(seatIndex);
        } else {
            caughtBluffsBySeat.put(seatIndex, clamped);
        }
    }

    int incrementCaughtBluffsForSeat(int seatIndex) {
        if (seatIndex < 0) {
            return 0;
        }
        int next = getCaughtBluffsForSeat(seatIndex) + 1;
        caughtBluffsBySeat.put(seatIndex, next);
        return next;
    }

    Map<Integer, Integer> getCaughtBluffsBySeatView() {
        return Collections.unmodifiableMap(caughtBluffsBySeat);
    }

    void relocateSeat(int oldSeatIndex, int newSeatIndex) {
        if (oldSeatIndex < 0 || newSeatIndex < 0 || oldSeatIndex == newSeatIndex) {
            return;
        }
        Integer misses = missesBySeat.remove(oldSeatIndex);
        if (misses != null && misses > 0) {
            missesBySeat.put(newSeatIndex, misses);
        }
        Integer caught = caughtBluffsBySeat.remove(oldSeatIndex);
        if (caught != null && caught > 0) {
            caughtBluffsBySeat.put(newSeatIndex, caught);
        }
    }

    boolean canUseMagnifier(boolean bluffEnabled,
                            DurakGamePhase phase,
                            List<DurakPlayerSeatState> matchPlayers,
                            UUID playerUuid,
                            int seatIndex,
                            DurakPlayerSessionStats stats) {
        if (!bluffEnabled || playerUuid == null) {
            return false;
        }
        if (phase != DurakGamePhase.ATTACKING
                && phase != DurakGamePhase.DEFENDING
                && phase != DurakGamePhase.TAKING_THROW_IN
                && phase != DurakGamePhase.FINAL_BLUFF_CHECK) {
            return false;
        }
        DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, playerUuid);
        if (ps == null || !ps.isActive()) {
            return false;
        }
        int seatMisses = seatIndex >= 0 ? getMissesForSeat(seatIndex) : 0;
        int statMisses = stats != null ? stats.getMagnifierMissesThisGame() : 0;
        int misses = Math.max(seatMisses, statMisses);
        return misses < DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME;
    }

    boolean pickup(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        if (activeHolders.containsKey(playerUuid)) {
            return false;
        }
        activeHolders.put(playerUuid, new HeldPosition(BASE_X, BASE_Z));
        positionDirty = true;
        return true;
    }

    boolean drop(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        boolean removed = activeHolders.remove(playerUuid) != null;
        if (removed) {
            pendingCursorMoves.remove(playerUuid);
            positionDirty = true;
        }
        return removed;
    }

    boolean updatePosition(UUID playerUuid, float tableX, float tableZ) {
        if (playerUuid == null || !activeHolders.containsKey(playerUuid)) {
            return false;
        }
        if (!Float.isFinite(tableX) || !Float.isFinite(tableZ)) {
            return false;
        }
        float cx = Math.max(-COORD_LIMIT, Math.min(COORD_LIMIT, tableX));
        float cz = Math.max(-COORD_LIMIT, Math.min(COORD_LIMIT, tableZ));
        HeldPosition prev = activeHolders.get(playerUuid);
        if (prev != null && Math.abs(prev.tableX() - cx) < 1e-4F && Math.abs(prev.tableZ() - cz) < 1e-4F) {
            return false;
        }
        HeldPosition updated = new HeldPosition(cx, cz);
        activeHolders.put(playerUuid, updated);
        pendingCursorMoves.put(playerUuid, updated);
        return true;
    }

    List<DurakEvent> drainCursorEvents() {
        if (pendingCursorMoves.isEmpty()) {
            return List.of();
        }
        List<DurakEvent> out = new ArrayList<>(pendingCursorMoves.size());
        for (Map.Entry<UUID, HeldPosition> e : pendingCursorMoves.entrySet()) {
            out.add(new DurakEvent.MagnifierCursor(e.getKey(), e.getValue().tableX(), e.getValue().tableZ()));
        }
        pendingCursorMoves.clear();
        return out;
    }

    boolean consumePositionDirty() {
        boolean dirty = positionDirty;
        positionDirty = false;
        return dirty;
    }

    void clearHolders() {
        if (!activeHolders.isEmpty()) {
            activeHolders.clear();
            pendingCursorMoves.clear();
            positionDirty = true;
        }
    }

    void enqueueEvent(DurakEvent event) {
        if (event != null) {
            pendingEvents.add(event);
        }
    }

    List<DurakEvent> drainEvents() {
        if (pendingEvents.isEmpty()) {
            return List.of();
        }
        List<DurakEvent> out = List.copyOf(pendingEvents);
        pendingEvents.clear();
        return out;
    }

    void clearRoundState() {
        activeHolders.clear();
        pendingCursorMoves.clear();
        missesBySeat.clear();
        caughtBluffsBySeat.clear();
        pendingEvents.clear();
        positionDirty = false;
    }
}
