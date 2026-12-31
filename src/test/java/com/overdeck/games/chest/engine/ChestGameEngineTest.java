package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.SeatPlayerInfo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ChestGameEngineTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID P3 = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static List<SeatPlayerInfo> seats(UUID... ids) {
        List<SeatPlayerInfo> list = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            list.add(new SeatPlayerInfo(ids[i], "Player" + (i + 1), i));
        }
        return list;
    }

    /**
     * Builds a deterministic 36-card deck where the first cards are dealt clockwise (4 per player)
     * according to {@code hands}, followed by {@code topOfDrawPile}, followed by the remaining 36-card ranks.
     */
    private static List<Card> buildDeterministicDeck36(List<List<Card>> hands, List<Card> topOfDrawPile) {
        int playerCount = hands.size();
        Set<Card> used = new LinkedHashSet<>();
        List<Card> ordered = new ArrayList<>(36);

        for (int round = 0; round < ChestGameEngine.STARTING_HAND_SIZE; round++) {
            for (int p = 0; p < playerCount; p++) {
                Card c = hands.get(p).get(round);
                assertTrue(used.add(c), "Duplicate card in preset hands: " + c);
                ordered.add(c);
            }
        }
        for (Card c : topOfDrawPile) {
            assertTrue(used.add(c), "Duplicate card in draw pile: " + c);
            ordered.add(c);
        }
        for (Card c : Deck.standard36().asList()) {
            if (used.add(c)) {
                ordered.add(c);
            }
        }
        assertEquals(36, ordered.size());
        return ordered;
    }

    private static void advanceTimer(ChestGameEngine engine, int maxTicks) {
        for (int i = 0; i < maxTicks; i++) {
            if (engine.tickEngine()) {
                return;
            }
        }
        fail("Engine timer did not transition within " + maxTicks + " ticks (phase=" + engine.getPhase() + ")");
    }

    @Test
    void classicModeFullHitChainTransfersCardsCollectsChestAndKeepsTurn() {
        ChestGameEngine engine = new ChestGameEngine(new Random(42));
        engine.syncSeatedPlayers(seats(P1, P2));
        engine.setMode(ChestMode.CLASSIC);

        List<Card> p1Hand = List.of(
                new Card(Suit.SPADES, Rank.ACE),
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SEVEN)
        );
        List<Card> p2Hand = List.of(
                new Card(Suit.DIAMONDS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.ACE),
                new Card(Suit.HEARTS, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.NINE)
        );
        List<Card> deck = buildDeterministicDeck36(List.of(p1Hand, p2Hand), List.of());

        assertTrue(engine.startWithDeck(deck));
        assertEquals(ChestPhase.DEALING, engine.getPhase());
        assertEquals(28, engine.getDrawPileView().size());
        advanceTimer(engine, ChestGameEngine.DEAL_DURATION_TICKS + 2);
        assertEquals(ChestPhase.CHOOSE_QUERY, engine.getPhase());
        assertEquals(P1, engine.getActivePlayerUuid());

        // Illegal: asking rank not held (KING)
        assertFalse(engine.handleAction(P1, ChestAction.askRank(1, Rank.KING)));
        // Illegal: asking self
        assertFalse(engine.handleAction(P1, ChestAction.askRank(0, Rank.ACE)));

        // Step 1: P1 asks P2 for Aces -> enters GUESS_COUNT
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.ACE)));
        assertEquals(ChestPhase.GUESS_COUNT, engine.getPhase());
        assertEquals(ChestTurnOutcome.ASKED_HAS_RANK, engine.getQueryState().outcome());

        // Snapshot shows maxValidGuessCount == 2 (P1 holds 2 Aces, so at most 2 missing)
        ChestClientSnapshot snapP1 = engine.buildSnapshotFor(P1);
        assertEquals(2, snapP1.maxValidGuessCount());
        assertFalse(engine.handleAction(P1, ChestAction.guessCount(3))); // > maxValidGuessCount

        // Step 2: P1 guesses 2 -> enters GUESS_SUITS
        assertTrue(engine.handleAction(P1, ChestAction.guessCount(2)));
        assertEquals(ChestPhase.GUESS_SUITS, engine.getPhase());
        assertEquals(ChestTurnOutcome.COUNT_CONFIRMED, engine.getQueryState().outcome());

        // Illegal suit guess: includes SPADES which P1 already holds
        int badMask = ChestPlayerSeatState.suitBit(Suit.SPADES) | ChestPlayerSeatState.suitBit(Suit.DIAMONDS);
        assertFalse(engine.handleAction(P1, ChestAction.guessSuits(badMask)));

        // Step 3: P1 guesses DIAMONDS + CLUBS -> transfers both Aces, immediately collects ACE chest!
        engine.drainPendingEvents();
        int correctMask = ChestPlayerSeatState.suitBit(Suit.DIAMONDS) | ChestPlayerSeatState.suitBit(Suit.CLUBS);
        assertTrue(engine.handleAction(P1, ChestAction.guessSuits(correctMask)));
        assertEquals(ChestPhase.RESOLVE_RESULT, engine.getPhase());
        assertEquals(ChestTurnOutcome.HIT_TRANSFER, engine.getQueryState().outcome());
        assertTrue(engine.getQueryState().chestCollected());
        assertEquals(List.of(Rank.ACE), engine.getMatchPlayersView().get(0).getCollectedChests());
        assertEquals(2, engine.getMatchPlayersView().get(0).getHand().size());
        assertEquals(2, engine.getMatchPlayersView().get(1).getHand().size());

        // Anti-cheat check: CHEST_COLLECTED event hides rank (valueA == -1);
        // P1 sees own collected chest rank, while P2 sees only chestCount == 1 and empty collectedChests!
        assertTrue(engine.drainPendingEvents().stream().anyMatch(e ->
                e instanceof ChestEvent ce
                        && ce.type() == ChestEvent.EventType.CHEST_COLLECTED
                        && ce.valueA() == -1
                        && ce.valueB() == 1));
        ChestClientSnapshot afterHitP1 = engine.buildSnapshotFor(P1);
        ChestClientSnapshot afterHitP2 = engine.buildSnapshotFor(P2);
        assertEquals(1, afterHitP1.players().get(0).chestCount());
        assertEquals(List.of(Rank.ACE), afterHitP1.players().get(0).collectedChests());
        assertEquals(1, afterHitP2.players().get(0).chestCount());
        assertTrue(afterHitP2.players().get(0).collectedChests().isEmpty(),
                "Opponents must NOT receive collected chest ranks during an active match");
        assertEquals(1, afterHitP2.players().get(0).recentQuestions().size());
        assertEquals(Rank.ACE, afterHitP2.players().get(0).recentQuestions().get(0).askedRank());

        // After resolve timer, P1 keeps their turn!
        advanceTimer(engine, ChestGameEngine.RESOLVE_RESULT_TICKS + 2);
        assertEquals(ChestPhase.CHOOSE_QUERY, engine.getPhase());
        assertEquals(P1, engine.getActivePlayerUuid());
    }

    @Test
    void simpleModeTransfersImmediatelyAndLuckyDrawGrantsExtraTurn() {
        ChestGameEngine engine = new ChestGameEngine(new Random(7));
        engine.syncSeatedPlayers(seats(P1, P2));
        engine.setMode(ChestMode.SIMPLE);
        engine.setLuckyDrawEnabled(true);

        List<Card> p1Hand = List.of(
                new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.HEARTS, Rank.TEN),
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SEVEN)
        );
        List<Card> p2Hand = List.of(
                new Card(Suit.DIAMONDS, Rank.QUEEN),
                new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.HEARTS, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.NINE)
        );
        // Top of draw pile is TEN of CLUBS -> lucky draw when P1 asks for TEN and misses!
        List<Card> deck = buildDeterministicDeck36(
                List.of(p1Hand, p2Hand),
                List.of(new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.SPADES, Rank.KING))
        );

        assertTrue(engine.startWithDeck(deck));
        advanceTimer(engine, ChestGameEngine.DEAL_DURATION_TICKS + 2);

        // Simple mode hit: P1 asks P2 for QUEEN -> transfers immediately without GUESS_COUNT/GUESS_SUITS
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.QUEEN)));
        assertEquals(ChestPhase.RESOLVE_RESULT, engine.getPhase());
        assertEquals(ChestTurnOutcome.HIT_TRANSFER, engine.getQueryState().outcome());
        assertEquals(3, engine.getMatchPlayersView().get(0).countRank(Rank.QUEEN));
        assertEquals(0, engine.getMatchPlayersView().get(1).countRank(Rank.QUEEN));

        advanceTimer(engine, ChestGameEngine.RESOLVE_RESULT_TICKS + 2);
        assertEquals(P1, engine.getActivePlayerUuid());

        // Now P1 asks P2 for TEN -> P2 has none -> P1 draws TEN♣ -> LUCKY_DRAW_BONUS -> P1 keeps turn!
        engine.drainPendingEvents();
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.TEN)));
        assertEquals(ChestPhase.RESOLVE_RESULT, engine.getPhase());
        assertEquals(ChestTurnOutcome.LUCKY_DRAW_BONUS, engine.getQueryState().outcome());

        List<TableGameEvent> events = engine.drainPendingEvents();
        assertTrue(events.stream().anyMatch(e ->
                e instanceof ChestEvent ce
                        && ce.type() == ChestEvent.EventType.DECK_DRAWN
                        && ce.valueA() == Rank.TEN.ordinal()
                        && ce.valueB() == 1));

        advanceTimer(engine, ChestGameEngine.RESOLVE_RESULT_TICKS + 2);
        assertEquals(ChestPhase.CHOOSE_QUERY, engine.getPhase());
        assertEquals(P1, engine.getActivePlayerUuid());

        // Now P1 asks P2 for SIX -> P2 has none -> P1 draws KING♠ (not SIX) -> hidden rank event & turn passes to P2!
        engine.drainPendingEvents();
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.SIX)));
        assertEquals(ChestTurnOutcome.MISS_NO_RANK, engine.getQueryState().outcome());
        List<TableGameEvent> missEvents = engine.drainPendingEvents();
        assertTrue(missEvents.stream().anyMatch(e ->
                e instanceof ChestEvent ce
                        && ce.type() == ChestEvent.EventType.DECK_DRAWN
                        && ce.valueA() == -1
                        && ce.valueB() == 0));

        advanceTimer(engine, ChestGameEngine.RESOLVE_RESULT_TICKS + 2);
        assertEquals(P2, engine.getActivePlayerUuid());
    }

    @Test
    void dealtFourOfAKindCollectsChestAndImmediatelyRefillsOneCard() {
        ChestGameEngine engine = new ChestGameEngine(new Random(99));
        engine.syncSeatedPlayers(seats(P1, P2));

        List<Card> p1Hand = List.of(
                new Card(Suit.SPADES, Rank.KING),
                new Card(Suit.HEARTS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.CLUBS, Rank.KING)
        );
        List<Card> p2Hand = List.of(
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE)
        );
        Card refillCard = new Card(Suit.SPADES, Rank.ACE);
        List<Card> deck = buildDeterministicDeck36(List.of(p1Hand, p2Hand), List.of(refillCard));

        assertTrue(engine.startWithDeck(deck));
        assertEquals(List.of(Rank.KING), engine.getMatchPlayersView().get(0).getCollectedChests());
        assertEquals(List.of(refillCard), engine.getMatchPlayersView().get(0).getHand());
        assertEquals(27, engine.getDrawPileView().size()); // 36 - 8 dealt - 1 refill
    }

    @Test
    void targetEmptiedByTransferImmediatelyRefillsFromDrawPile() {
        ChestGameEngine engine = new ChestGameEngine(new Random(11));
        engine.syncSeatedPlayers(seats(P1, P2));
        engine.setMode(ChestMode.SIMPLE);

        // Give P2 3 Jacks + 1 Nine, P1 1 Jack + 3 other cards -> after P1 takes 3 Jacks (forming chest)
        // let's test when P2 gives away their LAST card by giving P2 1 card before asking.
        List<Card> p1Hand = List.of(
                new Card(Suit.SPADES, Rank.JACK),
                new Card(Suit.HEARTS, Rank.TEN),
                new Card(Suit.DIAMONDS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.EIGHT)
        );
        List<Card> p2Hand = List.of(
                new Card(Suit.HEARTS, Rank.JACK),
                new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.SPADES, Rank.TEN)
        );
        List<Card> deck = buildDeterministicDeck36(List.of(p1Hand, p2Hand), List.of());

        assertTrue(engine.startWithDeck(deck));
        advanceTimer(engine, ChestGameEngine.DEAL_DURATION_TICKS + 2);

        // P1 takes 3 Jacks from P2 -> P1 forms JACK chest; P2 still has 1 card (10♠)
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.JACK)));
        advanceTimer(engine, ChestGameEngine.RESOLVE_RESULT_TICKS + 2);
        assertEquals(1, engine.getMatchPlayersView().get(1).getHand().size());

        int drawBefore = engine.getDrawPileView().size();
        // P1 takes P2's LAST card (10♠) -> P2 immediately refills 1 card from deck!
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.TEN)));
        assertEquals(1, engine.getMatchPlayersView().get(1).getHand().size());
        assertEquals(drawBefore - 1, engine.getDrawPileView().size());
    }

    @Test
    void fullBotGamesTerminateCleanlyAcrossPlayerCountsDecksAndModes() {
        int[] playerCounts = {2, 3, 4, 6};
        ChestDeckSize[] decks = {ChestDeckSize.DECK_36, ChestDeckSize.DECK_52};
        ChestMode[] modes = {ChestMode.CLASSIC, ChestMode.SIMPLE};

        long seed = 1000L;
        for (int count : playerCounts) {
            for (ChestDeckSize deckSize : decks) {
                for (ChestMode mode : modes) {
                    Random aiRng = new Random(seed++);
                    ChestGameEngine engine = new ChestGameEngine(new Random(seed++));
                    engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Host", 0)));
                    engine.setDeckSize(deckSize);
                    engine.setMode(mode);
                    engine.setLuckyDrawEnabled((seed % 2) == 0);
                    engine.setLobbyBotCount(count - 1);

                    assertTrue(engine.startWithDeck(deckSize.buildShuffledDeck(new Random(seed++))));
                    assertEquals(count, engine.getMatchPlayersView().size());

                    int safetySteps = 0;
                    while (engine.getPhase() != ChestPhase.ROUND_END && safetySteps < 20_000) {
                        safetySteps++;
                        if (engine.getPhase() == ChestPhase.DEALING || engine.getPhase() == ChestPhase.RESOLVE_RESULT) {
                            engine.tickEngine();
                        } else if (engine.hasPendingBotMove()) {
                            assertTrue(engine.tickBotStep(), "Bot step failed in phase " + engine.getPhase());
                        } else if (P1.equals(engine.getActivePlayerUuid())) {
                            // Drive the human seat with ChestBotAI as well
                            int idx = engine.getActivePlayerIndex();
                            ChestPlayerSeatState seat = engine.getMatchPlayersView().get(idx);
                            if (engine.getPhase() == ChestPhase.CHOOSE_QUERY) {
                                ChestBotAI.AskDecision d = ChestBotAI.chooseAskRank(
                                        idx, engine.getMatchPlayersView(), engine.getBotMemory(), aiRng);
                                assertNotNull(d);
                                assertTrue(engine.handleAction(P1, ChestAction.askRank(d.targetSeatIndex(), d.rank())));
                            } else if (engine.getPhase() == ChestPhase.GUESS_COUNT) {
                                ChestPlayerSeatState target = engine.getMatchPlayersView().get(engine.getQueryTargetIndex());
                                Rank rank = engine.getQueryState().askedRank();
                                int maxC = engine.computeMaxValidGuessCount(seat, target, rank);
                                int c = ChestBotAI.chooseGuessCount(seat, target, rank, maxC, engine.getBotMemory(), aiRng);
                                assertTrue(engine.handleAction(P1, ChestAction.guessCount(c)));
                            } else if (engine.getPhase() == ChestPhase.GUESS_SUITS) {
                                ChestPlayerSeatState target = engine.getMatchPlayersView().get(engine.getQueryTargetIndex());
                                Rank rank = engine.getQueryState().askedRank();
                                int m = ChestBotAI.chooseGuessSuits(
                                        seat, target, rank, engine.getQueryState().guessedCount(), engine.getBotMemory(), aiRng);
                                assertTrue(engine.handleAction(P1, ChestAction.guessSuits(m)));
                            } else {
                                fail("Unexpected phase for P1: " + engine.getPhase());
                            }
                        } else {
                            fail("Stuck in phase " + engine.getPhase());
                        }
                    }

                    assertEquals(ChestPhase.ROUND_END, engine.getPhase(),
                            "Game did not terminate for players=" + count + " deck=" + deckSize + " mode=" + mode);
                    assertEquals(deckSize.getTotalChests(), engine.getTotalCollectedChests(),
                            "Total collected chests must equal deck chest count");
                    assertTrue(engine.getDrawPileView().isEmpty(), "Draw pile must be empty at game end");
                    for (ChestPlayerSeatState ps : engine.getMatchPlayersView()) {
                        assertTrue(ps.getHand().isEmpty(), "All hands must be empty at game end");
                    }
                    assertFalse(engine.getWinnerUuidsView().isEmpty(), "Must have at least one winner");
                }
            }
        }
    }

    @Test
    void pauseAndBotReplacementPreservesGameAndBotTakeoverWorks() {
        ChestGameEngine engine = new ChestGameEngine(new Random(55));
        engine.syncSeatedPlayers(seats(P1, P2));
        assertTrue(engine.startGame(P1));
        advanceTimer(engine, ChestGameEngine.DEAL_DURATION_TICKS + 2);

        // P2 leaves -> game pauses
        assertTrue(engine.notifyPlayerLeft(P2));
        assertEquals(ChestPhase.PAUSED, engine.getPhase());
        assertEquals("Player2", engine.buildSnapshotFor(P1).pausedMissingNames());

        // P1 votes to replace P2 with a bot -> resumes in CHOOSE_QUERY
        assertTrue(engine.handleAction(P1, ChestAction.simple(ChestAction.ActionType.VOTE_REPLACE_BOT)));
        assertEquals(ChestPhase.CHOOSE_QUERY, engine.getPhase());
        assertEquals(1, engine.buildSnapshotFor(P1).availableBotSeats().size());

        // P3 takes over the bot's seat mid-match
        int botChairSlot = engine.buildSnapshotFor(P1).availableBotSeats().get(0).seatIndex();
        assertTrue(engine.replaceBotWithPlayer(botChairSlot, P3, "Player3"));
        assertEquals(0, engine.buildSnapshotFor(P1).availableBotSeats().size());
        assertEquals(P3, engine.getMatchPlayersView().get(1).getUuid());
    }

    @Test
    void questionHistoryRetainsAtMostTwoMostRecentQuestionsPerPlayer() {
        ChestGameEngine engine = new ChestGameEngine(new Random(123));
        engine.syncSeatedPlayers(seats(P1, P2));
        engine.setMode(ChestMode.SIMPLE);

        List<Card> p1Hand = List.of(
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE)
        );
        List<Card> p2Hand = List.of(
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.HEARTS, Rank.TEN)
        );
        List<Card> deck = buildDeterministicDeck36(List.of(p1Hand, p2Hand), List.of());

        assertTrue(engine.startWithDeck(deck));
        advanceTimer(engine, ChestGameEngine.DEAL_DURATION_TICKS + 2);

        // P1 asks 3 consecutive hits in Simple mode (SIX -> SEVEN -> EIGHT)
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.SIX)));
        advanceTimer(engine, ChestGameEngine.RESOLVE_RESULT_TICKS + 2);
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.SEVEN)));
        advanceTimer(engine, ChestGameEngine.RESOLVE_RESULT_TICKS + 2);
        assertTrue(engine.handleAction(P1, ChestAction.askRank(1, Rank.EIGHT)));

        List<ChestQuestionRecord> history = engine.buildSnapshotFor(P2).players().get(0).recentQuestions();
        assertEquals(2, history.size(), "Question history must be capped at 2 entries per player");
        assertEquals(Rank.EIGHT, history.get(0).askedRank(), "Newest question must be first");
        assertEquals(Rank.SEVEN, history.get(1).askedRank(), "Second newest question must be second");
    }
}
