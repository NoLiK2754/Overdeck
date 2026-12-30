package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java 4-phase controller for AI bots physically using the 3D bluff-inspection magnifier:
 * 1) Awareness pause (1.0-2.2s + 0.2s/pair, or 1.5-2.5s after Player->Bot substitution)
 * 2) Pickup & smooth flight to target card (0.6-1.2s, ~10 Hz updates)
 * 3) Thinking pause with micro-oscillation & ~20% decoy hover (0.8-1.8s; FAKE_HOVER drops without clicking)
 * 4) Server-authoritative inspection & return (0.3-0.5s)
 */
final class DurakBotMagnifierController {
    static final int AWARENESS_MIN_TICKS = 20;      // 1.0 s
    static final int AWARENESS_MAX_TICKS = 44;      // 2.2 s
    static final int AWARENESS_PER_PAIR_TICKS = 4;  // 0.2 s
    static final int LOOK_AROUND_MIN_TICKS = 30;    // 1.5 s
    static final int LOOK_AROUND_MAX_TICKS = 50;    // 2.5 s
    static final int FLIGHT_MIN_TICKS = 12;         // 0.6 s
    static final int FLIGHT_MAX_TICKS = 24;         // 1.2 s
    static final int DECOY_MIN_TICKS = 10;          // 0.5 s
    static final int DECOY_MAX_TICKS = 14;          // 0.7 s
    static final int THINK_MIN_TICKS = 16;          // 0.8 s
    static final int THINK_MAX_TICKS = 36;          // 1.8 s
    static final int RETURN_MIN_TICKS = 6;          // 0.3 s
    static final int RETURN_MAX_TICKS = 10;         // 0.5 s
    static final int MAX_HOLD_TICKS = 96;           // 4.8 s safety timeout while holding
    static final int FINAL_ACCEPT_MIN_TICKS = 8;    // 0.4 s natural delay before auto-accept
    static final int FINAL_ACCEPT_MAX_TICKS = 16;   // 0.8 s natural delay before auto-accept
    static final int FINAL_AWARENESS_MIN_TICKS = 8; // 0.4 s quick reaction in FINAL_BLUFF_CHECK
    static final int FINAL_AWARENESS_MAX_TICKS = 20;// 1.0 s quick reaction in FINAL_BLUFF_CHECK
    private static final double DECOY_HOVER_CHANCE = 0.20;

    enum Phase {
        AWARENESS,
        MOVING,
        DECOY_HOVER,
        THINKING,
        RETURNING
    }

    private record EvaluatedTargetKey(int seatIndex, long slotUid, boolean isDefenseCard, int cardId) {
    }

    private record CandidateTarget(int slotIndex, long slotUid, boolean isDefenseCard, Card card, int ownerSeatIndex) {
    }

    static final class BotTask {
        final int seatIndex;
        final UUID botUuid;
        final long targetSlotUid;
        final boolean isDefenseCard;
        final DurakBotBluffEvaluator.EvaluationAction action;
        final boolean isFinalBluffCheck;
        final double bluffCatchChance;
        final float offsetX;
        final float offsetZ;

        Phase phase;
        int phaseTicks;
        int phaseDuration;
        int holdTicks;
        boolean acceptFinalAfterReturn;

        float startX;
        float startZ;
        boolean hasDecoy;
        long decoySlotUid;
        boolean decoyIsDefense;
        int decoyDuration;
        int thinkDuration;
        int returnDuration;

        BotTask(int seatIndex,
                UUID botUuid,
                long targetSlotUid,
                boolean isDefenseCard,
                DurakBotBluffEvaluator.EvaluationAction action,
                boolean isFinalBluffCheck,
                double bluffCatchChance,
                float offsetX,
                float offsetZ,
                int awarenessTicks,
                int flightTicks,
                boolean hasDecoy,
                long decoySlotUid,
                boolean decoyIsDefense,
                int decoyTicks,
                int thinkTicks,
                int returnTicks) {
            this.seatIndex = seatIndex;
            this.botUuid = botUuid;
            this.targetSlotUid = targetSlotUid;
            this.isDefenseCard = isDefenseCard;
            this.action = action;
            this.isFinalBluffCheck = isFinalBluffCheck;
            this.bluffCatchChance = bluffCatchChance;
            this.offsetX = offsetX;
            this.offsetZ = offsetZ;
            this.phase = awarenessTicks > 0 ? Phase.AWARENESS : Phase.MOVING;
            this.phaseTicks = 0;
            this.phaseDuration = awarenessTicks > 0 ? awarenessTicks : flightTicks;
            this.holdTicks = 0;
            this.acceptFinalAfterReturn = false;
            this.startX = DurakMagnifierManager.BASE_X;
            this.startZ = DurakMagnifierManager.BASE_Z;
            this.hasDecoy = hasDecoy;
            this.decoySlotUid = decoySlotUid;
            this.decoyIsDefense = decoyIsDefense;
            this.decoyDuration = decoyTicks;
            this.thinkDuration = thinkTicks;
            this.returnDuration = returnTicks;
        }
    }

