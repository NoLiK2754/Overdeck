package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Point-optimizing, card-counting team AI for 24-card Kozel.
 *
 * <p>Uses strictly public table knowledge (cards played in previous tricks, current trick,
 * observed seat voids, visible hand sizes, and team scores) — never peeks at hidden hands.
 * Prioritizes:
 * <ul>
 *   <li>Hard {@code 6♣}/{@code Q♣} safety: captures enemy {@code Q♣}, never captures partner's {@code Q♣},
 *       protects own {@code Q♣} while {@code 6♣} is unplayed, and safely cashes {@code Q♣} once safe.</li>
 *   <li>Maximizing trick points ("кон") when partner is winning (feeding {@code A♣}, {@code 10♣},
 *       {@code 10}, {@code A}, {@code K} according to exact partner-win security and card retention value).</li>
 *   <li>Minimizing points given away when opponents take the trick (discarding {@code 6}, then lowest-cost
 *       cards without needlessly sacrificing strong trumps like Queens or {@code 6♣}).</li>
 *   <li>Winning contested/valuable tricks with high-point low trumps ({@code A♣}/{@code 10♣}) when safe
 *       as last-to-act, or cheapest effective winners when opponents still act.</li>
 *   <li>Optimal leads using card counting, void awareness, trump control, and Kozel's 31/61/91/0-trick thresholds.</li>
 * </ul>
 */
public final class KozelBotAI {
    /** Maximum number of cards from completed past tricks a bot can hold in memory (out of 20). */
    public static final int MAX_REMEMBERED_PAST_CARDS = 10;

    private static final double FORGET_HIGH_CARD_AGE1 = 0.18;
    private static final double FORGET_LOW_CARD_AGE1 = 0.35;
    private static final double FORGET_HIGH_CARD_AGE2_PLUS = 0.32;
    private static final double FORGET_LOW_CARD_AGE2_PLUS = 0.55;
    private static final double FORGET_VOID_AGE1 = 0.20;
    private static final double FORGET_VOID_AGE2_PLUS = 0.38;

    private static final List<Card> FULL_DECK_24 = List.copyOf(KozelRules.buildDeck24().asList());

    private KozelBotAI() {
    }

    public static Card chooseCard(int mySeatIndex,
                                  int myTeamIndex,
                                  List<Card> hand,
                                  List<KozelTrickCard> currentTrick,
                                  List<KozelPlayerSeatState> players) {
        return chooseCard(mySeatIndex, myTeamIndex, hand, currentTrick, List.of(), players, false, null);
    }

    public static Card chooseCard(int mySeatIndex,
                                  int myTeamIndex,
                                  List<Card> hand,
                                  List<KozelTrickCard> currentTrick,
                                  List<KozelPlayerSeatState> players,
                                  boolean sixClubsAlreadyGone) {
        return chooseCard(mySeatIndex, myTeamIndex, hand, currentTrick, List.of(), players, sixClubsAlreadyGone, null);
    }

    public static Card chooseCard(int mySeatIndex,
                                  int myTeamIndex,
                                  List<Card> hand,
                                  List<KozelTrickCard> currentTrick,
                                  List<List<KozelTrickCard>> completedTricks,
                                  List<KozelPlayerSeatState> players,
                                  boolean sixClubsAlreadyGone) {
        return chooseCard(mySeatIndex, myTeamIndex, hand, currentTrick, completedTricks, players,
                sixClubsAlreadyGone, null);
    }

    /**
     * Chooses a card using bounded, human-like memory with reasonable forgetfulness when
     * {@code memorySeed != null} (used in live matches), or full public memory when {@code null}.
     */
    public static Card chooseCard(int mySeatIndex,
                                  int myTeamIndex,
                                  List<Card> hand,
                                  List<KozelTrickCard> currentTrick,
                                  List<List<KozelTrickCard>> completedTricks,
                                  List<KozelPlayerSeatState> players,
                                  boolean sixClubsAlreadyGone,
                                  Long memorySeed) {
        if (hand == null || hand.isEmpty()) {
            return null;
        }
        List<KozelTrickCard> trick = currentTrick != null ? currentTrick : List.of();
        List<List<KozelTrickCard>> history = completedTricks != null ? completedTricks : List.of();
        List<KozelPlayerSeatState> seatStates = players != null ? players : List.of();

        Card leadCard = trick.isEmpty() ? null : trick.get(0).card();
        List<Card> legal = KozelRules.getLegalPlays(hand, leadCard);
        if (legal.isEmpty()) {
            return hand.get(0);
        }
        if (legal.size() == 1) {
            return legal.get(0);
        }

        RoundKnowledge knowledge = RoundKnowledge.build(
                mySeatIndex, myTeamIndex, hand, trick, history, seatStates, sixClubsAlreadyGone, memorySeed);

        boolean holdSixClubs = hand.contains(KozelRules.SIX_OF_CLUBS);
        boolean holdQueenClubs = hand.contains(KozelRules.QUEEN_OF_CLUBS);
        boolean queenClubsInDanger = holdQueenClubs && !knowledge.sixClubsGone && !holdSixClubs;

        // Leading a new trick
        if (leadCard == null) {
            return chooseLead(legal, hand, knowledge, queenClubsInDanger, holdSixClubs);
        }

        // Following in an existing trick
        return chooseFollow(mySeatIndex, myTeamIndex, legal, hand, trick, seatStates,
                knowledge, queenClubsInDanger);
    }

    // ---- Follow-trick evaluation ----

