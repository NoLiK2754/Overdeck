package com.overdeck.core.team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure Java, game-agnostic team session manager hosted by {@code TableBlockEntity}.
 * Supports 2-3 teams with custom names, distinct 8-color palette selection, free player
 * placement (drag/drop or arrows), random shuffle, auto-balance, and strict balance validation.
 */
public final class TableTeamSession {
    private static final int MAX_TEAMS = 3;

    private final String[] customNames = new String[]{"", "", ""};
    private final int[] colorIndices = new int[]{0, 1, 2};
    private final Map<UUID, Integer> teamByPlayer = new LinkedHashMap<>();

    public String getTeamName(int teamIndex) {
        if (teamIndex < 0 || teamIndex >= MAX_TEAMS) return "";
        return customNames[teamIndex];
    }

    public int getTeamColorIndex(int teamIndex) {
        if (teamIndex < 0 || teamIndex >= MAX_TEAMS) return 0;
        return colorIndices[teamIndex];
    }

    public int getTeamOf(UUID participantUuid) {
        return participantUuid == null ? 0 : teamByPlayer.getOrDefault(participantUuid, 0);
    }

    /**
     * Synchronizes currently seated participants (humans + bots) with the active {@link TeamRuleProfile}.
     * Keeps existing assignments where valid, prunes departed participants, and assigns newcomers
     * to the team with the fewest players (breaking ties by team index).
     */
    public void syncParticipants(List<UUID> participants, TeamRuleProfile profile) {
        if (profile == null || !profile.enabled() || participants == null) {
            return;
        }
        int teamCount = profile.teamCount();
        Set<UUID> seated = new HashSet<>(participants);
        teamByPlayer.keySet().retainAll(seated);

        // Clamp any out-of-range team index (e.g. switching from 3-team game to 2-team game)
        for (Map.Entry<UUID, Integer> e : teamByPlayer.entrySet()) {
            if (e.getValue() < 0 || e.getValue() >= teamCount) {
                e.setValue(e.getValue() % teamCount);
            }
        }

        // Assign newcomers to the least populated team
        for (UUID uid : participants) {
            if (uid != null && !teamByPlayer.containsKey(uid)) {
                int leastTeam = findLeastPopulatedTeam(participants, teamCount);
                teamByPlayer.put(uid, leastTeam);
            }
        }
    }

    /**
     * Freely moves a participant to {@code targetTeamIndex} (even if temporarily unbalanced;
     * start check enforces strict balance and Auto-Balance can fix it in 1 click).
     */
    public boolean movePlayerToTeam(UUID participantUuid, int targetTeamIndex, TeamRuleProfile profile) {
        if (profile == null || !profile.enabled() || participantUuid == null) {
            return false;
        }
        if (targetTeamIndex < 0 || targetTeamIndex >= profile.teamCount()) {
            return false;
        }
        Integer prev = teamByPlayer.get(participantUuid);
        if (prev != null && prev == targetTeamIndex) {
            return false;
        }
        teamByPlayer.put(participantUuid, targetTeamIndex);
        return true;
    }

    public boolean setTeamName(int teamIndex, String rawName, TeamRuleProfile profile) {
        if (profile == null || !profile.enabled() || teamIndex < 0 || teamIndex >= profile.teamCount()) {
            return false;
        }
        String sanitized = TeamDefinition.sanitizeName(rawName);
        if (sanitized.equals(customNames[teamIndex])) {
            return false;
        }
        customNames[teamIndex] = sanitized;
        return true;
    }

    /**
     * Sets a team's palette color directly. If another active team already uses {@code colorIndex},
     * swaps the two teams' colors so teams remain visually distinct.
     */
    public boolean setTeamColor(int teamIndex, int colorIndex, TeamRuleProfile profile) {
        if (profile == null || !profile.enabled() || teamIndex < 0 || teamIndex >= profile.teamCount()) {
            return false;
        }
        int normalized = Math.floorMod(colorIndex, TeamColorPalette.count());
        if (colorIndices[teamIndex] == normalized) {
            return false;
        }
        int previous = colorIndices[teamIndex];
        for (int i = 0; i < profile.teamCount(); i++) {
            if (i != teamIndex && colorIndices[i] == normalized) {
                colorIndices[i] = previous;
            }
        }
        colorIndices[teamIndex] = normalized;
        return true;
    }

