package com.durakmod.games.durak.engine;

import com.durakmod.core.card.Card;
import java.util.List;
import java.util.UUID;

/**
 * Handles the bluff ("Ложное покрытие") mechanic and caught-bluff event queue.
 */
final class DurakBluffManager {
    private DurakGameEngine.BluffCheckResult lastBluffCaughtEvent;

    boolean canDefenderBluff(UUID playerUuid, DurakPlayerSessionStats stats) {
        return !DurakBotRegistry.isBotUuid(playerUuid) && (stats == null || !stats.hasBluffedThisGame());
    }

    DurakGameEngine.BluffCheckResult inspectBluff(DurakGamePhase phase,
                                                  List<DurakPlayerSeatState> players,
                                                  int mainAttackerIndex,
                                                  int defenderIndex,
                                                  List<DurakTableSlot> tableSlots,
                                                  UUID inspectorUuid,
                                                  int slotIndex,
                                                  DurakPlayerSessionStats defenderStats) {
        if (phase != DurakGamePhase.ATTACKING && phase != DurakGamePhase.DEFENDING && phase != DurakGamePhase.TAKING_THROW_IN) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        int inspectorIdx = DurakMoveValidator.findPlayerIndex(players, inspectorUuid);
        if (inspectorIdx == -1 || inspectorIdx != mainAttackerIndex) {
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
        if (!slot.isDefended() || !slot.isBluffed()) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }

        DurakPlayerSeatState defender = players.get(defenderIndex);
        defenderStats.setHasBluffedThisGame(true);
        Card falseCard = slot.removeDefenseCard();
        defender.getHand().add(falseCard);
        DurakGameEngine.BluffCheckResult result =
                new DurakGameEngine.BluffCheckResult(true, slotIndex, defender.getUuid());
        lastBluffCaughtEvent = result;
        return result;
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
