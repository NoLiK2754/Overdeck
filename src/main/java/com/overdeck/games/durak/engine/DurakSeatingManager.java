package com.overdeck.games.durak.engine;

import com.overdeck.core.lobby.SeatPlayerInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Manages seated human players, virtual bot count, effective seat ordering, and equal-rights table control.
 */
final class DurakSeatingManager {
    private final List<SeatPlayerInfo> humanSeated = new ArrayList<>();
    private final List<SeatPlayerInfo> currentlySeated = new ArrayList<>();
    private int botCount = 0;

    int getBotCount() {
        return botCount;
    }

    void setBotCount(int count) {
        this.botCount = Math.max(0, Math.min(DurakGameEngine.MAX_BOTS, count));
        rebuildEffectiveSeated();
    }

    List<SeatPlayerInfo> getHumanSeated() {
        return humanSeated;
    }

    List<SeatPlayerInfo> getCurrentlySeated() {
        return currentlySeated;
    }

    UUID getHostUuid(List<DurakPlayerSeatState> matchPlayers) {
        if (!humanSeated.isEmpty()) {
            return humanSeated.get(0).uuid();
        }
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (!DurakBotRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                return ps.getUuid();
            }
        }
        return null;
    }

    boolean canControlTable(UUID actorUuid, List<DurakPlayerSeatState> matchPlayers) {
        if (actorUuid == null || DurakBotRegistry.isBotUuid(actorUuid)) {
            return false;
        }
        for (SeatPlayerInfo info : humanSeated) {
            if (info.uuid().equals(actorUuid)) {
                return true;
            }
        }
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (!DurakBotRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                if (ps.getUuid().equals(actorUuid)) {
                    return true;
                }
            }
        }
        return false;
    }

    boolean rebuildEffectiveSeated() {
        List<SeatPlayerInfo> next = DurakBotRegistry.buildEffectiveSeats(humanSeated, botCount);
        boolean changed = !currentlySeated.equals(next);
        currentlySeated.clear();
        currentlySeated.addAll(next);
        return changed;
    }

    boolean addBot(DurakGamePhase phase, UUID actorUuid, List<DurakPlayerSeatState> matchPlayers, int maxPlayers) {
        if (phase != DurakGamePhase.LOBBY && phase != DurakGamePhase.FINISHED) {
            return false;
        }
        if (!canControlTable(actorUuid, matchPlayers)) {
            return false;
        }
        int cap = Math.min(DurakGameEngine.MAX_PLAYERS, Math.max(DurakGameEngine.MIN_PLAYERS, maxPlayers));
        int maxAllowedBots = Math.max(0, cap - humanSeated.size());
        if (botCount >= maxAllowedBots || botCount >= DurakGameEngine.MAX_BOTS) {
            return false;
        }
        botCount++;
        rebuildEffectiveSeated();
        return true;
    }

    void clampBotsForMaxPlayers(int maxPlayers) {
        int cap = Math.min(DurakGameEngine.MAX_PLAYERS, Math.max(DurakGameEngine.MIN_PLAYERS, maxPlayers));
        int maxAllowedBots = Math.max(0, cap - humanSeated.size());
        if (botCount > maxAllowedBots) {
            botCount = maxAllowedBots;
            rebuildEffectiveSeated();
        }
    }

    boolean removeBot(DurakGamePhase phase, UUID actorUuid, List<DurakPlayerSeatState> matchPlayers) {
        if (phase != DurakGamePhase.LOBBY && phase != DurakGamePhase.FINISHED) {
            return false;
        }
        if (!canControlTable(actorUuid, matchPlayers)) {
            return false;
        }
        if (botCount <= 0) {
            return false;
        }
        botCount--;
        rebuildEffectiveSeated();
        return true;
    }

    boolean syncHumans(List<SeatPlayerInfo> seatedClockwise, int maxPlayers) {
        List<SeatPlayerInfo> clampedHumans = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (SeatPlayerInfo info : seatedClockwise) {
            if (info != null && info.uuid() != null && !DurakBotRegistry.isBotUuid(info.uuid()) && seen.add(info.uuid())) {
                clampedHumans.add(info);
                if (clampedHumans.size() >= DurakGameEngine.MAX_PLAYERS) {
                    break;
                }
            }
        }

        boolean humansChanged = !humanSeated.equals(clampedHumans);
        humanSeated.clear();
        humanSeated.addAll(clampedHumans);

        int cap = Math.min(DurakGameEngine.MAX_PLAYERS, Math.max(DurakGameEngine.MIN_PLAYERS, maxPlayers));
        int maxBotsAllowed = Math.max(0, cap - humanSeated.size());
        if (botCount > maxBotsAllowed) {
            botCount = maxBotsAllowed;
            humansChanged = true;
        }

        boolean effectiveChanged = rebuildEffectiveSeated();
        return humansChanged || effectiveChanged;
    }

    boolean removeHuman(UUID playerUuid) {
        boolean removed = humanSeated.removeIf(p -> p.uuid().equals(playerUuid));
        rebuildEffectiveSeated();
        return removed;
    }

    void populateMatchPlayers(List<DurakPlayerSeatState> matchPlayers) {
        matchPlayers.clear();
        for (SeatPlayerInfo info : currentlySeated) {
            matchPlayers.add(new DurakPlayerSeatState(info.uuid(), info.name(), info.chairSlotIndex()));
        }
    }

    String getLobbyHostName() {
        return !humanSeated.isEmpty() ? humanSeated.get(0).name() : currentlySeated.get(0).name();
    }
}
