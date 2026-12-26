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
        int clamped = Math.floorMod(index, MAX_LOBBY_BOTS);
        return new SeatPlayerInfo(BOT_UUIDS[clamped], BOT_NAMES[clamped]);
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
        List<SeatPlayerInfo> next = new ArrayList<>(humanSeated);
        int effectiveBots = Math.min(Math.min(botCount, MAX_LOBBY_BOTS), Math.max(0, maxPlayers - next.size()));
        for (int i = 0; i < effectiveBots; i++) {
            next.add(getBotInfo(i));
        }
        return next;
    }
}
