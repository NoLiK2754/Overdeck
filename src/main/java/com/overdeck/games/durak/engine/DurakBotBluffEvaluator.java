package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.Random;
import java.util.Set;

/**
 * Contextual bluff-inspection probability model for Durak AI bots.
 * Pure Java — zero Minecraft/NeoForge imports.
 */
public final class DurakBotBluffEvaluator {

    public enum BluffCategory {
        OBVIOUS_DEFENSE(0.85),
        WRONG_COLOR_DEFENSE(0.75),
        CLOSE_RANK_DEFENSE(0.60),
        SAME_COLOR_DEFENSE(0.45),
        THROW_IN_CLEAN_TABLE(0.78),
        THROW_IN_MEDIUM_TABLE(0.65),
        THROW_IN_BUSY_TABLE(0.50);

        private final double baseChance;

        BluffCategory(double baseChance) {
            this.baseChance = baseChance;
        }

        public double baseChance() {
            return baseChance;
        }
    }

    public enum EvaluationAction {
        INSPECT,
        FAKE_HOVER,
        IGNORE
    }

    public static final double MIN_BLUFF_CHANCE = 0.25;
    public static final double MAX_BLUFF_CHANCE = 0.95;
    public static final double MIN_BLUFF_CATCH_CHANCE = 0.35;
    public static final double MAX_BLUFF_CATCH_CHANCE = 0.92;
    public static final double MAX_HONEST_MISTAKE_CHANCE = 0.12;
    public static final double MIN_ATTENTION_FACTOR = 0.85;
    public static final double MAX_ATTENTION_FACTOR = 1.15;
    public static final double FAKE_HOVER_CHANCE = 0.18;
    public static final int EARLY_CARDS_WINDOW = 6;
    public static final double EARLY_CARDS_BLUFF_BONUS = 0.25;
    public static final double EARLY_CARDS_FAKE_HOVER_CHANCE = 0.55;

    private DurakBotBluffEvaluator() {
    }

    public static double generateAttentionFactor(Random random) {
        return MIN_ATTENTION_FACTOR + random.nextDouble() * (MAX_ATTENTION_FACTOR - MIN_ATTENTION_FACTOR);
    }

    public static boolean isRedSuit(Suit suit) {
        return suit == Suit.HEARTS || suit == Suit.DIAMONDS;
    }

    /**
     * Classifies an illegal defense card played on top of {@code attackCard}.
     */
    public static BluffCategory classifyDefenseBluff(Card attackCard, Card defenseCard, Suit trumpSuit) {
        if (attackCard == null || defenseCard == null) {
            return BluffCategory.SAME_COLOR_DEFENSE;
        }
        // Non-trump placed on top of a trump card
        if (trumpSuit != null && attackCard.suit() == trumpSuit && defenseCard.suit() != trumpSuit) {
            return BluffCategory.OBVIOUS_DEFENSE;
        }
        // Same suit, lower rank
        if (attackCard.suit() == defenseCard.suit()) {
            int rankDiff = attackCard.rank().getValue() - defenseCard.rank().getValue();
            if (rankDiff >= 4) {
                return BluffCategory.OBVIOUS_DEFENSE;
            }
            return BluffCategory.CLOSE_RANK_DEFENSE;
        }
        // Different suit: red on black or black on red
        if (isRedSuit(attackCard.suit()) != isRedSuit(defenseCard.suit())) {
            return BluffCategory.WRONG_COLOR_DEFENSE;
        }
        // Same color, different suit (spades on clubs or hearts on diamonds)
        return BluffCategory.SAME_COLOR_DEFENSE;
    }

    /**
     * Classifies an illegal throw-in card against the ranks already present on the table.
     */
    public static BluffCategory classifyThrowInBluff(Card attackCard, Set<Rank> existingTableRanks) {
        int uniqueRanks = existingTableRanks != null ? existingTableRanks.size() : 0;
        if (uniqueRanks >= 4) {
            return BluffCategory.THROW_IN_BUSY_TABLE;
        }
        if (attackCard != null && existingTableRanks != null) {
            int val = attackCard.rank().getValue();
            for (Rank r : existingTableRanks) {
                if (Math.abs(val - r.getValue()) == 1) {
                    return BluffCategory.THROW_IN_BUSY_TABLE;
                }
            }
        }
        if (uniqueRanks == 3) {
            return BluffCategory.THROW_IN_MEDIUM_TABLE;
        }
        return BluffCategory.THROW_IN_CLEAN_TABLE;
    }

