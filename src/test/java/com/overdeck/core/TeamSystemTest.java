package com.overdeck.core;

import com.overdeck.core.team.TableTeamSession;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamColorPalette;
import com.overdeck.core.team.TeamRuleProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TeamSystemTest {

    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-000000000301");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-000000000302");
    private static final UUID P3 = UUID.fromString("00000000-0000-0000-0000-000000000303");
    private static final UUID P4 = UUID.fromString("00000000-0000-0000-0000-000000000304");
    private static final UUID P5 = UUID.fromString("00000000-0000-0000-0000-000000000305");
    private static final UUID P6 = UUID.fromString("00000000-0000-0000-0000-000000000306");

    @Test
    void twoVsTwo_freeMoveUnbalancesAndAutoBalanceRestoresStrict2v2() {
        TableTeamSession session = new TableTeamSession();
        List<UUID> seats = List.of(P1, P2, P3, P4);
        TeamRuleProfile profile = TeamRuleProfile.TWO_VS_TWO;

        session.syncParticipants(seats, profile);
        assertTrue(session.isBalanced(seats, profile));

        // Move everyone to team 0 -> 4 vs 0 (unbalanced, blocks start)
        for (UUID u : seats) {
            session.movePlayerToTeam(u, 0, profile);
        }
        assertFalse(session.isBalanced(seats, profile));

        // Auto-balance restores strict 2v2
        assertTrue(session.autoBalance(seats, profile));
        assertTrue(session.isBalanced(seats, profile));
    }

    @Test
    void threeTeams2v2v2_shuffleAndColorSwapKeepDistinctColors() {
        TableTeamSession session = new TableTeamSession();
        List<UUID> seats = List.of(P1, P2, P3, P4, P5, P6);
        TeamRuleProfile profile = TeamRuleProfile.TWO_VS_TWO_VS_TWO;

        session.syncParticipants(seats, profile);
        assertTrue(session.isBalanced(seats, profile));

        // Shuffle preserves strict 2v2v2 balance
        assertTrue(session.shuffleTeams(seats, profile, new Random(123)));
        assertTrue(session.isBalanced(seats, profile));

        // Setting Team 0 to Team 1's color swaps their colors so they stay distinct
        assertEquals(0, session.getTeamColorIndex(0));
        assertEquals(1, session.getTeamColorIndex(1));
        assertTrue(session.setTeamColor(0, 1, profile));
        assertEquals(1, session.getTeamColorIndex(0));
        assertEquals(0, session.getTeamColorIndex(1));

        // Custom name sanitization
        assertTrue(session.setTeamName(2, "  Драконы  ", profile));
        TableTeamSnapshot snap = session.buildSnapshot(seats, profile);
        assertEquals(3, snap.teams().size());
        assertEquals("Драконы", snap.teamDef(2).customName());
        assertEquals(TeamColorPalette.SAPPHIRE, TeamColorPalette.byIndex(snap.teamDef(0).colorIndex()));
    }
}
