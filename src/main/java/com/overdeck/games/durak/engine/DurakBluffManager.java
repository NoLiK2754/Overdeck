package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Handles the bluff ("Ложное покрытие") mechanic, per-slot inspection permissions,
 * chronological cascading rollback of dependent cards, and caught-bluff event queue.
 */
final class DurakBluffManager {
    private record PlayStep(DurakTableSlot slot, boolean isDefense, Card card) {
    }

    record InspectionOutcome(DurakGameEngine.BluffCheckResult result, boolean rolledBack) {
        static final InspectionOutcome MISS = new InspectionOutcome(DurakGameEngine.BluffCheckResult.MISS, false);
    }

    private final List<PlayStep> playHistory = new ArrayList<>();
    private DurakGameEngine.BluffCheckResult lastBluffCaughtEvent;

    boolean canPlayerBluff(UUID playerUuid, DurakPlayerSessionStats stats) {
        return !DurakBotRegistry.isBotUuid(playerUuid) && (stats == null || !stats.isBluffLockedForRound());
    }

    static double computeBotBluffDetectChance(int turnIndex) {
        double progress = Math.min(1.0, Math.max(0, turnIndex - 1) / 7.0);
        return 0.20 + 0.50 * (1.0 - Math.pow(1.0 - progress, 1.4));
    }

    void recordPlay(DurakTableSlot slot, boolean isDefense, Card card) {
        if (slot != null && card != null) {
            playHistory.add(new PlayStep(slot, isDefense, card));
        }
    }

    void clearPlayHistory() {
        playHistory.clear();
    }

    static boolean canInspectSlot(DurakGamePhase phase,
                                  List<DurakPlayerSeatState> players,
                                  int defenderIndex,
                                  Set<UUID> boutAttackerOrder,
                                  List<DurakTableSlot> tableSlots,
                                  UUID inspectorUuid,
                                  int slotIndex,
                                  boolean teamMode2v2) {
        if (phase != DurakGamePhase.ATTACKING && phase != DurakGamePhase.DEFENDING && phase != DurakGamePhase.TAKING_THROW_IN) {
            return false;
        }
        if (defenderIndex < 0 || defenderIndex >= players.size() || inspectorUuid == null) {
            return false;
        }
        int inspectorIdx = DurakMoveValidator.findPlayerIndex(players, inspectorUuid);
        if (inspectorIdx == -1 || !players.get(inspectorIdx).isActive()) {
            return false;
        }
        if (slotIndex < 0 || slotIndex >= tableSlots.size()) {
            return false;
        }
        if (inspectorIdx == defenderIndex) {
            return true;
        }
        boolean isBoutAttacker = DurakMoveValidator.isThrowInEligible(players, defenderIndex, inspectorIdx, teamMode2v2)
                || (boutAttackerOrder != null && boutAttackerOrder.contains(inspectorUuid));
        if (!isBoutAttacker) {
            return false;
        }
        DurakTableSlot slot = tableSlots.get(slotIndex);
        return inspectorUuid.equals(slot.getAttackerUuid());
    }