    private final Map<Integer, Double> attentionFactorBySeat = new HashMap<>();
    private final Set<EvaluatedTargetKey> evaluatedTargets = new HashSet<>();
    private final Map<Integer, BotTask> activeTasksBySeat = new HashMap<>();
    private final Map<Integer, Integer> lookAroundTicksBySeat = new HashMap<>();
    private final Set<Integer> finalBluffEvaluatedSeats = new HashSet<>();
    private final Map<Integer, Integer> finalBluffAcceptDelayBySeat = new HashMap<>();

    private DurakBotBluffEvaluator.EvaluationAction forcedFinalCheckActionForTest = null;
    private Boolean forcedFinalCheckCatchForTest = null;

    void resetForNewGame() {
        attentionFactorBySeat.clear();
        evaluatedTargets.clear();
        activeTasksBySeat.clear();
        lookAroundTicksBySeat.clear();
        finalBluffEvaluatedSeats.clear();
        finalBluffAcceptDelayBySeat.clear();
    }

    void resetForNewBout() {
        evaluatedTargets.clear();
        activeTasksBySeat.clear();
        lookAroundTicksBySeat.clear();
        finalBluffEvaluatedSeats.clear();
        finalBluffAcceptDelayBySeat.clear();
    }

    void onEnterFinalBluffCheck(DurakMagnifierManager magnifierManager) {
        cancelAll(magnifierManager);
        finalBluffEvaluatedSeats.clear();
        finalBluffAcceptDelayBySeat.clear();
    }

    void setForcedFinalCheckActionForTest(DurakBotBluffEvaluator.EvaluationAction action) {
        this.forcedFinalCheckActionForTest = action;
    }

    void setForcedFinalCheckCatchForTest(Boolean catchOutcome) {
        this.forcedFinalCheckCatchForTest = catchOutcome;
    }

    double getOrCreateAttentionFactor(int seatIndex, Random random) {
        return attentionFactorBySeat.computeIfAbsent(seatIndex,
                k -> DurakBotBluffEvaluator.generateAttentionFactor(random));
    }

    void setAttentionFactorForTest(int seatIndex, double factor) {
        attentionFactorBySeat.put(seatIndex, factor);
    }

    boolean isBotBusy(UUID botUuid) {
        if (botUuid == null) {
            return false;
        }
        for (BotTask task : activeTasksBySeat.values()) {
            if (botUuid.equals(task.botUuid)) {
                return true;
            }
        }
        return false;
    }

    boolean hasActiveTaskForSeat(int seatIndex) {
        return activeTasksBySeat.containsKey(seatIndex);
    }

    boolean hasLookAroundPending(int seatIndex) {
        return lookAroundTicksBySeat.getOrDefault(seatIndex, 0) > 0;
    }

    void onPlayerReplacedByBot(int seatIndex, Random random) {
        activeTasksBySeat.remove(seatIndex);
        evaluatedTargets.removeIf(k -> k.seatIndex() == seatIndex);
        finalBluffEvaluatedSeats.remove(seatIndex);
        finalBluffAcceptDelayBySeat.remove(seatIndex);
        int delay = LOOK_AROUND_MIN_TICKS + random.nextInt(LOOK_AROUND_MAX_TICKS - LOOK_AROUND_MIN_TICKS + 1);
        lookAroundTicksBySeat.put(seatIndex, delay);
    }

    void onBotReplacedByPlayer(int seatIndex, UUID botUuid, DurakMagnifierManager magnifierManager) {
        activeTasksBySeat.remove(seatIndex);
        lookAroundTicksBySeat.remove(seatIndex);
        evaluatedTargets.removeIf(k -> k.seatIndex() == seatIndex);
        finalBluffEvaluatedSeats.remove(seatIndex);
        finalBluffAcceptDelayBySeat.remove(seatIndex);
        if (botUuid != null) {
            magnifierManager.drop(botUuid);
        }
    }

    void cancelAll(DurakMagnifierManager magnifierManager) {
        for (BotTask task : activeTasksBySeat.values()) {
            magnifierManager.drop(task.botUuid);
        }
        activeTasksBySeat.clear();
    }

