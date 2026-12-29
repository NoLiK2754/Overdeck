package com.overdeck.games.durak.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-Java manager for the 3D bluff-inspection magnifier dispenser, active holders,
 * canonical tabletop cursor coordinates, and transient event queue.
 */
final class DurakMagnifierManager {
    static final float BASE_X = -0.92F;
    static final float BASE_Z = 0.32F;
    private static final float COORD_LIMIT = 1.55F;

    record HeldPosition(float tableX, float tableZ) {
    }

    private final Map<UUID, HeldPosition> activeHolders = new LinkedHashMap<>();
    private final List<DurakEvent> pendingEvents = new ArrayList<>();
    private boolean positionDirty = false;

    boolean isHolding(UUID playerUuid) {
        return playerUuid != null && activeHolders.containsKey(playerUuid);
    }

    Map<UUID, HeldPosition> getActiveHoldersView() {
        return Collections.unmodifiableMap(activeHolders);
    }

    boolean canUseMagnifier(boolean bluffEnabled,
                            DurakGamePhase phase,
                            List<DurakPlayerSeatState> matchPlayers,
                            UUID playerUuid,
                            DurakPlayerSessionStats stats) {
        if (!bluffEnabled || playerUuid == null || DurakBotRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        if (phase != DurakGamePhase.ATTACKING
                && phase != DurakGamePhase.DEFENDING
                && phase != DurakGamePhase.TAKING_THROW_IN) {
            return false;
        }
        DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, playerUuid);
        if (ps == null || !ps.isActive()) {
            return false;
        }
        int misses = stats != null ? stats.getMagnifierMissesThisGame() : 0;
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
        return true;
    }

    boolean drop(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        return activeHolders.remove(playerUuid) != null;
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
        activeHolders.put(playerUuid, new HeldPosition(cx, cz));
        positionDirty = true;
        return true;
    }

    boolean consumePositionDirty() {
        boolean dirty = positionDirty;
        positionDirty = false;
        return dirty;
    }

    void pruneInactive(boolean bluffEnabled,
                       DurakGamePhase phase,
                       List<DurakPlayerSeatState> matchPlayers,
                       Map<UUID, DurakPlayerSessionStats> sessionStats) {
        if (!bluffEnabled
                || (phase != DurakGamePhase.ATTACKING
                && phase != DurakGamePhase.DEFENDING
                && phase != DurakGamePhase.TAKING_THROW_IN)) {
            activeHolders.clear();
            positionDirty = false;
            return;
        }
        activeHolders.keySet().removeIf(uuid -> {
            DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, uuid);
            if (ps == null || !ps.isActive()) {
                return true;
            }
            DurakPlayerSessionStats st = sessionStats.get(uuid);
            return st != null && st.getMagnifierMissesThisGame() >= DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME;
        });
    }

    void clearHolders() {
        activeHolders.clear();
        positionDirty = false;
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

    void clearAll() {
        activeHolders.clear();
        pendingEvents.clear();
        positionDirty = false;
    }
}
