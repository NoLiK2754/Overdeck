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
        assertEquals("Alice", holders.get(0).displayName());
        assertEquals(0, holders.get(0).seatIndex());
        assertFalse(holders.get(0).isBot());
    }

    @Test
    void contextualOdds_categoriesModifiersAndClamping() {
        // Classification checks
        assertEquals(DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE,
                DurakBotBluffEvaluator.classifyDefenseBluff(
                        new Card(Suit.HEARTS, Rank.SIX), new Card(Suit.SPADES, Rank.ACE), Suit.HEARTS));
        assertEquals(DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE,
                DurakBotBluffEvaluator.classifyDefenseBluff(
                        new Card(Suit.CLUBS, Rank.JACK), new Card(Suit.CLUBS, Rank.SEVEN), Suit.HEARTS));
        assertEquals(DurakBotBluffEvaluator.BluffCategory.WRONG_COLOR_DEFENSE,
                DurakBotBluffEvaluator.classifyDefenseBluff(
                        new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.DIAMONDS, Rank.NINE), Suit.HEARTS));
        assertEquals(DurakBotBluffEvaluator.BluffCategory.CLOSE_RANK_DEFENSE,
                DurakBotBluffEvaluator.classifyDefenseBluff(
                        new Card(Suit.CLUBS, Rank.NINE), new Card(Suit.CLUBS, Rank.SEVEN), Suit.HEARTS));
        assertEquals(DurakBotBluffEvaluator.BluffCategory.SAME_COLOR_DEFENSE,
                DurakBotBluffEvaluator.classifyDefenseBluff(
                        new Card(Suit.CLUBS, Rank.EIGHT), new Card(Suit.SPADES, Rank.NINE), Suit.HEARTS));

        // Throw-in classification
        assertEquals(DurakBotBluffEvaluator.BluffCategory.THROW_IN_CLEAN_TABLE,
                DurakBotBluffEvaluator.classifyThrowInBluff(
                        new Card(Suit.CLUBS, Rank.KING), Set.of(Rank.SIX, Rank.EIGHT)));
        assertEquals(DurakBotBluffEvaluator.BluffCategory.THROW_IN_MEDIUM_TABLE,
                DurakBotBluffEvaluator.classifyThrowInBluff(
                        new Card(Suit.CLUBS, Rank.ACE), Set.of(Rank.SIX, Rank.EIGHT, Rank.TEN)));
        assertEquals(DurakBotBluffEvaluator.BluffCategory.THROW_IN_BUSY_TABLE,
                DurakBotBluffEvaluator.classifyThrowInBluff(
                        new Card(Suit.CLUBS, Rank.ACE), Set.of(Rank.SIX, Rank.EIGHT, Rank.TEN, Rank.QUEEN)));
        assertEquals(DurakBotBluffEvaluator.BluffCategory.THROW_IN_BUSY_TABLE,
                DurakBotBluffEvaluator.classifyThrowInBluff(
                        new Card(Suit.CLUBS, Rank.SEVEN), Set.of(Rank.SIX))); // adjacent rank

        // OBVIOUS_DEFENSE > SAME_COLOR_DEFENSE (elevated inspect chances)
        double obvious = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE, 1, 0, 5, 1.0);
        double sameColor = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.SAME_COLOR_DEFENSE, 1, 0, 5, 1.0);
        assertEquals(0.95, obvious, 1e-9);
        assertEquals(0.62, sameColor, 1e-9);
        assertTrue(obvious > sameColor);

        // Early-round vigilance (first 6 played cards) strongly boosts check chance
        double earlySameColor = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.SAME_COLOR_DEFENSE, 1, 0, 5, 1.0, 3);
        assertEquals(0.87, earlySameColor, 1e-9);
        assertTrue(earlySameColor > sameColor);

        // Clutter penalty lowers chance
        double cluttered = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE, 4, 0, 5, 1.0);
        assertEquals(0.80, cluttered, 1e-9);
        assertTrue(cluttered < obvious);

        // Reputation bonus (caughtBluffsBySeat) raises chance
        double suspicious = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.SAME_COLOR_DEFENSE, 1, 2, 5, 1.0);
        assertEquals(0.82, suspicious, 1e-9);
        assertTrue(suspicious > sameColor);

        // Low remaining attempts (<= 2) reduces aggression and honest mistakes
        double lowLivesBluff = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.WRONG_COLOR_DEFENSE, 1, 0, 2, 1.0);
        assertEquals(0.78, lowLivesBluff, 1e-9);
        double normalHonest = DurakBotBluffEvaluator.computeHonestMistakeChance(2, 1, 5);
        double lowLivesHonest = DurakBotBluffEvaluator.computeHonestMistakeChance(2, 1, 2);
        assertEquals(normalHonest * 0.30, lowLivesHonest, 1e-9);
        assertTrue(normalHonest <= 0.12 + 1e-9);

        // Clamping strictly inside [0.45, 0.98]
        double floorClamped = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.SAME_COLOR_DEFENSE, 6, 0, 1, 0.85);
        double ceilClamped = DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE, 1, 5, 5, 1.15);
        assertEquals(0.45, floorClamped, 1e-9);
        assertEquals(0.98, ceilClamped, 1e-9);

        // 0 attempts -> 0%
        assertEquals(0.0, DurakBotBluffEvaluator.computeBluffInspectChance(
                DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE, 1, 3, 0, 1.0), 1e-9);
        assertEquals(0.0, DurakBotBluffEvaluator.computeHonestMistakeChance(1, 3, 0), 1e-9);
    }

    @Test
    void oneRollRule_coveredBluffIgnored_andFakeHoverSpendsZeroAttempts() {
        // Covered attack bluff is ALWAYS IGNORE (0%)
        Random rng = new Random(42);
        for (int i = 0; i < 200; i++) {
            DurakBotBluffEvaluator.EvaluationAction act = DurakBotBluffEvaluator.evaluateCard(
                    false, true, DurakBotBluffEvaluator.BluffCategory.THROW_IN_CLEAN_TABLE,
                    2, 3, 5, 1.15, rng);
            assertEquals(DurakBotBluffEvaluator.EvaluationAction.IGNORE, act);
        }

        // Honest cards are ALWAYS IGNORE (bots only check actual bluff cards, never honest ones)
        for (int i = 0; i < 500; i++) {
            DurakBotBluffEvaluator.EvaluationAction act = DurakBotBluffEvaluator.evaluateCard(
                    false, false, null, 1, 0, 5, 1.0, rng);
            assertEquals(DurakBotBluffEvaluator.EvaluationAction.IGNORE, act,
                    "Honest cards must never be inspected or fake-hovered by bots");
        }

        // One-roll rule in engine: if bot rolls IGNORE on a card, ticking 200 times NEVER re-rolls or starts a task
        DurakGameEngine engine = new DurakGameEngine(new Random(99));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice", 0)));
        assertTrue(engine.addBot(P1));
        List<Card> h1 = List.of(
                new Card(Suit.HEARTS, Rank.SIX),
                new Card(Suit.CLUBS, Rank.SIX),
                new Card(Suit.CLUBS, Rank.SEVEN),
                new Card(Suit.CLUBS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.CLUBS, Rank.TEN)
        );
        List<Card> hBot = List.of(
                new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT)
        );
        assertTrue(engine.startGameWithDeck(P1, buildDeck(List.of(h1, hBot), new Card(Suit.HEARTS, Rank.JACK))));
        // Advance past first-turn proof reveal
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            engine.tickEngine();
        }
        UUID botUuid = engine.getDefenderUuid();
        assertTrue(DurakGameEngine.isBotUuid(botUuid));
        int botSeat = engine.resolveSeatIndexForPlayer(botUuid);

        // Play an honest attack card; run one tick so bot evaluates it once
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        // Force enough ticks to finish any initial task if it happened to roll FAKE_HOVER/INSPECT
        for (int i = 0; i < 120; i++) {
            engine.tickEngine();
        }
        int missesAfterFirstEval = engine.getMagnifierMissesThisGame(botUuid);
        assertFalse(engine.hasBotMagnifierTaskForSeat(botSeat));

        // Ticking another 200 times on the same unchanged table MUST NEVER re-evaluate the same card
        for (int i = 0; i < 200; i++) {
            engine.tickEngine();
            assertFalse(engine.hasBotMagnifierTaskForSeat(botSeat),
                    "Bot must evaluate each card strictly once per bout");
            assertFalse(engine.isHoldingMagnifier(botUuid));
        }
        assertEquals(missesAfterFirstEval, engine.getMagnifierMissesThisGame(botUuid));
    }

    @Test
    void botMagnifierCycle_pausesMainMove_movesAndInspects_cancelsOnPhaseOrCover_andKeepsMissesPrivate() {
        // Deterministic seed where bot inspects an OBVIOUS_DEFENSE bluff
        DurakGameEngine engine = null;
        UUID botUuid = null;
        for (int seed = 1; seed <= 20; seed++) {
            DurakGameEngine candidate = new DurakGameEngine(new Random(seed));
            candidate.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice", 0)));
            assertTrue(candidate.addBot(P1));
            List<Card> hHuman = List.of(
                    new Card(Suit.DIAMONDS, Rank.SIX),
                    new Card(Suit.DIAMONDS, Rank.SEVEN),
                    new Card(Suit.SPADES, Rank.SIX),
                    new Card(Suit.SPADES, Rank.SEVEN),
                    new Card(Suit.DIAMONDS, Rank.EIGHT),
                    new Card(Suit.SPADES, Rank.EIGHT)
            );
            List<Card> hBot = List.of(
                    new Card(Suit.HEARTS, Rank.SIX),
                    new Card(Suit.CLUBS, Rank.ACE),
                    new Card(Suit.CLUBS, Rank.KING),
                    new Card(Suit.CLUBS, Rank.QUEEN),
                    new Card(Suit.CLUBS, Rank.JACK),
                    new Card(Suit.CLUBS, Rank.TEN)
            );
            assertTrue(candidate.startGameWithDeck(P1, buildDeck(List.of(hHuman, hBot), new Card(Suit.HEARTS, Rank.ACE))));
            for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
                candidate.tickEngine();
            }
            // Bot is main attacker (holds Hearts 6), human is defender
            botUuid = candidate.getMainAttackerUuid();
            assertTrue(DurakGameEngine.isBotUuid(botUuid));
            assertTrue(candidate.playAttackCard(botUuid, new Card(Suit.HEARTS, Rank.SIX)));
            // Human bluffs with non-trump Diamonds 6 on trump Hearts 6 (OBVIOUS_DEFENSE = 0.95)
            assertTrue(candidate.playDefendCard(P1, new Card(Suit.DIAMONDS, Rank.SIX), 0));
            candidate.setForcedFinalCheckCatchForTest(true);
            candidate.tickEngine();
            if (candidate.isBotBusyWithMagnifier(botUuid)) {
                engine = candidate;
                break;
            }
        }
        assertNotNull(engine, "Expected bot to schedule a magnifier inspection on an obvious bluff");
        assertNotNull(botUuid);

        // While bot is busy with its magnifier cycle, its normal AI move is PAUSED
        assertFalse(engine.hasPendingBotMove(), "Normal AI move must pause while bot is in magnifier cycle");

        boolean sawBotHolding = false;
        boolean sawBotMoved = false;
        boolean sawBluffCaughtEvent = false;
        float firstX = Float.NaN;

        for (int tick = 0; tick < 160; tick++) {
            engine.tickEngine();
            if (engine.isHoldingMagnifier(botUuid)) {
                List<DurakWorldRenderState.MagnifierHolderVisual> holders = engine.getActiveMagnifierHolders();
                assertEquals(1, holders.size());
                DurakWorldRenderState.MagnifierHolderVisual hv = holders.get(0);
                assertEquals(botUuid, hv.playerUuid());
                assertTrue(hv.isBot());
                assertFalse(hv.displayName().isBlank());
                assertTrue(hv.seatIndex() >= 0);
                if (!sawBotHolding) {
                    sawBotHolding = true;
                    firstX = hv.tableX();
                } else if (Math.abs(hv.tableX() - firstX) > 0.05F) {
                    sawBotMoved = true;
                }
            }
            for (TableGameEvent ev : engine.drainPendingEvents()) {
                if (ev instanceof DurakEvent.BluffCaught caught) {
                    sawBluffCaughtEvent = true;
                    assertEquals(P1, caught.blufferUuid());
                    assertEquals(botUuid, caught.inspectorUuid());
                    assertTrue(caught.isDefenseCard());
                }
                assertFalse(ev instanceof DurakEvent.MagnifierMiss,
                        "Bot must never emit MagnifierMiss event");
            }
        }

        assertTrue(sawBotHolding, "Bot should physically pick up the magnifier");
        assertTrue(sawBotMoved, "Bot should smoothly move the magnifier toward the target card");
        assertTrue(sawBluffCaughtEvent, "Bot should catch the obvious defense bluff and emit BluffCaught");
        assertFalse(engine.isHoldingMagnifier(botUuid), "Bot should drop magnifier after returning");
        assertEquals(0, engine.getMagnifierMissesThisGame(botUuid), "Catching a bluff must NOT spend an attempt");
        assertEquals(1, engine.getCaughtBluffsForSeat(engine.resolveSeatIndexForPlayer(P1)),
                "caughtBluffsBySeat must increment for the bluffer's seat");

        // Verify cancellation when target card is covered/removed or phase changes, plus bot miss privacy
        assertTrue(engine.startNewSession(P1));
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            engine.tickEngine();
        }
        UUID atk = engine.getMainAttackerUuid();
        UUID def = engine.getDefenderUuid();
        DurakPlayerSeatState atkState = engine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(atk)).findFirst().orElseThrow();
        Card lead = atkState.getHand().get(0);
        assertTrue(engine.playAttackCard(atk, lead));
        if (DurakGameEngine.isBotUuid(def)) {
            assertTrue(engine.toggleMagnifier(def, true));
            DurakGameEngine.MagnifierInspectResult miss = engine.inspectCardWithMagnifier(def, 0, false);
            assertEquals(DurakGameEngine.MagnifierInspectOutcome.MISS, miss.outcome());
            assertEquals(1, engine.getMagnifierMissesThisGame(def));
            // Privacy: NO MagnifierMiss event is emitted for a bot miss!
            assertTrue(engine.drainPendingEvents().isEmpty(),
                    "Bot miss must NOT send MagnifierMiss event to players");
            assertEquals(0, engine.buildSnapshotFor(P1).magnifierMissesThisGame());
            // Phase change (defender takes -> attacker passes -> bout finishes) auto-drops bot's magnifier
            assertTrue(engine.declareTake(def));
            assertTrue(engine.declareBitoOrPass(atk));
            assertFalse(engine.isHoldingMagnifier(def));
        } else {
            // Bot is attacker: human defends, bot inspects and misses silently
            DurakPlayerSeatState defState = engine.getMatchPlayersView().stream()
                    .filter(p -> p.getUuid().equals(def)).findFirst().orElseThrow();
            Suit trump = engine.getTrumpSuit();
            Card legalCover = defState.getHand().stream()
                    .filter(c -> DurakMoveValidator.canBeat(c, lead, trump))
                    .findFirst().orElse(null);
            if (legalCover != null) {
                assertTrue(engine.playDefendCard(def, legalCover, 0));
                assertTrue(engine.toggleMagnifier(atk, true));
                DurakGameEngine.MagnifierInspectResult miss = engine.inspectCardWithMagnifier(atk, 0, true);
                assertEquals(DurakGameEngine.MagnifierInspectOutcome.MISS, miss.outcome());
                assertEquals(1, engine.getMagnifierMissesThisGame(atk));
                assertTrue(engine.drainPendingEvents().isEmpty(),
                        "Bot miss must NOT send MagnifierMiss event to players");
                assertEquals(0, engine.buildSnapshotFor(P1).magnifierMissesThisGame());
            }
        }
    }

    @Test
    void playerBotSubstitution_inheritsAttemptsAndPairOwnership_andCancelsActiveMagnifier() {
        DurakGameEngine engine = createThreePlayerMatch();
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            engine.tickEngine();
        }

        // P1 (seat 0) attacks with 6♣, P2 (seat 1) defends honestly with J♣
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.JACK), 0));

        // P1 picks up magnifier and spends 2 attempts (misses 2/5), still holding magnifier
        assertTrue(engine.toggleMagnifier(P1, true));
        assertEquals(1, engine.inspectCardWithMagnifier(P1, 0, true).missesNow());
        assertEquals(2, engine.inspectCardWithMagnifier(P1, 0, true).missesNow());
        assertTrue(engine.isHoldingMagnifier(P1));
        assertEquals(2, engine.getMagnifierMissesForSeat(0));

        // P1 leaves mid-match -> magnifier immediately dropped, game pauses
        assertTrue(engine.notifyPlayerLeft(P1));
        assertFalse(engine.isHoldingMagnifier(P1));
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());

        // Strict majority (>50%) of remaining humans (P2 + P3 -> 2 votes) replaces leaver with bot
        assertTrue(engine.voteReplaceWithBot(P2));
        assertEquals(DurakGamePhase.PAUSED, engine.getPhase());
        assertTrue(engine.voteReplaceWithBot(P3));
        assertNotEquals(DurakGamePhase.PAUSED, engine.getPhase());

        // Find the substitute bot at seat 0
        DurakPlayerSeatState subBot = engine.getMatchPlayersView().stream()
                .filter(p -> p.getChairSlotIndex() == 0)
                .findFirst()
                .orElseThrow();
        UUID subBotUuid = subBot.getUuid();
        assertTrue(DurakGameEngine.isBotUuid(subBotUuid));

        // Bot inherited P1's 2/5 misses, pair ownership on slot 0, and has a 1.5-2.5s look-around pause pending!
        assertEquals(2, engine.getMagnifierMissesThisGame(subBotUuid));
        assertEquals(subBotUuid, engine.getTableSlotsView().get(0).getAttackerUuid());
        assertTrue(engine.hasBotLookAroundPending(0),
                "Newly substituted bot must wait 1.5-2.5s look-around pause before evaluating table");

        // Now test Bot -> Player: have the bot pick up the magnifier, then replace bot with a returning human P1
        assertTrue(engine.toggleMagnifier(subBotUuid, true));
        assertTrue(engine.isHoldingMagnifier(subBotUuid));
        // Bot spends 1 more attempt -> now 3/5 on seat 0
        assertEquals(3, engine.inspectCardWithMagnifier(subBotUuid, 0, true).missesNow());
        assertEquals(3, engine.getMagnifierMissesForSeat(0));

        assertTrue(engine.replaceBotWithPlayer(0, P1, "Alice"));

        // Bot's magnifier was immediately dropped; P1 inherits 3/5 misses and pair ownership on slot 0!
        assertFalse(engine.isHoldingMagnifier(subBotUuid));
        assertFalse(engine.hasBotMagnifierTaskForSeat(0));
        assertEquals(3, engine.getMagnifierMissesThisGame(P1));
        assertEquals(P1, engine.getTableSlotsView().get(0).getAttackerUuid());
        DurakClientSnapshot snapP1 = engine.buildSnapshotFor(P1);
        assertEquals(3, snapP1.magnifierMissesThisGame());
        assertFalse(snapP1.holdingMagnifier());

        // P1 can immediately use their inherited pair ownership on slot 0
        assertTrue(engine.toggleMagnifier(P1, true));
        assertEquals(4, engine.inspectCardWithMagnifier(P1, 0, true).missesNow());
    }

    @Test
    void magnifierMove_rejectsNonFiniteCoords_andClampsOutOfRangeValues() {
        DurakGameEngine engine = createThreePlayerMatch();
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            engine.tickEngine();
        }
        assertTrue(engine.toggleMagnifier(P1, true));

        assertFalse(engine.moveMagnifier(P1, Float.NaN, 0.0F));
        assertFalse(engine.moveMagnifier(P1, 0.0F, Float.POSITIVE_INFINITY));
        assertFalse(engine.moveMagnifier(P1, Float.NEGATIVE_INFINITY, Float.NaN));

        assertTrue(engine.moveMagnifier(P1, 99.0F, -99.0F));
        var holders = engine.getActiveMagnifierHolders();
        assertEquals(1, holders.size());
        assertTrue(Float.isFinite(holders.get(0).tableX()));
        assertTrue(Float.isFinite(holders.get(0).tableZ()));
        assertTrue(Math.abs(holders.get(0).tableX()) <= 1.55F + 1e-4F);
        assertTrue(Math.abs(holders.get(0).tableZ()) <= 1.55F + 1e-4F);
    }

    @Test
    void snapshotPrivacy_hidesOpponentHandsAndMagnifierMissCounters() {
        DurakGameEngine engine = createThreePlayerMatch();
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            engine.tickEngine();
        }
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.JACK), 0));
        assertTrue(engine.toggleMagnifier(P1, true));
        assertEquals(1, engine.inspectCardWithMagnifier(P1, 0, true).missesNow());

        UUID spectator = UUID.fromString("00000000-0000-0000-0000-000000000099");
        DurakClientSnapshot snapP1 = engine.buildSnapshotFor(P1);
        DurakClientSnapshot snapP2 = engine.buildSnapshotFor(P2);
        DurakClientSnapshot snapSpec = engine.buildSnapshotFor(spectator);

        assertEquals(1, snapP1.magnifierMissesThisGame());
        assertEquals(0, snapP2.magnifierMissesThisGame(), "P2 must not see P1's magnifier misses");
        assertEquals(0, snapSpec.magnifierMissesThisGame(), "Spectator must not see player magnifier misses");
        assertTrue(snapSpec.myHand().isEmpty(), "Spectator must never receive any player's hand");
        assertNotEquals(snapP1.myHand(), snapP2.myHand());
    }

    @Test
    void normalBout_botInspectsOnlyBluffs_andAppliesSeparateCatchChance() {
        // 1. Honest defense -> bot NEVER schedules magnifier task or picks up magnifier
        DurakGameEngine honestEngine = new DurakGameEngine(new Random(11));
        honestEngine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice", 0)));
        assertTrue(honestEngine.addBot(P1));
        List<Card> hHumanHonest = List.of(
                new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.SEVEN),
                new Card(Suit.SPADES, Rank.SIX),
                new Card(Suit.SPADES, Rank.SEVEN),
                new Card(Suit.DIAMONDS, Rank.EIGHT),
                new Card(Suit.SPADES, Rank.EIGHT)
        );
        List<Card> hBotHonest = List.of(
                new Card(Suit.HEARTS, Rank.SIX),
                new Card(Suit.CLUBS, Rank.ACE),
                new Card(Suit.CLUBS, Rank.KING),
                new Card(Suit.CLUBS, Rank.QUEEN),
                new Card(Suit.CLUBS, Rank.JACK),
                new Card(Suit.CLUBS, Rank.TEN)
        );
        assertTrue(honestEngine.startGameWithDeck(P1,
                buildDeck(List.of(hHumanHonest, hBotHonest), new Card(Suit.HEARTS, Rank.ACE))));
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            honestEngine.tickEngine();
        }
        UUID botH = honestEngine.getMainAttackerUuid();
        assertTrue(DurakGameEngine.isBotUuid(botH));
        assertTrue(honestEngine.playAttackCard(botH, new Card(Suit.HEARTS, Rank.SIX)));
        assertTrue(honestEngine.playDefendCard(P1, new Card(Suit.HEARTS, Rank.SEVEN), 0));
        for (int i = 0; i < 120; i++) {
            honestEngine.tickEngine();
            assertFalse(honestEngine.isHoldingMagnifier(botH),
                    "Bot must never pick up magnifier for an honest card");
            assertFalse(honestEngine.isBotBusyWithMagnifier(botH));
        }

        // 2. Bluff defense + catch roll FAILS -> bot physically inspects with magnifier, then puts it back WITHOUT exposing!
        DurakGameEngine missCatchEngine = null;
        UUID botUuid = null;
        for (int seed = 1; seed <= 20; seed++) {
            DurakGameEngine candidate = new DurakGameEngine(new Random(seed));
            candidate.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice", 0)));
            assertTrue(candidate.addBot(P1));
            List<Card> hHuman = List.of(
                    new Card(Suit.DIAMONDS, Rank.SIX),
                    new Card(Suit.DIAMONDS, Rank.SEVEN),
                    new Card(Suit.SPADES, Rank.SIX),
                    new Card(Suit.SPADES, Rank.SEVEN),
                    new Card(Suit.DIAMONDS, Rank.EIGHT),
                    new Card(Suit.SPADES, Rank.EIGHT)
            );
            List<Card> hBot = List.of(
                    new Card(Suit.HEARTS, Rank.SIX),
                    new Card(Suit.CLUBS, Rank.ACE),
                    new Card(Suit.CLUBS, Rank.KING),
                    new Card(Suit.CLUBS, Rank.QUEEN),
                    new Card(Suit.CLUBS, Rank.JACK),
                    new Card(Suit.CLUBS, Rank.TEN)
            );
            assertTrue(candidate.startGameWithDeck(P1, buildDeck(List.of(hHuman, hBot), new Card(Suit.HEARTS, Rank.ACE))));
            for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
                candidate.tickEngine();
            }
            botUuid = candidate.getMainAttackerUuid();
            assertTrue(candidate.playAttackCard(botUuid, new Card(Suit.HEARTS, Rank.SIX)));
            assertTrue(candidate.playDefendCard(P1, new Card(Suit.DIAMONDS, Rank.SIX), 0));
            candidate.setForcedFinalCheckCatchForTest(false);
            candidate.tickEngine();
            if (candidate.isBotBusyWithMagnifier(botUuid)) {
                missCatchEngine = candidate;
                break;
            }
        }
        assertNotNull(missCatchEngine, "Expected bot to inspect bluff card");
        boolean sawHolding = false;
        for (int i = 0; i < 160; i++) {
            missCatchEngine.tickEngine();
            if (missCatchEngine.isHoldingMagnifier(botUuid)) {
                sawHolding = true;
            }
        }
        assertTrue(sawHolding, "Bot should pick up magnifier during normal-bout bluff inspection");
        assertFalse(missCatchEngine.isHoldingMagnifier(botUuid), "Bot should return magnifier after failed catch roll");
        assertTrue(missCatchEngine.getTableSlotsView().get(0).isDefended(),
                "Bluff must remain unexposed when catch roll fails");
        assertEquals(0, missCatchEngine.getMagnifierMissesThisGame(botUuid),
                "Failed catch roll on a real bluff must not spend a magnifier attempt");
    }

    @Test
    void relocatePlayerSeat_updatesChairSlotMagnifierCountersAndTableSlotOwnership() {
        DurakGameEngine engine = createThreePlayerMatch();
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            engine.tickEngine();
        }
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.JACK), 0));
        assertTrue(engine.toggleMagnifier(P1, true));
        assertEquals(1, engine.inspectCardWithMagnifier(P1, 0, true).missesNow());
        assertEquals(0, engine.getSeatIndexForPlayer(P1));

        // Cannot relocate onto P2's slot (1)
        assertFalse(engine.relocatePlayerSeat(P1, 1));
        assertEquals(0, engine.getSeatIndexForPlayer(P1));

        // Relocate P1 from broken chair 0 to free chair 5
        assertTrue(engine.relocatePlayerSeat(P1, 5));
        assertEquals(5, engine.getSeatIndexForPlayer(P1));
        assertEquals(1, engine.getMagnifierMissesForSeat(5));
        assertEquals(0, engine.getMagnifierMissesForSeat(0));
        assertEquals(5, engine.getTableSlotsView().get(0).getAttackerSeatIndex());
    }

    @Test
    void moveMagnifier_emitsCoalescedVisualEventsWithoutTriggeringFullChunkSync() {
        DurakGameEngine engine = createThreePlayerMatch();
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 1; i++) {
            engine.tickEngine();
        }
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.toggleMagnifier(P2, true));
        // Pickup marks holder dirty once
        assertTrue(engine.tickEngine());

        // Rapid cursor movements coalesce and do NOT trigger full tickEngine() chunk broadcast
        assertFalse(engine.handleAction(P2, DurakAction.moveMagnifier(0.15F, -0.20F)));
        assertFalse(engine.handleAction(P2, DurakAction.moveMagnifier(0.45F, 0.10F)));
        assertTrue(DurakAction.moveMagnifier(0.45F, 0.10F).isSilentCursorUpdate());
        assertFalse(engine.tickEngine(), "Pure magnifier cursor motion must not trigger full world broadcast");
        assertTrue(engine.drainPendingEvents().isEmpty(), "Cursor events must not pollute gameplay event queue");

        List<TableGameEvent> visualEvents = engine.drainPendingVisualEvents();
        assertEquals(1, visualEvents.size(), "Multiple moves for same holder should coalesce to latest position");
        DurakEvent.MagnifierCursor cursor = assertInstanceOf(DurakEvent.MagnifierCursor.class, visualEvents.get(0));
        assertEquals(P2, cursor.holderUuid());
        assertEquals(0.45F, cursor.tableX(), 1e-4F);
        assertEquals(0.10F, cursor.tableZ(), 1e-4F);
        assertTrue(engine.drainPendingVisualEvents().isEmpty());
    }
}
