package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure Java tactical AI for Durak (supports both Podkidnoy and Perevodnoy modes).
 */
public final class DurakBotAI {

    public enum DecisionType {
        NONE,
        ATTACK,
        DEFEND,
        TRANSFER,
        TAKE,
        PASS_OR_BITO,
        DRAW,
        INSPECT_BLUFF
    }

    public record Decision(DecisionType type, Card card, int targetSlotIndex) {
        public static final Decision NONE = new Decision(DecisionType.NONE, null, -1);
        public static final Decision TAKE = new Decision(DecisionType.TAKE, null, -1);
        public static final Decision PASS_OR_BITO = new Decision(DecisionType.PASS_OR_BITO, null, -1);
        public static final Decision DRAW = new Decision(DecisionType.DRAW, null, -1);

        public static Decision attack(Card card) {
            return new Decision(DecisionType.ATTACK, card, -1);
        }

        public static Decision defend(Card card, int slotIndex) {
            return new Decision(DecisionType.DEFEND, card, slotIndex);
        }

        public static Decision transfer(Card card) {
            return new Decision(DecisionType.TRANSFER, card, -1);
        }

        public static Decision inspectBluff(int slotIndex) {
            return new Decision(DecisionType.INSPECT_BLUFF, null, slotIndex);
        }
    }

    private DurakBotAI() {
    }

