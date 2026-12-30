package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.SeatPlayerInfo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DevyatkaGameEngineTest {

    private static List<SeatPlayerInfo> createHumanSeats(int count) {
        List<SeatPlayerInfo> seats = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            seats.add(new SeatPlayerInfo(
                    UUID.nameUUIDFromBytes(("devyatka-human-" + i).getBytes()),
                    "Player" + (i + 1),
                    i
            ));
        }
        return seats;
    }

    private static void advancePastDealing(DevyatkaGameEngine engine) {
        for (int i = 0; i < DevyatkaGameEngine.DEAL_DURATION_TICKS + 2; i++) {
            engine.tickEngine();
            if (engine.getPhase() == DevyatkaPhase.PLAYING) {
                return;
            }
        }
        fail("Engine did not transition from DEALING to PLAYING");
    }

    private static void assertCardConservation(DevyatkaGameEngine engine) {
        int inHands = 0;
        for (DevyatkaPlayerSeatState ps : engine.getMatchPlayersView()) {
            inHands += ps.getHand().size();
        }
        int onBoard = engine.getBoard().totalCardsOnBoard();
        assertEquals(engine.getDeckSize().getCardCount(), inHands + onBoard,
                "Card conservation violated: hands=" + inHands + ", board=" + onBoard);
    }

    @Test
    void firstTurnRequiresNineOfDiamondsAndRejectsOthersOrPass() {
        DevyatkaGameEngine engine = new DevyatkaGameEngine(new Random(42));
        List<SeatPlayerInfo> seats = createHumanSeats(2);
        engine.syncSeatedPlayers(seats);

        // Build deterministic 36-card deck where player 0 gets 9♦ and 9♥
        List<Card> deck = DevyatkaDeckSize.DECK_36.buildDeck();
        Card nineD = new Card(Suit.DIAMONDS, Rank.NINE);
        Card nineH = new Card(Suit.HEARTS, Rank.NINE);
        deck.remove(nineD);
        deck.remove(nineH);
        deck.add(0, nineD); // player 0
        deck.add(2, nineH); // player 0

        assertTrue(engine.startWithDeck(deck));
        advancePastDealing(engine);
        assertCardConservation(engine);

        UUID p0 = seats.get(0).uuid();
        UUID p1 = seats.get(1).uuid();
        assertEquals(p0, engine.getActivePlayerUuid());

        // Turn 0: cannot play 9♥, cannot pass, non-active cannot play
        assertFalse(engine.playCard(p0, nineH.getId()));
        assertFalse(engine.passTurn(p0));
        assertFalse(engine.playCard(p1, nineD.getId()));

        // Turn 0: 9♦ is accepted and turn advances to player 1
        assertTrue(engine.playCard(p0, nineD.getId()));
        assertEquals(p1, engine.getActivePlayerUuid());
        assertFalse(engine.getBoard().isEmpty());
        assertEquals(1, engine.getBoard().totalCardsOnBoard());
        assertCardConservation(engine);
    }

    @Test
    void classicModeForbidsPassWhenLegalMoveExists() {
        DevyatkaGameEngine engine = new DevyatkaGameEngine(new Random(7));
        List<SeatPlayerInfo> seats = createHumanSeats(2);
        engine.syncSeatedPlayers(seats);
        engine.setFreePassEnabled(false);

        List<Card> deck = DevyatkaDeckSize.DECK_36.buildDeck();
        Card nineD = new Card(Suit.DIAMONDS, Rank.NINE);
        Card tenD = new Card(Suit.DIAMONDS, Rank.TEN);
        deck.remove(nineD);
        deck.remove(tenD);
        deck.add(0, nineD); // player 0
        deck.add(1, tenD);  // player 1

        assertTrue(engine.startWithDeck(deck));
        advancePastDealing(engine);

        UUID p0 = seats.get(0).uuid();
        UUID p1 = seats.get(1).uuid();

        assertTrue(engine.playCard(p0, nineD.getId()));
        assertEquals(p1, engine.getActivePlayerUuid());

        // Player 1 holds 10♦ which is legal -> PASS must be rejected in classic mode
        assertFalse(engine.passTurn(p1));
        assertTrue(engine.playCard(p1, tenD.getId()));
        assertEquals(p0, engine.getActivePlayerUuid());
    }

    @Test
    void freePassAllowedButPreventsInfinitePassCycle() {
        DevyatkaGameEngine engine = new DevyatkaGameEngine(new Random(13));
        List<SeatPlayerInfo> seats = createHumanSeats(3);
        engine.syncSeatedPlayers(seats);
        engine.setFreePassEnabled(true);

        List<Card> deck = DevyatkaDeckSize.DECK_36.buildDeck();
        Card nineD = new Card(Suit.DIAMONDS, Rank.NINE);
        Card tenD = new Card(Suit.DIAMONDS, Rank.TEN);
        Card eightD = new Card(Suit.DIAMONDS, Rank.EIGHT);
        Card nineH = new Card(Suit.HEARTS, Rank.NINE);
        deck.remove(nineD);
        deck.remove(tenD);
        deck.remove(eightD);
        deck.remove(nineH);
        deck.add(0, nineD);  // p0
        deck.add(1, tenD);   // p1
        deck.add(2, eightD); // p2
        deck.add(3, nineH);  // p0

        assertTrue(engine.startWithDeck(deck));
        advancePastDealing(engine);

        UUID p0 = seats.get(0).uuid();
        UUID p1 = seats.get(1).uuid();
        UUID p2 = seats.get(2).uuid();

        // Even with freePass enabled, Turn 0 cannot PASS
        assertFalse(engine.passTurn(p0));
        assertTrue(engine.playCard(p0, nineD.getId()));

        // p1 has 10♦ -> free pass allowed (consecutivePasses = 1 < 2)
        assertTrue(engine.passTurn(p1));
        // p2 has 8♦ -> free pass allowed (consecutivePasses = 2 == activePlayers - 1)
        assertTrue(engine.passTurn(p2));
        // Now back to p0 who has 9♥ -> consecutivePasses == activePlayers - 1, so p0 MUST play, cannot pass
        assertEquals(p0, engine.getActivePlayerUuid());
        assertFalse(engine.passTurn(p0));
        assertTrue(engine.playCard(p0, nineH.getId()));
        assertEquals(0, engine.getConsecutivePasses());
    }

    @Test
    void suitTrackBoundariesAndOrderingEnforced() {
        DevyatkaBoardState board36 = new DevyatkaBoardState(DevyatkaDeckSize.DECK_36);
        assertTrue(board36.canPlay(new Card(Suit.DIAMONDS, Rank.NINE)));
        assertFalse(board36.canPlay(new Card(Suit.SPADES, Rank.NINE)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.NINE)));

        // Cannot skip 8♦ to play 7♦, cannot play 5♦ in 36-card deck
        assertFalse(board36.canPlay(new Card(Suit.DIAMONDS, Rank.SEVEN)));
        assertFalse(board36.canPlay(new Card(Suit.DIAMONDS, Rank.FIVE)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.EIGHT)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.SEVEN)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.SIX)));
        assertFalse(board36.canPlay(new Card(Suit.DIAMONDS, Rank.FIVE)));

        // Upper branch up to ACE
        assertFalse(board36.canPlay(new Card(Suit.DIAMONDS, Rank.JACK)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.TEN)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.JACK)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.QUEEN)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.KING)));
        assertTrue(board36.play(new Card(Suit.DIAMONDS, Rank.ACE)));
        assertEquals(9, board36.getTrack(Suit.DIAMONDS).cardCount());

        // 52-card deck extends down to TWO
        DevyatkaBoardState board52 = new DevyatkaBoardState(DevyatkaDeckSize.DECK_52);
        assertTrue(board52.play(new Card(Suit.DIAMONDS, Rank.NINE)));
        for (Rank r : List.of(Rank.EIGHT, Rank.SEVEN, Rank.SIX, Rank.FIVE, Rank.FOUR, Rank.THREE, Rank.TWO)) {
            assertTrue(board52.play(new Card(Suit.DIAMONDS, r)), "Expected legal play for " + r);
        }
        assertEquals(Rank.TWO, board52.getTrack(Suit.DIAMONDS).getLow());
        assertNull(board52.getTrack(Suit.DIAMONDS).getNextLowRank());
    }

    @Test
    void unevenDealingDeals100PercentOfDeck() {
        // 36 cards / 5 players -> 8, 7, 7, 7, 7
        DevyatkaGameEngine engine36 = new DevyatkaGameEngine(new Random(101));
        engine36.syncSeatedPlayers(createHumanSeats(5));
        engine36.setDeckSize(DevyatkaDeckSize.DECK_36);
        assertTrue(engine36.startWithDeck(null));
        int[] expected36 = {8, 7, 7, 7, 7};
        for (int i = 0; i < 5; i++) {
            assertEquals(expected36[i], engine36.getMatchPlayersView().get(i).getHand().size());
        }
        assertCardConservation(engine36);

        // 52 cards / 5 players -> 11, 11, 10, 10, 10
        DevyatkaGameEngine engine52 = new DevyatkaGameEngine(new Random(102));
        engine52.syncSeatedPlayers(createHumanSeats(5));
        engine52.setDeckSize(DevyatkaDeckSize.DECK_52);
        assertTrue(engine52.startWithDeck(null));
        int[] expected52 = {11, 11, 10, 10, 10};
        for (int i = 0; i < 5; i++) {
            assertEquals(expected52[i], engine52.getMatchPlayersView().get(i).getHand().size());
        }
        assertCardConservation(engine52);
    }

    @Test
    void botAIPrefersUnblockingOwnDeepCardsOverStopper() {
        DevyatkaBoardState board = new DevyatkaBoardState(DevyatkaDeckSize.DECK_36);
        board.play(new Card(Suit.DIAMONDS, Rank.NINE));
        board.play(new Card(Suit.HEARTS, Rank.NINE));

        // Bot holds: 10♦ + J♦ + Q♦ + A♦ (deep own branch) AND 8♥ (stopper with no 7♥/6♥)
        List<Card> hand = List.of(
                new Card(Suit.DIAMONDS, Rank.TEN),
                new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.DIAMONDS, Rank.QUEEN),
                new Card(Suit.DIAMONDS, Rank.ACE),
                new Card(Suit.HEARTS, Rank.EIGHT)
        );

        Card pick = DevyatkaBotAI.chooseCard(board, hand, new Random(1));
        assertEquals(new Card(Suit.DIAMONDS, Rank.TEN), pick,
                "Bot should prefer unlocking its own deep diamonds branch over giving up the 8♥ stopper");
    }

    @Test
    void playerLeavingMidMatchReplacedByBotFinishesCleanly() {
        DevyatkaGameEngine engine = new DevyatkaGameEngine(new Random(555));
        List<SeatPlayerInfo> seats = createHumanSeats(2);
        engine.syncSeatedPlayers(seats);
        engine.setLobbyBotCount(1); // 2 humans + 1 bot = 3 players
        assertTrue(engine.startWithDeck(null));
        advancePastDealing(engine);

        UUID p0 = seats.get(0).uuid();
        UUID p1 = seats.get(1).uuid();

        // Player 1 leaves mid-match -> engine pauses
        assertTrue(engine.notifyPlayerLeft(p1));
        assertEquals(DevyatkaPhase.PAUSED, engine.getPhase());

        // Player 0 votes to replace missing player with bot -> match resumes
        assertTrue(engine.voteReplaceBot(p0));
        assertEquals(DevyatkaPhase.PLAYING, engine.getPhase());
        assertCardConservation(engine);

        // Simulate rest of match with p0 playing legal moves/pass and bots stepping
        int safety = 0;
        Random rng = new Random(555);
        while (engine.getPhase() == DevyatkaPhase.PLAYING && safety++ < 500) {
            if (engine.hasPendingBotMove()) {
                assertTrue(engine.tickBotStep());
            } else {
                UUID active = engine.getActivePlayerUuid();
                DevyatkaPlayerSeatState ps = engine.getMatchPlayersView().stream()
                        .filter(p -> p.getUuid().equals(active))
                        .findFirst()
                        .orElseThrow();
                Card move = DevyatkaBotAI.chooseCard(engine.getBoard(), ps.getHand(), rng);
                if (move != null) {
                    assertTrue(engine.playCard(active, move.getId()));
                } else {
                    assertTrue(engine.passTurn(active));
                }
            }
            assertCardConservation(engine);
        }

        assertEquals(DevyatkaPhase.ROUND_END, engine.getPhase());
        assertNotNull(engine.getWinnerUuid());
    }

    @Test
    void fullBotSimulationsAcrossAllPlayerCountsDecksAndModesNeverSoftlock() {
        int totalSimulated = 0;
        for (DevyatkaDeckSize deckSize : DevyatkaDeckSize.values()) {
            for (DevyatkaEndMode endMode : DevyatkaEndMode.values()) {
                for (int playerCount = 2; playerCount <= 6; playerCount++) {
                    for (int trial = 0; trial < 6; trial++) {
                        long seed = 1000L * (deckSize.ordinal() + 1) + 100L * playerCount + 10L * endMode.ordinal() + trial;
                        Random rng = new Random(seed);
                        DevyatkaGameEngine engine = new DevyatkaGameEngine(rng);

                        // 1 human + (playerCount - 1) bots, human driven by BotAI
                        List<SeatPlayerInfo> humans = createHumanSeats(1);
                        engine.syncSeatedPlayers(humans);
                        engine.setLobbyBotCount(playerCount - 1);
                        engine.setDeckSize(deckSize);
                        engine.setEndMode(endMode);

                        assertTrue(engine.startWithDeck(null));
                        advancePastDealing(engine);
                        assertCardConservation(engine);

                        int steps = 0;
                        while (engine.getPhase() == DevyatkaPhase.PLAYING && steps++ < 600) {
                            if (engine.hasPendingBotMove()) {
                                assertTrue(engine.tickBotStep());
                            } else {
                                UUID active = engine.getActivePlayerUuid();
                                DevyatkaPlayerSeatState ps = engine.getMatchPlayersView().stream()
                                        .filter(p -> p.getUuid().equals(active))
                                        .findFirst()
                                        .orElseThrow();
                                Card move = DevyatkaBotAI.chooseCard(engine.getBoard(), ps.getHand(), rng);
                                if (move != null) {
                                    assertTrue(engine.playCard(active, move.getId()));
                                } else {
                                    assertTrue(engine.passTurn(active));
                                }
                            }
                            assertCardConservation(engine);
                        }

                        assertEquals(DevyatkaPhase.ROUND_END, engine.getPhase(),
                                "Match did not finish for deck=" + deckSize + " mode=" + endMode + " players=" + playerCount);
                        assertNotNull(engine.getWinnerUuid());

                        // Verify every player received a valid finish place 1..playerCount
                        Set<Integer> places = new HashSet<>();
                        boolean hasFirstPlace = false;
                        for (DevyatkaPlayerSeatState ps : engine.getMatchPlayersView()) {
                            assertTrue(ps.getFinishPlace() >= 1 && ps.getFinishPlace() <= playerCount,
                                    "Invalid finish place: " + ps.getFinishPlace());
                            places.add(ps.getFinishPlace());
                            if (ps.getFinishPlace() == 1) {
                                hasFirstPlace = true;
                                assertTrue(ps.getHand().isEmpty(), "1st place player must have empty hand");
                            }
                        }
                        assertTrue(hasFirstPlace);
                        if (endMode == DevyatkaEndMode.UNTIL_LAST) {
                            assertEquals(playerCount, places.size(), "UNTIL_LAST should assign unique places 1..N");
                        }
                        totalSimulated++;
                    }
                }
            }
        }
        assertEquals(120, totalSimulated);
    }
}
