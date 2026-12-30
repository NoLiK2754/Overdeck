package com.overdeck.games.devyatka.engine;

/**
 * Immutable session win/loss statistics for a player at a Devyatka table.
 */
public record DevyatkaPlayerSessionStats(int wins, int losses) {
    public static final DevyatkaPlayerSessionStats ZERO = new DevyatkaPlayerSessionStats(0, 0);

    public DevyatkaPlayerSessionStats addWin() {
        return new DevyatkaPlayerSessionStats(wins + 1, losses);
    }

    public DevyatkaPlayerSessionStats addLoss() {
        return new DevyatkaPlayerSessionStats(wins, losses + 1);
    }
}
