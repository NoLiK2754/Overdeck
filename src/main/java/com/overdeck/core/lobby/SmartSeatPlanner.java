package com.overdeck.core.lobby;

import com.overdeck.core.team.TeamRuleProfile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;

/**
 * Pure Java seating planner for the 6-seat {@code 5x3} oval table (indices {@code 0..5} clockwise:
 * {@code 0=NNW, 1=NNE, 2=E, 3=SSE, 4=SSW, 5=W}).
 * <p>
 * Provides:
 * <ul>
 *   <li>Symmetric bot seating for any total player count {@code N = 2..6} (duel directly across,
 *       equilateral triangle, symmetric 4-seat quad, balanced 5-seat, full 6-seat).</li>
 *   <li>Opposite-team seating for {@code 2v2}, {@code 3v3}, and {@code 2v2v2} team modes,
 *       minimizing human chair moves (0 moves in solo/lobby bot arrangement, minimum physical swaps
 *       on multiplayer match start).</li>
 * </ul>
 */
public final class SmartSeatPlanner {
    public static final int SEAT_COUNT = SeatRing.SEAT_COUNT;

    /** Equilateral triangles on the 6-seat ring (clockwise step +2). */
    private static final int[][] TRIANGLES = {
            {0, 2, 4},
            {1, 3, 5}
    };

    /**
     * Symmetric 4-seat opposite-pair quads in priority order.
     * In every quad {@code [s0, s1, s2, s3]}, {@code s2 == (s0 + 3) % 6} and {@code s3 == (s1 + 3) % 6},
     * so clockwise order strictly alternates opposite pairs {@code (s0, s2)} vs {@code (s1, s3)}.
     */
    private static final int[][] QUADS = {
            {0, 1, 3, 4}, // Preferred: all 4 long-side seats (2 North + 2 South)
            {0, 2, 3, 5}, // End-caps + NNW/SSE diagonal
            {1, 2, 4, 5}  // End-caps + NNE/SSW diagonal
    };

    private static final int[][] FULL_RING = {
            {0, 1, 2, 3, 4, 5}
    };

    private static final int[][] PERMS_2 = {
            {0, 1},
            {1, 0}
    };

    private static final int[][] PERMS_3 = {
            {0, 1, 2},
            {0, 2, 1},
            {1, 0, 2},
            {1, 2, 0},
            {2, 0, 1},
            {2, 1, 0}
    };

