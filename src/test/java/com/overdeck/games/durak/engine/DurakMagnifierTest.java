package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.SeatPlayerInfo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DurakMagnifierTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000101");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000102");
    private static final UUID P3 = UUID.fromString("00000000-0000-0000-0000-000000000103");
    private static final UUID SPEC = UUID.fromString("00000000-0000-0000-0000-000000000199");

    private static List<Card> buildDeck(List<List<Card>> hands, Card bottomCard) {
        int playerCount = hands.size();
        Set<Card> used = new HashSet<>();
        List<Card> deck = new ArrayList<>(36);

        for (int r = 0; r < 6; r++) {
            for (int p = 0; p < playerCount; p++) {
                Card c = hands.get(p).get(r);
                assertTrue(used.add(c), "Duplicate card: " + c);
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
                if (used.add(c)) {
                    deck.add(c);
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
    }

    /**
     * 3-player setup where bottom trump is Hearts Jack (J..A => lowest trump starts),
     * P1 holds Hearts Six (starts as main attacker), P2 is defender, P3 is throw-in neighbor.
     */
    private static DurakGameEngine createThreePlayerMatch() {
        DurakGameEngine engine = new DurakGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1),
                new SeatPlayerInfo(P3, "Carol", 2)
        ));
        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.SIX),
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> h2 = List.of(
                new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT)
        );
        List<Card> h3 = List.of(
                new Card(Suit.DIAMONDS, Rank.SIX),
                new Card(Suit.SPADES, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.NINE),
                new Card(Suit.SPADES, Rank.TEN),
                new Card(Suit.DIAMONDS, Rank.NINE),
                new Card(Suit.DIAMONDS, Rank.TEN)
        );
        List<Card> deck = buildDeck(List.of(h1, h2, h3), new Card(Suit.HEARTS, Rank.JACK));
        assertTrue(engine.startGameWithDeck(P1, deck));
        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());
        return engine;
    }

    @Test
    void dispenser_allowsSimultaneousHolding_andBlocksSpectatorsAndDisabledBluff() {
        DurakGameEngine engine = createThreePlayerMatch();

        // Attacker (P1), defender (P2), and throw-in player (P3) can all hold magnifier simultaneously
        assertTrue(engine.handleAction(P1, DurakAction.toggleMagnifier(true)));
        assertTrue(engine.handleAction(P2, DurakAction.toggleMagnifier(true)));
        assertTrue(engine.handleAction(P3, DurakAction.toggleMagnifier(true)));

        assertTrue(engine.isHoldingMagnifier(P1));
        assertTrue(engine.isHoldingMagnifier(P2));
        assertTrue(engine.isHoldingMagnifier(P3));
        assertEquals(3, engine.getActiveMagnifierHolders().size());

        // Spectator cannot pick up magnifier
        assertFalse(engine.handleAction(SPEC, DurakAction.toggleMagnifier(true)));
        assertFalse(engine.isHoldingMagnifier(SPEC));

        // Move magnifier updates canonical position and marks tickEngine dirty
        engine.handleAction(P1, DurakAction.moveMagnifier(0.25F, -0.15F));
        assertTrue(engine.tickEngine());
        DurakWorldRenderState.MagnifierHolderVisual p1Vis = engine.getActiveMagnifierHolders().stream()
                .filter(h -> h.playerUuid().equals(P1))
                .findFirst()
                .orElseThrow();
        assertEquals(0.25F, p1Vis.tableX(), 1e-4F);
        assertEquals(-0.15F, p1Vis.tableZ(), 1e-4F);

        // Legacy INSPECT_BLUFF action is disabled for human handleAction
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.SPADES, Rank.SEVEN), 0)); // defense bluff
        assertFalse(engine.handleAction(P1, DurakAction.inspectBluff(0)));
        assertTrue(engine.getTableSlotsView().get(0).isDefended());

        // Bluff disabled prevents picking up magnifier
        DurakGameEngine noBluff = new DurakGameEngine(new Random(7));
        noBluff.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1)
        ));
        assertTrue(noBluff.toggleBluff(P1));
        assertFalse(noBluff.isBluffEnabled());
        assertTrue(noBluff.startGame(P1));
        assertFalse(noBluff.handleAction(P1, DurakAction.toggleMagnifier(true)));
    }

    @Test
    void personalResponsibility_onlyPairOwnerInspectsDefense_andDefenderInspectsAnyAttack() {
        DurakGameEngine engine = createThreePlayerMatch();

        // P1 opens with 6♣, P2 legally defends with J♣
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.JACK), 0));

        // P3 (throw-in neighbor) throws in 6♦; P2 bluffs defense on P3's card with 7♠ (illegal!)
        assertTrue(engine.playAttackCard(P3, new Card(Suit.DIAMONDS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.SPADES, Rank.SEVEN), 1));

        // All three pick up magnifier
        assertTrue(engine.toggleMagnifier(P1, true));
        assertTrue(engine.toggleMagnifier(P2, true));
        assertTrue(engine.toggleMagnifier(P3, true));

        // P1 (main attacker) tries to inspect defense on P3's slot 1 -> REJECTED silently, 0 misses spent!
        DurakGameEngine.MagnifierInspectResult p1Wrong = engine.inspectCardWithMagnifier(P1, 1, true);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.REJECTED, p1Wrong.outcome());
        assertEquals(0, engine.getMagnifierMissesThisGame(P1));

        // P3 tries to inspect defense on P1's slot 0 -> REJECTED silently, 0 misses spent!
        DurakGameEngine.MagnifierInspectResult p3Wrong = engine.inspectCardWithMagnifier(P3, 0, true);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.REJECTED, p3Wrong.outcome());
        assertEquals(0, engine.getMagnifierMissesThisGame(P3));

        // P2 (defender) tries to inspect their OWN defense card on slot 1 -> REJECTED silently, 0 misses spent!
        DurakGameEngine.MagnifierInspectResult p2OwnDef = engine.inspectCardWithMagnifier(P2, 1, true);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.REJECTED, p2OwnDef.outcome());
        assertEquals(0, engine.getMagnifierMissesThisGame(P2));

        // P3 inspects defense card on THEIR OWN slot 1 -> BLUFF CAUGHT, 0 misses spent!
        DurakGameEngine.MagnifierInspectResult p3Catch = engine.inspectCardWithMagnifier(P3, 1, true);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.BLUFF_CAUGHT, p3Catch.outcome());
        assertEquals(P2, p3Catch.blufferUuid());
        assertEquals(0, engine.getMagnifierMissesThisGame(P3));
        assertFalse(engine.getTableSlotsView().get(1).isDefended());

        // Now P1 bluffs a throw-in with 9♣ (illegal rank on table with 6♣, J♣, 6♦)
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.NINE)));
        assertEquals(3, engine.getTableSlotsView().size());

        // Defender (P2) inspects P1's bottom attack card on slot 2 -> BLUFF CAUGHT, 0 misses spent!
        DurakGameEngine.MagnifierInspectResult p2Catch = engine.inspectCardWithMagnifier(P2, 2, false);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.BLUFF_CAUGHT, p2Catch.outcome());
        assertEquals(P1, p2Catch.blufferUuid());
        assertEquals(0, engine.getMagnifierMissesThisGame(P2));
        assertEquals(2, engine.getTableSlotsView().size());
    }

    @Test
    void minesweeperRule_fiveMissesPerGame_persistsAcrossBouts_andResetsOnNewGame() {
        DurakGameEngine engine = createThreePlayerMatch();

        // P1 opens with 6♣, P2 legally defends with J♣
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.JACK), 0));

        // P3 bluffs a throw-in with 10♠, then P2 covers it with 6♥? Wait: P2 has 8♦/7♦/6♠/7♠/Q♣.
        // Let P2 cover P3's bluff 10♠ legally? No, P2 doesn't beat 10♠, let P3 bluff 9♦ -> P2 doesn't beat 9♦.
        // Let P3 bluff 8♠ -> P2 doesn't beat 8♠. Let's test covered bluff with a 2-card legal cover:
        // P1 bluffs 10♣ -> P2 beats 10♣ legally with Q♣!
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.TEN)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.QUEEN), 1));
        assertTrue(engine.getTableSlotsView().get(1).isAttackBluffed());
        assertTrue(engine.getTableSlotsView().get(1).isDefended());

        assertTrue(engine.toggleMagnifier(P2, true));

        // Miss 1: Defender clicks ALREADY-COVERED/LEGALIZED attack bluff on slot 1 -> counts as MISS (1/5)!
        DurakGameEngine.MagnifierInspectResult m1 = engine.inspectCardWithMagnifier(P2, 1, false);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.MISS, m1.outcome());
        assertEquals(1, m1.missesNow());
        assertFalse(m1.locked());
        assertTrue(engine.isHoldingMagnifier(P2));

        // Miss 2: Defender clicks honest attack card on slot 0 -> 2/5, still holding
        DurakGameEngine.MagnifierInspectResult m2 = engine.inspectCardWithMagnifier(P2, 0, false);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.MISS, m2.outcome());
        assertEquals(2, m2.missesNow());
        assertFalse(m2.locked());
        assertTrue(engine.isHoldingMagnifier(P2));

        // Verify MagnifierMiss events were queued
        List<TableGameEvent> events = engine.drainPendingEvents();
        assertEquals(2, events.size());
        DurakEvent.MagnifierMiss ev2 = assertInstanceOf(DurakEvent.MagnifierMiss.class, events.get(1));
        assertEquals(P2, ev2.initiatorUuid());
        assertEquals(2, ev2.missesNow());
        assertEquals(5, ev2.maxMisses());
        assertFalse(ev2.locked());

        // Finish bout (Bito): magnifier auto-drops, but misses (2/5) PERSIST into next bout!
        assertTrue(engine.declareBitoOrPass(P1));
        assertTrue(engine.declareBitoOrPass(P3));
        assertFalse(engine.isHoldingMagnifier(P2));
        completeManualDrawing(engine);

        // New bout started: P2 is now main attacker, P3 is defender
        assertEquals(DurakGamePhase.ATTACKING, engine.getPhase());
        assertEquals(2, engine.getMagnifierMissesThisGame(P2));

        // Play an honest attack & defense in bout 2
        UUID atk = engine.getMainAttackerUuid();
        UUID def = engine.getDefenderUuid();
        DurakPlayerSeatState atkState = engine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(atk)).findFirst().orElseThrow();
        DurakPlayerSeatState defState = engine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(def)).findFirst().orElseThrow();
        Card lead = atkState.getHand().get(0);
        Suit trump = engine.getTrumpSuit();
        assertTrue(engine.playAttackCard(atk, lead));
        Card cover = defState.getHand().stream()
                .filter(c -> DurakMoveValidator.canBeat(c, lead, trump))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected defender to have a legal cover in bout 2"));
        assertTrue(engine.playDefendCard(def, cover, 0));

        // P2 picks up magnifier again in bout 2 (still at 2/5) and makes misses 3, 4, 5
        assertTrue(engine.toggleMagnifier(P2, true));
        assertEquals(3, engine.inspectCardWithMagnifier(P2, 0, true).missesNow());
        assertTrue(engine.isHoldingMagnifier(P2));
        assertEquals(4, engine.inspectCardWithMagnifier(P2, 0, true).missesNow());
        assertTrue(engine.isHoldingMagnifier(P2));

        // 5th miss -> breaks & auto-drops & locks until end of game!
        DurakGameEngine.MagnifierInspectResult m5 = engine.inspectCardWithMagnifier(P2, 0, true);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.MISS, m5.outcome());
        assertEquals(5, m5.missesNow());
        assertTrue(m5.locked());
        assertFalse(engine.isHoldingMagnifier(P2));

        // Locked player cannot pick up magnifier again
        assertFalse(engine.toggleMagnifier(P2, true));
        assertFalse(engine.isHoldingMagnifier(P2));

        // Start a brand new game -> misses reset to 0 and magnifier is unlocked!
        assertTrue(engine.startNewSession(P1));
        assertEquals(0, engine.getMagnifierMissesThisGame(P2));
        assertTrue(engine.toggleMagnifier(P2, true));
        assertTrue(engine.isHoldingMagnifier(P2));
    }

    @Test
    void privacy_buildSnapshotForAndWorldStateNeverLeakOtherPlayersMisses() {
        DurakGameEngine engine = createThreePlayerMatch();

        // P1 opens with 6♣, P2 defends honestly with J♣
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.JACK), 0));

        // P1 picks up magnifier and misses 3 times
        assertTrue(engine.toggleMagnifier(P1, true));
        for (int i = 0; i < 3; i++) {
            assertEquals(DurakGameEngine.MagnifierInspectOutcome.MISS,
                    engine.inspectCardWithMagnifier(P1, 0, true).outcome());
        }

        DurakClientSnapshot snapP1 = engine.buildSnapshotFor(P1);
        DurakClientSnapshot snapP2 = engine.buildSnapshotFor(P2);
        DurakClientSnapshot snapP3 = engine.buildSnapshotFor(P3);
        DurakClientSnapshot snapSpec = engine.buildSnapshotFor(SPEC);

        // P1 sees their own 3/5 misses and holding=true
        assertEquals(3, snapP1.magnifierMissesThisGame());
        assertEquals(5, snapP1.maxMagnifierMisses());
        assertTrue(snapP1.holdingMagnifier());

        // P2, P3, and spectator see ONLY their own 0/5 misses and holding=false — zero leakage of P1's damage!
        assertEquals(0, snapP2.magnifierMissesThisGame());
        assertFalse(snapP2.holdingMagnifier());
        assertEquals(0, snapP3.magnifierMissesThisGame());
        assertFalse(snapP3.holdingMagnifier());
        assertEquals(0, snapSpec.magnifierMissesThisGame());
        assertFalse(snapSpec.holdingMagnifier());

        // World state active holders list contains P1's public coordinates, with no damage/miss fields at all
        List<DurakWorldRenderState.MagnifierHolderVisual> holders = engine.getActiveMagnifierHolders();
        assertEquals(1, holders.size());
        assertEquals(P1, holders.get(0).playerUuid());
        assertEquals("Alice", holders.get(0).playerName());
    }
}
