package com.durakmod.core.lobby;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic registry of virtual AI bot identities shared across all table games.
 */
public final class BotIdentityRegistry {
    public static final int MAX_LOBBY_BOTS = 5;
    public static final int MAX_SUB_BOTS = 6;

    private static final String[] BOT_NAMES = {
            "Бот Стив", "Бот Алекс", "Бот Житель", "Бот Голем", "Бот Пиглин"
    };
    private static final UUID[] BOT_UUIDS = new UUID[MAX_LOBBY_BOTS];
    private static final UUID[] SUB_BOT_UUIDS = new UUID[MAX_SUB_BOTS];
    private static final Set<UUID> BOT_UUID_SET = new HashSet<>();

    static {
        for (int i = 0; i < MAX_LOBBY_BOTS; i++) {
            BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("durakmod:ai_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(BOT_UUIDS[i]);
        }
        for (int i = 0; i < MAX_SUB_BOTS; i++) {
            SUB_BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("durakmod:sub_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(SUB_BOT_UUIDS[i]);
        }
    }

    private BotIdentityRegistry() {
    }

    public static boolean isBotUuid(UUID uuid) {
        return uuid != null && BOT_UUID_SET.contains(uuid);
    }

    public static SeatPlayerInfo getBotInfo(int index) {
        return getBotInfo(index, -1);
    }

    public static SeatPlayerInfo getBotInfo(int index, int chairSlotIndex) {
        int clamped = Math.floorMod(index, MAX_LOBBY_BOTS);
        return new SeatPlayerInfo(BOT_UUIDS[clamped], BOT_NAMES[clamped], chairSlotIndex);
    }

    public static UUID getSubBotUuid(int index) {
        return SUB_BOT_UUIDS[Math.floorMod(index, SUB_BOT_UUIDS.length)];
    }

    public static String formatSubBotName(String originalName) {
        return "Бот (" + originalName + ")";
    }

    public static List<SeatPlayerInfo> buildEffectiveSeats(List<SeatPlayerInfo> humanSeated,
                                                           int botCount,
                                                           int maxPlayers) {
        boolean hasChairIndices = false;
        for (SeatPlayerInfo h : humanSeated) {
            if (h != null && h.chairSlotIndex() >= 0 && h.chairSlotIndex() < maxPlayers) {
                hasChairIndices = true;
                break;
            }
        }

        int effectiveBots = Math.min(Math.min(botCount, MAX_LOBBY_BOTS), Math.max(0, maxPlayers - humanSeated.size()));
        if (!hasChairIndices) {
            List<SeatPlayerInfo> next = new ArrayList<>(humanSeated);
            for (int i = 0; i < effectiveBots; i++) {
                next.add(getBotInfo(i));
            }
            return next;
        }

        SeatPlayerInfo[] ring = new SeatPlayerInfo[maxPlayers];
        int firstHumanSlot = -1;
        for (SeatPlayerInfo h : humanSeated) {
            if (h == null) {
                continue;
            }
            int idx = h.chairSlotIndex();
            if (idx >= 0 && idx < maxPlayers && ring[idx] == null) {
                ring[idx] = h;
                if (firstHumanSlot == -1) {
                    firstHumanSlot = idx;
                }
            }
        }
        // Fallback for any human lacking a valid slot index
        for (SeatPlayerInfo h : humanSeated) {
            if (h == null) {
                continue;
            }
            boolean placed = false;
            for (int i = 0; i < maxPlayers; i++) {
                if (ring[i] != null && ring[i].uuid().equals(h.uuid())) {
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                for (int i = 0; i < maxPlayers; i++) {
                    if (ring[i] == null) {
                        ring[i] = new SeatPlayerInfo(h.uuid(), h.name(), i);
                        if (firstHumanSlot == -1) {
                            firstHumanSlot = i;
                        }
                        break;
                    }
                }
            }
        }

        if (effectiveBots > 0) {
            int startSlot = firstHumanSlot >= 0 ? firstHumanSlot : 0;
            List<Integer> freeSlots = new ArrayList<>();
            for (int step = 1; step <= maxPlayers; step++) {
                int s = (startSlot + step) % maxPlayers;
                if (ring[s] == null) {
                    freeSlots.add(s);
                }
            }
            for (int k = 0; k < effectiveBots && !freeSlots.isEmpty(); k++) {
                int pickIdx = (int) Math.floor((k + 0.5) * freeSlots.size() / effectiveBots);
                pickIdx = Math.max(0, Math.min(freeSlots.size() - 1, pickIdx));
                int slotIdx = freeSlots.get(pickIdx);
                ring[slotIdx] = getBotInfo(k, slotIdx);
            }
        }

        List<SeatPlayerInfo> ordered = new ArrayList<>(maxPlayers);
        for (int i = 0; i < maxPlayers; i++) {
            if (ring[i] != null) {
                ordered.add(ring[i]);
            }
        }
        return ordered;
    }
}
