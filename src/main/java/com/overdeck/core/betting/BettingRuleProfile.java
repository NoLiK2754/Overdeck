package com.overdeck.core.betting;

/**
 * Pure Java descriptor of how a specific game mode settles pots and enforces strict entry reserves.
 */
public record BettingRuleProfile(
        PayoutMode payoutMode,
        int strictReserveMultiplier,
        boolean supportsDynamicPenalty
) {
    public enum PayoutMode {
        /**
         * Winners recover their own contribution and split the loser(s)' contribution equally.
         * (Durak, Queen of Spades Classic)
         */
        LOSER_PAYS_WINNERS,
        /**
         * Winner(s) split the entire pot equally (Queen of Spades Reverse, Devyatka First-Winner, Chest).
         */
        WINNER_TAKES_ALL,
        /**
         * 2 players: 100% to 1st. 3+ players: 70% to 1st, 30% to 2nd (Devyatka Until-Last).
         */
        RANKED_70_30,
        /**
         * Winning team splits the entire pot 50/50 (Kozel 2v2).
         */
        TEAM_SPLIT_50_50
    }

    public static final BettingRuleProfile DEFAULT = new BettingRuleProfile(PayoutMode.WINNER_TAKES_ALL, 1, false);

    public BettingRuleProfile {
        if (payoutMode == null) {
            payoutMode = PayoutMode.WINNER_TAKES_ALL;
        }
        strictReserveMultiplier = Math.max(1, strictReserveMultiplier);
    }

    public static BettingRuleProfile loserPaysWinners(int strictReserveMultiplier) {
        return new BettingRuleProfile(PayoutMode.LOSER_PAYS_WINNERS, strictReserveMultiplier, false);
    }

    public static BettingRuleProfile winnerTakesAll(int strictReserveMultiplier, boolean supportsDynamicPenalty) {
        return new BettingRuleProfile(PayoutMode.WINNER_TAKES_ALL, strictReserveMultiplier, supportsDynamicPenalty);
    }

    public static BettingRuleProfile ranked7030(int strictReserveMultiplier, boolean supportsDynamicPenalty) {
        return new BettingRuleProfile(PayoutMode.RANKED_70_30, strictReserveMultiplier, supportsDynamicPenalty);
    }

    public static BettingRuleProfile teamSplit5050(int strictReserveMultiplier) {
        return new BettingRuleProfile(PayoutMode.TEAM_SPLIT_50_50, strictReserveMultiplier, false);
    }
}
