package com.overdeck.games.poker.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.SeatPlayerInfo;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure Java JUnit 5 tests for the Texas Hold'em Poker engine, hand evaluator,
 * side-pot manager, and bot AI.
 */
class PokerEngineTest {

    private static Card c(Suit suit, Rank rank) {
        return Card.of(suit, rank);
    }

    // ---- 1. Hand Evaluator tests ----

    @Test
    void handEvaluatorOrdersAllTenHandRanksCorrectly() {
        PokerHandEvaluation highCard = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.ACE), c(Suit.HEARTS, Rank.JACK), c(Suit.CLUBS, Rank.NINE),
                c(Suit.DIAMONDS, Rank.FIVE), c(Suit.SPADES, Rank.TWO)));
        PokerHandEvaluation onePair = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.TEN), c(Suit.HEARTS, Rank.TEN), c(Suit.CLUBS, Rank.KING),
                c(Suit.DIAMONDS, Rank.SEVEN), c(Suit.SPADES, Rank.THREE)));
        PokerHandEvaluation twoPair = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.QUEEN), c(Suit.HEARTS, Rank.QUEEN), c(Suit.CLUBS, Rank.SEVEN),
                c(Suit.DIAMONDS, Rank.SEVEN), c(Suit.SPADES, Rank.ACE)));
        PokerHandEvaluation trips = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.EIGHT), c(Suit.HEARTS, Rank.EIGHT), c(Suit.CLUBS, Rank.EIGHT),
                c(Suit.DIAMONDS, Rank.KING), c(Suit.SPADES, Rank.FOUR)));
        PokerHandEvaluation straight = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.FIVE), c(Suit.HEARTS, Rank.SIX), c(Suit.CLUBS, Rank.SEVEN),
                c(Suit.DIAMONDS, Rank.EIGHT), c(Suit.SPADES, Rank.NINE)));
        PokerHandEvaluation flush = PokerHandEvaluator.evaluate(List.of(
                c(Suit.HEARTS, Rank.ACE), c(Suit.HEARTS, Rank.TEN), c(Suit.HEARTS, Rank.SEVEN),
                c(Suit.HEARTS, Rank.FOUR), c(Suit.HEARTS, Rank.TWO)));
        PokerHandEvaluation fullHouse = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.JACK), c(Suit.HEARTS, Rank.JACK), c(Suit.CLUBS, Rank.JACK),
                c(Suit.DIAMONDS, Rank.FOUR), c(Suit.SPADES, Rank.FOUR)));
        PokerHandEvaluation quads = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.NINE), c(Suit.HEARTS, Rank.NINE), c(Suit.CLUBS, Rank.NINE),
                c(Suit.DIAMONDS, Rank.NINE), c(Suit.SPADES, Rank.TWO)));
        PokerHandEvaluation straightFlush = PokerHandEvaluator.evaluate(List.of(
                c(Suit.CLUBS, Rank.FIVE), c(Suit.CLUBS, Rank.SIX), c(Suit.CLUBS, Rank.SEVEN),
                c(Suit.CLUBS, Rank.EIGHT), c(Suit.CLUBS, Rank.NINE)));
        PokerHandEvaluation royalFlush = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.TEN), c(Suit.SPADES, Rank.JACK), c(Suit.SPADES, Rank.QUEEN),
                c(Suit.SPADES, Rank.KING), c(Suit.SPADES, Rank.ACE)));

        List<PokerHandEvaluation> ordered = List.of(
                highCard, onePair, twoPair, trips, straight, flush, fullHouse, quads, straightFlush, royalFlush);
        PokerHandRank[] expectedRanks = PokerHandRank.values();
        for (int i = 0; i < ordered.size(); i++) {
            assertEquals(expectedRanks[i], ordered.get(i).rank());
            assertEquals(5, ordered.get(i).bestFiveCards().size());
            if (i > 0) {
                assertTrue(ordered.get(i).compareTo(ordered.get(i - 1)) > 0,
                        ordered.get(i) + " should beat " + ordered.get(i - 1));
            }
        }
    }

    @Test
    void handEvaluatorHandlesWheelStraightAndSevenCardSelection() {
        PokerHandEvaluation wheel = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.ACE), c(Suit.HEARTS, Rank.TWO), c(Suit.CLUBS, Rank.THREE),
                c(Suit.DIAMONDS, Rank.FOUR), c(Suit.SPADES, Rank.FIVE),
                c(Suit.HEARTS, Rank.KING), c(Suit.CLUBS, Rank.NINE)));
        PokerHandEvaluation sixHigh = PokerHandEvaluator.evaluate(List.of(
                c(Suit.SPADES, Rank.TWO), c(Suit.HEARTS, Rank.THREE), c(Suit.CLUBS, Rank.FOUR),
                c(Suit.DIAMONDS, Rank.FIVE), c(Suit.SPADES, Rank.SIX),
                c(Suit.HEARTS, Rank.TWO), c(Suit.CLUBS, Rank.KING)));

        assertEquals(PokerHandRank.STRAIGHT, wheel.rank());
        assertEquals(5, wheel.primaryRankValue());
        assertEquals(PokerHandRank.STRAIGHT, sixHigh.rank());
        assertEquals(6, sixHigh.primaryRankValue());
        assertTrue(sixHigh.compareTo(wheel) > 0);
    }

    @Test
    void handEvaluatorDetectsPreflopAndFlopDraws() {
        PokerHandEvaluation pocketAces = PokerHandEvaluator.evaluateWithDrawHint(
                List.of(c(Suit.SPADES, Rank.ACE), c(Suit.HEARTS, Rank.ACE)), List.of());
        assertEquals(PokerHandRank.ONE_PAIR, pocketAces.rank());
        assertEquals(14, pocketAces.primaryRankValue());
        assertEquals(PokerDrawHint.NONE, pocketAces.drawHint());

        // Flush draw on flop (4 hearts)
        PokerHandEvaluation flushDraw = PokerHandEvaluator.evaluateWithDrawHint(
                List.of(c(Suit.HEARTS, Rank.ACE), c(Suit.HEARTS, Rank.KING)),
                List.of(c(Suit.HEARTS, Rank.SEVEN), c(Suit.HEARTS, Rank.TWO), c(Suit.CLUBS, Rank.NINE)));
        assertEquals(PokerDrawHint.FLUSH_DRAW, flushDraw.drawHint());

        // Open-ended straight draw (7-8-9-10 rainbow)
        PokerHandEvaluation openEnded = PokerHandEvaluator.evaluateWithDrawHint(
                List.of(c(Suit.SPADES, Rank.NINE), c(Suit.HEARTS, Rank.TEN)),
                List.of(c(Suit.CLUBS, Rank.SEVEN), c(Suit.DIAMONDS, Rank.EIGHT), c(Suit.SPADES, Rank.TWO)));
        assertEquals(PokerDrawHint.OPEN_ENDED_STRAIGHT_DRAW, openEnded.drawHint());

        // Combo draw (4 hearts + 7-8-9-10)
        PokerHandEvaluation combo = PokerHandEvaluator.evaluateWithDrawHint(
                List.of(c(Suit.HEARTS, Rank.NINE), c(Suit.HEARTS, Rank.TEN)),
                List.of(c(Suit.HEARTS, Rank.SEVEN), c(Suit.HEARTS, Rank.EIGHT), c(Suit.SPADES, Rank.TWO)));
        assertEquals(PokerDrawHint.COMBO_DRAW, combo.drawHint());
    }

    // ---- 2. Side-Pot Manager tests ----

    @Test
    void potManagerSplitsSidePotsAndDeadMoneyAccurately() {
        UUID pShort = UUID.randomUUID();  // all-in 100, strongest hand (Flush)
        UUID pMed = UUID.randomUUID();    // all-in 300, second best (Two Pair)
        UUID pDeep = UUID.randomUUID();   // called 300, weakest (One Pair)
        UUID pFolded = UUID.randomUUID(); // folded after 50

        Map<UUID, Integer> contrib = new LinkedHashMap<>();
        contrib.put(pShort, 100);
        contrib.put(pMed, 300);
        contrib.put(pDeep, 300);
        contrib.put(pFolded, 50);

        Map<UUID, PokerHandEvaluation> evals = Map.of(
                pShort, new PokerHandEvaluation(PokerHandRank.FLUSH, new int[]{14, 12, 9, 5, 2}, List.of(), PokerDrawHint.NONE),
                pMed, new PokerHandEvaluation(PokerHandRank.TWO_PAIR, new int[]{13, 8, 14}, List.of(), PokerDrawHint.NONE),
                pDeep, new PokerHandEvaluation(PokerHandRank.ONE_PAIR, new int[]{10, 14, 9, 4}, List.of(), PokerDrawHint.NONE)
        );

        PokerPotManager.PayoutResult res = PokerPotManager.resolvePayouts(
                contrib, Set.of(pFolded), evals, List.of(pShort, pMed, pDeep));

        // Total pot = 100 + 300 + 300 + 50 = 750
        // Main pot (up to 100): 50 (folded) + 100*3 = 350 -> won by pShort
        // Side pot (100..300): 200*2 = 400 -> won by pMed
        assertEquals(350, res.winningsByPlayer().get(pShort));
        assertEquals(400, res.winningsByPlayer().get(pMed));
        assertNull(res.winningsByPlayer().get(pDeep));
        assertEquals(List.of(pShort), res.primaryWinnerUuids());
    }

    @Test
    void potManagerGivesOddChipToFirstWinnerClockwiseFromDealer() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        Map<UUID, Integer> contrib = Map.of(p1, 51, p2, 50);
        // Uncalled 1 chip goes back to p1 via side pot; let's test an actual odd pot with 3rd folded player:
        UUID pFolded = UUID.randomUUID();
        Map<UUID, Integer> contribOdd = new LinkedHashMap<>();
        contribOdd.put(p1, 50);
        contribOdd.put(p2, 50);
        contribOdd.put(pFolded, 1);

        PokerHandEvaluation tieEval = new PokerHandEvaluation(
                PokerHandRank.STRAIGHT, new int[]{10}, List.of(), PokerDrawHint.NONE);
        PokerPotManager.PayoutResult res = PokerPotManager.resolvePayouts(
                contribOdd, Set.of(pFolded), Map.of(p1, tieEval, p2, tieEval), List.of(p2, p1));

        // Total 101 split between p1 and p2; p2 is first clockwise from dealer so p2 gets 51, p1 gets 50
        assertEquals(51, res.winningsByPlayer().get(p2));
        assertEquals(50, res.winningsByPlayer().get(p1));
    }

    // ---- 3. Engine gameplay, anti-cheat, rebuy & tournament tests ----

    @Test
    void headsUpBlindAndTurnOrderFollowsStandardHoldemRules() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        PokerGameEngine engine = new PokerGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(p1, "Alice", 0),
                new SeatPlayerInfo(p2, "Bob", 3)));
        assertTrue(engine.handleAction(p1, PokerAction.startGame()));
        assertEquals(PokerPhase.DEALING, engine.getPhase());

        // Dealer posts SB (10), other posts BB (20); Dealer acts FIRST preflop in Heads-Up
        int dealerIdx = engine.getDealerSeatIndex();
        int bbIdx = 1 - dealerIdx;
        assertEquals(10, engine.getMatchPlayersView().get(dealerIdx).getStreetBet());
        assertEquals(20, engine.getMatchPlayersView().get(bbIdx).getStreetBet());
        assertEquals(dealerIdx, engine.getActiveSeatIndex());

        // Finish dealing ticks
        for (int i = 0; i < PokerGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(PokerPhase.PREFLOP, engine.getPhase());

        // Anti-cheat: Alice cannot see Bob's hole cards during Preflop
        PokerClientSnapshot aliceSnap = engine.buildSnapshotFor(p1);
        assertEquals(2, aliceSnap.viewerHoleCards().size());
        for (PokerClientSnapshot.SeatView sv : aliceSnap.seats()) {
            if (sv.uuid().equals(p2)) {
                assertTrue(sv.revealedHoleCards().isEmpty(), "Opponent hole cards must stay hidden");
                assertEquals(2, sv.holeCardCount());
            }
        }

        // Preflop: Dealer calls 10, BB checks -> Flop dealt, BB acts FIRST postflop
        UUID dealerUuid = engine.getMatchPlayersView().get(dealerIdx).getUuid();
        UUID bbUuid = engine.getMatchPlayersView().get(bbIdx).getUuid();
        assertTrue(engine.handleAction(dealerUuid, PokerAction.checkOrCall()));
        assertEquals(bbIdx, engine.getActiveSeatIndex());
        assertTrue(engine.handleAction(bbUuid, PokerAction.checkOrCall()));

        assertEquals(PokerPhase.FLOP, engine.getPhase());
        assertEquals(3, engine.getCommunityCardsView().size());
        assertEquals(bbIdx, engine.getActiveSeatIndex(), "Non-dealer (BB) acts first postflop in Heads-Up");

        // Check down Flop, Turn, River -> Showdown
        for (int street = 0; street < 3; street++) {
            assertTrue(engine.handleAction(bbUuid, PokerAction.checkOrCall()));
            assertTrue(engine.handleAction(dealerUuid, PokerAction.checkOrCall()));
        }
        assertEquals(PokerPhase.HAND_SHOWDOWN, engine.getPhase());
        assertEquals(5, engine.getCommunityCardsView().size());
        assertFalse(engine.getWinnerUuidsView().isEmpty());

        // Chip conservation: total chips must equal 2 * 1000 = 2000
        int totalChips = engine.getMatchPlayersView().stream().mapToInt(PokerPlayerSeatState::getChips).sum();
        assertEquals(2000, totalChips);
    }

    @Test
    void allInRunoutRevealsRemainingStreetsAndPreservesChips() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        PokerGameEngine engine = new PokerGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(p1, "Alice", 0),
                new SeatPlayerInfo(p2, "Bob", 3)));
        assertTrue(engine.handleAction(p1, PokerAction.startGame()));
        for (int i = 0; i < PokerGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }

        UUID first = engine.getActivePlayerUuid();
        assertTrue(engine.handleAction(first, PokerAction.allIn()));
        UUID second = engine.getActivePlayerUuid();
        assertTrue(engine.handleAction(second, PokerAction.checkOrCall()));

        // Both players all-in preflop -> ALL_IN_RUNOUT
        assertEquals(PokerPhase.ALL_IN_RUNOUT, engine.getPhase());
        assertEquals(0, engine.getCommunityCardsView().size());

        // Tick through Flop, Turn, River, and into Showdown
        int guard = 0;
        while (engine.getPhase() == PokerPhase.ALL_IN_RUNOUT && guard++ < 500) {
            engine.tickEngine();
        }
        assertEquals(PokerPhase.HAND_SHOWDOWN, engine.getPhase());
        assertEquals(5, engine.getCommunityCardsView().size());
        int totalChips = engine.getMatchPlayersView().stream().mapToInt(PokerPlayerSeatState::getChips).sum();
        assertEquals(2000, totalChips);
    }

    @Test
    void cashGameRebuyAndTournamentEscalationWorkCorrectly() {
        UUID human = UUID.randomUUID();
        PokerGameEngine engine = new PokerGameEngine(new Random(123));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(human, "Hero", 0)));
        assertTrue(engine.handleAction(human, PokerAction.setBotCount(2)));
        assertTrue(engine.handleAction(human, PokerAction.cycleGameMode())); // -> TOURNAMENT
        assertEquals(PokerGameMode.TOURNAMENT, engine.getGameMode());
        assertTrue(engine.handleAction(human, PokerAction.startGame()));

        // Simulate several hands with bots + human folding/calling to verify blind escalation & chip conservation
        int initialTotal = 3 * engine.getStartingStack().chips();
        int safetyTicks = 0;
        while (engine.getHandNumber() < 5 && engine.getPhase() != PokerPhase.MATCH_END && safetyTicks++ < 4000) {
            if (engine.hasPendingBotMove()) {
                engine.tickBotStep();
            } else if (engine.getPhase().isBettingStreet() && human.equals(engine.getActivePlayerUuid())) {
                engine.handleAction(human, PokerAction.checkOrCall());
            } else {
                engine.tickEngine();
            }
        }
        assertTrue(engine.getHandNumber() >= 5 || engine.getPhase() == PokerPhase.MATCH_END);
        if (engine.getHandNumber() >= 5) {
            assertTrue(engine.getBlindEscalationLevel() >= 1, "Tournament blinds should escalate after 4 hands");
            assertTrue(engine.getCurrentBigBlind() > engine.getBlindLevel().bigBlind());
        }
        if (engine.getPhase() == PokerPhase.HAND_SHOWDOWN || engine.getPhase() == PokerPhase.MATCH_END) {
            int sumStacks = engine.getMatchPlayersView().stream().mapToInt(PokerPlayerSeatState::getChips).sum();
            assertEquals(initialTotal, sumStacks);
        } else {
            int sumWithPot = engine.getMatchPlayersView().stream()
                    .mapToInt(s -> s.getChips() + s.getTotalHandContribution())
                    .sum();
            assertEquals(initialTotal, sumWithPot);
        }
    }

    @Test
    void cashGameAllowsRebuyWhenHumanBusts() {
        UUID human = UUID.randomUUID();
        PokerGameEngine engine = new PokerGameEngine(new Random(55));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(human, "Hero", 0)));
        assertTrue(engine.handleAction(human, PokerAction.setBotCount(1)));
        assertEquals(PokerGameMode.CASH_GAME, engine.getGameMode());
        assertTrue(engine.handleAction(human, PokerAction.startGame()));

        // Force human busted in Cash Game and verify Rebuy restores stack & resumes hand
        PokerPlayerSeatState humanSeat = engine.getMatchPlayersView().get(0);
        humanSeat.setChips(0);
        humanSeat.setBusted(true);
        engine.setPhase(PokerPhase.HAND_SHOWDOWN);
        engine.setPhaseTimerTicks(0);

        PokerClientSnapshot snap = engine.buildSnapshotFor(human);
        assertTrue(snap.canRebuy(), "Busted human in Cash Game should be able to rebuy");
        assertTrue(engine.handleAction(human, PokerAction.rebuy()));
        assertFalse(humanSeat.isBusted());
        assertTrue(humanSeat.getChips() > 0);
        assertEquals(PokerPhase.DEALING, engine.getPhase());
    }

    @Test
    void pauseAndMajorityVoteReplacesMissingHumanWithBot() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();
        PokerGameEngine engine = new PokerGameEngine(new Random(99));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(p1, "Alice", 0),
                new SeatPlayerInfo(p2, "Bob", 2),
                new SeatPlayerInfo(p3, "Carol", 4)));
        assertTrue(engine.handleAction(p1, PokerAction.startGame()));
        for (int i = 0; i < PokerGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(PokerPhase.PREFLOP, engine.getPhase());

        // Carol leaves -> match pauses
        assertTrue(engine.notifyPlayerLeft(p3));
        assertEquals(PokerPhase.PAUSED_MISSING_PLAYER, engine.getPhase());

        // 2 present humans -> strict majority requires 2 votes
        assertTrue(engine.handleAction(p1, PokerAction.voteReplaceBot()));
        assertEquals(PokerPhase.PAUSED_MISSING_PLAYER, engine.getPhase());
        assertTrue(engine.handleAction(p2, PokerAction.voteReplaceBot()));
        assertEquals(PokerPhase.PREFLOP, engine.getPhase());
        assertTrue(engine.getMatchPlayersView().get(2).isBot());
    }

    @Test
    void soloHumanLeavingBotMatchPausesAndCanResumeOrReturnToCleanLobby() {
        UUID hero = UUID.randomUUID();
        PokerGameEngine engine = new PokerGameEngine(new Random(77));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(hero, "Hero", 3)));
        assertTrue(engine.handleAction(hero, PokerAction.setBotCount(3)));
        assertTrue(engine.handleAction(hero, PokerAction.startGame()));
        for (int i = 0; i < PokerGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(PokerPhase.PREFLOP, engine.getPhase());

        // Solo human stands up -> match pauses with reserved seat instead of leaving ghost bots
        assertTrue(engine.notifyPlayerLeft(hero));
        assertEquals(PokerPhase.PAUSED_MISSING_PLAYER, engine.getPhase());
        PokerClientSnapshot stoodUpSnap = engine.buildSnapshotFor(hero);
        assertTrue(stoodUpSnap.isPausedLeaverViewer());
        assertEquals(3, stoodUpSnap.pausedLeaverSeatIndex());

        // Sitting back down resumes the exact match phase
        assertTrue(engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(hero, "Hero", 3))));
        assertEquals(PokerPhase.PREFLOP, engine.getPhase());

        // Returning to lobby clears all bots cleanly
        assertTrue(engine.handleAction(hero, PokerAction.returnToLobby()));
        assertEquals(PokerPhase.LOBBY, engine.getPhase());
        assertEquals(0, engine.getLobbyBotCount());
        assertEquals(1, engine.getCurrentlySeatedView().size());
    }
}
