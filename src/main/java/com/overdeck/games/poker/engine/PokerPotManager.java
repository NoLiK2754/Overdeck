package com.overdeck.games.poker.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Pure Java Texas Hold'em main-pot and side-pot calculator & payout distributor.
 * Handles arbitrary multi-way all-ins with different stack sizes, folded dead money,
 * split pots, and clockwise odd-chip distribution starting left of the dealer.
 */
public final class PokerPotManager {
    public record SidePot(int amount, List<UUID> eligibleUuids) {
        public SidePot {
            eligibleUuids = eligibleUuids == null ? List.of() : List.copyOf(eligibleUuids);
        }
    }

    public record PayoutResult(
            Map<UUID, Integer> winningsByPlayer,
            List<UUID> primaryWinnerUuids,
            List<SidePot> pots
    ) {
        public PayoutResult {
            winningsByPlayer = winningsByPlayer == null
                    ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(winningsByPlayer));
            primaryWinnerUuids = primaryWinnerUuids == null ? List.of() : List.copyOf(primaryWinnerUuids);
            pots = pots == null ? List.of() : List.copyOf(pots);
        }
    }

    private PokerPotManager() {
    }

    /**
     * Builds the list of main and side pots from each player's total hand contribution.
     * Folded players' chips stay in the pot, but only non-folded players are eligible to win.
     * Adjacent slices with identical eligible sets are merged.
     */
    public static List<SidePot> buildSidePots(Map<UUID, Integer> contributions, Set<UUID> foldedUuids) {
        if (contributions == null || contributions.isEmpty()) {
            return List.of();
        }
        TreeSet<Integer> distinctLevels = new TreeSet<>();
        for (Map.Entry<UUID, Integer> entry : contributions.entrySet()) {
            int val = entry.getValue() == null ? 0 : entry.getValue();
            if (val > 0) {
                distinctLevels.add(val);
            }
        }
        if (distinctLevels.isEmpty()) {
            return List.of();
        }

        List<SidePot> rawPots = new ArrayList<>();
        int prevLevel = 0;
        for (int level : distinctLevels) {
            int slice = level - prevLevel;
            int potAmount = 0;
            List<UUID> eligible = new ArrayList<>();
            for (Map.Entry<UUID, Integer> entry : contributions.entrySet()) {
                int contrib = entry.getValue() == null ? 0 : entry.getValue();
                if (contrib >= level) {
                    potAmount += slice;
                    if (foldedUuids == null || !foldedUuids.contains(entry.getKey())) {
                        eligible.add(entry.getKey());
                    }
                } else if (contrib > prevLevel) {
                    potAmount += (contrib - prevLevel);
                }
            }
            if (potAmount > 0) {
                if (!rawPots.isEmpty() && rawPots.get(rawPots.size() - 1).eligibleUuids().equals(eligible)) {
                    SidePot prev = rawPots.remove(rawPots.size() - 1);
                    rawPots.add(new SidePot(prev.amount() + potAmount, eligible));
                } else {
                    rawPots.add(new SidePot(potAmount, eligible));
                }
            }
            prevLevel = level;
        }
        return rawPots;
    }

    /**
     * Resolves all pots at showdown (or uncontested fold-win).
     *
     * @param contributions   total chips committed by every player in this hand
     * @param foldedUuids     players who folded
     * @param evaluations     evaluated hands for non-folded players (may be empty if only 1 player remains)
     * @param oddChipOrder    clockwise player UUID order starting immediately left of the dealer
     */
    public static PayoutResult resolvePayouts(Map<UUID, Integer> contributions,
                                              Set<UUID> foldedUuids,
                                              Map<UUID, PokerHandEvaluation> evaluations,
                                              List<UUID> oddChipOrder) {
        List<SidePot> pots = buildSidePots(contributions, foldedUuids);
        Map<UUID, Integer> winnings = new LinkedHashMap<>();
        List<UUID> primaryWinners = new ArrayList<>();

        for (int potIdx = 0; potIdx < pots.size(); potIdx++) {
            SidePot pot = pots.get(potIdx);
            List<UUID> eligible = pot.eligibleUuids();
            if (eligible.isEmpty()) {
                continue;
            }

            List<UUID> potWinners;
            if (eligible.size() == 1) {
                potWinners = List.of(eligible.get(0));
            } else {
                PokerHandEvaluation bestEval = null;
                potWinners = new ArrayList<>();
                for (UUID uuid : eligible) {
                    PokerHandEvaluation eval = evaluations == null ? null : evaluations.get(uuid);
                    if (eval == null) {
                        continue;
                    }
                    if (bestEval == null) {
                        bestEval = eval;
                        potWinners.add(uuid);
                    } else {
                        int cmp = eval.compareTo(bestEval);
                        if (cmp > 0) {
                            bestEval = eval;
                            potWinners.clear();
                            potWinners.add(uuid);
                        } else if (cmp == 0) {
                            potWinners.add(uuid);
                        }
                    }
                }
                if (potWinners.isEmpty()) {
                    potWinners = List.of(eligible.get(0));
                }
            }

            if (potIdx == 0) {
                primaryWinners.addAll(potWinners);
            }

            int share = pot.amount() / potWinners.size();
            int remainder = pot.amount() % potWinners.size();

            // Order winners clockwise from left of dealer for odd-chip distribution
            List<UUID> orderedWinners = new ArrayList<>(potWinners);
            if (remainder > 0 && oddChipOrder != null && !oddChipOrder.isEmpty()) {
                orderedWinners.sort(Comparator.comparingInt(u -> {
                    int idx = oddChipOrder.indexOf(u);
                    return idx >= 0 ? idx : Integer.MAX_VALUE;
                }));
            }

            for (int i = 0; i < orderedWinners.size(); i++) {
                UUID winner = orderedWinners.get(i);
                int award = share + (i < remainder ? 1 : 0);
                if (award > 0) {
                    winnings.merge(winner, award, Integer::sum);
                }
            }
        }

        return new PayoutResult(winnings, primaryWinners, pots);
    }
}
