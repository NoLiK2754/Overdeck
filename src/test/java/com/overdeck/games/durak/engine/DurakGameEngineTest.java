package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.media.YoutubeUrlValidator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DurakGameEngineTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID P3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID P4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID P5 = UUID.fromString("00000000-0000-0000-0000-000000000005");
    private static final UUID P6 = UUID.fromString("00000000-0000-0000-0000-000000000006");

    private static List<Card> buildDeck(List<List<Card>> hands, Card bottomCard) {
        int playerCount = hands.size();
        Set<Card> used = new HashSet<>();
        List<Card> deck = new ArrayList<>(36);

        for (int r = 0; r < 6; r++) {
            for (int p = 0; p < playerCount; p++) {
                Card c = hands.get(p).get(r);
                assertTrue(used.add(c), "Duplicate card in test setup: " + c);
                deck.add(c);
            }
        }

        if (bottomCard != null) {
            assertTrue(used.add(bottomCard), "Bottom card already in a hand: " + bottomCard);
        }

        for (Suit s : Suit.values()) {
            for (Rank rk : Rank.values()) {
                if (rk.getValue() < 6) continue;
                Card c = new Card(s, rk);
                if (!used.contains(c)) {
                    deck.add(c);
                    used.add(c);
                }
            }
        }

        if (bottomCard != null) {
            deck.add(bottomCard);
        }

        assertEquals(36, deck.size());
        return deck;
    }

    private static void completeManualDrawing(DurakGameEngine engine) {
        int guard = 0;
        while (engine.getPhase() == DurakGamePhase.DRAWING && guard++ < 50) {
            UUID drawer = engine.getCurrentDrawerUuid();
            assertNotNull(drawer);
            assertTrue(engine.drawCardFromDeck(drawer));
        }
        assertNotEquals(DurakGamePhase.DRAWING, engine.getPhase());
    }

    @Test
    void firstTurn_bottomTrumpSixToTen_highestTrumpStarts() {
        DurakGameEngine engine = new DurakGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));

        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.TEN),
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.HEARTS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN)
        );

        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.SEVEN))));
        assertEquals(Suit.HEARTS, engine.getTrumpSuit());
        assertEquals(P2, engine.getMainAttackerUuid());
        assertEquals(P3, engine.getDefenderUuid());
    }

    @Test
    void firstTurn_bottomTrumpJackToAce_lowestTrumpStarts() {
        DurakGameEngine engine = new DurakGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));

        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.TEN),
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.HEARTS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN)
        );

        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.KING))));
        assertEquals(P3, engine.getMainAttackerUuid());
        assertEquals(P1, engine.getDefenderUuid());
    }

    @Test
    void firstTurn_noTrumpsInHands_usesRandom() {
        DurakGameEngine engine = new DurakGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.JACK)
        );
        List<Card> h2 = List.of(
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE),
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.JACK)
        );

        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2), new Card(Suit.HEARTS, Rank.ACE))));
        assertNotNull(engine.getMainAttackerUuid());
        assertNotNull(engine.getDefenderUuid());
        assertNotEquals(engine.getMainAttackerUuid(), engine.getDefenderUuid());
    }

    @Test
    void subsequentGame_attacksUnderPreviousLoser() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P3);

        assertTrue(engine.startGame(P1));
        assertEquals(P2, engine.getMainAttackerUuid());
        assertEquals(P3, engine.getDefenderUuid());
    }

    @Test
    void sixPlayers_allCardsDealt_deckEmpty_lastCardTrump() {
        DurakGameEngine engine = new DurakGameEngine(new Random(10));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "P1"),
                new SeatPlayerInfo(P2, "P2"),
                new SeatPlayerInfo(P3, "P3"),
                new SeatPlayerInfo(P4, "P4"),
                new SeatPlayerInfo(P5, "P5"),
                new SeatPlayerInfo(P6, "P6")
        ));

        List<Card> all36 = new ArrayList<>();
        for (Suit s : Suit.values()) {
            for (Rank r : Rank.values()) {
                if (r.getValue() >= 6) {
                    all36.add(new Card(s, r));
                }
            }
        }
        Card lastCard = all36.get(35);

        assertTrue(engine.startGameWithDeck(P1, all36));
        assertEquals(0, engine.getDeckCount());
        assertNull(engine.getBottomTrumpCard());
        assertEquals(lastCard.suit(), engine.getTrumpSuit());
        for (DurakPlayerSeatState ps : engine.getMatchPlayersView()) {
            assertEquals(6, ps.getHand().size());
        }
    }

    @Test
    void boutLimit_fiveBeforeFirstBito_sixAfterFirstBito_withManualDraw() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.SEVEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.DIAMONDS, Rank.NINE)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2), new Card(Suit.HEARTS, Rank.TEN))));

        assertEquals(5, engine.getMaxBoutCards());
        assertFalse(engine.isFirstBitoHappened());

        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.EIGHT), 0));
        assertTrue(engine.declareBitoOrPass(P1));

        // Enters manual DRAWING phase: P1 must draw first, P2 cannot cut in line!
        assertEquals(DurakGamePhase.DRAWING, engine.getPhase());
        assertEquals(P1, engine.getCurrentDrawerUuid());
        assertFalse(engine.drawCardFromDeck(P2));
        assertTrue(engine.drawCardFromDeck(P1));

        assertEquals(DurakGamePhase.DRAWING, engine.getPhase());
        assertEquals(P2, engine.getCurrentDrawerUuid());
        assertTrue(engine.drawCardFromDeck(P2));

        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());
        assertTrue(engine.isFirstBitoHappened());
        assertEquals(6, engine.getMaxBoutCards());
        assertEquals(2, engine.getDiscardCount());
    }

    @Test
    void perevodnoy_transferChainAndForbiddenAfterDefense() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        assertTrue(engine.toggleMode(P1));
        assertEquals(DurakGameMode.PEREVODNOY, engine.getMode());
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.KING)
        );
        List<Card> h2 = List.of(
                new Card(Suit.HEARTS, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE),
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.JACK),
                new Card(Suit.SPADES, Rank.QUEEN), new Card(Suit.SPADES, Rank.KING)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE),
                new Card(Suit.DIAMONDS, Rank.TEN), new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.DIAMONDS, Rank.QUEEN), new Card(Suit.DIAMONDS, Rank.KING)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.SIX))));

        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.EIGHT)));
        assertTrue(engine.canCardTransfer(1, new Card(Suit.HEARTS, Rank.EIGHT)));

        // P2 transfers to P3
        assertTrue(engine.playTransferCard(P2, new Card(Suit.HEARTS, Rank.EIGHT)));
        assertEquals(P2, engine.getMainAttackerUuid());
        assertEquals(P3, engine.getDefenderUuid());
        assertEquals(2, engine.getTableSlotsView().size());

        // Chain transfer: P3 transfers to P1
        assertTrue(engine.playTransferCard(P3, new Card(Suit.SPADES, Rank.EIGHT)));
        assertEquals(P3, engine.getMainAttackerUuid());
        assertEquals(P1, engine.getDefenderUuid());
        assertEquals(3, engine.getTableSlotsView().size());

        // Once P1 defends one card, transferring must be forbidden
        assertTrue(engine.playDefendCard(P1, new Card(Suit.CLUBS, Rank.NINE), 0));
        assertFalse(engine.canCardTransfer(0, new Card(Suit.CLUBS, Rank.TEN)));
    }

    @Test
    void takingThrowIn_andManualDrawOrder() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE),
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.JACK)
        );
        List<Card> h2 = List.of(
                new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN),
                new Card(Suit.DIAMONDS, Rank.JACK), new Card(Suit.DIAMONDS, Rank.QUEEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.JACK)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.ACE))));

        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.declareTake(P2));
        assertEquals(DurakGamePhase.TAKING_THROW_IN, engine.getPhase());

        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.SIX)));
        assertTrue(engine.declareBitoOrPass(P1));
        assertTrue(engine.declareBitoOrPass(P3));

        // Manual draw order: P1 draws 1, then P3 draws 1 (P2 already has 8 cards)
        assertEquals(DurakGamePhase.DRAWING, engine.getPhase());
        assertEquals(P1, engine.getCurrentDrawerUuid());
        assertTrue(engine.drawCardFromDeck(P1));
        assertEquals(P3, engine.getCurrentDrawerUuid());
        assertTrue(engine.drawCardFromDeck(P3));

        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());
        assertEquals(8, engine.getMatchPlayersView().get(1).getHand().size());
        assertEquals(6, engine.getMatchPlayersView().get(0).getHand().size());
        assertEquals(6, engine.getMatchPlayersView().get(2).getHand().size());
        assertEquals(P3, engine.getMainAttackerUuid());
        assertEquals(P1, engine.getDefenderUuid());
    }

    @Test
    void midMatchLeave_pausesAndVoteReplacesWithBotToResume() {
        DurakGameEngine engine = new DurakGameEngine(new Random(2));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P2);
        assertTrue(engine.startGame(P1));

        Card opening = engine.getMatchPlayersView().get(0).getHand().get(0);
        assertTrue(engine.playAttackCard(P1, opening));

        // Defender P2 stands up mid-bout -> game enters PAUSED preserving P2's hand!
        engine.notifyPlayerLeft(P2);
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());
        assertEquals(6, engine.getMatchPlayersView().get(1).getHand().size());
        assertFalse(engine.playAttackCard(P1, engine.getMatchPlayersView().get(0).getHand().get(0)));

        // Strict majority (>50%) of remaining humans (2 present -> 2 votes required)
        assertTrue(engine.voteReplaceWithBot(P1));
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());
        assertFalse(engine.voteReplaceWithBot(P1)); // duplicate vote rejected
        assertTrue(engine.voteReplaceWithBot(P3));
        // Race-condition guard: concurrent click after resume returns false cleanly
        assertFalse(engine.voteReplaceWithBot(P3));

        // Substituted bot takes over P2's exact 6 cards and resumes DEFENDING!
        assertEquals(DurakGamePhase.DEFENDING, engine.getPhase());
        UUID botReplacementId = engine.getMatchPlayersView().get(1).getUuid();
        assertTrue(DurakGameEngine.isBotUuid(botReplacementId));
        assertEquals(6, engine.getMatchPlayersView().get(1).getHand().size());
        assertTrue(engine.hasPendingBotMove());
        assertTrue(engine.tickBotStep());

        // Mid-match bot seat takeover: P4 takes over the bot's seat seamlessly, while existing player P1 is rejected
        UUID p4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
        int rawSlot = engine.getMatchPlayersView().get(1).getChairSlotIndex();
        int botSlot = rawSlot >= 0 ? rawSlot : 1;
        assertFalse(engine.replaceBotWithPlayer(botSlot, P1, "Alice"));
        List<Card> botHandBefore = List.copyOf(engine.getMatchPlayersView().get(1).getHand());
        assertTrue(engine.replaceBotWithPlayer(botSlot, p4, "Dave"));
        // Race-condition guard: second player taking same slot is rejected
        UUID p5 = UUID.fromString("00000000-0000-0000-0000-000000000005");
        assertFalse(engine.replaceBotWithPlayer(botSlot, p5, "Eve"));
        assertEquals(p4, engine.getMatchPlayersView().get(1).getUuid());
        assertEquals(botHandBefore, engine.getMatchPlayersView().get(1).getHand());
    }

    @Test
    void midMatchLeave_leaverReturningResumesPausedMatch() {
        DurakGameEngine engine = new DurakGameEngine(new Random(3));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        assertTrue(engine.startGame(P1));
        DurakGamePhase beforePause = engine.getPhase();

        engine.notifyPlayerLeft(P2);
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());

        // P2 sits back down -> automatically resumes!
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        assertEquals(beforePause, engine.getPhase());
    }

    @Test
    void soloVsBots_humanLeaves_autoPausesAndResumes() {
        DurakGameEngine engine = new DurakGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice")));
        assertTrue(engine.addBot(P1));
        assertTrue(engine.startGame(P1));
        DurakGamePhase beforePause = engine.getPhase();
        assertTrue(engine.isSoloVsBots());

        engine.notifyPlayerLeft(P1);
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());
        assertFalse(engine.tickBotStep());

        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice")));
        assertEquals(beforePause, engine.getPhase());
    }

    @Test
    void antiCheatSnapshot_hidesOpponentHandsAndDeck() {
        DurakGameEngine engine = new DurakGameEngine(new Random(5));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        assertTrue(engine.startGame(P1));

        DurakClientSnapshot snapP1 = engine.buildSnapshotFor(P1);
        DurakClientSnapshot snapSpectator = engine.buildSnapshotFor(P3);

        assertEquals(6, snapP1.myHand().size());
        assertFalse(snapP1.spectator());
        assertEquals(24, snapP1.deckCount());
        assertNotNull(snapP1.bottomTrumpCard());

        assertTrue(snapSpectator.spectator());
        assertTrue(snapSpectator.myHand().isEmpty());
        assertEquals(2, snapSpectator.players().size());
        assertEquals(6, snapSpectator.players().get(0).cardCount());
        assertEquals(6, snapSpectator.players().get(1).cardCount());
    }

    @Test
    void manualDrawOrder_defenderDrawsLastEvenAfterTransfer() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        assertTrue(engine.toggleMode(P1));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN),
                new Card(Suit.CLUBS, Rank.JACK), new Card(Suit.CLUBS, Rank.QUEEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN),
                new Card(Suit.SPADES, Rank.JACK), new Card(Suit.SPADES, Rank.QUEEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE),
                new Card(Suit.DIAMONDS, Rank.TEN), new Card(Suit.DIAMONDS, Rank.JACK)
        );
        List<Card> deck = buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.ACE));
        Card next0 = deck.get(18);
        Card next1 = deck.get(19);
        Card next2 = deck.get(20);
        Card next3 = deck.get(21);

        assertTrue(engine.startGameWithDeck(P1, deck));
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playTransferCard(P2, new Card(Suit.SPADES, Rank.SIX)));
        assertTrue(engine.playDefendCard(P3, new Card(Suit.CLUBS, Rank.SEVEN), 0));
        assertTrue(engine.playDefendCard(P3, new Card(Suit.SPADES, Rank.SEVEN), 1));
        assertTrue(engine.declareBitoOrPass(P1));
        assertTrue(engine.declareBitoOrPass(P2));

        // Strict manual draw order: P1 (1 card), then P2 (1 card), then P3 (2 cards, defender LAST!)
        assertEquals(DurakGamePhase.DRAWING, engine.getPhase());
        assertEquals(P1, engine.getCurrentDrawerUuid());
        assertTrue(engine.drawCardFromDeck(P1));

        assertEquals(P2, engine.getCurrentDrawerUuid());
        assertTrue(engine.drawCardFromDeck(P2));

        assertEquals(P3, engine.getCurrentDrawerUuid());
        assertTrue(engine.drawCardFromDeck(P3));
        assertEquals(P3, engine.getCurrentDrawerUuid());
        assertTrue(engine.drawCardFromDeck(P3));

        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());
        assertTrue(engine.getMatchPlayersView().get(0).getHand().contains(next0));
        assertTrue(engine.getMatchPlayersView().get(1).getHand().contains(next1));
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(next2));
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(next3));
    }

    @Test
    void soloPlayerWithBots_canAddRemoveBots_andPlayFullMatchesWithManualDraw() {
        for (DurakGameMode mode : DurakGameMode.values()) {
            for (int bots = 1; bots <= 5; bots++) {
                DurakGameEngine engine = new DurakGameEngine(new Random(100 + bots + mode.getId() * 31));
                engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "SoloPlayer")));
                assertEquals(DurakGamePhase.LOBBY, engine.getPhase());

                if (mode == DurakGameMode.PEREVODNOY) {
                    assertTrue(engine.toggleMode(P1));
                }

                for (int b = 0; b < bots; b++) {
                    assertTrue(engine.addBot(P1));
                }
                assertEquals(bots, engine.getBotCount());
                if (bots == 5) {
                    assertFalse(engine.addBot(P1));
                }

                assertTrue(engine.startGame(P1));
                assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());

                int steps = 0;
                while (engine.getPhase().isInMatch() && steps < 3000) {
                    steps++;
                    if (engine.isFirstTurnRevealActive() || engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                        engine.tickEngine();
                        continue;
                    }
                    if (engine.hasPendingBotMove()) {
                        assertTrue(engine.tickBotStep(), "Bot move failed at step " + steps);
                    } else {
                        DurakBotAI.Decision d = DurakBotAI.decide(engine, P1);
                        assertNotEquals(DurakBotAI.DecisionType.NONE, d.type(),
                                "Deadlock detected in mode=" + mode + " bots=" + bots + " phase=" + engine.getPhase());
                        boolean applied = switch (d.type()) {
                            case ATTACK -> engine.playAttackCard(P1, d.card());
                            case DEFEND -> engine.playDefendCard(P1, d.card(), d.targetSlotIndex());
                            case TRANSFER -> engine.playTransferCard(P1, d.card());
                            case TAKE -> engine.declareTake(P1);
                            case PASS_OR_BITO -> engine.declareBitoOrPass(P1);
                            case DRAW -> engine.drawCardFromDeck(P1);
                            case INSPECT_BLUFF -> engine.inspectBluff(P1, d.targetSlotIndex()).caught();
                            case NONE -> false;
                        };
                        assertTrue(applied, "Human AI move rejected: " + d);
                    }
                }
                assertEquals(DurakGamePhase.FINISHED, engine.getPhase(),
                        "Match did not finish within step limit for mode=" + mode + " bots=" + bots);
            }
        }
    }

    @Test
    void botManagement_humanPriorityClampsBotCount() {
        DurakGameEngine engine = new DurakGameEngine(new Random(77));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Host")));
        engine.setBotCount(5);
        assertEquals(5, engine.getBotCount());

        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Host"),
                new SeatPlayerInfo(P2, "Friend1"),
                new SeatPlayerInfo(P3, "Friend2")
        ));
        assertEquals(3, engine.getBotCount());
        assertTrue(engine.removeBot(P1));
        assertEquals(2, engine.getBotCount());
    }

    @Test
    void sessionScore_continuePreserves_newGameResets() {
        DurakGameEngine engine = new DurakGameEngine(new Random(55));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        assertTrue(engine.startNewSession(P1));
        assertEquals(1, engine.getRoundsPlayed());

        // Fast-forward match with AI decisions until FINISHED
        int steps = 0;
        while (engine.getPhase().isInMatch() && steps++ < 2000) {
            if (engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                engine.tickEngine();
                continue;
            }
            UUID actor = engine.getPhase() == DurakGamePhase.DRAWING
                    ? engine.getCurrentDrawerUuid()
                    : (engine.getPhase() == DurakGamePhase.DEFENDING ? engine.getDefenderUuid() : engine.getMainAttackerUuid());
            DurakBotAI.Decision d = DurakBotAI.decide(engine, actor);
            if (d.type() == DurakBotAI.DecisionType.NONE) {
                actor = actor.equals(P1) ? P2 : P1;
                d = DurakBotAI.decide(engine, actor);
            }
            switch (d.type()) {
                case ATTACK -> engine.playAttackCard(actor, d.card());
                case DEFEND -> engine.playDefendCard(actor, d.card(), d.targetSlotIndex());
                case TRANSFER -> engine.playTransferCard(actor, d.card());
                case TAKE -> engine.declareTake(actor);
                case PASS_OR_BITO -> engine.declareBitoOrPass(actor);
                case DRAW -> engine.drawCardFromDeck(actor);
                case INSPECT_BLUFF -> engine.inspectBluff(actor, d.targetSlotIndex());
                case NONE -> fail("Unexpected NONE decision");
            }
        }
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());

        int p1ScoreSum = engine.getOrCreateStats(P1).getWins()
                + engine.getOrCreateStats(P1).getLosses()
                + engine.getOrCreateStats(P1).getDraws();
        assertEquals(1, p1ScoreSum);

        // Continue preserves score & increments roundsPlayed
        assertTrue(engine.continueSession(P1));
        assertEquals(2, engine.getRoundsPlayed());
        assertEquals(1, engine.getOrCreateStats(P1).getWins()
                + engine.getOrCreateStats(P1).getLosses()
                + engine.getOrCreateStats(P1).getDraws());

        // Finish round 2 before calling startNewSession
        steps = 0;
        while (engine.getPhase().isInMatch() && steps++ < 2000) {
            if (engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                engine.tickEngine();
                continue;
            }
            UUID actor = engine.getPhase() == DurakGamePhase.DRAWING
                    ? engine.getCurrentDrawerUuid()
                    : (engine.getPhase() == DurakGamePhase.DEFENDING ? engine.getDefenderUuid() : engine.getMainAttackerUuid());
            DurakBotAI.Decision d = DurakBotAI.decide(engine, actor);
            if (d.type() == DurakBotAI.DecisionType.NONE) {
                actor = actor.equals(P1) ? P2 : P1;
                d = DurakBotAI.decide(engine, actor);
            }
            switch (d.type()) {
                case ATTACK -> engine.playAttackCard(actor, d.card());
                case DEFEND -> engine.playDefendCard(actor, d.card(), d.targetSlotIndex());
                case TRANSFER -> engine.playTransferCard(actor, d.card());
                case TAKE -> engine.declareTake(actor);
                case PASS_OR_BITO -> engine.declareBitoOrPass(actor);
                case DRAW -> engine.drawCardFromDeck(actor);
                case INSPECT_BLUFF -> engine.inspectBluff(actor, d.targetSlotIndex());
                case NONE -> fail("Unexpected NONE decision");
            }
        }
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());

        // New game resets score & roundsPlayed back to 1
        assertTrue(engine.startNewSession(P1));
        assertEquals(1, engine.getRoundsPlayed());
        assertEquals(0, engine.getOrCreateStats(P1).getWins());
        assertEquals(0, engine.getOrCreateStats(P1).getLosses());
        assertEquals(0, engine.getOrCreateStats(P1).getDraws());
    }

    @Test
    void bluff_defense_unlimitedUntilCaught_anyNonDefenderCanInspect_resetsNextRound() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        List<SeatPlayerInfo> seats = List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        );
        engine.syncSeatedPlayers(seats);
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.CLUBS, Rank.KING),
                new Card(Suit.CLUBS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.NINE)
        );
        List<Card> h2 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.SPADES, Rank.EIGHT)
        );
        List<Card> h3 = List.of(
                new Card(Suit.DIAMONDS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.QUEEN), new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.SPADES, Rank.ACE), new Card(Suit.SPADES, Rank.KING)
        );
        // Hearts are trump -> Bob has NO legal defense against Clubs Ace!
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.TEN))));
        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());
        assertEquals(1, engine.getRoundTurnIndex());
        assertTrue(engine.buildSnapshotFor(P2).viewerCanBluff());

        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.ACE)));

        // Bob bluffs with Diamonds 6 (illegal normally) — does NOT lock bluff until caught!
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SIX), 0));
        assertFalse(engine.getOrCreateStats(P2).isBluffLockedForRound());
        assertTrue(engine.buildSnapshotFor(P2).viewerCanBluff());
        assertTrue(engine.getTableSlotsView().get(0).isDefenseBluffed());
        // Anti-cheat: client snapshot MUST NOT expose the bluff flag
        assertTrue(engine.buildSnapshotFor(P1).tableSlots().get(0).isDefended());

        // Defender P2 CANNOT inspect their own defense bluff
        assertFalse(engine.inspectBluff(P2, 0).caught());

        // Carol (P3) throws Diamonds Ace (matches Ace on table); Bob CAN bluff a second time while uncaught!
        assertTrue(engine.playAttackCard(P3, new Card(Suit.DIAMONDS, Rank.ACE)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SEVEN), 1));
        assertFalse(engine.getOrCreateStats(P2).isBluffLockedForRound());
        assertTrue(engine.buildSnapshotFor(P2).viewerCanBluff());
        assertTrue(engine.getTableSlotsView().get(1).isDefenseBluffed());

        // Any active non-defender (including non-main-attacker P3) can inspect and catch defense bluff!
        DurakGameEngine.BluffCheckResult res = engine.inspectBluff(P3, 1);
        assertTrue(res.caught());
        assertEquals(1, res.slotIndex());
        assertEquals(P2, res.blufferUuid());
        assertEquals(DurakGamePhase.DEFENDING, engine.getPhase());
        assertFalse(engine.getTableSlotsView().get(1).isDefended());
        assertTrue(engine.getMatchPlayersView().get(1).getHand().contains(new Card(Suit.DIAMONDS, Rank.SEVEN)));
        assertTrue(engine.getOrCreateStats(P2).isBluffLockedForRound());
        assertFalse(engine.buildSnapshotFor(P2).viewerCanBluff());

        // Bob cannot bluff again in the same round after being caught
        assertFalse(engine.playDefendCard(P2, new Card(Suit.SPADES, Rank.SIX), 1));

        // End round and start next round via continueSessionWithDeck -> bluff lock & roundTurnIndex reset!
        engine.notifyPlayerLeft(P3);
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());
        assertTrue(engine.abortPausedMatch(P1));
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        engine.syncSeatedPlayers(seats);
        engine.setLastLoserUuid(P2);
        assertTrue(engine.continueSessionWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.TEN))));
        assertFalse(engine.getOrCreateStats(P2).isBluffLockedForRound());
        assertTrue(engine.buildSnapshotFor(P2).viewerCanBluff());
        assertEquals(1, engine.getRoundTurnIndex());
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.ACE)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SIX), 0));
    }

    @Test
    void bluff_attackAndThrowIn_unlimitedUntilCaught_caughtLocksForRoundAndRemovesSlot() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.JACK)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.SPADES, Rank.ACE),
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.QUEEN), new Card(Suit.SPADES, Rank.JACK),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN),
                new Card(Suit.SPADES, Rank.SEVEN), new Card(Suit.SPADES, Rank.EIGHT)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.TEN))));
        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());

        // Legal opening attack and defense (table ranks: 6, 8)
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.EIGHT), 0));
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());

        // Main attacker P1 bluffs with Diamonds King (rank KING is NOT on table) — not locked yet
        assertTrue(engine.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.KING)));
        assertFalse(engine.getOrCreateStats(P1).isBluffLockedForRound());
        assertTrue(engine.buildSnapshotFor(P1).viewerCanBluff());
        assertEquals(2, engine.getTableSlotsView().size());
        assertTrue(engine.getTableSlotsView().get(1).isAttackBluffed());
        assertEquals(DurakGamePhase.DEFENDING, engine.getPhase());

        // Bluffer P1 cannot catch themselves, but CAN bluff a second time while uncaught
        assertFalse(engine.inspectBluff(P1, 1).caught());
        assertTrue(engine.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.QUEEN)));
        assertEquals(3, engine.getTableSlotsView().size());
        assertTrue(engine.getTableSlotsView().get(2).isAttackBluffed());

        // Defender P2 inspects slot 1 -> CAUGHT! ALL bluffed cards by P1 (Diamonds King AND Diamonds Queen)
        // are removed and returned to P1's hand; P1 is now locked!
        DurakGameEngine.BluffCheckResult attackCaught = engine.inspectBluff(P2, 1);
        assertTrue(attackCaught.caught());
        assertEquals(1, attackCaught.slotIndex());
        assertEquals(P1, attackCaught.blufferUuid());
        assertEquals(1, engine.getTableSlotsView().size());
        assertTrue(engine.getMatchPlayersView().get(0).getHand().contains(new Card(Suit.DIAMONDS, Rank.KING)));
        assertTrue(engine.getMatchPlayersView().get(0).getHand().contains(new Card(Suit.DIAMONDS, Rank.QUEEN)));
        assertTrue(engine.getOrCreateStats(P1).isBluffLockedForRound());
        assertFalse(engine.buildSnapshotFor(P1).viewerCanBluff());

        // P1 can no longer bluff after being caught
        assertFalse(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.NINE)));
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());

        // Throw-in player P3 bluffs with Spades Queen (rank QUEEN is NOT on table)
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.QUEEN)));
        assertFalse(engine.getOrCreateStats(P3).isBluffLockedForRound());
        assertEquals(2, engine.getTableSlotsView().size());
        assertTrue(engine.getTableSlotsView().get(1).isAttackBluffed());
        assertFalse(engine.inspectBluff(P3, 1).caught());

        // Defender P2 legally defends the bluffed throw-in with Spades Ace, then inspects slot 1 ->
        // covered bluff IS recognized & recorded (P3 locked), but NO cards are returned!
        assertTrue(engine.playDefendCard(P2, new Card(Suit.SPADES, Rank.ACE), 1));
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());

        DurakGameEngine.BluffCheckResult throwInCaught = engine.inspectBluff(P2, 1);
        assertTrue(throwInCaught.caught());
        assertEquals(1, throwInCaught.slotIndex());
        assertEquals(P3, throwInCaught.blufferUuid());
        assertEquals(2, engine.getTableSlotsView().size());
        assertEquals(new Card(Suit.SPADES, Rank.QUEEN), engine.getTableSlotsView().get(1).getAttackCard());
        assertEquals(new Card(Suit.SPADES, Rank.ACE), engine.getTableSlotsView().get(1).getDefenseCard());
        assertFalse(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.SPADES, Rank.QUEEN)));
        assertFalse(engine.getMatchPlayersView().get(1).getHand().contains(new Card(Suit.SPADES, Rank.ACE)));
        assertTrue(engine.getOrCreateStats(P3).isBluffLockedForRound());
        assertFalse(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.JACK)));
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());
    }

    @Test
    void bluff_throwInDuringTaking_caughtByDefenderReturnsCardAndKeepsTakingPhase() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.CLUBS, Rank.KING),
                new Card(Suit.CLUBS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.NINE)
        );
        List<Card> h2 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.KING), new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.JACK), new Card(Suit.SPADES, Rank.TEN),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.EIGHT)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.TEN))));
        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());

        // P1 opens with Clubs Ace; P2 declares TAKE -> TAKING_THROW_IN
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.ACE)));
        assertTrue(engine.declareTake(P2));
        assertEquals(DurakGamePhase.TAKING_THROW_IN, engine.getPhase());

        // P3 bluffs a throw-in with Spades King (rank KING not on table) during TAKING_THROW_IN
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.KING)));
        assertEquals(DurakGamePhase.TAKING_THROW_IN, engine.getPhase());
        assertEquals(2, engine.getTableSlotsView().size());
        assertTrue(engine.getTableSlotsView().get(1).isAttackBluffed());
        assertFalse(engine.getOrCreateStats(P3).isBluffLockedForRound());

        // Defender P2 inspects slot 1 -> CAUGHT! Bluffed card returned to P3, phase remains TAKING_THROW_IN
        DurakGameEngine.BluffCheckResult res = engine.inspectBluff(P2, 1);
        assertTrue(res.caught());
        assertEquals(1, res.slotIndex());
        assertEquals(P3, res.blufferUuid());
        assertEquals(1, engine.getTableSlotsView().size());
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.SPADES, Rank.KING)));
        assertTrue(engine.getOrCreateStats(P3).isBluffLockedForRound());
        assertEquals(DurakGamePhase.TAKING_THROW_IN, engine.getPhase());
    }

    @Test
    void epolets_progressionAndFinalBoutCardsStayVisible() {
        // Test 6-player empty deck endgame scenario where loser is hung with a pair of 6s -> Private (level 1),
        // and verify final bout cards stay visible on table in FINISHED state.
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "P1"),
                new SeatPlayerInfo(P2, "P2")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.EIGHT)
        );
        List<Card> h2 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.CLUBS, Rank.NINE)
        );
        List<Card> deck = buildDeck(List.of(h1, h2), new Card(Suit.HEARTS, Rank.ACE));
        assertTrue(engine.startNewSessionWithDeck(P1, deck));

        // Verify DurakEpoletRank progression targets
        assertEquals(Rank.SIX, DurakEpoletRank.fromLevel(0).getNextTargetRank());
        assertEquals(Rank.SEVEN, DurakEpoletRank.fromLevel(1).getNextTargetRank());
        assertEquals(Rank.ACE, DurakEpoletRank.fromLevel(8).getNextTargetRank());
        assertNull(DurakEpoletRank.fromLevel(9).getNextTargetRank());

        // Drain the deck artificially via a full bot match and verify final bout cards remain visible in FINISHED
        int steps = 0;
        while (engine.getPhase().isInMatch() && steps++ < 2000) {
            if (engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                engine.tickEngine();
                continue;
            }
            UUID actor = engine.getPhase() == DurakGamePhase.DRAWING
                    ? engine.getCurrentDrawerUuid()
                    : (engine.getPhase() == DurakGamePhase.DEFENDING ? engine.getDefenderUuid() : engine.getMainAttackerUuid());
            DurakBotAI.Decision d = DurakBotAI.decide(engine, actor);
            if (d.type() == DurakBotAI.DecisionType.NONE) {
                actor = actor.equals(P1) ? P2 : P1;
                d = DurakBotAI.decide(engine, actor);
            }
            switch (d.type()) {
                case ATTACK -> engine.playAttackCard(actor, d.card());
                case DEFEND -> engine.playDefendCard(actor, d.card(), d.targetSlotIndex());
                case TRANSFER -> engine.playTransferCard(actor, d.card());
                case TAKE -> engine.declareTake(actor);
                case PASS_OR_BITO -> engine.declareBitoOrPass(actor);
                case DRAW -> engine.drawCardFromDeck(actor);
                case INSPECT_BLUFF -> engine.inspectBluff(actor, d.targetSlotIndex());
                case NONE -> fail("Unexpected NONE");
            }
        }
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertFalse(engine.getTableSlotsView().isEmpty(), "Final bout cards must stay visible in FINISHED!");
    }

    @Test
    void epolets_awardsForOneToFourCards_andRejectsMixedOrNonDefender() {
        DurakPlayerSessionStats stats = new DurakPlayerSessionStats();

        // Mixed ranks rejected
        assertEquals(0, DurakMoveValidator.evaluateEpolets(
                true, true, List.of(
                        new DurakTableSlot(new Card(Suit.CLUBS, Rank.SIX), P1),
                        new DurakTableSlot(new Card(Suit.CLUBS, Rank.SEVEN), P1)
                ), stats));

        // Non-defender loser rejected
        assertEquals(0, DurakMoveValidator.evaluateEpolets(
                true, false, List.of(new DurakTableSlot(new Card(Suit.CLUBS, Rank.SIX), P1)), stats));

        // 1 card -> level 1 (target SIX)
        assertEquals(1, DurakMoveValidator.evaluateEpolets(
                true, true, List.of(new DurakTableSlot(new Card(Suit.CLUBS, Rank.SIX), P1)), stats));

        // 2 cards -> level 2 (target SEVEN)
        assertEquals(2, DurakMoveValidator.evaluateEpolets(
                true, true, List.of(
                        new DurakTableSlot(new Card(Suit.CLUBS, Rank.SEVEN), P1),
                        new DurakTableSlot(new Card(Suit.SPADES, Rank.SEVEN), P1)
                ), stats));

        // 3 cards -> level 3 (target EIGHT)
        assertEquals(3, DurakMoveValidator.evaluateEpolets(
                true, true, List.of(
                        new DurakTableSlot(new Card(Suit.CLUBS, Rank.EIGHT), P1),
                        new DurakTableSlot(new Card(Suit.SPADES, Rank.EIGHT), P1),
                        new DurakTableSlot(new Card(Suit.DIAMONDS, Rank.EIGHT), P1)
                ), stats));

        // 4 cards -> level 4 (target NINE)
        assertEquals(4, DurakMoveValidator.evaluateEpolets(
                true, true, List.of(
                        new DurakTableSlot(new Card(Suit.CLUBS, Rank.NINE), P1),
                        new DurakTableSlot(new Card(Suit.SPADES, Rank.NINE), P1),
                        new DurakTableSlot(new Card(Suit.DIAMONDS, Rank.NINE), P1),
                        new DurakTableSlot(new Card(Suit.HEARTS, Rank.NINE), P1)
                ), stats));
    }

    @Test
    void epolets_allowsHangingFourCardsEvenWhenDefenderHasFewerCards() {
        DurakGameEngine engine = new DurakGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "P1"),
                new SeatPlayerInfo(P2, "P2")
        ));
        engine.setLastLoserUuid(P2);

        // Start a deterministic deck, then drain deck & set up endgame hands directly
        List<Card> deck = new ArrayList<>();
        for (Suit s : Suit.values()) {
            for (Rank r : Rank.values()) {
                if (r.getValue() >= 6) deck.add(new Card(s, r));
            }
        }
        assertTrue(engine.startGameWithDeck(P1, deck));
        assertTrue(engine.getDeckFieldForTest().size() > 0);
        engine.getDeckFieldForTest().clear();

        DurakPlayerSeatState p1 = engine.getMatchPlayersView().get(0);
        DurakPlayerSeatState p2 = engine.getMatchPlayersView().get(1);
        p1.getHand().clear();
        p2.getHand().clear();

        // P1 attacks with four 6s; P2 (next epaulet rank SIX) has only 1 card and takes
        p1.getHand().addAll(List.of(
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SIX),
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.HEARTS, Rank.SIX)
        ));
        p2.getHand().add(new Card(Suit.CLUBS, Rank.ACE));

        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.declareTake(P2));
        assertEquals(DurakGamePhase.TAKING_THROW_IN, engine.getPhase());
        assertTrue(engine.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.SIX)));
        assertTrue(engine.playAttackCard(P1, new Card(Suit.SPADES, Rank.SIX)));
        assertTrue(engine.playAttackCard(P1, new Card(Suit.HEARTS, Rank.SIX)));

        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, engine.getPhase());
        assertTrue(engine.acceptFinalBluffCheck(P2));
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertEquals(4, engine.getTableSlotsView().size());
        assertTrue(engine.buildSnapshotFor(P1).lastMatchEpoletsAwarded());
        assertEquals(1, engine.buildSnapshotFor(P1).lastMatchEpoletsLevel());
    }

    @Test
    void epolets_botHangsAllThreeMatchingCardsWhenAvailable() {
        DurakGameEngine engine = new DurakGameEngine(new Random(9));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P2, "P2")
        ));
        assertTrue(engine.addBot(P2));
        engine.setLastLoserUuid(P2);

        List<Card> deck = new ArrayList<>();
        for (Suit s : Suit.values()) {
            for (Rank r : Rank.values()) {
                if (r.getValue() >= 6) deck.add(new Card(s, r));
            }
        }
        assertTrue(engine.startGameWithDeck(P2, deck));
        engine.getDeckFieldForTest().clear();

        DurakPlayerSeatState botSeat = engine.getMatchPlayersView().stream()
                .filter(ps -> !ps.getUuid().equals(P2)).findFirst().orElseThrow();
        UUID bot = botSeat.getUuid();
        DurakPlayerSeatState p2Seat = engine.getMatchPlayersView().stream()
                .filter(ps -> ps.getUuid().equals(P2)).findFirst().orElseThrow();
        botSeat.getHand().clear();
        p2Seat.getHand().clear();

        // Give bot three 6s so it leads and hangs all 3 onto P2 (emptying its hand -> FINISHED with epaulets)
        List<Card> botSixes = new ArrayList<>();
        for (Suit s : Suit.values()) {
            if (botSixes.size() < 3) {
                botSixes.add(new Card(s, Rank.SIX));
            }
        }
        botSeat.getHand().addAll(botSixes);
        p2Seat.getHand().add(new Card(Suit.CLUBS, Rank.ACE));

        DurakBotAI.Decision d1 = DurakBotAI.decide(engine, bot);
        assertEquals(DurakBotAI.DecisionType.ATTACK, d1.type());
        assertEquals(Rank.SIX, d1.card().rank());
        assertTrue(engine.playAttackCard(bot, d1.card()));

        assertTrue(engine.declareTake(P2));
        for (int i = 0; i < 2; i++) {
            DurakBotAI.Decision dn = DurakBotAI.decide(engine, bot);
            assertEquals(DurakBotAI.DecisionType.ATTACK, dn.type());
            assertEquals(Rank.SIX, dn.card().rank());
            assertTrue(engine.playAttackCard(bot, dn.card()));
        }

        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, engine.getPhase());
        assertTrue(engine.acceptFinalBluffCheck(P2));
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertEquals(3, engine.getTableSlotsView().size());
        assertTrue(engine.buildSnapshotFor(P2).lastMatchEpoletsAwarded());
    }

    @Test
    void boutLimit_firstBoutFive_becomesSixEvenWhenDefenderTakes() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        engine.setLastLoserUuid(P2);

        assertTrue(engine.startGame(P1));
        assertEquals(5, engine.getMaxBoutCards());
        assertFalse(engine.isFirstBitoHappened());

        Card opening = engine.getMatchPlayersView().get(0).getHand().get(0);
        assertTrue(engine.playAttackCard(P1, opening));
        assertTrue(engine.declareTake(P2));
        assertTrue(engine.declareBitoOrPass(P1));
        completeManualDrawing(engine);

        // Even though defender TOOK on bout 1, bout 2 must now use the standard limit of 6!
        assertTrue(engine.isFirstBitoHappened());
        assertEquals(6, engine.getMaxBoutCards());
    }

    @Test
    void handSorting_blackSuitsFirstThenRed_ascendingByRank() {
        List<Card> unsorted = new ArrayList<>(List.of(
                new Card(Suit.DIAMONDS, Rank.ACE),
                new Card(Suit.HEARTS, Rank.KING),
                new Card(Suit.CLUBS, Rank.TEN),
                new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.DIAMONDS, Rank.SIX),
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.SIX)
        ));
        // Even when a black suit (SPADES) is trump, black suits stay first, then red, ascending within each suit
        unsorted.sort(Card.handDisplayComparator());

        List<Card> expected = List.of(
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.CLUBS, Rank.TEN),
                new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.HEARTS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.ACE)
        );
        assertEquals(expected, unsorted);
    }

    @Test
    void returnToLobby_resetsRoundsPlayedCounter() {
        DurakGameEngine engine = new DurakGameEngine(new Random(55));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        assertTrue(engine.startGame(P1));
        assertEquals(1, engine.getRoundsPlayed());

        int steps = 0;
        while (engine.getPhase().isInMatch() && steps++ < 2000) {
            if (engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                engine.tickEngine();
                continue;
            }
            UUID actor = engine.getPhase() == DurakGamePhase.DRAWING
                    ? engine.getCurrentDrawerUuid()
                    : (engine.getPhase() == DurakGamePhase.DEFENDING ? engine.getDefenderUuid() : engine.getMainAttackerUuid());
            DurakBotAI.Decision d = DurakBotAI.decide(engine, actor);
            if (d.type() == DurakBotAI.DecisionType.NONE) {
                actor = actor.equals(P1) ? P2 : P1;
                d = DurakBotAI.decide(engine, actor);
            }
            switch (d.type()) {
                case ATTACK -> engine.playAttackCard(actor, d.card());
                case DEFEND -> engine.playDefendCard(actor, d.card(), d.targetSlotIndex());
                case TRANSFER -> engine.playTransferCard(actor, d.card());
                case TAKE -> engine.declareTake(actor);
                case PASS_OR_BITO -> engine.declareBitoOrPass(actor);
                case DRAW -> engine.drawCardFromDeck(actor);
                case INSPECT_BLUFF -> engine.inspectBluff(actor, d.targetSlotIndex());
                case NONE -> fail("Unexpected NONE");
            }
        }
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertTrue(engine.returnToLobby(P2));
        assertEquals(DurakGamePhase.LOBBY, engine.getPhase());
        assertEquals(0, engine.getRoundsPlayed());
    }

    @Test
    void equalTableRights_anySeatedPlayerControlsTable_spectatorCannot() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));

        // No host role exposed in snapshots
        DurakClientSnapshot snapP2 = engine.buildSnapshotFor(P2);
        assertNull(snapP2.hostUuid());
        assertTrue(snapP2.canStartGame());
        assertTrue(snapP2.canToggleMode());
        assertTrue(snapP2.canAddBot());
        assertTrue(snapP2.players().stream().noneMatch(DurakClientSnapshot.PlayerPublicInfo::host));

        // Spectator P4 cannot control table
        DurakClientSnapshot snapSpec = engine.buildSnapshotFor(P4);
        assertFalse(snapSpec.canStartGame());
        assertFalse(snapSpec.canToggleMode());
        assertFalse(snapSpec.canAddBot());
        assertFalse(engine.toggleMode(P4));
        assertFalse(engine.addBot(P4));
        assertFalse(engine.startGame(P4));

        // P2 and P3 have full control equal to P1
        assertTrue(engine.toggleMode(P2));
        assertEquals(DurakGameMode.PEREVODNOY, engine.getMode());
        assertTrue(engine.addBot(P3));
        assertEquals(1, engine.getBotCount());
        assertTrue(engine.removeBot(P2));
        assertEquals(0, engine.getBotCount());
        assertTrue(engine.startGame(P3));
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());

        // Mid-match pause: any seated player can abort
        engine.notifyPlayerLeft(P1);
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());
        assertTrue(engine.buildSnapshotFor(P2).canAbortPausedMatch());
        assertFalse(engine.buildSnapshotFor(P4).canAbortPausedMatch());
        assertFalse(engine.abortPausedMatch(P4));
        assertTrue(engine.abortPausedMatch(P2));
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());

        // Any seated player can return to lobby
        assertTrue(engine.buildSnapshotFor(P3).canReturnToLobby());
        assertFalse(engine.returnToLobby(P4));
        assertTrue(engine.returnToLobby(P3));
        assertEquals(DurakGamePhase.LOBBY, engine.getPhase());
    }

    @Test
    void youtubeUrlValidator_acceptsValidUrlsAndRejectsOthers() {
        String id = "dQw4w9WgXcQ";
        String canonical = "https://www.youtube.com/watch?v=" + id;

        assertEquals("", YoutubeUrlValidator.normalizeOrNull(null));
        assertEquals("", YoutubeUrlValidator.normalizeOrNull("   "));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull(id));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://www.youtube.com/watch?v=" + id));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://youtube.com/watch?v=" + id + "&t=42s"));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://music.youtube.com/watch?v=" + id + "&list=PL123"));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://m.youtube.com/watch?v=" + id));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://youtu.be/" + id + "?si=abc"));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("youtu.be/" + id));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://www.youtube.com/shorts/" + id));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://www.youtube.com/live/" + id));
        assertEquals(canonical, YoutubeUrlValidator.normalizeOrNull("https://www.youtube.com/embed/" + id));

        assertEquals("https://radio.example.com/stream.mp3",
                YoutubeUrlValidator.normalizeOrNull("https://radio.example.com/stream.mp3"));

        assertNull(YoutubeUrlValidator.normalizeOrNull("not a url"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("file:///C:/music/song.mp3"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("javascript:alert(1)"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("https://www.youtube.com/watch?v=short"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("ftp://youtu.be/" + id));
    }

    @Test
    void bluff_botDetectChanceCurve_smoothEaseOutFrom20To70Percent() {
        assertEquals(0.20, DurakGameEngine.computeBotBluffDetectChance(0), 1e-9);
        assertEquals(0.20, DurakGameEngine.computeBotBluffDetectChance(1), 1e-9);
        assertEquals(0.70, DurakGameEngine.computeBotBluffDetectChance(8), 1e-9);
        assertEquals(0.70, DurakGameEngine.computeBotBluffDetectChance(12), 1e-9);

        double prev = DurakGameEngine.computeBotBluffDetectChance(1);
        for (int turn = 2; turn <= 8; turn++) {
            double cur = DurakGameEngine.computeBotBluffDetectChance(turn);
            assertTrue(cur > prev, "Detection chance must strictly increase from turn " + (turn - 1) + " to " + turn);
            assertTrue(cur <= 0.70 + 1e-9);
            prev = cur;
        }
    }

    @Test
    void bluff_roundTurnIndex_incrementsAcrossBoutsAndResetsOnNewRound() {
        DurakGameEngine engine = new DurakGameEngine(new Random(1));
        List<SeatPlayerInfo> seats = List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        );
        engine.syncSeatedPlayers(seats);
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.SEVEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.DIAMONDS, Rank.NINE)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2), new Card(Suit.HEARTS, Rank.TEN))));
        assertEquals(1, engine.getRoundTurnIndex());

        // Bout 1: P1 attacks, P2 defends, P1 calls Bito -> manual draw -> Bout 2
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.EIGHT), 0));
        assertTrue(engine.declareBitoOrPass(P1));
        completeManualDrawing(engine);
        assertEquals(2, engine.getRoundTurnIndex());

        // Bout 2: P2 attacks, P1 takes, P2 passes -> manual draw -> Bout 3
        assertTrue(engine.playAttackCard(P2, new Card(Suit.SPADES, Rank.EIGHT)));
        assertTrue(engine.declareTake(P1));
        assertTrue(engine.declareBitoOrPass(P2));
        completeManualDrawing(engine);
        assertEquals(3, engine.getRoundTurnIndex());

        // Abort & start next round -> roundTurnIndex resets to 1
        engine.notifyPlayerLeft(P2);
        assertTrue(engine.abortPausedMatch(P1));
        engine.syncSeatedPlayers(seats);
        assertTrue(engine.continueSessionWithDeck(P1, buildDeck(List.of(h1, h2), new Card(Suit.HEARTS, Rank.TEN))));
        assertEquals(1, engine.getRoundTurnIndex());
    }

    @Test
    void bluff_contextualBotMagnifier_onlyPairOwnerBotInspectsDefenseBluffPhysically() {
        List<Card> hHuman = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.SPADES, Rank.EIGHT)
        );
        List<Card> hBot1 = List.of(
                new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.CLUBS, Rank.KING),
                new Card(Suit.CLUBS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.NINE)
        );
        List<Card> hBot2 = List.of(
                new Card(Suit.DIAMONDS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.QUEEN), new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.DIAMONDS, Rank.TEN), new Card(Suit.DIAMONDS, Rank.NINE)
        );
        List<Card> hBot3 = List.of(
                new Card(Suit.SPADES, Rank.ACE), new Card(Suit.SPADES, Rank.KING),
                new Card(Suit.SPADES, Rank.QUEEN), new Card(Suit.SPADES, Rank.JACK),
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.NINE)
        );
        List<Card> hBot4 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.HEARTS, Rank.SIX),
                new Card(Suit.HEARTS, Rank.SEVEN), new Card(Suit.HEARTS, Rank.EIGHT)
        );
        List<Card> fixedDeck = buildDeck(List.of(hHuman, hBot1, hBot2, hBot3, hBot4), new Card(Suit.HEARTS, Rank.ACE));

        int trials = 200;
        int caughtCount = 0;
        Random sharedRng = new Random(12345L);

        for (int t = 0; t < trials; t++) {
            DurakGameEngine engine = new DurakGameEngine(sharedRng);
            engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Human", 0)));
            for (int b = 0; b < 4; b++) {
                assertTrue(engine.addBot(P1));
            }
            engine.setLastLoserUuid(P1);
            assertTrue(engine.startGameWithDeck(P1, fixedDeck));
            assertEquals(P1, engine.getDefenderUuid());
            assertEquals(1, engine.getRoundTurnIndex());

            // Main attacker bot opens with Clubs 6
            assertTrue(engine.tickBotStep());
            assertEquals(DurakGamePhase.DEFENDING, engine.getPhase());

            // Human bluffs defense with Diamonds 6 (WRONG_COLOR_DEFENSE on Clubs 6 -> base 0.60)
            assertTrue(engine.playDefendCard(P1, new Card(Suit.DIAMONDS, Rank.SIX), 0));
            assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());

            // Advance engine ticks so the owning attacker bot physically runs its 4-phase magnifier cycle
            boolean caughtThisTrial = false;
            for (int tick = 0; tick < 140; tick++) {
                engine.tickEngine();
                for (var ev : engine.drainPendingEvents()) {
                    if (ev instanceof DurakEvent.BluffCaught bc) {
                        caughtThisTrial = true;
                        assertEquals(P1, bc.blufferUuid());
                    }
                }
                if (caughtThisTrial) {
                    break;
                }
            }
            if (caughtThisTrial) {
                caughtCount++;
                assertTrue(engine.getOrCreateStats(P1).isBluffLockedForRound());
            } else {
                assertFalse(engine.getOrCreateStats(P1).isBluffLockedForRound());
            }
        }

        double rate = (double) caughtCount / trials;
        // Two-stage roll: elevated WRONG_COLOR_DEFENSE inspect (~0.98 in early round) * catch (~0.80) -> ~0.78
        assertTrue(rate > 0.65 && rate < 0.92,
                "Expected early-round WRONG_COLOR_DEFENSE two-stage catch rate (~0.78), but got " + rate + " (" + caughtCount + "/" + trials + ")");
    }

    @Test
    void throwIn_strictlyNeighborsOfDefender_passDoesNotTransferRight() {
        DurakGameEngine engine = new DurakGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "P1"),
                new SeatPlayerInfo(P2, "P2"),
                new SeatPlayerInfo(P3, "P3"),
                new SeatPlayerInfo(P4, "P4")
        ));

        // P1 has highest trump (Hearts Ace) so P1 attacks, P2 defends, neighbors of P2 are P1 and P3. P4 is NOT a neighbor!
        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.KING), new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE),
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.JACK)
        );
        List<Card> h4 = List.of(
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.HEARTS, Rank.EIGHT),
                new Card(Suit.HEARTS, Rank.NINE), new Card(Suit.HEARTS, Rank.TEN),
                new Card(Suit.HEARTS, Rank.JACK), new Card(Suit.HEARTS, Rank.QUEEN)
        );

        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3, h4), new Card(Suit.HEARTS, Rank.SEVEN))));
        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());

        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.KING), 0));
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());

        // Non-neighbor P4 cannot throw in a matching SIX nor pass
        assertFalse(engine.playAttackCard(P4, new Card(Suit.SPADES, Rank.SIX)));
        assertFalse(engine.declareBitoOrPass(P4));

        // Even after neighbor P1 passes, throw-in right does NOT transfer to P4
        assertTrue(engine.declareBitoOrPass(P1));
        assertFalse(engine.playAttackCard(P4, new Card(Suit.SPADES, Rank.SIX)));

        // Neighbor P3 can still throw in their matching SIX
        assertTrue(engine.playAttackCard(P3, new Card(Suit.DIAMONDS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.QUEEN), 1));
        // Both neighbors (P1 and P3) pass -> bout finishes automatically (P4 does NOT block)
        assertTrue(engine.declareBitoOrPass(P1));
        assertTrue(engine.declareBitoOrPass(P3));
        assertNotEquals(DurakGamePhase.ATTACKING, engine.getPhase());
    }

    @Test
    void bluffCaught_returnsAllInvalidCardsOfBlufferToHand() {
        DurakGameEngine engine = new DurakGameEngine(new Random(9));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "P1"),
                new SeatPlayerInfo(P2, "P2"),
                new SeatPlayerInfo(P3, "P3")
        ));

        // P1 attacks with Clubs 6; P2 defends with Clubs 8.
        // P3 (neighbor of P2) bluffs with Spades Jack (invalid rank) and then plays Diamonds Jack (depends on illegal Jack rank).
        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.JACK)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.JACK), new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.SPADES, Rank.SEVEN), new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN)
        );

        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.SEVEN))));
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.EIGHT), 0));

        // P3 throws illegal Spades Jack (bluff) and then Diamonds Jack (valid only because of illegal Spades Jack)
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.JACK)));
        assertTrue(engine.playAttackCard(P3, new Card(Suit.DIAMONDS, Rank.JACK)));
        assertEquals(3, engine.getTableSlotsView().size());
        assertEquals(4, engine.getMatchPlayersView().get(2).getHand().size());

        // P2 catches P3's bluff on slot 1 -> BOTH Spades Jack AND Diamonds Jack must return to P3's hand!
        DurakGameEngine.BluffCheckResult caught = engine.inspectBluff(P2, 1);
        assertTrue(caught.caught());
        assertEquals(P3, caught.blufferUuid());
        assertEquals(1, engine.getTableSlotsView().size());
        assertEquals(6, engine.getMatchPlayersView().get(2).getHand().size());
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.SPADES, Rank.JACK)));
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.DIAMONDS, Rank.JACK)));
    }

    @Test
    void bluff_permissions_ownerOnlyForDefense_defenderOnlyForAttack_othersAndSpectatorsDenied() {
        DurakGameEngine engine = new DurakGameEngine(new Random(11));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol"),
                new SeatPlayerInfo(P4, "Dave")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.CLUBS, Rank.KING),
                new Card(Suit.CLUBS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.NINE)
        );
        List<Card> h2 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.SPADES, Rank.EIGHT)
        );
        List<Card> h3 = List.of(
                new Card(Suit.DIAMONDS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN),
                new Card(Suit.SPADES, Rank.JACK), new Card(Suit.SPADES, Rank.QUEEN)
        );
        List<Card> h4 = List.of(
                new Card(Suit.HEARTS, Rank.SIX), new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.HEARTS, Rank.EIGHT), new Card(Suit.HEARTS, Rank.NINE),
                new Card(Suit.HEARTS, Rank.TEN), new Card(Suit.HEARTS, Rank.JACK)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3, h4), new Card(Suit.HEARTS, Rank.ACE))));
        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());

        // Slot 0: P1 opens with Clubs Ace; P2 bluffs defense with Diamonds 6
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.ACE)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SIX), 0));

        // Slot 1: P3 (neighbor) bluffs throw-in with Spades Queen (not on table)
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.QUEEN)));

        // Defender P2 cannot inspect own defense bluff (slot 0)
        assertFalse(engine.inspectBluff(P2, 0).caught());
        // Throw-in P3 cannot inspect P1's slot 0 defense bluff
        assertFalse(engine.inspectBluff(P3, 0).caught());
        // Main attacker P1 cannot inspect P3's slot 1 attack bluff
        assertFalse(engine.inspectBluff(P1, 1).caught());
        // Uninvolved player P4 cannot inspect either slot
        assertFalse(engine.inspectBluff(P4, 0).caught());
        assertFalse(engine.inspectBluff(P4, 1).caught());
        // Spectator P5 cannot inspect either slot
        assertFalse(engine.inspectBluff(P5, 0).caught());
        assertFalse(engine.inspectBluff(P5, 1).caught());

        // Defender P2 CAN inspect P3's throw-in bluff (slot 1) -> caught & removed!
        DurakGameEngine.BluffCheckResult atkCaught = engine.inspectBluff(P2, 1);
        assertTrue(atkCaught.caught());
        assertEquals(P3, atkCaught.blufferUuid());
        assertEquals(1, engine.getTableSlotsView().size());
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.SPADES, Rank.QUEEN)));

        // Owner P1 CAN inspect defense bluff on P1's own slot 0 -> caught & returned to P2!
        DurakGameEngine.BluffCheckResult defCaught = engine.inspectBluff(P1, 0);
        assertTrue(defCaught.caught());
        assertEquals(P2, defCaught.blufferUuid());
        assertFalse(engine.getTableSlotsView().get(0).isDefended());
        assertTrue(engine.getMatchPlayersView().get(1).getHand().contains(new Card(Suit.DIAMONDS, Rank.SIX)));
        assertEquals(DurakGamePhase.DEFENDING, engine.getPhase());
    }

    @Test
    void bluff_attackCascade_returnsDependentCardsFromOtherPlayersToOwners_respectsChronology() {
        DurakGameEngine engine = new DurakGameEngine(new Random(13));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P2);

        // Hearts trump. P1 opens 6C. P3 bluffs JS (invalid). P1 throws JD (only legal due to JS).
        // P2 defends 6C with JC (same rank J, played AFTER JD!) and covers JD with QD.
        // P3 throws QC (only legal due to QD -> JD -> JS!).
        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.CLUBS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.JACK), new Card(Suit.DIAMONDS, Rank.QUEEN),
                new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.JACK), new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.SEVEN), new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.TEN))));

        // Step 0: P1 opens 6C (slot 0)
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        // Step 1: P3 bluffs JS (slot 1, undefended)
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.JACK)));
        assertTrue(engine.getTableSlotsView().get(1).isAttackBluffed());
        // Step 2: P1 legally throws JD matching JS (slot 2)
        assertTrue(engine.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.JACK)));
        assertFalse(engine.getTableSlotsView().get(2).isAttackBluffed());
        // Step 3: P2 covers slot 0 (6C) with JC (played AFTER JD!)
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.JACK), 0));
        // Step 4: P2 covers slot 2 (JD) with QD
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.QUEEN), 2));
        // Step 5: P3 throws QC matching QD (slot 3)
        assertTrue(engine.playAttackCard(P3, new Card(Suit.CLUBS, Rank.QUEEN)));
        assertEquals(4, engine.getTableSlotsView().size());

        // P2 inspects slot 1 (JS, undefended bluff by P3):
        // JS (P3), JD (P1), QD (P2), QC (P3) all return to owners!
        // Slot 0 (6C covered by JC) remains on the table!
        DurakGameEngine.BluffCheckResult res = engine.inspectBluff(P2, 1);
        assertTrue(res.caught());
        assertEquals(P3, res.blufferUuid());
        assertEquals(1, engine.getTableSlotsView().size());
        assertEquals(new Card(Suit.CLUBS, Rank.SIX), engine.getTableSlotsView().get(0).getAttackCard());
        assertEquals(new Card(Suit.CLUBS, Rank.JACK), engine.getTableSlotsView().get(0).getDefenseCard());
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.SPADES, Rank.JACK)));
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.CLUBS, Rank.QUEEN)));
        assertTrue(engine.getMatchPlayersView().get(0).getHand().contains(new Card(Suit.DIAMONDS, Rank.JACK)));
        assertTrue(engine.getMatchPlayersView().get(1).getHand().contains(new Card(Suit.DIAMONDS, Rank.QUEEN)));
        assertEquals(6, engine.getMatchPlayersView().get(0).getHand().size() + 1);
        assertEquals(6, engine.getMatchPlayersView().get(1).getHand().size() + 1);
        assertEquals(6, engine.getMatchPlayersView().get(2).getHand().size());
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());
    }

    @Test
    void bluff_defenseCascade_returnsDependentThrowInFromOtherPlayerToOwner() {
        DurakGameEngine engine = new DurakGameEngine(new Random(17));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.JACK)
        );
        List<Card> h2 = List.of(
                new Card(Suit.DIAMONDS, Rank.KING), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE),
                new Card(Suit.DIAMONDS, Rank.TEN), new Card(Suit.DIAMONDS, Rank.JACK)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.KING), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE),
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.JACK)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.ACE))));

        // P1 opens 6C (slot 0); P2 bluffs defense KD (slot 0)
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.KING), 0));
        // P3 throws KS (slot 1) — only legal because of KD!
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.KING)));
        assertFalse(engine.getTableSlotsView().get(1).isAttackBluffed());
        assertEquals(2, engine.getTableSlotsView().size());

        // P1 (owner of slot 0) inspects slot 0 -> KD returns to P2, dependent KS returns to P3!
        DurakGameEngine.BluffCheckResult res = engine.inspectBluff(P1, 0);
        assertTrue(res.caught());
        assertEquals(P2, res.blufferUuid());
        assertEquals(1, engine.getTableSlotsView().size());
        assertFalse(engine.getTableSlotsView().get(0).isDefended());
        assertTrue(engine.getMatchPlayersView().get(1).getHand().contains(new Card(Suit.DIAMONDS, Rank.KING)));
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.SPADES, Rank.KING)));
        assertEquals(DurakGamePhase.DEFENDING, engine.getPhase());
    }

    @Test
    void bluff_coveredAttackBluff_recognizedOnceWithNoRollback_andDoesNotBlockOtherChecks() {
        DurakGameEngine engine = new DurakGameEngine(new Random(23));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol")
        ));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.CLUBS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.ACE), new Card(Suit.DIAMONDS, Rank.ACE),
                new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN)
        );
        List<Card> h3 = List.of(
                new Card(Suit.SPADES, Rank.KING), new Card(Suit.SPADES, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.SEVEN), new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.TEN))));

        // P1 opens 6C (slot 0); P1 bluffs KD (slot 1); P3 throws KS (dependent on KD, slot 2)
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.KING)));
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.KING)));
        // P2 legally covers slot 1 (KD) with AD
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.ACE), 1));
        // P3 also bluffs SQ (slot 3, undefended)
        assertTrue(engine.playAttackCard(P3, new Card(Suit.SPADES, Rank.QUEEN)));
        assertEquals(4, engine.getTableSlotsView().size());

        // P2 inspects covered bluff slot 1 (KD): caught & recorded, ZERO cards returned, event emitted!
        DurakGameEngine.BluffCheckResult covered = engine.inspectBluff(P2, 1);
        assertTrue(covered.caught());
        assertEquals(1, covered.slotIndex());
        assertEquals(P1, covered.blufferUuid());
        assertEquals(4, engine.getTableSlotsView().size());
        assertTrue(engine.getOrCreateStats(P1).isBluffLockedForRound());
        assertEquals(1, engine.drainPendingEvents().size());

        // Re-inspecting already-exposed covered bluff returns MISS (no duplicate event)
        assertFalse(engine.inspectBluff(P2, 1).caught());
        assertTrue(engine.drainPendingEvents().isEmpty());

        // Defender P2 did NOT spend any inspection right: can still catch P3's undefended bluff slot 3 (SQ)!
        DurakGameEngine.BluffCheckResult other = engine.inspectBluff(P2, 3);
        assertTrue(other.caught());
        assertEquals(P3, other.blufferUuid());
        assertEquals(3, engine.getTableSlotsView().size());
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.SPADES, Rank.QUEEN)));
    }

    @Test
    void bluff_perevodnoy_originalAttackerRetainsRightToInspectDefenseOnOwnCard() {
        DurakGameEngine engine = new DurakGameEngine(new Random(29));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob"),
                new SeatPlayerInfo(P3, "Carol"),
                new SeatPlayerInfo(P4, "Dave")
        ));
        assertTrue(engine.toggleMode(P1));
        engine.setLastLoserUuid(P2);

        List<Card> h1 = List.of(
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN), new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.QUEEN), new Card(Suit.CLUBS, Rank.KING)
        );
        List<Card> h2 = List.of(
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE),
                new Card(Suit.SPADES, Rank.TEN), new Card(Suit.SPADES, Rank.JACK),
                new Card(Suit.SPADES, Rank.QUEEN), new Card(Suit.SPADES, Rank.KING)
        );
        List<Card> h3 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.NINE), new Card(Suit.DIAMONDS, Rank.TEN),
                new Card(Suit.DIAMONDS, Rank.JACK), new Card(Suit.DIAMONDS, Rank.QUEEN)
        );
        List<Card> h4 = List.of(
                new Card(Suit.HEARTS, Rank.SIX), new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.HEARTS, Rank.EIGHT), new Card(Suit.HEARTS, Rank.NINE),
                new Card(Suit.HEARTS, Rank.TEN), new Card(Suit.HEARTS, Rank.JACK)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2, h3, h4), new Card(Suit.HEARTS, Rank.ACE))));

        // P1 attacks P2 with 8C (slot 0); P2 transfers to P3 with 8S (slot 1)
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.EIGHT)));
        assertTrue(engine.playTransferCard(P2, new Card(Suit.SPADES, Rank.EIGHT)));
        assertEquals(P3, engine.getDefenderUuid());

        // P3 bluffs defense on slot 0 (owned by P1) with 6D
        assertTrue(engine.playDefendCard(P3, new Card(Suit.DIAMONDS, Rank.SIX), 0));

        // P2 (owns slot 1, not slot 0) cannot inspect slot 0
        assertFalse(engine.inspectBluff(P2, 0).caught());
        // P1 (owns slot 0) CAN inspect slot 0 even though P2 transferred to P3!
        DurakGameEngine.BluffCheckResult res = engine.inspectBluff(P1, 0);
        assertTrue(res.caught());
        assertEquals(P3, res.blufferUuid());
        assertFalse(engine.getTableSlotsView().get(0).isDefended());
        assertTrue(engine.getMatchPlayersView().get(2).getHand().contains(new Card(Suit.DIAMONDS, Rank.SIX)));
    }

    @Test
    void firstRound_trumpProofReveal_blocksActionsUntilTimerExpires() {
        DurakGameEngine engine = new DurakGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));

        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.HEARTS, Rank.NINE),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE), new Card(Suit.SPADES, Rank.TEN)
        );

        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2), new Card(Suit.HEARTS, Rank.SEVEN))));
        assertTrue(engine.isFirstTurnRevealActive());
        assertEquals(new Card(Suit.HEARTS, Rank.ACE), engine.getFirstTurnProofCard());
        assertEquals(P1, engine.getFirstTurnProofPlayerUuid());

        // handleAction must reject ATTACK while the trump proof card is being demonstrated
        assertFalse(engine.handleAction(P1, DurakAction.card(DurakAction.ActionType.ATTACK, new Card(Suit.CLUBS, Rank.SIX).getId())));

        // Tick until reveal finishes
        boolean cleared = false;
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS; i++) {
            if (engine.tickEngine()) {
                cleared = true;
            }
        }
        assertTrue(cleared);
        assertFalse(engine.isFirstTurnRevealActive());
        assertNull(engine.getFirstTurnProofCard());

        // Now handleAction(ATTACK) succeeds
        assertTrue(engine.handleAction(P1, DurakAction.card(DurakAction.ActionType.ATTACK, new Card(Suit.CLUBS, Rank.SIX).getId())));
    }

    @Test
    void seatedWithChairSlots_botsInterleavedClockwise_turnOrderFollowsPhysicalChairs() {
        DurakGameEngine engine = new DurakGameEngine(new Random(42));
        // Human at slot 0 (North, 12h) + Human at slot 3 (South, 6h) + 2 bots
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "North", 0),
                new SeatPlayerInfo(P2, "South", 3)
        ));
        assertTrue(engine.addBot(P1));
        assertTrue(engine.addBot(P1));

        List<DurakPlayerSeatState> lobby = engine.getMatchPlayersView();
        assertEquals(4, lobby.size());
        for (int i = 1; i < lobby.size(); i++) {
            assertTrue(lobby.get(i).getChairSlotIndex() > lobby.get(i - 1).getChairSlotIndex(),
                    "Match players must be sorted strictly clockwise by chairSlotIndex");
        }
        assertEquals(P1, lobby.get(0).getUuid());
        assertEquals(0, lobby.get(0).getChairSlotIndex());
        assertTrue(DurakGameEngine.isBotUuid(lobby.get(1).getUuid()));
        assertEquals(1, lobby.get(1).getChairSlotIndex());
        assertEquals(P2, lobby.get(2).getUuid());
        assertEquals(3, lobby.get(2).getChairSlotIndex());
        assertTrue(DurakGameEngine.isBotUuid(lobby.get(3).getUuid()));
        assertEquals(4, lobby.get(3).getChairSlotIndex());

        // Start match and confirm defender is always the immediate clockwise seat after main attacker
        assertTrue(engine.startGame(P1));
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        int atkIdx = -1;
        int defIdx = -1;
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).getUuid().equals(engine.getMainAttackerUuid())) atkIdx = i;
            if (players.get(i).getUuid().equals(engine.getDefenderUuid())) defIdx = i;
        }
        assertTrue(atkIdx >= 0 && defIdx >= 0);
        assertEquals((atkIdx + 1) % players.size(), defIdx,
                "Defender must be the immediate next seat clockwise from attacker");
    }

    @Test
    void lobbySettings_bluffAndCatalogSelectionEnforcedServerSide() {
        DurakGameEngine engine = new DurakGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1)
        ));

        assertTrue(engine.isBluffEnabled());
        assertTrue(engine.isEpoletsEnabled());
        assertEquals(0, engine.getSelectedCatalogIndex());

        // Selecting a non-playable showcase game disables starting
        assertTrue(engine.handleAction(P1, DurakAction.selectGame(1)));
        assertEquals(1, engine.getSelectedCatalogIndex());
        assertFalse(engine.buildSnapshotFor(P1).canStartGame());
        assertFalse(engine.startGame(P1));

        // Selecting Durak (index 0) re-enables starting
        assertTrue(engine.handleAction(P1, DurakAction.selectGame(0)));
        assertTrue(engine.buildSnapshotFor(P1).canStartGame());

        // Disabling bluff prevents illegal attack/defense bluffs
        assertTrue(engine.handleAction(P1, DurakAction.simple(DurakAction.ActionType.TOGGLE_BLUFF)));
        assertFalse(engine.isBluffEnabled());
        assertFalse(engine.buildSnapshotFor(P1).viewerCanBluff());

        // Toggling epaulets updates snapshot state
        assertTrue(engine.handleAction(P1, DurakAction.simple(DurakAction.ActionType.TOGGLE_EPOLETS)));
        assertFalse(engine.isEpoletsEnabled());
        assertFalse(engine.buildSnapshotFor(P1).epoletsEnabled());

        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SIX), new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, h2), new Card(Suit.HEARTS, Rank.SEVEN))));
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        // Bob cannot bluff defense with Diamonds 6 when bluffEnabled == false
        assertFalse(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SIX), 0));
    }

    @Test
    void autoContinue_preservesFinalCards_triggersAfter100Ticks_andCancelsOnLobbyOrEmpty() {
        com.overdeck.core.game.TableAutoContinueController controller =
                new com.overdeck.core.game.TableAutoContinueController();
        DurakGameEngine engine = new DurakGameEngine(new Random(55));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice"),
                new SeatPlayerInfo(P2, "Bob")
        ));
        assertTrue(engine.startGame(P1));
        assertTrue(engine.consumeDeckShuffleTrigger());

        int steps = 0;
        while (engine.getPhase().isInMatch() && steps++ < 2000) {
            if (engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                engine.tickEngine();
                continue;
            }
            UUID actor = engine.getPhase() == DurakGamePhase.DRAWING
                    ? engine.getCurrentDrawerUuid()
                    : (engine.getPhase() == DurakGamePhase.DEFENDING ? engine.getDefenderUuid() : engine.getMainAttackerUuid());
            DurakBotAI.Decision d = DurakBotAI.decide(engine, actor);
            if (d.type() == DurakBotAI.DecisionType.NONE) {
                actor = actor.equals(P1) ? P2 : P1;
                d = DurakBotAI.decide(engine, actor);
            }
            switch (d.type()) {
                case ATTACK -> engine.playAttackCard(actor, d.card());
                case DEFEND -> engine.playDefendCard(actor, d.card(), d.targetSlotIndex());
                case TRANSFER -> engine.playTransferCard(actor, d.card());
                case TAKE -> engine.declareTake(actor);
                case PASS_OR_BITO -> engine.declareBitoOrPass(actor);
                case DRAW -> engine.drawCardFromDeck(actor);
                case INSPECT_BLUFF -> engine.inspectBluff(actor, d.targetSlotIndex());
                case NONE -> fail("Unexpected NONE");
            }
        }
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertFalse(engine.getTableSlotsView().isEmpty(), "Final bout cards must stay on table after round end");
        assertFalse(engine.consumeDeckShuffleTrigger(), "Deck must NOT shuffle immediately at round end");

        // Starts 100-tick countdown (5 seconds)
        assertEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.STARTED,
                controller.onStateChanged(engine, true));
        assertEquals(100, engine.getAutoContinueTicks());
        assertEquals(100, engine.buildSnapshotFor(P1).autoContinueTicks());

        // 99 ticks: still in FINISHED with final cards preserved
        for (int i = 0; i < 99; i++) {
            var outcome = controller.tick(engine, true);
            assertNotEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.TRIGGERED, outcome);
            assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        }
        assertEquals(1, engine.getAutoContinueTicks());

        // 100th tick: auto-triggers CONTINUE -> starts next round + deck shuffle trigger
        assertEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.TRIGGERED,
                controller.tick(engine, true));
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());
        assertEquals(2, engine.getRoundsPlayed());
        assertEquals(0, engine.getAutoContinueTicks());
        assertTrue(engine.consumeDeckShuffleTrigger(), "Deck shuffle must trigger when starting next round");

        // Test RETURN_TO_LOBBY cancels countdown before 100 ticks
        engine.forceReturnToLobby();
        assertEquals(DurakGamePhase.LOBBY, engine.getPhase());
        assertEquals(0, engine.getAutoContinueTicks());
        assertFalse(controller.isActive());

        // Test all-humans-left during countdown cancels and returns to LOBBY
        DurakGameEngine engine2 = new DurakGameEngine(new Random(77));
        engine2.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice"), new SeatPlayerInfo(P2, "Bob")));
        assertTrue(engine2.startGame(P1));
        while (engine2.getPhase().isInMatch()) {
            if (engine2.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                engine2.tickEngine();
                continue;
            }
            UUID actor = engine2.getPhase() == DurakGamePhase.DRAWING
                    ? engine2.getCurrentDrawerUuid()
                    : (engine2.getPhase() == DurakGamePhase.DEFENDING ? engine2.getDefenderUuid() : engine2.getMainAttackerUuid());
            DurakBotAI.Decision d = DurakBotAI.decide(engine2, actor);
            if (d.type() == DurakBotAI.DecisionType.NONE) {
                actor = actor.equals(P1) ? P2 : P1;
                d = DurakBotAI.decide(engine2, actor);
            }
            switch (d.type()) {
                case ATTACK -> engine2.playAttackCard(actor, d.card());
                case DEFEND -> engine2.playDefendCard(actor, d.card(), d.targetSlotIndex());
                case TRANSFER -> engine2.playTransferCard(actor, d.card());
                case TAKE -> engine2.declareTake(actor);
                case PASS_OR_BITO -> engine2.declareBitoOrPass(actor);
                case DRAW -> engine2.drawCardFromDeck(actor);
                case INSPECT_BLUFF -> engine2.inspectBluff(actor, d.targetSlotIndex());
                case NONE -> fail("Unexpected NONE");
            }
        }
        assertEquals(DurakGamePhase.FINISHED, engine2.getPhase());
        controller.onStateChanged(engine2, true);
        assertTrue(controller.isActive());
        assertEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.ALL_HUMANS_LEFT,
                controller.tick(engine2, false));
        assertEquals(DurakGamePhase.LOBBY, engine2.getPhase());
        assertFalse(controller.isActive());
    }
}
