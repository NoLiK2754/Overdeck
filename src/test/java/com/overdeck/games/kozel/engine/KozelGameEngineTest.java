package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class KozelGameEngineTest {

    @Test
    void deckHas24CardsWithout789AndTotals120Points() {
        Deck deck = KozelRules.buildDeck24();
        assertEquals(24, deck.size());
        int totalPoints = 0;
        int trumps = 0;
        for (Card c : deck.asList()) {
            assertNotEquals(Rank.SEVEN, c.rank());
            assertNotEquals(Rank.EIGHT, c.rank());
            assertNotEquals(Rank.NINE, c.rank());
            totalPoints += KozelRules.cardPoints(c);
            if (KozelRules.isTrump(c)) {
                trumps++;
            }
        }
        assertEquals(120, totalPoints);
        assertEquals(12, trumps);
    }

    @Test
    void trumpAndSimpleSuitHierarchyIsExact() {
        List<Card> orderedTrumps = List.of(
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.HEARTS, Rank.QUEEN),
                new Card(Suit.DIAMONDS, Rank.QUEEN),
                new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.SPADES, Rank.JACK),
                new Card(Suit.HEARTS, Rank.JACK),
                new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.TEN),
                new Card(Suit.CLUBS, Rank.KING)
        );
        for (int i = 0; i < orderedTrumps.size() - 1; i++) {
            Card stronger = orderedTrumps.get(i);
            Card weaker = orderedTrumps.get(i + 1);
            assertTrue(KozelRules.isTrump(stronger));
            assertTrue(KozelRules.trumpPower(stronger) > KozelRules.trumpPower(weaker),
                    stronger + " should beat " + weaker);
            assertTrue(KozelRules.beats(stronger, weaker, weaker));
            assertFalse(KozelRules.beats(weaker, stronger, stronger));
        }

        // Lowest trump (K♣) beats non-trump Ace (A♠)
        assertTrue(KozelRules.beats(
                new Card(Suit.CLUBS, Rank.KING),
                new Card(Suit.SPADES, Rank.ACE),
                new Card(Suit.SPADES, Rank.ACE)));

        // Simple suit: A > 10 > K > 6
        Card aceH = new Card(Suit.HEARTS, Rank.ACE);
        Card tenH = new Card(Suit.HEARTS, Rank.TEN);
        Card kingH = new Card(Suit.HEARTS, Rank.KING);
        Card sixH = new Card(Suit.HEARTS, Rank.SIX);
        assertTrue(KozelRules.beats(aceH, tenH, sixH));
        assertTrue(KozelRules.beats(tenH, kingH, sixH));
        assertTrue(KozelRules.beats(kingH, sixH, sixH));
        assertFalse(KozelRules.beats(new Card(Suit.SPADES, Rank.ACE), sixH, sixH));
    }

    @Test
    void queensAndJacksCountAsTrumpsNotOriginalSuitAndTrumpIsOptionalWhenVoid() {
        Card leadHearts = new Card(Suit.HEARTS, Rank.KING);
        Card queenHearts = new Card(Suit.HEARTS, Rank.QUEEN);
        Card tenDiamonds = new Card(Suit.DIAMONDS, Rank.TEN);
        Card sixHearts = new Card(Suit.HEARTS, Rank.SIX);

        // Holding Q♥ + 10♦ on K♥ lead -> void in Hearts, both Q♥ (trump) and 10♦ (discard) are legal!
        List<Card> voidInHearts = List.of(queenHearts, tenDiamonds);
        assertTrue(KozelRules.isLegalPlay(queenHearts, voidInHearts, leadHearts));
        assertTrue(KozelRules.isLegalPlay(tenDiamonds, voidInHearts, leadHearts));

        // Holding 6♥ + Q♥ on K♥ lead -> must follow Hearts with 6♥, cannot play Q♥
        List<Card> hasHearts = List.of(sixHearts, queenHearts);
        assertTrue(KozelRules.isLegalPlay(sixHearts, hasHearts, leadHearts));
        assertFalse(KozelRules.isLegalPlay(queenHearts, hasHearts, leadHearts));

        // Leading a trump (J♦) -> player holding Q♥ + 6♥ must play Q♥
        Card leadTrump = new Card(Suit.DIAMONDS, Rank.JACK);
        assertTrue(KozelRules.isLegalPlay(queenHearts, hasHearts, leadTrump));
        assertFalse(KozelRules.isLegalPlay(sixHearts, hasHearts, leadTrump));
    }

    @Test
    void redealTriggersOnZeroTrumpsFourSixesOrFourQueens() {
        // 0 trumps
        List<Card> noTrumps = List.of(
                new Card(Suit.SPADES, Rank.ACE),
                new Card(Suit.SPADES, Rank.TEN),
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.HEARTS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.TEN),
                new Card(Suit.DIAMONDS, Rank.SIX)
        );
        assertTrue(KozelRules.shouldRedealHand(noTrumps));

        // 4 sixes (includes 6♣ which is a trump!)
        List<Card> fourSixes = List.of(
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.HEARTS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SIX),
                new Card(Suit.SPADES, Rank.ACE),
                new Card(Suit.HEARTS, Rank.TEN)
        );
        assertTrue(KozelRules.shouldRedealHand(fourSixes));

        // 4 queens
        List<Card> fourQueens = List.of(
                new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.HEARTS, Rank.QUEEN),
                new Card(Suit.DIAMONDS, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.ACE),
                new Card(Suit.HEARTS, Rank.SIX)
        );
        assertTrue(KozelRules.shouldRedealHand(fourQueens));

        // Normal hand
        List<Card> validHand = List.of(
                new Card(Suit.CLUBS, Rank.KING),
                new Card(Suit.SPADES, Rank.ACE),
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.HEARTS, Rank.TEN),
                new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.SIX)
        );
        assertFalse(KozelRules.shouldRedealHand(validHand));
    }

    @Test
    void roundScoringHandlesAllBracketsZeroTricksAndStackingEggs() {
        // 31-59 -> +2
        KozelRules.RoundOutcome normal = KozelRules.scoreRound(75, 45, 4, 2, 0);
        assertFalse(normal.draw());
        assertEquals(0, normal.winningTeam());
        assertEquals(1, normal.losingTeam());
        assertEquals(2, normal.appliedPenalty());
        assertEquals(0, normal.nextEggsPenalty());

        // 1-30 -> +4
        KozelRules.RoundOutcome low = KozelRules.scoreRound(25, 95, 2, 4, 0);
        assertEquals(1, low.winningTeam());
        assertEquals(0, low.losingTeam());
        assertEquals(4, low.appliedPenalty());

        // 0 points WITH 1 trick -> +4 (not 6!)
        KozelRules.RoundOutcome zeroPtsWithTrick = KozelRules.scoreRound(120, 0, 5, 1, 0);
        assertEquals(4, zeroPtsWithTrick.appliedPenalty());

        // 0 tricks -> +6
        KozelRules.RoundOutcome zeroTricks = KozelRules.scoreRound(120, 0, 6, 0, 0);
        assertEquals(6, zeroTricks.appliedPenalty());

        // 60:60 eggs stack (+2, then +4), then apply to next non-draw round
        KozelRules.RoundOutcome draw1 = KozelRules.scoreRound(60, 60, 3, 3, 0);
        assertTrue(draw1.draw());
        assertEquals(2, draw1.nextEggsPenalty());

        KozelRules.RoundOutcome draw2 = KozelRules.scoreRound(60, 60, 3, 3, draw1.nextEggsPenalty());
        assertTrue(draw2.draw());
        assertEquals(4, draw2.nextEggsPenalty());

        KozelRules.RoundOutcome afterEggs = KozelRules.scoreRound(80, 40, 4, 2, draw2.nextEggsPenalty());
        assertFalse(afterEggs.draw());
        assertEquals(6, afterEggs.appliedPenalty()); // 2 base + 4 eggs
        assertEquals(0, afterEggs.nextEggsPenalty());
    }

    @Test
    void oppositeHumansShareTeamAndAdjacentHumansOppose() {
        UUID h1 = UUID.randomUUID();
        UUID h2 = UUID.randomUUID();

        // Opposite chairs on 6-seat ring: slot 0 and slot 3 -> same team
        KozelGameEngine oppositeEngine = new KozelGameEngine(new Random(42));
        oppositeEngine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(h1, "Alice", 0),
                new SeatPlayerInfo(h2, "Bob", 3)
        ));
        assertEquals(4, oppositeEngine.getCurrentlySeatedView().size());
        assertTrue(oppositeEngine.startGame(h1));
        int t1 = oppositeEngine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(h1)).findFirst().orElseThrow().getTeamIndex();
        int t2 = oppositeEngine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(h2)).findFirst().orElseThrow().getTeamIndex();
        assertEquals(t1, t2, "Humans sitting opposite should be teammates");

        // Adjacent chairs: slot 0 and slot 1 -> opposing teams
        KozelGameEngine adjacentEngine = new KozelGameEngine(new Random(42));
        adjacentEngine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(h1, "Alice", 0),
                new SeatPlayerInfo(h2, "Bob", 1)
        ));
        assertTrue(adjacentEngine.startGame(h1));
        int a1 = adjacentEngine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(h1)).findFirst().orElseThrow().getTeamIndex();
        int a2 = adjacentEngine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(h2)).findFirst().orElseThrow().getTeamIndex();
        assertNotEquals(a1, a2, "Humans sitting adjacent should be opponents");
    }

    @Test
    void round1StartsWithAceOfDiamondsAndNoInvalidRedealHands() {
        UUID h1 = UUID.randomUUID();
        KozelGameEngine engine = new KozelGameEngine(new Random(12345));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(h1, "Alice", 0)));
        assertTrue(engine.startGame(h1));
        assertEquals(KozelPhase.DEALING, engine.getPhase());

        int activeIdx = engine.getActivePlayerIndex();
        assertTrue(engine.getMatchPlayersView().get(activeIdx).getHand().contains(KozelRules.FIRST_ROUND_LEAD_CARD),
                "Round 1 must be led by the holder of A♦");

        for (KozelPlayerSeatState ps : engine.getMatchPlayersView()) {
            assertEquals(6, ps.getHand().size());
            assertFalse(KozelRules.shouldRedealHand(ps.getHand()),
                    "Dealt hand must satisfy auto-redeal invariants");
        }
    }

    @Test
    void fullSimulatedMatchCompletesCleanlyAndRespectsScoreLimit() {
        UUID human = UUID.randomUUID();
        KozelGameEngine engine = new KozelGameEngine(new Random(777));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(human, "Host", 0)));
        assertTrue(engine.handleAction(human, KozelAction.simple(KozelAction.ActionType.CYCLE_SCORE_LIMIT)));
        assertEquals(KozelScoreLimit.LIMIT_8, engine.getScoreLimit());
        assertTrue(engine.startGame(human));

        int safetyTicks = 0;
        while (engine.getPhase() != KozelPhase.MATCH_END && safetyTicks < 5000) {
            safetyTicks++;
            if (engine.getPhase() == KozelPhase.PLAYING) {
                if (engine.hasPendingBotMove()) {
                    assertTrue(engine.tickBotStep());
                } else {
                    // Human plays first legal card via snapshot
                    KozelClientSnapshot snap = engine.buildSnapshotFor(human);
                    assertTrue(snap.canPlayCard());
                    assertFalse(snap.legalCardIds().isEmpty());
                    assertTrue(engine.handleAction(human,
                            KozelAction.withValue(KozelAction.ActionType.PLAY_CARD, snap.legalCardIds().get(0))));
                }
            } else {
                engine.tickEngine();
            }
        }

        assertEquals(KozelPhase.MATCH_END, engine.getPhase(), "Match should reach MATCH_END");
        assertTrue(engine.getTeam0Penalty() >= 8 || engine.getTeam1Penalty() >= 8);
        assertTrue(engine.getWinningTeamIndex() == 0 || engine.getWinningTeamIndex() == 1);
        assertEquals(1, engine.getMatchesPlayed());
    }

    @Test
    void midMatchLeavePausesAndBotTakeoverResumes() {
        UUID h1 = UUID.randomUUID();
        UUID h2 = UUID.randomUUID();
        KozelGameEngine engine = new KozelGameEngine(new Random(99));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(h1, "Alice", 0),
                new SeatPlayerInfo(h2, "Bob", 3)
        ));
        assertTrue(engine.startGame(h1));
        for (int i = 0; i < KozelGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(KozelPhase.PLAYING, engine.getPhase());

        assertTrue(engine.notifyPlayerLeft(h2));
        assertEquals(KozelPhase.PAUSED, engine.getPhase());

        assertTrue(engine.handleAction(h1, KozelAction.simple(KozelAction.ActionType.VOTE_REPLACE_BOT)));
        assertEquals(KozelPhase.PLAYING, engine.getPhase());
        assertTrue(engine.getMatchPlayersView().stream().anyMatch(p -> BotIdentityRegistry.isBotUuid(p.getUuid())
                && p.getName().contains("Bob")));
    }

    @Test
    void firstTurnOfFirstMatchRequiresStrictAceOfDiamondsAndNewGameWorksMidMatch() {
        UUID h1 = UUID.randomUUID();
        KozelGameEngine engine = new KozelGameEngine(new Random(2027));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(h1, "Host", 0)));
        assertTrue(engine.startGame(h1));
        for (int i = 0; i < KozelGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(KozelPhase.PLAYING, engine.getPhase());
        assertTrue(engine.isMandatoryOpeningAceOfDiamonds());

        KozelPlayerSeatState opener = engine.getMatchPlayersView().get(engine.getActivePlayerIndex());
        // Playing any card other than A♦ must be rejected!
        Card nonAceD = opener.getHand().stream()
                .filter(c -> !c.equals(KozelRules.FIRST_ROUND_LEAD_CARD))
                .findFirst().orElseThrow();
        assertFalse(engine.playCard(opener.getUuid(), nonAceD.getId()),
                "First card of Round 1 Match 1 must strictly be A♦");

        // Snapshot for opener must restrict legalCardIds strictly to [A♦]
        KozelClientSnapshot snap = engine.buildSnapshotFor(opener.getUuid());
        assertTrue(snap.mandatoryFirstTurn());
        assertEquals(List.of(KozelRules.FIRST_ROUND_LEAD_CARD.getId()), snap.legalCardIds());

        // Playing A♦ succeeds and clears mandatoryFirstTurn
        assertTrue(engine.playCard(opener.getUuid(), KozelRules.FIRST_ROUND_LEAD_CARD.getId()));
        assertFalse(engine.isMandatoryOpeningAceOfDiamonds());

        // NEW_GAME must work mid-match from PLAYING phase!
        assertTrue(engine.handleAction(h1, KozelAction.simple(KozelAction.ActionType.NEW_GAME)));
        assertEquals(KozelPhase.DEALING, engine.getPhase());
        assertEquals(1, engine.getRoundNumber());
        assertEquals(0, engine.getMatchesPlayed());
        assertTrue(engine.getRoundHistoryView().isEmpty());
    }

    @Test
    void lobbyTeamPairingCyclesAllThree2v2PairingsWithoutReseating() {
        UUID h1 = UUID.randomUUID();
        UUID h2 = UUID.randomUUID();
        KozelGameEngine engine = new KozelGameEngine(new Random(55));
        // Adjacent chairs: slots 0 and 1 -> seat indices 0 and 1
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(h1, "Alice", 0),
                new SeatPlayerInfo(h2, "Bob", 1)
        ));
        // Default pairing 0: (0,2) vs (1,3) -> Alice & Bob on different teams
        assertEquals(0, engine.getLobbyTeamPairing());
        KozelClientSnapshot s0 = engine.buildSnapshotFor(h1);
        int bobTeam0 = s0.players().stream().filter(p -> p.uuid().equals(h2)).findFirst().orElseThrow().teamIndex();
        assertNotEquals(s0.viewerTeamIndex(), bobTeam0);

        // Cycle to pairing 1: (0,1) vs (2,3) -> Alice & Bob on SAME team without moving chairs!
        assertTrue(engine.handleAction(h1, KozelAction.simple(KozelAction.ActionType.CYCLE_TEAM_PAIRING)));
        assertEquals(1, engine.getLobbyTeamPairing());
        KozelClientSnapshot s1 = engine.buildSnapshotFor(h1);
        int bobTeam1 = s1.players().stream().filter(p -> p.uuid().equals(h2)).findFirst().orElseThrow().teamIndex();
        assertEquals(s1.viewerTeamIndex(), bobTeam1);

        // Starting match preserves the chosen pairing
        assertTrue(engine.startGame(h1));
        int matchAlice = engine.getMatchPlayersView().stream().filter(p -> p.getUuid().equals(h1)).findFirst().orElseThrow().getTeamIndex();
        int matchBob = engine.getMatchPlayersView().stream().filter(p -> p.getUuid().equals(h2)).findFirst().orElseThrow().getTeamIndex();
        assertEquals(matchAlice, matchBob);
    }

    @Test
    void sixOfClubsBeatingQueenOfClubsImmediatelyEndsRoundWithFourPenalty() {
        UUID h1 = UUID.randomUUID();
        KozelGameEngine engine = new KozelGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(h1, "Host", 0)));

        // Build deterministic 24-card deck dealt round-robin to seats 0, 1, 2, 3:
        // Round 1 (trick 1) must start with A♦; give A♦ to seat 0, but put Q♣ on seat 1 (Team 1),
        // and 6♣ on seat 2 (Team 0), plus void Diamonds on seats 1 & 2 so they can play trumps on trick 1!
        List<Card> ordered = List.of(
                // Deal pass 1 (seats 0, 1, 2, 3)
                new Card(Suit.DIAMONDS, Rank.ACE),   // seat 0 (Team 0) - leads A♦
                new Card(Suit.CLUBS, Rank.QUEEN),    // seat 1 (Team 1) - plays Q♣ (void in Diamonds!)
                new Card(Suit.CLUBS, Rank.SIX),      // seat 2 (Team 0) - beats Q♣ with 6♣!
                new Card(Suit.DIAMONDS, Rank.SIX),   // seat 3 (Team 1) - follows Diamonds
                // Pass 2
                new Card(Suit.CLUBS, Rank.KING), new Card(Suit.SPADES, Rank.ACE), new Card(Suit.HEARTS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.TEN),
                // Pass 3
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.KING), new Card(Suit.HEARTS, Rank.TEN), new Card(Suit.DIAMONDS, Rank.KING),
                // Pass 4
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.HEARTS, Rank.KING), new Card(Suit.HEARTS, Rank.SIX), new Card(Suit.SPADES, Rank.QUEEN),
                // Pass 5
                new Card(Suit.HEARTS, Rank.QUEEN), new Card(Suit.DIAMONDS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.JACK), new Card(Suit.SPADES, Rank.JACK),
                // Pass 6
                new Card(Suit.HEARTS, Rank.JACK), new Card(Suit.DIAMONDS, Rank.JACK), new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.CLUBS, Rank.TEN)
        );
        assertTrue(engine.startMatchWithDeck(Deck.fromCards(ordered)));
        for (int i = 0; i < KozelGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(KozelPhase.PLAYING, engine.getPhase());

        var players = engine.getMatchPlayersView();
        // Trick 1: seat 0 plays A♦, seat 1 plays Q♣, seat 2 (bot) should choose 6♣, seat 3 plays 6♦
        assertTrue(engine.playCard(players.get(0).getUuid(), new Card(Suit.DIAMONDS, Rank.ACE).getId()));
        assertTrue(engine.playCard(players.get(1).getUuid(), KozelRules.QUEEN_OF_CLUBS.getId()));
        assertTrue(engine.tickBotStep()); // seat 2 is bot holding 6♣ -> must beat enemy Q♣!
        assertEquals(KozelRules.SIX_OF_CLUBS, engine.getCurrentTrickView().get(2).card());
        assertTrue(engine.playCard(players.get(3).getUuid(), new Card(Suit.DIAMONDS, Rank.SIX).getId()));

        assertEquals(KozelPhase.TRICK_PAUSE, engine.getPhase());
        for (int i = 0; i < KozelGameEngine.TRICK_PAUSE_TICKS; i++) {
            engine.tickEngine();
        }

        // Round MUST end immediately (even though players still have 5 cards each!) with +4 penalty to Team 1
        assertEquals(KozelPhase.ROUND_SUMMARY, engine.getPhase());
        assertEquals(0, engine.getTeam0Penalty());
        assertEquals(4, engine.getTeam1Penalty());
        assertEquals(1, engine.getRoundHistoryView().size());
        assertTrue(engine.getRoundHistoryView().get(0).queenClubsCaptured());
    }

    @Test
    void botProtectsAndRationallyDumpsQueenOfClubs() {
        List<KozelPlayerSeatState> players = List.of(
                new KozelPlayerSeatState(UUID.randomUUID(), "P0", 0, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P1", 1, 1),
                new KozelPlayerSeatState(UUID.randomUUID(), "P2", 2, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P3", 3, 1)
        );
        Card qClubs = KozelRules.QUEEN_OF_CLUBS;
        Card sixClubs = KozelRules.SIX_OF_CLUBS;
        Card kClubs = new Card(Suit.CLUBS, Rank.KING);
        Card jHearts = new Card(Suit.HEARTS, Rank.JACK);
        Card qSpades = new Card(Suit.SPADES, Rank.QUEEN);
        Card sixSpades = new Card(Suit.SPADES, Rank.SIX);

        // 1. Leading while 6♣ is still out: bot must NEVER lead Q♣ even with 3+ trumps
        Card leadChoice = KozelBotAI.chooseCard(0, 0,
                List.of(qClubs, qSpades, jHearts, sixSpades), List.of(), players, false);
        assertNotEquals(qClubs, leadChoice, "Bot must not lead Q♣ while 6♣ is unplayed");

        // 2. Following when 6♣ is already in the current trick: bot must NEVER throw Q♣ onto 6♣
        List<KozelTrickCard> trickWithSix = List.of(
                new KozelTrickCard(1, players.get(1).getUuid(), sixClubs)
        );
        Card avoidSix = KozelBotAI.chooseCard(2, 0,
                List.of(qClubs, kClubs), trickWithSix, players, false);
        assertEquals(kClubs, avoidSix, "Bot must play K♣ instead of throwing Q♣ onto 6♣");

        // 3. Following early (not last to act) while 6♣ is still out: must NOT expose Q♣
        List<KozelTrickCard> earlyTrumpTrick = List.of(
                new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.CLUBS, Rank.ACE))
        );
        Card earlyChoice = KozelBotAI.chooseCard(2, 0,
                List.of(qClubs, kClubs), earlyTrumpTrick, players, false);
        assertEquals(kClubs, earlyChoice, "Bot must not expose Q♣ early with players left to act");

        // 4. Last to act (4th player) and 6♣ is NOT in the trick: MUST dump Q♣ safely to neutralize -4 risk!
        List<KozelTrickCard> safeFourthTrick = List.of(
                new KozelTrickCard(0, players.get(0).getUuid(), new Card(Suit.DIAMONDS, Rank.KING)),
                new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.DIAMONDS, Rank.TEN)),
                new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.DIAMONDS, Rank.SIX))
        );
        Card safeDump = KozelBotAI.chooseCard(3, 1,
                List.of(qClubs, kClubs, sixSpades), safeFourthTrick, players, false);
        assertEquals(qClubs, safeDump, "Bot must safely dump Q♣ as 4th player when 6♣ was not played");

        // 5. Even when partner is already winning as 4th player without 6♣, safely dump Q♣ to keep trick & eliminate bomb
        List<KozelTrickCard> partnerWinningFourth = List.of(
                new KozelTrickCard(0, players.get(0).getUuid(), jHearts),
                new KozelTrickCard(1, players.get(1).getUuid(), qSpades),
                new KozelTrickCard(2, players.get(2).getUuid(), kClubs)
        );
        Card dumpOnPartner = KozelBotAI.chooseCard(3, 1,
                List.of(qClubs, new Card(Suit.CLUBS, Rank.TEN)), partnerWinningFourth, players, false);
        assertEquals(qClubs, dumpOnPartner, "Bot should safely cash Q♣ as 4th player on partner's trick");

        // 6. Once 6♣ is already gone in a previous trick, Q♣ is completely safe to lead with 3+ trumps
        Card safeLeadAfterSix = KozelBotAI.chooseCard(0, 0,
                List.of(qClubs, jHearts, kClubs, sixSpades), List.of(), players, true);
        assertEquals(qClubs, safeLeadAfterSix, "Once 6♣ is gone, Q♣ is unbeatable and safe to lead");
    }
}
