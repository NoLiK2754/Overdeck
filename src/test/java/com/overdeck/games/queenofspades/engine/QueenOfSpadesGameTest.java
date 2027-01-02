package com.overdeck.games.queenofspades.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.SeatPlayerInfo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class QueenOfSpadesGameTest {
    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID P3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID P4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID P5 = UUID.fromString("00000000-0000-0000-0000-000000000005");
    private static final UUID P6 = UUID.fromString("00000000-0000-0000-0000-000000000006");

    private static List<SeatPlayerInfo> seats(int count) {
        UUID[] ids = {P1, P2, P3, P4, P5, P6};
        List<SeatPlayerInfo> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new SeatPlayerInfo(ids[i], "P" + (i + 1), i));
        }
        return list;
    }

    @Test
    void deckSizesAndUniqueUnpairedQueenOfSpades_allSixCombinations() {
        for (QosDeckSize size : QosDeckSize.values()) {
            for (QosPairRule rule : QosPairRule.values()) {
                List<Card> deck = QosPairFinder.buildDeck(size, rule);
                int expected = rule == QosPairRule.BY_COLOR
                        ? size.getCardCount() - 1
                        : size.getCardCount() - 3;
                assertEquals(expected, deck.size(), "Deck size mismatch for " + size + " / " + rule);
                assertTrue(deck.contains(QosPairFinder.QUEEN_OF_SPADES));
                assertFalse(deck.contains(QosPairFinder.QUEEN_OF_CLUBS));
                if (rule == QosPairRule.ANY_SUIT) {
                    assertFalse(deck.contains(QosPairFinder.QUEEN_OF_HEARTS));
                    assertFalse(deck.contains(QosPairFinder.QUEEN_OF_DIAMONDS));
                }

                // Repeatedly remove pairs: the sole remaining card MUST be ♠Q!
                List<Card> copy = new ArrayList<>(deck);
                Card[] pair;
                while ((pair = QosPairFinder.findFirstPair(copy, rule)) != null) {
                    copy.remove(pair[0]);
                    copy.remove(pair[1]);
                }
                assertEquals(1, copy.size(), "Expected exactly 1 unpaired card for " + size + " / " + rule);
                assertEquals(QosPairFinder.QUEEN_OF_SPADES, copy.get(0));
            }
        }
    }

    @Test
    void threeOfSameRank_anySuit_discardsStrictlyTwoCards() {
        List<Card> hand = new ArrayList<>(List.of(
                new Card(Suit.HEARTS, Rank.KING),
                new Card(Suit.DIAMONDS, Rank.KING),
                new Card(Suit.SPADES, Rank.KING)
        ));
        Card[] pair = QosPairFinder.findFirstPair(hand, QosPairRule.ANY_SUIT);
        assertNotNull(pair);
        hand.remove(pair[0]);
        hand.remove(pair[1]);
        assertEquals(1, hand.size());
        assertEquals(Rank.KING, hand.get(0).rank());
        assertNull(QosPairFinder.findFirstPair(hand, QosPairRule.ANY_SUIT));
    }

    @Test
    void safeExit_afterInitialDiscard_afterDonorGivesLastCard_andAfterDrawerDiscardsPair() {
        QosGameEngine engine = new QosGameEngine(new Random(7));
        engine.setAutoDiscardPairs(false);
        engine.setPairRule(QosPairRule.BY_COLOR);
        engine.syncSeatedPlayers(seats(3));

        // P1 gets ♥9, ♦9 (exits immediately after INITIAL_DISCARD)
        // P2 gets ♠Q, ♠A
        // P3 gets ♣A
        List<Card> preset = List.of(
                new Card(Suit.HEARTS, Rank.NINE),  // P1
                new Card(Suit.SPADES, Rank.QUEEN), // P2
                new Card(Suit.CLUBS, Rank.ACE),    // P3
                new Card(Suit.DIAMONDS, Rank.NINE),// P1
                new Card(Suit.SPADES, Rank.ACE)    // P2
        );
        assertTrue(engine.startWithDeck(preset));
        for (int i = 0; i <= QosGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(QosPhase.INITIAL_DISCARD, engine.getPhase());

        // P1 discards ♥9+♦9 -> exits immediately (SAFE)
        assertTrue(engine.discardPairAction(P1, -1));
        assertTrue(engine.getMatchPlayersView().get(0).isSafe());
        assertEquals(QosPhase.DRAWING, engine.getPhase());

        // Active players: P2 (donor: ♠Q, ♠A) and P3 (drawer: ♣A)
        assertEquals(P2, engine.getDonorUuid());
        assertEquals(P3, engine.getDrawerUuid());

        // P3 draws ♠A (index 1) from P2 -> forms pair ♠A+♣A
        assertTrue(engine.drawFromDonor(P3, 1));
        assertEquals(QosPhase.RESOLVE_PAIR, engine.getPhase());
        // P3 discards pair -> P3 exits SAFE, P2 is left with ♠Q -> ROUND_END!
        assertTrue(engine.discardPairAction(P3, -1));
        assertEquals(QosPhase.ROUND_END, engine.getPhase());
        assertTrue(engine.getMatchPlayersView().get(2).isSafe());
        assertEquals(P2, engine.getFinalHolderUuid());
        assertEquals(QosPairFinder.QUEEN_OF_SPADES, engine.getRevealedQueenCard());
    }

    @Test
    void fullAutoSimulations_2_4_6_players_completeWithOnlyQueenOfSpades() {
        for (int playerCount : new int[]{2, 4, 6}) {
            for (QosPairRule rule : QosPairRule.values()) {
                for (boolean autoDiscard : new boolean[]{true, false}) {
                    QosGameEngine engine = new QosGameEngine(new Random(playerCount * 100L + rule.ordinal() * 10L + (autoDiscard ? 1 : 0)));
                    engine.setDeckSize(QosDeckSize.DECK_36);
                    engine.setPairRule(rule);
                    engine.setAutoDiscardPairs(autoDiscard);
                    engine.syncSeatedPlayers(seats(1));
                    for (int b = 1; b < playerCount; b++) {
                        assertTrue(engine.addBot(P1));
                    }
                    assertTrue(engine.startGame(P1));

                    int steps = 0;
                    while (engine.getPhase() != QosPhase.ROUND_END && steps++ < 5000) {
                        if (engine.tickEngine()) continue;
                        if (engine.hasPendingBotMove() && engine.tickBotStep()) continue;
                        if (engine.getPhase() == QosPhase.INITIAL_DISCARD) {
                            engine.discardPairAction(P1, -1);
                        } else if (engine.getPhase() == QosPhase.DRAWING && P1.equals(engine.getDrawerUuid())) {
                            engine.drawFromDonor(P1, 0);
                        } else if (engine.getPhase() == QosPhase.RESOLVE_PAIR && P1.equals(engine.getDrawerUuid())) {
                            engine.discardPairAction(P1, -1);
                        }
                    }

                    assertEquals(QosPhase.ROUND_END, engine.getPhase(),
                            "Simulation stalled for players=" + playerCount + " rule=" + rule + " auto=" + autoDiscard);
                    assertEquals(QosPairFinder.QUEEN_OF_SPADES, engine.getRevealedQueenCard());
                    QosPlayerSeatState holder = engine.getMatchPlayersView().stream()
                            .filter(p -> p.getUuid().equals(engine.getFinalHolderUuid()))
                            .findFirst().orElseThrow();
                    assertEquals(1, holder.getHand().size());
                    assertEquals(QosPairFinder.QUEEN_OF_SPADES, holder.getHand().get(0));
                }
            }
        }
    }

    @Test
    void classicVsReverseMode_statsRecordedCorrectly() {
        for (QosGameMode mode : QosGameMode.values()) {
            QosGameEngine engine = new QosGameEngine(new Random(99));
            engine.setGameMode(mode);
            engine.setAutoDiscardPairs(true);
            engine.syncSeatedPlayers(seats(2));
            List<Card> preset = List.of(
                    new Card(Suit.SPADES, Rank.QUEEN), // P1 holds ♠Q
                    new Card(Suit.SPADES, Rank.ACE),   // P2
                    new Card(Suit.CLUBS, Rank.ACE)     // P1
            );
            assertTrue(engine.startWithDeck(preset));
            int guard = 0;
            while (engine.getPhase() != QosPhase.ROUND_END && guard++ < 500) {
                if (engine.tickEngine()) continue;
                if (engine.getPhase() == QosPhase.DRAWING) {
                    engine.drawFromDonor(engine.getDrawerUuid(), 0);
                } else if (engine.getPhase() == QosPhase.RESOLVE_PAIR) {
                    engine.discardPairAction(engine.getDrawerUuid(), -1);
                }
            }
            assertEquals(QosPhase.ROUND_END, engine.getPhase());
            UUID holder = engine.getFinalHolderUuid();
            UUID other = holder.equals(P1) ? P2 : P1;
            QosPlayerSessionStats holderStats = engine.getSessionStatsView().get(holder);
            QosPlayerSessionStats otherStats = engine.getSessionStatsView().get(other);
            if (mode == QosGameMode.CLASSIC) {
                assertEquals(0, holderStats.wins());
                assertEquals(1, holderStats.losses());
                assertEquals(1, otherStats.wins());
                assertEquals(0, otherStats.losses());
            } else {
                assertEquals(1, holderStats.wins());
                assertEquals(0, holderStats.losses());
                assertEquals(0, otherStats.wins());
                assertEquals(1, otherStats.losses());
            }
        }
    }

    @Test
    void returnToLobby_resetsBotsStatsRoundsAndSettingsToDefaults() {
        QosGameEngine engine = new QosGameEngine(new Random(42));
        engine.syncSeatedPlayers(seats(1));
        assertTrue(engine.addBot(P1));
        assertTrue(engine.cycleDeckSize(P1));
        assertTrue(engine.togglePairRule(P1));
        assertTrue(engine.toggleAutoDiscard(P1));
        assertTrue(engine.toggleMode(P1));
        assertTrue(engine.startGame(P1));

        assertTrue(engine.returnToLobby(P1));
        assertEquals(QosPhase.LOBBY, engine.getPhase());
        assertEquals(0, engine.getLobbyBotCount());
        assertEquals(0, engine.getRoundsPlayed());
        assertTrue(engine.getSessionStatsView().isEmpty());
        assertEquals(QosDeckSize.DECK_36, engine.getDeckSize());
        assertEquals(QosPairRule.BY_COLOR, engine.getPairRule());
        assertTrue(engine.isAutoDiscardPairs());
        assertEquals(QosGameMode.CLASSIC, engine.getGameMode());
        assertEquals(1, engine.getSelectedCatalogIndex());
    }

    @Test
    void autoDiscardOnDealOnly_humanMustDiscardManuallyMidGameEvenWhenEnabled() {
        QosGameEngine engine = new QosGameEngine(new Random(13));
        engine.setAutoDiscardPairs(true);
        engine.setPairRule(QosPairRule.BY_COLOR);
        engine.syncSeatedPlayers(seats(2));

        // P1 gets ♥9, ♦9 (auto-discarded), ♠A, ♣K; P2 gets ♣A, ♠Q, ♠K
        List<Card> preset = List.of(
                new Card(Suit.HEARTS, Rank.NINE),  // P1
                new Card(Suit.CLUBS, Rank.ACE),    // P2
                new Card(Suit.DIAMONDS, Rank.NINE),// P1
                new Card(Suit.SPADES, Rank.QUEEN), // P2
                new Card(Suit.SPADES, Rank.ACE),   // P1
                new Card(Suit.SPADES, Rank.KING),  // P2
                new Card(Suit.CLUBS, Rank.KING)    // P1
        );
        assertTrue(engine.startWithDeck(preset));
        for (int i = 0; i <= QosGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(QosPhase.INITIAL_DISCARD, engine.getPhase());
        // Wait for deal auto-discard to remove P1's ♥9+♦9 pair
        for (int i = 0; i < 60 && engine.getPhase() == QosPhase.INITIAL_DISCARD; i++) {
            engine.tickEngine();
        }
        assertEquals(QosPhase.DRAWING, engine.getPhase());
        assertEquals(P1, engine.getDonorUuid());
        assertEquals(P2, engine.getDrawerUuid());

        // P2 draws ♠A (index 0) from P1 -> forms pair ♣A+♠A while P1 still holds ♣K
        assertTrue(engine.drawFromDonor(P2, 0));
        assertEquals(QosPhase.RESOLVE_PAIR, engine.getPhase());

        // Even with autoDiscardPairs=true, human mid-game pair MUST NOT auto-discard!
        for (int i = 0; i < 100; i++) {
            assertFalse(engine.tickEngine(), "Human mid-game pair must never auto-discard");
        }
        assertEquals(QosPhase.RESOLVE_PAIR, engine.getPhase());

        // Manual discard resolves cleanly and advances back to DRAWING
        assertTrue(engine.discardPairAction(P2, -1));
        assertEquals(QosPhase.DRAWING, engine.getPhase());
    }

    @Test
    void autoDiscardOnDealOnly_initialDiscardManualWhenOff_andBotStillAutoDiscardsMidGame() {
        QosGameEngine engine = new QosGameEngine(new Random(17));
        engine.setAutoDiscardPairs(false);
        engine.setPairRule(QosPairRule.BY_COLOR);
        engine.syncSeatedPlayers(seats(1));
        assertTrue(engine.addBot(P1));

        // 3-card-per-player deal: P1 gets ♥9, ♦9, ♠Q; Bot gets ♣A, ♠A, ♣K (so Bot stays active after discarding pair)
        List<Card> preset = List.of(
                new Card(Suit.HEARTS, Rank.NINE),  // P1
                new Card(Suit.CLUBS, Rank.ACE),    // Bot
                new Card(Suit.DIAMONDS, Rank.NINE),// P1
                new Card(Suit.SPADES, Rank.ACE),   // Bot
                new Card(Suit.SPADES, Rank.QUEEN), // P1
                new Card(Suit.CLUBS, Rank.KING),   // Bot
                new Card(Suit.SPADES, Rank.KING)   // P1
        );
        assertTrue(engine.startWithDeck(preset));
        UUID botUuid = engine.getMatchPlayersView().get(1).getUuid();

        for (int i = 0; i <= QosGameEngine.DEAL_DURATION_TICKS; i++) {
            engine.tickEngine();
        }
        assertEquals(QosPhase.INITIAL_DISCARD, engine.getPhase());
        // With autoDiscardPairs=false, ticking does NOT discard human's starting pair
        for (int i = 0; i < 40; i++) {
            assertFalse(engine.tickEngine());
        }
        // Bot still auto-discards its starting pair via bot step
        assertTrue(engine.hasPendingBotMove());
        assertTrue(engine.tickBotStep());
        assertEquals(1, engine.getMatchPlayersView().get(1).getHand().size());
        assertEquals(QosPhase.INITIAL_DISCARD, engine.getPhase());

        // Human's starting pair is still intact (4 cards: ♥9, ♦9, ♠Q, ♠K)
        assertEquals(4, engine.getMatchPlayersView().get(0).getHand().size());
        assertTrue(engine.discardPairAction(P1, -1));
        assertEquals(QosPhase.DRAWING, engine.getPhase());
        assertNotNull(botUuid);
    }

    @Test
    void shuffleDonorHand_preservesCardsChangesOrderAndRecordsShuffledSeat() {
        QosGameEngine engine = new QosGameEngine(new Random(23));
        engine.setAutoDiscardPairs(true);
        engine.setPairRule(QosPairRule.BY_COLOR);
        engine.syncSeatedPlayers(seats(2));

        List<Card> preset = List.of(
                new Card(Suit.SPADES, Rank.QUEEN), // P1
                new Card(Suit.HEARTS, Rank.SIX),   // P2
                new Card(Suit.SPADES, Rank.ACE),   // P1
                new Card(Suit.DIAMONDS, Rank.SEVEN),// P2
                new Card(Suit.CLUBS, Rank.KING)    // P1
        );
        assertTrue(engine.startWithDeck(preset));
        for (int i = 0; i <= QosGameEngine.DEAL_DURATION_TICKS + 2; i++) {
            engine.tickEngine();
        }
        assertEquals(QosPhase.DRAWING, engine.getPhase());
        UUID donor = engine.getDonorUuid();
        List<Card> before = new ArrayList<>(engine.buildSnapshotFor(donor).myHand());
        assertTrue(before.size() >= 2);

        assertTrue(engine.shuffleDonorHand(donor));
        List<Card> after = new ArrayList<>(engine.buildSnapshotFor(donor).myHand());
        assertNotEquals(before, after, "Donor hand order must actually change on shuffle");
        assertEquals(new java.util.HashSet<>(before), new java.util.HashSet<>(after));
        assertEquals(engine.getSeatIndexForPlayer(donor), engine.consumeLastShuffledSeatIndex());
        assertEquals(-1, engine.consumeLastShuffledSeatIndex());
    }

    @Test
    void autoContinue_preservesRevealedQueen_noImmediateShuffle_triggersAt100Ticks_andCancelsOnLobby() {
        com.overdeck.core.game.TableAutoContinueController controller =
                new com.overdeck.core.game.TableAutoContinueController();
        QosGameEngine engine = new QosGameEngine(new Random(99));
        engine.setAutoDiscardPairs(true);
        engine.syncSeatedPlayers(seats(2));
        List<Card> preset = List.of(
                new Card(Suit.SPADES, Rank.QUEEN), // P1 holds ♠Q
                new Card(Suit.SPADES, Rank.ACE),   // P2
                new Card(Suit.CLUBS, Rank.ACE)     // P1
        );
        assertTrue(engine.startWithDeck(preset));
        assertTrue(engine.consumeDeckShuffleTrigger());

        int guard = 0;
        while (engine.getPhase() != QosPhase.ROUND_END && guard++ < 500) {
            if (engine.tickEngine()) continue;
            if (engine.getPhase() == QosPhase.DRAWING) {
                engine.drawFromDonor(engine.getDrawerUuid(), 0);
            } else if (engine.getPhase() == QosPhase.RESOLVE_PAIR) {
                engine.discardPairAction(engine.getDrawerUuid(), -1);
            }
        }
        assertEquals(QosPhase.ROUND_END, engine.getPhase());
        assertNotNull(engine.getRevealedQueenCard(), "Revealed Queen must stay on the table");
        assertFalse(engine.getLastDiscardedPairView().isEmpty(), "Last discarded pair must stay on the table");
        assertFalse(engine.consumeDeckShuffleTrigger(), "Deck shuffle must NOT trigger immediately at ROUND_END");

        assertEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.STARTED,
                controller.onStateChanged(engine, true));
        assertEquals(100, engine.getAutoContinueTicks());
        assertEquals(100, engine.buildSnapshotFor(P1).autoContinueTicks());

        // Advance 99 ticks: still ROUND_END
        for (int i = 0; i < 99; i++) {
            var out = controller.tick(engine, true);
            assertNotEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.TRIGGERED, out);
            assertEquals(QosPhase.ROUND_END, engine.getPhase());
        }
        assertEquals(1, engine.getAutoContinueTicks());

        // 100th tick: auto-continues into DEALING with shuffle trigger
        assertEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.TRIGGERED,
                controller.tick(engine, true));
        assertEquals(QosPhase.DEALING, engine.getPhase());
        assertEquals(0, engine.getAutoContinueTicks());
        assertTrue(engine.consumeDeckShuffleTrigger(), "Deck shuffle must trigger when starting next round");

        // Cancel via returnToLobby before 100 ticks
        assertTrue(engine.startWithDeck(preset));
        while (engine.getPhase() != QosPhase.ROUND_END && guard++ < 1000) {
            if (engine.tickEngine()) continue;
            if (engine.getPhase() == QosPhase.DRAWING) {
                engine.drawFromDonor(engine.getDrawerUuid(), 0);
            } else if (engine.getPhase() == QosPhase.RESOLVE_PAIR) {
                engine.discardPairAction(engine.getDrawerUuid(), -1);
            }
        }
        assertEquals(QosPhase.ROUND_END, engine.getPhase());
        assertEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.STARTED,
                controller.onStateChanged(engine, true));
        assertTrue(controller.isActive());
        engine.returnToLobby(P1);
        assertEquals(QosPhase.LOBBY, engine.getPhase());
        assertEquals(com.overdeck.core.game.TableAutoContinueController.TickOutcome.CANCELLED,
                controller.onStateChanged(engine, true));
        assertFalse(controller.isActive());
    }

    @Test
    void pauseContinueWithBot_singleClick_andMidMatchBotTakeover() {
        QosGameEngine engine = new QosGameEngine(new Random(31));
        engine.setAutoDiscardPairs(true);
        engine.syncSeatedPlayers(seats(3));
        assertTrue(engine.startGame(P1));
        for (int i = 0; i < 300; i++) {
            engine.tickEngine();
            if (engine.getPhase() == QosPhase.DRAWING) break;
        }
        assertEquals(QosPhase.DRAWING, engine.getPhase());

        // P2 leaves -> game pauses
        assertTrue(engine.notifyPlayerLeft(P2));
        assertEquals(QosPhase.PAUSED, engine.getPhase());

        // Strict majority (>50%) of remaining humans (P1 + P3 -> 2 votes required)
        List<Card> p2Hand = List.copyOf(engine.getMatchPlayersView().get(1).getHand());
        int p2Slot = engine.getMatchPlayersView().get(1).getChairSlotIndex();
        assertTrue(engine.voteReplaceBot(P3));
        assertEquals(QosPhase.PAUSED, engine.getPhase());
        assertFalse(engine.voteReplaceBot(P3)); // duplicate vote rejected
        assertTrue(engine.voteReplaceBot(P1));
        assertEquals(QosPhase.DRAWING, engine.getPhase());
        assertTrue(com.overdeck.core.lobby.BotIdentityRegistry.isBotUuid(engine.getMatchPlayersView().get(1).getUuid()));
        assertEquals(p2Hand, engine.getMatchPlayersView().get(1).getHand());

        // P4 takes over the bot's seat seamlessly mid-match
        UUID p4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
        assertFalse(engine.replaceBotWithPlayer(p2Slot, P1, "P1")); // already in match
        assertTrue(engine.replaceBotWithPlayer(p2Slot, p4, "P4"));
        assertFalse(engine.replaceBotWithPlayer(p2Slot, P2, "P2")); // race condition guard
        assertEquals(p4, engine.getMatchPlayersView().get(1).getUuid());
        assertEquals(p2Hand, engine.getMatchPlayersView().get(1).getHand());
    }

    @Test
    void pauseLeaverReturnsBeforeReplacement_andAllHumansLeaveResetsToLobby() {
        QosGameEngine engine = new QosGameEngine(new Random(37));
        engine.setAutoDiscardPairs(true);
        engine.syncSeatedPlayers(seats(2));
        assertTrue(engine.startGame(P1));
        for (int i = 0; i < 300; i++) {
            engine.tickEngine();
            if (engine.getPhase() == QosPhase.DRAWING) break;
        }
        assertEquals(QosPhase.DRAWING, engine.getPhase());

        // P2 leaves -> paused
        assertTrue(engine.notifyPlayerLeft(P2));
        assertEquals(QosPhase.PAUSED, engine.getPhase());

        // P2 returns before bot replacement -> resumes seamlessly
        assertTrue(engine.syncSeatedPlayers(seats(2)));
        assertEquals(QosPhase.DRAWING, engine.getPhase());

        // Both humans leave -> resets cleanly to lobby (never stuck in PAUSED)
        assertTrue(engine.notifyPlayerLeft(P2));
        assertEquals(QosPhase.PAUSED, engine.getPhase());
        assertTrue(engine.notifyPlayerLeft(P1));
        assertEquals(QosPhase.LOBBY, engine.getPhase());
    }

    @Test
    void invalidActions_andSnapshotPrivacy_areStrictlyEnforced() {
        QosGameEngine engine = new QosGameEngine(new Random(41));
        engine.setAutoDiscardPairs(true);
        engine.syncSeatedPlayers(seats(3));
        assertTrue(engine.startGame(P1));
        for (int i = 0; i < 300; i++) {
            engine.tickEngine();
            if (engine.getPhase() == QosPhase.DRAWING) break;
        }
        assertEquals(QosPhase.DRAWING, engine.getPhase());

        UUID drawer = engine.getDrawerUuid();
        UUID donor = engine.getDonorUuid();
        UUID spectator = UUID.fromString("00000000-0000-0000-0000-000000000099");

        // Out-of-bounds and unauthorized draw indices must safely return false without throwing
        assertFalse(engine.handleAction(drawer, QosAction.withValue(QosAction.ActionType.DRAW_CARD, -1)));
        assertFalse(engine.handleAction(drawer, QosAction.withValue(QosAction.ActionType.DRAW_CARD, 999)));
        assertFalse(engine.handleAction(donor, QosAction.withValue(QosAction.ActionType.DRAW_CARD, 0)));
        assertFalse(engine.handleAction(spectator, QosAction.withValue(QosAction.ActionType.DRAW_CARD, 0)));

        // Privacy: spectator receives empty hand; players only receive their own hands
        QosClientSnapshot snapSpec = engine.buildSnapshotFor(spectator);
        QosClientSnapshot snapDrawer = engine.buildSnapshotFor(drawer);
        QosClientSnapshot snapDonor = engine.buildSnapshotFor(donor);
        assertTrue(snapSpec.spectator());
        assertTrue(snapSpec.myHand().isEmpty());
        assertFalse(snapDrawer.myHand().isEmpty());
        assertNotEquals(snapDrawer.myHand(), snapDonor.myHand());
    }
}
