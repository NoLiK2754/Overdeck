package com.overdeck.games.durak.engine;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.team.TableTeamSession;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamRuleProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DurakTeam2v2Test {

    private static SeatPlayerInfo seat(UUID id, String name, int slot) {
        return new SeatPlayerInfo(id, name, slot);
    }

    private static DurakGameEngine create2v2Engine(UUID p0, UUID p1, UUID p2, UUID p3, boolean samePairAdjacent) {
        DurakGameEngine engine = new DurakGameEngine(new Random(42L));
        engine.setBluffEnabled(false);
        engine.syncSeatedPlayers(List.of(
                seat(p0, "A1", 0),
                seat(p1, "A2", 1),
                seat(p2, "B1", 2),
                seat(p3, "B2", 3)
        ));
        assertEquals(TeamRuleProfile.NONE, engine.getTeamRuleProfile());
        assertTrue(engine.handleAction(p0, DurakAction.simple(DurakAction.ActionType.TOGGLE_TEAM_MODE)));
        assertTrue(engine.isTeamMode2v2());
        assertEquals(TeamRuleProfile.TWO_VS_TWO, engine.getTeamRuleProfile());
        assertEquals(4, engine.getMinPlayers());
        assertEquals(4, engine.getMaxPlayers());

        TableTeamSession teamSession = new TableTeamSession();
        List<UUID> participants = List.of(p0, p1, p2, p3);
        teamSession.syncParticipants(participants, TeamRuleProfile.TWO_VS_TWO);
        if (samePairAdjacent) {
            teamSession.movePlayerToTeam(p0, 0, TeamRuleProfile.TWO_VS_TWO);
            teamSession.movePlayerToTeam(p1, 0, TeamRuleProfile.TWO_VS_TWO);
            teamSession.movePlayerToTeam(p2, 1, TeamRuleProfile.TWO_VS_TWO);
            teamSession.movePlayerToTeam(p3, 1, TeamRuleProfile.TWO_VS_TWO);
        } else {
            teamSession.movePlayerToTeam(p0, 0, TeamRuleProfile.TWO_VS_TWO);
            teamSession.movePlayerToTeam(p1, 1, TeamRuleProfile.TWO_VS_TWO);
            teamSession.movePlayerToTeam(p2, 0, TeamRuleProfile.TWO_VS_TWO);
            teamSession.movePlayerToTeam(p3, 1, TeamRuleProfile.TWO_VS_TWO);
        }
        TableTeamSnapshot teamSnap = teamSession.buildSnapshot(participants, TeamRuleProfile.TWO_VS_TWO);
        assertTrue(teamSnap.balanced());
        engine.applyLobbyTeams(teamSnap);
        return engine;
    }

    @Test
    void requiresExactlyFourPlayersAndInterleavesOppositeTeams() {
        UUID p0 = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();

        DurakGameEngine engine = new DurakGameEngine(new Random(7L));
        engine.syncSeatedPlayers(List.of(seat(p0, "P0", 0), seat(p1, "P1", 1)));
        assertTrue(engine.toggleTeamMode(p0));
        assertFalse(engine.startGame(p0), "2v2 must not start with only 2 players");

        engine.syncSeatedPlayers(List.of(seat(p0, "P0", 0), seat(p1, "P1", 1), seat(p2, "P2", 2)));
        assertFalse(engine.startGame(p0), "2v2 must not start with only 3 players");

        DurakGameEngine fourPlayer = create2v2Engine(p0, p1, p2, p3, true);
        assertTrue(fourPlayer.startGame(p0));
        List<DurakPlayerSeatState> players = fourPlayer.getMatchPlayersView();
        assertEquals(4, players.size());
        // Partners must be strictly opposite: 0 & 2 on Team 0, 1 & 3 on Team 1
        assertEquals(0, players.get(0).getTeamIndex());
        assertEquals(1, players.get(1).getTeamIndex());
        assertEquals(0, players.get(2).getTeamIndex());
        assertEquals(1, players.get(3).getTeamIndex());
        assertNotEquals(
                players.get(DurakMoveValidator.findPlayerIndex(players, fourPlayer.getMainAttackerUuid())).getTeamIndex(),
                players.get(DurakMoveValidator.findPlayerIndex(players, fourPlayer.getDefenderUuid())).getTeamIndex(),
                "Attacker and defender must be on opposing teams"
        );
    }

    @Test
    void tabooRuleBlocksPartnerThrowInBothWith4PlayersAndAfterOpponentExits() {
        UUID p0 = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();

        DurakGameEngine engine = create2v2Engine(p0, p1, p2, p3, true);
        assertTrue(engine.startGame(p0));
        // Clear first turn reveal timer so actions are immediately allowed
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 2; i++) {
            engine.tickEngine();
        }

        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        int atkIdx = DurakMoveValidator.findPlayerIndex(players, engine.getMainAttackerUuid());
        int defIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
        int atkPartnerIdx = (atkIdx + 2) % 4;
        int defPartnerIdx = (defIdx + 2) % 4;

        // Place matching rank cards into attacker, attacker's partner, and defender's partner
        Card lead = new Card(Suit.SPADES, Rank.SEVEN);
        Card partnerMatch = new Card(Suit.CLUBS, Rank.SEVEN);
        Card defPartnerMatch = new Card(Suit.DIAMONDS, Rank.SEVEN);

        players.get(atkIdx).getHand().clear();
        players.get(atkIdx).getHand().add(lead);
        players.get(atkIdx).getHand().add(new Card(Suit.SPADES, Rank.ACE));

        players.get(atkPartnerIdx).getHand().clear();
        players.get(atkPartnerIdx).getHand().add(partnerMatch);
        players.get(atkPartnerIdx).getHand().add(new Card(Suit.CLUBS, Rank.ACE));

        players.get(defPartnerIdx).getHand().clear();
        players.get(defPartnerIdx).getHand().add(defPartnerMatch);
        players.get(defPartnerIdx).getHand().add(new Card(Suit.DIAMONDS, Rank.ACE));

        players.get(defIdx).getHand().clear();
        players.get(defIdx).getHand().add(new Card(Suit.SPADES, Rank.KING));
        players.get(defIdx).getHand().add(new Card(Suit.CLUBS, Rank.KING));
        players.get(defIdx).getHand().add(new Card(Suit.DIAMONDS, Rank.KING));

        assertTrue(engine.playAttackCard(players.get(atkIdx).getUuid(), lead));
        assertTrue(engine.canPlayerThrowIn(atkPartnerIdx), "Attacker's teammate must be allowed to throw in");
        assertFalse(engine.canPlayerThrowIn(defPartnerIdx), "Defender's partner must NEVER be allowed to throw in");
        assertFalse(engine.playAttackCard(players.get(defPartnerIdx).getUuid(), defPartnerMatch));

        // Even if attacker's partner exits (3 active players remain), defender's partner STILL cannot throw in!
        players.get(atkPartnerIdx).setFinished(true);
        assertFalse(engine.canPlayerThrowIn(defPartnerIdx), "Taboo rule must hold even with 3 active players");
        assertFalse(engine.playAttackCard(players.get(defPartnerIdx).getUuid(), defPartnerMatch));

        // Restore attacker's partner and verify opponent teammate CAN throw in
        players.get(atkPartnerIdx).setFinished(false);
        assertTrue(engine.playAttackCard(players.get(atkPartnerIdx).getUuid(), partnerMatch));
    }

    @Test
    void perevodnoyTransferIn2v2NeverTargetsPartner() {
        UUID p0 = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();

        DurakGameEngine engine = create2v2Engine(p0, p1, p2, p3, true);
        assertTrue(engine.toggleMode(p0));
        assertEquals(DurakGameMode.PEREVODNOY, engine.getMode());
        assertTrue(engine.startGame(p0));
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 2; i++) {
            engine.tickEngine();
        }

        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        int atkIdx = DurakMoveValidator.findPlayerIndex(players, engine.getMainAttackerUuid());
        int defIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
        int atkPartnerIdx = (atkIdx + 2) % 4;
        int defPartnerIdx = (defIdx + 2) % 4;

        // Simulate attacker's partner already finished: only atkIdx (opposing team) remains against defIdx & defPartnerIdx
        players.get(atkPartnerIdx).setFinished(true);

        Card lead = new Card(Suit.SPADES, Rank.EIGHT);
        Card transfer = new Card(Suit.CLUBS, Rank.EIGHT);

        players.get(atkIdx).getHand().clear();
        players.get(atkIdx).getHand().add(lead);
        players.get(atkIdx).getHand().add(new Card(Suit.SPADES, Rank.NINE));
        players.get(atkIdx).getHand().add(new Card(Suit.SPADES, Rank.TEN));

        players.get(defIdx).getHand().clear();
        players.get(defIdx).getHand().add(transfer);
        players.get(defIdx).getHand().add(new Card(Suit.HEARTS, Rank.KING));

        assertTrue(engine.playAttackCard(players.get(atkIdx).getUuid(), lead));
        assertTrue(engine.canCardTransfer(defIdx, transfer));
        assertTrue(engine.playTransferCard(players.get(defIdx).getUuid(), transfer));

        // Transfer must go to atkIdx (opposing team), NEVER to defPartnerIdx (defender's partner)
        assertEquals(players.get(atkIdx).getUuid(), engine.getDefenderUuid());
        assertNotEquals(players.get(defPartnerIdx).getUuid(), engine.getDefenderUuid());
    }

    @Test
    void teamWinsOnlyWhenBothPartnersEmptyHandsAndSettlesTeamBetting() {
        UUID p0 = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();

        DurakGameEngine engine = create2v2Engine(p0, p1, p2, p3, true);
        assertEquals(BettingRuleProfile.PayoutMode.TEAM_SPLIT_50_50,
                engine.getBettingProfile(TableBettingConfig.DEFAULT).payoutMode());
        assertTrue(engine.startGame(p0));
        for (int i = 0; i < DurakGameEngine.FIRST_TURN_REVEAL_TICKS + 2; i++) {
            engine.tickEngine();
        }

        // Empty the deck so players can exit
        engine.getDeckFieldForTest().clear();

        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        int atkIdx = DurakMoveValidator.findPlayerIndex(players, engine.getMainAttackerUuid());
        int defIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
        int atkPartnerIdx = (atkIdx + 2) % 4;
        int defPartnerIdx = (defIdx + 2) % 4;
        int atkTeam = players.get(atkIdx).getTeamIndex();
        int defTeam = players.get(defIdx).getTeamIndex();

        Suit nonTrump = engine.getTrumpSuit() == Suit.SPADES ? Suit.CLUBS : Suit.SPADES;

        // First bout: attacker plays their last card, defender beats it -> attacker finishes,
        // but attacker's partner still has cards -> match MUST NOT end yet!
        Card atkLast = new Card(nonTrump, Rank.SIX);
        Card defBeat = new Card(nonTrump, Rank.ACE);

        players.get(atkIdx).getHand().clear();
        players.get(atkIdx).getHand().add(atkLast);

        players.get(atkPartnerIdx).getHand().clear();
        players.get(atkPartnerIdx).getHand().add(new Card(nonTrump, Rank.SEVEN));

        players.get(defIdx).getHand().clear();
        players.get(defIdx).getHand().add(defBeat);
        players.get(defIdx).getHand().add(new Card(nonTrump, Rank.KING));

        players.get(defPartnerIdx).getHand().clear();
        players.get(defPartnerIdx).getHand().add(new Card(nonTrump, Rank.QUEEN));

        assertTrue(engine.playAttackCard(players.get(atkIdx).getUuid(), atkLast));
        assertTrue(engine.playDefendCard(players.get(defIdx).getUuid(), defBeat, 0));
        // Attacker's partner passes -> Bito -> atkIdx finishes, but atkPartnerIdx still has 1 card!
        if (engine.getPhase() == DurakGamePhase.ATTACKING) {
            assertTrue(engine.declareBitoOrPass(players.get(atkPartnerIdx).getUuid()));
        }
        assertTrue(players.get(atkIdx).isFinished(), "First teammate should now be finished");
        assertNotEquals(DurakGamePhase.FINISHED, engine.getPhase(),
                "Match must continue until BOTH teammates empty their hands");

        // Next bout: defIdx attacks atkPartnerIdx (only remaining opponent!).
        // atkPartnerIdx beats the card with their last card (a trump Ace) -> BOTH teammates on atkTeam are finished -> atkTeam WINS!
        assertEquals(players.get(defIdx).getUuid(), engine.getMainAttackerUuid());
        assertEquals(players.get(atkPartnerIdx).getUuid(), engine.getDefenderUuid());

        Card defLead = new Card(nonTrump, Rank.KING);
        Card partnerTrumpAce = new Card(engine.getTrumpSuit(), Rank.ACE);
        players.get(atkPartnerIdx).getHand().clear();
        players.get(atkPartnerIdx).getHand().add(partnerTrumpAce);

        assertTrue(engine.playAttackCard(players.get(defIdx).getUuid(), defLead));
        assertTrue(engine.playDefendCard(players.get(atkPartnerIdx).getUuid(), partnerTrumpAce, 0));

        assertEquals(DurakGamePhase.FINISHED, engine.getPhase());
        assertFalse(engine.isDraw());
        assertEquals(atkTeam, engine.getWinningTeamIndex());
        assertEquals(defTeam, engine.getLosingTeamIndex());

        // Both winning teammates get +1 win, both losing teammates get +1 loss
        assertEquals(1, engine.getOrCreateStats(players.get(atkIdx).getUuid()).getWins());
        assertEquals(1, engine.getOrCreateStats(players.get(atkPartnerIdx).getUuid()).getWins());
        assertEquals(1, engine.getOrCreateStats(players.get(defIdx).getUuid()).getLosses());
        assertEquals(1, engine.getOrCreateStats(players.get(defPartnerIdx).getUuid()).getLosses());

        TableMatchOutcome outcome = engine.getMatchOutcome().orElseThrow();
        assertFalse(outcome.draw());
        assertEquals(2, outcome.winnerUuids().size());
        assertEquals(2, outcome.loserUuids().size());
        assertTrue(outcome.winnerUuids().contains(players.get(atkIdx).getUuid()));
        assertTrue(outcome.winnerUuids().contains(players.get(atkPartnerIdx).getUuid()));
        assertTrue(outcome.loserUuids().contains(players.get(defIdx).getUuid()));
        assertTrue(outcome.loserUuids().contains(players.get(defPartnerIdx).getUuid()));
    }
}