    /**
     * Computes contextual probability of a bot inspecting a real uncovered bluff card.
     * Clamped strictly to {@code [0.25, 0.95]} when {@code remainingAttempts > 0}; {@code 0.0} if no attempts remain.
     */
    public static double computeBluffInspectChance(BluffCategory category,
                                                   int pairsOnTable,
                                                   int offenderCaughtBluffs,
                                                   int remainingAttempts,
                                                   double botAttentionFactor) {
        return computeBluffInspectChance(category, pairsOnTable, offenderCaughtBluffs,
                remainingAttempts, botAttentionFactor, EARLY_CARDS_WINDOW + 1);
    }

    /**
     * Computes contextual probability of a bot inspecting a real uncovered bluff card,
     * including heightened vigilance during the first {@link #EARLY_CARDS_WINDOW} cards played in a round.
     */
    public static double computeBluffInspectChance(BluffCategory category,
                                                   int pairsOnTable,
                                                   int offenderCaughtBluffs,
                                                   int remainingAttempts,
                                                   double botAttentionFactor,
                                                   int cardsPlayedInRound) {
        if (remainingAttempts <= 0 || category == null) {
            return 0.0;
        }
        double base = category.baseChance();
        double clutterPenalty = Math.min(0.20, Math.max(0, pairsOnTable - 1) * 0.05);
        double suspicionBonus = Math.min(0.25, Math.max(0, offenderCaughtBluffs) * 0.10);
        double lowLivesPenalty = (remainingAttempts <= 2) ? 0.10 : 0.0;
        double earlyBonus = (cardsPlayedInRound > 0 && cardsPlayedInRound <= EARLY_CARDS_WINDOW)
                ? EARLY_CARDS_BLUFF_BONUS : 0.0;
        double clampedAttention = Math.max(MIN_ATTENTION_FACTOR, Math.min(MAX_ATTENTION_FACTOR, botAttentionFactor));

        double raw = (base - clutterPenalty + suspicionBonus - lowLivesPenalty + earlyBonus) * clampedAttention;
        return Math.max(MIN_BLUFF_CHANCE, Math.min(MAX_BLUFF_CHANCE, raw));
    }

    /**
     * Computes probability of a bot mistakenly inspecting an honest card.
     * Ceiling is {@code 0.12}; multiplied by {@code 0.30} when {@code remainingAttempts <= 2}.
     */
    public static double computeHonestMistakeChance(int pairsOnTable,
                                                    int ownerCaughtBluffs,
                                                    int remainingAttempts) {
        if (remainingAttempts <= 0) {
            return 0.0;
        }
        double base = 0.02 + Math.min(0.04, Math.max(0, pairsOnTable - 1) * 0.01);
        double paranoia = Math.min(0.06, Math.max(0, ownerCaughtBluffs) * 0.025);
        double chance = base + paranoia;
        if (remainingAttempts <= 2) {
            chance *= 0.30;
        }
        return Math.max(0.0, Math.min(MAX_HONEST_MISTAKE_CHANCE, chance));
    }

    /**
     * Evaluates a single uncovered inspectable card strictly once.
     * Already-covered/legalized attack bluffs are immediately ignored (0%).
     */
    public static EvaluationAction evaluateCard(boolean isRealUncoveredBluff,
                                                boolean isCoveredAttackBluff,
                                                BluffCategory bluffCategory,
                                                int pairsOnTable,
                                                int ownerCaughtBluffs,
                                                int remainingAttempts,
                                                double botAttentionFactor,
                                                Random random) {
        return evaluateCard(isRealUncoveredBluff, isCoveredAttackBluff, bluffCategory,
                pairsOnTable, ownerCaughtBluffs, remainingAttempts, botAttentionFactor,
                EARLY_CARDS_WINDOW + 1, random);
    }

