package com.durakmod.game;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Holds cross-round session persistence state: last loser, round count, win/loss/draw stats, and epaulets.
 */
final class DurakSessionState {
    private UUID lastLoserUuid;
    private int roundsPlayed = 0;
    private final Map<UUID, PlayerSessionStats> sessionStats = new HashMap<>();
    private boolean lastMatchEpoletsAwarded = false;
    private int lastMatchEpoletsLevel = 0;

    UUID getLastLoserUuid() {
        return lastLoserUuid;
    }

    void setLastLoserUuid(UUID lastLoserUuid) {
        this.lastLoserUuid = lastLoserUuid;
    }

    int getRoundsPlayed() {
        return roundsPlayed;
    }

    void setRoundsPlayed(int roundsPlayed) {
        this.roundsPlayed = Math.max(0, roundsPlayed);
    }

    void incrementRoundsPlayed() {
        this.roundsPlayed++;
    }

    Map<UUID, PlayerSessionStats> getStatsView() {
        return Collections.unmodifiableMap(sessionStats);
    }

    Map<UUID, PlayerSessionStats> getStatsMap() {
        return sessionStats;
    }

    PlayerSessionStats getStats(UUID uuid) {
        return sessionStats.get(uuid);
    }

    PlayerSessionStats getOrCreateStats(UUID uuid) {
        return sessionStats.computeIfAbsent(uuid, k -> new PlayerSessionStats());
    }

    void putStats(UUID uuid, PlayerSessionStats stats) {
        if (uuid != null && stats != null) {
            sessionStats.put(uuid, stats);
        }
    }

    boolean isLastMatchEpoletsAwarded() {
        return lastMatchEpoletsAwarded;
    }

    int getLastMatchEpoletsLevel() {
        return lastMatchEpoletsLevel;
    }

    void resetMatchEpolets() {
        lastMatchEpoletsAwarded = false;
        lastMatchEpoletsLevel = 0;
    }

    void clear() {
        sessionStats.clear();
        roundsPlayed = 0;
        lastLoserUuid = null;
        lastMatchEpoletsAwarded = false;
        lastMatchEpoletsLevel = 0;
    }

    void recordDraw(List<PlayerSeatState> matchPlayers) {
        lastLoserUuid = null;
        for (PlayerSeatState ps : matchPlayers) {
            getOrCreateStats(ps.getUuid()).incrementDraws();
        }
    }

    void recordMatchLoss(List<PlayerSeatState> matchPlayers,
                         PlayerSeatState loser,
                         boolean deckEmpty,
                         boolean lastBoutDefenderTook,
                         List<TableSlot> lastBoutSlots) {
        UUID loserId = loser.getUuid();
        lastLoserUuid = loserId;
        for (PlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(loserId)) {
                getOrCreateStats(ps.getUuid()).incrementLosses();
            } else {
                getOrCreateStats(ps.getUuid()).incrementWins();
            }
        }
        int awarded = DurakMoveValidator.evaluateEpolets(
                deckEmpty, lastBoutDefenderTook, lastBoutSlots, getOrCreateStats(loserId));
        if (awarded > 0) {
            lastMatchEpoletsLevel = awarded;
            lastMatchEpoletsAwarded = true;
        }
    }
}
