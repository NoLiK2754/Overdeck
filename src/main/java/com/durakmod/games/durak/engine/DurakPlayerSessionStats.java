package com.durakmod.games.durak.engine;

/**
 * Per-player session statistics preserved across "Continue" rounds and reset on "New Game".
 */
public final class DurakPlayerSessionStats {
    private int wins;
    private int losses;
    private int draws;
    private int epoletLevel;
    private boolean hasBluffedThisGame;

    public DurakPlayerSessionStats() {
    }

    public DurakPlayerSessionStats(int wins, int losses, int draws, int epoletLevel, boolean hasBluffedThisGame) {
        this.wins = Math.max(0, wins);
        this.losses = Math.max(0, losses);
        this.draws = Math.max(0, draws);
        this.epoletLevel = Math.max(0, Math.min(DurakEpoletRank.MAX_LEVEL, epoletLevel));
        this.hasBluffedThisGame = hasBluffedThisGame;
    }

    public int getWins() {
        return wins;
    }

    public void setWins(int wins) {
        this.wins = Math.max(0, wins);
    }

    public void incrementWins() {
        this.wins++;
    }

    public int getLosses() {
        return losses;
    }

    public void setLosses(int losses) {
        this.losses = Math.max(0, losses);
    }

    public void incrementLosses() {
        this.losses++;
    }

    public int getDraws() {
        return draws;
    }

    public void setDraws(int draws) {
        this.draws = Math.max(0, draws);
    }

    public void incrementDraws() {
        this.draws++;
    }

    public int getEpoletLevel() {
        return epoletLevel;
    }

    public void setEpoletLevel(int epoletLevel) {
        this.epoletLevel = Math.max(0, Math.min(DurakEpoletRank.MAX_LEVEL, epoletLevel));
    }

    public DurakEpoletRank getEpoletRank() {
        return DurakEpoletRank.fromLevel(epoletLevel);
    }

    public int awardNextEpolet() {
        if (epoletLevel < DurakEpoletRank.MAX_LEVEL) {
            epoletLevel++;
        }
        return epoletLevel;
    }

    public boolean hasBluffedThisGame() {
        return hasBluffedThisGame;
    }

    public void setHasBluffedThisGame(boolean hasBluffedThisGame) {
        this.hasBluffedThisGame = hasBluffedThisGame;
    }

    public void resetForNewSession() {
        this.wins = 0;
        this.losses = 0;
        this.draws = 0;
        this.epoletLevel = 0;
        this.hasBluffedThisGame = false;
    }
}
