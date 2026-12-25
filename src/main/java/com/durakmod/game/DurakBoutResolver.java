package com.durakmod.game;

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

    private final List<TableSlot> lastResolvedBoutSlots = new ArrayList<>();
    private boolean lastResolvedBoutDefenderTook = false;

    void clearLastBout() {
        lastResolvedBoutSlots.clear();
        lastResolvedBoutDefenderTook = false;
    }

    List<TableSlot> getLastResolvedBoutSlots() {
        return lastResolvedBoutSlots;
    }

    boolean wasLastBoutDefenderTook() {
        return lastResolvedBoutDefenderTook;
    }

    void restoreFinalBoutCards(List<TableSlot> tableSlots) {
        tableSlots.clear();
        tableSlots.addAll(lastResolvedBoutSlots);
    }

    AutoFinishOutcome checkAutoFinish(GamePhase phase,
                                      List<PlayerSeatState> matchPlayers,
                                      int mainAttackerIndex,
                                      int defenderIndex,
                                      List<TableSlot> tableSlots,
                                      Set<UUID> passedPlayers,
                                      int maxBoutCards) {
        if (tableSlots.isEmpty()) {
            return AutoFinishOutcome.NONE;
        }
        PlayerSeatState defender = matchPlayers.get(defenderIndex);

        if (phase == GamePhase.ATTACKING && DurakMoveValidator.countUndefended(tableSlots) == 0) {
            boolean bluffedOnTable = DurakMoveValidator.hasBluffedSlot(tableSlots);
            boolean limitHit = !bluffedOnTable && tableSlots.size() >= maxBoutCards;
            boolean defenderEmpty = !bluffedOnTable && defender.getHand().isEmpty();
            boolean allAttackersDone = DurakMoveValidator.allActiveNonDefendersDone(
                    matchPlayers, defenderIndex, mainAttackerIndex, tableSlots, passedPlayers);
            if (limitHit || defenderEmpty || allAttackersDone) {
                return AutoFinishOutcome.BITO;
            }
        } else if (phase == GamePhase.TAKING_THROW_IN) {
            boolean limitHit = tableSlots.size() >= maxBoutCards;
            boolean defenderHandLimitHit = DurakMoveValidator.countUndefended(tableSlots) >= defender.getHand().size();
            boolean allAttackersDone = DurakMoveValidator.allActiveNonDefendersDone(
                    matchPlayers, defenderIndex, mainAttackerIndex, tableSlots, passedPlayers);
            if (limitHit || defenderHandLimitHit || allAttackersDone) {
                return AutoFinishOutcome.DEFENDER_TOOK;
            }
        }
        return AutoFinishOutcome.NONE;
    }

    /**
     * Snapshots the resolved bout, transfers cards to defender hand or counts discarded cards, and clears tableSlots.
     * Returns the number of cards added to the discard pile.
     */
    int applyBoutFinish(boolean defenderTook, PlayerSeatState defender, List<TableSlot> tableSlots) {
        lastResolvedBoutSlots.clear();
        for (TableSlot slot : tableSlots) {
            TableSlot copy = new TableSlot(slot.getAttackCard(), slot.getAttackerUuid());
            if (slot.getDefenseCard() != null) {
                copy.setDefenseCard(slot.getDefenseCard(), false);
            }
            lastResolvedBoutSlots.add(copy);
        }
        lastResolvedBoutDefenderTook = defenderTook;

        int discarded = 0;
        if (defenderTook) {
            for (TableSlot slot : tableSlots) {
                defender.getHand().add(slot.getAttackCard());
                if (slot.getDefenseCard() != null) {
                    defender.getHand().add(slot.getDefenseCard());
                }
            }
        } else {
            for (TableSlot slot : tableSlots) {
                discarded++;
                if (slot.getDefenseCard() != null) {
                    discarded++;
                }
            }
        }
        tableSlots.clear();
        return discarded;
    }

    static StatusLine lobbyStatus(DurakSeatingManager seating) {
        int count = seating.getCurrentlySeated().size();
        if (count < DurakGameEngine.MIN_PLAYERS) {
            return new StatusLine("gui.durakmod.status.lobby_need_players",
                    String.valueOf(count), String.valueOf(DurakGameEngine.MIN_PLAYERS));
        }
        return new StatusLine("gui.durakmod.status.lobby_ready", seating.getLobbyHostName(), "");
    }

    static StatusLine drawingStatus(List<PlayerSeatState> matchPlayers,
                                    UUID currentDrawerUuid,
                                    int deckSize,
                                    int refillTarget) {
        PlayerSeatState drawer = DurakMoveValidator.findPlayer(matchPlayers, currentDrawerUuid);
        if (drawer == null) {
            return null;
        }
        int needed = Math.min(deckSize, Math.max(0, refillTarget - drawer.getHand().size()));
        return new StatusLine("gui.durakmod.status.drawing", drawer.getName(), String.valueOf(needed));
    }

    static StatusLine turnStatus(GamePhase phase,
                                 List<PlayerSeatState> matchPlayers,
                                 int mainAttackerIndex,
                                 int defenderIndex,
                                 List<TableSlot> tableSlots) {
        String attackerName = mainAttackerIndex >= 0 ? matchPlayers.get(mainAttackerIndex).getName() : "";
        String defenderName = defenderIndex >= 0 ? matchPlayers.get(defenderIndex).getName() : "";
        return switch (phase) {
            case ATTACKING -> tableSlots.isEmpty()
                    ? new StatusLine("gui.durakmod.status.attack_open", attackerName, defenderName)
                    : new StatusLine("gui.durakmod.status.attack_throw_in", attackerName, defenderName);
            case DEFENDING -> new StatusLine("gui.durakmod.status.defending", defenderName, "");
            case TAKING_THROW_IN -> new StatusLine("gui.durakmod.status.taking_throw_in", defenderName, "");
            default -> null;
        };
    }
}
