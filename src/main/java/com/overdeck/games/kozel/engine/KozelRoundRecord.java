package com.overdeck.games.kozel.engine;

/**
 * Immutable summary of one completed 6-trick round recorded in the match notepad.
 */
public record KozelRoundRecord(
        int roundNumber,
        int team0Points,
        int team1Points,
        int team0Tricks,
        int team1Tricks,
        boolean draw,
        boolean queenClubsCaptured,
        int winningTeam,
        int penaltyApplied,
        int eggsAfter
) {
}
