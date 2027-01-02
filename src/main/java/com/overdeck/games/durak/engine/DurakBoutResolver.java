package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Rank;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves bout completion, preserves final bout cards for display/epaulet checks, and formats status lines.
 */
final class DurakBoutResolver {
    enum AutoFinishOutcome {
        NONE,
        BITO,
        DEFENDER_TOOK
    }

    record StatusLine(String key, String arg1, String arg2) {
    }

    private final List<DurakTableSlot> lastResolvedBoutSlots = new ArrayList<>();
    private boolean lastResolvedBoutDefenderTook = false;
    private UUID lastResolvedBoutDefenderUuid = null;

    void clearLastBout() {
        lastResolvedBoutSlots.clear();
        lastResolvedBoutDefenderTook = false;
        lastResolvedBoutDefenderUuid = null;
    }

    List<DurakTableSlot> getLastResolvedBoutSlots() {
        return lastResolvedBoutSlots;
    }

    boolean wasLastBoutDefenderTook() {
        return lastResolvedBoutDefenderTook;
    }

    UUID getLastResolvedBoutDefenderUuid() {
        return lastResolvedBoutDefenderUuid;
    }

    void restoreFinalBoutCards(List<DurakTableSlot> tableSlots) {
        tableSlots.clear();
        tableSlots.addAll(lastResolvedBoutSlots);
    }

    AutoFinishOutcome checkAutoFinish(DurakGamePhase phase,
                                      List<DurakPlayerSeatState> matchPlayers,
                                      int mainAttackerIndex,
                                      int defenderIndex,
                                      List<DurakTableSlot> tableSlots,
                                      Set<UUID> passedPlayers,
                                      int maxBoutCards,
                                      Rank defenderEpoletTargetRank,
                                      boolean wouldBitoEndGame,
                                      boolean wouldTakeEndGame,
                                      boolean teamMode2v2) {
        if (tableSlots.isEmpty()) {
            return AutoFinishOutcome.NONE;
        }
        DurakPlayerSeatState defender = matchPlayers.get(defenderIndex);

        if (phase == DurakGamePhase.ATTACKING && DurakMoveValidator.countUndefended(tableSlots) == 0) {
            boolean defenseBluffedOnTable = !wouldBitoEndGame && DurakMoveValidator.hasDefenseBluffedSlot(tableSlots);
            boolean limitHit = !defenseBluffedOnTable && tableSlots.size() >= maxBoutCards;
            boolean defenderEmpty = !defenseBluffedOnTable && defender.getHand().isEmpty();
            boolean allAttackersDone = wouldBitoEndGame
                    ? allActiveNonDefendersEmptyOrPassed(matchPlayers, defenderIndex, passedPlayers, teamMode2v2)
                    : DurakMoveValidator.allActiveNonDefendersDone(
                            matchPlayers, defenderIndex, mainAttackerIndex, tableSlots, passedPlayers, teamMode2v2);
            if (limitHit || defenderEmpty || allAttackersDone) {
                return AutoFinishOutcome.BITO;
            }
        } else if (phase == DurakGamePhase.TAKING_THROW_IN) {
            boolean attackBluffedOnTable = !wouldTakeEndGame && DurakMoveValidator.hasUnexposedAttackBluffedSlot(tableSlots);
            boolean allowMoreEpolets = DurakMoveValidator.canAnyAttackerHangMoreEpoletCards(
                    matchPlayers, defenderIndex, tableSlots, passedPlayers, defenderEpoletTargetRank, teamMode2v2);
            boolean limitHit = !attackBluffedOnTable && tableSlots.size() >= maxBoutCards;
            boolean defenderHandLimitHit = !attackBluffedOnTable
                    && !allowMoreEpolets
                    && DurakMoveValidator.countUndefended(tableSlots) >= defender.getHand().size();
            boolean allAttackersDone = wouldTakeEndGame
                    ? allActiveNonDefendersEmptyOrPassed(matchPlayers, defenderIndex, passedPlayers, teamMode2v2)
                    : DurakMoveValidator.allActiveNonDefendersDone(
                            matchPlayers, defenderIndex, mainAttackerIndex, tableSlots, passedPlayers, teamMode2v2);
            if (limitHit || defenderHandLimitHit || allAttackersDone) {
                return AutoFinishOutcome.DEFENDER_TOOK;
            }
        }
        return AutoFinishOutcome.NONE;
    }

