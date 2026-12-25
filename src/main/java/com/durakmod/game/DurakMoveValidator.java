package com.durakmod.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure static rule validation, seat lookup, first-turn resolution, and epaulet evaluation helpers.
 */
final class DurakMoveValidator {

    private DurakMoveValidator() {
    }

    static boolean canCardAttack(GamePhase phase,
                                 List<PlayerSeatState> players,
                                 int mainAttackerIndex,
                                 int defenderIndex,
                                 List<TableSlot> tableSlots,
                                 Set<UUID> passedPlayers,
                                 int maxBoutCards,
                                 int playerIdx,
                                 Card card) {
        if (playerIdx < 0 || playerIdx >= players.size() || playerIdx == defenderIndex) {
            return false;
        }
        PlayerSeatState player = players.get(playerIdx);
        if (!player.isActive() || !player.getHand().contains(card)) {
            return false;
        }
        PlayerSeatState defender = players.get(defenderIndex);

        if (tableSlots.isEmpty()) {
            return phase == GamePhase.ATTACKING && playerIdx == mainAttackerIndex && !defender.getHand().isEmpty();
        }

        if (phase != GamePhase.ATTACKING && phase != GamePhase.DEFENDING && phase != GamePhase.TAKING_THROW_IN) {
            return false;
        }
        if (passedPlayers.contains(player.getUuid())) {
            return false;
        }
        if (tableSlots.size() >= maxBoutCards) {
            return false;
        }
        if (countUndefended(tableSlots) >= defender.getHand().size()) {
            return false;
        }

        return isRankOnTable(tableSlots, card.rank());
    }

    static boolean canCardTransfer(GameMode mode,
                                   GamePhase phase,
                                   List<PlayerSeatState> players,
                                   int defenderIndex,
                                   List<TableSlot> tableSlots,
                                   int maxBoutCards,
                                   int playerIdx,
                                   Card card) {
        if (mode != GameMode.PEREVODNOY || phase != GamePhase.DEFENDING) {
            return false;
        }
        if (playerIdx != defenderIndex || tableSlots.isEmpty()) {
            return false;
        }
        PlayerSeatState defender = players.get(playerIdx);
        if (!defender.isActive() || !defender.getHand().contains(card)) {
            return false;
        }
        for (TableSlot slot : tableSlots) {
            if (slot.isDefended()) {
                return false;
            }
        }
        if (tableSlots.size() + 1 > maxBoutCards) {
            return false;
        }
        Rank tableRank = tableSlots.get(0).getAttackCard().rank();
        if (card.rank() != tableRank) {
            return false;
        }
        int nextDefIdx = findNextActiveIndex(players, defenderIndex);
        if (nextDefIdx == -1 || nextDefIdx == defenderIndex) {
            return false;
        }
        PlayerSeatState nextDefender = players.get(nextDefIdx);
        return nextDefender.getHand().size() >= tableSlots.size() + 1;
    }

    static boolean isRankOnTable(List<TableSlot> tableSlots, Rank rank) {
        for (TableSlot slot : tableSlots) {
            if (slot.getAttackCard().rank() == rank) {
                return true;
            }
            if (slot.getDefenseCard() != null && slot.getDefenseCard().rank() == rank) {
                return true;
            }
        }
        return false;
    }

    static int countUndefended(List<TableSlot> tableSlots) {
        int count = 0;
        for (TableSlot slot : tableSlots) {
            if (!slot.isDefended()) {
                count++;
            }
        }
        return count;
    }

    static boolean hasBluffedSlot(List<TableSlot> tableSlots) {
        for (TableSlot slot : tableSlots) {
            if (slot.isBluffed()) {
                return true;
            }
        }
        return false;
    }

    static boolean allActiveNonDefendersDone(List<PlayerSeatState> players,
                                             int defenderIndex,
                                             int mainAttackerIndex,
                                             List<TableSlot> tableSlots,
                                             Set<UUID> passedPlayers) {
        boolean bluffedOnTable = hasBluffedSlot(tableSlots);
        for (int i = 0; i < players.size(); i++) {
            if (i == defenderIndex) {
                continue;
            }
            PlayerSeatState ps = players.get(i);
            if (!ps.isActive() || passedPlayers.contains(ps.getUuid())) {
                continue;
            }
            if (!ps.getHand().isEmpty() || (bluffedOnTable && i == mainAttackerIndex)) {
                return false;
            }
        }
        return true;
    }

    static PlayerSeatState findPlayer(List<PlayerSeatState> players, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        for (PlayerSeatState ps : players) {
            if (ps.getUuid().equals(uuid)) {
                return ps;
            }
        }
        return null;
    }

    static int findPlayerIndex(List<PlayerSeatState> players, UUID uuid) {
        if (uuid == null) {
            return -1;
        }
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).getUuid().equals(uuid)) {
                return i;
            }
        }
        return -1;
    }

    static int findNextActiveIndex(List<PlayerSeatState> players, int fromIndex) {
        int n = players.size();
        if (n == 0) {
            return -1;
        }
        for (int step = 1; step <= n; step++) {
            int idx = (fromIndex + step) % n;
            if (players.get(idx).isActive()) {
                return idx;
            }
        }
        return -1;
    }

    static int[] determineFirstTurn(List<PlayerSeatState> players,
                                    Suit trumpSuit,
                                    Card trumpReferenceCard,
                                    UUID lastLoserUuid,
                                    Random random) {
        int n = players.size();
        if (lastLoserUuid != null) {
            int loserIdx = findPlayerIndex(players, lastLoserUuid);
            if (loserIdx != -1) {
                return new int[]{(loserIdx - 1 + n) % n, loserIdx};
            }
        }

        boolean pickHighest = trumpReferenceCard.rank().isSixToTen();
        int chosenIdx = -1;
        int bestRankValue = pickHighest ? Integer.MIN_VALUE : Integer.MAX_VALUE;

        for (int i = 0; i < n; i++) {
            for (Card c : players.get(i).getHand()) {
                if (c.suit() == trumpSuit) {
                    int val = c.rank().getValue();
                    if ((pickHighest && val > bestRankValue) || (!pickHighest && val < bestRankValue)) {
                        bestRankValue = val;
                        chosenIdx = i;
                    }
                }
            }
        }

        if (chosenIdx == -1) {
            chosenIdx = random.nextInt(n);
        }

        return new int[]{chosenIdx, findNextActiveIndex(players, chosenIdx)};
    }

    static int evaluateEpolets(boolean deckEmpty,
                               boolean defenderTook,
                               List<TableSlot> lastBoutSlots,
                               PlayerSessionStats loserStats) {
        if (!deckEmpty || !defenderTook || lastBoutSlots.isEmpty()) {
            return 0;
        }
        if (loserStats.getEpoletLevel() >= EpoletRank.MAX_LEVEL) {
            return 0;
        }
        Rank targetRank = EpoletRank.fromLevel(loserStats.getEpoletLevel()).getNextTargetRank();
        if (targetRank == null) {
            return 0;
        }
        List<Rank> undefendedRanks = new ArrayList<>();
        for (TableSlot slot : lastBoutSlots) {
            if (!slot.isDefended()) {
                undefendedRanks.add(slot.getAttackCard().rank());
            }
        }
        if (undefendedRanks.size() < 2) {
            return 0;
        }
        for (Rank r : undefendedRanks) {
            if (r != targetRank) {
                return 0;
            }
        }
        return loserStats.awardNextEpolet();
    }
}
