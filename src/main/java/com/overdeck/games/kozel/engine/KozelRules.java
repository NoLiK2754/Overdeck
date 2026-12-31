package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure ruleset for 24-card Russian "Kozel" (without 7, 8, 9).
 *
 * <ul>
 *   <li>Deck: 24 cards — 6, 10, J, Q, K, A of all 4 suits.</li>
 *   <li>Permanent trumps (12): 6♣ (highest) > Q♣ > Q♠ > Q♥ > Q♦ > J♣ > J♠ > J♥ > J♦ > A♣ > 10♣ > K♣.</li>
 *   <li>Simple suits (♠, ♥, ♦ without Q/J): A > 10 > K > 6.</li>
 *   <li>Card points (120 total): A=11, 10=10, K=4, Q=3, J=2, 6=0.</li>
 *   <li>Follow suit mandatory; if void in led suit, any card may be played (trump optional).</li>
 *   <li>Auto-redeal if any hand has 0 trumps, all four 6s, or all four Queens.</li>
 *   <li>Scoring: 60:60 ("eggs") adds +2 to carried penalty; loser with 31-59 -> +2,
 *       1-30 (or 0 pts with >=1 trick) -> +4, 0 tricks -> +6, plus carried eggs.</li>
 * </ul>
 */
public final class KozelRules {
    public static final int DECK_SIZE = 24;
    public static final int HAND_SIZE = 6;
    public static final int PLAYER_COUNT = 4;
    public static final int TOTAL_DECK_POINTS = 120;
    public static final int EGGS_INCREMENT = 2;
    public static final int QUEEN_CLUBS_CAPTURE_PENALTY = 4;
    public static final Card FIRST_ROUND_LEAD_CARD = new Card(Suit.DIAMONDS, Rank.ACE);
    public static final Card SIX_OF_CLUBS = new Card(Suit.CLUBS, Rank.SIX);
    public static final Card QUEEN_OF_CLUBS = new Card(Suit.CLUBS, Rank.QUEEN);

    private static final Rank[] KOZEL_RANKS = {
            Rank.SIX, Rank.TEN, Rank.JACK, Rank.QUEEN, Rank.KING, Rank.ACE
    };

    private KozelRules() {
    }

    /**
     * Builds a fresh 24-card Kozel deck (6, 10, J, Q, K, A of each suit).
     */
    public static Deck buildDeck24() {
        List<Card> cards = new ArrayList<>(DECK_SIZE);
        for (Suit suit : Suit.values()) {
            for (Rank rank : KOZEL_RANKS) {
                cards.add(new Card(suit, rank));
            }
        }
        return Deck.fromCards(cards);
    }

    /**
     * Returns true if the card is one of the 12 permanent trumps
     * (all Clubs, all Queens, all Jacks).
     */
    public static boolean isTrump(Card card) {
        if (card == null) {
            return false;
        }
        return card.suit() == Suit.CLUBS
                || card.rank() == Rank.QUEEN
                || card.rank() == Rank.JACK;
    }

    /**
     * Returns trump strength from 1 (lowest: K♣) to 12 (highest: 6♣), or 0 if not a trump.
     */
    public static int trumpPower(Card card) {
        if (!isTrump(card)) {
            return 0;
        }
        Rank r = card.rank();
        Suit s = card.suit();
        if (s == Suit.CLUBS && r == Rank.SIX) {
            return 12;
        }
        if (r == Rank.QUEEN) {
            return switch (s) {
                case CLUBS -> 11;
                case SPADES -> 10;
                case HEARTS -> 9;
                case DIAMONDS -> 8;
            };
        }
        if (r == Rank.JACK) {
            return switch (s) {
                case CLUBS -> 7;
                case SPADES -> 6;
                case HEARTS -> 5;
                case DIAMONDS -> 4;
            };
        }
        // Remaining trumps are Clubs: A♣, 10♣, K♣
        return switch (r) {
            case ACE -> 3;
            case TEN -> 2;
            case KING -> 1;
            default -> 0;
        };
    }

