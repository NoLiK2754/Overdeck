package com.overdeck.core.team;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable snapshot of a table's team configuration and player-to-team assignments,
 * synchronized from server to clients and passed to team-enabled game engines on match start.
 */
public record TableTeamSnapshot(
        TeamRuleProfile profile,
        List<TeamDefinition> teams,
        Map<UUID, Integer> teamByPlayer,
        boolean balanced
) {
    public static final TableTeamSnapshot EMPTY = new TableTeamSnapshot(
            TeamRuleProfile.NONE,
            List.of(),
            Map.of(),
            true
    );

    public TableTeamSnapshot {
        profile = profile == null ? TeamRuleProfile.NONE : profile;
        teams = teams == null ? List.of() : List.copyOf(teams);
        teamByPlayer = teamByPlayer == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(teamByPlayer));
    }

    public boolean isEnabled() {
        return profile.enabled();
    }

    public int teamOf(UUID playerUuid) {
        return playerUuid == null ? 0 : teamByPlayer.getOrDefault(playerUuid, 0);
    }

    public TeamDefinition teamDef(int teamIndex) {
        if (teamIndex >= 0 && teamIndex < teams.size()) {
            return teams.get(teamIndex);
        }
        return new TeamDefinition(Math.max(0, teamIndex), "", Math.max(0, teamIndex));
    }
}
