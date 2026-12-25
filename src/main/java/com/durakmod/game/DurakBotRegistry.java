package com.durakmod.game;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Manages virtual AI bot identities, effective seat lists, and bot decision scheduling.
 */
final class DurakBotRegistry {
    private static final String[] BOT_NAMES = {
            "Бот Стив", "Бот Алекс", "Бот Житель", "Бот Голем", "Бот Пиглин"
    };
    private static final UUID[] BOT_UUIDS = new UUID[DurakGameEngine.MAX_BOTS];
    private static final UUID[] SUB_BOT_UUIDS = new UUID[DurakGameEngine.MAX_PLAYERS];
    private static final Set<UUID> BOT_UUID_SET = new HashSet<>();

    static {
        for (int i = 0; i < DurakGameEngine.MAX_BOTS; i++) {
            BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("durakmod:ai_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(BOT_UUIDS[i]);
        }
        for (int i = 0; i < DurakGameEngine.MAX_PLAYERS; i++) {
            SUB_BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("durakmod:sub_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(SUB_BOT_UUIDS[i]);
        }
    }

    private DurakBotRegistry() {
    }

    record BotMove(UUID botUuid, DurakBotAI.Decision decision) {
    }

    static boolean isBotUuid(UUID uuid) {
        return uuid != null && BOT_UUID_SET.contains(uuid);
    }

    static UUID getSubBotUuid(int index) {
        return SUB_BOT_UUIDS[Math.floorMod(index, SUB_BOT_UUIDS.length)];
    }

    static String formatSubBotName(String originalName) {
        return "Бот (" + originalName + ")";
    }

    static List<SeatPlayerInfo> buildEffectiveSeats(List<SeatPlayerInfo> humanSeated, int botCount) {
        List<SeatPlayerInfo> next = new ArrayList<>(humanSeated);
        int effectiveBots = Math.min(botCount, Math.max(0, DurakGameEngine.MAX_PLAYERS - next.size()));
        for (int i = 0; i < effectiveBots; i++) {
            next.add(new SeatPlayerInfo(BOT_UUIDS[i], BOT_NAMES[i]));
        }
        return next;
    }

    static BotMove findNextBotDecision(DurakGameEngine engine,
                                       GamePhase phase,
                                       List<PlayerSeatState> matchPlayers,
                                       List<TableSlot> tableSlots,
                                       int mainAttackerIndex,
                                       int defenderIndex,
                                       UUID currentDrawerUuid) {
        if (!phase.isInMatch() || phase == GamePhase.PAUSED) {
            return null;
        }

        // Priority 0: Manual drawing phase
        if (phase == GamePhase.DRAWING) {
            if (currentDrawerUuid != null && isBotUuid(currentDrawerUuid)) {
                return new BotMove(currentDrawerUuid, DurakBotAI.Decision.DRAW);
            }
            return null;
        }

        // Priority 1: Defender bot during DEFENDING
        if (phase == GamePhase.DEFENDING && defenderIndex >= 0 && defenderIndex < matchPlayers.size()) {
            PlayerSeatState def = matchPlayers.get(defenderIndex);
            if (def.isActive() && isBotUuid(def.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(engine, def.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(def.getUuid(), d);
                }
            }
        }

        // Priority 2: Main attacker bot during empty ATTACKING
        if (phase == GamePhase.ATTACKING && tableSlots.isEmpty()
                && mainAttackerIndex >= 0 && mainAttackerIndex < matchPlayers.size()) {
            PlayerSeatState atk = matchPlayers.get(mainAttackerIndex);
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
            PlayerSeatState ps = matchPlayers.get((start + offset) % n);
            if (ps.isActive() && isBotUuid(ps.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(engine, ps.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(ps.getUuid(), d);
                }
            }
        }
        return null;
    }
}
