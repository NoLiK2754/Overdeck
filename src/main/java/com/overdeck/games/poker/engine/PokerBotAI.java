package com.overdeck.games.poker.engine;

import com.overdeck.core.card.Card;

import java.util.List;
import java.util.Random;

/**
 * Pure Java, non-cheating Texas Hold'em bot AI.
 * Uses only the bot's own hole cards, public community cards, pot odds, stack depth,
 * and {@link PokerBotPersonality} (Tight / Aggressive / Calculated / Loose).
 */
public final class PokerBotAI {
    private PokerBotAI() {
    }

    public static PokerAction chooseAction(PokerPlayerSeatState seat,
                                           PokerPhase street,
                                           List<Card> communityCards,
                                           int potTotal,
                                           int currentStreetBet,
                                           int minRaiseTotal,
                                           int bigBlind,
                                           int activePlayersCount,
                                           Random random) {
        int callAmount = Math.max(0, currentStreetBet - seat.getStreetBet());
        int stack = seat.getChips();
        int maxTotalBet = seat.getStreetBet() + stack;
        boolean canCheck = callAmount == 0;
        boolean canRaise = stack > callAmount && maxTotalBet >= minRaiseTotal;

        PokerBotPersonality p = seat.getPersonality();
        double strength = (street == PokerPhase.PREFLOP)
                ? evaluatePreflopStrength(seat.getHoleCards())
                : evaluatePostflopStrength(seat.getHoleCards(), communityCards);

        // Adjust strength slightly for multi-way pots (need stronger hands against more opponents)
        double multiWayPenalty = Math.max(0, activePlayersCount - 2) * 0.035;
        double effectiveStrength = clamp01(strength - multiWayPenalty);

        // Pot odds: fraction of final pot we must pay to continue
        double potOdds = callAmount <= 0 ? 0.0 : (double) callAmount / Math.max(1, potTotal + callAmount);
        // Gentle personality lean (tight leans slightly higher threshold, loose leans slightly wider)
        double requiredStrength = potOdds + (p.tightness() - 0.50) * 0.16;

        // Natural per-decision mood/variance so every bot remains unpredictable
        double jitter = (random.nextDouble() - 0.5) * 0.12;
        double noisyStrength = clamp01(effectiveStrength + jitter);

        // 1. Monster hand: usually raise for value, occasionally slow-play (trap) regardless of personality
        if (noisyStrength >= 0.80) {
            double raiseChance = 0.62 + p.aggression() * 0.25;
            if (canRaise && random.nextDouble() < raiseChance) {
                int targetBet = chooseRaiseSize(seat, potTotal, currentStreetBet, minRaiseTotal, bigBlind, 0.80, random);
                return targetBet >= maxTotalBet ? PokerAction.allIn() : PokerAction.betOrRaise(targetBet);
            }
            return PokerAction.checkOrCall();
        }

        // 2. Strong hand: value bet/raise or smooth call
        if (noisyStrength >= 0.62) {
            if (canRaise && (canCheck || callAmount <= Math.max(bigBlind * 3, potTotal / 2))) {
                double raiseChance = 0.30 + p.aggression() * 0.38;
                if (random.nextDouble() < raiseChance) {
                    int targetBet = chooseRaiseSize(seat, potTotal, currentStreetBet, minRaiseTotal, bigBlind, 0.58, random);
                    return targetBet >= maxTotalBet ? PokerAction.allIn() : PokerAction.betOrRaise(targetBet);
                }
            }
            return PokerAction.checkOrCall();
        }

        // 3. Playable / drawing hand
        if (noisyStrength >= requiredStrength) {
            // Occasional semi-bluff or probe bet when checked to
            if (canCheck && canRaise && random.nextDouble() < p.aggression() * 0.32) {
                int targetBet = chooseRaiseSize(seat, potTotal, currentStreetBet, minRaiseTotal, bigBlind, 0.45, random);
                return PokerAction.betOrRaise(targetBet);
            }
            // Facing huge overbet with a marginal hand: usually fold, with a small chance to hero-call
            if (!canCheck && callAmount > stack * 0.65 && noisyStrength < 0.52) {
                double heroCallChance = Math.max(0.08, (0.58 - p.tightness()) * 1.4);
                if (random.nextDouble() >= heroCallChance) {
                    return PokerAction.fold();
                }
            }
            return PokerAction.checkOrCall();
        }

        // 4. Weak hand: free check if possible, otherwise occasional bluff, else fold
        if (canCheck) {
            if (canRaise && random.nextDouble() < p.bluffRate() * 0.85) {
                int targetBet = chooseRaiseSize(seat, potTotal, currentStreetBet, minRaiseTotal, bigBlind, 0.50, random);
                return PokerAction.betOrRaise(targetBet);
            }
            return PokerAction.checkOrCall();
        }

        // Facing a bet with a weak hand: occasional bluff-raise if bet isn't huge
        if (canRaise && callAmount <= Math.max(bigBlind * 2, potTotal / 3)
                && random.nextDouble() < p.bluffRate() * 0.45) {
            int targetBet = chooseRaiseSize(seat, potTotal, currentStreetBet, minRaiseTotal, bigBlind, 0.65, random);
            return PokerAction.betOrRaise(targetBet);
        }

        // Cheap call (e.g. small blind/limp): any personality may call, weighted gently by tightness
        if (callAmount <= bigBlind && noisyStrength >= 0.28) {
            double cheapCallChance = clamp01(0.75 - (p.tightness() - 0.42) * 2.0);
            if (random.nextDouble() < cheapCallChance) {
                return PokerAction.checkOrCall();
            }
        }

        return PokerAction.fold();
    }