    public record TeamSeatingPlan(
            List<SeatPlayerInfo> orderedParticipants,
            Map<UUID, Integer> seatByParticipant,
            int humansMoved,
            boolean strictAlternating
    ) {
        public TeamSeatingPlan {
            orderedParticipants = orderedParticipants == null
                    ? List.of() : List.copyOf(orderedParticipants);
            seatByParticipant = seatByParticipant == null
                    ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(seatByParticipant));
        }
    }

    private SmartSeatPlanner() {
    }

    /**
     * Direct across-table partner for 1v1 duels:
     * {@code 0 <-> 4} (NNW/SSW), {@code 1 <-> 3} (NNE/SSE), {@code 2 <-> 5} (E/W).
     */
    public static int acrossSlot(int seatIndex) {
        return switch (Math.floorMod(seatIndex, SEAT_COUNT)) {
            case 0 -> 4;
            case 1 -> 3;
            case 2 -> 5;
            case 3 -> 1;
            case 4 -> 0;
            default -> 2;
        };
    }

    /**
     * Center-symmetric opposite partner ({@code (seatIndex + 3) % 6}):
     * {@code 0 <-> 3}, {@code 1 <-> 4}, {@code 2 <-> 5}.
     */
    public static int oppositeSlot(int seatIndex) {
        return Math.floorMod(seatIndex + 3, SEAT_COUNT);
    }

    public static boolean isEndCapSlot(int seatIndex) {
        int s = Math.floorMod(seatIndex, SEAT_COUNT);
        return s == 2 || s == 5;
    }

    public static int circularDistance(int a, int b) {
        int diff = Math.abs(Math.floorMod(a, SEAT_COUNT) - Math.floorMod(b, SEAT_COUNT));
        return Math.min(diff, SEAT_COUNT - diff);
    }

    /**
     * Chooses up to {@code botCount} symmetric free seat indices around the 6-seat table for
     * non-team games (and as the base formation for team fallbacks). Returned indices are strictly
     * ascending ({@code 0..5}) so bots sit cleanly in clockwise order.
     */
    public static List<Integer> chooseBotSlots(Set<Integer> occupiedHumanSlots,
                                               int botCount,
                                               IntPredicate slotAvailable) {
        if (botCount <= 0) {
            return List.of();
        }
        Set<Integer> humans = new HashSet<>();
        if (occupiedHumanSlots != null) {
            for (Integer s : occupiedHumanSlots) {
                if (s != null && s >= 0 && s < SEAT_COUNT) {
                    humans.add(s);
                }
            }
        }
        IntPredicate availableCheck = slotAvailable != null ? slotAvailable : s -> true;
        List<Integer> available = new ArrayList<>(SEAT_COUNT);
        for (int s = 0; s < SEAT_COUNT; s++) {
            if (!humans.contains(s) && availableCheck.test(s)) {
                available.add(s);
            }
        }
        if (available.isEmpty()) {
            return List.of();
        }
        int needed = Math.min(botCount, available.size());
        if (needed == available.size()) {
            return available;
        }

        int targetTotal = humans.size() + needed;
        List<Integer> chosen = null;

        if (targetTotal == 2) {
            chosen = chooseForDuel(humans, available, needed);
        } else if (targetTotal == 3) {
            chosen = chooseMatchingFormation(TRIANGLES, humans, available, needed);
        } else if (targetTotal == 4) {
            chosen = chooseMatchingFormation(QUADS, humans, available, needed);
        } else if (targetTotal == 5 && humans.size() + available.size() == SEAT_COUNT) {
            chosen = chooseForFive(humans, available, needed);
        }

        if (chosen == null) {
            chosen = chooseGreedySpread(humans, available, needed);
        }
        List<Integer> sorted = new ArrayList<>(chosen);
        Collections.sort(sorted);
        return sorted;
    }

    private static List<Integer> chooseForDuel(Set<Integer> humans, List<Integer> available, int needed) {
        if (humans.size() == 1 && needed == 1) {
            int h = humans.iterator().next();
            int across = acrossSlot(h);
            if (available.contains(across)) {
                return List.of(across);
            }
            int opp = oppositeSlot(h);
            if (available.contains(opp)) {
                return List.of(opp);
            }
            return chooseGreedySpread(humans, available, 1);
        }
        if (humans.isEmpty() && needed == 2) {
            int[][] pairs = {{0, 4}, {1, 3}, {2, 5}};
            for (int[] pair : pairs) {
                if (available.contains(pair[0]) && available.contains(pair[1])) {
                    return List.of(pair[0], pair[1]);
                }
            }
        }
        return null;
    }

    private static List<Integer> chooseMatchingFormation(int[][] formations,
                                                         Set<Integer> humans,
                                                         List<Integer> available,
                                                         int needed) {
        for (int[] formation : formations) {
            boolean allHumansInFormation = true;
            for (int h : humans) {
                if (!contains(formation, h)) {
                    allHumansInFormation = false;
                    break;
                }
            }
            if (!allHumansInFormation) {
                continue;
            }
            List<Integer> botSlots = new ArrayList<>(needed);
            for (int s : formation) {
                if (!humans.contains(s)) {
                    if (!available.contains(s)) {
                        botSlots.clear();
                        break;
                    }
                    botSlots.add(s);
                }
            }
            if (botSlots.size() == needed) {
                return botSlots;
            }
        }
        return null;
    }

    private static List<Integer> chooseForFive(Set<Integer> humans, List<Integer> available, int needed) {
        // Leave 1 slot empty: prefer an available end-cap (5 or 2) so all 4 long sides stay balanced.
        int emptySlot = -1;
        int bestEndCapDist = -1;
        for (int endCap : new int[]{5, 2}) {
            if (available.contains(endCap)) {
                int minDist = minDistanceToSet(endCap, humans);
                if (minDist > bestEndCapDist) {
                    bestEndCapDist = minDist;
                    emptySlot = endCap;
                }
            }
        }
        if (emptySlot < 0) {
            emptySlot = available.get(available.size() - 1);
        }
        List<Integer> chosen = new ArrayList<>(needed);
        for (int s : available) {
            if (s != emptySlot) {
                chosen.add(s);
            }
        }
        return chosen.size() == needed ? chosen : null;
    }

    private static List<Integer> chooseGreedySpread(Set<Integer> humans, List<Integer> available, int needed) {
        Set<Integer> occupied = new HashSet<>(humans);
        List<Integer> pool = new ArrayList<>(available);
        List<Integer> chosen = new ArrayList<>(needed);

        for (int k = 0; k < needed && !pool.isEmpty(); k++) {
            int bestSlot = pool.get(0);
            int bestMinDist = -1;
            int bestSumDist = -1;
            boolean bestLongSide = false;

            for (int cand : pool) {
                int minD;
                int sumD;
                if (occupied.isEmpty()) {
                    minD = SEAT_COUNT;
                    sumD = SEAT_COUNT;
                } else {
                    minD = SEAT_COUNT;
                    sumD = 0;
                    for (int occ : occupied) {
                        int d = circularDistance(cand, occ);
                        if (d < minD) minD = d;
                        sumD += d;
                    }
                }
                boolean longSide = !isEndCapSlot(cand);
                if (minD > bestMinDist
                        || (minD == bestMinDist && sumD > bestSumDist)
                        || (minD == bestMinDist && sumD == bestSumDist && longSide && !bestLongSide)
                        || (minD == bestMinDist && sumD == bestSumDist && longSide == bestLongSide && cand < bestSlot)) {
                    bestMinDist = minD;
                    bestSumDist = sumD;
                    bestLongSide = longSide;
                    bestSlot = cand;
                }
            }
            chosen.add(bestSlot);
            occupied.add(bestSlot);
            pool.remove(Integer.valueOf(bestSlot));
        }
        return chosen;
    }

    private static int minDistanceToSet(int slot, Set<Integer> set) {
        if (set.isEmpty()) {
            return SEAT_COUNT;
        }
        int best = SEAT_COUNT;
        for (int s : set) {
            int d = circularDistance(slot, s);
            if (d < best) {
                best = d;
            }
        }
        return best;
    }

    private static boolean contains(int[] arr, int val) {
        for (int x : arr) {
            if (x == val) {
                return true;
            }
        }
        return false;
    }

    /**
     * Plans clockwise seat indices ({@code 0..5}) for a team-enabled game so teammates sit
     * strictly opposite each other and turn order strictly alternates by team.
     *
     * @param participants    all seated humans + bots participating in the lobby/match
     * @param teamByPlayer    mapping from participant UUID to team index ({@code 0..teamCount-1})
     * @param profile         active team rule profile ({@code 2v2}, {@code 3v3}, or {@code 2v2v2})
     * @param canSeatHumanAt  predicate checking if a human may physically sit at slot {@code s}
     *                        (e.g. a loaded {@code ChairBlock} exists and is not held by a bystander)
     * @param allowMoveHumans {@code false} for live lobby bot arrangement (humans never move),
     *                        {@code true} on match start (moves the minimum number of humans needed)
     */
    public static TeamSeatingPlan planTeamSeating(List<SeatPlayerInfo> participants,
                                                  Map<UUID, Integer> teamByPlayer,
                                                  TeamRuleProfile profile,
                                                  IntPredicate canSeatHumanAt,
                                                  boolean allowMoveHumans) {
        if (participants == null || participants.isEmpty()) {
            return new TeamSeatingPlan(List.of(), Map.of(), 0, false);
        }
        List<SeatPlayerInfo> humans = new ArrayList<>();
        List<SeatPlayerInfo> bots = new ArrayList<>();
        for (SeatPlayerInfo p : participants) {
            if (p == null || p.uuid() == null) {
                continue;
            }
            if (BotIdentityRegistry.isBotUuid(p.uuid())) {
                bots.add(p);
            } else {
                humans.add(p);
            }
        }

        IntPredicate humanSlotCheck = canSeatHumanAt != null ? canSeatHumanAt : s -> true;
        Map<UUID, Integer> teams = teamByPlayer != null ? teamByPlayer : Map.of();

        if (profile != null && profile.enabled() && isBalanced(humans, bots, teams, profile)) {
            int[][] formations = formationsFor(profile);
            int[][] perms = profile.teamCount() == 3 ? PERMS_3 : PERMS_2;
            UUID hostUuid = humans.isEmpty() ? null : humans.get(0).uuid();

            CandidatePlan best = null;
            for (int fIdx = 0; fIdx < formations.length; fIdx++) {
                int[] formation = formations[fIdx];
                for (int[] perm : perms) {
                    CandidatePlan candidate = evaluateTeamCandidate(
                            formation, fIdx, perm, humans, bots, teams, profile,
                            humanSlotCheck, allowMoveHumans, hostUuid);
                    if (candidate != null && (best == null || candidate.isBetterThan(best))) {
                        best = candidate;
                    }
                }
            }
            if (best != null) {
                return buildPlan(humans, bots, best.seatByUuid, best.humansMoved, true);
            }
        }

        // Graceful fallback (unbalanced lobby state, non-opposite humans while allowMoveHumans=false,
        // or missing physical chairs): keep every human in place and arrange bots symmetrically/opposite.
        return buildFallbackPlan(humans, bots, teams);
    }

    private static int[][] formationsFor(TeamRuleProfile profile) {
        if (profile.totalRequiredPlayers() == 4) {
            return QUADS;
        }
        return FULL_RING;
    }

    private static boolean isBalanced(List<SeatPlayerInfo> humans,
                                      List<SeatPlayerInfo> bots,
                                      Map<UUID, Integer> teams,
                                      TeamRuleProfile profile) {
        if (humans.size() + bots.size() != profile.totalRequiredPlayers()) {
            return false;
        }
        int[] counts = new int[profile.teamCount()];
        for (SeatPlayerInfo p : humans) {
            int t = teams.getOrDefault(p.uuid(), -1);
            if (t < 0 || t >= profile.teamCount()) {
                return false;
            }
            counts[t]++;
        }
        for (SeatPlayerInfo p : bots) {
            int t = teams.getOrDefault(p.uuid(), -1);
            if (t < 0 || t >= profile.teamCount()) {
                return false;
            }
            counts[t]++;
        }
        for (int c : counts) {
            if (c != profile.playersPerTeam()) {
                return false;
            }
        }
        return true;
    }

    private record CandidatePlan(
            Map<UUID, Integer> seatByUuid,
            int humansMoved,
            int hostMoved,
            int formationRank,
            int botsMoved
    ) {
        boolean isBetterThan(CandidatePlan other) {
            if (this.humansMoved != other.humansMoved) {
                return this.humansMoved < other.humansMoved;
            }
            if (this.hostMoved != other.hostMoved) {
                return this.hostMoved < other.hostMoved;
            }
            if (this.formationRank != other.formationRank) {
                return this.formationRank < other.formationRank;
            }
            return this.botsMoved < other.botsMoved;
        }
    }

    private static CandidatePlan evaluateTeamCandidate(int[] formation,
                                                       int formationRank,
                                                       int[] perm,
                                                       List<SeatPlayerInfo> humans,
                                                       List<SeatPlayerInfo> bots,
                                                       Map<UUID, Integer> teams,
                                                       TeamRuleProfile profile,
                                                       IntPredicate canSeatHumanAt,
                                                       boolean allowMoveHumans,
                                                       UUID hostUuid) {
        int teamCount = profile.teamCount();
        Map<UUID, Integer> assigned = new HashMap<>(humans.size() + bots.size());
        int humansMoved = 0;
        int hostMoved = 0;
        int botsMoved = 0;

        for (int t = 0; t < teamCount; t++) {
            List<Integer> teamSlots = new ArrayList<>(profile.playersPerTeam());
            for (int i = 0; i < formation.length; i++) {
                if (perm[i % teamCount] == t) {
                    teamSlots.add(formation[i]);
                }
            }
            List<SeatPlayerInfo> teamHumans = new ArrayList<>();
            for (SeatPlayerInfo h : humans) {
                if (teams.getOrDefault(h.uuid(), -1) == t) {
                    teamHumans.add(h);
                }
            }
            List<SeatPlayerInfo> teamBots = new ArrayList<>();
            for (SeatPlayerInfo b : bots) {
                if (teams.getOrDefault(b.uuid(), -1) == t) {
                    teamBots.add(b);
                }
            }

            List<Integer> freeSlots = new ArrayList<>(teamSlots);
            List<SeatPlayerInfo> unplacedHumans = new ArrayList<>();

            // Pass 1: keep humans already sitting on one of their team's target slots
            for (SeatPlayerInfo h : teamHumans) {
                int cur = h.chairSlotIndex();
                if (freeSlots.contains(cur)) {
                    assigned.put(h.uuid(), cur);
                    freeSlots.remove(Integer.valueOf(cur));
                } else {
                    unplacedHumans.add(h);
                }
            }

            // Pass 2: place remaining humans on physical chairs (only if allowMoveHumans)
            if (!unplacedHumans.isEmpty()) {
                if (!allowMoveHumans) {
                    return null;
                }
                for (SeatPlayerInfo h : unplacedHumans) {
                    int cur = h.chairSlotIndex();
                    int chosen = -1;
                    int bestDist = Integer.MAX_VALUE;
                    for (int s : freeSlots) {
                        if (!canSeatHumanAt.test(s)) {
                            continue;
                        }
                        int d = cur >= 0 && cur < SEAT_COUNT ? circularDistance(cur, s) : 0;
                        if (d < bestDist || (d == bestDist && s < chosen)) {
                            bestDist = d;
                            chosen = s;
                        }
                    }
                    if (chosen < 0) {
                        return null;
                    }
                    assigned.put(h.uuid(), chosen);
                    freeSlots.remove(Integer.valueOf(chosen));
                    humansMoved++;
                    if (h.uuid().equals(hostUuid)) {
                        hostMoved = 1;
                    }
                }
            }

            // Pass 3: keep bots already on one of their team's remaining slots, then assign rest
            List<SeatPlayerInfo> unplacedBots = new ArrayList<>();
            for (SeatPlayerInfo b : teamBots) {
                int cur = b.chairSlotIndex();
                if (freeSlots.contains(cur)) {
                    assigned.put(b.uuid(), cur);
                    freeSlots.remove(Integer.valueOf(cur));
                } else {
                    unplacedBots.add(b);
                }
            }
            Collections.sort(freeSlots);
            for (int i = 0; i < unplacedBots.size(); i++) {
                if (i >= freeSlots.size()) {
                    return null;
                }
                int slot = freeSlots.get(i);
                SeatPlayerInfo b = unplacedBots.get(i);
                assigned.put(b.uuid(), slot);
                if (b.chairSlotIndex() != slot) {
                    botsMoved++;
                }
            }
        }

        return new CandidatePlan(assigned, humansMoved, hostMoved, formationRank, botsMoved);
    }

    private static TeamSeatingPlan buildFallbackPlan(List<SeatPlayerInfo> humans,
                                                     List<SeatPlayerInfo> bots,
                                                     Map<UUID, Integer> teams) {
        Map<UUID, Integer> assigned = new HashMap<>(humans.size() + bots.size());
        Set<Integer> humanSlots = new HashSet<>();
        for (SeatPlayerInfo h : humans) {
            int slot = h.chairSlotIndex();
            if (slot >= 0 && slot < SEAT_COUNT && !humanSlots.contains(slot)) {
                assigned.put(h.uuid(), slot);
                humanSlots.add(slot);
            }
        }
        // Fallback for any human lacking a valid slot
        for (SeatPlayerInfo h : humans) {
            if (!assigned.containsKey(h.uuid())) {
                for (int s = 0; s < SEAT_COUNT; s++) {
                    if (!humanSlots.contains(s)) {
                        assigned.put(h.uuid(), s);
                        humanSlots.add(s);
                        break;
                    }
                }
            }
        }

        List<Integer> botSlots = new ArrayList<>(chooseBotSlots(humanSlots, bots.size(), s -> true));
        List<SeatPlayerInfo> remainingBots = new ArrayList<>(bots);

        // Pass 1: if any bot shares a team with a human whose opposite slot is in botSlots, put it opposite
        for (SeatPlayerInfo h : humans) {
            Integer hSlot = assigned.get(h.uuid());
            Integer hTeam = teams.get(h.uuid());
            if (hSlot == null || hTeam == null) {
                continue;
            }
            int opp = oppositeSlot(hSlot);
            if (!botSlots.contains(opp)) {
                continue;
            }
            for (int i = 0; i < remainingBots.size(); i++) {
                SeatPlayerInfo b = remainingBots.get(i);
                if (hTeam.equals(teams.get(b.uuid()))) {
                    assigned.put(b.uuid(), opp);
                    botSlots.remove(Integer.valueOf(opp));
                    remainingBots.remove(i);
                    break;
                }
            }
        }

        // Pass 2: keep remaining bots on their existing slot if present
        List<SeatPlayerInfo> unplaced = new ArrayList<>();
        for (SeatPlayerInfo b : remainingBots) {
            int cur = b.chairSlotIndex();
            if (botSlots.contains(cur)) {
                assigned.put(b.uuid(), cur);
                botSlots.remove(Integer.valueOf(cur));
            } else {
                unplaced.add(b);
            }
        }

        // Pass 3: fill remaining chosen slots ascending
        Collections.sort(botSlots);
        for (int i = 0; i < unplaced.size() && i < botSlots.size(); i++) {
            assigned.put(unplaced.get(i).uuid(), botSlots.get(i));
        }

        return buildPlan(humans, bots, assigned, 0, false);
    }

    private static TeamSeatingPlan buildPlan(List<SeatPlayerInfo> humans,
                                             List<SeatPlayerInfo> bots,
                                             Map<UUID, Integer> seatByUuid,
                                             int humansMoved,
                                             boolean strictAlternating) {
        List<SeatPlayerInfo> all = new ArrayList<>(humans.size() + bots.size());
        for (SeatPlayerInfo h : humans) {
            int slot = seatByUuid.getOrDefault(h.uuid(), h.chairSlotIndex());
            all.add(new SeatPlayerInfo(h.uuid(), h.name(), slot));
        }
        for (SeatPlayerInfo b : bots) {
            int slot = seatByUuid.getOrDefault(b.uuid(), b.chairSlotIndex());
            all.add(new SeatPlayerInfo(b.uuid(), b.name(), slot));
        }
        all.sort(Comparator.comparingInt(SeatPlayerInfo::chairSlotIndex));
        Map<UUID, Integer> orderedMap = new LinkedHashMap<>(all.size());
        for (SeatPlayerInfo p : all) {
            orderedMap.put(p.uuid(), p.chairSlotIndex());
        }
        return new TeamSeatingPlan(all, orderedMap, humansMoved, strictAlternating);
    }
}
