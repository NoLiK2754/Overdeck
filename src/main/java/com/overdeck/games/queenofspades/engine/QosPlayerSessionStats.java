package com.overdeck.games.queenofspades.engine;

/**
 * Persistent session win/loss statistics for a participant in Queen of Spades.
 */
public record QosPlayerSessionStats(int wins, int losses) {
    public static final QosPlayerSessionStats ZERO = new QosPlayerSessionStats(0, 0);

    public QosPlayerSessionStats addWin() {
        return new QosPlayerSessionStats(wins + 1, losses);
    }

    public QosPlayerSessionStats addLoss() {
        return new QosPlayerSessionStats(wins, losses + 1);
    }
}