    /**
     * Normalized preflop strength in [0.0, 1.0] based on Chen-inspired starting hand scoring.
     */
    public static double evaluatePreflopStrength(List<Card> holeCards) {
        if (holeCards == null || holeCards.size() < 2) {
            return 0.25;
        }
        Card c1 = holeCards.get(0);
        Card c2 = holeCards.get(1);
        int high = Math.max(c1.rank().getValue(), c2.rank().getValue());
        int low = Math.min(c1.rank().getValue(), c2.rank().getValue());
        boolean pair = high == low;
        boolean suited = c1.suit() == c2.suit();
        int gap = high - low;

        double score = switch (high) {
            case 14 -> 10.0;
            case 13 -> 8.0;
            case 12 -> 7.0;
            case 11 -> 6.0;
            default -> high / 2.0;
        };

        if (pair) {
            score = Math.max(5.5, score * 2.0);
        } else {
            if (suited) {
                score += 2.0;
            }
            if (gap == 1) {
                score += (high <= 11 ? 1.0 : 0.5);
            } else if (gap == 2) {
                score -= 1.0;
            } else if (gap == 3) {
                score -= 2.0;
            } else if (gap == 4) {
                score -= 4.0;
            } else {
                score -= 5.0;
            }
        }
        // Map roughly [-1..20] -> [0.12..0.98]
        return clamp01((score + 2.0) / 21.5);
    }

    /**
     * Normalized postflop strength in [0.0, 1.0] combining made hand rank, kickers, and draws.
     */
    public static double evaluatePostflopStrength(List<Card> holeCards, List<Card> communityCards) {
        PokerHandEvaluation eval = PokerHandEvaluator.evaluateWithDrawHint(holeCards, communityCards);
        double base = switch (eval.rank()) {
            case HIGH_CARD -> 0.16 + (eval.primaryRankValue() / 14.0) * 0.12;
            case ONE_PAIR -> 0.42 + (eval.primaryRankValue() / 14.0) * 0.18;
            case TWO_PAIR -> 0.68 + (eval.primaryRankValue() / 14.0) * 0.08;
            case THREE_OF_A_KIND -> 0.78 + (eval.primaryRankValue() / 14.0) * 0.06;
            case STRAIGHT -> 0.85;
            case FLUSH -> 0.89;
            case FULL_HOUSE -> 0.94;
            case FOUR_OF_A_KIND -> 0.97;
            case STRAIGHT_FLUSH, ROYAL_FLUSH -> 0.99;
        };

        // Boost for strong draws on Flop/Turn
        double drawBonus = switch (eval.drawHint()) {
            case COMBO_DRAW -> 0.24;
            case FLUSH_DRAW -> 0.16;
            case OPEN_ENDED_STRAIGHT_DRAW -> 0.15;
            case GUTSHOT_STRAIGHT_DRAW -> 0.07;
            case NONE -> 0.0;
        };

        return clamp01(base + drawBonus);
    }

    private static int chooseRaiseSize(PokerPlayerSeatState seat,
                                       int potTotal,
                                       int currentStreetBet,
                                       int minRaiseTotal,
                                       int bigBlind,
                                       double potFraction,
                                       Random random) {
        int maxTotal = seat.getStreetBet() + seat.getChips();
        double variance = 0.85 + random.nextDouble() * 0.35;
        int desiredAddition = Math.max(bigBlind * 2, (int) Math.round(potTotal * potFraction * variance));
        int rawTarget = currentStreetBet + desiredAddition;
        // Round to neat multiples of 5 (or bigBlind/2) for clean poker bets
        int step = Math.max(5, bigBlind / 2);
        int rounded = ((rawTarget + step / 2) / step) * step;
        int clamped = Math.max(minRaiseTotal, Math.min(maxTotal, rounded));
        // If bet leaves less than 15% of stack behind, just go all-in cleanly
        if (maxTotal - clamped < Math.max(bigBlind, seat.getChips() / 6)) {
            return maxTotal;
        }
        return clamped;
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
