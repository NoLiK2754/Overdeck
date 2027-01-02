package com.overdeck.games.kozel.engine;

/**
 * Per-player session statistics across Kozel matches at the same table.
 */
public final class KozelPlayerSessionStats {
    public static final KozelPlayerSessionStats ZERO = new KozelPlayerSessionStats(0, 0);

    private int wins;
    private int losses;

    public KozelPlayerSessionStats() {
    }

    public KozelPlayerSessionStats(int wins, int losses) {
        this.wins = Math.max(0, wins);
        this.losses = Math.max(0, losses);
    }

    public int getWins() {
        return wins;
    }

    public int getLosses() {
        return losses;
    }

    public void recordWin() {
        wins++;
    }

    public void recordLoss() {
        losses++;
    }
}