    /**
     * Advances all bot magnifier cycles by one server tick (50 ms) and evaluates any newly appeared
     * uncovered cards for bots in their zone of responsibility.
     *
     * @return {@code true} if visual/game state changed and should be synced to clients.
     */
    boolean tick(DurakGameEngine engine,
                 DurakMagnifierManager magnifierManager,
                 Random random) {
        DurakGamePhase phase = engine.getPhase();
        boolean activeBout = engine.isBluffEnabled()
                && (phase == DurakGamePhase.ATTACKING
                || phase == DurakGamePhase.DEFENDING
                || phase == DurakGamePhase.TAKING_THROW_IN
                || phase == DurakGamePhase.FINAL_BLUFF_CHECK);

        if (!activeBout) {
            if (!activeTasksBySeat.isEmpty() || !finalBluffAcceptDelayBySeat.isEmpty()) {
                cancelAll(magnifierManager);
                finalBluffEvaluatedSeats.clear();
                finalBluffAcceptDelayBySeat.clear();
                return true;
            }
            return false;
        }

        boolean changed = false;

        // 1. Advance Player->Bot look-around timers
        Set<Integer> justLookedAroundSeats = null;
        if (!lookAroundTicksBySeat.isEmpty()) {
            Iterator<Map.Entry<Integer, Integer>> it = lookAroundTicksBySeat.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, Integer> entry = it.next();
                int left = entry.getValue() - 1;
                if (left <= 0) {
                    if (justLookedAroundSeats == null) {
                        justLookedAroundSeats = new HashSet<>();
                    }
                    justLookedAroundSeats.add(entry.getKey());
                    it.remove();
                } else {
                    entry.setValue(left);
                }
            }
        }

        // 2. Advance existing active tasks
        if (!activeTasksBySeat.isEmpty()) {
            List<Integer> seats = new ArrayList<>(activeTasksBySeat.keySet());
            for (int seatIdx : seats) {
                BotTask task = activeTasksBySeat.get(seatIdx);
                if (task == null) {
                    continue;
                }
                if (advanceTask(engine, magnifierManager, task, random)) {
                    changed = true;
                }
            }
        }

        // 3. Special handling for FINAL_BLUFF_CHECK vs normal bouts
        if (engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
            if (tickFinalBluffCheckBots(engine, magnifierManager, justLookedAroundSeats, random)) {
                changed = true;
            }
            return changed;
        }

        // Normal bout: evaluate newly appeared inspectable cards for idle bots (strictly once per card per bout)
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        List<DurakTableSlot> slots = engine.getTableSlotsView();
        if (!slots.isEmpty()) {
            for (int matchIdx = 0; matchIdx < players.size(); matchIdx++) {
                DurakPlayerSeatState ps = players.get(matchIdx);
                if (!ps.isActive() || !DurakBotRegistry.isBotUuid(ps.getUuid())) {
                    continue;
                }
                int seatIndex = engine.resolveSeatIndex(matchIdx);
                if (activeTasksBySeat.containsKey(seatIndex) || lookAroundTicksBySeat.containsKey(seatIndex)) {
                    continue;
                }
                int remainingAttempts = DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME
                        - magnifierManager.getMissesForSeat(seatIndex);
                if (remainingAttempts <= 0) {
                    continue;
                }
                boolean skipAwareness = justLookedAroundSeats != null && justLookedAroundSeats.contains(seatIndex);
                if (evaluateCandidatesForBot(engine, magnifierManager, matchIdx, seatIndex, ps.getUuid(),
                        remainingAttempts, skipAwareness, random)) {
                    changed = true;
                }
            }
        }