    /**
     * Returns non-trump rank power: A (4) > 10 (3) > K (2) > 6 (1).
     */
    public static int simpleRankPower(Rank rank) {
        if (rank == null) {
            return 0;
        }
        return switch (rank) {
            case ACE -> 4;
            case TEN -> 3;
            case KING -> 2;
            case SIX -> 1;
            default -> 0;
        };
    }

    /**
     * Returns the scoring value of a card (total across 24 cards = 120).
     */
    public static int cardPoints(Card card) {
        if (card == null) {
            return 0;
        }
        return switch (card.rank()) {
            case ACE -> 11;
            case TEN -> 10;
            case KING -> 4;
            case QUEEN -> 3;
            case JACK -> 2;
            default -> 0;
        };
    }

    /**
     * Checks whether {@code card} can legally be played from {@code hand} given the trick's {@code leadCard}.
     * When {@code leadCard == null}, any card in hand is legal.
     * Trumps form a unified trump suit (Q♥/J♥ are trumps, not Hearts).
     * When void in the led suit, any card may be played (trumping is optional).
     */
    public static boolean isLegalPlay(Card card, List<Card> hand, Card leadCard) {
        if (card == null || hand == null || !hand.contains(card)) {
            return false;
        }
        if (leadCard == null) {
            return true;
        }
        if (isTrump(leadCard)) {
            boolean hasTrump = false;
            for (Card c : hand) {
                if (isTrump(c)) {
                    hasTrump = true;
                    break;
                }
            }
            return !hasTrump || isTrump(card);
        } else {
            Suit ledSuit = leadCard.suit();
            boolean hasLedSuit = false;
            for (Card c : hand) {
                if (!isTrump(c) && c.suit() == ledSuit) {
                    hasLedSuit = true;
                    break;
                }
            }
            return !hasLedSuit || (!isTrump(card) && card.suit() == ledSuit);
        }
    }

    /**
     * Returns all legal cards in {@code hand} for the current trick.
     */
    public static List<Card> getLegalPlays(List<Card> hand, Card leadCard) {
        List<Card> result = new ArrayList<>();
        if (hand == null) {
            return result;
        }
        for (Card c : hand) {
            if (isLegalPlay(c, hand, leadCard)) {
                result.add(c);
            }
        }
        return result;
    }

    /**
     * Returns true if {@code challenger} beats {@code currentWinner} in a trick opened by {@code leadCard}.
     */
    public static boolean beats(Card challenger, Card currentWinner, Card leadCard) {
        if (challenger == null || currentWinner == null) {
            return false;
        }
        boolean chalTrump = isTrump(challenger);
        boolean winTrump = isTrump(currentWinner);
        if (chalTrump && winTrump) {
            return trumpPower(challenger) > trumpPower(currentWinner);
        }
        if (chalTrump) {
            return true;
        }
        if (winTrump) {
            return false;
        }
        // Neither is trump: only a card matching leadCard's suit can beat currentWinner
        Suit ledSuit = leadCard != null ? leadCard.suit() : currentWinner.suit();
        if (challenger.suit() != ledSuit) {
            return false;
        }
        if (currentWinner.suit() != ledSuit) {
            return true;
        }
        return simpleRankPower(challenger.rank()) > simpleRankPower(currentWinner.rank());
    }

    /**
     * Determines the winning entry of a non-empty trick.
     */
    public static KozelTrickCard determineTrickWinner(List<KozelTrickCard> trick) {
        if (trick == null || trick.isEmpty()) {
            return null;
        }
        KozelTrickCard lead = trick.get(0);
        KozelTrickCard winner = lead;
        for (int i = 1; i < trick.size(); i++) {
            KozelTrickCard candidate = trick.get(i);
            if (beats(candidate.card(), winner.card(), lead.card())) {
                winner = candidate;
            }
        }
        return winner;
    }