    private static Card chooseFollow(int mySeatIndex,
                                     int myTeamIndex,
                                     List<Card> legal,
                                     List<Card> hand,
                                     List<KozelTrickCard> currentTrick,
                                     List<KozelPlayerSeatState> players,
                                     RoundKnowledge k,
                                     boolean queenClubsInDanger) {
        boolean trickHasSixClubs = false;
        KozelTrickCard enemyQueenClubs = null;
        boolean partnerPlayedQueenClubs = false;
        for (KozelTrickCard tc : currentTrick) {
            if (KozelRules.SIX_OF_CLUBS.equals(tc.card())) {
                trickHasSixClubs = true;
            } else if (KozelRules.QUEEN_OF_CLUBS.equals(tc.card())) {
                int tcTeam = seatTeam(tc.seatIndex(), players);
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

        // Identify exact seats acting AFTER us in clockwise order (works for all 3 team pairings)
        int remainingCount = Math.max(0, KozelRules.PLAYER_COUNT - 1 - currentTrick.size());
        List<Integer> remainingOpponents = new ArrayList<>(remainingCount);
        int remainingPartnerSeat = -1;
        for (int step = 1; step <= remainingCount; step++) {
            int seat = Math.floorMod(mySeatIndex + step, KozelRules.PLAYER_COUNT);
            int team = seatTeam(seat, players);
            if (team == myTeamIndex) {
                remainingPartnerSeat = seat;
            } else {
                remainingOpponents.add(seat);
            }
        }
        boolean lastToAct = remainingCount == 0;

        // Can ANY player acting after us hold 6♣?
        boolean someoneAfterMeCanHoldSixClubs = false;
        if (!k.sixClubsGone && !hand.contains(KozelRules.SIX_OF_CLUBS)) {
            for (int step = 1; step <= remainingCount; step++) {
                int seat = Math.floorMod(mySeatIndex + step, KozelRules.PLAYER_COUNT);
                if (!k.isVoidTrump(seat) && k.effectiveHandSize(seat) > 0) {
                    someoneAfterMeCanHoldSixClubs = true;
                    break;
                }
            }
        }

        // Hard rule awareness for Q♣ holder
        if (legal.contains(KozelRules.QUEEN_OF_CLUBS)) {
            if (trickHasSixClubs && legal.size() > 1) {
                List<Card> safe = new ArrayList<>(legal);
                safe.remove(KozelRules.QUEEN_OF_CLUBS);
                legal = safe;
            } else if (queenClubsInDanger) {
                if (!someoneAfterMeCanHoldSixClubs) {
                    // Golden safe window: nobody left to act can hold 6♣!
                    // Playing Q♣ right now wins the trick (unless partner already played 6♣, handled above)
                    // and permanently neutralizes the -4 instant round-loss risk.
                    return KozelRules.QUEEN_OF_CLUBS;
                }
                if (legal.size() > 1) {
                    List<Card> safe = new ArrayList<>(legal);
                    safe.remove(KozelRules.QUEEN_OF_CLUBS);
                    legal = safe;
                }
            }
        }

        if (legal.size() == 1) {
            return legal.get(0);
        }

        Card leadCard = currentTrick.get(0).card();
        KozelTrickCard winnerBeforeMe = KozelRules.determineTrickWinner(currentTrick);
        boolean partnerWinningBeforeMe = winnerBeforeMe != null
                && seatTeam(winnerBeforeMe.seatIndex(), players) == myTeamIndex;
        int currentTrickPts = KozelRules.trickPoints(currentTrick);
        int remainingTricksAfterThis = Math.max(0, hand.size() - 1);

        Card bestCard = legal.get(0);
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Card c : legal) {
            double score = evaluateFollowMove(
                    c,
                    hand,
                    leadCard,
                    winnerBeforeMe,
                    partnerWinningBeforeMe,
                    currentTrickPts,
                    mySeatIndex,
                    myTeamIndex,
                    remainingOpponents,
                    remainingPartnerSeat,
                    lastToAct,
                    remainingTricksAfterThis,
                    players,
                    k
            );
            if (score > bestScore + 1e-9 || (Math.abs(score - bestScore) <= 1e-9 && tieBreakBetter(c, bestCard))) {
                bestScore = score;
                bestCard = c;
            }
        }
        return bestCard;
    }

    private static double evaluateFollowMove(Card candidate,
                                             List<Card> hand,
                                             Card leadCard,
                                             KozelTrickCard winnerBeforeMe,
                                             boolean partnerWinningBeforeMe,
                                             int currentTrickPts,
                                             int mySeatIndex,
                                             int myTeamIndex,
                                             List<Integer> remainingOpponents,
                                             int remainingPartnerSeat,
                                             boolean lastToAct,
                                             int remainingTricksAfterThis,
                                             List<KozelPlayerSeatState> players,
                                             RoundKnowledge k) {
        boolean beatsCurrent = winnerBeforeMe == null
                || KozelRules.beats(candidate, winnerBeforeMe.card(), leadCard);
        Card activeWinCard = beatsCurrent ? candidate : winnerBeforeMe.card();
        boolean myTeamWinningNow = beatsCurrent || partnerWinningBeforeMe;

        int cardPts = KozelRules.cardPoints(candidate);
        int trickPtsAfterMe = currentTrickPts + cardPts;

        // Compute exact probability that OUR team wins this trick after playing candidate
        double teamWinProb;
        if (myTeamWinningNow) {
            if (remainingOpponents.isEmpty()) {
                teamWinProb = 1.0;
            } else {
                double pAnyOppBeats = probabilityAnySeatBeats(remainingOpponents, activeWinCard, leadCard, k);
                if (remainingPartnerSeat >= 0) {
                    // Partner still acts after us (can rescue if an opponent beats our card)
                    double partnerHelp = 0.25 * probabilitySeatBeats(remainingPartnerSeat, activeWinCard, leadCard, k);
                    teamWinProb = clamp01(1.0 - pAnyOppBeats * (1.0 - partnerHelp));
                } else {
                    teamWinProb = clamp01(1.0 - pAnyOppBeats);
                }
            }
        } else {
            // Opponent is currently winning after our play
            if (remainingPartnerSeat < 0) {
                teamWinProb = 0.0;
            } else {
                double pPartnerBeats = probabilitySeatBeats(remainingPartnerSeat, activeWinCard, leadCard, k);
                // If an opponent also acts between us and partner, they may upgrade the winning card
                if (!remainingOpponents.isEmpty()) {
                    double oppUpgradeDiscount = (KozelRules.isTrump(activeWinCard) && KozelRules.trumpPower(activeWinCard) >= 8)
                            ? 0.85 : 0.65;
                    pPartnerBeats *= oppUpgradeDiscount;
                }
                teamWinProb = clamp01(pPartnerBeats);
            }
        }

        // Estimate realistic points added by players acting AFTER us
        double expectedFutureTrickPts = 0.0;
        for (int oppSeat : remainingOpponents) {
            if (myTeamWinningNow) {
                double oppBeatP = probabilitySeatBeats(oppSeat, activeWinCard, leadCard, k);
                // If opponent cannot beat us, they try to dump ~1.5 pts; if they beat us, ~avgUnseen
                expectedFutureTrickPts += oppBeatP * k.avgUnseenPoints + (1.0 - oppBeatP) * Math.min(2.0, k.avgUnseenPoints);
            } else {
                // Opponent's teammate is winning -> opponent tries to feed points!
                expectedFutureTrickPts += Math.min(9.0, k.avgUnseenPoints * 1.35);
            }
        }
        if (remainingPartnerSeat >= 0) {
            if (myTeamWinningNow && teamWinProb >= 0.65) {
                // Partner will feed points onto our winning card
                expectedFutureTrickPts += Math.min(9.0, k.avgUnseenPoints * 1.35);
            } else if (!myTeamWinningNow) {
                expectedFutureTrickPts += k.avgUnseenPoints * 0.85;
            } else {
                expectedFutureTrickPts += k.avgUnseenPoints;
            }
        }

        double totalExpectedTrickPts = trickPtsAfterMe + expectedFutureTrickPts;

        // Zero-sum expected point swing for our team on this trick:
        // teamWinProb = 1.0 -> +1.0 * pts (strongly rewards feeding highest points!)
        // teamWinProb = 0.0 -> -1.0 * pts (strongly rewards discarding 0 / minimum points!)
        double expectedPointSwing = (2.0 * teamWinProb - 1.0) * totalExpectedTrickPts;

        // Future retention value of keeping candidate in hand for remaining tricks
        double retentionCost = cardRetentionValue(candidate, hand, remainingTricksAfterThis, k);

        // Risk aversion against gambling 10/11-point cards when opponents still act with meaningful overtrump chance
        double riskPenalty = 0.0;
        if (cardPts >= 10 && !remainingOpponents.isEmpty() && teamWinProb > 0.0 && teamWinProb < 0.82) {
            riskPenalty = (0.82 - teamWinProb) * cardPts * 0.65;
        }

        // Small tactical bonus for creating a side-suit void when we hold trumps to ruff later
        double voidBonus = 0.0;
        if (!KozelRules.isTrump(candidate) && remainingTricksAfterThis >= 1 && k.myTrumpCount(hand) > 0) {
            int countInSuit = countNonTrumpSuit(hand, candidate.suit());
            if (countInSuit == 1 && k.unseenSuitCount[candidate.suit().ordinal()] > 0) {
                voidBonus = 1.1;
            }
        }

        // Bonus for keeping the lead when we have strong follow-up leads, or slight penalty for
        // unnecessarily overtaking partner when partner was already almost certain to win
        double overtakeAdjustment = 0.0;
        if (partnerWinningBeforeMe && beatsCurrent) {
            double partnerSoloWinProb = remainingOpponents.isEmpty()
                    ? 1.0
                    : clamp01(1.0 - probabilityAnySeatBeats(remainingOpponents, winnerBeforeMe.card(), leadCard, k));
            if (partnerSoloWinProb >= 0.85 && KozelRules.isTrump(candidate) && KozelRules.trumpPower(candidate) >= 4) {
                // Do not needlessly waste a Jack/Queen/6♣ overtaking partner's already-safe trick
                overtakeAdjustment = -2.5;
            }
        }

        // Extra preference when last-to-act and opponent is winning: if winning with a low-power high-point
        // trump (A♣/10♣), we both win the trick AND safely bank points — already reflected in expectedPointSwing
        // and negative retentionCost, add slight tie-break clarity for exact point maximization.
        double thresholdBonus = computeThresholdBonus(trickPtsAfterMe, teamWinProb, remainingTricksAfterThis, k);

        return expectedPointSwing - retentionCost - riskPenalty + voidBonus + overtakeAdjustment + thresholdBonus;
    }

    // ---- Lead evaluation ----

    private static Card chooseLead(List<Card> legal,
                                   List<Card> hand,
                                   RoundKnowledge k,
                                   boolean queenClubsInDanger,
                                   boolean holdSixClubs) {
        List<Card> candidates = legal;
        if (queenClubsInDanger && legal.size() > 1 && legal.contains(KozelRules.QUEEN_OF_CLUBS)) {
            candidates = new ArrayList<>(legal);
            candidates.remove(KozelRules.QUEEN_OF_CLUBS);
        }

        int remainingTricksAfterThis = Math.max(0, hand.size() - 1);
        int myTrumps = k.myTrumpCount(hand);
        boolean enemiesCanHaveTrump = k.anyEnemyCanHaveTrump();

        Card bestCard = candidates.get(0);
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Card c : candidates) {
            double score = evaluateLeadMove(c, hand, myTrumps, enemiesCanHaveTrump,
                    queenClubsInDanger, holdSixClubs, remainingTricksAfterThis, k);
            if (score > bestScore + 1e-9 || (Math.abs(score - bestScore) <= 1e-9 && tieBreakBetter(c, bestCard))) {
                bestScore = score;
                bestCard = c;
            }
        }
        return bestCard;
    }