        return changed;
    }

    private boolean tickFinalBluffCheckBots(DurakGameEngine engine,
                                            DurakMagnifierManager magnifierManager,
                                            Set<Integer> justLookedAroundSeats,
                                            Random random) {
        boolean changed = false;
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();

        // Advance scheduled auto-accept delays (~0.4-0.8s)
        if (!finalBluffAcceptDelayBySeat.isEmpty()) {
            List<Integer> delayedSeats = new ArrayList<>(finalBluffAcceptDelayBySeat.keySet());
            for (int seatIdx : delayedSeats) {
                if (engine.getPhase() != DurakGamePhase.FINAL_BLUFF_CHECK) {
                    return changed;
                }
                Integer ticksLeft = finalBluffAcceptDelayBySeat.get(seatIdx);
                if (ticksLeft == null) {
                    continue;
                }
                int next = ticksLeft - 1;
                if (next <= 0) {
                    finalBluffAcceptDelayBySeat.remove(seatIdx);
                    UUID botUuid = findBotUuidAtSeat(engine, players, seatIdx);
                    if (botUuid != null && engine.acceptFinalBluffCheck(botUuid)) {
                        changed = true;
                    }
                } else {
                    finalBluffAcceptDelayBySeat.put(seatIdx, next);
                }
            }
        }

        if (engine.getPhase() != DurakGamePhase.FINAL_BLUFF_CHECK) {
            return changed;
        }

        List<DurakTableSlot> slots = engine.getTableSlotsView();
        int defenderMatchIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
        Suit trumpSuit = engine.getTrumpSuit();

        for (int matchIdx = 0; matchIdx < players.size(); matchIdx++) {
            if (engine.getPhase() != DurakGamePhase.FINAL_BLUFF_CHECK) {
                break;
            }
            DurakPlayerSeatState ps = players.get(matchIdx);
            UUID botUuid = ps.getUuid();
            if (!ps.isActive() || !DurakBotRegistry.isBotUuid(botUuid)) {
                continue;
            }
            if (!engine.canAcceptFinalBluffCheck(botUuid)) {
                continue;
            }
            int seatIndex = engine.resolveSeatIndex(matchIdx);
            if (activeTasksBySeat.containsKey(seatIndex)
                    || finalBluffAcceptDelayBySeat.containsKey(seatIndex)
                    || lookAroundTicksBySeat.containsKey(seatIndex)
                    || finalBluffEvaluatedSeats.contains(seatIndex)) {
                continue;
            }

            finalBluffEvaluatedSeats.add(seatIndex);
            int remainingAttempts = DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME
                    - engine.getMagnifierMissesThisGame(botUuid);
            if (remainingAttempts <= 0) {
                scheduleFinalAutoAccept(seatIndex, random);
                continue;
            }

            boolean isDefender = matchIdx == defenderMatchIdx;
            List<CandidateTarget> allInspectable = collectInspectableTargets(
                    engine, players, slots, matchIdx, seatIndex, botUuid, isDefender);

            // Strict target rule: ONLY consider real uncovered bluff cards (never honest cards).
            CandidateTarget bluffTarget = null;
            DurakBotBluffEvaluator.BluffCategory bluffCategory = null;
            for (CandidateTarget candidate : allInspectable) {
                DurakTableSlot slot = slots.get(candidate.slotIndex());
                boolean isRealBluff;
                DurakBotBluffEvaluator.BluffCategory cat = null;
                if (candidate.isDefenseCard()) {
                    isRealBluff = slot.isDefenseBluffed()
                            || (slot.isDefended() && !DurakMoveValidator.canBeat(slot.getDefenseCard(), slot.getAttackCard(), trumpSuit));
                    if (isRealBluff) {
                        cat = DurakBotBluffEvaluator.classifyDefenseBluff(
                                slot.getAttackCard(), slot.getDefenseCard(), trumpSuit);
                    }
                } else {
                    isRealBluff = slot.isAttackBluffed() && !slot.isDefended() && !slot.isAttackBluffExposed();
                    if (isRealBluff) {
                        Set<Rank> existingRanks = collectExistingTableRanks(slots, candidate.slotIndex());
                        cat = DurakBotBluffEvaluator.classifyThrowInBluff(slot.getAttackCard(), existingRanks);
                    }
                }
                if (isRealBluff) {
                    bluffTarget = candidate;
                    bluffCategory = cat;
                    break;
                }
            }

            if (bluffTarget == null) {
                // No available bluff card -> auto-accept after short natural delay (~0.4-0.8s)
                scheduleFinalAutoAccept(seatIndex, random);
                continue;
            }

            double attentionFactor = getOrCreateAttentionFactor(seatIndex, random);
            int ownerCaughtBluffs = magnifierManager.getCaughtBluffsForSeat(bluffTarget.ownerSeatIndex());

            // Step 1: separate probability for deciding whether to inspect vs FAKE_HOVER vs IGNORE
            DurakBotBluffEvaluator.EvaluationAction action = forcedFinalCheckActionForTest != null
                    ? forcedFinalCheckActionForTest
                    : DurakBotBluffEvaluator.evaluateFinalBluffCheckAction(
                            bluffCategory, slots.size(), ownerCaughtBluffs,
                            remainingAttempts, attentionFactor, engine.getCardsPlayedInRound(), random);

            if (action == DurakBotBluffEvaluator.EvaluationAction.IGNORE) {
                scheduleFinalAutoAccept(seatIndex, random);
                continue;
            }

            // Step 2: separate probability for catching the bluff once inspection finishes
            double catchChance = DurakBotBluffEvaluator.computeBluffCatchChance(
                    bluffCategory, slots.size(), ownerCaughtBluffs, remainingAttempts, attentionFactor);

            boolean skipAwareness = justLookedAroundSeats != null && justLookedAroundSeats.contains(seatIndex);
            int awarenessTicks = skipAwareness ? 0
                    : (FINAL_AWARENESS_MIN_TICKS + random.nextInt(FINAL_AWARENESS_MAX_TICKS - FINAL_AWARENESS_MIN_TICKS + 1));
            int flightTicks = FLIGHT_MIN_TICKS + random.nextInt(FLIGHT_MAX_TICKS - FLIGHT_MIN_TICKS + 1);
            int thinkTicks = THINK_MIN_TICKS + random.nextInt(THINK_MAX_TICKS - THINK_MIN_TICKS + 1);
            int returnTicks = RETURN_MIN_TICKS + random.nextInt(RETURN_MAX_TICKS - RETURN_MIN_TICKS + 1);

            float offX = (random.nextBoolean() ? 1.0F : -1.0F) * (0.02F + random.nextFloat() * 0.01F);
            float offZ = (random.nextBoolean() ? 1.0F : -1.0F) * (0.02F + random.nextFloat() * 0.01F);

            BotTask task = new BotTask(
                    seatIndex, botUuid, bluffTarget.slotUid(), bluffTarget.isDefenseCard(), action,
                    true, catchChance,
                    offX, offZ, awarenessTicks, flightTicks,
                    false, -1L, false, 0, thinkTicks, returnTicks);
            activeTasksBySeat.put(seatIndex, task);

            if (task.phase == Phase.MOVING) {
                if (!engine.toggleMagnifier(botUuid, true)) {
                    activeTasksBySeat.remove(seatIndex);
                    scheduleFinalAutoAccept(seatIndex, random);
                } else {
                    changed = true;
                }
            }
        }
        return changed;
    }

    private void scheduleFinalAutoAccept(int seatIndex, Random random) {
        int delay = FINAL_ACCEPT_MIN_TICKS + random.nextInt(FINAL_ACCEPT_MAX_TICKS - FINAL_ACCEPT_MIN_TICKS + 1);
        finalBluffAcceptDelayBySeat.put(seatIndex, delay);
    }

    private static UUID findBotUuidAtSeat(DurakGameEngine engine, List<DurakPlayerSeatState> players, int seatIndex) {
        for (int i = 0; i < players.size(); i++) {
            DurakPlayerSeatState ps = players.get(i);
            if (ps.isActive() && DurakBotRegistry.isBotUuid(ps.getUuid()) && engine.resolveSeatIndex(i) == seatIndex) {
                return ps.getUuid();
            }
        }
        return null;
    }

    private boolean evaluateCandidatesForBot(DurakGameEngine engine,
                                             DurakMagnifierManager magnifierManager,
                                             int botMatchIdx,
                                             int botSeatIndex,
                                             UUID botUuid,
                                             int remainingAttempts,
                                             boolean skipAwareness,
                                             Random random) {
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        List<DurakTableSlot> slots = engine.getTableSlotsView();
        int defenderMatchIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
        boolean isDefender = botMatchIdx == defenderMatchIdx;
        Suit trumpSuit = engine.getTrumpSuit();
        double attentionFactor = getOrCreateAttentionFactor(botSeatIndex, random);

        List<CandidateTarget> allInspectable = collectInspectableTargets(
                engine, players, slots, botMatchIdx, botSeatIndex, botUuid, isDefender);
        if (allInspectable.isEmpty()) {
            return false;
        }

        for (CandidateTarget candidate : allInspectable) {
            EvaluatedTargetKey key = new EvaluatedTargetKey(
                    botSeatIndex, candidate.slotUid(), candidate.isDefenseCard(), candidate.card().getId());
            if (!evaluatedTargets.add(key)) {
                continue; // Strictly one roll per card per bout!
            }

            DurakTableSlot slot = slots.get(candidate.slotIndex());
            boolean isCoveredAttackBluff = !candidate.isDefenseCard() && slot.isDefended();
            boolean isRealUncoveredBluff;
            DurakBotBluffEvaluator.BluffCategory category = null;

            if (candidate.isDefenseCard()) {
                isRealUncoveredBluff = slot.isDefenseBluffed()
                        || (slot.isDefended() && !DurakMoveValidator.canBeat(slot.getDefenseCard(), slot.getAttackCard(), trumpSuit));
                if (isRealUncoveredBluff) {
                    category = DurakBotBluffEvaluator.classifyDefenseBluff(
                            slot.getAttackCard(), slot.getDefenseCard(), trumpSuit);
                }
            } else {
                isRealUncoveredBluff = slot.isAttackBluffed() && !slot.isDefended() && !slot.isAttackBluffExposed();
                if (isRealUncoveredBluff) {
                    Set<Rank> existingRanks = collectExistingTableRanks(slots, candidate.slotIndex());
                    category = DurakBotBluffEvaluator.classifyThrowInBluff(slot.getAttackCard(), existingRanks);
                }
            }

            int ownerCaughtBluffs = magnifierManager.getCaughtBluffsForSeat(candidate.ownerSeatIndex());
            DurakBotBluffEvaluator.EvaluationAction action = DurakBotBluffEvaluator.evaluateCard(
                    isRealUncoveredBluff,
                    isCoveredAttackBluff,
                    category,
                    slots.size(),
                    ownerCaughtBluffs,
                    remainingAttempts,
                    attentionFactor,
                    engine.getCardsPlayedInRound(),
                    random);

            // Strict target rule: bots never inspect honest cards (only real uncovered bluffs)
            if (!isRealUncoveredBluff && action == DurakBotBluffEvaluator.EvaluationAction.INSPECT) {
                action = DurakBotBluffEvaluator.EvaluationAction.IGNORE;
            }

            if (action == DurakBotBluffEvaluator.EvaluationAction.IGNORE) {
                continue;
            }

            // Schedule 4-phase magnifier task for this bot!
            int awarenessTicks = skipAwareness ? 0
                    : (AWARENESS_MIN_TICKS + random.nextInt(AWARENESS_MAX_TICKS - AWARENESS_MIN_TICKS + 1)
                    + slots.size() * AWARENESS_PER_PAIR_TICKS);
            int flightTicks = FLIGHT_MIN_TICKS + random.nextInt(FLIGHT_MAX_TICKS - FLIGHT_MIN_TICKS + 1);
            int thinkTicks = THINK_MIN_TICKS + random.nextInt(THINK_MAX_TICKS - THINK_MIN_TICKS + 1);
            int returnTicks = RETURN_MIN_TICKS + random.nextInt(RETURN_MAX_TICKS - RETURN_MIN_TICKS + 1);

            boolean hasDecoy = false;
            long decoyUid = -1L;
            boolean decoyDef = false;
            int decoyTicks = 0;
            if (allInspectable.size() > 1 && random.nextDouble() < DECOY_HOVER_CHANCE) {
                List<CandidateTarget> others = new ArrayList<>();
                for (CandidateTarget other : allInspectable) {
                    if (other.slotUid() != candidate.slotUid() || other.isDefenseCard() != candidate.isDefenseCard()) {
                        others.add(other);
                    }
                }
                if (!others.isEmpty()) {
                    CandidateTarget decoy = others.get(random.nextInt(others.size()));
                    hasDecoy = true;
                    decoyUid = decoy.slotUid();
                    decoyDef = decoy.isDefenseCard();
                    decoyTicks = DECOY_MIN_TICKS + random.nextInt(DECOY_MAX_TICKS - DECOY_MIN_TICKS + 1);
                }
            }

            float offX = (random.nextBoolean() ? 1.0F : -1.0F) * (0.02F + random.nextFloat() * 0.01F);
            float offZ = (random.nextBoolean() ? 1.0F : -1.0F) * (0.02F + random.nextFloat() * 0.01F);

            BotTask task = new BotTask(
                    botSeatIndex, botUuid, candidate.slotUid(), candidate.isDefenseCard(), action,
                    false, 1.0,
                    offX, offZ, awarenessTicks, flightTicks,
                    hasDecoy, decoyUid, decoyDef, decoyTicks, thinkTicks, returnTicks);
            activeTasksBySeat.put(botSeatIndex, task);

            if (task.phase == Phase.MOVING) {
                if (!engine.toggleMagnifier(botUuid, true)) {
                    activeTasksBySeat.remove(botSeatIndex);
                    return false;
                }
                return true;
            }
            return false;
        }
        return false;
    }

    private boolean advanceTask(DurakGameEngine engine,
                                DurakMagnifierManager magnifierManager,
                                BotTask task,
                                Random random) {
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(players, task.botUuid);
        if (ps == null || !ps.isActive()) {
            cancelTask(engine, task);
            return true;
        }

        // Check holding timeout safety fuse (~4.8s)
        if (task.phase != Phase.AWARENESS) {
            task.holdTicks++;
            if (task.holdTicks >= MAX_HOLD_TICKS) {
                cancelTask(engine, task);
                return true;
            }
        }

        // Validate target card still exists and is uncovered/inspectable (before RETURNING)
        List<DurakTableSlot> slots = engine.getTableSlotsView();
        int targetSlotIdx = findSlotIndexByUid(slots, task.targetSlotUid);
        if (task.phase != Phase.RETURNING) {
            if (targetSlotIdx < 0) {
                cancelTask(engine, task);
                return task.phase != Phase.AWARENESS;
            }
            DurakTableSlot slot = slots.get(targetSlotIdx);
            if (!task.isDefenseCard && slot.isDefended()) {
                // Target attack card was covered while bot was thinking/moving -> cancel!
                cancelTask(engine, task);
                return task.phase != Phase.AWARENESS;
            }
            if (task.isDefenseCard && !slot.isDefended()) {
                cancelTask(engine, task);
                return task.phase != Phase.AWARENESS;
            }
            int defenderIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
            if (!DurakBluffManager.canInspectCardWithMagnifier(
                    engine.getPhase(), players, defenderIdx, slots, task.botUuid, targetSlotIdx, task.isDefenseCard)) {
                cancelTask(engine, task);
                return task.phase != Phase.AWARENESS;
            }
        }

        task.phaseTicks++;
        boolean changed = false;

        switch (task.phase) {
            case AWARENESS -> {
                if (task.phaseTicks >= task.phaseDuration) {
                    if (!engine.toggleMagnifier(task.botUuid, true)) {
                        activeTasksBySeat.remove(task.seatIndex);
                        return false;
                    }
                    task.phase = task.hasDecoy ? Phase.DECOY_HOVER : Phase.MOVING;
                    task.phaseTicks = 0;
                    task.phaseDuration = task.hasDecoy
                            ? task.decoyDuration
                            : (FLIGHT_MIN_TICKS + random.nextInt(FLIGHT_MAX_TICKS - FLIGHT_MIN_TICKS + 1));
                    task.startX = DurakMagnifierManager.BASE_X;
                    task.startZ = DurakMagnifierManager.BASE_Z;
                    changed = true;
                }
            }
            case DECOY_HOVER -> {
                int decoyIdx = findSlotIndexByUid(slots, task.decoySlotUid);
                if (decoyIdx < 0) {
                    // Decoy disappeared, move directly to real target
                    DurakMagnifierManager.HeldPosition cur = magnifierManager.getHeldPosition(task.botUuid);
                    task.startX = cur != null ? cur.tableX() : DurakMagnifierManager.BASE_X;
                    task.startZ = cur != null ? cur.tableZ() : DurakMagnifierManager.BASE_Z;
                    task.phase = Phase.MOVING;
                    task.phaseTicks = 0;
                    task.phaseDuration = Math.max(8, FLIGHT_MIN_TICKS);
                    break;
                }
                DurakMagnifierManager.HeldPosition decoyCoords =
                        DurakMagnifierManager.computeSlotCardCoords(decoyIdx, slots.size(), task.decoyIsDefense);
                float t = Math.min(1.0F, task.phaseTicks / (float) Math.max(1, task.phaseDuration));
                float ease = t * t * (3.0F - 2.0F * t);
                float curX = task.startX + (decoyCoords.tableX() - task.startX) * ease;
                float curZ = task.startZ + (decoyCoords.tableZ() - task.startZ) * ease;
                if (task.phaseTicks % 2 == 0 || task.phaseTicks >= task.phaseDuration) {
                    if (engine.moveMagnifier(task.botUuid, curX, curZ)) {
                        changed = true;
                    }
                }
                if (task.phaseTicks >= task.phaseDuration) {
                    task.startX = curX;
                    task.startZ = curZ;
                    task.phase = Phase.MOVING;
                    task.phaseTicks = 0;
                    task.phaseDuration = FLIGHT_MIN_TICKS;
                }
            }
            case MOVING -> {
                DurakMagnifierManager.HeldPosition dest =
                        DurakMagnifierManager.computeSlotCardCoords(targetSlotIdx, slots.size(), task.isDefenseCard);
                float goalX = dest.tableX() + task.offsetX;
                float goalZ = dest.tableZ() + task.offsetZ;
                float t = Math.min(1.0F, task.phaseTicks / (float) Math.max(1, task.phaseDuration));
                float ease = t * t * (3.0F - 2.0F * t);
                float curX = task.startX + (goalX - task.startX) * ease;
                float curZ = task.startZ + (goalZ - task.startZ) * ease;
                if (task.phaseTicks % 2 == 0 || task.phaseTicks >= task.phaseDuration) {
                    if (engine.moveMagnifier(task.botUuid, curX, curZ)) {
                        changed = true;
                    }
                }
                if (task.phaseTicks >= task.phaseDuration) {
                    task.phase = Phase.THINKING;
                    task.phaseTicks = 0;
                    task.phaseDuration = task.thinkDuration;
                }
            }
            case THINKING -> {
                DurakMagnifierManager.HeldPosition dest =
                        DurakMagnifierManager.computeSlotCardCoords(targetSlotIdx, slots.size(), task.isDefenseCard);
                float oscX = (float) Math.sin(task.phaseTicks * 0.45) * 0.01F;
                float oscZ = (float) Math.cos(task.phaseTicks * 0.37) * 0.01F;
                if (task.phaseTicks % 2 == 0) {
                    if (engine.moveMagnifier(task.botUuid, dest.tableX() + task.offsetX + oscX,
                            dest.tableZ() + task.offsetZ + oscZ)) {
                        changed = true;
                    }
                }
                if (task.phaseTicks >= task.phaseDuration) {
                    if (task.action == DurakBotBluffEvaluator.EvaluationAction.FAKE_HOVER) {
                        // Drop without clicking — 0 attempts spent!
                        engine.toggleMagnifier(task.botUuid, false);
                        activeTasksBySeat.remove(task.seatIndex);
                        if (task.isFinalBluffCheck && engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                            engine.acceptFinalBluffCheck(task.botUuid);
                        }
                        changed = true;
                    } else if (task.isFinalBluffCheck) {
                        // Separate bluff-catch roll during FINAL_BLUFF_CHECK
                        boolean caught = forcedFinalCheckCatchForTest != null
                                ? forcedFinalCheckCatchForTest
                                : (random.nextDouble() < task.bluffCatchChance);
                        if (caught) {
                            engine.inspectCardWithMagnifier(task.botUuid, targetSlotIdx, task.isDefenseCard);
                        } else {
                            task.acceptFinalAfterReturn = true;
                        }
                        changed = true;
                        if (!engine.isHoldingMagnifier(task.botUuid)) {
                            activeTasksBySeat.remove(task.seatIndex);
                            if (task.acceptFinalAfterReturn && engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                                engine.acceptFinalBluffCheck(task.botUuid);
                            }
                        } else {
                            task.phase = Phase.RETURNING;
                            task.phaseTicks = 0;
                            task.phaseDuration = task.returnDuration;
                        }
                    } else {
                        // Execute standard server inspection
                        engine.inspectCardWithMagnifier(task.botUuid, targetSlotIdx, task.isDefenseCard);
                        changed = true;
                        if (!engine.isHoldingMagnifier(task.botUuid)) {
                            // Auto-dropped on 5th miss
                            activeTasksBySeat.remove(task.seatIndex);
                        } else {
                            task.phase = Phase.RETURNING;
                            task.phaseTicks = 0;
                            task.phaseDuration = task.returnDuration;
                        }
                    }
                }
            }
            case RETURNING -> {
                if (task.phaseTicks >= task.phaseDuration) {
                    engine.toggleMagnifier(task.botUuid, false);
                    activeTasksBySeat.remove(task.seatIndex);
                    if (task.acceptFinalAfterReturn && engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                        engine.acceptFinalBluffCheck(task.botUuid);
                    }
                    changed = true;
                }
            }
        }
        return changed;
    }

    private void cancelTask(DurakGameEngine engine, BotTask task) {
        engine.toggleMagnifier(task.botUuid, false);
        activeTasksBySeat.remove(task.seatIndex);
    }

    private static List<CandidateTarget> collectInspectableTargets(DurakGameEngine engine,
                                                                   List<DurakPlayerSeatState> players,
                                                                   List<DurakTableSlot> slots,
                                                                   int botMatchIdx,
                                                                   int botSeatIndex,
                                                                   UUID botUuid,
                                                                   boolean isDefender) {
        List<CandidateTarget> list = new ArrayList<>();
        int defenderIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
        int defenderSeat = defenderIdx >= 0 ? engine.resolveSeatIndex(defenderIdx) : -1;

        for (int i = 0; i < slots.size(); i++) {
            DurakTableSlot slot = slots.get(i);
            if (isDefender) {
                // Defender inspects UNCOVERED attack/throw-in cards (already covered cards are skipped / 0%)
                if (!slot.isDefended() && !Objects.equals(slot.getAttackerUuid(), botUuid)) {
                    int ownerSeat = slot.getAttackerSeatIndex();
                    if (ownerSeat < 0) {
                        int ownerMatchIdx = DurakMoveValidator.findPlayerIndex(players, slot.getAttackerUuid());
                        ownerSeat = engine.resolveSeatIndex(ownerMatchIdx);
                    }
                    list.add(new CandidateTarget(i, slot.getSlotUid(), false, slot.getAttackCard(), ownerSeat));
                }
            } else {
                // Attacker/throw-in inspects defense cards ONLY on their own pairs
                boolean ownsSlot = botUuid.equals(slot.getAttackerUuid())
                        || (slot.getAttackerSeatIndex() >= 0 && slot.getAttackerSeatIndex() == botSeatIndex);
                if (ownsSlot && slot.isDefended()) {
                    list.add(new CandidateTarget(i, slot.getSlotUid(), true, slot.getDefenseCard(), defenderSeat));
                }
            }
        }
        return list;
    }

    private static Set<Rank> collectExistingTableRanks(List<DurakTableSlot> slots, int excludeSlotIndex) {
        Set<Rank> ranks = new HashSet<>();
        for (int i = 0; i < slots.size(); i++) {
            if (i == excludeSlotIndex) {
                continue;
            }
            DurakTableSlot s = slots.get(i);
            if (s.getAttackCard() != null) {
                ranks.add(s.getAttackCard().rank());
            }
            if (s.getDefenseCard() != null) {
                ranks.add(s.getDefenseCard().rank());
            }
        }
        return ranks;
    }

    private static int findSlotIndexByUid(List<DurakTableSlot> slots, long uid) {
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).getSlotUid() == uid) {
                return i;
            }
        }
        return -1;
    }
}