    /**
     * Randomly shuffles all participants into strictly balanced teams.
     */
    public boolean shuffleTeams(List<UUID> participants, TeamRuleProfile profile, Random random) {
        if (profile == null || !profile.enabled() || participants == null || participants.isEmpty()) {
            return false;
        }
        List<UUID> copy = new ArrayList<>(participants);
        Collections.shuffle(copy, random);
        int teamCount = profile.teamCount();
        for (int i = 0; i < copy.size(); i++) {
            teamByPlayer.put(copy.get(i), i % teamCount);
        }
        return true;
    }

    /**
     * Balances teams with minimal disruption by moving excess players from overfull teams
     * into underfull teams.
     */
    public boolean autoBalance(List<UUID> participants, TeamRuleProfile profile) {
        if (profile == null || !profile.enabled() || participants == null || participants.isEmpty()) {
            return false;
        }
        syncParticipants(participants, profile);
        int teamCount = profile.teamCount();
        int targetPerTeam = profile.playersPerTeam();
        int[] counts = countPerTeam(participants, teamCount);

        boolean changed = false;
        for (int t = 0; t < teamCount; t++) {
            while (counts[t] > targetPerTeam) {
                int underTeam = -1;
                for (int u = 0; u < teamCount; u++) {
                    if (counts[u] < targetPerTeam) {
                        underTeam = u;
                        break;
                    }
                }
                if (underTeam < 0) {
                    break;
                }
                // Move the last participant in team t to underTeam
                UUID toMove = null;
                for (int i = participants.size() - 1; i >= 0; i--) {
                    UUID uid = participants.get(i);
                    if (getTeamOf(uid) == t) {
                        toMove = uid;
                        break;
                    }
                }
                if (toMove == null) {
                    break;
                }
                teamByPlayer.put(toMove, underTeam);
                counts[t]--;
                counts[underTeam]++;
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Strict balance check: every team must have exactly {@code profile.playersPerTeam()} players.
     */
    public boolean isBalanced(List<UUID> participants, TeamRuleProfile profile) {
        if (profile == null || !profile.enabled()) {
            return true;
        }
        if (participants == null || participants.size() != profile.totalRequiredPlayers()) {
            return false;
        }
        int[] counts = countPerTeam(participants, profile.teamCount());
        for (int c : counts) {
            if (c != profile.playersPerTeam()) {
                return false;
            }
        }
        return true;
    }

    public void transferParticipant(UUID oldUuid, UUID newUuid) {
        if (oldUuid == null || newUuid == null || oldUuid.equals(newUuid)) {
            return;
        }
        Integer team = teamByPlayer.remove(oldUuid);
        if (team != null) {
            teamByPlayer.put(newUuid, team);
        }
    }

    public void clearAssignments() {
        teamByPlayer.clear();
    }

    public TableTeamSnapshot buildSnapshot(List<UUID> participants, TeamRuleProfile profile) {
        if (profile == null || !profile.enabled()) {
            return TableTeamSnapshot.EMPTY;
        }
        List<UUID> safe = participants == null ? List.of() : participants;
        List<TeamDefinition> defs = new ArrayList<>(profile.teamCount());
        for (int i = 0; i < profile.teamCount(); i++) {
            defs.add(new TeamDefinition(i, customNames[i], colorIndices[i]));
        }
        Map<UUID, Integer> orderedMap = new LinkedHashMap<>();
        for (UUID uid : safe) {
            if (uid != null) {
                orderedMap.put(uid, getTeamOf(uid));
            }
        }
        return new TableTeamSnapshot(profile, defs, orderedMap, isBalanced(safe, profile));
    }

    private int[] countPerTeam(List<UUID> participants, int teamCount) {
        int[] counts = new int[teamCount];
        for (UUID uid : participants) {
            if (uid != null && teamByPlayer.containsKey(uid)) {
                int t = teamByPlayer.get(uid);
                if (t >= 0 && t < teamCount) {
                    counts[t]++;
                }
            }
        }
        return counts;
    }

    private int findLeastPopulatedTeam(List<UUID> participants, int teamCount) {
        int[] counts = countPerTeam(participants, teamCount);
        int bestTeam = 0;
        int bestCount = counts[0];
        for (int i = 1; i < teamCount; i++) {
            if (counts[i] < bestCount) {
                bestCount = counts[i];
                bestTeam = i;
            }
        }
        return bestTeam;
    }
}