    private static boolean allActiveNonDefendersEmptyOrPassed(List<DurakPlayerSeatState> players,
                                                              int defenderIndex,
                                                              Set<UUID> passedPlayers,
                                                              boolean teamMode2v2) {
        for (int i = 0; i < players.size(); i++) {
            if (!DurakMoveValidator.isThrowInEligible(players, defenderIndex, i, teamMode2v2)) {
                continue;
            }
            DurakPlayerSeatState ps = players.get(i);
            if (!ps.isActive() || passedPlayers.contains(ps.getUuid())) {
                continue;
            }
            if (!ps.getHand().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Snapshots the resolved bout, transfers cards to defender hand or counts discarded cards, and clears tableSlots.
     * Returns the number of cards added to the discard pile.
     */
    int applyBoutFinish(boolean defenderTook, DurakPlayerSeatState defender, List<DurakTableSlot> tableSlots) {
        lastResolvedBoutSlots.clear();
        for (DurakTableSlot slot : tableSlots) {
            DurakTableSlot copy = new DurakTableSlot(slot.getAttackCard(), slot.getAttackerUuid());
            if (slot.getDefenseCard() != null) {
                copy.setDefenseCard(slot.getDefenseCard(), false);
            }
            lastResolvedBoutSlots.add(copy);
        }
        lastResolvedBoutDefenderTook = defenderTook;
        lastResolvedBoutDefenderUuid = defender != null ? defender.getUuid() : null;

        int discarded = 0;
        if (defenderTook) {
            for (DurakTableSlot slot : tableSlots) {
                defender.getHand().add(slot.getAttackCard());
                if (slot.getDefenseCard() != null) {
                    defender.getHand().add(slot.getDefenseCard());
                }
            }
        } else {
            for (DurakTableSlot slot : tableSlots) {
                discarded++;
                if (slot.getDefenseCard() != null) {
                    discarded++;
                }
            }
        }
        tableSlots.clear();
        return discarded;
    }

    static StatusLine lobbyStatus(DurakSeatingManager seating, boolean teamMode2v2) {
        int count = seating.getCurrentlySeated().size();
        if (teamMode2v2) {
            if (count != DurakGameEngine.TEAM_2V2_PLAYERS) {
                return new StatusLine("gui.overdeck.status.lobby_need_exact_players",
                        String.valueOf(count), String.valueOf(DurakGameEngine.TEAM_2V2_PLAYERS));
            }
            return new StatusLine("gui.overdeck.status.lobby_ready", "", "");
        }
        if (count < DurakGameEngine.MIN_PLAYERS) {
            return new StatusLine("gui.overdeck.status.lobby_need_players",
                    String.valueOf(count), String.valueOf(DurakGameEngine.MIN_PLAYERS));
        }
        return new StatusLine("gui.overdeck.status.lobby_ready", "", "");
    }

    static StatusLine drawingStatus(List<DurakPlayerSeatState> matchPlayers,
                                    UUID currentDrawerUuid,
                                    int deckSize,
                                    int refillTarget) {
        DurakPlayerSeatState drawer = DurakMoveValidator.findPlayer(matchPlayers, currentDrawerUuid);
        if (drawer == null) {
            return null;
        }
        return new StatusLine("gui.overdeck.status.drawing", drawer.getName(), "");
    }

    static StatusLine turnStatus(DurakGamePhase phase,
                                 List<DurakPlayerSeatState> matchPlayers,
                                 int mainAttackerIndex,
                                 int defenderIndex,
                                 List<DurakTableSlot> tableSlots) {
        String attackerName = mainAttackerIndex >= 0 ? matchPlayers.get(mainAttackerIndex).getName() : "";
        String defenderName = defenderIndex >= 0 ? matchPlayers.get(defenderIndex).getName() : "";
        return switch (phase) {
            case ATTACKING -> tableSlots.isEmpty()
                    ? new StatusLine("gui.overdeck.status.attack_open", attackerName, defenderName)
                    : new StatusLine("gui.overdeck.status.attack_throw_in", attackerName, defenderName);
            case DEFENDING -> new StatusLine("gui.overdeck.status.defending", defenderName, "");
            case TAKING_THROW_IN -> new StatusLine("gui.overdeck.status.taking_throw_in", defenderName, "");
            case FINAL_BLUFF_CHECK -> new StatusLine("gui.overdeck.status.final_bluff_check", "", "");
            default -> null;
        };
    }
}
