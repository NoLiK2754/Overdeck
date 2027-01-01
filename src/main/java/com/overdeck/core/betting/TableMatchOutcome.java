package com.overdeck.core.betting;

import java.util.List;
import java.util.UUID;

/**
 * Game-agnostic outcome returned by any {@link com.overdeck.core.game.TableGameEngine}
 * when a match finishes, used by {@link TableBettingSession} to settle chips.
 */
public record TableMatchOutcome(
        boolean draw,
        List<UUID> winnerUuids,
        List<UUID> loserUuids,
        List<UUID> rankedOrderUuids,
        int penaltyMultiplier,
        String multiplierReasonKey
) {
    public TableMatchOutcome {
        winnerUuids = winnerUuids == null ? List.of() : List.copyOf(winnerUuids);
        loserUuids = loserUuids == null ? List.of() : List.copyOf(loserUuids);
        rankedOrderUuids = rankedOrderUuids == null ? List.of() : List.copyOf(rankedOrderUuids);
        penaltyMultiplier = Math.max(1, penaltyMultiplier);
        multiplierReasonKey = multiplierReasonKey == null ? "" : multiplierReasonKey;
    }

    public static TableMatchOutcome drawOutcome() {
        return new TableMatchOutcome(true, List.of(), List.of(), List.of(), 1, "");
    }

    public static TableMatchOutcome winnerTakesAll(List<UUID> winners) {
        return new TableMatchOutcome(false, winners, List.of(), winners, 1, "");
    }

    public static TableMatchOutcome loserPaysWinners(UUID loserUuid,
                                                     List<UUID> winnerUuids,
                                                     int penaltyMultiplier,
                                                     String multiplierReasonKey) {
        List<UUID> losers = loserUuid == null ? List.of() : List.of(loserUuid);
        return new TableMatchOutcome(false, winnerUuids, losers, List.of(), penaltyMultiplier, multiplierReasonKey);
    }

    public static TableMatchOutcome ranked(List<UUID> rankedOrderUuids) {
        List<UUID> winners = rankedOrderUuids == null || rankedOrderUuids.isEmpty()
                ? List.of()
                : List.of(rankedOrderUuids.get(0));
        return new TableMatchOutcome(false, winners, List.of(), rankedOrderUuids, 1, "");
    }

    public static TableMatchOutcome teamWin(List<UUID> winningTeam,
                                            List<UUID> losingTeam,
                                            int penaltyMultiplier,
                                            String multiplierReasonKey) {
        return new TableMatchOutcome(false, winningTeam, losingTeam, List.of(), penaltyMultiplier, multiplierReasonKey);
    }
}
