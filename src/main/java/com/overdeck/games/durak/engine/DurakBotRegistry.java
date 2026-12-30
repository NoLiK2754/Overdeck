package com.overdeck.games.durak.engine;

import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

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
                                       UUID currentDrawerUuid,
                                       Predicate<UUID> isBusyWithMagnifier) {
        if (!phase.isInMatch() || phase == DurakGamePhase.PAUSED || phase == DurakGamePhase.FINAL_BLUFF_CHECK) {
            return null;
        }

        // Priority 0: Manual drawing phase
        if (phase == DurakGamePhase.DRAWING) {
            if (currentDrawerUuid != null && isBotUuid(currentDrawerUuid)) {
                return new BotMove(currentDrawerUuid, DurakBotAI.Decision.DRAW);
            }
            return null;
        }

        // Priority 1: Defender bot during DEFENDING
        if (phase == DurakGamePhase.DEFENDING && defenderIndex >= 0 && defenderIndex < matchPlayers.size()) {
            DurakPlayerSeatState def = matchPlayers.get(defenderIndex);
            if (def.isActive() && isBotUuid(def.getUuid()) && !isBusyWithMagnifier.test(def.getUuid())) {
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
            if (atk.isActive() && isBotUuid(atk.getUuid()) && !isBusyWithMagnifier.test(atk.getUuid())) {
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
            if (ps.isActive() && isBotUuid(ps.getUuid()) && !isBusyWithMagnifier.test(ps.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(engine, ps.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(ps.getUuid(), d);
                }
            }
        }
        return null;
    }
}