    InspectionOutcome inspectBluffDetailed(DurakGamePhase phase,
                                           List<DurakPlayerSeatState> players,
                                           int defenderIndex,
                                           Set<UUID> boutAttackerOrder,
                                           List<DurakTableSlot> tableSlots,
                                           Suit trumpSuit,
                                           UUID inspectorUuid,
                                           int slotIndex,
                                           boolean teamMode2v2) {
        if (!canInspectSlot(phase, players, defenderIndex, boutAttackerOrder, tableSlots, inspectorUuid, slotIndex, teamMode2v2)) {
            return InspectionOutcome.MISS;
        }

        int inspectorIdx = DurakMoveValidator.findPlayerIndex(players, inspectorUuid);
        DurakTableSlot slot = tableSlots.get(slotIndex);
        DurakPlayerSeatState defender = players.get(defenderIndex);

        // Attacker / throw-in player: may ONLY inspect the defense card covering THEIR OWN attack card.
        if (inspectorIdx != defenderIndex) {
            boolean defenseIllegal = slot.isDefenseBluffed()
                    || (slot.isDefended() && !DurakMoveValidator.canBeat(slot.getDefenseCard(), slot.getAttackCard(), trumpSuit));
            if (!defenseIllegal) {
                return InspectionOutcome.MISS;
            }
            Set<DurakTableSlot> removedDefenses = Collections.newSetFromMap(new IdentityHashMap<>());
            for (DurakTableSlot s : tableSlots) {
                if (s.isDefenseBluffed()
                        || (s.isDefended() && !DurakMoveValidator.canBeat(s.getDefenseCard(), s.getAttackCard(), trumpSuit))) {
                    removedDefenses.add(s);
                }
            }
            Set<DurakTableSlot> removedAttacks = Collections.newSetFromMap(new IdentityHashMap<>());
            applyCascadeRollback(players, defender, tableSlots, removedAttacks, removedDefenses);

            DurakGameEngine.BluffCheckResult result =
                    new DurakGameEngine.BluffCheckResult(true, slotIndex, defender.getUuid());
            lastBluffCaughtEvent = result;
            return new InspectionOutcome(result, true);
        }

        // Defender: may inspect ANY attack / throw-in card on the table, NEVER their own defense card.
        if (!slot.isAttackBluffed() || slot.isAttackBluffExposed()) {
            return InspectionOutcome.MISS;
        }

        UUID blufferUuid = slot.getAttackerUuid();

        // Already-covered bluff card: recognize and record the bluff, return NO cards to players' hands.
        if (slot.isDefended()) {
            slot.markAttackBluffExposed();
            DurakGameEngine.BluffCheckResult result =
                    new DurakGameEngine.BluffCheckResult(true, slotIndex, blufferUuid);
            lastBluffCaughtEvent = result;
            return new InspectionOutcome(result, false);
        }

        // Uncovered attack / throw-in bluff: remove this bluffed card, any other uncovered bluffed
        // attack cards by the same bluffer, and chronologically cascade-remove all dependent cards.
        Set<DurakTableSlot> removedAttacks = Collections.newSetFromMap(new IdentityHashMap<>());
        removedAttacks.add(slot);
        for (DurakTableSlot s : tableSlots) {
            if (s.isAttackBluffed() && !s.isDefended() && Objects.equals(blufferUuid, s.getAttackerUuid())) {
                removedAttacks.add(s);
            }
        }
        Set<DurakTableSlot> removedDefenses = Collections.newSetFromMap(new IdentityHashMap<>());
        applyCascadeRollback(players, defender, tableSlots, removedAttacks, removedDefenses);

        DurakGameEngine.BluffCheckResult result =
                new DurakGameEngine.BluffCheckResult(true, slotIndex, blufferUuid);
        lastBluffCaughtEvent = result;
        return new InspectionOutcome(result, true);
    }

    /**
     * Strict personal-responsibility check for magnifier inspection.
     * - Defender may ONLY inspect the bottom attack/throw-in card ({@code !isDefenseCard}) of any slot.
     * - Attacker / throw-in player may ONLY inspect the top defense card ({@code isDefenseCard})
     *   of a defended slot whose bottom attack card they personally played ({@code attackerUuid}).
     */
    static boolean canInspectCardWithMagnifier(DurakGamePhase phase,
                                               List<DurakPlayerSeatState> players,
                                               int defenderIndex,
                                               List<DurakTableSlot> tableSlots,
                                               UUID inspectorUuid,
                                               int slotIndex,
                                               boolean isDefenseCard) {
        if (phase != DurakGamePhase.ATTACKING
                && phase != DurakGamePhase.DEFENDING
                && phase != DurakGamePhase.TAKING_THROW_IN
                && phase != DurakGamePhase.FINAL_BLUFF_CHECK) {
            return false;
        }
        if (defenderIndex < 0 || defenderIndex >= players.size() || inspectorUuid == null) {
            return false;
        }
        int inspectorIdx = DurakMoveValidator.findPlayerIndex(players, inspectorUuid);
        if (inspectorIdx == -1 || !players.get(inspectorIdx).isActive()) {
            return false;
        }
        if (slotIndex < 0 || slotIndex >= tableSlots.size()) {
            return false;
        }
        DurakTableSlot slot = tableSlots.get(slotIndex);
        if (inspectorIdx == defenderIndex) {
            return !isDefenseCard;
        }
        if (!isDefenseCard || !slot.isDefended()) {
            return false;
        }
        if (inspectorUuid.equals(slot.getAttackerUuid())) {
            return true;
        }
        int inspectorChair = players.get(inspectorIdx).getChairSlotIndex();
        int inspectorSeat = inspectorChair >= 0 ? inspectorChair : inspectorIdx;
        return slot.getAttackerSeatIndex() >= 0 && slot.getAttackerSeatIndex() == inspectorSeat;
    }