    private static double evaluateLeadMove(Card c,
                                           List<Card> hand,
                                           int myTrumps,
                                           boolean enemiesCanHaveTrump,
                                           boolean queenClubsInDanger,
                                           boolean holdSixClubs,
                                           int remainingTricksAfterThis,
                                           RoundKnowledge k) {
        int pts = KozelRules.cardPoints(c);

        if (!KozelRules.isTrump(c)) {
            Suit s = c.suit();
            int higherUnseenInSuit = k.countUnseenHigherInSuit(s, c);
            int unseenInSuit = k.unseenSuitCount[s.ordinal()];
            boolean isBossInSuit = higherUnseenInSuit == 0;
            boolean enemyVoidInSuit = k.anyEnemyKnownVoidSuit(s);
            boolean partnerVoidInSuit = k.isPartnerKnownVoidSuit(s);

            if (isBossInSuit) {
                // Leading a boss non-trump (A, or 10 when A is gone, or K when A & 10 are gone)
                if (!enemiesCanHaveTrump) {
                    // 100% untouchable cash-out! Cash highest points first!
                    return 22.0 + pts;
                }
                // Compute probability that an opponent is void in this suit and can ruff our boss card
                double oppRuffProb = probabilityAnyEnemyBeatsLead(c, k);
                double expectedGain = (2.0 * (1.0 - oppRuffProb) - 1.0) * (pts + k.avgUnseenPoints * 2.2);
                double score = 10.0 + expectedGain;

                if (enemyVoidInSuit) {
                    // Known enemy void + enemies still have trumps: huge danger of feeding 10/11 pts into ruff!
                    score -= (pts >= 10 ? 18.0 : 8.0);
                } else if (unseenInSuit == 0) {
                    // All remaining cards of this suit are in our hand -> BOTH opponents are 100% void!
                    score -= (pts >= 10 ? 15.0 : 6.0);
                } else if (unseenInSuit >= 2 && pts >= 10) {
                    // Classic strong early cash-out (e.g. Ace lead when 2-3 cards of suit are out)
                    score += 4.5;
                    // Extra bonus if we also hold the 10 under our Ace (clears suit to promote our 10!)
                    if (c.rank() == Rank.ACE && hand.contains(new Card(s, Rank.TEN))) {
                        score += 2.0;
                    }
                }
                if (partnerVoidInSuit && !k.isPartnerVoidTrump()) {
                    // Partner can't follow; if enemy trumps, partner might overtrump, or partner can feed points
                    score += 1.0;
                }
                return score;
            }

            // Non-boss non-trump cards
            if (c.rank() == Rank.SIX) {
                // Safe 0-point probe lead
                double score = 6.5;
                if (partnerVoidInSuit && !k.isPartnerVoidTrump() && !enemyVoidInSuit) {
                    // Feed directly into partner's trump!
                    score += 3.5;
                }
                if (countNonTrumpSuit(hand, s) == 1 && myTrumps > 0 && remainingTricksAfterThis >= 1) {
                    // Singleton 6 creates a void for us to trump later
                    score += 1.5;
                }
                if (enemyVoidInSuit && !partnerVoidInSuit && enemiesCanHaveTrump) {
                    score -= 2.0;
                }
                return score;
            }
            if (c.rank() == Rank.KING) {
                // Non-boss King (4 pts): moderate probe when no 6 or clean winner is available
                double score = 1.0;
                if (partnerVoidInSuit && !k.isPartnerVoidTrump() && !enemyVoidInSuit) {
                    score += 2.5;
                }
                if (enemyVoidInSuit && enemiesCanHaveTrump) {
                    score -= 3.0;
                }
                return score;
            }
            // Non-boss 10 (10 pts, Ace still unplayed outside our hand!): very dangerous lead!
            return -12.0;
        }

        // ---- Trump lead ----
        int power = KozelRules.trumpPower(c);
        int higherUnseenTrumps = k.countUnseenHigherTrumps(c);
        boolean isBossTrump = higherUnseenTrumps == 0;

        // Never voluntarily lead weak high-point trumps (A♣ = 11 pts, 10♣ = 10 pts) while higher trumps exist
        if ((power == 3 || power == 2) && !isBossTrump) {
            return -14.0 - (pts - 10) * 0.5;
        }

        // Boss trump lead (6♣, or Q♣ when 6♣ gone, or Q♠ when 6♣+Q♣ gone, etc.)
        if (isBossTrump) {
            // If holding 6♣ while Q♣ is still out in someone else's hand and we have another strong trump,
            // hold 6♣ in reserve to ambush enemy Q♣!
            if (KozelRules.SIX_OF_CLUBS.equals(c) && !k.queenClubsGone && !hand.contains(KozelRules.QUEEN_OF_CLUBS)
                    && remainingTricksAfterThis >= 1) {
                boolean hasStrongAltTrump = false;
                for (Card other : hand) {
                    if (KozelRules.isTrump(other) && !other.equals(c) && KozelRules.trumpPower(other) >= 8) {
                        hasStrongAltTrump = true;
                        break;
                    }
                }
                if (hasStrongAltTrump) {
                    return 6.0; // Let Q♠/Q♥/Q♦ lead first to flush out Q♣
                }
            }

            if (enemiesCanHaveTrump) {
                if (myTrumps >= 3) {
                    // Strong trump length: pull 2 enemy trumps for 1, let partner feed points!
                    return 17.5 + (power >= 11 ? 1.0 : 0.0);
                }
                if (myTrumps == 2 && countNonTrumpWinners(hand, k) >= 1) {
                    // Pull enemy trumps to clear the road for our side-suit Aces/10s
                    return 12.5;
                }
                // Guaranteed trick win (worth points + partner can feed A♣/10♣/10/A!)
                return 8.5 + (pts >= 10 ? 6.0 : 0.0);
            } else {
                // No enemy trumps left: save boss trump for ruffing unless it's high-point (A♣/10♣) or last tricks
                return pts >= 10 ? (18.0 + pts) : 5.0;
            }
        }

        // Strong non-boss trumps (Queens: power 8..10)
        if (power >= 8) {
            if (holdSixClubs && !k.queenClubsGone && myTrumps >= 3 && enemiesCanHaveTrump) {
                // Flush out enemy trumps / force Q♣ into our 6♣ ambush!
                return 17.0 + (power - 8) * 0.4;
            }
            if (queenClubsInDanger && myTrumps >= 3 && enemiesCanHaveTrump) {
                // Flush out 6♣ so our Q♣ becomes unbeatable!
                return 16.0 + (power - 8) * 0.4;
            }
            if (myTrumps >= 3 && enemiesCanHaveTrump) {
                return 11.5 + (power - 8) * 0.5;
            }
            return 3.5;
        }

        // Jacks (power 4..7)
        if (power >= 4) {
            if (queenClubsInDanger && myTrumps >= 3 && enemiesCanHaveTrump) {
                return 13.0 + (power - 4) * 0.3;
            }
            if (myTrumps >= 4 && enemiesCanHaveTrump) {
                return 9.5 + (power - 4) * 0.3;
            }
            return 2.0 + (power - 4) * 0.2;
        }

        // K♣ (power 1, 4 pts)
        if (queenClubsInDanger && myTrumps >= 3 && enemiesCanHaveTrump) {
            return 10.5;
        }
        return -1.5;
    }