    public static EvaluationAction evaluateCard(boolean isRealUncoveredBluff,
                                                boolean isCoveredAttackBluff,
                                                BluffCategory bluffCategory,
                                                int pairsOnTable,
                                                int ownerCaughtBluffs,
                                                int remainingAttempts,
                                                double botAttentionFactor,
                                                int cardsPlayedInRound,
                                                Random random) {
        if (remainingAttempts <= 0 || isCoveredAttackBluff) {
            return EvaluationAction.IGNORE;
        }
        if (isRealUncoveredBluff) {
            double chance = computeBluffInspectChance(
                    bluffCategory, pairsOnTable, ownerCaughtBluffs, remainingAttempts,
                    botAttentionFactor, cardsPlayedInRound);
            return random.nextDouble() < chance ? EvaluationAction.INSPECT : EvaluationAction.IGNORE;
        }
        double mistakeChance = computeHonestMistakeChance(pairsOnTable, ownerCaughtBluffs, remainingAttempts);
        if (random.nextDouble() < mistakeChance) {
            return EvaluationAction.INSPECT;
        }
        double fakeHoverChance = (cardsPlayedInRound > 0 && cardsPlayedInRound <= EARLY_CARDS_WINDOW)
                ? EARLY_CARDS_FAKE_HOVER_CHANCE : FAKE_HOVER_CHANCE;
        if (random.nextDouble() < fakeHoverChance) {
            return EvaluationAction.FAKE_HOVER;
        }
        return EvaluationAction.IGNORE;
    }

    /**
     * Separate probability that a bot inspecting a real uncovered bluff card during
     * {@link DurakGamePhase#FINAL_BLUFF_CHECK} actually catches/exposes the bluff.
     * Distinct from {@link #computeBluffInspectChance} (the probability of choosing to inspect).
     */
    public static double computeBluffCatchChance(BluffCategory category,
                                                 int pairsOnTable,
                                                 int offenderCaughtBluffs,
                                                 int remainingAttempts,
                                                 double botAttentionFactor) {
        if (remainingAttempts <= 0 || category == null) {
            return 0.0;
        }
        double base = switch (category) {
            case OBVIOUS_DEFENSE -> 0.88;
            case WRONG_COLOR_DEFENSE -> 0.80;
            case THROW_IN_CLEAN_TABLE -> 0.82;
            case THROW_IN_MEDIUM_TABLE -> 0.70;
            case CLOSE_RANK_DEFENSE -> 0.65;
            case THROW_IN_BUSY_TABLE -> 0.58;
            case SAME_COLOR_DEFENSE -> 0.52;
        };
        double clutterPenalty = Math.min(0.15, Math.max(0, pairsOnTable - 1) * 0.04);
        double suspicionBonus = Math.min(0.18, Math.max(0, offenderCaughtBluffs) * 0.08);
        double clampedAttention = Math.max(MIN_ATTENTION_FACTOR, Math.min(MAX_ATTENTION_FACTOR, botAttentionFactor));
        double raw = (base - clutterPenalty + suspicionBonus) * clampedAttention;
        return Math.max(MIN_BLUFF_CATCH_CHANCE, Math.min(MAX_BLUFF_CATCH_CHANCE, raw));
    }

    /**
     * Evaluates a real uncovered bluff card during {@link DurakGamePhase#FINAL_BLUFF_CHECK}.
     * Honest cards are never passed here (strict target rule).
     * Decides whether the bot will {@link EvaluationAction#INSPECT}, {@link EvaluationAction#FAKE_HOVER},
     * or {@link EvaluationAction#IGNORE}.
     */
    public static EvaluationAction evaluateFinalBluffCheckAction(BluffCategory bluffCategory,
                                                                 int pairsOnTable,
                                                                 int ownerCaughtBluffs,
                                                                 int remainingAttempts,
                                                                 double botAttentionFactor,
                                                                 int cardsPlayedInRound,
                                                                 Random random) {
        if (remainingAttempts <= 0 || bluffCategory == null) {
            return EvaluationAction.IGNORE;
        }
        double inspectChance = computeBluffInspectChance(
                bluffCategory, pairsOnTable, ownerCaughtBluffs,
                remainingAttempts, botAttentionFactor, cardsPlayedInRound);
        if (random.nextDouble() < inspectChance) {
            return EvaluationAction.INSPECT;
        }
        if (random.nextDouble() < FAKE_HOVER_CHANCE) {
            return EvaluationAction.FAKE_HOVER;
        }
        return EvaluationAction.IGNORE;
    }
}
