package com.overdeck.core;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.ChipDenomination;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableBettingSession;
import com.overdeck.core.betting.TableBettingSettlement;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.lobby.BotIdentityRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BettingSystemTest {

    private static final UUID HUMAN_1 = UUID.fromString("00000000-0000-0000-0000-000000000101");
    private static final UUID HUMAN_2 = UUID.fromString("00000000-0000-0000-0000-000000000102");
    private static final UUID HUMAN_3 = UUID.fromString("00000000-0000-0000-0000-000000000103");
    private static final UUID HUMAN_4 = UUID.fromString("00000000-0000-0000-0000-000000000104");
    private static final UUID BOT_1 = BotIdentityRegistry.getBotInfo(0).uuid();
    private static final UUID BOT_2 = BotIdentityRegistry.getBotInfo(1).uuid();

    @Test
    void chipDecomposition_greedyAndCasinoStackSumExactly() {
        int[] samples = {0, 1, 4, 5, 10, 24, 25, 37, 99, 100, 250, 500, 777, 1000, 1348, 2500};
        for (int amount : samples) {
            Map<ChipDenomination, Integer> greedy = ChipDenomination.decomposeGreedy(amount);
            assertEquals(amount, ChipDenomination.sum(greedy), "Greedy sum mismatch for " + amount);

            Map<ChipDenomination, Integer> casino = ChipDenomination.decomposeCasinoStack(amount);
            assertEquals(amount, ChipDenomination.sum(casino), "Casino stack sum mismatch for " + amount);
        }

        // Starting bank of 1000 displays all 5 denominations for rich 3D stacks
        Map<ChipDenomination, Integer> startStack = ChipDenomination.decomposeCasinoStack(1000);
        assertEquals(5, startStack.size(), "1000 starting bank should show all 5 denominations");
        assertTrue(startStack.get(ChipDenomination.GOLD_500) >= 1);
        assertTrue(startStack.get(ChipDenomination.BLUE_100) >= 1);
        assertTrue(startStack.get(ChipDenomination.GREEN_25) >= 1);
        assertTrue(startStack.get(ChipDenomination.RED_5) >= 1);
        assertTrue(startStack.get(ChipDenomination.WHITE_1) >= 1);
    }

    @Test
    void lobbyReadyAndStrictReserve_botsShareSameStartingBank() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, BOT_1);
        BettingRuleProfile durakEpolets = BettingRuleProfile.loserPaysWinners(2);

        session.syncParticipants(seats);
        assertEquals(1000, session.getBalance(HUMAN_1));
        assertEquals(1000, session.getBalance(BOT_1));
        assertEquals(50, session.requiredMinimum(durakEpolets));

        // Bot is auto-ready when meeting strict minimum; human must confirm
        assertTrue(session.isReady(BOT_1, durakEpolets));
        assertFalse(session.isReady(HUMAN_1, durakEpolets));
        assertFalse(session.canStartMatch(seats, durakEpolets));

        assertTrue(session.toggleReady(HUMAN_1, durakEpolets));
        assertTrue(session.canStartMatch(seats, durakEpolets));

        // Changing settings resets human ready state
        assertTrue(session.updateConfig(session.getConfig().withAnte(50)));
        assertFalse(session.isReady(HUMAN_1, durakEpolets));
        assertFalse(session.canStartMatch(seats, durakEpolets));

        // Strict reserve blocks a bankrupt bot or human
        session.setBalance(BOT_1, 75); // less than 2 * 50 = 100
        assertTrue(session.toggleReady(HUMAN_1, durakEpolets));
        assertFalse(session.isReady(BOT_1, durakEpolets));
        assertTrue(session.hasBankruptParticipant(seats, durakEpolets));
        assertFalse(session.canStartMatch(seats, durakEpolets));

        // Refill bankrupt restores only the bankrupt participant
        assertTrue(session.refillBankrupt(seats, durakEpolets));
        assertEquals(1000, session.getBalance(BOT_1));
        assertTrue(session.toggleReady(HUMAN_1, durakEpolets));
        assertTrue(session.canStartMatch(seats, durakEpolets));
    }

    @Test
    void durak3Players_loserPaysWinnersSplitAndEpolets2x() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, HUMAN_2, BOT_1);
        BettingRuleProfile profile = BettingRuleProfile.loserPaysWinners(2);

        session.syncParticipants(seats);
        session.toggleReady(HUMAN_1, profile);
        session.toggleReady(HUMAN_2, profile);
        assertTrue(session.startMatch(seats, profile));
        assertEquals(75, session.getCurrentPot());

        // BOT_1 is Durak with epolets (x2 -> pays extra 25, total loser stake = 50, split 25/25 to HUMAN_1 & HUMAN_2)
        TableBettingSettlement res = session.settleMatch(
                TableMatchOutcome.loserPaysWinners(BOT_1, List.of(HUMAN_1, HUMAN_2), 2, "gui.overdeck.bet.mult.epolets"),
                profile
        );

        assertNotNull(res);
        assertEquals(100, res.totalPot());
        assertEquals(2, res.appliedMultiplier());
        assertEquals(1025, session.getBalance(HUMAN_1));
        assertEquals(1025, session.getBalance(HUMAN_2));
        assertEquals(950, session.getBalance(BOT_1));
        assertEquals(25, res.netDeltaFor(HUMAN_1));
        assertEquals(25, res.netDeltaFor(HUMAN_2));
        assertEquals(-50, res.netDeltaFor(BOT_1));
    }

    @Test
    void queenOfSpadesClassic3Players_oddRemainderGoesToFirstEscaped() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, HUMAN_2, HUMAN_3);
        BettingRuleProfile profile = BettingRuleProfile.loserPaysWinners(1);

        session.syncParticipants(seats);
        session.toggleReady(HUMAN_1, profile);
        session.toggleReady(HUMAN_2, profile);
        session.toggleReady(HUMAN_3, profile);
        assertTrue(session.startMatch(seats, profile));

        // 25 split across 2 winners -> 13 to first escaped, 12 to second
        TableBettingSettlement res = session.settleMatch(
                TableMatchOutcome.loserPaysWinners(HUMAN_3, List.of(HUMAN_1, HUMAN_2), 1, ""),
                profile
        );
        assertEquals(1013, session.getBalance(HUMAN_1));
        assertEquals(1012, session.getBalance(HUMAN_2));
        assertEquals(975, session.getBalance(HUMAN_3));
        assertEquals(3000, session.getBalance(HUMAN_1) + session.getBalance(HUMAN_2) + session.getBalance(HUMAN_3));
    }

    @Test
    void devyatkaPassPenaltiesAndUntilLast7030() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, HUMAN_2, BOT_1);
        BettingRuleProfile profile = BettingRuleProfile.ranked7030(2, true);

        session.syncParticipants(seats);
        session.toggleReady(HUMAN_1, profile);
        session.toggleReady(HUMAN_2, profile);
        assertTrue(session.startMatch(seats, profile));
        assertEquals(75, session.getCurrentPot());

        // Dynamic pass penalties (5 chips each)
        int penalty = session.getConfig().dynamicPenaltyAmount();
        assertEquals(5, penalty);
        assertEquals(5, session.applyDynamicPenalty(BOT_1, penalty));
        assertEquals(5, session.applyDynamicPenalty(HUMAN_2, penalty));
        assertEquals(5, session.applyDynamicPenalty(BOT_1, penalty));
        assertEquals(90, session.getCurrentPot());

        // Until-last 70/30: 30% of 90 = 27 to 2nd, 63 to 1st
        TableBettingSettlement res = session.settleMatch(
                TableMatchOutcome.ranked(List.of(HUMAN_1, HUMAN_2, BOT_1)),
                profile
        );
        assertEquals(63, res.payoutFor(HUMAN_1));
        assertEquals(27, res.payoutFor(HUMAN_2));
        assertEquals(0, res.payoutFor(BOT_1));
        assertEquals(1038, session.getBalance(HUMAN_1)); // 1000 - 25 + 63
        assertEquals(997, session.getBalance(HUMAN_2));  // 1000 - 25 - 5 + 27
        assertEquals(965, session.getBalance(BOT_1));    // 1000 - 25 - 10
        assertEquals(3000, session.getBalance(HUMAN_1) + session.getBalance(HUMAN_2) + session.getBalance(BOT_1));
    }

    @Test
    void devyatkaAllInProtection_neverGoesNegative() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, BOT_1);
        BettingRuleProfile profile = BettingRuleProfile.winnerTakesAll(2, true);

        session.syncParticipants(seats);
        session.setBalance(HUMAN_1, 50); // exactly 2x ante
        session.toggleReady(HUMAN_1, profile);
        assertTrue(session.startMatch(seats, profile));
        assertEquals(25, session.getBalance(HUMAN_1));

        // 6 passes of 5 chips -> first 5 deduct 25, 6th deducts 0 (all-in)
        for (int i = 0; i < 5; i++) {
            assertEquals(5, session.applyDynamicPenalty(HUMAN_1, 5));
        }
        assertEquals(0, session.getBalance(HUMAN_1));
        assertEquals(0, session.applyDynamicPenalty(HUMAN_1, 5));
        assertEquals(0, session.getBalance(HUMAN_1));
    }

    @Test
    void chestTieSplitsPotEqually() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, HUMAN_2, BOT_1, BOT_2);
        BettingRuleProfile profile = BettingRuleProfile.winnerTakesAll(1, false);

        session.syncParticipants(seats);
        session.toggleReady(HUMAN_1, profile);
        session.toggleReady(HUMAN_2, profile);
        assertTrue(session.startMatch(seats, profile));
        assertEquals(100, session.getCurrentPot());

        TableBettingSettlement res = session.settleMatch(
                TableMatchOutcome.winnerTakesAll(List.of(HUMAN_1, BOT_1)),
                profile
        );
        assertEquals(50, res.payoutFor(HUMAN_1));
        assertEquals(50, res.payoutFor(BOT_1));
        assertEquals(1025, session.getBalance(HUMAN_1));
        assertEquals(1025, session.getBalance(BOT_1));
        assertEquals(975, session.getBalance(HUMAN_2));
        assertEquals(975, session.getBalance(BOT_2));
    }

    @Test
    void kozel2v2_eggsAndShutout4xMultiplier() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, HUMAN_2, HUMAN_3, HUMAN_4);
        BettingRuleProfile profile = BettingRuleProfile.teamSplit5050(4);

        session.syncParticipants(seats);
        for (UUID u : seats) {
            session.toggleReady(u, profile);
        }
        assertTrue(session.startMatch(seats, profile));
        assertEquals(100, session.getCurrentPot());

        // Team 0 (HUMAN_1 + HUMAN_3) wins with eggs + shutout (x4):
        // Each loser pays extra 3 * 25 = 75 -> total pot = 100 + 150 = 250 -> 125 each to winners (net +100 each)
        TableBettingSettlement res = session.settleMatch(
                TableMatchOutcome.teamWin(
                        List.of(HUMAN_1, HUMAN_3),
                        List.of(HUMAN_2, HUMAN_4),
                        4,
                        "gui.overdeck.bet.mult.eggs_shutout"
                ),
                profile
        );
        assertEquals(250, res.totalPot());
        assertEquals(1100, session.getBalance(HUMAN_1));
        assertEquals(1100, session.getBalance(HUMAN_3));
        assertEquals(900, session.getBalance(HUMAN_2));
        assertEquals(900, session.getBalance(HUMAN_4));
    }

    @Test
    void drawAndCancelRefundExactContributions() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, BOT_1);
        BettingRuleProfile profile = BettingRuleProfile.loserPaysWinners(2);

        session.syncParticipants(seats);
        session.toggleReady(HUMAN_1, profile);
        assertTrue(session.startMatch(seats, profile));
        session.applyDynamicPenalty(HUMAN_1, 5);
        assertEquals(970, session.getBalance(HUMAN_1));

        // Draw refunds exact contributions
        TableBettingSettlement drawRes = session.settleMatch(TableMatchOutcome.drawOutcome(), profile);
        assertTrue(drawRes.draw());
        assertEquals(1000, session.getBalance(HUMAN_1));
        assertEquals(1000, session.getBalance(BOT_1));

        // Abort/cancel also refunds exact contributions
        session.toggleReady(HUMAN_1, profile);
        assertTrue(session.startMatch(seats, profile));
        assertEquals(975, session.getBalance(HUMAN_1));
        session.cancelMatchAndRefund();
        assertFalse(session.isMatchActive());
        assertEquals(1000, session.getBalance(HUMAN_1));
        assertEquals(1000, session.getBalance(BOT_1));
    }

    @Test
    void autoContinueAndParticipantTransferAndSnapshot() {
        TableBettingSession session = new TableBettingSession();
        session.updateConfig(TableBettingConfig.DEFAULT.withEnabled(true).withAnte(25));
        List<UUID> seats = List.of(HUMAN_1, BOT_1);
        BettingRuleProfile profile = BettingRuleProfile.loserPaysWinners(2);

        session.syncParticipants(seats);
        assertTrue(session.startAutoContinueMatch(seats, profile));
        assertTrue(session.isMatchActive());
        assertEquals(50, session.getCurrentPot());

        // Transfer BOT_1 seat to HUMAN_2 mid-match
        session.transferParticipant(BOT_1, HUMAN_2);
        var snap = session.buildSnapshot(List.of(HUMAN_1, HUMAN_2), profile);
        assertEquals(975, snap.balanceFor(HUMAN_2));
        assertEquals(25, snap.contributionFor(HUMAN_2));

        // Settle with HUMAN_2 winning
        TableBettingSettlement res = session.settleMatch(
                TableMatchOutcome.loserPaysWinners(HUMAN_1, List.of(HUMAN_2), 1, ""),
                profile
        );
        assertEquals(1025, session.getBalance(HUMAN_2));
        assertEquals(975, session.getBalance(HUMAN_1));
        assertEquals(25, res.netDeltaFor(HUMAN_2));

        // Bankrupt participant blocks auto-continue
        session.setBalance(HUMAN_1, 20); // < 50 strict minimum
        assertFalse(session.startAutoContinueMatch(List.of(HUMAN_1, HUMAN_2), profile));
        assertFalse(session.isMatchActive());
    }
}
