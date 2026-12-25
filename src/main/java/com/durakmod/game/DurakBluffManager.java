package com.durakmod.game;

import java.util.List;
import java.util.UUID;

/**
 * Handles the bluff ("Ложное покрытие") mechanic and caught-bluff event queue.
 */
final class DurakBluffManager {
    private DurakGameEngine.BluffCheckResult lastBluffCaughtEvent;

    boolean canDefenderBluff(UUID playerUuid, PlayerSessionStats stats) {
        return !DurakBotRegistry.isBotUuid(playerUuid) && (stats == null || !stats.hasBluffedThisGame());
    }

    DurakGameEngine.BluffCheckResult inspectBluff(GamePhase phase,
                                                  List<PlayerSeatState> players,
                                                  int mainAttackerIndex,
                                                  int defenderIndex,
                                                  List<TableSlot> tableSlots,
                                                  UUID inspectorUuid,
                                                  int slotIndex,
                                                  PlayerSessionStats defenderStats) {
        if (phase != GamePhase.ATTACKING && phase != GamePhase.DEFENDING && phase != GamePhase.TAKING_THROW_IN) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        int inspectorIdx = DurakMoveValidator.findPlayerIndex(players, inspectorUuid);
        if (inspectorIdx == -1 || inspectorIdx != mainAttackerIndex) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        PlayerSeatState inspector = players.get(inspectorIdx);
        if (!inspector.isActive()) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        if (slotIndex < 0 || slotIndex >= tableSlots.size()) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }
        TableSlot slot = tableSlots.get(slotIndex);
        if (!slot.isDefended() || !slot.isBluffed()) {
            return DurakGameEngine.BluffCheckResult.MISS;
        }

        PlayerSeatState defender = players.get(defenderIndex);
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
