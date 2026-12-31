package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Rank;

import java.util.UUID;

/**
 * Immutable public summary of the active or most recently resolved query step.
 * Contains zero private hand information and is shared with all seated players and spectators.
 */
public record ChestQueryState(
        UUID askerUuid,
        String askerName,
        UUID targetUuid,
        String targetName,
        Rank askedRank,
        int guessedCount,
        int guessedSuitMask,
        int transferredCount,
        ChestTurnOutcome outcome,
        boolean chestCollected,
        UUID lastChestCollectorUuid
) {
    public static final ChestQueryState EMPTY = new ChestQueryState(
            null, "", null, "", null, 0, 0, 0, ChestTurnOutcome.NONE, false, null
    );

    public boolean hasQuery() {
        return askerUuid != null && targetUuid != null && askedRank != null;
    }
}
