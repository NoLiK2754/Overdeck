package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.team.TableTeamSession;
import com.overdeck.core.team.TeamRuleProfile;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    void applyLobbyTeams_rearrangesBotTeammateStrictlyOppositeHuman() {
        UUID h1 = UUID.randomUUID();
        KozelGameEngine engine = new KozelGameEngine(new Random(99));
        // Human sits at slot 4 (SSW)
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(h1, "Host", 4)));

        UUID botSteve = BotIdentityRegistry.getBotInfo(0, 0).uuid();
        UUID botAlex = BotIdentityRegistry.getBotInfo(1, 1).uuid();
        UUID botVillager = BotIdentityRegistry.getBotInfo(2, 2).uuid();

        // Put Bot Steve on Host's team (Team 0); Alex & Villager on Team 1
        TableTeamSession session = new TableTeamSession();
        List<UUID> participants = List.of(h1, botSteve, botAlex, botVillager);
        session.syncParticipants(participants, TeamRuleProfile.TWO_VS_TWO);
        session.movePlayerToTeam(h1, 0, TeamRuleProfile.TWO_VS_TWO);
        session.movePlayerToTeam(botSteve, 0, TeamRuleProfile.TWO_VS_TWO);
        session.movePlayerToTeam(botAlex, 1, TeamRuleProfile.TWO_VS_TWO);
        session.movePlayerToTeam(botVillager, 1, TeamRuleProfile.TWO_VS_TWO);

        engine.applyLobbyTeams(session.buildSnapshot(participants, TeamRuleProfile.TWO_VS_TWO));
        Map<UUID, Integer> slots1 = new HashMap<>();
        for (SeatPlayerInfo p : engine.getCurrentlySeatedView()) {
            slots1.put(p.uuid(), p.chairSlotIndex());
        }
        assertEquals(4, slots1.get(h1), "Human must stay on chair 4");
        assertEquals(1, slots1.get(botSteve), "Bot teammate Steve must sit strictly opposite slot 4 -> slot 1");

        // Now swap teammate to Bot Villager -> Bot Villager moves to slot 1 automatically!
        session.movePlayerToTeam(botSteve, 1, TeamRuleProfile.TWO_VS_TWO);
        session.movePlayerToTeam(botVillager, 0, TeamRuleProfile.TWO_VS_TWO);
        engine.applyLobbyTeams(session.buildSnapshot(participants, TeamRuleProfile.TWO_VS_TWO));

        Map<UUID, Integer> slots2 = new HashMap<>();
        for (SeatPlayerInfo p : engine.getCurrentlySeatedView()) {
            slots2.put(p.uuid(), p.chairSlotIndex());
        }
        assertEquals(4, slots2.get(h1));
        assertEquals(1, slots2.get(botVillager), "New bot teammate Villager must move strictly opposite slot 4 -> slot 1");
        assertTrue(engine.startGame(h1));
        // Confirm match players alternate strictly clockwise: Team 1, Team 0, Team 1, Team 0
        List<KozelPlayerSeatState> mp = engine.getMatchPlayersView();
        assertEquals(4, mp.size());
        assertEquals(mp.get(0).getTeamIndex(), mp.get(2).getTeamIndex());
        assertEquals(mp.get(1).getTeamIndex(), mp.get(3).getTeamIndex());
        assertNotEquals(mp.get(0).getTeamIndex(), mp.get(1).getTeamIndex());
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

    @Test
    void botFeedsHighPointsToWinningPartnerAndDumpsMinimumToWinningOpponents() {
        List<KozelPlayerSeatState> players = List.of(
                new KozelPlayerSeatState(UUID.randomUUID(), "P0", 0, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P1", 1, 1),
                new KozelPlayerSeatState(UUID.randomUUID(), "P2", 2, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P3", 3, 1)
        );

        // 1. Partner winning as 4th player -> feed A♣ (11 pts) over K♦ (4) and 6♦ (0)
        List<KozelTrickCard> partnerWinningTrick = List.of(
                new KozelTrickCard(0, players.get(0).getUuid(), new Card(Suit.SPADES, Rank.SIX)),
                new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.SPADES, Rank.QUEEN)),
                new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.SPADES, Rank.KING))
        );
        Card feedAceClubs = KozelBotAI.chooseCard(3, 1,
                List.of(new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.KING), new Card(Suit.DIAMONDS, Rank.SIX)),
                partnerWinningTrick, List.of(), players, false);
        assertEquals(new Card(Suit.CLUBS, Rank.ACE), feedAceClubs,
                "Bot must maximize trick points by feeding A♣ (11 pts) onto partner's winning trick");

        // 2. Partner winning as 4th player (void in led suit) with A♥, K♦, 6♦ -> feed A♥ (11 pts)
        Card feedAceHearts = KozelBotAI.chooseCard(3, 1,
                List.of(new Card(Suit.HEARTS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.KING), new Card(Suit.DIAMONDS, Rank.SIX)),
                partnerWinningTrick, List.of(), players, false);
        assertEquals(new Card(Suit.HEARTS, Rank.ACE), feedAceHearts,
                "Bot must feed A♥ (11 pts) when partner is guaranteed to win the trick");

        // 3. Partner winning as 3rd player with J♦, and opponent #3 is KNOWN void in trumps from earlier trick!
        List<List<KozelTrickCard>> prevWithOpp3VoidTrump = List.of(
                List.of(
                        new KozelTrickCard(0, players.get(0).getUuid(), new Card(Suit.CLUBS, Rank.SIX)),
                        new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.CLUBS, Rank.KING)),
                        new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.HEARTS, Rank.JACK)),
                        new KozelTrickCard(3, players.get(3).getUuid(), new Card(Suit.DIAMONDS, Rank.SIX)) // seat 3 void in trump!
                )
        );
        List<KozelTrickCard> partnerLeadsJack = List.of(
                new KozelTrickCard(0, players.get(0).getUuid(), new Card(Suit.DIAMONDS, Rank.JACK)),
                new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.DIAMONDS, Rank.SIX))
        );
        Card feedWithVoidInfo = KozelBotAI.chooseCard(2, 0,
                List.of(new Card(Suit.HEARTS, Rank.TEN), new Card(Suit.HEARTS, Rank.SIX)),
                partnerLeadsJack, prevWithOpp3VoidTrump, players, true);
        assertEquals(new Card(Suit.HEARTS, Rank.TEN), feedWithVoidInfo,
                "Bot must recognize opponent #3 is void in trumps and feed 10♥ (10 pts) to partner's J♦");

        // 4. Opponents winning -> throw 0-point 6♥ instead of K/10/A
        List<KozelTrickCard> enemyWinningTrick = List.of(
                new KozelTrickCard(0, players.get(0).getUuid(), new Card(Suit.SPADES, Rank.QUEEN)),
                new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.CLUBS, Rank.KING)),
                new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.HEARTS, Rank.ACE))
        );
        Card minDiscard = KozelBotAI.chooseCard(3, 1,
                List.of(new Card(Suit.DIAMONDS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.TEN),
                        new Card(Suit.DIAMONDS, Rank.KING), new Card(Suit.DIAMONDS, Rank.SIX)),
                enemyWinningTrick, List.of(), players, false);
        assertEquals(new Card(Suit.DIAMONDS, Rank.SIX), minDiscard,
                "Bot must throw 0-point 6♦ when opponents take the trick");

        // 5. Opponent wins with unbeatable 6♣ and bot must follow trumps with [Q♠ (3 pts, power 10), K♣ (4 pts, power 1), 10♣ (10 pts)]:
        //    must preserve strong Q♠ and avoid giving 10♣ -> throw K♣!
        List<KozelTrickCard> enemySixClubsTrick = List.of(
                new KozelTrickCard(0, players.get(0).getUuid(), KozelRules.SIX_OF_CLUBS),
                new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.DIAMONDS, Rank.JACK)),
                new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.HEARTS, Rank.TEN))
        );
        Card preserveQueen = KozelBotAI.chooseCard(3, 1,
                List.of(new Card(Suit.SPADES, Rank.QUEEN), new Card(Suit.CLUBS, Rank.KING), new Card(Suit.CLUBS, Rank.TEN)),
                enemySixClubsTrick, List.of(), players, true);
        assertEquals(new Card(Suit.CLUBS, Rank.KING), preserveQueen,
                "Bot must discard K♣ instead of sacrificing Q♠ or donating 10♣ to unbeatable 6♣");

        // 6. Opponent wins with Q♠, bot is void holding [A♥ (11), 10♦ (10), J♦ (2)] -> dump J♦ (2 pts) instead of 10-11 pts!
        Card avoidDonatingTen = KozelBotAI.chooseCard(3, 1,
                List.of(new Card(Suit.HEARTS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.TEN), new Card(Suit.DIAMONDS, Rank.JACK)),
                enemyWinningTrick, List.of(), players, false);
        assertEquals(new Card(Suit.DIAMONDS, Rank.JACK), avoidDonatingTen,
                "Bot must not donate 10 or Ace to opponents when low-point J♦ is available");
    }

    @Test
    void botOptimizesLastSeatRuffCardCountingLeadsAndScoreThresholds() {
        List<KozelPlayerSeatState> players = List.of(
                new KozelPlayerSeatState(UUID.randomUUID(), "P0", 0, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P1", 1, 1),
                new KozelPlayerSeatState(UUID.randomUUID(), "P2", 2, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P3", 3, 1)
        );

        // 1. 4th to act on a 14-point enemy trick (K♠ + 10♠), void in Spades with [A♣, K♣, J♦, 6♥]:
        //    must ruff with A♣ to win the trick AND safely bank 11 vulnerable trump points (25 pts total)!
        List<KozelTrickCard> fatEnemyTrick = List.of(
                new KozelTrickCard(0, players.get(0).getUuid(), new Card(Suit.SPADES, Rank.KING)),
                new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.SPADES, Rank.SIX)),
                new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.SPADES, Rank.TEN))
        );
        Card optimalRuff = KozelBotAI.chooseCard(3, 1,
                List.of(new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.CLUBS, Rank.KING),
                        new Card(Suit.DIAMONDS, Rank.JACK), new Card(Suit.HEARTS, Rank.SIX)),
                fatEnemyTrick, List.of(), players, false);
        assertEquals(new Card(Suit.CLUBS, Rank.ACE), optimalRuff,
                "4th-seat bot should win fat enemy trick with A♣ to bank 25 points safely");

        // 2. Leading when enemy #1 is KNOWN void in Spades (and still has trumps):
        //    must NOT blindly lead A♠ into enemy ruff when safe 6♥ is available!
        List<List<KozelTrickCard>> enemyVoidSpades = List.of(
                List.of(
                        new KozelTrickCard(0, players.get(0).getUuid(), new Card(Suit.SPADES, Rank.KING)),
                        new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.DIAMONDS, Rank.JACK)), // seat 1 trumped Spades -> void in ♠!
                        new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.SPADES, Rank.SIX)),
                        new KozelTrickCard(3, players.get(3).getUuid(), new Card(Suit.SPADES, Rank.TEN))
                )
        );
        Card safeLead = KozelBotAI.chooseCard(0, 0,
                List.of(new Card(Suit.SPADES, Rank.ACE), new Card(Suit.HEARTS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(), enemyVoidSpades, players, false);
        assertEquals(new Card(Suit.HEARTS, Rank.SIX), safeLead,
                "Bot must avoid leading A♠ into an opponent known to be void in Spades");

        // 3. Leading boss 10♥ when A♥ is gone and both opponents are known void in trumps:
        //    must cash guaranteed 10♥!
        List<List<KozelTrickCard>> noEnemyTrumpsAndAceHeartsGone = List.of(
                List.of(
                        new KozelTrickCard(0, players.get(0).getUuid(), KozelRules.SIX_OF_CLUBS),
                        new KozelTrickCard(1, players.get(1).getUuid(), new Card(Suit.HEARTS, Rank.ACE)), // void trump + A♥ gone
                        new KozelTrickCard(2, players.get(2).getUuid(), new Card(Suit.CLUBS, Rank.KING)),
                        new KozelTrickCard(3, players.get(3).getUuid(), new Card(Suit.DIAMONDS, Rank.SIX)) // void trump
                )
        );
        Card cashBossTen = KozelBotAI.chooseCard(0, 0,
                List.of(new Card(Suit.HEARTS, Rank.TEN), new Card(Suit.DIAMONDS, Rank.KING), new Card(Suit.SPADES, Rank.SIX)),
                List.of(), noEnemyTrumpsAndAceHeartsGone, players, true);
        assertEquals(new Card(Suit.HEARTS, Rank.TEN), cashBossTen,
                "Bot must cash boss 10♥ when A♥ is played and opponents have no trumps");

        // 4. Score threshold awareness: team has 54 points, enemy wins an 8-point trick (54 + 8 + 3 = 65 >= 61):
        //    even in 2nd/3rd seat, bot should spend Q♠ to clinch the 61-point round win!
        List<KozelPlayerSeatState> nearWinPlayers = List.of(
                new KozelPlayerSeatState(UUID.randomUUID(), "P0", 0, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P1", 1, 1),
                new KozelPlayerSeatState(UUID.randomUUID(), "P2", 2, 0),
                new KozelPlayerSeatState(UUID.randomUUID(), "P3", 3, 1)
        );
        nearWinPlayers.get(1).addTrick(54); // Team 1 has 54 pts
        nearWinPlayers.get(0).addTrick(40); // Team 0 has 40 pts
        List<KozelTrickCard> clinchTrick = List.of(
                new KozelTrickCard(0, nearWinPlayers.get(0).getUuid(), new Card(Suit.SPADES, Rank.KING)),
                new KozelTrickCard(1, nearWinPlayers.get(1).getUuid(), new Card(Suit.SPADES, Rank.SIX)),
                new KozelTrickCard(2, nearWinPlayers.get(2).getUuid(), new Card(Suit.CLUBS, Rank.KING))
        );
        Card clinchChoice = KozelBotAI.chooseCard(3, 1,
                List.of(new Card(Suit.SPADES, Rank.QUEEN), new Card(Suit.HEARTS, Rank.SIX)),
                clinchTrick, List.of(), nearWinPlayers, false);
        assertEquals(new Card(Suit.SPADES, Rank.QUEEN), clinchChoice,
                "Bot must spend Q♠ when winning the trick clinches 61+ points");

        // 5. Smart bot team decisively outperforms naive legal-card team across 300 simulated rounds
        Random rng = new Random(20270101L);
        int smartTotalPts = 0;
        int naiveTotalPts = 0;
        int smartRoundWins = 0;
        int naiveRoundWins = 0;
        int smartPenaltyDealt = 0;
        int naivePenaltyDealt = 0;
        int rounds = 300;

        for (int r = 0; r < rounds; r++) {
            List<KozelPlayerSeatState> simPlayers = List.of(
                    new KozelPlayerSeatState(UUID.randomUUID(), "S0", 0, 0),
                    new KozelPlayerSeatState(UUID.randomUUID(), "N1", 1, 1),
                    new KozelPlayerSeatState(UUID.randomUUID(), "S2", 2, 0),
                    new KozelPlayerSeatState(UUID.randomUUID(), "N3", 3, 1)
            );
            List<List<Card>> hands = List.of(new java.util.ArrayList<>(), new java.util.ArrayList<>(),
                    new java.util.ArrayList<>(), new java.util.ArrayList<>());
            for (int attempt = 0; attempt < 50; attempt++) {
                hands.forEach(List::clear);
                Deck deck = KozelRules.buildDeck24();
                deck.shuffle(rng);
                for (int c = 0; c < KozelRules.HAND_SIZE; c++) {
                    for (int p = 0; p < KozelRules.PLAYER_COUNT; p++) {
                        hands.get(p).add(deck.draw());
                    }
                }
                if (!KozelRules.shouldRedeal(hands)) break;
            }
            for (int p = 0; p < 4; p++) {
                simPlayers.get(p).getHand().addAll(hands.get(p));
            }
            int leadSeat = r % 4;
            long roundMemorySeed = rng.nextLong();
            boolean sixGone = false;
            boolean abortedByQueenCapture = false;
            List<List<KozelTrickCard>> completed = new java.util.ArrayList<>();

            for (int t = 0; t < KozelRules.HAND_SIZE; t++) {
                List<KozelTrickCard> trick = new java.util.ArrayList<>(4);
                for (int step = 0; step < 4; step++) {
                    int seat = (leadSeat + step) % 4;
                    KozelPlayerSeatState ps = simPlayers.get(seat);
                    Card chosen;
                    if (ps.getTeamIndex() == 0) {
                        chosen = KozelBotAI.chooseCard(seat, 0, ps.getHandView(), trick, completed,
                                simPlayers, sixGone, roundMemorySeed);
                    } else {
                        // Naive baseline: picks first legal card (lowest-effort play)
                        Card lead = trick.isEmpty() ? null : trick.get(0).card();
                        List<Card> legal = KozelRules.getLegalPlays(ps.getHandView(), lead);
                        chosen = legal.get(0);
                    }
                    assertNotNull(chosen);
                    assertTrue(KozelRules.isLegalPlay(chosen, ps.getHandView(), trick.isEmpty() ? null : trick.get(0).card()));
                    ps.getHand().remove(chosen);
                    trick.add(new KozelTrickCard(seat, ps.getUuid(), chosen));
                }
                boolean hasSix = trick.stream().anyMatch(tc -> KozelRules.SIX_OF_CLUBS.equals(tc.card()));
                boolean hasQueen = trick.stream().anyMatch(tc -> KozelRules.QUEEN_OF_CLUBS.equals(tc.card()));
                if (hasSix) sixGone = true;
                int pts = KozelRules.trickPoints(trick);
                KozelTrickCard w = KozelRules.determineTrickWinner(trick);
                simPlayers.get(w.seatIndex()).addTrick(pts);
                leadSeat = w.seatIndex();
                completed.add(List.copyOf(trick));
                if (hasSix && hasQueen) {
                    int qTeam = trick.stream()
                            .filter(tc -> KozelRules.QUEEN_OF_CLUBS.equals(tc.card()))
                            .findFirst().orElseThrow().seatIndex() % 2;
                    if (qTeam == 1) {
                        smartRoundWins++;
                        smartPenaltyDealt += KozelRules.QUEEN_CLUBS_CAPTURE_PENALTY;
                    } else {
                        naiveRoundWins++;
                        naivePenaltyDealt += KozelRules.QUEEN_CLUBS_CAPTURE_PENALTY;
                    }
                    abortedByQueenCapture = true;
                    break;
                }
            }
            if (!abortedByQueenCapture) {
                int t0 = simPlayers.get(0).getPointsWon() + simPlayers.get(2).getPointsWon();
                int t1 = simPlayers.get(1).getPointsWon() + simPlayers.get(3).getPointsWon();
                int tr0 = simPlayers.get(0).getTricksWon() + simPlayers.get(2).getTricksWon();
                int tr1 = simPlayers.get(1).getTricksWon() + simPlayers.get(3).getTricksWon();
                assertEquals(120, t0 + t1);
                smartTotalPts += t0;
                naiveTotalPts += t1;
                KozelRules.RoundOutcome out = KozelRules.scoreRound(t0, t1, tr0, tr1, 0);
                if (!out.draw()) {
                    if (out.winningTeam() == 0) {
                        smartRoundWins++;
                        smartPenaltyDealt += out.appliedPenalty();
                    } else {
                        naiveRoundWins++;
                        naivePenaltyDealt += out.appliedPenalty();
                    }
                }
            }
        }
        assertTrue(smartTotalPts > naiveTotalPts * 1.35,
                "Smart Kozel bots should decisively outscore naive baseline (" + smartTotalPts + " vs " + naiveTotalPts + ")");
        assertTrue(smartRoundWins > naiveRoundWins * 1.8,
                "Smart Kozel bots should win far more rounds (" + smartRoundWins + " vs " + naiveRoundWins + ")");
        assertTrue(smartPenaltyDealt > naivePenaltyDealt * 2.0,
                "Smart Kozel bots should deal over 2x more penalty eyes (" + smartPenaltyDealt + " vs " + naivePenaltyDealt + ")");
    }

    @Test
    void botMemoryIsBoundedAndHasReasonableForgetfulness() {
        UUID u0 = UUID.randomUUID();
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();

        // 5 completed tricks = 20 played cards (including 6♣ in trick 0 and Q♣ in trick 1)
        List<List<KozelTrickCard>> fiveTricks = List.of(
                List.of(
                        new KozelTrickCard(0, u0, KozelRules.SIX_OF_CLUBS),
                        new KozelTrickCard(1, u1, new Card(Suit.SPADES, Rank.SIX)),
                        new KozelTrickCard(2, u2, new Card(Suit.HEARTS, Rank.ACE)),
                        new KozelTrickCard(3, u3, new Card(Suit.DIAMONDS, Rank.KING))
                ),
                List.of(
                        new KozelTrickCard(0, u0, KozelRules.QUEEN_OF_CLUBS),
                        new KozelTrickCard(1, u1, new Card(Suit.DIAMONDS, Rank.TEN)),
                        new KozelTrickCard(2, u2, new Card(Suit.HEARTS, Rank.SIX)),
                        new KozelTrickCard(3, u3, new Card(Suit.SPADES, Rank.JACK))
                ),
                List.of(
                        new KozelTrickCard(0, u0, new Card(Suit.SPADES, Rank.ACE)),
                        new KozelTrickCard(1, u1, new Card(Suit.SPADES, Rank.KING)),
                        new KozelTrickCard(2, u2, new Card(Suit.SPADES, Rank.TEN)),
                        new KozelTrickCard(3, u3, new Card(Suit.DIAMONDS, Rank.SIX))
                ),
                List.of(
                        new KozelTrickCard(0, u0, new Card(Suit.HEARTS, Rank.QUEEN)),
                        new KozelTrickCard(1, u1, new Card(Suit.HEARTS, Rank.JACK)),
                        new KozelTrickCard(2, u2, new Card(Suit.CLUBS, Rank.KING)),
                        new KozelTrickCard(3, u3, new Card(Suit.CLUBS, Rank.TEN))
                ),
                List.of(
                        new KozelTrickCard(0, u0, new Card(Suit.DIAMONDS, Rank.ACE)),
                        new KozelTrickCard(1, u1, new Card(Suit.DIAMONDS, Rank.QUEEN)),
                        new KozelTrickCard(2, u2, new Card(Suit.CLUBS, Rank.JACK)),
                        new KozelTrickCard(3, u3, new Card(Suit.HEARTS, Rank.KING))
                )
        );

        int highRemembered = 0; // A♠ in trick 2 (age 1 when 4 tricks done)
        int lowRemembered = 0;  // 6♦ in trick 2 (age 1 when 4 tricks done)
        List<List<KozelTrickCard>> firstFour = fiveTricks.subList(0, 4);
        List<List<KozelTrickCard>> firstThree = fiveTricks.subList(0, 3);
        Card highCard = new Card(Suit.SPADES, Rank.ACE);
        Card lowCard = new Card(Suit.DIAMONDS, Rank.SIX);
        Card trick0Low = new Card(Suit.SPADES, Rank.SIX);

        for (long seed = 1; seed <= 200; seed++) {
            var mem5 = KozelBotAI.computeRememberedPastCards(1, fiveTricks, seed);
            // Strictly capped at MAX_REMEMBERED_PAST_CARDS (10 out of 20)
            assertTrue(mem5.size() <= KozelBotAI.MAX_REMEMBERED_PAST_CARDS,
                    "Bot must never remember more than MAX_REMEMBERED_PAST_CARDS past cards");
            // Landmark cards 6♣ & Q♣ and the immediately preceding trick (trick 4) are always remembered
            assertTrue(mem5.contains(KozelRules.SIX_OF_CLUBS));
            assertTrue(mem5.contains(KozelRules.QUEEN_OF_CLUBS));
            for (KozelTrickCard tc : fiveTricks.get(4)) {
                assertTrue(mem5.contains(tc.card()), "Most recent completed trick must always be remembered");
            }

            // Monotonicity: if trick0Low was already forgotten at trick 3, it stays forgotten at trick 4
            var mem3 = KozelBotAI.computeRememberedPastCards(1, firstThree, seed);
            var mem4 = KozelBotAI.computeRememberedPastCards(1, firstFour, seed);
            if (!mem3.contains(trick0Low)) {
                assertFalse(mem4.contains(trick0Low), "Forgotten card must not mysteriously reappear later");
            }

            if (mem4.contains(highCard)) highRemembered++;
            if (mem4.contains(lowCard)) lowRemembered++;
        }

        // Reasonable forgetfulness: neither 0% nor 100%, and high cards are remembered better than low cards
        assertTrue(highRemembered > 120 && highRemembered < 195,
                "High-salience older card should be remembered ~82% of the time, got " + highRemembered + "/200");
        assertTrue(lowRemembered > 90 && lowRemembered < 170,
                "Low-salience older card should be remembered ~65% of the time, got " + lowRemembered + "/200");
        assertTrue(highRemembered > lowRemembered,
                "Bots should remember Aces/10s/Queens more reliably than 6s/Ks/Js");
    }

    @Test
    void getSeatIndexForPlayerReturnsChairSlotIndexAndPausedLeaverIsDetected() {
        KozelGameEngine engine = new KozelGameEngine();
        UUID human = UUID.randomUUID();
        // Place human explicitly on physical chair slot 4 (not 0) with 3 bots
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(human, "Alice", 4)));
        engine.setLobbyBotCount(3);
        assertTrue(engine.handleAction(human, KozelAction.simple(KozelAction.ActionType.START_GAME)));

        // Must return physical chair slot 4, not list index 0 (otherwise hover animates bot at slot 0)
        assertEquals(4, engine.getSeatIndexForPlayer(human));

        // When human stands up, match pauses and snapshot marks them as pausedLeaverViewer with slot 4
        engine.syncSeatedPlayers(List.of());
        KozelClientSnapshot snap = engine.buildSnapshotFor(human);
        assertTrue(snap.isPaused());
        assertTrue(snap.isPausedLeaverViewer());
        assertEquals(4, snap.pausedLeaverSeatIndex());

        // An unrelated outsider is a true spectator, not a paused leaver
        UUID outsider = UUID.randomUUID();
        KozelClientSnapshot outsiderSnap = engine.buildSnapshotFor(outsider);
        assertTrue(outsiderSnap.spectator());
        assertFalse(outsiderSnap.isPausedLeaverViewer());
        assertEquals(-1, outsiderSnap.pausedLeaverSeatIndex());
    }
}