    // ---- Card Retention Value & Threshold Scoring ----

    /**
     * Estimates the opportunity cost of spending {@code c} now instead of keeping it for future tricks.
     * Positive = valuable future winner to conserve; negative = dangerous high-point liability we are glad to dump safely.
     */
    private static double cardRetentionValue(Card c,
                                             List<Card> hand,
                                             int remainingTricksAfterThis,
                                             RoundKnowledge k) {
        if (remainingTricksAfterThis <= 0) {
            return 0.0;
        }
        double scale = remainingTricksAfterThis == 1 ? 0.72 : 1.0;

        if (KozelRules.isTrump(c)) {
            int power = KozelRules.trumpPower(c);
            int higherOut = k.countUnseenHigherTrumps(c);

            if (power == 12) { // 6♣
                double ambush = (!k.queenClubsGone && !hand.contains(KozelRules.QUEEN_OF_CLUBS)) ? 6.5 : 0.0;
                return (13.0 + ambush) * scale;
            }
            if (higherOut == 0) {
                // Current boss trump (e.g. Q♣ after 6♣ is gone, or Q♠ after 6♣+Q♣ gone)
                return 11.5 * scale;
            }
            if (power >= 8) { // Queens
                double base = switch (power) {
                    case 11 -> 10.5;
                    case 10 -> 9.0;
                    case 9 -> 7.8;
                    default -> 6.8;
                };
                return base * scale;
            }
            if (power >= 4) { // Jacks
                double base = switch (power) {
                    case 7 -> 4.6;
                    case 6 -> 3.9;
                    case 5 -> 3.2;
                    default -> 2.6;
                };
                return base * scale;
            }
            if (power == 3) { // A♣ (11 pts, weak trump!)
                return k.anyEnemyCanHaveTrump() ? (-2.6 * scale) : (2.0 * scale);
            }
            if (power == 2) { // 10♣ (10 pts, weak trump!)
                return k.anyEnemyCanHaveTrump() ? (-2.3 * scale) : (1.5 * scale);
            }
            // K♣ (4 pts, lowest trump)
            return 1.2 * scale;
        }

        // Non-trump cards
        Suit s = c.suit();
        int higherInSuit = k.countUnseenHigherInSuit(s, c);
        boolean isBossInSuit = higherInSuit == 0;
        boolean enemiesHaveTrump = k.anyEnemyCanHaveTrump();

        if (isBossInSuit) {
            if (!enemiesHaveTrump) {
                // Guaranteed future trick winner when enemies are out of trumps!
                return (KozelRules.cardPoints(c) + 0.8) * scale;
            }
            double oppRuffRisk = k.anyEnemyKnownVoidSuit(s) || k.unseenSuitCount[s.ordinal()] == 0 ? 0.75 : 0.30;
            if (c.rank() == Rank.ACE) {
                return (4.2 * (1.0 - oppRuffRisk)) * scale;
            }
            if (c.rank() == Rank.TEN) {
                return (3.6 * (1.0 - oppRuffRisk)) * scale;
            }
            if (c.rank() == Rank.KING) {
                return (1.6 * (1.0 - oppRuffRisk)) * scale;
            }
            return 0.5 * scale;
        }

        // Non-boss non-trumps
        return switch (c.rank()) {
            case TEN -> -1.6 * scale; // Vulnerable 10 (Ace still out) — great to dump on partner!
            case KING -> 0.1 * scale;
            case SIX -> 0.25 * scale; // Slightly handy to hold a 0-pt card as future safe discard/lead
            default -> 0.0;
        };
    }

