package com.overdeck.core.betting;

import com.overdeck.core.lobby.BotIdentityRegistry;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure Java, server-authoritative betting session manager hosted by a card table.
 * Manages virtual per-table chip bankrolls for both humans and bots, lobby confirmations,
 * strict entry reserves, dynamic in-match penalties, multipliers, and end-of-match payouts.
 */
public final class TableBettingSession {
    private TableBettingConfig config = TableBettingConfig.DEFAULT;
    private final Map<UUID, Integer> balances = new LinkedHashMap<>();
    private final Set<UUID> readyHumans = new HashSet<>();

    private boolean matchActive = false;
    private int currentPot = 0;
    private int matchAnte = 0;
    private final Map<UUID, Integer> roundContributions = new LinkedHashMap<>();
    private int activeMultiplier = 1;
    private String activeMultiplierReasonKey = "";
    private TableBettingSettlement lastSettlement = null;

    public TableBettingConfig getConfig() {
        return config;
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    public boolean isMatchActive() {
        return matchActive;
    }

    public int getCurrentPot() {
        return currentPot;
    }

    public int getMatchAnte() {
        return matchAnte;
    }

    public int getActiveMultiplier() {
        return activeMultiplier;
    }

    public String getActiveMultiplierReasonKey() {
        return activeMultiplierReasonKey;
    }

    public TableBettingSettlement getLastSettlement() {
        return lastSettlement;
    }

    public Map<UUID, Integer> getBalancesView() {
        return Collections.unmodifiableMap(balances);
    }

    public Set<UUID> getReadyHumansView() {
        return Collections.unmodifiableSet(readyHumans);
    }

    public Map<UUID, Integer> getRoundContributionsView() {
        return Collections.unmodifiableMap(roundContributions);
    }

    public int getBalance(UUID participantUuid) {
        if (participantUuid == null) {
            return 0;
        }
        return balances.getOrDefault(participantUuid, config.startingBank());
    }

    public void setBalance(UUID participantUuid, int amount) {
        if (participantUuid != null) {
            balances.put(participantUuid, Math.max(0, amount));
        }
    }

    public boolean isReady(UUID participantUuid, BettingRuleProfile profile) {
        if (participantUuid == null) {
            return false;
        }
        if (!config.enabled()) {
            return true;
        }
        if (!meetsStrictMinimum(participantUuid, profile)) {
            return false;
        }
        if (BotIdentityRegistry.isBotUuid(participantUuid)) {
            return true;
        }
        return readyHumans.contains(participantUuid);
    }

    public int requiredMinimum(BettingRuleProfile profile) {
        if (!config.enabled()) {
            return 0;
        }
        int mult = profile == null ? 1 : Math.max(1, profile.strictReserveMultiplier());
        return config.ante() * mult;
    }

    public boolean meetsStrictMinimum(UUID participantUuid, BettingRuleProfile profile) {
        return getBalance(participantUuid) >= requiredMinimum(profile);
    }

    public boolean hasBankruptParticipant(List<UUID> participants, BettingRuleProfile profile) {
        if (!config.enabled() || participants == null) {
            return false;
        }
        int min = requiredMinimum(profile);
        for (UUID uuid : participants) {
            if (getBalance(uuid) < min) {
                return true;
            }
        }
        return false;
    }

    /**
     * Ensures all currently seated participants (humans and bots) have an initialized bankroll,
     * and prunes lobby ready flags for humans no longer seated.
     */
    public void syncParticipants(List<UUID> participants) {
        if (participants == null) {
            return;
        }
        Set<UUID> seatedSet = new HashSet<>(participants);
        for (UUID uuid : participants) {
            if (uuid != null) {
                balances.putIfAbsent(uuid, config.startingBank());
            }
        }
        if (!matchActive) {
            readyHumans.retainAll(seatedSet);
            // Prune departed players who still sit at the default starting bank so the balance map
            // cannot grow unboundedly over long server lifetimes (and hard-cap inactive overflow).
            int defaultBank = config.startingBank();
            balances.entrySet().removeIf(e -> !seatedSet.contains(e.getKey()) && e.getValue() == defaultBank);
            if (balances.size() > 32) {
                var it = balances.entrySet().iterator();
                while (it.hasNext() && balances.size() > 32) {
                    if (!seatedSet.contains(it.next().getKey())) {
                        it.remove();
                    }
                }
            }
        }
    }

    /**
     * Updates betting settings in the lobby (callable by any seated human).
     * Resets all human ready confirmations so everyone must accept the updated terms.
     */
    public boolean updateConfig(TableBettingConfig newConfig) {
        if (matchActive || newConfig == null || newConfig.equals(this.config)) {
            return false;
        }
        int oldStartingBank = this.config.startingBank();
        this.config = newConfig;
        this.readyHumans.clear();
        if (oldStartingBank != newConfig.startingBank()) {
            for (UUID uuid : List.copyOf(balances.keySet())) {
                balances.put(uuid, newConfig.startingBank());
            }
            this.lastSettlement = null;
        }
        return true;
    }

    /**
     * Clears all human ready confirmations (e.g. when switching games in the lobby).
     */
    public void clearReadyHumans() {
        readyHumans.clear();
    }

    /**
     * Toggles a human player's bet acceptance in the lobby.
     */
    public boolean toggleReady(UUID humanUuid, BettingRuleProfile profile) {
        if (matchActive || humanUuid == null || !config.enabled() || BotIdentityRegistry.isBotUuid(humanUuid)) {
            return false;
        }
        if (readyHumans.contains(humanUuid)) {
            readyHumans.remove(humanUuid);
            return true;
        }
        if (!meetsStrictMinimum(humanUuid, profile)) {
            return false;
        }
        readyHumans.add(humanUuid);
        return true;
    }

    /**
     * Resets every participant's table bankroll back to {@code config.startingBank()}.
     */
    public boolean resetAllBanks(List<UUID> participants) {
        if (matchActive) {
            return false;
        }
        balances.clear();
        if (participants != null) {
            for (UUID uuid : participants) {
                if (uuid != null) {
                    balances.put(uuid, config.startingBank());
                }
            }
        }
        readyHumans.clear();
        lastSettlement = null;
        return true;
    }

    /**
     * Tops up any bankrupt participant (human or bot) whose balance is below the strict minimum
     * back to {@code config.startingBank()}.
     */
    public boolean refillBankrupt(List<UUID> participants, BettingRuleProfile profile) {
        if (matchActive || participants == null) {
            return false;
        }
        int min = requiredMinimum(profile);
        boolean changed = false;
        for (UUID uuid : participants) {
            if (uuid != null && getBalance(uuid) < min) {
                balances.put(uuid, config.startingBank());
                changed = true;
            }
        }
        if (changed) {
            readyHumans.clear();
        }
        return changed;
    }

    /**
     * Returns true when the match is allowed to start under current betting rules.
     */
    public boolean canStartMatch(List<UUID> participants, BettingRuleProfile profile) {
        if (!config.enabled()) {
            return true;
        }
        if (participants == null || participants.isEmpty()) {
            return false;
        }
        int min = requiredMinimum(profile);
        for (UUID uuid : participants) {
            if (uuid == null || getBalance(uuid) < min) {
                return false;
            }
            if (!BotIdentityRegistry.isBotUuid(uuid) && !readyHumans.contains(uuid)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Locks antes from all participants (humans and bots) and begins a betting round.
     */
    public boolean startMatch(List<UUID> participants, BettingRuleProfile profile) {
        if (!config.enabled()) {
            matchActive = false;
            currentPot = 0;
            matchAnte = 0;
            roundContributions.clear();
            activeMultiplier = 1;
            activeMultiplierReasonKey = "";
            return true;
        }
        syncParticipants(participants);
        if (!canStartMatch(participants, profile)) {
            return false;
        }
        matchActive = true;
        matchAnte = config.ante();
        currentPot = 0;
        roundContributions.clear();
        activeMultiplier = 1;
        activeMultiplierReasonKey = "";
        lastSettlement = null;

        for (UUID uuid : participants) {
            int bal = getBalance(uuid);
            balances.put(uuid, bal - matchAnte);
            roundContributions.put(uuid, matchAnte);
            currentPot += matchAnte;
        }
        readyHumans.clear();
        return true;
    }

    /**
     * Starts a subsequent auto-continued round without requiring manual lobby re-confirmation,
     * provided every participant still meets the strict minimum reserve.
     */
    public boolean startAutoContinueMatch(List<UUID> participants, BettingRuleProfile profile) {
        if (!config.enabled()) {
            return startMatch(participants, profile);
        }
        if (participants == null || participants.isEmpty()) {
            return false;
        }
        syncParticipants(participants);
        if (hasBankruptParticipant(participants, profile)) {
            return false;
        }
        for (UUID uuid : participants) {
            if (!BotIdentityRegistry.isBotUuid(uuid)) {
                readyHumans.add(uuid);
            }
        }
        return startMatch(participants, profile);
    }

    /**
     * Transfers bankroll and active round contribution when a seat changes UUID
     * (e.g., substitute bot replacing a disconnected player, or a human taking over a bot seat).
     */
    public void transferParticipant(UUID oldUuid, UUID newUuid) {
        if (oldUuid == null || newUuid == null || oldUuid.equals(newUuid)) {
            return;
        }
        Integer oldBal = balances.remove(oldUuid);
        if (oldBal != null) {
            balances.put(newUuid, oldBal);
        }
        Integer oldContrib = roundContributions.remove(oldUuid);
        if (oldContrib != null) {
            roundContributions.put(newUuid, oldContrib);
        }
        if (readyHumans.remove(oldUuid) && !BotIdentityRegistry.isBotUuid(newUuid)) {
            readyHumans.add(newUuid);
        }
    }

    /**
     * Builds an immutable snapshot for client UI and 3D chip rendering.
     */
    public TableBettingSnapshot buildSnapshot(List<UUID> participants, BettingRuleProfile profile) {
        List<UUID> safeParticipants = participants == null ? List.of() : participants;
        Map<UUID, Integer> visibleBalances = new LinkedHashMap<>();
        for (UUID uuid : safeParticipants) {
            if (uuid != null) {
                visibleBalances.put(uuid, getBalance(uuid));
            }
        }
        for (Map.Entry<UUID, Integer> entry : balances.entrySet()) {
            visibleBalances.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return new TableBettingSnapshot(
                config,
                matchActive,
                currentPot,
                requiredMinimum(profile),
                activeMultiplier,
                activeMultiplierReasonKey,
                canStartMatch(safeParticipants, profile),
                hasBankruptParticipant(safeParticipants, profile),
                visibleBalances,
                readyHumans,
                roundContributions,
                lastSettlement
        );
    }

    /**
     * Applies an in-match dynamic penalty (Devyatka pass, Chest miss).
     * If a player reaches 0 chips in an unusually long round, they stay in the match all-in (capped at 0).
     *
     * @return actual chips deducted and added to the pot
     */
    public int applyDynamicPenalty(UUID actorUuid, int requestedAmount) {
        if (!matchActive || actorUuid == null || requestedAmount <= 0) {
            return 0;
        }
        int available = getBalance(actorUuid);
        int actual = Math.min(available, requestedAmount);
        if (actual <= 0) {
            return 0;
        }
        balances.put(actorUuid, available - actual);
        roundContributions.merge(actorUuid, actual, Integer::sum);
        currentPot += actual;
        return actual;
    }

    /**
     * Updates the live HUD multiplier indicator during a match (e.g. Kozel 60:60 eggs).
     */
    public void setActiveMultiplier(int multiplier, String reasonKey) {
        if (!matchActive) {
            return;
        }
        this.activeMultiplier = Math.max(1, multiplier);
        this.activeMultiplierReasonKey = reasonKey == null ? "" : reasonKey;
    }

    /**
     * Settles the active betting round according to the game's {@link BettingRuleProfile}
     * and {@link TableMatchOutcome}, updating all participant balances.
     */
    public TableBettingSettlement settleMatch(TableMatchOutcome outcome, BettingRuleProfile profile) {
        if (!matchActive) {
            return null;
        }
        BettingRuleProfile effectiveProfile = profile == null ? BettingRuleProfile.DEFAULT : profile;
        TableMatchOutcome effectiveOutcome = outcome == null ? TableMatchOutcome.drawOutcome() : outcome;

        Map<UUID, Integer> payouts = new LinkedHashMap<>();
        for (UUID uuid : roundContributions.keySet()) {
            payouts.put(uuid, 0);
        }

        int appliedMult = Math.max(1, effectiveOutcome.penaltyMultiplier());
        String reasonKey = effectiveOutcome.multiplierReasonKey();

        if (effectiveOutcome.draw()) {
            // Refund exact contributions on draw
            for (Map.Entry<UUID, Integer> entry : roundContributions.entrySet()) {
                payouts.put(entry.getKey(), entry.getValue());
            }
            return finalizeSettlement(payouts, 1, "", true);
        }

        switch (effectiveProfile.payoutMode()) {
            case LOSER_PAYS_WINNERS -> settleLoserPaysWinners(effectiveOutcome, appliedMult, payouts);
            case WINNER_TAKES_ALL -> settleWinnerTakesAll(effectiveOutcome.winnerUuids(), payouts);
            case RANKED_70_30 -> settleRanked7030(effectiveOutcome.rankedOrderUuids(), payouts);
            case TEAM_SPLIT_50_50 -> settleTeamSplit5050(effectiveOutcome, appliedMult, payouts);
        }

        return finalizeSettlement(payouts, appliedMult, reasonKey, false);
    }

    /**
     * Aborts an active match (e.g. server reload or table broken) and refunds all round contributions.
     */
    public void cancelMatchAndRefund() {
        if (!matchActive) {
            return;
        }
        for (Map.Entry<UUID, Integer> entry : roundContributions.entrySet()) {
            balances.merge(entry.getKey(), entry.getValue(), Integer::sum);
        }
        matchActive = false;
        currentPot = 0;
        matchAnte = 0;
        roundContributions.clear();
        activeMultiplier = 1;
        activeMultiplierReasonKey = "";
    }

    /**
     * Restores persisted bankrolls and config (used when loading from NBT).
     */
    public void loadPersistedState(TableBettingConfig persistedConfig, Map<UUID, Integer> persistedBalances) {
        this.config = persistedConfig == null ? TableBettingConfig.DEFAULT : persistedConfig;
        this.balances.clear();
        if (persistedBalances != null) {
            for (Map.Entry<UUID, Integer> e : persistedBalances.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    this.balances.put(e.getKey(), Math.max(0, e.getValue()));
                }
            }
        }
        this.readyHumans.clear();
        this.matchActive = false;
        this.currentPot = 0;
        this.matchAnte = 0;
        this.roundContributions.clear();
        this.activeMultiplier = 1;
        this.activeMultiplierReasonKey = "";
        this.lastSettlement = null;
    }

    // ---- Settlement algorithms ----

    private void settleLoserPaysWinners(TableMatchOutcome outcome, int multiplier, Map<UUID, Integer> payouts) {
        List<UUID> losers = outcome.loserUuids().stream().filter(roundContributions::containsKey).toList();
        List<UUID> winners = outcome.winnerUuids().stream().filter(roundContributions::containsKey).toList();

        if (winners.isEmpty() || losers.isEmpty()) {
            // Fallback: refund everyone if malformed
            for (Map.Entry<UUID, Integer> entry : roundContributions.entrySet()) {
                payouts.put(entry.getKey(), entry.getValue());
            }
            return;
        }

        // Apply ×2 / ×N surcharge on losers (e.g. Durak epolets)
        if (multiplier > 1) {
            int extraPerLoser = (multiplier - 1) * matchAnte;
            for (UUID loser : losers) {
                int bal = getBalance(loser);
                int surcharge = Math.min(bal, extraPerLoser);
                if (surcharge > 0) {
                    balances.put(loser, bal - surcharge);
                    roundContributions.merge(loser, surcharge, Integer::sum);
                    currentPot += surcharge;
                }
            }
        }

        int loserPool = 0;
        for (UUID loser : losers) {
            loserPool += roundContributions.getOrDefault(loser, 0);
        }

        // Every winner gets their own stake back + equal share of the losers' pool
        int share = loserPool / winners.size();
        int remainder = loserPool % winners.size();
        for (int i = 0; i < winners.size(); i++) {
            UUID winner = winners.get(i);
            int ownStake = roundContributions.getOrDefault(winner, 0);
            int bonus = share + (i < remainder ? 1 : 0);
            payouts.put(winner, ownStake + bonus);
        }
    }

    private void settleWinnerTakesAll(List<UUID> rawWinners, Map<UUID, Integer> payouts) {
        List<UUID> winners = rawWinners.stream().filter(roundContributions::containsKey).toList();
        if (winners.isEmpty()) {
            for (Map.Entry<UUID, Integer> entry : roundContributions.entrySet()) {
                payouts.put(entry.getKey(), entry.getValue());
            }
            return;
        }
        int share = currentPot / winners.size();
        int remainder = currentPot % winners.size();
        for (int i = 0; i < winners.size(); i++) {
            payouts.put(winners.get(i), share + (i < remainder ? 1 : 0));
        }
    }

    private void settleRanked7030(List<UUID> rawRanked, Map<UUID, Integer> payouts) {
        List<UUID> ranked = rawRanked.stream().filter(roundContributions::containsKey).toList();
        if (ranked.isEmpty()) {
            for (Map.Entry<UUID, Integer> entry : roundContributions.entrySet()) {
                payouts.put(entry.getKey(), entry.getValue());
            }
            return;
        }
        if (ranked.size() <= 2) {
            payouts.put(ranked.get(0), currentPot);
            return;
        }
        int secondShare = (currentPot * 30) / 100;
        int firstShare = currentPot - secondShare;
        payouts.put(ranked.get(0), firstShare);
        payouts.put(ranked.get(1), secondShare);
    }

    private void settleTeamSplit5050(TableMatchOutcome outcome, int multiplier, Map<UUID, Integer> payouts) {
        List<UUID> winners = outcome.winnerUuids().stream().filter(roundContributions::containsKey).toList();
        List<UUID> losers = outcome.loserUuids().stream().filter(roundContributions::containsKey).toList();

        if (winners.isEmpty()) {
            for (Map.Entry<UUID, Integer> entry : roundContributions.entrySet()) {
                payouts.put(entry.getKey(), entry.getValue());
            }
            return;
        }

        // Apply ×2 / ×4 surcharge on losing team (Kozel eggs / shutout)
        if (multiplier > 1 && !losers.isEmpty()) {
            int extraPerLoser = (multiplier - 1) * matchAnte;
            for (UUID loser : losers) {
                int bal = getBalance(loser);
                int surcharge = Math.min(bal, extraPerLoser);
                if (surcharge > 0) {
                    balances.put(loser, bal - surcharge);
                    roundContributions.merge(loser, surcharge, Integer::sum);
                    currentPot += surcharge;
                }
            }
        }

        int share = currentPot / winners.size();
        int remainder = currentPot % winners.size();
        for (int i = 0; i < winners.size(); i++) {
            payouts.put(winners.get(i), share + (i < remainder ? 1 : 0));
        }
    }

    private TableBettingSettlement finalizeSettlement(Map<UUID, Integer> payouts,
                                                      int appliedMultiplier,
                                                      String reasonKey,
                                                      boolean draw) {
        Map<UUID, Integer> netDeltas = new LinkedHashMap<>();
        for (Map.Entry<UUID, Integer> entry : roundContributions.entrySet()) {
            UUID uuid = entry.getKey();
            int contributed = entry.getValue();
            int payout = payouts.getOrDefault(uuid, 0);
            if (payout > 0) {
                balances.merge(uuid, payout, Integer::sum);
            }
            netDeltas.put(uuid, payout - contributed);
        }

        TableBettingSettlement settlement = new TableBettingSettlement(
                currentPot,
                appliedMultiplier,
                reasonKey,
                draw,
                payouts,
                netDeltas
        );
        this.lastSettlement = settlement;
        this.matchActive = false;
        this.currentPot = 0;
        this.matchAnte = 0;
        this.roundContributions.clear();
        this.activeMultiplier = 1;
        this.activeMultiplierReasonKey = "";
        this.readyHumans.clear();
        return settlement;
    }
}
