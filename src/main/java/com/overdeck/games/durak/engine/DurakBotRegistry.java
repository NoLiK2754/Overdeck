package com.overdeck.games.durak.engine;

import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;

import java.util.List;
import java.util.UUID;

/**
 * Durak-specific AI bot scheduling. Bot UUIDs and names are delegated to {@link BotIdentityRegistry}.
 */
final class DurakBotRegistry {

    private DurakBotRegistry() {
    }

    record BotMove(UUID botUuid, DurakBotAI.Decision decision) {
    }

    static boolean isBotUuid(UUID uuid) {
        return BotIdentityRegistry.isBotUuid(uuid);
    }

    static UUID getSubBotUuid(int index) {
        return BotIdentityRegistry.getSubBotUuid(index);
    }

    static String formatSubBotName(String originalName) {
        return BotIdentityRegistry.formatSubBotName(originalName);
    }

    static List<SeatPlayerInfo> buildEffectiveSeats(List<SeatPlayerInfo> humanSeated, int botCount) {
        return BotIdentityRegistry.buildEffectiveSeats(humanSeated, botCount, DurakGameEngine.MAX_PLAYERS);
    }

    static BotMove findNextBotDecision(DurakGameEngine engine,
                                       DurakGamePhase phase,
                                       List<DurakPlayerSeatState> matchPlayers,
                                       List<DurakTableSlot> tableSlots,
                                       int mainAttackerIndex,
                                       int defenderIndex,
                                       UUID currentDrawerUuid) {
        if (!phase.isInMatch() || phase == DurakGamePhase.PAUSED) {
            return null;
        }

        // Priority 0: Manual drawing phase
        if (phase == DurakGamePhase.DRAWING) {
            if (currentDrawerUuid != null && isBotUuid(currentDrawerUuid)) {
                return new BotMove(currentDrawerUuid, DurakBotAI.Decision.DRAW);
            }
            return null;
        }

        // Priority 0.5: Catch bluffs that triggered the single combined bot detection roll
        if (phase == DurakGamePhase.ATTACKING || phase == DurakGamePhase.DEFENDING || phase == DurakGamePhase.TAKING_THROW_IN) {
            BotMove bluffCatch = findBotBluffCatch(matchPlayers, tableSlots, mainAttackerIndex, defenderIndex);
            if (bluffCatch != null) {
                return bluffCatch;
            }
        }

        // Priority 1: Defender bot during DEFENDING
        if (phase == DurakGamePhase.DEFENDING && defenderIndex >= 0 && defenderIndex < matchPlayers.size()) {
            DurakPlayerSeatState def = matchPlayers.get(defenderIndex);
            if (def.isActive() && isBotUuid(def.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(engine, def.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(def.getUuid(), d);
                }
            }
        }

        // Priority 2: Main attacker bot during empty ATTACKING
        if (phase == DurakGamePhase.ATTACKING && tableSlots.isEmpty()
                && mainAttackerIndex >= 0 && mainAttackerIndex < matchPlayers.size()) {
            DurakPlayerSeatState atk = matchPlayers.get(mainAttackerIndex);
            if (atk.isActive() && isBotUuid(atk.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(engine, atk.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(atk.getUuid(), d);
                }
            }
        }

        // Priority 3: Any active bot in clockwise order starting from mainAttackerIndex
        int n = matchPlayers.size();
        int start = mainAttackerIndex >= 0 ? mainAttackerIndex : 0;
        for (int offset = 0; offset < n; offset++) {
            DurakPlayerSeatState ps = matchPlayers.get((start + offset) % n);
            if (ps.isActive() && isBotUuid(ps.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(engine, ps.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(ps.getUuid(), d);
                }
            }
        }
        return null;
    }

    private static BotMove findBotBluffCatch(List<DurakPlayerSeatState> matchPlayers,
                                             List<DurakTableSlot> tableSlots,
                                             int mainAttackerIndex,
                                             int defenderIndex) {
        int n = matchPlayers.size();
        if (n == 0 || tableSlots.isEmpty()) {
            return null;
        }
        int start = mainAttackerIndex >= 0 ? mainAttackerIndex : 0;

        for (int slotIndex = 0; slotIndex < tableSlots.size(); slotIndex++) {
            DurakTableSlot slot = tableSlots.get(slotIndex);

            // Defense bluff: pick ONE active non-defender bot (clockwise from mainAttackerIndex)
            if (slot.isDefenseBluffed() && slot.isDefenseBluffBotDetected()) {
                for (int offset = 0; offset < n; offset++) {
                    int idx = (start + offset) % n;
                    if (idx == defenderIndex) {
                        continue;
                    }
                    DurakPlayerSeatState ps = matchPlayers.get(idx);
                    if (ps.isActive() && isBotUuid(ps.getUuid())) {
                        return new BotMove(ps.getUuid(), DurakBotAI.Decision.inspectBluff(slotIndex));
                    }
                }
            }

            // Attack / throw-in bluff: pick ONE active bot != attackerUuid (prefer defender if active bot)
            if (slot.isAttackBluffed() && slot.isAttackBluffBotDetected()) {
                if (defenderIndex >= 0 && defenderIndex < n) {
                    DurakPlayerSeatState def = matchPlayers.get(defenderIndex);
                    if (def.isActive() && isBotUuid(def.getUuid()) && !def.getUuid().equals(slot.getAttackerUuid())) {
                        return new BotMove(def.getUuid(), DurakBotAI.Decision.inspectBluff(slotIndex));
                    }
                }
                for (int offset = 0; offset < n; offset++) {
                    DurakPlayerSeatState ps = matchPlayers.get((start + offset) % n);
                    if (ps.isActive() && isBotUuid(ps.getUuid()) && !ps.getUuid().equals(slot.getAttackerUuid())) {
                        return new BotMove(ps.getUuid(), DurakBotAI.Decision.inspectBluff(slotIndex));
                    }
                }
            }
        }
        return null;
    }
}
