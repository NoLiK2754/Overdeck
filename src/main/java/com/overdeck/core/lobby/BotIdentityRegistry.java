package com.overdeck.core.lobby;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Deterministic registry of virtual AI bot identities shared across all table games.
 */
public final class BotIdentityRegistry {
    public static final int MAX_LOBBY_BOTS = 5;
    public static final int MAX_SUB_BOTS = 6;

    public static final String SUB_BOT_NAME_KEY = "gui.overdeck.bot.name.sub";

    private static final String[] BOT_NAME_KEYS = {
            "gui.overdeck.bot.name.steve",
            "gui.overdeck.bot.name.alex",
            "gui.overdeck.bot.name.villager",
            "gui.overdeck.bot.name.golem",
            "gui.overdeck.bot.name.piglin"
    };
    private static final String[] BOT_NAMES_EN = {
            "Bot Steve", "Bot Alex", "Bot Villager", "Bot Golem", "Bot Piglin"
    };
    private static final String[] BOT_NAMES_RU = {
            "Бот Стив", "Бот Алекс", "Бот Житель", "Бот Голем", "Бот Пиглин"
    };
    private static final UUID[] BOT_UUIDS = new UUID[MAX_LOBBY_BOTS];
    private static final UUID[] SUB_BOT_UUIDS = new UUID[MAX_SUB_BOTS];
    private static final Set<UUID> BOT_UUID_SET = new HashSet<>();

    static {
        for (int i = 0; i < MAX_LOBBY_BOTS; i++) {
            BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("overdeck:ai_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(BOT_UUIDS[i]);
        }
        for (int i = 0; i < MAX_SUB_BOTS; i++) {
            SUB_BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("overdeck:sub_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(SUB_BOT_UUIDS[i]);
        }
    }

    private BotIdentityRegistry() {
    }

    public static boolean isBotUuid(UUID uuid) {
        return uuid != null && BOT_UUID_SET.contains(uuid);
    }

    public static int getLobbyBotIndex(UUID uuid) {
        if (uuid == null) {
            return -1;
        }
        for (int i = 0; i < MAX_LOBBY_BOTS; i++) {
            if (BOT_UUIDS[i].equals(uuid)) {
                return i;
            }
        }
        return -1;
    }

    public static String getLobbyBotNameKey(int index) {
        return BOT_NAME_KEYS[Math.floorMod(index, MAX_LOBBY_BOTS)];
    }

    public static String getBotNameKeyByRawName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return null;
        }
        String trimmed = rawName.trim();
        for (int i = 0; i < MAX_LOBBY_BOTS; i++) {
            if (BOT_NAMES_EN[i].equals(trimmed)
                    || BOT_NAMES_RU[i].equals(trimmed)
                    || BOT_NAME_KEYS[i].equals(trimmed)) {
                return BOT_NAME_KEYS[i];
            }
        }
        return null;
    }

    public static String extractSubBotOriginalName(String rawName) {
        if (rawName == null) {
            return null;
        }
        String trimmed = rawName.trim();
        if (trimmed.endsWith(")")) {
            if (trimmed.startsWith("Bot (") && trimmed.length() > 6) {
                return trimmed.substring(5, trimmed.length() - 1);
            }
            if (trimmed.startsWith("Бот (") && trimmed.length() > 6) {
                return trimmed.substring(5, trimmed.length() - 1);
            }
        }
        return null;
    }

    /**
     * Pure-Java bot name localizer supporting both canonical English and legacy Russian raw names,
     * substitute bot names ({@code Bot (Player)} / {@code Бот (Player)}), and comma-separated lists.
     */
    public static String localizeBotName(UUID uuid,
                                         String rawName,
                                         Function<String, String> translator,
                                         BiFunction<String, String, String> subBotTranslator) {
        if (uuid != null) {
            int idx = getLobbyBotIndex(uuid);
            if (idx >= 0) {
                return translator.apply(BOT_NAME_KEYS[idx]);
            }
        }
        if (rawName == null || rawName.isEmpty()) {
            return "";
        }
        String single = localizeSingleToken(rawName, translator, subBotTranslator);
        if (single != null) {
            return single;
        }
        if (rawName.contains(", ")) {
            String[] parts = rawName.split(", ", -1);
            boolean changed = false;
            for (int i = 0; i < parts.length; i++) {
                String localized = localizeSingleToken(parts[i], translator, subBotTranslator);
                if (localized != null) {
                    parts[i] = localized;
                    changed = true;
                }
            }
            if (changed) {
                return String.join(", ", parts);
            }
        }
        return rawName;
    }

    private static String localizeSingleToken(String token,
                                              Function<String, String> translator,
                                              BiFunction<String, String, String> subBotTranslator) {
        String key = getBotNameKeyByRawName(token);
        if (key != null) {
            return translator.apply(key);
        }
        String subOrig = extractSubBotOriginalName(token);
        if (subOrig != null) {
            return subBotTranslator.apply(SUB_BOT_NAME_KEY, subOrig);
        }
        return null;
    }

    public static SeatPlayerInfo getBotInfo(int index) {
        return getBotInfo(index, -1);
    }

    public static SeatPlayerInfo getBotInfo(int index, int chairSlotIndex) {
        int clamped = Math.floorMod(index, MAX_LOBBY_BOTS);
        return new SeatPlayerInfo(BOT_UUIDS[clamped], BOT_NAMES_EN[clamped], chairSlotIndex);
    }

    public static UUID getSubBotUuid(int index) {
        return SUB_BOT_UUIDS[Math.floorMod(index, SUB_BOT_UUIDS.length)];
    }

    public static String formatSubBotName(String originalName) {
        return "Bot (" + originalName + ")";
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
                next.add(getBotInfo(i, humanSeated.isEmpty() ? i : -1));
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
            Set<Integer> occupiedHumans = new HashSet<>();
            for (int s = 0; s < maxPlayers; s++) {
                if (ring[s] != null) {
                    occupiedHumans.add(s);
                }
            }
            List<Integer> botSlots = SmartSeatPlanner.chooseBotSlots(
                    occupiedHumans, effectiveBots, s -> s < maxPlayers && ring[s] == null);
            for (int k = 0; k < botSlots.size(); k++) {
                int s = botSlots.get(k);
                ring[s] = getBotInfo(k, s);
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