    public static Decision decide(DurakGameEngine engine, UUID botUuid) {
        DurakGamePhase phase = engine.getPhase();
        if (!phase.isInMatch()) {
            return Decision.NONE;
        }

        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        int botIdx = -1;
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).getUuid().equals(botUuid)) {
                botIdx = i;
                break;
            }
        }
        if (botIdx == -1 || !players.get(botIdx).isActive()) {
            return Decision.NONE;
        }

        if (phase == DurakGamePhase.DRAWING) {
            return botUuid.equals(engine.getCurrentDrawerUuid()) ? Decision.DRAW : Decision.NONE;
        }

        DurakPlayerSeatState bot = players.get(botIdx);
        boolean isDefender = botUuid.equals(engine.getDefenderUuid());
        boolean isMainAttacker = botUuid.equals(engine.getMainAttackerUuid());
        Suit trump = engine.getTrumpSuit();
        List<DurakTableSlot> slots = engine.getTableSlotsView();

        // 1. Opening attack (empty table)
        if (phase == DurakGamePhase.ATTACKING && slots.isEmpty()) {
            if (!isMainAttacker || bot.getHand().isEmpty()) {
                return Decision.NONE;
            }
            Card bestLead = chooseOpeningAttack(bot.getHand(), trump, engine.getDeckCount(), engine.getDefenderNextEpoletRank());
            return bestLead != null ? Decision.attack(bestLead) : Decision.NONE;
        }

        // 2. Defending (bot is defender)
        if (phase == DurakGamePhase.DEFENDING && isDefender) {
            return decideDefenseOrTransfer(engine, botIdx, bot, trump, slots);
        }

        // 3. Attacking / throwing in (strictly immediate neighbors of defender)
        if (!isDefender && (phase == DurakGamePhase.ATTACKING || phase == DurakGamePhase.TAKING_THROW_IN)) {
            if (!engine.canPlayerThrowIn(botIdx) || engine.hasPassedThisBout(botUuid)) {
                return Decision.NONE;
            }
            if (bot.getHand().isEmpty()) {
                return (isMainAttacker && !slots.isEmpty()) ? Decision.PASS_OR_BITO : Decision.NONE;
            }
            Card throwIn = chooseThrowInCard(engine, botIdx, bot.getHand(), trump, phase == DurakGamePhase.TAKING_THROW_IN);
            if (throwIn != null) {
                return Decision.attack(throwIn);
            }
            return Decision.PASS_OR_BITO;
        }

        // 4. Optional throw-in while human defender is still defending (only if bot has a cheap matching non-trump and table has room)
        if (!isDefender && phase == DurakGamePhase.DEFENDING && !slots.isEmpty()) {
            // Let defender respond cleanly first to keep gameplay readable
            return Decision.NONE;
        }

        return Decision.NONE;
    }

    private static Card chooseOpeningAttack(List<Card> hand, Suit trump, int deckCount, Rank defenderEpoletRank) {
        if (hand.isEmpty()) {
            return null;
        }
        // Endgame: if all remaining cards (1..4) or at least 2 cards match the defender's next epaulet rank, lead one
        if (deckCount == 0 && defenderEpoletRank != null) {
            List<Card> epoletCards = new ArrayList<>();
            for (Card c : hand) {
                if (c.rank() == defenderEpoletRank) {
                    epoletCards.add(c);
                }
            }
            if (!epoletCards.isEmpty() && (epoletCards.size() == hand.size() || epoletCards.size() >= 2)) {
                return epoletCards.stream()
                        .min(Comparator.comparingInt(c -> c.suit() == trump ? 1 : 0))
                        .orElse(epoletCards.get(0));
            }
        }
        // Count rank frequencies among non-trumps to prefer leading low pairs
        Map<Rank, Integer> nonTrumpFreq = new HashMap<>();
        for (Card c : hand) {
            if (c.suit() != trump) {
                nonTrumpFreq.merge(c.rank(), 1, Integer::sum);
            }
        }

        return hand.stream()
                .min(Comparator.comparingInt((Card c) -> scoreOpeningCard(c, trump, nonTrumpFreq, deckCount)))
                .orElse(hand.get(0));
    }

    private static int scoreOpeningCard(Card c, Suit trump, Map<Rank, Integer> nonTrumpFreq, int deckCount) {
        boolean isTrump = c.suit() == trump;
        int score = c.rank().getValue() * 10;
        if (isTrump) {
            // Strongly avoid leading with trumps while deck still has cards
            score += (deckCount > 0 ? 400 : 120);
        } else {
            int freq = nonTrumpFreq.getOrDefault(c.rank(), 1);
            if (freq >= 2 && c.rank().getValue() <= Rank.TEN.getValue()) {
                score -= 25; // Prefer leading low pairs
            }
        }
        return score;
    }

    private static Decision decideDefenseOrTransfer(
            DurakGameEngine engine,
            int botIdx,
            DurakPlayerSeatState bot,
            Suit trump,
            List<DurakTableSlot> slots
    ) {
        // First check Perevodnoy transfer opportunity
        Card bestTransfer = null;
        int bestTransferScore = Integer.MAX_VALUE;
        for (Card c : bot.getHand()) {
            if (engine.canCardTransfer(botIdx, c)) {
                int cost = cardValueCost(c, trump, engine.getDeckCount());
                // Transferring with a non-trump or low trump is almost always great
                boolean worthTransfer = (c.suit() != trump) || (c.rank().getValue() <= Rank.TEN.getValue()) || slots.size() >= 2;
                if (worthTransfer && cost < bestTransferScore) {
                    bestTransferScore = cost;
                    bestTransfer = c;
                }
            }
        }
        if (bestTransfer != null) {
            return Decision.transfer(bestTransfer);
        }

        // Check whether we can cleanly beat ALL undefended slots on the table
        List<Integer> undefendedIndices = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            if (!slots.get(i).isDefended()) {
                undefendedIndices.add(i);
            }
        }
        if (undefendedIndices.isEmpty()) {
            return Decision.NONE;
        }

        // Sort undefended slots: hardest-to-beat first (trumps first, then highest rank)
        undefendedIndices.sort((a, b) -> {
            Card ca = slots.get(a).getAttackCard();
            Card cb = slots.get(b).getAttackCard();
            boolean aTrump = ca.suit() == trump;
            boolean bTrump = cb.suit() == trump;
            if (aTrump != bTrump) {
                return aTrump ? -1 : 1;
            }
            return Integer.compare(cb.rank().getValue(), ca.rank().getValue());
        });

        // Simulate greedy minimal matching across all undefended slots
        List<Card> available = new ArrayList<>(bot.getHand());
        int firstSlotToDefend = -1;
        Card firstCardToUse = null;
        int highTrumpsSpent = 0;

        for (int slotIdx : undefendedIndices) {
            Card attack = slots.get(slotIdx).getAttackCard();
            Card bestDefense = null;
            int bestCost = Integer.MAX_VALUE;
            for (Card candidate : available) {
                if (DurakMoveValidator.canBeat(candidate, attack, trump)) {
                    int cost = cardValueCost(candidate, trump, engine.getDeckCount());
                    if (cost < bestCost) {
                        bestCost = cost;
                        bestDefense = candidate;
                    }
                }
            }
            if (bestDefense == null) {
                // Cannot beat all cards on table -> take now instead of wasting partial defense cards
                return Decision.TAKE;
            }
            if (bestDefense.suit() == trump && bestDefense.rank().getValue() >= Rank.QUEEN.getValue()) {
                highTrumpsSpent++;
            }
            available.remove(bestDefense);
            if (firstCardToUse == null) {
                firstSlotToDefend = slotIdx;
                firstCardToUse = bestDefense;
            }
        }

        // Tactical conservation: early in game with plenty of deck left, avoid burning 2+ high trumps on a small bout
        if (engine.getDeckCount() >= 10 && highTrumpsSpent >= 2 && slots.size() <= 2 && bot.getHand().size() <= 7) {
            return Decision.TAKE;
        }

        return firstCardToUse != null ? Decision.defend(firstCardToUse, firstSlotToDefend) : Decision.TAKE;
    }

    private static Card chooseThrowInCard(
            DurakGameEngine engine,
            int botIdx,
            List<Card> hand,
            Suit trump,
            boolean defenderIsTaking
    ) {
        int deckCount = engine.getDeckCount();
        Rank defenderEpoletRank = engine.getDefenderNextEpoletRank();
        if (defenderEpoletRank != null && DurakMoveValidator.isEpoletHangTable(engine.getTableSlotsView(), defenderEpoletRank)) {
            Card epoletThrow = null;
            for (Card c : hand) {
                if (c.rank() == defenderEpoletRank && engine.canCardAttack(botIdx, c)) {
                    if (epoletThrow == null || (epoletThrow.suit() == trump && c.suit() != trump)) {
                        epoletThrow = c;
                    }
                }
            }
            if (epoletThrow != null) {
                return epoletThrow;
            }
        }

        Card best = null;
        int bestCost = Integer.MAX_VALUE;

        for (Card c : hand) {
            if (!engine.canCardAttack(botIdx, c)) {
                continue;
            }
            boolean isTrump = c.suit() == trump;
            // Don't waste valuable trumps on throw-ins while deck still has cards
            if (isTrump && deckCount > 0) {
                if (!defenderIsTaking && c.rank().getValue() > Rank.EIGHT.getValue()) {
                    continue;
                }
                if (defenderIsTaking && c.rank().getValue() > Rank.SEVEN.getValue()) {
                    continue;
                }
            }
            // Don't throw high trumps into defender's hand when defender is taking unless it empties our hand in endgame
            if (isTrump && defenderIsTaking && deckCount == 0 && hand.size() > 1 && c.rank().getValue() >= Rank.JACK.getValue()) {
                continue;
            }

            int cost = cardValueCost(c, trump, deckCount);
            if (cost < bestCost) {
                bestCost = cost;
                best = c;
            }
        }
        return best;
    }

    private static int cardValueCost(Card c, Suit trump, int deckCount) {
        int base = c.rank().getValue();
        if (c.suit() == trump) {
            base += (deckCount > 0 ? 100 : 40);
        }
        return base;
    }
}