    /**
     * Rewards winning (or penalizes losing) tricks that cross Kozel's key scoring thresholds:
     * 31 (avoids +4 penalty), 61 (wins round), 91 (deals +4 penalty), and 0-trick (+6 penalty).
     */
    private static double computeThresholdBonus(int trickPtsAfterMe,
                                                double teamWinProb,
                                                int remainingTricksAfterThis,
                                                RoundKnowledge k) {
        double bonus = 0.0;
        int myPts = k.myTeamPoints;
        int enemyPts = k.enemyTeamPoints;
        int myTricks = k.myTeamTricks;
        int enemyTricks = k.enemyTeamTricks;

        int myAfter = myPts + trickPtsAfterMe;
        if (myPts < 61 && myAfter >= 61) {
            bonus += 9.5 * teamWinProb;
        }
        if (myPts < 31 && myAfter >= 31) {
            bonus += 7.5 * teamWinProb;
        }
        if (myPts < 91 && myAfter >= 91) {
            bonus += 6.5 * teamWinProb;
        }
        if (myTricks == 0 && remainingTricksAfterThis <= 2) {
            bonus += 8.0 * teamWinProb;
        }
        if (enemyTricks == 0 && remainingTricksAfterThis <= 1) {
            bonus += 5.5 * teamWinProb;
        }

        double enemyWinProb = 1.0 - teamWinProb;
        int enemyAfter = enemyPts + trickPtsAfterMe;
        if (enemyPts < 61 && enemyAfter >= 61) {
            bonus -= 9.5 * enemyWinProb;
        }
        if (enemyPts < 31 && enemyAfter >= 31) {
            bonus -= 5.5 * enemyWinProb;
        }
        if (enemyPts < 91 && enemyAfter >= 91) {
            bonus -= 7.5 * enemyWinProb;
        }
        return bonus;
    }

    // ---- Hypergeometric Probability Estimators ----

    private static double probabilityAnyEnemyBeatsLead(Card leadCard, RoundKnowledge k) {
        double pNone = 1.0;
        for (int seat = 0; seat < KozelRules.PLAYER_COUNT; seat++) {
            if (seat != k.mySeatIndex && k.seatTeams[seat] != k.myTeamIndex) {
                pNone *= (1.0 - probabilitySeatBeats(seat, leadCard, leadCard, k));
            }
        }
        return clamp01(1.0 - pNone);
    }

    private static double probabilityAnySeatBeats(List<Integer> seats, Card winningCard, Card leadCard, RoundKnowledge k) {
        double pNone = 1.0;
        for (int seat : seats) {
            pNone *= (1.0 - probabilitySeatBeats(seat, winningCard, leadCard, k));
        }
        return clamp01(1.0 - pNone);
    }

