package com.overdeck.core.game;

/**
 * Pure Java helper defining the unified mid-match bot-substitution voting policy across all card games.
 * Uses strict majority ({@code > 50%}) of currently present human match participants:
 * 1->1, 2->2, 3->2, 4->3, 5->3.
 */
public final class TablePauseVotes {
    private TablePauseVotes() {
    }

    public static int requiredMajorityVotes(int presentHumanCount) {
        if (presentHumanCount <= 1) {
            return 1;
        }
        return (presentHumanCount / 2) + 1;
    }
}