    /**
     * Executes magnifier bluff inspection on an already-authorized target card.
     * Already-covered/legalized attack bluffs are NOT treated as caught bluffs here (they count as a miss).
     */
    InspectionOutcome inspectAuthorizedWithMagnifier(List<DurakPlayerSeatState> players,
                                                     int defenderIndex,
                                                     List<DurakTableSlot> tableSlots,
                                                     Suit trumpSuit,
                                                     UUID inspectorUuid,
                                                     int slotIndex,
                                                     boolean isDefenseCard) {
        int inspectorIdx = DurakMoveValidator.findPlayerIndex(players, inspectorUuid);
        DurakTableSlot slot = tableSlots.get(slotIndex);
        DurakPlayerSeatState defender = players.get(defenderIndex);

        if (isDefenseCard) {
            boolean defenseIllegal = slot.isDefenseBluffed()
                    || (slot.isDefended() && !DurakMoveValidator.canBeat(slot.getDefenseCard(), slot.getAttackCard(), trumpSuit));
            if (!defenseIllegal) {
                return InspectionOutcome.MISS;
            }
            Set<DurakTableSlot> removedDefenses = Collections.newSetFromMap(new IdentityHashMap<>());
            for (DurakTableSlot s : tableSlots) {
                if (s.isDefenseBluffed()
                        || (s.isDefended() && !DurakMoveValidator.canBeat(s.getDefenseCard(), s.getAttackCard(), trumpSuit))) {
                    removedDefenses.add(s);
                }
            }
            Set<DurakTableSlot> removedAttacks = Collections.newSetFromMap(new IdentityHashMap<>());
            applyCascadeRollback(players, defender, tableSlots, removedAttacks, removedDefenses);

            DurakGameEngine.BluffCheckResult result =
                    new DurakGameEngine.BluffCheckResult(true, slotIndex, defender.getUuid());
            return new InspectionOutcome(result, true);
        }

        // Defender inspecting an attack/throw-in card:
        // Only an UNCOVERED, unexposed attack bluff can be caught with the magnifier.
        // Already-covered/legalized bluffs count as a miss!
        if (!slot.isAttackBluffed() || slot.isDefended() || slot.isAttackBluffExposed()) {
            return InspectionOutcome.MISS;
        }
        UUID blufferUuid = slot.getAttackerUuid();
        Set<DurakTableSlot> removedAttacks = Collections.newSetFromMap(new IdentityHashMap<>());
        removedAttacks.add(slot);
        for (DurakTableSlot s : tableSlots) {
            if (s.isAttackBluffed() && !s.isDefended() && Objects.equals(blufferUuid, s.getAttackerUuid())) {
                removedAttacks.add(s);
            }
        }
        Set<DurakTableSlot> removedDefenses = Collections.newSetFromMap(new IdentityHashMap<>());
        applyCascadeRollback(players, defender, tableSlots, removedAttacks, removedDefenses);

        DurakGameEngine.BluffCheckResult result =
                new DurakGameEngine.BluffCheckResult(true, slotIndex, blufferUuid);
        return new InspectionOutcome(result, true);
    }