    private static double probabilitySeatBeats(int seat, Card winningCard, Card leadCard, RoundKnowledge k) {
        int h = k.effectiveHandSize(seat);
        if (h <= 0 || k.unseenCards.isEmpty()) {
            return 0.0;
        }
        int pool = Math.max(h, k.unseenCards.size());

        if (KozelRules.isTrump(leadCard)) {
            if (k.isVoidTrump(seat)) {
                return 0.0;
            }
            int higherTrumps = k.countUnseenHigherTrumps(winningCard);
            if (higherTrumps <= 0) {
                return 0.0;
            }
            int trumpPool = k.effectivePoolForTrumps(seat, pool, higherTrumps, h);
            return probAtLeastOne(trumpPool, higherTrumps, h);
        }

        Suit ledSuit = leadCard.suit();
        if (KozelRules.isTrump(winningCard)) {
            // Someone already trumped a side-suit lead: seat must be void in ledSuit AND hold a stronger trump
            if (k.isVoidTrump(seat)) {
                return 0.0;
            }
            int higherTrumps = k.countUnseenHigherTrumps(winningCard);
            if (higherTrumps <= 0) {
                return 0.0;
            }
            int suitOut = k.unseenSuitCount[ledSuit.ordinal()];
            double pVoidSuit = k.isVoidSuit(seat, ledSuit)
                    ? 1.0
                    : probZero(pool, suitOut, h);
            int nonSuitPool = Math.max(h, pool - suitOut);
            double pHigherTrump = probAtLeastOne(nonSuitPool, higherTrumps, h);
            return clamp01(pVoidSuit * pHigherTrump);
        }

        // Non-trump winningCard on a non-trump leadCard
        int suitOut = k.unseenSuitCount[ledSuit.ordinal()];
        int higherInSuit = k.countUnseenHigherInSuit(ledSuit, winningCard);
        double pBeatBySuit = (k.isVoidSuit(seat, ledSuit) || higherInSuit <= 0)
                ? 0.0
                : probAtLeastOne(pool, higherInSuit, h);

        double pBeatByTrump = 0.0;
        if (!k.isVoidTrump(seat) && k.unseenTrumps > 0) {
            double pVoidSuit = k.isVoidSuit(seat, ledSuit)
                    ? 1.0
                    : probZero(pool, suitOut, h);
            int nonSuitPool = Math.max(h, pool - suitOut);
            double pHasTrump = probAtLeastOne(nonSuitPool, k.unseenTrumps, h);
            pBeatByTrump = pVoidSuit * pHasTrump;
        }
        return clamp01(pBeatBySuit + pBeatByTrump);
    }

    /**
     * Exact hypergeometric probability that drawing {@code drawSize} cards without replacement
     * from {@code poolSize} cards includes at least one of {@code targetCount} target cards.
     */
    private static double probAtLeastOne(int poolSize, int targetCount, int drawSize) {
        if (targetCount <= 0 || drawSize <= 0 || poolSize <= 0) {
            return 0.0;
        }
        if (drawSize >= poolSize || targetCount > poolSize - drawSize) {
            return 1.0;
        }
        double miss = 1.0;
        for (int i = 0; i < drawSize; i++) {
            miss *= (double) (poolSize - targetCount - i) / (double) (poolSize - i);
        }
        return clamp01(1.0 - miss);
    }

    private static double probZero(int poolSize, int targetCount, int drawSize) {
        return clamp01(1.0 - probAtLeastOne(poolSize, targetCount, drawSize));
    }

    // ---- Small Utilities ----

    private static int seatTeam(int seatIndex, List<KozelPlayerSeatState> players) {
        if (seatIndex >= 0 && seatIndex < players.size()) {
            return players.get(seatIndex).getTeamIndex();
        }
        return Math.floorMod(seatIndex, 2);
    }

    private static int countNonTrumpSuit(List<Card> hand, Suit suit) {
        int count = 0;
        for (Card c : hand) {
            if (!KozelRules.isTrump(c) && c.suit() == suit) {
                count++;
            }
        }
        return count;
    }

    private static int countNonTrumpWinners(List<Card> hand, RoundKnowledge k) {
        int count = 0;
        for (Card c : hand) {
            if (!KozelRules.isTrump(c) && KozelRules.cardPoints(c) >= 10
                    && k.countUnseenHigherInSuit(c.suit(), c) == 0) {
                count++;
            }
        }
        return count;
    }

    private static boolean tieBreakBetter(Card a, Card b) {
        int ta = KozelRules.isTrump(a) ? 1 : 0;
        int tb = KozelRules.isTrump(b) ? 1 : 0;
        if (ta != tb) {
            return ta < tb;
        }
        int pa = KozelRules.isTrump(a) ? KozelRules.trumpPower(a) : KozelRules.simpleRankPower(a.rank());
        int pb = KozelRules.isTrump(b) ? KozelRules.trumpPower(b) : KozelRules.simpleRankPower(b.rank());
        return pa < pb;
    }

    private static double clamp01(double v) {
        if (v < 0.0) return 0.0;
        if (v > 1.0) return 1.0;
        return v;
    }

    /**
     * Package-private helper exposing the exact subset of cards from completed past tricks
     * remembered by {@code mySeatIndex} under the bounded, human-like forgetfulness model.
     */
    static Set<Card> computeRememberedPastCards(int mySeatIndex,
                                                List<List<KozelTrickCard>> completedTricks,
                                                long memorySeed) {
        Set<Card> remembered = new HashSet<>();
        if (completedTricks == null || completedTricks.isEmpty()) {
            return remembered;
        }
        // 1. Landmark rule cards (6♣ and Q♣) are always remembered once played
        for (List<KozelTrickCard> trick : completedTricks) {
            if (trick == null) continue;
            for (KozelTrickCard tc : trick) {
                Card c = tc.card();
                if (KozelRules.SIX_OF_CLUBS.equals(c) || KozelRules.QUEEN_OF_CLUBS.equals(c)) {
                    remembered.add(c);
                }
            }
        }
        // 2. Scan from newest to oldest trick up to MAX_REMEMBERED_PAST_CARDS
        int totalTricks = completedTricks.size();
        for (int trickIdx = totalTricks - 1; trickIdx >= 0; trickIdx--) {
            if (remembered.size() >= MAX_REMEMBERED_PAST_CARDS) {
                break;
            }
            List<KozelTrickCard> trick = completedTricks.get(trickIdx);
            if (trick == null || trick.isEmpty()) continue;
            int age = (totalTricks - 1) - trickIdx;
            for (KozelTrickCard tc : trick) {
                if (remembered.size() >= MAX_REMEMBERED_PAST_CARDS) {
                    break;
                }
                Card c = tc.card();
                if (remembered.contains(c)) {
                    continue;
                }
                if (age == 0 || remembersPastCard(memorySeed, mySeatIndex, trickIdx, c, age)) {
                    remembered.add(c);
                }
            }
        }
        return remembered;
    }

