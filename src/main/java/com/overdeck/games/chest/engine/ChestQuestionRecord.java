package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Rank;

/**
 * Compact public record of a resolved question asked by a player in Sunduchok (Chest).
 * Stored up to 2 most recent entries per player so everyone at the table can track recent asks.
 */
public record ChestQuestionRecord(
        String targetName,
        Rank askedRank,
        int guessedCount,
        int guessedSuitMask,
        ChestTurnOutcome outcome
) {
}
