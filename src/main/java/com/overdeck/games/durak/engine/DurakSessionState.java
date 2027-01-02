package com.overdeck.games.durak.engine;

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
    private final Map<UUID, DurakPlayerSessionStats> sessionStats = new HashMap<>();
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

    Map<UUID, DurakPlayerSessionStats> getStatsView() {
        return Collections.unmodifiableMap(sessionStats);
    }

    Map<UUID, DurakPlayerSessionStats> getStatsMap() {
        return sessionStats;
    }

    DurakPlayerSessionStats getStats(UUID uuid) {
        return sessionStats.get(uuid);
    }

    DurakPlayerSessionStats getOrCreateStats(UUID uuid) {
        return sessionStats.computeIfAbsent(uuid, k -> new DurakPlayerSessionStats());
    }

    void putStats(UUID uuid, DurakPlayerSessionStats stats) {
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

    void resetRoundBluffFlags() {
        for (DurakPlayerSessionStats stats : sessionStats.values()) {
            stats.setBluffLockedForRound(false);
            stats.setMagnifierMissesThisGame(0);
        }
    }

    void clear() {
        sessionStats.clear();
        roundsPlayed = 0;
        lastLoserUuid = null;
        lastMatchEpoletsAwarded = false;
        lastMatchEpoletsLevel = 0;
    }

    void recordDraw(List<DurakPlayerSeatState> matchPlayers) {
        lastLoserUuid = null;
        for (DurakPlayerSeatState ps : matchPlayers) {
            getOrCreateStats(ps.getUuid()).incrementDraws();
        }
    }

    void recordMatchLoss(List<DurakPlayerSeatState> matchPlayers,
                         DurakPlayerSeatState loser,
                         boolean deckEmpty,
                         boolean loserWasDefender,
                         List<DurakTableSlot> lastBoutSlots,
                         boolean epoletsEnabled) {
        UUID loserId = loser.getUuid();
        lastLoserUuid = loserId;
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(loserId)) {
                getOrCreateStats(ps.getUuid()).incrementLosses();
            } else {
                getOrCreateStats(ps.getUuid()).incrementWins();
            }
        }
        if (epoletsEnabled) {
            int awarded = DurakMoveValidator.evaluateEpolets(
                    deckEmpty, loserWasDefender, lastBoutSlots, getOrCreateStats(loserId));
            if (awarded > 0) {
                lastMatchEpoletsLevel = awarded;
                lastMatchEpoletsAwarded = true;
            }
        }
    }

    void recordTeamMatchLoss(List<DurakPlayerSeatState> matchPlayers,
                             int losingTeamIndex,
                             DurakPlayerSeatState primaryLoser,
                             boolean deckEmpty,
                             boolean loserWasDefender,
                             List<DurakTableSlot> lastBoutSlots,
                             boolean epoletsEnabled) {
        UUID primaryLoserId = primaryLoser != null ? primaryLoser.getUuid() : null;
        lastLoserUuid = primaryLoserId;
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (ps.getTeamIndex() == losingTeamIndex) {
                getOrCreateStats(ps.getUuid()).incrementLosses();
            } else {
                getOrCreateStats(ps.getUuid()).incrementWins();
            }
        }
        if (epoletsEnabled && primaryLoserId != null) {
            int awarded = DurakMoveValidator.evaluateEpolets(
                    deckEmpty, loserWasDefender, lastBoutSlots, getOrCreateStats(primaryLoserId));
            if (awarded > 0) {
                lastMatchEpoletsLevel = awarded;
                lastMatchEpoletsAwarded = true;
            }
        }
    }
}
