package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Team-aware heuristic AI for 24-card Kozel.
 * Coordinates with partner (across the table): sloughs high points when partner is safely
 * winning the trick, wins valuable tricks with the cheapest winning card, and otherwise
 * dumps low-value cards while conserving strong trumps.
 */
public final class KozelBotAI {
    private KozelBotAI() {
    }

    public static Card chooseCard(int mySeatIndex,
                                  int myTeamIndex,
                                  List<Card> hand,
                                  List<KozelTrickCard> currentTrick,
                                  List<KozelPlayerSeatState> players) {
        if (hand == null || hand.isEmpty()) {
            return null;
        }
        Card leadCard = (currentTrick == null || currentTrick.isEmpty()) ? null : currentTrick.get(0).card();
        List<Card> legal = KozelRules.getLegalPlays(hand, leadCard);
        if (legal.isEmpty()) {
            return hand.get(0);
        }
        if (legal.size() == 1) {
            return legal.get(0);
        }

        // Leading a new trick
        if (leadCard == null) {
            return chooseLead(legal);
        }

        // Following in an existing trick
        // Hard rule awareness: 6♣ beating Q♣ instantly ends the round with +4 penalty to Q♣'s team!
        if (legal.contains(KozelRules.SIX_OF_CLUBS)) {
            KozelTrickCard enemyQueenClubs = null;
            boolean partnerPlayedQueenClubs = false;
            for (KozelTrickCard tc : currentTrick) {
                if (KozelRules.QUEEN_OF_CLUBS.equals(tc.card())) {
                    int tcTeam = (tc.seatIndex() >= 0 && tc.seatIndex() < players.size())
                            ? players.get(tc.seatIndex()).getTeamIndex() : -1;
                    if (tcTeam == myTeamIndex) {
                        partnerPlayedQueenClubs = true;
                    } else {
                        enemyQueenClubs = tc;
                    }
                }
            }
            if (enemyQueenClubs != null) {
                return KozelRules.SIX_OF_CLUBS;
            }
            if (partnerPlayedQueenClubs && legal.size() > 1) {
                List<Card> safe = new ArrayList<>(legal);
                safe.remove(KozelRules.SIX_OF_CLUBS);
                legal = safe;
            }
        }

        KozelTrickCard currentWinner = KozelRules.determineTrickWinner(currentTrick);
        boolean partnerWinning = currentWinner != null
                && currentWinner.seatIndex() >= 0
                && currentWinner.seatIndex() < players.size()
                && players.get(currentWinner.seatIndex()).getTeamIndex() == myTeamIndex;
        boolean lastToAct = currentTrick.size() == KozelRules.PLAYER_COUNT - 1;
        int currentPoints = KozelRules.trickPoints(currentTrick);

        List<Card> winningCards = new ArrayList<>();
        for (Card c : legal) {
            if (currentWinner != null && KozelRules.beats(c, currentWinner.card(), leadCard)) {
                winningCards.add(c);
            }
        }

        if (partnerWinning) {
            boolean partnerSafe = lastToAct
                    || (KozelRules.isTrump(currentWinner.card()) && KozelRules.trumpPower(currentWinner.card()) >= 9);
            if (partnerSafe) {
                // Feed high-point non-trump cards (10, A, K) to our winning partner
                Card bestFeed = chooseBestFeedToPartner(legal);
                if (bestFeed != null) {
                    return bestFeed;
                }
            }
            // Partner winning but opponent still to act — play cheaply
            return chooseCheapestDiscard(legal);
        }

        // Opponent is currently winning
        if (!winningCards.isEmpty()) {
            // If last to act or trick has meaningful points, win with cheapest winning card
            if (lastToAct || currentPoints >= 10) {
                return chooseCheapestWinningCard(winningCards);
            }
            // If we can win without spending a high trump (Queen / 6♣), take it
            Card cheapWin = chooseCheapestWinningCard(winningCards);
            if (!KozelRules.isTrump(cheapWin) || KozelRules.trumpPower(cheapWin) <= 7) {
                return cheapWin;
            }
            // If trick already has points >= 4, still worth taking
            if (currentPoints >= 4) {
                return cheapWin;
            }
        }

        // Cannot win or not worth spending a top trump — discard cheapest card
        return chooseCheapestDiscard(legal);
    }

    private static Card chooseLead(List<Card> legal) {
        // 1. Lead a non-trump Ace to cash 11 points
        for (Card c : legal) {
            if (!KozelRules.isTrump(c) && c.rank() == Rank.ACE) {
                return c;
            }
        }
        // 2. If holding 6♣ or strong trumps (3+ trumps), draw out enemy trumps with a top trump
        int trumpCount = 0;
        Card strongestTrump = null;
        for (Card c : legal) {
            if (KozelRules.isTrump(c)) {
                trumpCount++;
                if (strongestTrump == null || KozelRules.trumpPower(c) > KozelRules.trumpPower(strongestTrump)) {
                    strongestTrump = c;
                }
            }
        }
        if (trumpCount >= 3 && strongestTrump != null && KozelRules.trumpPower(strongestTrump) >= 9) {
            return strongestTrump;
        }
        // 3. Lead a safe low non-trump card (6 or K)
        Card bestSafe = null;
        for (Card c : legal) {
            if (!KozelRules.isTrump(c) && (c.rank() == Rank.SIX || c.rank() == Rank.KING)) {
                if (bestSafe == null || KozelRules.cardPoints(c) < KozelRules.cardPoints(bestSafe)) {
                    bestSafe = c;
                }
            }
        }
        if (bestSafe != null) {
            return bestSafe;
        }
        // 4. Fallback: lowest-value legal card
        return chooseCheapestDiscard(legal);
    }

    private static Card chooseBestFeedToPartner(List<Card> legal) {
        // Prefer feeding non-trump 10s, Aces, Kings (and low Club 10/A if trumps) without wasting Queens/6♣
        Card best = null;
        int bestScore = -1;
        for (Card c : legal) {
            if (KozelRules.isTrump(c) && KozelRules.trumpPower(c) >= 4) {
                continue; // Don't waste Jacks, Queens, or 6♣ just to feed 2-3 pts
            }
            int pts = KozelRules.cardPoints(c);
            // Slightly prefer feeding 10 (10 pts) over A (11 pts) only if both non-trump? Actually 11 > 10 is great!
            if (pts > bestScore) {
                bestScore = pts;
                best = c;
            }
        }
        return bestScore >= 4 ? best : null;
    }

    private static Card chooseCheapestWinningCard(List<Card> winningCards) {
        return winningCards.stream()
                .min(Comparator
                        .comparingInt((Card c) -> KozelRules.isTrump(c) ? 1 : 0)
                        .thenComparingInt(c -> KozelRules.isTrump(c)
                                ? KozelRules.trumpPower(c)
                                : KozelRules.simpleRankPower(c.rank())))
                .orElse(winningCards.get(0));
    }

    private static Card chooseCheapestDiscard(List<Card> legal) {
        return legal.stream()
                .min(Comparator
                        .comparingInt((Card c) -> KozelRules.isTrump(c) ? 1 : 0)
                        .thenComparingInt(KozelRules::cardPoints)
                        .thenComparingInt(c -> KozelRules.isTrump(c)
                                ? KozelRules.trumpPower(c)
                                : KozelRules.simpleRankPower(c.rank())))
                .orElse(legal.get(0));
    }
}