    private static boolean remembersPastCard(long memorySeed, int mySeatIndex, int trickIdx, Card card, int age) {
        if (age <= 0) {
            return true;
        }
        boolean highSalience = card.rank() == Rank.ACE || card.rank() == Rank.TEN || card.rank() == Rank.QUEEN;
        double forgetProb;
        if (age == 1) {
            forgetProb = highSalience ? FORGET_HIGH_CARD_AGE1 : FORGET_LOW_CARD_AGE1;
        } else {
            forgetProb = highSalience ? FORGET_HIGH_CARD_AGE2_PLUS : FORGET_LOW_CARD_AGE2_PLUS;
        }
        return deterministicRoll(memorySeed, mySeatIndex, trickIdx, card.getId(), 1) >= forgetProb;
    }

    private static boolean remembersPastVoid(long memorySeed, int mySeatIndex, int trickIdx, int voidSeat,
                                             int suitKey, int age) {
        if (age <= 0) {
            return true;
        }
        double forgetProb = age == 1 ? FORGET_VOID_AGE1 : FORGET_VOID_AGE2_PLUS;
        return deterministicRoll(memorySeed, mySeatIndex, trickIdx, voidSeat * 16 + suitKey, 2) >= forgetProb;
    }

    /**
     * Deterministic uniform roll in [0.0, 1.0) using SplitMix64 mixing so a bot's memory
     * of a given card/void is monotonic with age and never "un-forgets" in later tricks.
     */
    private static double deterministicRoll(long seed, int seat, int trickIdx, int itemKey, int salt) {
        long z = seed
                ^ (seat * 0x9E3779B97F4A7C15L)
                ^ (trickIdx * 0xBF58476D1CE4E5B9L)
                ^ (itemKey * 0x94D049BB133111EBL)
                ^ (salt * 0x2545F4914F6CDD1DL);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return ((z >>> 11) * 0x1.0p-53);
    }

    // ---- Public Round Knowledge (100% Fair, No Hidden-Hand Peeking) ----

    private static final class RoundKnowledge {
        final int mySeatIndex;
        final int myTeamIndex;
        final int[] seatTeams = new int[KozelRules.PLAYER_COUNT];
        final int[] handSizes = new int[KozelRules.PLAYER_COUNT];
        final boolean[] voidTrump = new boolean[KozelRules.PLAYER_COUNT];
        final boolean[][] voidSuit = new boolean[KozelRules.PLAYER_COUNT][Suit.values().length];
        final List<Card> unseenCards = new ArrayList<>();
        final int[] unseenSuitCount = new int[Suit.values().length];
        int unseenTrumps = 0;
        double avgUnseenPoints = 4.5;
        boolean sixClubsGone = false;
        boolean queenClubsGone = false;
        int myTeamPoints = 0;
        int enemyTeamPoints = 0;
        int myTeamTricks = 0;
        int enemyTeamTricks = 0;

        private RoundKnowledge(int mySeatIndex, int myTeamIndex) {
            this.mySeatIndex = mySeatIndex;
            this.myTeamIndex = myTeamIndex;
        }

        static RoundKnowledge build(int mySeatIndex,
                                    int myTeamIndex,
                                    List<Card> myHand,
                                    List<KozelTrickCard> currentTrick,
                                    List<List<KozelTrickCard>> completedTricks,
                                    List<KozelPlayerSeatState> players,
                                    boolean sixClubsAlreadyGone,
                                    Long memorySeed) {
            RoundKnowledge k = new RoundKnowledge(mySeatIndex, myTeamIndex);

            Set<Integer> playedInCurrentTrickSeats = new HashSet<>();
            for (KozelTrickCard tc : currentTrick) {
                playedInCurrentTrickSeats.add(tc.seatIndex());
            }

            for (int seat = 0; seat < KozelRules.PLAYER_COUNT; seat++) {
                k.seatTeams[seat] = seatTeam(seat, players);
                if (seat < players.size()) {
                    KozelPlayerSeatState ps = players.get(seat);
                    int hs = ps.getHand().size();
                    if (hs == 0 && !myHand.isEmpty() && seat != mySeatIndex) {
                        // Graceful fallback for synthetic unit tests with empty seat hand lists
                        hs = playedInCurrentTrickSeats.contains(seat)
                                ? Math.max(0, myHand.size() - 1)
                                : myHand.size();
                    }
                    k.handSizes[seat] = seat == mySeatIndex ? myHand.size() : hs;
                    if (ps.getTeamIndex() == myTeamIndex) {
                        k.myTeamPoints += ps.getPointsWon();
                        k.myTeamTricks += ps.getTricksWon();
                    } else {
                        k.enemyTeamPoints += ps.getPointsWon();
                        k.enemyTeamTricks += ps.getTricksWon();
                    }
                } else {
                    k.handSizes[seat] = seat == mySeatIndex ? myHand.size() : myHand.size();
                }
            }

            Set<Card> seen = new HashSet<>(KozelRules.DECK_SIZE);
            seen.addAll(myHand);
            if (sixClubsAlreadyGone) {
                seen.add(KozelRules.SIX_OF_CLUBS);
                k.sixClubsGone = true;
            }

            if (memorySeed == null) {
                for (List<KozelTrickCard> trick : completedTricks) {
                    k.observeTrick(trick, seen);
                }
            } else {
                k.observeCompletedTricksBounded(completedTricks, seen, mySeatIndex, memorySeed);
            }
            // Current trick on the table is always directly visible
            k.observeTrick(currentTrick, seen);

            int unseenPtsSum = 0;
            for (Card card : FULL_DECK_24) {
                if (!seen.contains(card)) {
                    k.unseenCards.add(card);
                    unseenPtsSum += KozelRules.cardPoints(card);
                    if (KozelRules.isTrump(card)) {
                        k.unseenTrumps++;
                    } else {
                        k.unseenSuitCount[card.suit().ordinal()]++;
                    }
                }
            }
            k.avgUnseenPoints = k.unseenCards.isEmpty() ? 0.0 : (double) unseenPtsSum / k.unseenCards.size();
            return k;
        }

