package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Pure Java, fair bot AI for Sunduchok (Chest).
 * Decisions rely strictly on the bot's own hand, public seat card counts, and {@link ChestBotMemory}.
 */
public final class ChestBotAI {

    public record AskDecision(int targetSeatIndex, Rank rank) {
    }

    private ChestBotAI() {
    }

    public static AskDecision chooseAskRank(
            int botSeatIndex,
            List<ChestPlayerSeatState> players,
            ChestBotMemory memory,
            Random random
    ) {
        ChestPlayerSeatState bot = players.get(botSeatIndex);
        if (bot.getHand().isEmpty()) {
            return null;
        }

        // Count own ranks
        Map<Rank, Integer> ownCounts = new EnumMap<>(Rank.class);
        for (Card c : bot.getHand()) {
            ownCounts.merge(c.rank(), 1, Integer::sum);
        }

        // Gather valid opponent seat indices (those holding at least 1 card)
        List<Integer> validTargets = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            if (i != botSeatIndex && !players.get(i).getHand().isEmpty()) {
                validTargets.add(i);
            }
        }
        if (validTargets.isEmpty()) {
            return null;
        }

        double bestScore = Double.NEGATIVE_INFINITY;
        List<AskDecision> bestChoices = new ArrayList<>();

        for (Map.Entry<Rank, Integer> entry : ownCounts.entrySet()) {
            Rank rank = entry.getKey();
            int ownCount = entry.getValue();

            for (int targetIdx : validTargets) {
                ChestPlayerSeatState target = players.get(targetIdx);
                ChestBotMemory.RankKnowledge rk = memory != null ? memory.get(target.getUuid(), rank) : null;

                double score = ownCount * 14.0; // Strongly prefer ranks close to completing a chest (3 > 2 > 1)
                score += Math.min(target.getHand().size(), 8) * 1.1; // Targets with more cards are more likely to hold it

                if (rk != null) {
                    if (rk.isKnownHasRank()) {
                        score += 60.0;
                        if (rk.getKnownExactCount() > 0) {
                            score += 22.0; // Even better in Classic mode when we know the exact count!
                        }
                    } else if (rk.isKnownAbsent()) {
                        score -= 45.0;
                    }
                }

                // Small jitter so bots don't look robotic when scores tie
                score += random.nextDouble() * 4.0;

                if (score > bestScore + 1e-6) {
                    bestScore = score;
                    bestChoices.clear();
                    bestChoices.add(new AskDecision(targetIdx, rank));
                } else if (Math.abs(score - bestScore) <= 1e-6) {
                    bestChoices.add(new AskDecision(targetIdx, rank));
                }
            }
        }

        return bestChoices.isEmpty() ? null : bestChoices.get(random.nextInt(bestChoices.size()));
    }

    public static int chooseGuessCount(
            ChestPlayerSeatState bot,
            ChestPlayerSeatState target,
            Rank askedRank,
            int maxValidCount,
            ChestBotMemory memory,
            Random random
    ) {
        int clampedMax = Math.max(1, Math.min(3, maxValidCount));
        if (clampedMax == 1) {
            return 1;
        }

        ChestBotMemory.RankKnowledge rk = memory != null ? memory.get(target.getUuid(), askedRank) : null;
        if (rk != null && rk.getKnownExactCount() >= 1 && rk.getKnownExactCount() <= clampedMax) {
            return rk.getKnownExactCount();
        }

        // Heuristic distribution: 1 card is most common, 2 is moderately likely, 3 is rare
        int targetCards = target.getHand().size();
        double roll = random.nextDouble();
        if (clampedMax == 2) {
            double pTwo = targetCards >= 6 ? 0.34 : 0.22;
            return roll < pTwo ? 2 : 1;
        } else {
            double pThree = targetCards >= 7 ? 0.10 : 0.05;
            double pTwo = targetCards >= 6 ? 0.30 : 0.22;
            if (roll < pThree) return 3;
            if (roll < pThree + pTwo) return 2;
            return 1;
        }
    }

    public static int chooseGuessSuits(
            ChestPlayerSeatState bot,
            ChestPlayerSeatState target,
            Rank askedRank,
            int guessedCount,
            ChestBotMemory memory,
            Random random
    ) {
        int ownedMask = bot.getSuitMaskForRank(askedRank);
        List<Suit> candidateSuits = new ArrayList<>(4);
        for (Suit s : Suit.values()) {
            if ((ownedMask & ChestPlayerSeatState.suitBit(s)) == 0) {
                candidateSuits.add(s);
            }
        }

        List<Integer> allValidMasks = new ArrayList<>();
        buildCombinations(candidateSuits, 0, guessedCount, 0, allValidMasks);
        if (allValidMasks.isEmpty()) {
            return 0;
        }

        ChestBotMemory.RankKnowledge rk = memory != null ? memory.get(target.getUuid(), askedRank) : null;
        Set<Integer> rejected = rk != null ? rk.getRejectedSuitMasks() : Set.of();

        List<Integer> unrejected = new ArrayList<>();
        for (int mask : allValidMasks) {
            if (!rejected.contains(mask)) {
                unrejected.add(mask);
            }
        }

        List<Integer> pool = !unrejected.isEmpty() ? unrejected : allValidMasks;
        return pool.get(random.nextInt(pool.size()));
    }

    private static void buildCombinations(List<Suit> suits, int startIdx, int remaining, int currentMask, List<Integer> out) {
        if (remaining == 0) {
            out.add(currentMask);
            return;
        }
        for (int i = startIdx; i <= suits.size() - remaining; i++) {
            buildCombinations(suits, i + 1, remaining - 1, currentMask | ChestPlayerSeatState.suitBit(suits.get(i)), out);
        }
    }
}
