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
        lastNormalBoutScanFingerprint = -1;
    }

    void resetForNewBout() {
        evaluatedTargets.clear();
        activeTasksBySeat.clear();
        lookAroundTicksBySeat.clear();
        finalBluffEvaluatedSeats.clear();
        finalBluffAcceptDelayBySeat.clear();
        lastNormalBoutScanFingerprint = -1;
    }

    void onEnterFinalBluffCheck(DurakMagnifierManager magnifierManager) {
        cancelAll(magnifierManager);
        finalBluffEvaluatedSeats.clear();
        finalBluffAcceptDelayBySeat.clear();
        lastNormalBoutScanFingerprint = -1;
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
        lastNormalBoutScanFingerprint = -1;
    }

    void onBotReplacedByPlayer(int seatIndex, UUID botUuid, DurakMagnifierManager magnifierManager) {
        activeTasksBySeat.remove(seatIndex);
        lookAroundTicksBySeat.remove(seatIndex);
        evaluatedTargets.removeIf(k -> k.seatIndex() == seatIndex);
        finalBluffEvaluatedSeats.remove(seatIndex);
        finalBluffAcceptDelayBySeat.remove(seatIndex);
        lastNormalBoutScanFingerprint = -1;
        if (botUuid != null) {
            magnifierManager.drop(botUuid);
        }
    }

    void cancelAll(DurakMagnifierManager magnifierManager) {
        for (BotTask task : activeTasksBySeat.values()) {
            magnifierManager.drop(task.botUuid);
        }
        activeTasksBySeat.clear();
        lastNormalBoutScanFingerprint = -1;
    }

    /**
     * Advances all bot magnifier cycles by one server tick (50 ms) and evaluates any newly appeared
     * uncovered cards for bots in their zone of responsibility.
     *
     * @return {@code true} if visual/game state changed and should be synced to clients.
     */
    private record BluffClassification(boolean isRealUncoveredBluff, DurakBotBluffEvaluator.BluffCategory category) {
    }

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

        Set<Integer> justLookedAroundSeats = advanceLookAroundTimers();
        boolean changed = advanceActiveTasks(engine, magnifierManager, random);

        if (engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
            return tickFinalBluffCheckBots(engine, magnifierManager, justLookedAroundSeats, random) || changed;
        }
        return evaluateIdleBotsForNormalBout(engine, magnifierManager, justLookedAroundSeats, random) || changed;
    }

    private Set<Integer> advanceLookAroundTimers() {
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
        return justLookedAroundSeats;
    }

    private boolean advanceActiveTasks(DurakGameEngine engine, DurakMagnifierManager magnifierManager, Random random) {
        if (activeTasksBySeat.isEmpty()) {
            return false;
        }
        boolean changed = false;
        List<Integer> seats = new ArrayList<>(activeTasksBySeat.keySet());
        for (int seatIdx : seats) {
            BotTask task = activeTasksBySeat.get(seatIdx);
            if (task != null && advanceTask(engine, magnifierManager, task, random)) {
                changed = true;
            }
        }
        return changed;
    }

    private int lastNormalBoutScanFingerprint = -1;

    private static int computeNormalBoutScanFingerprint(List<DurakTableSlot> slots, int activeTaskCount, int playerCount) {
        int cardsOnTable = slots.size();
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).isDefended()) {
                cardsOnTable++;
            }
        }
        return (slots.size() << 16) ^ (cardsOnTable << 8) ^ (activeTaskCount << 4) ^ playerCount;
    }

    private boolean evaluateIdleBotsForNormalBout(DurakGameEngine engine,
                                                  DurakMagnifierManager magnifierManager,
                                                  Set<Integer> justLookedAroundSeats,
                                                  Random random) {
        List<DurakTableSlot> slots = engine.getTableSlotsView();
        if (slots.isEmpty()) {
            lastNormalBoutScanFingerprint = -1;
            return false;
        }
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        int fp = computeNormalBoutScanFingerprint(slots, activeTasksBySeat.size(), players.size());
        if ((justLookedAroundSeats == null || justLookedAroundSeats.isEmpty()) && fp == lastNormalBoutScanFingerprint) {
            return false;
        }
        boolean changed = false;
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
        lastNormalBoutScanFingerprint = computeNormalBoutScanFingerprint(slots, activeTasksBySeat.size(), players.size());
        return changed;
    }

    private boolean tickFinalBluffCheckBots(DurakGameEngine engine,
                                            DurakMagnifierManager magnifierManager,
                                            Set<Integer> justLookedAroundSeats,
                                            Random random) {
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        boolean changed = advanceFinalAutoAcceptDelays(engine, players);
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
            if (!ps.isActive() || !DurakBotRegistry.isBotUuid(botUuid) || !engine.canAcceptFinalBluffCheck(botUuid)) {
                continue;
            }
            int seatIndex = engine.resolveSeatIndex(matchIdx);
            if (activeTasksBySeat.containsKey(seatIndex)
                    || finalBluffAcceptDelayBySeat.containsKey(seatIndex)
                    || lookAroundTicksBySeat.containsKey(seatIndex)
                    || finalBluffEvaluatedSeats.contains(seatIndex)) {
                continue;
            }
            if (evaluateFinalBluffCheckBot(engine, magnifierManager, players, slots, trumpSuit,
                    matchIdx, defenderMatchIdx, seatIndex, botUuid, justLookedAroundSeats, random)) {
                changed = true;
            }
        }
        return changed;
    }

    private boolean advanceFinalAutoAcceptDelays(DurakGameEngine engine, List<DurakPlayerSeatState> players) {
        if (finalBluffAcceptDelayBySeat.isEmpty()) {
            return false;
        }
        boolean changed = false;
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
        return changed;
    }

    private boolean evaluateFinalBluffCheckBot(DurakGameEngine engine,
                                               DurakMagnifierManager magnifierManager,
                                               List<DurakPlayerSeatState> players,
                                               List<DurakTableSlot> slots,
                                               Suit trumpSuit,
                                               int matchIdx,
                                               int defenderMatchIdx,
                                               int seatIndex,
                                               UUID botUuid,
                                               Set<Integer> justLookedAroundSeats,
                                               Random random) {
        finalBluffEvaluatedSeats.add(seatIndex);
        int remainingAttempts = DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME
                - engine.getMagnifierMissesThisGame(botUuid);
        if (remainingAttempts <= 0) {
            scheduleFinalAutoAccept(seatIndex, random);
            return false;
        }

        List<CandidateTarget> allInspectable = collectInspectableTargets(
                engine, players, slots, matchIdx, seatIndex, botUuid, matchIdx == defenderMatchIdx);

        CandidateTarget bluffTarget = null;
        DurakBotBluffEvaluator.BluffCategory bluffCategory = null;
        for (CandidateTarget candidate : allInspectable) {
            BluffClassification cls = classifyCandidateBluff(slots, candidate, trumpSuit);
            if (cls.isRealUncoveredBluff()) {
                bluffTarget = candidate;
                bluffCategory = cls.category();
                break;
            }
        }
        if (bluffTarget == null) {
            scheduleFinalAutoAccept(seatIndex, random);
            return false;
        }

        double attentionFactor = getOrCreateAttentionFactor(seatIndex, random);
        int ownerCaughtBluffs = magnifierManager.getCaughtBluffsForSeat(bluffTarget.ownerSeatIndex());
        DurakBotBluffEvaluator.EvaluationAction action = forcedFinalCheckActionForTest != null
                ? forcedFinalCheckActionForTest
                : DurakBotBluffEvaluator.evaluateFinalBluffCheckAction(
                        bluffCategory, slots.size(), ownerCaughtBluffs,
                        remainingAttempts, attentionFactor, engine.getCardsPlayedInRound(), random);
        if (action == DurakBotBluffEvaluator.EvaluationAction.IGNORE) {
            scheduleFinalAutoAccept(seatIndex, random);
            return false;
        }

        double catchChance = DurakBotBluffEvaluator.computeBluffCatchChance(
                bluffCategory, slots.size(), ownerCaughtBluffs, remainingAttempts, attentionFactor);
        boolean skipAwareness = justLookedAroundSeats != null && justLookedAroundSeats.contains(seatIndex);
        int awarenessTicks = skipAwareness ? 0
                : randomRange(random, FINAL_AWARENESS_MIN_TICKS, FINAL_AWARENESS_MAX_TICKS);

        BotTask task = new BotTask(
                seatIndex, botUuid, bluffTarget.slotUid(), bluffTarget.isDefenseCard(), action,
                true, catchChance,
                randomJitterOffset(random), randomJitterOffset(random), awarenessTicks,
                randomRange(random, FLIGHT_MIN_TICKS, FLIGHT_MAX_TICKS),
                false, -1L, false, 0,
                randomRange(random, THINK_MIN_TICKS, THINK_MAX_TICKS),
                randomRange(random, RETURN_MIN_TICKS, RETURN_MAX_TICKS));
        activeTasksBySeat.put(seatIndex, task);

        if (task.phase == Phase.MOVING) {
            if (!engine.toggleMagnifier(botUuid, true)) {
                activeTasksBySeat.remove(seatIndex);
                scheduleFinalAutoAccept(seatIndex, random);
                return false;
            }
            return true;
        }
        return false;
    }

    private static BluffClassification classifyCandidateBluff(List<DurakTableSlot> slots,
                                                              CandidateTarget candidate,
                                                              Suit trumpSuit) {
        DurakTableSlot slot = slots.get(candidate.slotIndex());
        if (candidate.isDefenseCard()) {
            boolean isBluff = slot.isDefenseBluffed()
                    || (slot.isDefended() && !DurakMoveValidator.canBeat(slot.getDefenseCard(), slot.getAttackCard(), trumpSuit));
            DurakBotBluffEvaluator.BluffCategory cat = isBluff
                    ? DurakBotBluffEvaluator.classifyDefenseBluff(slot.getAttackCard(), slot.getDefenseCard(), trumpSuit)
                    : null;
            return new BluffClassification(isBluff, cat);
        }
        boolean isBluff = slot.isAttackBluffed() && !slot.isDefended() && !slot.isAttackBluffExposed();
        DurakBotBluffEvaluator.BluffCategory cat = isBluff
                ? DurakBotBluffEvaluator.classifyThrowInBluff(slot.getAttackCard(), collectExistingTableRanks(slots, candidate.slotIndex()))
                : null;
        return new BluffClassification(isBluff, cat);
    }

    private static int randomRange(Random random, int minInclusive, int maxInclusive) {
        return minInclusive + random.nextInt(maxInclusive - minInclusive + 1);
    }

    private static float randomJitterOffset(Random random) {
        return (random.nextBoolean() ? 1.0F : -1.0F) * (0.02F + random.nextFloat() * 0.01F);
    }

    private void scheduleFinalAutoAccept(int seatIndex, Random random) {
        finalBluffAcceptDelayBySeat.put(seatIndex, randomRange(random, FINAL_ACCEPT_MIN_TICKS, FINAL_ACCEPT_MAX_TICKS));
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
        Suit trumpSuit = engine.getTrumpSuit();
        double attentionFactor = getOrCreateAttentionFactor(botSeatIndex, random);

        List<CandidateTarget> allInspectable = collectInspectableTargets(
                engine, players, slots, botMatchIdx, botSeatIndex, botUuid, botMatchIdx == defenderMatchIdx);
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
            if (isCoveredAttackBluff) {
                continue;
            }
            BluffClassification cls = classifyCandidateBluff(slots, candidate, trumpSuit);
            if (!cls.isRealUncoveredBluff()) {
                // Strict target rule: bots only check cards that are actually a bluff, never honest cards.
                continue;
            }

            int ownerCaughtBluffs = magnifierManager.getCaughtBluffsForSeat(candidate.ownerSeatIndex());
            DurakBotBluffEvaluator.EvaluationAction action = DurakBotBluffEvaluator.evaluateCard(
                    true,
                    false,
                    cls.category(),
                    slots.size(),
                    ownerCaughtBluffs,
                    remainingAttempts,
                    attentionFactor,
                    engine.getCardsPlayedInRound(),
                    random);

            if (action == DurakBotBluffEvaluator.EvaluationAction.IGNORE) {
                continue;
            }

            double catchChance = DurakBotBluffEvaluator.computeBluffCatchChance(
                    cls.category(), slots.size(), ownerCaughtBluffs, remainingAttempts, attentionFactor);
            return scheduleNormalBoutTask(engine, botSeatIndex, botUuid, candidate,
                    slots.size(), action, catchChance, skipAwareness, random);
        }
        return false;
    }

    private boolean scheduleNormalBoutTask(DurakGameEngine engine,
                                           int botSeatIndex,
                                           UUID botUuid,
                                           CandidateTarget candidate,
                                           int slotCount,
                                           DurakBotBluffEvaluator.EvaluationAction action,
                                           double catchChance,
                                           boolean skipAwareness,
                                           Random random) {
        int awarenessTicks = skipAwareness ? 0
                : (randomRange(random, AWARENESS_MIN_TICKS, AWARENESS_MAX_TICKS) + slotCount * AWARENESS_PER_PAIR_TICKS);

        BotTask task = new BotTask(
                botSeatIndex, botUuid, candidate.slotUid(), candidate.isDefenseCard(), action,
                false, catchChance,
                randomJitterOffset(random), randomJitterOffset(random), awarenessTicks,
                randomRange(random, FLIGHT_MIN_TICKS, FLIGHT_MAX_TICKS),
                false, -1L, false, 0,
                randomRange(random, THINK_MIN_TICKS, THINK_MAX_TICKS),
                randomRange(random, RETURN_MIN_TICKS, RETURN_MAX_TICKS));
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

    private static CandidateTarget pickDecoyTarget(List<CandidateTarget> allInspectable,
                                                   CandidateTarget primary,
                                                   Random random) {
        List<CandidateTarget> others = new ArrayList<>();
        for (CandidateTarget other : allInspectable) {
            if (other.slotUid() != primary.slotUid() || other.isDefenseCard() != primary.isDefenseCard()) {
                others.add(other);
            }
        }
        return others.isEmpty() ? null : others.get(random.nextInt(others.size()));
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

        if (task.phase != Phase.AWARENESS && ++task.holdTicks >= MAX_HOLD_TICKS) {
            cancelTask(engine, task);
            return true;
        }

        List<DurakTableSlot> slots = engine.getTableSlotsView();
        int targetSlotIdx = findSlotIndexByUid(slots, task.targetSlotUid);
        if (task.phase != Phase.RETURNING && !isTaskTargetStillValid(engine, players, slots, task, targetSlotIdx)) {
            cancelTask(engine, task);
            return task.phase != Phase.AWARENESS;
        }

        task.phaseTicks++;
        return switch (task.phase) {
            case AWARENESS -> advanceAwarenessPhase(engine, task, random);
            case DECOY_HOVER -> advanceDecoyPhase(engine, magnifierManager, slots, task);
            case MOVING -> advanceMovingPhase(engine, slots, task, targetSlotIdx);
            case THINKING -> advanceThinkingPhase(engine, slots, task, targetSlotIdx, random);
            case RETURNING -> advanceReturningPhase(engine, task);
        };
    }

    private boolean isTaskTargetStillValid(DurakGameEngine engine,
                                           List<DurakPlayerSeatState> players,
                                           List<DurakTableSlot> slots,
                                           BotTask task,
                                           int targetSlotIdx) {
        if (targetSlotIdx < 0) {
            return false;
        }
        DurakTableSlot slot = slots.get(targetSlotIdx);
        if ((!task.isDefenseCard && slot.isDefended()) || (task.isDefenseCard && !slot.isDefended())) {
            return false;
        }
        int defenderIdx = DurakMoveValidator.findPlayerIndex(players, engine.getDefenderUuid());
        return DurakBluffManager.canInspectCardWithMagnifier(
                engine.getPhase(), players, defenderIdx, slots, task.botUuid, targetSlotIdx, task.isDefenseCard);
    }

    private boolean advanceAwarenessPhase(DurakGameEngine engine, BotTask task, Random random) {
        if (task.phaseTicks < task.phaseDuration) {
            return false;
        }
        if (!engine.toggleMagnifier(task.botUuid, true)) {
            activeTasksBySeat.remove(task.seatIndex);
            return false;
        }
        task.phase = task.hasDecoy ? Phase.DECOY_HOVER : Phase.MOVING;
        task.phaseTicks = 0;
        task.phaseDuration = task.hasDecoy
                ? task.decoyDuration
                : randomRange(random, FLIGHT_MIN_TICKS, FLIGHT_MAX_TICKS);
        task.startX = DurakMagnifierManager.BASE_X;
        task.startZ = DurakMagnifierManager.BASE_Z;
        return true;
    }

    private boolean advanceDecoyPhase(DurakGameEngine engine,
                                      DurakMagnifierManager magnifierManager,
                                      List<DurakTableSlot> slots,
                                      BotTask task) {
        int decoyIdx = findSlotIndexByUid(slots, task.decoySlotUid);
        if (decoyIdx < 0) {
            DurakMagnifierManager.HeldPosition cur = magnifierManager.getHeldPosition(task.botUuid);
            task.startX = cur != null ? cur.tableX() : DurakMagnifierManager.BASE_X;
            task.startZ = cur != null ? cur.tableZ() : DurakMagnifierManager.BASE_Z;
            task.phase = Phase.MOVING;
            task.phaseTicks = 0;
            task.phaseDuration = Math.max(8, FLIGHT_MIN_TICKS);
            return false;
        }
        DurakMagnifierManager.HeldPosition decoyCoords =
                DurakMagnifierManager.computeSlotCardCoords(decoyIdx, slots.size(), task.decoyIsDefense);
        float t = Math.min(1.0F, task.phaseTicks / (float) Math.max(1, task.phaseDuration));
        float ease = t * t * (3.0F - 2.0F * t);
        float curX = task.startX + (decoyCoords.tableX() - task.startX) * ease;
        float curZ = task.startZ + (decoyCoords.tableZ() - task.startZ) * ease;
        boolean changed = (task.phaseTicks % 2 == 0 || task.phaseTicks >= task.phaseDuration)
                && engine.moveMagnifier(task.botUuid, curX, curZ);
        if (task.phaseTicks >= task.phaseDuration) {
            task.startX = curX;
            task.startZ = curZ;
            task.phase = Phase.MOVING;
            task.phaseTicks = 0;
            task.phaseDuration = FLIGHT_MIN_TICKS;
        }
        return changed;
    }

    private boolean advanceMovingPhase(DurakGameEngine engine,
                                       List<DurakTableSlot> slots,
                                       BotTask task,
                                       int targetSlotIdx) {
        DurakMagnifierManager.HeldPosition dest =
                DurakMagnifierManager.computeSlotCardCoords(targetSlotIdx, slots.size(), task.isDefenseCard);
        float goalX = dest.tableX() + task.offsetX;
        float goalZ = dest.tableZ() + task.offsetZ;
        float t = Math.min(1.0F, task.phaseTicks / (float) Math.max(1, task.phaseDuration));
        float ease = t * t * (3.0F - 2.0F * t);
        float curX = task.startX + (goalX - task.startX) * ease;
        float curZ = task.startZ + (goalZ - task.startZ) * ease;
        boolean changed = (task.phaseTicks % 2 == 0 || task.phaseTicks >= task.phaseDuration)
                && engine.moveMagnifier(task.botUuid, curX, curZ);
        if (task.phaseTicks >= task.phaseDuration) {
            task.phase = Phase.THINKING;
            task.phaseTicks = 0;
            task.phaseDuration = task.thinkDuration;
        }
        return changed;
    }

    private boolean advanceThinkingPhase(DurakGameEngine engine,
                                         List<DurakTableSlot> slots,
                                         BotTask task,
                                         int targetSlotIdx,
                                         Random random) {
        DurakMagnifierManager.HeldPosition dest =
                DurakMagnifierManager.computeSlotCardCoords(targetSlotIdx, slots.size(), task.isDefenseCard);
        float oscX = (float) Math.sin(task.phaseTicks * 0.45) * 0.01F;
        float oscZ = (float) Math.cos(task.phaseTicks * 0.37) * 0.01F;
        boolean changed = (task.phaseTicks % 2 == 0)
                && engine.moveMagnifier(task.botUuid, dest.tableX() + task.offsetX + oscX,
                        dest.tableZ() + task.offsetZ + oscZ);
        if (task.phaseTicks < task.phaseDuration) {
            return changed;
        }
        if (task.action == DurakBotBluffEvaluator.EvaluationAction.FAKE_HOVER) {
            engine.toggleMagnifier(task.botUuid, false);
            activeTasksBySeat.remove(task.seatIndex);
            if (task.isFinalBluffCheck && engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
                engine.acceptFinalBluffCheck(task.botUuid);
            }
            return true;
        }
        boolean caught = forcedFinalCheckCatchForTest != null
                ? forcedFinalCheckCatchForTest
                : (random.nextDouble() < task.bluffCatchChance);
        if (caught) {
            engine.inspectCardWithMagnifier(task.botUuid, targetSlotIdx, task.isDefenseCard);
        } else if (task.isFinalBluffCheck) {
            task.acceptFinalAfterReturn = true;
        }
        finishOrReturnTask(engine, task);
        return true;
    }

    private void finishOrReturnTask(DurakGameEngine engine, BotTask task) {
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
    }

    private boolean advanceReturningPhase(DurakGameEngine engine, BotTask task) {
        if (task.phaseTicks < task.phaseDuration) {
            return false;
        }
        engine.toggleMagnifier(task.botUuid, false);
        activeTasksBySeat.remove(task.seatIndex);
        if (task.acceptFinalAfterReturn && engine.getPhase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
            engine.acceptFinalBluffCheck(task.botUuid);
        }
        return true;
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
