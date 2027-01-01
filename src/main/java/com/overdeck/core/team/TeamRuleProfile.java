package com.overdeck.core.team;

/**
 * Pure Java descriptor declaring whether a game supports teams, how many teams exist (2-3),
 * and how many players are required per team to start a balanced match.
 */
public record TeamRuleProfile(
        boolean enabled,
        int teamCount,
        int playersPerTeam
) {
    public static final TeamRuleProfile NONE = new TeamRuleProfile(false, 0, 0);
    public static final TeamRuleProfile TWO_VS_TWO = new TeamRuleProfile(true, 2, 2);
    public static final TeamRuleProfile THREE_VS_THREE = new TeamRuleProfile(true, 2, 3);
    public static final TeamRuleProfile TWO_VS_TWO_VS_TWO = new TeamRuleProfile(true, 3, 2);

    public TeamRuleProfile {
        if (!enabled) {
            teamCount = 0;
            playersPerTeam = 0;
        } else {
            teamCount = Math.max(2, Math.min(3, teamCount));
            playersPerTeam = Math.max(1, Math.min(3, playersPerTeam));
        }
    }

    public int totalRequiredPlayers() {
        return enabled ? teamCount * playersPerTeam : 0;
    }
}
