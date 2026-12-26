package com.durakmod.games.durak.engine;

import com.durakmod.core.card.Card;
import java.util.List;
import java.util.UUID;

/**
 * Handles the bluff ("Ложное покрытие") mechanic and caught-bluff event queue.
 */
final class DurakBluffManager {
    private DurakGameEngine.BluffCheckResult lastBluffCaughtEvent;

    boolean canPlayerBluff(UUID playerUuid, DurakPlayerSessionStats stats) {
        return !DurakBotRegistry.isBotUuid(playerUuid) && (stats == null || !stats.isBluffLockedForRound());
    }

    static double computeBotBluffDetectChance(int turnIndex) {
        double progress = Math.min(1.0, Math.max(0, turnIndex - 1) / 7.0);
        return 0.20 + 0.50 * (1.0 - Math.pow(1.0 - progress, 1.4));
    }

    DurakGameEngine.BluffCheckResult inspectBluff(DurakGamePhase phase,
                                                  List<DurakPlayerSeatState> players,
                                                  int defenderIndex,
                                                  List<DurakTableSlot> tableSlots,
                                                  UUID inspectorUuid,
                                                  int slotIndex) {
        if (phase != DurakGamePhase.ATTACKING && phase != DurakGamePhase.DEFENDING && phase != DurakGamePhase.TAKING_THROW_IN) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        int inspectorIdx = DurakMoveValidator.findPlayerIndex(players, inspectorUuid);
        if (inspectorIdx == -1) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        DurakPlayerSeatState inspector = players.get(inspectorIdx);
        if (!inspector.isActive()) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        if (slotIndex < 0 || slotIndex >= tableSlots.size()) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        DurakTableSlot slot = tableSlots.get(slotIndex);
        DurakPlayerSeatState defender = players.get(defenderIndex);

        // Priority 1: Defense bluff — any active non-defender can inspect and catch it
        if (slot.isDefenseBluffed() && inspectorIdx != defenderIndex) {
            Card falseCard = slot.removeDefenseCard();
            if (falseCard != null) {
                defender.getHand().add(falseCard);
            }
            DurakGameEngine.BluffCheckResult result =
                    new DurakGameEngine.BluffCheckResult(true, slotIndex, defender.getUuid());
            lastBluffCaughtEvent = result;
            return result;
        }

        // Priority 2: Attack / Throw-in bluff — any active player other than the bluffer can inspect and catch it
        if (slot.isAttackBluffed() && !inspectorUuid.equals(slot.getAttackerUuid())) {
            DurakTableSlot removed = tableSlots.remove(slotIndex);
            DurakPlayerSeatState bluffer = DurakMoveValidator.findPlayer(players, removed.getAttackerUuid());
            if (bluffer != null) {
                bluffer.getHand().add(removed.getAttackCard());
            }
            if (removed.getDefenseCard() != null) {
                defender.getHand().add(removed.getDefenseCard());
            }
            DurakGameEngine.BluffCheckResult result =
                    new DurakGameEngine.BluffCheckResult(true, slotIndex, removed.getAttackerUuid());
            lastBluffCaughtEvent = result;
            return result;
        }

        return DurakGameEngine.BluffCheckResult.MISS;
    }

    DurakGameEngine.BluffCheckResult pollLastBluffCaught() {
        DurakGameEngine.BluffCheckResult ev = lastBluffCaughtEvent;
        lastBluffCaughtEvent = null;
        return ev;
    }

    void clear() {
        lastBluffCaughtEvent = null;
    }
}