        private void observeCompletedTricksBounded(List<List<KozelTrickCard>> completedTricks,
                                                   Set<Card> seen,
                                                   int mySeatIndex,
                                                   long memorySeed) {
            if (completedTricks == null || completedTricks.isEmpty()) {
                return;
            }
            Set<Card> rememberedCards = computeRememberedPastCards(mySeatIndex, completedTricks, memorySeed);
            for (Card c : rememberedCards) {
                seen.add(c);
                if (KozelRules.SIX_OF_CLUBS.equals(c)) {
                    sixClubsGone = true;
                } else if (KozelRules.QUEEN_OF_CLUBS.equals(c)) {
                    queenClubsGone = true;
                }
            }
            int totalTricks = completedTricks.size();
            for (int trickIdx = 0; trickIdx < totalTricks; trickIdx++) {
                List<KozelTrickCard> trick = completedTricks.get(trickIdx);
                if (trick == null || trick.isEmpty()) continue;
                int age = (totalTricks - 1) - trickIdx;
                Card lead = trick.get(0).card();
                boolean leadIsTrump = KozelRules.isTrump(lead);
                Suit leadSuit = lead.suit();
                for (int i = 1; i < trick.size(); i++) {
                    KozelTrickCard tc = trick.get(i);
                    int seat = tc.seatIndex();
                    if (seat < 0 || seat >= KozelRules.PLAYER_COUNT) continue;
                    Card card = tc.card();
                    if (leadIsTrump) {
                        if (!KozelRules.isTrump(card)
                                && remembersPastVoid(memorySeed, mySeatIndex, trickIdx, seat, 15, age)) {
                            voidTrump[seat] = true;
                        }
                    } else {
                        if ((KozelRules.isTrump(card) || card.suit() != leadSuit)
                                && remembersPastVoid(memorySeed, mySeatIndex, trickIdx, seat, leadSuit.ordinal(), age)) {
                            voidSuit[seat][leadSuit.ordinal()] = true;
                        }
                    }
                }
            }
        }

        private void observeTrick(List<KozelTrickCard> trick, Set<Card> seen) {
            if (trick == null || trick.isEmpty()) {
                return;
            }
            Card lead = trick.get(0).card();
            boolean leadIsTrump = KozelRules.isTrump(lead);
            Suit leadSuit = lead.suit();
            for (int i = 0; i < trick.size(); i++) {
                KozelTrickCard tc = trick.get(i);
                Card card = tc.card();
                seen.add(card);
                if (KozelRules.SIX_OF_CLUBS.equals(card)) {
                    sixClubsGone = true;
                } else if (KozelRules.QUEEN_OF_CLUBS.equals(card)) {
                    queenClubsGone = true;
                }
                if (i > 0 && tc.seatIndex() >= 0 && tc.seatIndex() < KozelRules.PLAYER_COUNT) {
                    if (leadIsTrump) {
                        if (!KozelRules.isTrump(card)) {
                            voidTrump[tc.seatIndex()] = true;
                        }
                    } else {
                        if (KozelRules.isTrump(card) || card.suit() != leadSuit) {
                            voidSuit[tc.seatIndex()][leadSuit.ordinal()] = true;
                        }
                    }
                }
            }
        }

        int effectiveHandSize(int seat) {
            return (seat >= 0 && seat < handSizes.length) ? handSizes[seat] : 0;
        }

        boolean isVoidTrump(int seat) {
            return seat >= 0 && seat < voidTrump.length && voidTrump[seat];
        }

        boolean isVoidSuit(int seat, Suit suit) {
            return seat >= 0 && seat < voidSuit.length && suit != null && voidSuit[seat][suit.ordinal()];
        }

        int countUnseenHigherTrumps(Card card) {
            int power = KozelRules.isTrump(card) ? KozelRules.trumpPower(card) : 0;
            int count = 0;
            for (Card u : unseenCards) {
                if (KozelRules.isTrump(u) && KozelRules.trumpPower(u) > power) {
                    count++;
                }
            }
            return count;
        }

        int countUnseenHigherInSuit(Suit suit, Card card) {
            int power = KozelRules.simpleRankPower(card.rank());
            int count = 0;
            for (Card u : unseenCards) {
                if (!KozelRules.isTrump(u) && u.suit() == suit && KozelRules.simpleRankPower(u.rank()) > power) {
                    count++;
                }
            }
            return count;
        }

        int effectivePoolForTrumps(int targetSeat, int totalPool, int targetTrumps, int targetHandSize) {
            int nonTrumpVoidCards = 0;
            for (int seat = 0; seat < KozelRules.PLAYER_COUNT; seat++) {
                if (seat != mySeatIndex && seat != targetSeat && voidTrump[seat]) {
                    nonTrumpVoidCards += handSizes[seat];
                }
            }
            int adjusted = totalPool - nonTrumpVoidCards;
            return Math.max(Math.max(targetHandSize, targetTrumps), adjusted);
        }

        boolean anyEnemyCanHaveTrump() {
            if (unseenTrumps <= 0) {
                return false;
            }
            for (int seat = 0; seat < KozelRules.PLAYER_COUNT; seat++) {
                if (seat != mySeatIndex && seatTeams[seat] != myTeamIndex
                        && !voidTrump[seat] && handSizes[seat] > 0) {
                    return true;
                }
            }
            return false;
        }

        boolean anyEnemyKnownVoidSuit(Suit suit) {
            for (int seat = 0; seat < KozelRules.PLAYER_COUNT; seat++) {
                if (seat != mySeatIndex && seatTeams[seat] != myTeamIndex
                        && !voidTrump[seat] && voidSuit[seat][suit.ordinal()] && handSizes[seat] > 0) {
                    return true;
                }
            }
            return false;
        }

        boolean isPartnerKnownVoidSuit(Suit suit) {
            for (int seat = 0; seat < KozelRules.PLAYER_COUNT; seat++) {
                if (seat != mySeatIndex && seatTeams[seat] == myTeamIndex) {
                    return voidSuit[seat][suit.ordinal()];
                }
            }
            return false;
        }

        boolean isPartnerVoidTrump() {
            for (int seat = 0; seat < KozelRules.PLAYER_COUNT; seat++) {
                if (seat != mySeatIndex && seatTeams[seat] == myTeamIndex) {
                    return voidTrump[seat];
                }
            }
            return false;
        }

        int myTrumpCount(List<Card> hand) {
            int count = 0;
            for (Card c : hand) {
                if (KozelRules.isTrump(c)) {
                    count++;
                }
            }
            return count;
        }
    }
}
