package com.overdeck.games.chest.engine;

/**
 * Persistent per-session statistics for a player at a Sunduchok (Chest) table.
 */
public final class ChestPlayerSessionStats {
    private int wins;
    private int losses;
    private int totalChests;

    public ChestPlayerSessionStats() {
    }

    public ChestPlayerSessionStats(int wins, int losses, int totalChests) {
        this.wins = Math.max(0, wins);
        this.losses = Math.max(0, losses);
        this.totalChests = Math.max(0, totalChests);
    }

    public int getWins() {
        return wins;
    }

    public int getLosses() {
        return losses;
    }

    public int getTotalChests() {
        return totalChests;
    }

    public void recordWin(int chestsInRound) {
        wins++;
        totalChests += Math.max(0, chestsInRound);
    }

    public void recordLoss(int chestsInRound) {
        losses++;
        totalChests += Math.max(0, chestsInRound);
    }
}
