package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure static rule validation, seat lookup, first-turn resolution, and epaulet evaluation helpers.
 */
final class DurakMoveValidator {
    static final int MIN_EPOLET_CARDS = 1;
    static final int MAX_EPOLET_CARDS = 4;

    private DurakMoveValidator() {
    }

    static boolean canBeat(Card defense, Card attack, Suit trumpSuit) {
        if (defense.suit() == attack.suit()) {
            return defense.rank().getValue() > attack.rank().getValue();
        }
        return defense.suit() == trumpSuit && attack.suit() != trumpSuit;
    }

    static boolean isSixToTen(Rank rank) {
        int value = rank.getValue();
        return value >= 6 && value <= 10;
    }

    static boolean canCardAttack(DurakGamePhase phase,
                                 List<DurakPlayerSeatState> players,
                                 int mainAttackerIndex,
                                 int defenderIndex,
                                 List<DurakTableSlot> tableSlots,
                                 Set<UUID> passedPlayers,
                                 int maxBoutCards,
                                 int playerIdx,
                                 Card card) {
        return canCardAttack(phase, players, mainAttackerIndex, defenderIndex,
                tableSlots, passedPlayers, maxBoutCards, playerIdx, card, null);
    }

    static boolean canCardAttack(DurakGamePhase phase,
                                 List<DurakPlayerSeatState> players,
                                 int mainAttackerIndex,
                                 int defenderIndex,
                                 List<DurakTableSlot> tableSlots,
                                 Set<UUID> passedPlayers,
                                 int maxBoutCards,
                                 int playerIdx,
                                 Card card,
                                 Rank defenderEpoletTargetRank) {
        return canCardAttack(phase, players, mainAttackerIndex, defenderIndex,
                tableSlots, passedPlayers, maxBoutCards, playerIdx, card, defenderEpoletTargetRank, false);
    }

    static boolean canCardAttack(DurakGamePhase phase,
                                 List<DurakPlayerSeatState> players,
                                 int mainAttackerIndex,
                                 int defenderIndex,
                                 List<DurakTableSlot> tableSlots,
                                 Set<UUID> passedPlayers,
                                 int maxBoutCards,
                                 int playerIdx,
                                 Card card,
                                 Rank defenderEpoletTargetRank,
                                 boolean teamMode2v2) {
        if (playerIdx < 0 || playerIdx >= players.size() || playerIdx == defenderIndex) {
            return false;
        }
        DurakPlayerSeatState player = players.get(playerIdx);
        if (!player.isActive() || !player.getHand().contains(card)) {
            return false;
        }
        DurakPlayerSeatState defender = players.get(defenderIndex);

        if (tableSlots.isEmpty()) {
            return phase == DurakGamePhase.ATTACKING && playerIdx == mainAttackerIndex && !defender.getHand().isEmpty();
        }

        if (phase != DurakGamePhase.ATTACKING && phase != DurakGamePhase.DEFENDING && phase != DurakGamePhase.TAKING_THROW_IN) {
            return false;
        }
        if (passedPlayers.contains(player.getUuid())) {
            return false;
        }
        if (!isThrowInEligible(players, defenderIndex, playerIdx, teamMode2v2)) {
            return false;
        }
        if (tableSlots.size() >= maxBoutCards) {
            return false;
        }
        if (countUndefended(tableSlots) >= defender.getHand().size()) {
            boolean allowEpoletHang = phase == DurakGamePhase.TAKING_THROW_IN
                    && defenderEpoletTargetRank != null
                    && card.rank() == defenderEpoletTargetRank
                    && isEpoletHangTable(tableSlots, defenderEpoletTargetRank);
            if (!allowEpoletHang) {
                return false;
            }
        }

        return isRankOnTable(tableSlots, card.rank());
    }

    static boolean isEpoletHangTable(List<DurakTableSlot> tableSlots, Rank targetRank) {
        if (targetRank == null || tableSlots.isEmpty() || tableSlots.size() >= MAX_EPOLET_CARDS) {
            return false;
        }
        for (DurakTableSlot slot : tableSlots) {
            if (slot.getAttackCard().rank() != targetRank) {
                return false;
            }
        }
        return true;
    }

