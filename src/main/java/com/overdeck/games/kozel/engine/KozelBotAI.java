package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Team-aware heuristic AI for 24-card Kozel.
 * Coordinates with partner (across the table), protects Queen of Clubs (Q♣) from 6♣ capture
 * while eagerly dumping Q♣ on safe tricks (last to act without 6♣, or when 6♣ is already gone /
 * held in hand), sloughs high points when partner is safely winning, and conserves strong trumps.
 */
public final class KozelBotAI {
    private KozelBotAI() {
    }

    public static Card chooseCard(int mySeatIndex,
                                  int myTeamIndex,
                                  List<Card> hand,
                                  List<KozelTrickCard> currentTrick,
                                  List<KozelPlayerSeatState> players) {
        return chooseCard(mySeatIndex, myTeamIndex, hand, currentTrick, players, false);
    }

    public static Card chooseCard(int mySeatIndex,
                                  int myTeamIndex,
                                  List<Card> hand,
                                  List<KozelTrickCard> currentTrick,
                                  List<KozelPlayerSeatState> players,
                                  boolean sixClubsAlreadyGone) {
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

        boolean holdSixClubs = hand.contains(KozelRules.SIX_OF_CLUBS);
        boolean holdQueenClubs = hand.contains(KozelRules.QUEEN_OF_CLUBS);
        // Q♣ is in danger whenever 6♣ is still out in another player's hand
        boolean queenClubsInDanger = holdQueenClubs && !sixClubsAlreadyGone && !holdSixClubs;

        // Leading a new trick
        if (leadCard == null) {
            return chooseLead(legal, queenClubsInDanger, holdSixClubs);
        }

        // Following in an existing trick
        boolean trickHasSixClubs = false;
        KozelTrickCard enemyQueenClubs = null;
        boolean partnerPlayedQueenClubs = false;
        for (KozelTrickCard tc : currentTrick) {
            if (KozelRules.SIX_OF_CLUBS.equals(tc.card())) {
                trickHasSixClubs = true;
            } else if (KozelRules.QUEEN_OF_CLUBS.equals(tc.card())) {
                int tcTeam = (tc.seatIndex() >= 0 && tc.seatIndex() < players.size())
                        ? players.get(tc.seatIndex()).getTeamIndex() : -1;
                if (tcTeam == myTeamIndex) {
                    partnerPlayedQueenClubs = true;
                } else {
                    enemyQueenClubs = tc;
                }
            }
        }

        // Hard rule awareness for 6♣ holder: capture enemy Q♣ immediately, never capture partner's Q♣
        if (legal.contains(KozelRules.SIX_OF_CLUBS)) {
            if (enemyQueenClubs != null) {
                return KozelRules.SIX_OF_CLUBS;
            }
            if (partnerPlayedQueenClubs && legal.size() > 1) {
                List<Card> safe = new ArrayList<>(legal);
                safe.remove(KozelRules.SIX_OF_CLUBS);
                legal = safe;
            }
        }

        boolean lastToAct = currentTrick.size() == KozelRules.PLAYER_COUNT - 1;

        // Hard rule awareness for Q♣ holder:
        if (legal.contains(KozelRules.QUEEN_OF_CLUBS)) {
            // 1. NEVER throw Q♣ onto 6♣ in the current trick if any other card is legal!
            if (trickHasSixClubs && legal.size() > 1) {
                List<Card> safe = new ArrayList<>(legal);
                safe.remove(KozelRules.QUEEN_OF_CLUBS);
                legal = safe;
            } else if (queenClubsInDanger) {
                if (lastToAct) {
                    // 2. Golden safe window: we are 4th to act and 6♣ was NOT played!
                    // Playing Q♣ right now guarantees winning the trick for our team AND
                    // permanently neutralizes the -4 instant-loss risk.
                    return KozelRules.QUEEN_OF_CLUBS;
                }
                // 3. Other players still act after us while 6♣ is out: strictly avoid exposing Q♣
                // whenever any other legal card exists.
                if (legal.size() > 1) {
                    List<Card> safe = new ArrayList<>(legal);
                    safe.remove(KozelRules.QUEEN_OF_CLUBS);
                    legal = safe;
                }
            }
        }

        KozelTrickCard currentWinner = KozelRules.determineTrickWinner(currentTrick);
        boolean partnerWinning = currentWinner != null
                && currentWinner.seatIndex() >= 0
                && currentWinner.seatIndex() < players.size()
                && players.get(currentWinner.seatIndex()).getTeamIndex() == myTeamIndex;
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

    private static Card chooseLead(List<Card> legal, boolean queenClubsInDanger, boolean holdSixClubs) {
        // Never voluntarily lead Q♣ while 6♣ is still out in another player's hand
        List<Card> candidates = legal;
        if (queenClubsInDanger && legal.size() > 1 && legal.contains(KozelRules.QUEEN_OF_CLUBS)) {
            candidates = new ArrayList<>(legal);
            candidates.remove(KozelRules.QUEEN_OF_CLUBS);
        }

        // 1. Lead a non-trump Ace to cash 11 points
        for (Card c : candidates) {
            if (!KozelRules.isTrump(c) && c.rank() == Rank.ACE) {
                return c;
            }
        }

        // 2. If holding Q♣ in danger plus another safe trump, prefer drawing out 6♣ with a safe non-Q♣ trump
        //    (when we have 3+ total trumps) so Q♣ becomes unbeatable once 6♣ is flushed.
        int trumpCount = 0;
        Card strongestSafeTrump = null;
        Card strongestNonSixTrump = null;
        for (Card c : candidates) {
            if (KozelRules.isTrump(c)) {
                trumpCount++;
                int power = KozelRules.trumpPower(c);
                if (strongestSafeTrump == null || power > KozelRules.trumpPower(strongestSafeTrump)) {
                    strongestSafeTrump = c;
                }
                if (!KozelRules.SIX_OF_CLUBS.equals(c)
                        && (strongestNonSixTrump == null || power > KozelRules.trumpPower(strongestNonSixTrump))) {
                    strongestNonSixTrump = c;
                }
            }
        }
        int totalTrumps = trumpCount + (queenClubsInDanger && legal.contains(KozelRules.QUEEN_OF_CLUBS) ? 1 : 0);
        if (totalTrumps >= 3 && strongestSafeTrump != null) {
            // When holding 6♣ alongside another strong trump (Q♠/Q♥/Q♦), lead that first to strip low trumps
            // and keep 6♣ in reserve to ambush enemy Q♣.
            if (holdSixClubs && strongestNonSixTrump != null && KozelRules.trumpPower(strongestNonSixTrump) >= 8) {
                return strongestNonSixTrump;
            }
            if (KozelRules.trumpPower(strongestSafeTrump) >= 8 || queenClubsInDanger) {
                return strongestSafeTrump;
            }
        }

        // 3. Lead a safe low non-trump card (6 or K)
        Card bestSafe = null;
        for (Card c : candidates) {
            if (!KozelRules.isTrump(c) && (c.rank() == Rank.SIX || c.rank() == Rank.KING)) {
                if (bestSafe == null || KozelRules.cardPoints(c) < KozelRules.cardPoints(bestSafe)) {
                    bestSafe = c;
                }
            }
        }
        if (bestSafe != null) {
            return bestSafe;
        }
        // 4. Fallback: lowest-value candidate card
        return chooseCheapestDiscard(candidates);
    }

    private static Card chooseBestFeedToPartner(List<Card> legal) {
        // Prefer feeding non-trump 10s, Aces, Kings (and low Club 10/A if trumps) without wasting Jacks/Queens/6♣
        Card best = null;
        int bestScore = -1;
        for (Card c : legal) {
            if (KozelRules.isTrump(c) && KozelRules.trumpPower(c) >= 4) {
                continue;
            }
            int pts = KozelRules.cardPoints(c);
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
