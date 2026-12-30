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

class DurakEpoletsTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000301");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000302");
    private static final UUID P3 = UUID.fromString("00000000-0000-0000-0000-000000000303");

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
     * Sets up a 2-player endgame (P1 main attacker, P2 defender; trump is SPADES).
     */
    private static DurakGameEngine createTwoPlayerEndgame(List<Card> p1Hand,
                                                          List<Card> p2Hand,
                                                          boolean bluffEnabled,
                                                          boolean epoletsEnabled) {
        DurakGameEngine engine = new DurakGameEngine(new Random(17));
        engine.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1)
        ));
        if (!bluffEnabled) {
            assertTrue(engine.toggleBluff(P1));
        }
        if (!epoletsEnabled) {
            assertTrue(engine.toggleEpolets(P1));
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
        engine.consumePersistenceDirty();

        assertEquals(P1, engine.getMainAttackerUuid());
        assertEquals(P2, engine.getDefenderUuid());
        return engine;
    }

    @Test
    void singleTargetCard_finishesGameAndAwardsEpolets_onNormalDefenseAndOnTake() {
        // 1. Normal defense (BITO): P1 plays last card 6♣, P2 beats with 7♣ but still holds K♦ -> P2 loses with epaulet!
        DurakGameEngine bitoEngine = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX)),
                List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.KING)),
                false,
                true
        );
        assertTrue(bitoEngine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(bitoEngine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.SEVEN), 0));

        assertEquals(DurakGamePhase.FINISHED, bitoEngine.getPhase());
        assertEquals(P2, bitoEngine.getLoserUuid());
        assertTrue(bitoEngine.isLastMatchEpoletsAwarded());
        assertEquals(1, bitoEngine.getLastMatchEpoletsLevel());
        assertEquals(1, bitoEngine.getOrCreateStats(P2).getEpoletLevel());
        assertTrue(bitoEngine.consumePersistenceDirty());

        DurakClientSnapshot bitoSnap = bitoEngine.buildSnapshotFor(P1);
        assertTrue(bitoSnap.lastMatchEpoletsAwarded());
        assertEquals(1, bitoSnap.lastMatchEpoletsLevel());
        assertEquals("gui.overdeck.status.loser_epolets", bitoSnap.statusKey());

        // 2. Defender takes: P1 plays last card 6♣, P2 takes -> P2 loses with epaulet!
        DurakGameEngine takeEngine = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX)),
                List.of(new Card(Suit.DIAMONDS, Rank.KING)),
                false,
                true
        );
        assertTrue(takeEngine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(takeEngine.declareTake(P2));

        assertEquals(DurakGamePhase.FINISHED, takeEngine.getPhase());
        assertEquals(P2, takeEngine.getLoserUuid());
        assertTrue(takeEngine.isLastMatchEpoletsAwarded());
        assertEquals(1, takeEngine.getLastMatchEpoletsLevel());
        assertEquals(1, takeEngine.getOrCreateStats(P2).getEpoletLevel());
        assertTrue(takeEngine.consumePersistenceDirty());
    }

    @Test
    void multipleTargetCards_finishesGameAndAwardsEpolets_onDefensePartialDefenseAndTake() {
        // 1. Pair of 6s, defender beats both but still has a card left -> FINISHED + epaulet
        DurakGameEngine defendedPair = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SIX)),
                List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.HEARTS, Rank.ACE)),
                false,
                true
        );
        assertTrue(defendedPair.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(defendedPair.playDefendCard(P2, new Card(Suit.CLUBS, Rank.SEVEN), 0));
        assertTrue(defendedPair.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.SIX)));
        assertTrue(defendedPair.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SEVEN), 1));

        assertEquals(DurakGamePhase.FINISHED, defendedPair.getPhase());
        assertEquals(P2, defendedPair.getLoserUuid());
        assertTrue(defendedPair.isLastMatchEpoletsAwarded());
        assertEquals(1, defendedPair.getLastMatchEpoletsLevel());
        assertEquals(2, defendedPair.getTableSlotsView().size());

        // 2. Partial defense + throw-in + take: P1 has three 6s, P2 beats first 6♣ with 7♣, then takes 6♦ & 6♥
        DurakGameEngine partialTake = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SIX), new Card(Suit.HEARTS, Rank.SIX)),
                List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.HEARTS, Rank.KING)),
                false,
                true
        );
        assertTrue(partialTake.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(partialTake.playDefendCard(P2, new Card(Suit.CLUBS, Rank.SEVEN), 0));
        assertTrue(partialTake.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.SIX)));
        assertTrue(partialTake.declareTake(P2));
        assertEquals(DurakGamePhase.TAKING_THROW_IN, partialTake.getPhase());
        assertTrue(partialTake.playAttackCard(P1, new Card(Suit.HEARTS, Rank.SIX)));

        assertEquals(DurakGamePhase.FINISHED, partialTake.getPhase());
        assertEquals(P2, partialTake.getLoserUuid());
        assertTrue(partialTake.isLastMatchEpoletsAwarded());
        assertEquals(1, partialTake.getLastMatchEpoletsLevel());
        assertEquals(3, partialTake.getTableSlotsView().size());
    }

    @Test
    void nonTargetOrMixedCards_finishesGameWithoutEpolets() {
        // 1. Last move is 7♣ when defender's target rank is SIX -> FINISHED without epolets
        DurakGameEngine wrongRank = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SEVEN)),
                List.of(new Card(Suit.DIAMONDS, Rank.KING)),
                false,
                true
        );
        assertTrue(wrongRank.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SEVEN)));
        assertTrue(wrongRank.declareTake(P2));

        assertEquals(DurakGamePhase.FINISHED, wrongRank.getPhase());
        assertEquals(P2, wrongRank.getLoserUuid());
        assertFalse(wrongRank.isLastMatchEpoletsAwarded());
        assertEquals(0, wrongRank.getOrCreateStats(P2).getEpoletLevel());

        // 2. Mixed bout (6♣ beaten by 7♣, then 7♦ thrown in and taken) -> FINISHED without epolets
        DurakGameEngine mixedBout = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.SEVEN)),
                List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.HEARTS, Rank.KING)),
                false,
                true
        );
        assertTrue(mixedBout.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(mixedBout.playDefendCard(P2, new Card(Suit.CLUBS, Rank.SEVEN), 0));
        assertTrue(mixedBout.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.SEVEN)));
        assertTrue(mixedBout.declareTake(P2));

        assertEquals(DurakGamePhase.FINISHED, mixedBout.getPhase());
        assertEquals(P2, mixedBout.getLoserUuid());
        assertFalse(mixedBout.isLastMatchEpoletsAwarded());
        assertEquals(0, mixedBout.getOrCreateStats(P2).getEpoletLevel());

        // 3. Epolets disabled -> FINISHED without epolets even with target rank
        DurakGameEngine disabled = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX)),
                List.of(new Card(Suit.DIAMONDS, Rank.KING)),
                false,
                false
        );
        assertTrue(disabled.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(disabled.declareTake(P2));

        assertEquals(DurakGamePhase.FINISHED, disabled.getPhase());
        assertEquals(P2, disabled.getLoserUuid());
        assertFalse(disabled.isLastMatchEpoletsAwarded());
        assertEquals(0, disabled.getOrCreateStats(P2).getEpoletLevel());
    }

    @Test
    void targetCards_doNotEndGameOrAwardEpolets_whenDeckNonEmptyOrMultipleOpponentsRemainOrAttackerLoses() {
        // 1. Deck is NOT empty -> game continues into DRAWING, no epolets
        DurakGameEngine nonEmptyDeck = new DurakGameEngine(new Random(21));
        nonEmptyDeck.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1)
        ));
        assertTrue(nonEmptyDeck.toggleBluff(P1));
        nonEmptyDeck.setLastLoserUuid(P2);
        assertTrue(nonEmptyDeck.startGameWithDeck(P1, standardDeck()));
        nonEmptyDeck.getMatchPlayersView().get(0).getHand().clear();
        nonEmptyDeck.getMatchPlayersView().get(0).getHand().add(new Card(Suit.CLUBS, Rank.SIX));
        nonEmptyDeck.getMatchPlayersView().get(1).getHand().clear();
        nonEmptyDeck.getMatchPlayersView().get(1).getHand().add(new Card(Suit.DIAMONDS, Rank.KING));

        assertTrue(nonEmptyDeck.getDeckCount() > 0);
        assertTrue(nonEmptyDeck.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(nonEmptyDeck.declareTake(P2));
        assertEquals(DurakGamePhase.DRAWING, nonEmptyDeck.getPhase());
        assertFalse(nonEmptyDeck.isLastMatchEpoletsAwarded());
        assertEquals(0, nonEmptyDeck.getOrCreateStats(P2).getEpoletLevel());

        // 2. Three active players: P1 plays last 6♣, P2 takes, P3 passes -> P1 exits, P2 & P3 remain active!
        DurakGameEngine threePlayers = new DurakGameEngine(new Random(22));
        threePlayers.syncSeatedPlayers(List.of(
                new SeatPlayerInfo(P1, "Alice", 0),
                new SeatPlayerInfo(P2, "Bob", 1),
                new SeatPlayerInfo(P3, "Carol", 2)
        ));
        assertTrue(threePlayers.toggleBluff(P1));
        threePlayers.setLastLoserUuid(P2);
        assertTrue(threePlayers.startGameWithDeck(P1, standardDeck()));
        threePlayers.getDeckFieldForTest().clear();

        threePlayers.getMatchPlayersView().get(0).getHand().clear();
        threePlayers.getMatchPlayersView().get(0).getHand().add(new Card(Suit.CLUBS, Rank.SIX));
        threePlayers.getMatchPlayersView().get(1).getHand().clear();
        threePlayers.getMatchPlayersView().get(1).getHand().add(new Card(Suit.DIAMONDS, Rank.KING));
        threePlayers.getMatchPlayersView().get(2).getHand().clear();
        threePlayers.getMatchPlayersView().get(2).getHand().add(new Card(Suit.HEARTS, Rank.ACE));

        assertTrue(threePlayers.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(threePlayers.declareTake(P2));
        if (threePlayers.getPhase() == DurakGamePhase.TAKING_THROW_IN) {
            assertTrue(threePlayers.declareBitoOrPass(P3));
        }
        assertNotEquals(DurakGamePhase.FINISHED, threePlayers.getPhase());
        assertTrue(threePlayers.getMatchPlayersView().get(0).isFinished());
        assertFalse(threePlayers.isLastMatchEpoletsAwarded());
        assertEquals(0, threePlayers.getOrCreateStats(P2).getEpoletLevel());

        // 3. Defender beats last 6♣ with their own last card -> DRAW, no epolets
        DurakGameEngine drawEngine = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX)),
                List.of(new Card(Suit.CLUBS, Rank.SEVEN)),
                false,
                true
        );
        assertTrue(drawEngine.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(drawEngine.playDefendCard(P2, new Card(Suit.CLUBS, Rank.SEVEN), 0));
        assertEquals(DurakGamePhase.FINISHED, drawEngine.getPhase());
        assertTrue(drawEngine.isDraw());
        assertNull(drawEngine.getLoserUuid());
        assertFalse(drawEngine.isLastMatchEpoletsAwarded());

        // 4. Defender wins (empties hand) while attacker (whose target rank is SIX) still holds a card -> attacker loses WITHOUT epolets
        DurakGameEngine attackerLoses = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX), new Card(Suit.DIAMONDS, Rank.KING)),
                List.of(new Card(Suit.CLUBS, Rank.ACE)),
                false,
                true
        );
        assertTrue(attackerLoses.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(attackerLoses.playDefendCard(P2, new Card(Suit.CLUBS, Rank.ACE), 0));
        assertEquals(DurakGamePhase.FINISHED, attackerLoses.getPhase());
        assertEquals(P1, attackerLoses.getLoserUuid());
        assertFalse(attackerLoses.isLastMatchEpoletsAwarded());
        assertEquals(0, attackerLoses.getOrCreateStats(P1).getEpoletLevel());
    }

    @Test
    void finalBluffCheck_preservesEpoletsOnDeferredFinish_andCancelsWhenBluffCaught() {
        // 1. Deferred finish on defended final epolet move -> enters FINAL_BLUFF_CHECK, awards epolets when accepted
        DurakGameEngine deferredBito = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX)),
                List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.KING)),
                true,
                true
        );
        assertTrue(deferredBito.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        assertTrue(deferredBito.playDefendCard(P2, new Card(Suit.CLUBS, Rank.SEVEN), 0));

        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, deferredBito.getPhase());
        assertFalse(deferredBito.isLastMatchEpoletsAwarded(), "Epolets must not be awarded before deferred finish completes");
        assertTrue(deferredBito.acceptFinalBluffCheck(P1));

        assertEquals(DurakGamePhase.FINISHED, deferredBito.getPhase());
        assertEquals(P2, deferredBito.getLoserUuid());
        assertTrue(deferredBito.isLastMatchEpoletsAwarded());
        assertEquals(1, deferredBito.getLastMatchEpoletsLevel());
        assertEquals(1, deferredBito.getOrCreateStats(P2).getEpoletLevel());

        // 2. Bluff caught during FINAL_BLUFF_CHECK on defense -> rolls back, cancels finish and epolets!
        DurakGameEngine caughtDefBluff = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SIX)),
                List.of(new Card(Suit.DIAMONDS, Rank.SEVEN), new Card(Suit.HEARTS, Rank.KING)),
                true,
                true
        );
        assertTrue(caughtDefBluff.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SIX)));
        // P2 bluffs defense with 7♦ (wrong suit, not trump)
        assertTrue(caughtDefBluff.playDefendCard(P2, new Card(Suit.DIAMONDS, Rank.SEVEN), 0));
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, caughtDefBluff.getPhase());

        assertTrue(caughtDefBluff.toggleMagnifier(P1, true));
        DurakGameEngine.MagnifierInspectResult defCaught = caughtDefBluff.inspectCardWithMagnifier(P1, 0, true);
        assertTrue(defCaught.caught());
        assertEquals(DurakGamePhase.DEFENDING, caughtDefBluff.getPhase());
        assertFalse(caughtDefBluff.isLastMatchEpoletsAwarded());
        assertEquals(0, caughtDefBluff.getOrCreateStats(P2).getEpoletLevel());
        assertEquals(2, caughtDefBluff.getMatchPlayersView().get(1).getHand().size());

        // 3. Bluff caught during FINAL_BLUFF_CHECK on throw-in -> rolls back, cancels finish and epolets!
        DurakGameEngine caughtThrowBluff = createTwoPlayerEndgame(
                List.of(new Card(Suit.CLUBS, Rank.SEVEN), new Card(Suit.DIAMONDS, Rank.SIX)),
                List.of(new Card(Suit.HEARTS, Rank.KING), new Card(Suit.HEARTS, Rank.ACE)),
                true,
                true
        );
        assertTrue(caughtThrowBluff.playAttackCard(P1, new Card(Suit.CLUBS, Rank.SEVEN)));
        assertTrue(caughtThrowBluff.declareTake(P2));
        assertEquals(DurakGamePhase.TAKING_THROW_IN, caughtThrowBluff.getPhase());
        // P1 illegally bluffs 6♦ on top of 7♣ as last card
        assertTrue(caughtThrowBluff.playAttackCard(P1, new Card(Suit.DIAMONDS, Rank.SIX)));
        assertEquals(DurakGamePhase.FINAL_BLUFF_CHECK, caughtThrowBluff.getPhase());

        assertTrue(caughtThrowBluff.toggleMagnifier(P2, true));
        DurakGameEngine.MagnifierInspectResult atkCaught = caughtThrowBluff.inspectCardWithMagnifier(P2, 1, false);
        assertTrue(atkCaught.caught());
        assertEquals(DurakGamePhase.TAKING_THROW_IN, caughtThrowBluff.getPhase());
        assertFalse(caughtThrowBluff.isLastMatchEpoletsAwarded());
        assertEquals(0, caughtThrowBluff.getOrCreateStats(P2).getEpoletLevel());
        assertEquals(1, caughtThrowBluff.getMatchPlayersView().get(0).getHand().size());
    }
}