    static boolean canAnyAttackerHangMoreEpoletCards(List<DurakPlayerSeatState> players,
                                                      int defenderIndex,
                                                      List<DurakTableSlot> tableSlots,
                                                      Set<UUID> passedPlayers,
                                                      Rank targetRank,
                                                      boolean teamMode2v2) {
        if (!isEpoletHangTable(tableSlots, targetRank)) {
            return false;
        }
        for (int i = 0; i < players.size(); i++) {
            if (!isThrowInEligible(players, defenderIndex, i, teamMode2v2)) {
                continue;
            }
            DurakPlayerSeatState ps = players.get(i);
            if (passedPlayers.contains(ps.getUuid())) {
                continue;
            }
            for (Card c : ps.getHand()) {
                if (c.rank() == targetRank) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean canCardTransfer(DurakGameMode mode,
                                   DurakGamePhase phase,
                                   List<DurakPlayerSeatState> players,
                                   int defenderIndex,
                                   List<DurakTableSlot> tableSlots,
                                   int maxBoutCards,
                                   int playerIdx,
                                   Card card) {
        return canCardTransfer(mode, phase, players, defenderIndex, tableSlots, maxBoutCards, playerIdx, card, false);
    }

    static boolean canCardTransfer(DurakGameMode mode,
                                   DurakGamePhase phase,
                                   List<DurakPlayerSeatState> players,
                                   int defenderIndex,
                                   List<DurakTableSlot> tableSlots,
                                   int maxBoutCards,
                                   int playerIdx,
                                   Card card,
                                   boolean teamMode2v2) {
        if (mode != DurakGameMode.PEREVODNOY || phase != DurakGamePhase.DEFENDING) {
            return false;
        }
        if (playerIdx != defenderIndex || tableSlots.isEmpty()) {
            return false;
        }
        DurakPlayerSeatState defender = players.get(playerIdx);
        if (!defender.isActive() || !defender.getHand().contains(card)) {
            return false;
        }
        for (DurakTableSlot slot : tableSlots) {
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
        int nextDefIdx = findNextActiveOpponentIndex(players, defenderIndex, teamMode2v2);
        if (nextDefIdx == -1 || nextDefIdx == defenderIndex) {
            return false;
        }
        DurakPlayerSeatState nextDefender = players.get(nextDefIdx);
        return nextDefender.getHand().size() >= tableSlots.size() + 1;
    }

    static boolean isRankOnTable(List<DurakTableSlot> tableSlots, Rank rank) {
        for (DurakTableSlot slot : tableSlots) {
            if (slot.getAttackCard().rank() == rank) {
                return true;
            }
            if (slot.getDefenseCard() != null && slot.getDefenseCard().rank() == rank) {
                return true;
            }
        }
        return false;
    }

    static int countUndefended(List<DurakTableSlot> tableSlots) {
        int count = 0;
        for (DurakTableSlot slot : tableSlots) {
            if (!slot.isDefended()) {
                count++;
            }
        }
        return count;
    }

    static boolean hasBluffedSlot(List<DurakTableSlot> tableSlots) {
        for (DurakTableSlot slot : tableSlots) {
            if (slot.isBluffed()) {
                return true;
            }
        }
        return false;
    }

    static boolean hasDefenseBluffedSlot(List<DurakTableSlot> tableSlots) {
        for (DurakTableSlot slot : tableSlots) {
            if (slot.isDefenseBluffed()) {
                return true;
            }
        }
        return false;
    }

    static boolean hasAttackBluffedSlot(List<DurakTableSlot> tableSlots) {
        for (DurakTableSlot slot : tableSlots) {
            if (slot.isAttackBluffed()) {
                return true;
            }
        }
        return false;
    }

    static boolean hasUnexposedAttackBluffedSlot(List<DurakTableSlot> tableSlots) {
        for (DurakTableSlot slot : tableSlots) {
            if (slot.isAttackBluffed() && !slot.isAttackBluffExposed()) {
                return true;
            }
        }
        return false;
    }

    static boolean allActiveNonDefendersDone(List<DurakPlayerSeatState> players,
                                             int defenderIndex,
                                             int mainAttackerIndex,
                                             List<DurakTableSlot> tableSlots,
                                             Set<UUID> passedPlayers,
                                             boolean teamMode2v2) {
        boolean defenseBluffedOnTable = hasDefenseBluffedSlot(tableSlots);
        for (int i = 0; i < players.size(); i++) {
            if (!isThrowInEligible(players, defenderIndex, i, teamMode2v2)) {
                continue;
            }
            DurakPlayerSeatState ps = players.get(i);
            if (!ps.isActive() || passedPlayers.contains(ps.getUuid())) {
                continue;
            }
            if (!ps.getHand().isEmpty() || (defenseBluffedOnTable && i == mainAttackerIndex)) {
                return false;
            }
        }
        return true;
    }

    static boolean isThrowInEligible(List<DurakPlayerSeatState> players, int defenderIndex, int playerIdx) {
        return isThrowInEligible(players, defenderIndex, playerIdx, false);
    }

    static boolean isThrowInEligible(List<DurakPlayerSeatState> players, int defenderIndex, int playerIdx, boolean teamMode2v2) {
        if (defenderIndex < 0 || defenderIndex >= players.size()
                || playerIdx < 0 || playerIdx >= players.size()
                || playerIdx == defenderIndex) {
            return false;
        }
        DurakPlayerSeatState player = players.get(playerIdx);
        if (!player.isActive()) {
            return false;
        }
        if (teamMode2v2) {
            int defTeam = players.get(defenderIndex).getTeamIndex();
            int playerTeam = player.getTeamIndex();
            return defTeam >= 0 && playerTeam >= 0 && playerTeam != defTeam;
        }
        int leftNeighbor = findPrevActiveIndex(players, defenderIndex);
        int rightNeighbor = findNextActiveIndex(players, defenderIndex);
        return playerIdx == leftNeighbor || playerIdx == rightNeighbor;
    }

    static int findNextActiveOpponentIndex(List<DurakPlayerSeatState> players, int fromIndex, boolean teamMode2v2) {
        if (!teamMode2v2) {
            return findNextActiveIndex(players, fromIndex);
        }
        int n = players.size();
        if (n == 0 || fromIndex < 0 || fromIndex >= n) {
            return -1;
        }
        int fromTeam = players.get(fromIndex).getTeamIndex();
        for (int step = 1; step <= n; step++) {
            int idx = (fromIndex + step) % n;
            DurakPlayerSeatState ps = players.get(idx);
            if (ps.isActive() && ps.getTeamIndex() != fromTeam) {
                return idx;
            }
        }
        return -1;
    }

    static DurakPlayerSeatState findPlayer(List<DurakPlayerSeatState> players, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        for (DurakPlayerSeatState ps : players) {
            if (ps.getUuid().equals(uuid)) {
                return ps;
            }
        }
        return null;
    }

    static int findPlayerIndex(List<DurakPlayerSeatState> players, UUID uuid) {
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

    static int findNextActiveIndex(List<DurakPlayerSeatState> players, int fromIndex) {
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

    static int findPrevActiveIndex(List<DurakPlayerSeatState> players, int fromIndex) {
        int n = players.size();
        if (n == 0) {
            return -1;
        }
        for (int step = 1; step <= n; step++) {
            int idx = (fromIndex - step + n) % n;
            if (players.get(idx).isActive()) {
                return idx;
            }
        }
        return -1;
    }

    record FirstTurnResult(int attackerIndex, int defenderIndex, Card proofTrumpCard) {
    }

    static FirstTurnResult determineFirstTurn(List<DurakPlayerSeatState> players,
                                              Suit trumpSuit,
                                              Card trumpReferenceCard,
                                              UUID lastLoserUuid,
                                              Random random) {
        int n = players.size();
        if (lastLoserUuid != null) {
            int loserIdx = findPlayerIndex(players, lastLoserUuid);
            if (loserIdx != -1) {
                return new FirstTurnResult(findPrevActiveIndex(players, loserIdx), loserIdx, null);
            }
        }

        boolean pickHighest = isSixToTen(trumpReferenceCard.rank());
        int chosenIdx = -1;
        int bestRankValue = pickHighest ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        Card proofCard = null;

        for (int i = 0; i < n; i++) {
            for (Card c : players.get(i).getHand()) {
                if (c.suit() == trumpSuit) {
                    int val = c.rank().getValue();
                    if ((pickHighest && val > bestRankValue) || (!pickHighest && val < bestRankValue)) {
                        bestRankValue = val;
                        chosenIdx = i;
                        proofCard = c;
                    }
                }
            }
        }

        if (chosenIdx == -1) {
            chosenIdx = random.nextInt(n);
            proofCard = null;
        }

        return new FirstTurnResult(chosenIdx, findNextActiveIndex(players, chosenIdx), proofCard);
    }

    static int evaluateEpolets(boolean deckEmpty,
                               boolean loserWasDefender,
                               List<DurakTableSlot> lastBoutSlots,
                               DurakPlayerSessionStats loserStats) {
        if (!deckEmpty || !loserWasDefender || lastBoutSlots.isEmpty() || loserStats == null) {
            return 0;
        }
        if (loserStats.getEpoletLevel() >= DurakEpoletRank.MAX_LEVEL) {
            return 0;
        }
        Rank targetRank = DurakEpoletRank.fromLevel(loserStats.getEpoletLevel()).getNextTargetRank();
        if (targetRank == null) {
            return 0;
        }
        if (lastBoutSlots.size() < MIN_EPOLET_CARDS || lastBoutSlots.size() > MAX_EPOLET_CARDS) {
            return 0;
        }
        for (DurakTableSlot slot : lastBoutSlots) {
            if (slot.getAttackCard().rank() != targetRank) {
                return 0;
            }
        }
        return loserStats.awardNextEpolet();
    }
}