    private void applyCascadeRollback(List<DurakPlayerSeatState> players,
                                      DurakPlayerSeatState defender,
                                      List<DurakTableSlot> tableSlots,
                                      Set<DurakTableSlot> removedAttacks,
                                      Set<DurakTableSlot> removedDefenses) {
        if (playHistory.isEmpty()) {
            applyFallbackRollback(players, defender, tableSlots, removedAttacks, removedDefenses);
            return;
        }

        Set<Rank> legalRanks = new HashSet<>();
        Set<DurakTableSlot> survivingSlots = Collections.newSetFromMap(new IdentityHashMap<>());
        List<PlayStep> keptHistory = new ArrayList<>(playHistory.size());
        PlayStep firstAttackStep = null;
        for (PlayStep step : playHistory) {
            if (!step.isDefense()) {
                firstAttackStep = step;
                break;
            }
        }

        for (PlayStep step : playHistory) {
            DurakTableSlot s = step.slot();
            if (!step.isDefense()) {
                boolean isOpening = (step == firstAttackStep);
                boolean explicitlyRemoved = removedAttacks.contains(s);
                boolean rankLegal = isOpening || legalRanks.contains(step.card().rank());
                boolean keep = !explicitlyRemoved && (s.isAttackBluffed() || rankLegal);
                if (keep) {
                    survivingSlots.add(s);
                    legalRanks.add(step.card().rank());
                    keptHistory.add(step);
                } else {
                    DurakPlayerSeatState owner = DurakMoveValidator.findPlayer(players, s.getAttackerUuid());
                    if (owner != null) {
                        owner.getHand().add(step.card());
                    }
                }
            } else {
                boolean keepDefense = survivingSlots.contains(s) && !removedDefenses.contains(s);
                if (keepDefense) {
                    legalRanks.add(step.card().rank());
                    keptHistory.add(step);
                } else {
                    Card removed = s.removeDefenseCard();
                    Card toReturn = removed != null ? removed : step.card();
                    defender.getHand().add(toReturn);
                }
            }
        }

        playHistory.clear();
        playHistory.addAll(keptHistory);
        tableSlots.removeIf(s -> !survivingSlots.contains(s));
    }

    private void applyFallbackRollback(List<DurakPlayerSeatState> players,
                                       DurakPlayerSeatState defender,
                                       List<DurakTableSlot> tableSlots,
                                       Set<DurakTableSlot> removedAttacks,
                                       Set<DurakTableSlot> removedDefenses) {
        for (DurakTableSlot s : removedDefenses) {
            Card falseDef = s.removeDefenseCard();
            if (falseDef != null) {
                defender.getHand().add(falseDef);
            }
        }
        Set<DurakTableSlot> toRemove = Collections.newSetFromMap(new IdentityHashMap<>());
        toRemove.addAll(removedAttacks);

        boolean changed;
        do {
            changed = false;
            Set<Rank> validRanks = new HashSet<>();
            for (int i = 0; i < tableSlots.size(); i++) {
                DurakTableSlot s = tableSlots.get(i);
                if (toRemove.contains(s)) {
                    continue;
                }
                boolean isOpening = validRanks.isEmpty() && i == 0;
                boolean rankLegal = isOpening || validRanks.contains(s.getAttackCard().rank());
                if (!rankLegal && !s.isAttackBluffed()) {
                    toRemove.add(s);
                    changed = true;
                    continue;
                }
                validRanks.add(s.getAttackCard().rank());
                if (s.getDefenseCard() != null) {
                    validRanks.add(s.getDefenseCard().rank());
                }
            }
        } while (changed);

        tableSlots.removeIf(s -> {
            if (!toRemove.contains(s)) {
                return false;
            }
            DurakPlayerSeatState owner = DurakMoveValidator.findPlayer(players, s.getAttackerUuid());
            if (owner != null) {
                owner.getHand().add(s.getAttackCard());
            }
            Card def = s.removeDefenseCard();
            if (def != null) {
                defender.getHand().add(def);
            }
            return true;
        });
    }

    DurakGameEngine.BluffCheckResult pollLastBluffCaught() {
        DurakGameEngine.BluffCheckResult ev = lastBluffCaughtEvent;
        lastBluffCaughtEvent = null;
        return ev;
    }

    void clear() {
        playHistory.clear();
        lastBluffCaughtEvent = null;
    }
}
