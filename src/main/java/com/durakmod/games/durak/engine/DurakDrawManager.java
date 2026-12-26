package com.durakmod.games.durak.engine;

import com.durakmod.core.card.Card;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Manages the manual post-bout card draw queue in classic Durak draw order (defender always last).
 */
final class DurakDrawManager {
    private final List<UUID> drawQueue = new ArrayList<>();
    private boolean pendingBoutDefenderTook = false;

    void clear() {
        drawQueue.clear();
    }

    void reset() {
        drawQueue.clear();
        pendingBoutDefenderTook = false;
    }

    boolean isPendingBoutDefenderTook() {
        return pendingBoutDefenderTook;
    }

    void setPendingBoutDefenderTook(boolean pendingBoutDefenderTook) {
        this.pendingBoutDefenderTook = pendingBoutDefenderTook;
    }

    UUID getCurrentDrawerUuid() {
        return drawQueue.isEmpty() ? null : drawQueue.get(0);
    }

    /**
     * Populates drawQueue in exact classic draw order:
     * 1) Main attacker and throw-in/transfer participants in order of participation (excluding current defender)
     * 2) Remaining active players clockwise starting from mainAttackerIndex (excluding current defender)
     * 3) Current defender ALWAYS last (even after transfers)
     */
    boolean buildQueue(List<DurakPlayerSeatState> players,
                       int mainAttackerIndex,
                       int defenderIndex,
                       LinkedHashSet<UUID> boutAttackerOrder,
                       int refillTarget) {
        drawQueue.clear();
        Set<UUID> added = new HashSet<>();
        UUID defenderUuid = (defenderIndex >= 0 && defenderIndex < players.size())
                ? players.get(defenderIndex).getUuid()
                : null;

        for (UUID attackerId : boutAttackerOrder) {
            if (!Objects.equals(attackerId, defenderUuid)) {
                DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(players, attackerId);
                if (ps != null && ps.isActive() && ps.getHand().size() < refillTarget && added.add(ps.getUuid())) {
                    drawQueue.add(ps.getUuid());
                }
            }
        }

        int n = players.size();
        int start = mainAttackerIndex >= 0 ? mainAttackerIndex : 0;
        for (int offset = 0; offset < n; offset++) {
            int idx = (start + offset) % n;
            DurakPlayerSeatState ps = players.get(idx);
            if (!Objects.equals(ps.getUuid(), defenderUuid)
                    && ps.isActive()
                    && ps.getHand().size() < refillTarget
                    && added.add(ps.getUuid())) {
                drawQueue.add(ps.getUuid());
            }
        }

        if (defenderUuid != null) {
            DurakPlayerSeatState defender = players.get(defenderIndex);
            if (defender.isActive() && defender.getHand().size() < refillTarget && added.add(defender.getUuid())) {
                drawQueue.add(defender.getUuid());
            }
        }

        return !drawQueue.isEmpty();
    }

    boolean drawOne(UUID playerUuid, List<Card> deck, List<DurakPlayerSeatState> players, int refillTarget) {
        if (deck.isEmpty() || drawQueue.isEmpty()) {
            return false;
        }
        if (!Objects.equals(drawQueue.get(0), playerUuid)) {
            return false;
        }
        DurakPlayerSeatState drawer = DurakMoveValidator.findPlayer(players, playerUuid);
        if (drawer == null || !drawer.isActive() || drawer.getHand().size() >= refillTarget) {
            return false;
        }
        drawer.getHand().add(deck.remove(0));
        return true;
    }

    /**
     * Drops ineligible players from the front of the queue.
     * Returns true if the manual drawing phase is now finished.
     */
    boolean advanceQueue(List<Card> deck, List<DurakPlayerSeatState> players, int refillTarget) {
        while (!drawQueue.isEmpty()) {
            DurakPlayerSeatState head = DurakMoveValidator.findPlayer(players, drawQueue.get(0));
            if (head == null || !head.isActive() || head.getHand().size() >= refillTarget) {
                drawQueue.remove(0);
            } else {
                break;
            }
        }
        return deck.isEmpty() || drawQueue.isEmpty();
    }

    void remapUuid(UUID oldUuid, UUID newUuid) {
        for (int i = 0; i < drawQueue.size(); i++) {
            if (drawQueue.get(i).equals(oldUuid)) {
                drawQueue.set(i, newUuid);
            }
        }
    }
}
