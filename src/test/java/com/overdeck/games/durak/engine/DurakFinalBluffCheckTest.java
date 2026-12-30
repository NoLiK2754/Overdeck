package com.overdeck.games.durak.engine;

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

class DurakFinalBluffCheckTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000202");
    private static final UUID P3 = UUID.fromString("00000000-0000-0000-0000-000000000203");

    private static List<Card> standardDeck() {
        List<Card> deck = new ArrayList<>(36);
        for (Suit s : Suit.values()) {
            for (Rank r : Rank.values()) {
                if (r.getValue() >= 6) {
                    deck.add(new Card(s, r));
                }
            }
        }
        return deck;
    }

    /**
     * Sets up an empty-deck endgame with 2 humans: P1 main attacker, P2 defender.
     * Bottom trump is SPADES ACE (last card in standardDeck()).
     */
    private static DurakGameEngine createTwoPlayerEndgame(List<Card> p1Hand, List<Card> p2Hand, boolean bluffEnabled) {
        DurakGameEngine engine = new DurakGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1)
        ));
        if (!bluffEnabled) {
            assertTrue(engine.toggleBluff(P1));
        }
        engine.setLastLoserUuid(P2);
        assertTrue(engine.startGameWithDeck(P1, standardDeck()));
        engine.getDeckFieldForTest().clear();

        DurakPlayerSeatState s1 = engine.getMatchPlayersView().get(0);
        DurakPlayerSeatState s2 = engine.getMatchPlayersView().get(1);
        s1.getHand().clear();
        s1.getHand().addAll(p1Hand);
        s2.getHand().clear();
        s2.getHand().addAll(p2Hand);

        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());
        return engine;
    }

    @Test
    void entersFinalBluffCheck_bothOnHonestAndBluffedFinalDefense_noSpoiler() {
        // 1. Honest final defense (P2 covers 6♣ with A♣ as last card)
        DurakGameEngine honest = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.CLUBS, Rank.ACE)),
                true
        );
        assertTrue(honest.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(honest.playDefendCard(P2, new Card(Suit.CLUBS, Rank.ACE), 0));

        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, honest.getPhase());
        assertTrue(honest.isFinalBluffCheckActive());
        assertEquals(DurakGameEngine.FINAL_BLUFF_CHECK_BASE_TICKS, honest.getFinalBluffCheckRemainingTicks());

        // Snapshot flags: P1 (owner of slot 0) can accept; P2 (defender, no uncovered slots) cannot
        DurakClientSnapshot snapP1 = honest.buildSnapshotFor(P1);
        DurakClientSnapshot snapP2 = honest.buildSnapshotFor(P2);
        assertTrue(snapP1.finalBluffCheckActive());
        assertTrue(snapP1.canAcceptFinalBluffCheck());
        assertFalse(snapP1.hasAcceptedFinalBluffCheck());
        assertTrue(snapP2.finalBluffCheckActive());
        assertFalse(snapP2.canAcceptFinalBluffCheck());
        assertFalse(snapP2.hasAcceptedFinalBluffCheck());

        // Normal moves are blocked during FINAL_BLUFF_CHECK
        assertFalse(honest.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.KING)));
        assertFalse(honest.declareBitoOrPass(P1));
        assertFalse(honest.declareTake(P2));

        // 2. Bluffed final defense (P2 covers 6♣ with 7♦ — illegal!)
        DurakGameEngine bluffed = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.DIAMONDS, Rank.SEVEN)),
                true
        );
        assertTrue(bluffed.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(bluffed.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SEVEN), 0));

        // Identical entry into FINAL_BLUFF_CHECK -> zero spoiler!
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, bluffed.getPhase());
        assertEquals(DurakGameEngine.FINAL_BLUFF_CHECK_BASE_TICKS, bluffed.getFinalBluffCheckRemainingTicks());
    }

    @Test
    void finishesImmediatelyWithoutPhase_whenBluffDisabledOrAllInspectorsHaveZeroAttempts() {
        // 1. Bluff disabled -> instant FINISHED
        DurakGameEngine noBluff = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.CLUBS, Rank.ACE)),
                false
        );
        assertTrue(noBluff.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(noBluff.playDefendCard(P2, new Card(Suit.CLUBS, Rank.ACE), 0));
        assertEquals(DurakGamePhase.FINISHED, noBluff.getPhase());
        assertEquals(P1, noBluff.getLoserUuid());

        // 2. Eligible inspector (P1) has 0 remaining magnifier attempts (5/5 misses) -> instant FINISHED
        DurakGameEngine brokenMag = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.CLUBS, Rank.ACE)),
                true
        );
        brokenMag.setMagnifierMissesForSeat(0, DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME);
        assertTrue(brokenMag.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(brokenMag.playDefendCard(P2, new Card(Suit.CLUBS, Rank.ACE), 0));
        assertEquals(DurakGamePhase.FINISHED, brokenMag.getPhase());
        assertEquals(P1, brokenMag.getLoserUuid());
    }

    @Test
    void baseTimerPausesWhileHoldingMagnifier_andHardCap12sForcesCompletion() {
        DurakGameEngine engine = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.CLUBS, Rank.ACE)),
                true
        );
        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.ACE), 0));
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, engine.getPhase());

        // Tick 20 ticks without magnifier -> base drops from 100 to 80, hard cap from 240 to 220
        for (int i = 0; i < 20; i++) {
            engine.tickEngine();
        }
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, engine.getPhase());
        assertEquals(80, engine.getFinalBluffCheckRemainingTicks());
        assertEquals(220, engine.getFinalBluffCheckHardCapRemainingTicks());
        assertFalse(engine.isFinalBluffCheckPaused());

        // P1 picks up magnifier -> base timer PAUSES, hard cap continues ticking
        assertTrue(engine.toggleMagnifier(P1, true));
        assertTrue(engine.isFinalBluffCheckPaused());
        assertTrue(engine.buildSnapshotFor(P1).finalBluffCheckPaused());

        for (int i = 0; i < 219; i++) {
            engine.tickEngine();
            assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, engine.getPhase());
            assertEquals(80, engine.getFinalBluffCheckRemainingTicks(), "Base timer must stay paused while holding magnifier");
        }
        assertEquals(1, engine.getFinalBluffCheckHardCapRemainingTicks());

        // 240th total tick -> hard cap hits 0 -> forced FINISHED even though P1 still holds magnifier!
        engine.tickEngine();
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertEquals(P1, engine.getLoserUuid());
        assertFalse(engine.isHoldingMagnifier(P1));
    }

    @Test
    void earlyCompletion_whenAllInspectorsAccept_orLastAttemptBurned() {
        // 1. Early completion via AcceptFinalBluffCheck with 2 attackers (P1 and P3)
        DurakGameEngine engine = new DurakGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1),
                new SeatPlayerInfo(P3, "Carol", 2)
        ));
        engine.setLastLoserUuid(P2);
        assertTrue(engine.startGameWithDeck(P1, standardDeck()));
        engine.getDeckFieldForTest().clear();

        // Mark P3 as already having 2 cards, P1 with 2 cards, P2 with 2 cards; P1 & P3 each play a card, P2 covers both -> P2 finishes.
        // Wait: with 3 active players, P2 finishing leaves 2 active players, so let's make P1 empty too (so only P3 remains active)!
        engine.getMatchPlayersView().get(0).getHand().clear();
        engine.getMatchPlayersView().get(0).getHand().add(new Card(Suit.CLUBS, Rank.SIX));
        engine.getMatchPlayersView().get(1).getHand().clear();
        engine.getMatchPlayersView().get(1).getHand().addAll(List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.SEVEN)));
        engine.getMatchPlayersView().get(2).getHand().clear();
        engine.getMatchPlayersView().get(2).getHand().addAll(List.of(new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.HEARTS, Rank.KING)));

        assertTrue(engine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.SEVEN), 0));
        assertTrue(engine.playAttackCard(P3, new Card(Suit.DIAMONDS, Rank.SIX)));
        assertTrue(engine.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SEVEN), 1));

        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, engine.getPhase());
        assertTrue(engine.canAcceptFinalBluffCheck(P1));
        assertTrue(engine.canAcceptFinalBluffCheck(P3));
        assertFalse(engine.canAcceptFinalBluffCheck(P2));

        // P1 accepts -> phase stays active waiting for P3
        assertTrue(engine.handleAction(P1, DurakAction.acceptFinalBluffCheck()));
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, engine.getPhase());
        assertTrue(engine.hasAcceptedFinalBluffCheck(P1));
        assertFalse(engine.canAcceptFinalBluffCheck(P1));

        // P3 accepts -> all eligible inspectors accepted -> immediate FINISHED!
        assertTrue(engine.handleAction(P3, DurakAction.acceptFinalBluffCheck()));
        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertEquals(P3, engine.getLoserUuid());

        // 2. Early completion when sole inspector burns their 5th (last) magnifier attempt
        DurakGameEngine burnEngine = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.CLUBS, Rank.ACE)),
                true
        );
        burnEngine.setMagnifierMissesForSeat(0, DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME - 1);
        assertTrue(burnEngine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(burnEngine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.ACE), 0));
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, burnEngine.getPhase());

        assertTrue(burnEngine.toggleMagnifier(P1, true));
        DurakGameEngine.MagnifierInspectResult miss = burnEngine.inspectCardWithMagnifier(P1, 0, true);
        assertEquals(DurakGameEngine.MagnifierInspectOutcome.MISS, miss.outcome());
        assertTrue(miss.locked());
        // Last attempt burned -> immediate FINISHED!
        assertEquals(DurakGamePhase.FINISHED, burnEngine.getPhase());
        assertEquals(P1, burnEngine.getLoserUuid());
    }

    @Test
    void catchingBluffInFinalBluffCheck_cancelsGameEndAndResumes_bothDefenseAndThrowInScenarios() {
        // Scenario 1: Final defense bluff caught -> card returns to defender, phase returns to DEFENDING
        DurakGameEngine defBluff = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.DIAMONDS, Rank.SEVEN)),
                true
        );
        assertTrue(defBluff.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(defBluff.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SEVEN), 0));
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, defBluff.getPhase());

        assertTrue(defBluff.toggleMagnifier(P1, true));
        DurakGameEngine.MagnifierInspectResult caughtDef = defBluff.inspectCardWithMagnifier(P1, 0, true);
        assertTrue(caughtDef.caught());
        assertEquals(P2, caughtDef.blufferUuid());
        assertEquals(DurakGamePhase.DEFENDING, defBluff.getPhase());
        assertFalse(defBluff.isFinalBluffCheckActive());
        assertEquals(1, defBluff.getMatchPlayersView().get(1).getHand().size(), "Bluffed defense card must return to defender");
        assertFalse(defBluff.getTableSlotsView().get(0).isDefended());

        // Scenario 2: Final throw-in bluff while taking -> card returns to attacker, phase returns to TAKING_THROW_IN
        DurakGameEngine throwInBluff = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.HEARTS, Rank.KING)),
                List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.EIGHT)),
                true
        );
        assertTrue(throwInBluff.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(throwInBluff.declareTake(P2));
        assertEquals(DurakGamePhase.TAKING_THROW_IN, throwInBluff.getPhase());
        // P1 bluffs throw-in with Hearts King (rank KING not on table) as last card!
        assertTrue(throwInBluff.playAttackCard(P1, new Card(Suit.HEARTS, Rank.KING)));
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, throwInBluff.getPhase());
        assertTrue(throwInBluff.canAcceptFinalBluffCheck(P2));

        assertTrue(throwInBluff.toggleMagnifier(P2, true));
        DurakGameEngine.MagnifierInspectResult caughtAtk = throwInBluff.inspectCardWithMagnifier(P2, 1, false);
        assertTrue(caughtAtk.caught());
        assertEquals(P1, caughtAtk.blufferUuid());
        assertEquals(DurakGamePhase.TAKING_THROW_IN, throwInBluff.getPhase());
        assertFalse(throwInBluff.isFinalBluffCheckActive());
        assertEquals(1, throwInBluff.getMatchPlayersView().get(0).getHand().size(), "Bluffed throw-in card must return to attacker");
        assertEquals(1, throwInBluff.getTableSlotsView().size());
    }

    @Test
    void botBehavior_strictBluffTarget_splitChances_andAutoAcceptBranches() {
        // Verify separate catch chance formula is distinct and bounded in [MIN_BLUFF_CATCH_CHANCE, MAX_BLUFF_CATCH_CHANCE]
        double obviousCatch = DurakBotBluffEvaluator.computeBluffCatchChance(
                DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE, 1, 0, 5, 1.0);
        double sameColorCatch = DurakBotBluffEvaluator.computeBluffCatchChance(
                DurakBotBluffEvaluator.BluffCategory.SAME_COLOR_DEFENSE, 1, 0, 5, 1.0);
        assertTrue(obviousCatch > sameColorCatch);
        assertTrue(obviousCatch >= DurakBotBluffEvaluator.MIN_BLUFF_CATCH_CHANCE
                && obviousCatch <= DurakBotBluffEvaluator.MAX_BLUFF_CATCH_CHANCE);
        assertEquals(0.0, DurakBotBluffEvaluator.computeBluffCatchChance(
                DurakBotBluffEvaluator.BluffCategory.OBVIOUS_DEFENSE, 1, 0, 0, 1.0), 1e-9);

        // Helper to set up 1 human (defender, P1) vs 1 bot (attacker) endgame
        // 1. Honest final defense -> bot NEVER picks up magnifier, auto-accepts in 0.4-0.8s (8..16 ticks)!
        DurakGameEngine honestBot = createHumanVsBotDefenseEndgame(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.CLUBS, Rank.ACE));
        UUID bot1 = honestBot.getMainAttackerUuid();
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, honestBot.getPhase());
        int ticksToFinish = 0;
        boolean botEverHeld = false;
        while (honestBot.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK && ticksToFinish < 30) {
            honestBot.tickEngine();
            ticksToFinish++;
            if (honestBot.isHoldingMagnifier(bot1)) {
                botEverHeld = true;
            }
        }
        assertFalse(botEverHeld, "Bot must NEVER inspect an honest card in FINAL_BLUFF_CHECK");
        assertEquals(DurakGamePhase.FINISHED, honestBot.getPhase());
        assertTrue(ticksToFinish >= DurakBotMagnifierController.FINAL_ACCEPT_MIN_TICKS
                        && ticksToFinish <= DurakBotMagnifierController.FINAL_ACCEPT_MAX_TICKS + 1,
                "Bot should auto-accept honest move in ~0.4-0.8s, took " + ticksToFinish + " ticks");

        // 2. Bluff present + IGNORE -> bot never picks up magnifier, auto-accepts in 0.4-0.8s
        DurakGameEngine ignoreBot = createHumanVsBotDefenseEndgame(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN));
        ignoreBot.setForcedFinalCheckActionForTest(DurakBotBluffEvaluator.EvaluationAction.IGNORE);
        UUID bot2 = ignoreBot.getMainAttackerUuid();
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, ignoreBot.getPhase());
        int ignoreTicks = 0;
        boolean ignoreHeld = false;
        while (ignoreBot.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK && ignoreTicks < 30) {
            ignoreBot.tickEngine();
            ignoreTicks++;
            if (ignoreBot.isHoldingMagnifier(bot2)) {
                ignoreHeld = true;
            }
        }
        assertFalse(ignoreHeld);
        assertEquals(DurakGamePhase.FINISHED, ignoreBot.getPhase());
        assertTrue(ignoreTicks <= DurakBotMagnifierController.FINAL_ACCEPT_MAX_TICKS + 1);

        // 3. Bluff present + FAKE_HOVER -> bot picks up magnifier, drops without catching, immediately auto-accepts
        DurakGameEngine fakeHoverBot = createHumanVsBotDefenseEndgame(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN));
        fakeHoverBot.setForcedFinalCheckActionForTest(DurakBotBluffEvaluator.EvaluationAction.FAKE_HOVER);
        UUID bot3 = fakeHoverBot.getMainAttackerUuid();
        boolean fhHeld = false;
        for (int i = 0; i < 160 && fakeHoverBot.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK; i++) {
            fakeHoverBot.tickEngine();
            if (fakeHoverBot.isHoldingMagnifier(bot3)) {
                fhHeld = true;
            }
        }
        assertTrue(fhHeld, "Bot should pick up magnifier for FAKE_HOVER");
        assertEquals(DurakGamePhase.FINISHED, fakeHoverBot.getPhase());
        assertEquals(0, fakeHoverBot.getMagnifierMissesThisGame(bot3));

        // 4. Bluff present + INSPECT + catch fails -> bot inspects (pausing base timer), returns magnifier, auto-accepts -> FINISHED
        DurakGameEngine missCatchBot = createHumanVsBotDefenseEndgame(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN));
        missCatchBot.setForcedFinalCheckActionForTest(DurakBotBluffEvaluator.EvaluationAction.INSPECT);
        missCatchBot.setForcedFinalCheckCatchForTest(false);
        UUID bot4 = missCatchBot.getMainAttackerUuid();
        boolean sawPausedDuringBotInspect = false;
        for (int i = 0; i < 180 && missCatchBot.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK; i++) {
            missCatchBot.tickEngine();
            if (missCatchBot.isHoldingMagnifier(bot4) && missCatchBot.isFinalBluffCheckPaused()) {
                sawPausedDuringBotInspect = true;
            }
        }
        assertTrue(sawPausedDuringBotInspect, "Base timer must pause while bot holds magnifier");
        assertEquals(DurakGamePhase.FINISHED, missCatchBot.getPhase());

        // 5. Bluff present + INSPECT + catch succeeds -> bot exposes bluff, rolls back, cancels FINAL_BLUFF_CHECK -> DEFENDING!
        DurakGameEngine catchBot = createHumanVsBotDefenseEndgame(
                new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN));
        catchBot.setForcedFinalCheckActionForTest(DurakBotBluffEvaluator.EvaluationAction.INSPECT);
        catchBot.setForcedFinalCheckCatchForTest(true);
        for (int i = 0; i < 180 && catchBot.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK; i++) {
            catchBot.tickEngine();
        }
        assertEquals(DurakGamePhase.DEFENDING, catchBot.getPhase());
        assertFalse(catchBot.isFinalBluffCheckActive());
        assertFalse(catchBot.getTableSlotsView().get(0).isDefended());
    }

    private static DurakGameEngine createHumanVsBotDefenseEndgame(Card botAttackCard, Card humanDefenseCard) {
        DurakGameEngine engine = new DurakGameEngine(new Random(7));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Alice", 0)));
        assertTrue(engine.addBot(P1));
        engine.setLastLoserUuid(P1);
        assertTrue(engine.startGameWithDeck(P1, standardDeck()));
        engine.getDeckFieldForTest().clear();

        DurakPlayerSeatState humanSeat = engine.getMatchPlayersView().stream()
                .filter(p -> p.getUuid().equals(P1)).findFirst().orElseThrow();
        DurakPlayerSeatState botSeat = engine.getMatchPlayersView().stream()
                .filter(p -> !p.getUuid().equals(P1)).findFirst().orElseThrow();
        UUID botUuid = botSeat.getUuid();
        assertTrue(DurakGameEngine.isBotUuid(botUuid));
        assertEquals(botUuid, engine.getMainAttackerUuid());
        assertEquals(P1, engine.getDefenderUuid());

        botSeat.getHand().clear();
        botSeat.getHand().addAll(List.of(botAttackCard, new Card(Suit.HEARTS, Rank.KING)));
        humanSeat.getHand().clear();
        humanSeat.getHand().add(humanDefenseCard);

        assertTrue(engine.playAttackCard(botUuid, botAttackCard));
        assertTrue(engine.playDefendCard(P1, humanDefenseCard, 0));
        return engine;
    }
}