    /**
     * Computes total card points in a trick.
     */
    public static int trickPoints(List<KozelTrickCard> trick) {
        int sum = 0;
        if (trick != null) {
            for (KozelTrickCard tc : trick) {
                sum += cardPoints(tc.card());
            }
        }
        return sum;
    }

    /**
     * Returns true if any dealt hand triggers a silent auto-redeal:
     * 0 trumps, all four 6s, or all four Queens.
     */
    public static boolean shouldRedeal(List<List<Card>> hands) {
        if (hands == null) {
            return false;
        }
        for (List<Card> hand : hands) {
            if (shouldRedealHand(hand)) {
                return true;
            }
        }
        return false;
    }

    public static boolean shouldRedealHand(List<Card> hand) {
        if (hand == null || hand.isEmpty()) {
            return false;
        }
        int trumps = 0;
        int sixes = 0;
        int queens = 0;
        for (Card c : hand) {
            if (isTrump(c)) {
                trumps++;
            }
            if (c.rank() == Rank.SIX) {
                sixes++;
            }
            if (c.rank() == Rank.QUEEN) {
                queens++;
            }
        }
        return trumps == 0 || sixes == 4 || queens == 4;
    }

    /**
     * Outcome of scoring one completed 6-trick round.
     */
    public record RoundOutcome(
            boolean draw,
            int winningTeam,
            int losingTeam,
            int basePenalty,
            int appliedPenalty,
            int nextEggsPenalty
    ) {
    }

    /**
     * Computes round scoring and penalty points ("eyes") including carried 60:60 "eggs".
     */
    public static RoundOutcome scoreRound(int team0Points, int team1Points,
                                          int team0Tricks, int team1Tricks,
                                          int currentEggsPenalty) {
        if (team0Points == 60 && team1Points == 60) {
            return new RoundOutcome(true, -1, -1, 0, 0, currentEggsPenalty + EGGS_INCREMENT);
        }
        int winningTeam = team0Points > team1Points ? 0 : 1;
        int losingTeam = 1 - winningTeam;
        int loserPoints = losingTeam == 0 ? team0Points : team1Points;
        int loserTricks = losingTeam == 0 ? team0Tricks : team1Tricks;

        int basePenalty;
        if (loserTricks == 0) {
            basePenalty = 6;
        } else if (loserPoints <= 30) {
            basePenalty = 4;
        } else {
            basePenalty = 2;
        }
        int totalApplied = basePenalty + Math.max(0, currentEggsPenalty);
        return new RoundOutcome(false, winningTeam, losingTeam, basePenalty, totalApplied, 0);
    }

    /**
     * Comparator sorting a hand for ergonomic display:
     * trumps first (strongest to weakest), then Spades, Hearts, Diamonds (strongest to weakest).
     */
    public static final Comparator<Card> HAND_SORT_COMPARATOR = (a, b) -> {
        boolean ta = isTrump(a);
        boolean tb = isTrump(b);
        if (ta != tb) {
            return ta ? -1 : 1;
        }
        if (ta) {
            return Integer.compare(trumpPower(b), trumpPower(a));
        }
        int suitCmp = Integer.compare(simpleSuitOrder(a.suit()), simpleSuitOrder(b.suit()));
        if (suitCmp != 0) {
            return suitCmp;
        }
        return Integer.compare(simpleRankPower(b.rank()), simpleRankPower(a.rank()));
    };

    private static int simpleSuitOrder(Suit suit) {
        return switch (suit) {
            case SPADES -> 0;
            case HEARTS -> 1;
            case DIAMONDS -> 2;
            case CLUBS -> 3;
        };
    }

    public static void sortHand(List<Card> hand) {
        if (hand != null && hand.size() > 1) {
            hand.sort(HAND_SORT_COMPARATOR);
        }
    }
}
