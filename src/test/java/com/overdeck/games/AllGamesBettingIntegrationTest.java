package com.overdeck.games;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableBettingSession;
import com.overdeck.core.betting.TableBettingSettlement;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.games.chest.engine.ChestAction;
import com.overdeck.games.chest.engine.ChestGameEngine;
import com.overdeck.games.devyatka.engine.DevyatkaAction;
import com.overdeck.games.devyatka.engine.DevyatkaEndMode;
import com.overdeck.games.devyatka.engine.DevyatkaGameEngine;
import com.overdeck.games.durak.engine.DurakAction;
import com.overdeck.games.durak.engine.DurakGameEngine;
import com.overdeck.games.kozel.engine.KozelAction;
import com.overdeck.games.kozel.engine.KozelGameEngine;
import com.overdeck.games.queenofspades.engine.QosAction;
import com.overdeck.games.queenofspades.engine.QosGameEngine;
import com.overdeck.games.queenofspades.engine.QosGameMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AllGamesBettingIntegrationTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000201");

    @Test
    void allFiveEngines_exposeCorrectProfilesAndStartActions() {
        TableBettingConfig cfgOffMiss = TableBettingConfig.DEFAULT.withEnabled(true).withChestMissPenaltyEnabled(false);
        TableBettingConfig cfgOnMiss = cfgOffMiss.withChestMissPenaltyEnabled(true);

        // 1. Durak
        DurakGameEngine durak = new DurakGameEngine(new Random(1));
        assertEquals(BettingRuleProfile.PayoutMode.LOSER_PAYS_WINNERS, durak.getBettingProfile(cfgOffMiss).payoutMode());
        assertEquals(2, durak.getBettingProfile(cfgOffMiss).strictReserveMultiplier());
        durak.setEpoletsEnabled(false);
        assertEquals(1, durak.getBettingProfile(cfgOffMiss).strictReserveMultiplier());
        assertTrue(durak.isStartMatchAction(new DurakAction(DurakAction.ActionType.START_GAME, -1, -1)));

        // 2. Queen of Spades
        QosGameEngine qos = new QosGameEngine(new Random(2));
        assertEquals(BettingRuleProfile.PayoutMode.LOSER_PAYS_WINNERS, qos.getBettingProfile(cfgOffMiss).payoutMode());
        qos.setGameMode(QosGameMode.REVERSE);
        assertEquals(BettingRuleProfile.PayoutMode.WINNER_TAKES_ALL, qos.getBettingProfile(cfgOffMiss).payoutMode());
        assertTrue(qos.isStartMatchAction(QosAction.simple(QosAction.ActionType.START_GAME)));

        // 3. Devyatka
        DevyatkaGameEngine devyatka = new DevyatkaGameEngine(new Random(3));
        assertEquals(BettingRuleProfile.PayoutMode.WINNER_TAKES_ALL, devyatka.getBettingProfile(cfgOffMiss).payoutMode());
        assertTrue(devyatka.getBettingProfile(cfgOffMiss).supportsDynamicPenalty());
        devyatka.setEndMode(DevyatkaEndMode.UNTIL_LAST);
        assertEquals(BettingRuleProfile.PayoutMode.RANKED_70_30, devyatka.getBettingProfile(cfgOffMiss).payoutMode());
        assertTrue(devyatka.isStartMatchAction(DevyatkaAction.simple(DevyatkaAction.ActionType.START_GAME)));

        // 4. Chest (separate toggleable miss penalty option)
        ChestGameEngine chest = new ChestGameEngine(new Random(4));
        assertEquals(1, chest.getBettingProfile(cfgOffMiss).strictReserveMultiplier());
        assertFalse(chest.getBettingProfile(cfgOffMiss).supportsDynamicPenalty());
        assertEquals(2, chest.getBettingProfile(cfgOnMiss).strictReserveMultiplier());
        assertTrue(chest.getBettingProfile(cfgOnMiss).supportsDynamicPenalty());
        assertTrue(chest.isStartMatchAction(ChestAction.simple(ChestAction.ActionType.START_GAME)));

        // 5. Kozel
        KozelGameEngine kozel = new KozelGameEngine(new Random(5));
        assertEquals(BettingRuleProfile.PayoutMode.TEAM_SPLIT_50_50, kozel.getBettingProfile(cfgOffMiss).payoutMode());
        assertEquals(4, kozel.getBettingProfile(cfgOffMiss).strictReserveMultiplier());
        assertTrue(kozel.isStartMatchAction(KozelAction.simple(KozelAction.ActionType.START_GAME)));
    }

    @Test
    void devyatkaFullBotMatch_producesPassPenaltiesAndConservesTotalChips() {
        DevyatkaGameEngine engine = new DevyatkaGameEngine(new Random(42));
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Tester", 0)));
        engine.setLobbyBotCount(2);
        engine.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Tester", 0)));

        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> participants = engine.getBettingParticipantUuids();
        assertEquals(3, participants.size());

        BettingRuleProfile profile = engine.getBettingProfile(session.getConfig());
        session.syncParticipants(participants);
        assertTrue(session.toggleReady(P1, profile));
        assertTrue(session.startMatch(participants, profile));

        // Start match and simulate to completion (bots + simple moves for P1)
        assertTrue(engine.handleAction(P1, DevyatkaAction.simple(DevyatkaAction.ActionType.START_GAME)));
        int guard = 0;
        while (!engine.isFinished() && guard++ < 5000) {
            engine.tickEngine();
            if (engine.hasPendingBotMove()) {
                engine.tickBotStep();
            } else {
                if (engine.getActivePlayerIndex() == 0 && engine.getMatchPlayersView().size() > 0) {
                    var legal = engine.getBoard().getLegalCards(
                            engine.getMatchPlayersView().get(0).getHand());
                    if (!legal.isEmpty()) {
                        engine.handleAction(P1, new DevyatkaAction(DevyatkaAction.ActionType.PLAY_CARD, legal.get(0).getId()));
                    } else {
                        engine.handleAction(P1, DevyatkaAction.simple(DevyatkaAction.ActionType.PASS));
                    }
                }
            }
            for (UUID actor : engine.drainPendingBettingPenaltyActors()) {
                session.applyDynamicPenalty(actor, session.getConfig().dynamicPenaltyAmount());
            }
        }

        assertTrue(engine.isFinished(), "Devyatka match should finish");
        Optional<TableMatchOutcome> outcome = engine.getMatchOutcome();
        assertTrue(outcome.isPresent());

        TableBettingSettlement settlement = session.settleMatch(outcome.get(), profile);
        assertNotNull(settlement);
        int sumAfter = participants.stream().mapToInt(session::getBalance).sum();
        assertEquals(3000, sumAfter, "Total chips across all 3 participants must be conserved");
    }

    @Test
    void kozelLobbyTeams_customNameColorAndClickSwapSorting() {
        KozelGameEngine kozel = new KozelGameEngine(new Random(7));
        kozel.syncSeatedPlayers(List.of(new SeatPlayerInfo(P1, "Tester", 0)));

        // Custom names (trimmed & clamped to 18 chars)
        assertTrue(kozel.handleAction(P1, KozelAction.withText(KozelAction.ActionType.SET_TEAM_NAME, 0, "  Огненные  ")));
        assertEquals("Огненные", kozel.getTeam0Name());
        assertTrue(kozel.handleAction(P1, KozelAction.withText(KozelAction.ActionType.SET_TEAM_NAME, 1, "12345678901234567890EXTRA")));
        assertEquals(18, kozel.getTeam1Name().length());

        // Color cycling skips the other team's current color
        assertEquals(0, kozel.getTeam0ColorIndex());
        assertEquals(1, kozel.getTeam1ColorIndex());
        assertTrue(kozel.handleAction(P1, KozelAction.withValue(KozelAction.ActionType.CYCLE_TEAM_COLOR, 0)));
        assertEquals(2, kozel.getTeam0ColorIndex(), "Team 0 should skip Team 1's color index 1");

        // 1-click seat swap: default pairing 0 has seat 1 on Team 1; clicking seat 1 moves it to Team 0 (pairing 1)
        assertEquals(1, kozel.teamIndexForSeat(1));
        assertTrue(kozel.handleAction(P1, KozelAction.withValue(KozelAction.ActionType.SWAP_SEAT_TEAM, 1)));
        assertEquals(0, kozel.teamIndexForSeat(1));
        assertEquals(1, kozel.getLobbyTeamPairing());
    }
}
