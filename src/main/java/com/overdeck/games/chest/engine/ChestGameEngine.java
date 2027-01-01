package com.overdeck.games.chest.engine;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEngine;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure Java, server-authoritative game engine for Russian "Sunduchok" (Chest / Go Fish).
 * Supports 2–6 players/bots clockwise, 36 or 52-card decks, Classic (rank → count → suits)
 * and Simple (rank-only) interrogation modes, optional Lucky Draw extra turn, face-up collected
 * chests, immediate 1-card refill on empty hand while draw pile is non-empty, and fair memory bots.
 */
public final class ChestGameEngine implements TableGameEngine {
    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;
    public static final int MAX_BOTS = 5;
    public static final int STARTING_HAND_SIZE = 4;
    public static final int DEAL_DURATION_TICKS = 14;
    public static final int RESOLVE_RESULT_TICKS = 24;
    public static final int BOT_ACTION_DELAY_TICKS = 22;
    public static final int DEFAULT_CATALOG_INDEX = 3;

    private final Random random;
    private final List<SeatPlayerInfo> humanSeated = new ArrayList<>();
    private final List<SeatPlayerInfo> currentlySeated = new ArrayList<>();
    private int botCount = 0;

    private ChestPhase phase = ChestPhase.LOBBY;
    private ChestPhase phaseBeforePause = ChestPhase.LOBBY;
    private ChestDeckSize deckSize = ChestDeckSize.DECK_36;
    private ChestMode mode = ChestMode.CLASSIC;
    private boolean luckyDrawEnabled = false;
    private int selectedCatalogIndex = DEFAULT_CATALOG_INDEX;

    private final List<Card> drawPile = new ArrayList<>();
    private final List<ChestPlayerSeatState> matchPlayers = new ArrayList<>();
    private final Map<UUID, ChestPlayerSessionStats> sessionStats = new HashMap<>();
    private int roundsPlayed = 0;

    private int activePlayerIndex = -1;
    private int queryTargetIndex = -1;
    private ChestQueryState queryState = ChestQueryState.EMPTY;
    private boolean pendingKeepTurn = false;
    private final List<UUID> winnerUuids = new ArrayList<>();
    private final ChestBotMemory botMemory = new ChestBotMemory();

    private int phaseTimerTicks = 0;
    private final Set<UUID> pausedMissingPlayerUuids = new LinkedHashSet<>();
    private final Set<UUID> pauseReplaceVotes = new HashSet<>();
    private int subBotCounter = 0;

    private String statusKey = "gui.overdeck.status.lobby_waiting";
    private String statusArg1 = "";
    private String statusArg2 = "";
    private final List<TableGameEvent> pendingEvents = new ArrayList<>();
    private final List<UUID> pendingBettingPenaltyActors = new ArrayList<>();
    private boolean persistenceDirty = false;
    private boolean deckShufflePending = false;
    private int autoContinueTicks = 0;

    public ChestGameEngine() {
        this(new SecureRandom());
    }

    public ChestGameEngine(Random random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    // ---- Accessors (for codecs & tests) ----

    public ChestPhase getPhase() { return phase; }
    public void setPhase(ChestPhase phase) { if (phase != null) this.phase = phase; }
    public ChestPhase getPhaseBeforePause() { return phaseBeforePause; }
    public void setPhaseBeforePause(ChestPhase phaseBeforePause) { if (phaseBeforePause != null) this.phaseBeforePause = phaseBeforePause; }
    public ChestDeckSize getDeckSize() { return deckSize; }
    public void setDeckSize(ChestDeckSize deckSize) { if (deckSize != null) this.deckSize = deckSize; }
    public ChestMode getMode() { return mode; }
    public void setMode(ChestMode mode) { if (mode != null) this.mode = mode; }
    public boolean isLuckyDrawEnabled() { return luckyDrawEnabled; }
    public void setLuckyDrawEnabled(boolean luckyDrawEnabled) { this.luckyDrawEnabled = luckyDrawEnabled; }
    public int getSelectedCatalogIndex() { return selectedCatalogIndex; }
    public void setSelectedCatalogIndex(int idx) { this.selectedCatalogIndex = Math.max(0, idx); }
    public int getRoundsPlayed() { return roundsPlayed; }
    public void setRoundsPlayed(int roundsPlayed) { this.roundsPlayed = Math.max(0, roundsPlayed); }
    public List<Card> getMutableDrawPile() { return drawPile; }
    public List<Card> getDrawPileView() { return Collections.unmodifiableList(drawPile); }
    public int getActivePlayerIndex() { return activePlayerIndex; }
    public void setActivePlayerIndex(int idx) { this.activePlayerIndex = idx; }
    public int getQueryTargetIndex() { return queryTargetIndex; }
    public void setQueryTargetIndex(int idx) { this.queryTargetIndex = idx; }
    public ChestQueryState getQueryState() { return queryState; }
    public void setQueryState(ChestQueryState queryState) { this.queryState = queryState != null ? queryState : ChestQueryState.EMPTY; }
    public boolean isPendingKeepTurn() { return pendingKeepTurn; }
    public void setPendingKeepTurn(boolean pendingKeepTurn) { this.pendingKeepTurn = pendingKeepTurn; }
    public int getPhaseTimerTicks() { return phaseTimerTicks; }
    public void setPhaseTimerTicks(int ticks) { this.phaseTimerTicks = Math.max(0, ticks); }
    public List<UUID> getWinnerUuidsView() { return Collections.unmodifiableList(winnerUuids); }
    public List<UUID> getMutableWinnerUuids() { return winnerUuids; }
    public List<ChestPlayerSeatState> getMatchPlayersView() { return Collections.unmodifiableList(matchPlayers); }
    public List<ChestPlayerSeatState> getMutableMatchPlayers() { return matchPlayers; }
    public List<SeatPlayerInfo> getCurrentlySeatedView() { return Collections.unmodifiableList(currentlySeated); }
    public Map<UUID, ChestPlayerSessionStats> getSessionStatsView() { return Collections.unmodifiableMap(sessionStats); }
    public void putSessionStats(UUID uuid, ChestPlayerSessionStats stats) {
        if (uuid != null && stats != null) sessionStats.put(uuid, stats);
    }
    public ChestBotMemory getBotMemory() { return botMemory; }
    public String getStatusKey() { return statusKey; }
    public String getStatusArg1() { return statusArg1; }
    public String getStatusArg2() { return statusArg2; }
    public void setStatusRaw(String key, String arg1, String arg2) { setStatus(key, arg1, arg2); }

    public UUID getActivePlayerUuid() {
        return (activePlayerIndex >= 0 && activePlayerIndex < matchPlayers.size())
                ? matchPlayers.get(activePlayerIndex).getUuid()
                : null;
    }

    public UUID getActiveQueryTargetUuid() {
        if (phase != ChestPhase.GUESS_COUNT && phase != ChestPhase.GUESS_SUITS && phase != ChestPhase.RESOLVE_RESULT) {
            return null;
        }
        return (queryTargetIndex >= 0 && queryTargetIndex < matchPlayers.size())
                ? matchPlayers.get(queryTargetIndex).getUuid()
                : queryState.targetUuid();
    }

    public int getTotalCollectedChests() {
        int sum = 0;
        for (ChestPlayerSeatState ps : matchPlayers) {
            sum += ps.getChestCount();
        }
        return sum;
    }

    // ---- TableGameEngine contract ----

    @Override
    public int getMinPlayers() { return MIN_PLAYERS; }

    @Override
    public int getMaxPlayers() { return MAX_PLAYERS; }

    @Override
    public boolean isInMatch() { return phase.isInMatch(); }

    @Override
    public boolean isFinished() { return phase == ChestPhase.ROUND_END; }

    @Override
    public BettingRuleProfile getBettingProfile(TableBettingConfig config) {
        boolean missPenalty = config != null && config.chestMissPenaltyEnabled();
        return BettingRuleProfile.winnerTakesAll(missPenalty ? 2 : 1, missPenalty);
    }

    @Override
    public boolean isStartMatchAction(TableGameAction action) {
        return action instanceof ChestAction ca && ca.type() == ChestAction.ActionType.START_GAME;
    }

    @Override
    public List<UUID> getBettingParticipantUuids() {
        if (phase == ChestPhase.LOBBY) {
            return currentlySeated.stream().map(SeatPlayerInfo::uuid).toList();
        }
        return matchPlayers.stream().map(ChestPlayerSeatState::getUuid).toList();
    }

    @Override
    public List<UUID> drainPendingBettingPenaltyActors() {
        if (pendingBettingPenaltyActors.isEmpty()) {
            return List.of();
        }
        List<UUID> drained = List.copyOf(pendingBettingPenaltyActors);
        pendingBettingPenaltyActors.clear();
        return drained;
    }

    @Override
    public Optional<TableMatchOutcome> getMatchOutcome() {
        if (phase != ChestPhase.ROUND_END) {
            return Optional.empty();
        }
        if (winnerUuids.isEmpty()) {
            return Optional.of(TableMatchOutcome.drawOutcome());
        }
        return Optional.of(TableMatchOutcome.winnerTakesAll(winnerUuids));
    }

    @Override
    public boolean isLobby() { return phase == ChestPhase.LOBBY; }

    @Override
    public int getAutoContinueTicks() { return autoContinueTicks; }

    @Override
    public void setAutoContinueTicks(int ticks) { this.autoContinueTicks = Math.max(0, ticks); }

    @Override
    public boolean autoContinueNextRound() {
        if (phase != ChestPhase.ROUND_END) return false;
        if (humanSeated.isEmpty() || currentlySeated.size() < MIN_PLAYERS) return false;
        autoContinueTicks = 0;
        return startWithDeck(null);
    }

    @Override
    public boolean forceReturnToLobby() {
        phase = ChestPhase.LOBBY;
        phaseBeforePause = ChestPhase.LOBBY;
        autoContinueTicks = 0;
        matchPlayers.clear();
        sessionStats.clear();
        drawPile.clear();
        botMemory.clear();
        winnerUuids.clear();
        roundsPlayed = 0;
        setLobbyBotCount(0);
        deckSize = ChestDeckSize.DECK_36;
        mode = ChestMode.CLASSIC;
        luckyDrawEnabled = false;
        selectedCatalogIndex = DEFAULT_CATALOG_INDEX;
        activePlayerIndex = -1;
        queryTargetIndex = -1;
        queryState = ChestQueryState.EMPTY;
        pendingKeepTurn = false;
        phaseTimerTicks = 0;
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        setStatus("gui.overdeck.status.lobby_waiting", "", "");
        persistenceDirty = true;
        return true;
    }

    @Override
    public int getLobbyBotCount() { return botCount; }

    @Override
    public void setLobbyBotCount(int count) {
        this.botCount = Math.max(0, Math.min(MAX_BOTS, count));
        rebuildEffectiveSeated();
    }

    @Override
    public boolean selectPreviewCatalogIndex(UUID actorUuid, int index) {
        if (phase != ChestPhase.LOBBY && phase != ChestPhase.ROUND_END) return false;
        if (!canControlTable(actorUuid)) return false;
        int clamped = Math.max(0, index);
        if (this.selectedCatalogIndex == clamped) return false;
        this.selectedCatalogIndex = clamped;
        this.persistenceDirty = true;
        return true;
    }

    @Override
    public boolean canControlTable(UUID actorUuid) {
        if (actorUuid == null || BotIdentityRegistry.isBotUuid(actorUuid)) return false;
        for (SeatPlayerInfo info : humanSeated) {
            if (info.uuid().equals(actorUuid)) return true;
        }
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                if (ps.getUuid().equals(actorUuid)) return true;
            }
        }
        return false;
    }

    private UUID getHostUuid() {
        if (!humanSeated.isEmpty()) return humanSeated.get(0).uuid();
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                return ps.getUuid();
            }
        }
        return null;
    }

    private void rebuildEffectiveSeated() {
        List<SeatPlayerInfo> next = BotIdentityRegistry.buildEffectiveSeats(humanSeated, botCount, MAX_PLAYERS);
        currentlySeated.clear();
        currentlySeated.addAll(next);
    }

    // ---- Seating & Pause Management ----

    @Override
    public boolean syncSeatedPlayers(List<SeatPlayerInfo> seatedClockwise) {
        List<SeatPlayerInfo> clamped = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (SeatPlayerInfo info : seatedClockwise) {
            if (info != null && info.uuid() != null && !BotIdentityRegistry.isBotUuid(info.uuid()) && seen.add(info.uuid())) {
                clamped.add(info);
                if (clamped.size() >= MAX_PLAYERS) break;
            }
        }
        boolean changed = !humanSeated.equals(clamped);
        humanSeated.clear();
        humanSeated.addAll(clamped);

        int maxBotsAllowed = Math.max(0, MAX_PLAYERS - humanSeated.size());
        if (botCount > maxBotsAllowed) {
            botCount = maxBotsAllowed;
            changed = true;
        }
        List<SeatPlayerInfo> prev = new ArrayList<>(currentlySeated);
        rebuildEffectiveSeated();
        if (!prev.equals(currentlySeated)) {
            changed = true;
        }

        if (phase.isActivePlay() || phase == ChestPhase.PAUSED) {
            for (ChestPlayerSeatState ps : matchPlayers) {
                if (!BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                    boolean seatedNow = seen.contains(ps.getUuid());
                    if (seatedNow && ps.isLeftTable()) {
                        ps.setLeftTable(false);
                        pausedMissingPlayerUuids.remove(ps.getUuid());
                        changed = true;
                    }
                }
            }
            if (phase == ChestPhase.PAUSED && pausedMissingPlayerUuids.isEmpty()) {
                pauseReplaceVotes.clear();
                phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : ChestPhase.CHOOSE_QUERY;
                restoreActivePhaseStatus();
                changed = true;
            }
            List<UUID> leftNow = new ArrayList<>();
            for (ChestPlayerSeatState ps : matchPlayers) {
                if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable() && !seen.contains(ps.getUuid())) {
                    leftNow.add(ps.getUuid());
                }
            }
            for (UUID leftId : leftNow) {
                if (handlePlayerLeftMidMatch(leftId)) {
                    changed = true;
                }
                if (!phase.isInMatch()) break;
            }
        }
        return changed;
    }

    @Override
    public boolean notifyPlayerLeft(UUID playerUuid) {
        if (playerUuid == null || BotIdentityRegistry.isBotUuid(playerUuid)) return false;
        boolean removed = humanSeated.removeIf(p -> p.uuid().equals(playerUuid));
        rebuildEffectiveSeated();
        if (phase.isActivePlay() || phase == ChestPhase.PAUSED) {
            if (handlePlayerLeftMidMatch(playerUuid)) {
                return true;
            }
        }
        return removed;
    }

    private boolean handlePlayerLeftMidMatch(UUID playerUuid) {
        ChestPlayerSeatState leaver = findPlayer(playerUuid);
        if (leaver == null || leaver.isLeftTable()) {
            return false;
        }
        leaver.setLeftTable(true);
        pausedMissingPlayerUuids.add(playerUuid);

        int presentHumans = 0;
        int totalHumans = 0;
        int totalBots = 0;
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                totalBots++;
            } else {
                totalHumans++;
                if (!ps.isLeftTable()) {
                    presentHumans++;
                }
            }
        }
        if (presentHumans == 0 && !(totalHumans == 1 && totalBots > 0)) {
            forceReturnToLobby();
            return true;
        }
        if (phase != ChestPhase.PAUSED) {
            phaseBeforePause = phase;
            pauseReplaceVotes.clear();
        }
        phase = ChestPhase.PAUSED;
        setStatus("gui.overdeck.status.paused_player_left", getPausedLeaverNames(), "");
        persistenceDirty = true;
        return true;
    }

    private String getPausedLeaverNames() {
        if (pausedMissingPlayerUuids.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        for (UUID uid : pausedMissingPlayerUuids) {
            ChestPlayerSeatState ps = findPlayer(uid);
            if (ps != null) names.add(ps.getName());
        }
        return String.join(", ", names);
    }

    private void restoreActivePhaseStatus() {
        ChestPlayerSeatState active = getActiveSeat();
        String activeName = active != null ? active.getName() : "";
        switch (phase) {
            case DEALING -> setStatus("gui.overdeck.chest.status.dealing", "", "");
            case CHOOSE_QUERY -> setStatus("gui.overdeck.chest.status.turn", activeName, "");
            case GUESS_COUNT -> setStatus("gui.overdeck.chest.status.guess_count", activeName,
                    queryState.askedRank() != null ? queryState.askedRank().getShortLabel() : "");
            case GUESS_SUITS -> setStatus("gui.overdeck.chest.status.guess_suits", activeName,
                    String.valueOf(queryState.guessedCount()));
            case RESOLVE_RESULT -> updateResolveStatus();
            default -> { }
        }
    }

    // ---- Actions ----

    @Override
    public boolean handleAction(UUID actorUuid, TableGameAction action) {
        if (!(action instanceof ChestAction chest)) return false;
        boolean changed = switch (chest.type()) {
            case CYCLE_DECK_SIZE -> cycleDeckSize(actorUuid);
            case TOGGLE_MODE -> toggleMode(actorUuid);
            case TOGGLE_LUCKY_DRAW -> toggleLuckyDraw(actorUuid);
            case ADD_BOT -> addBot(actorUuid);
            case REMOVE_BOT -> removeBot(actorUuid);
            case START_GAME -> startGame(actorUuid);
            case ASK_RANK -> askRank(actorUuid, chest.valueA(), chest.valueB());
            case GUESS_COUNT -> guessCount(actorUuid, chest.valueA());
            case GUESS_SUITS -> guessSuits(actorUuid, chest.valueA());
            case NEXT_ROUND -> startNextRound(actorUuid);
            case NEW_GAME -> startNewSession(actorUuid);
            case RETURN_TO_LOBBY -> returnToLobby(actorUuid);
            case VOTE_REPLACE_BOT -> voteReplaceBot(actorUuid);
            case ABORT_PAUSED -> abortPaused(actorUuid);
        };
        if (changed) {
            persistenceDirty = true;
        }
        return changed;
    }

    public boolean cycleDeckSize(UUID actorUuid) {
        if ((phase != ChestPhase.LOBBY && phase != ChestPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        deckSize = deckSize.toggle();
        return true;
    }

    public boolean toggleMode(UUID actorUuid) {
        if ((phase != ChestPhase.LOBBY && phase != ChestPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        mode = mode.toggle();
        return true;
    }

    public boolean toggleLuckyDraw(UUID actorUuid) {
        if ((phase != ChestPhase.LOBBY && phase != ChestPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        luckyDrawEnabled = !luckyDrawEnabled;
        return true;
    }

    public boolean addBot(UUID actorUuid) {
        if ((phase != ChestPhase.LOBBY && phase != ChestPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        int maxBotsAllowed = Math.max(0, MAX_PLAYERS - humanSeated.size());
        if (botCount >= maxBotsAllowed || botCount >= MAX_BOTS) return false;
        botCount++;
        rebuildEffectiveSeated();
        return true;
    }

    public boolean removeBot(UUID actorUuid) {
        if ((phase != ChestPhase.LOBBY && phase != ChestPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        if (botCount <= 0) return false;
        botCount--;
        rebuildEffectiveSeated();
        return true;
    }

    public boolean startGame(UUID actorUuid) {
        if (phase != ChestPhase.LOBBY && phase != ChestPhase.ROUND_END) return false;
        if (!canControlTable(actorUuid)) return false;
        return startWithDeck(null);
    }

    public boolean startNextRound(UUID actorUuid) {
        if (phase != ChestPhase.ROUND_END || !canControlTable(actorUuid)) return false;
        return startWithDeck(null);
    }

    public boolean startNewSession(UUID actorUuid) {
        if (!canControlTable(actorUuid)) return false;
        sessionStats.clear();
        roundsPlayed = 0;
        return startWithDeck(null);
    }

    public boolean returnToLobby(UUID actorUuid) {
        if (!canControlTable(actorUuid)) return false;
        return forceReturnToLobby();
    }

    /**
     * Starts a match with a freshly shuffled deck or a deterministic preset deck (for tests).
     * Deals 4 cards per player clockwise and leaves the remainder in the center draw pile.
     */
    public boolean startWithDeck(List<Card> presetDeck) {
        if (currentlySeated.size() < MIN_PLAYERS || currentlySeated.size() > MAX_PLAYERS) {
            return false;
        }
        if (presetDeck == null && humanSeated.isEmpty()) {
            return false;
        }

        List<Card> deck = presetDeck != null ? new ArrayList<>(presetDeck) : deckSize.buildShuffledDeck(random);
        if (deck.size() != deckSize.getCardCount()) {
            return false;
        }

        matchPlayers.clear();
        drawPile.clear();
        botMemory.clear();
        winnerUuids.clear();
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        autoContinueTicks = 0;
        queryTargetIndex = -1;
        queryState = ChestQueryState.EMPTY;
        pendingKeepTurn = false;

        for (SeatPlayerInfo info : currentlySeated) {
            matchPlayers.add(new ChestPlayerSeatState(info.uuid(), info.name(), info.chairSlotIndex()));
        }

        int cursor = 0;
        for (int round = 0; round < STARTING_HAND_SIZE; round++) {
            for (ChestPlayerSeatState ps : matchPlayers) {
                ps.getHand().add(deck.get(cursor++));
            }
        }
        while (cursor < deck.size()) {
            drawPile.add(deck.get(cursor++));
        }

        // Check if anyone was dealt a complete 4-of-a-kind chest immediately (rank stays private)
        for (ChestPlayerSeatState ps : matchPlayers) {
            resolveChestsAndRefill(ps, false, null);
        }

        int starter = Math.floorMod(roundsPlayed, matchPlayers.size());
        activePlayerIndex = findFirstSeatWithCardsFrom(starter);
        if (activePlayerIndex < 0 || isMatchComplete()) {
            finishRound();
            return true;
        }

        phase = ChestPhase.DEALING;
        phaseTimerTicks = DEAL_DURATION_TICKS;
        deckShufflePending = true;
        setStatus("gui.overdeck.chest.status.dealing", "", "");
        persistenceDirty = true;
        return true;
    }

    // ---- Core Interrogation Rules ----

    public boolean askRank(UUID actorUuid, int targetSeatIndex, int rankOrdinal) {
        if (phase != ChestPhase.CHOOSE_QUERY || actorUuid == null) return false;
        ChestPlayerSeatState active = getActiveSeat();
        if (active == null || !active.getUuid().equals(actorUuid)) return false;

        if (targetSeatIndex < 0 || targetSeatIndex >= matchPlayers.size() || targetSeatIndex == activePlayerIndex) {
            return false;
        }
        ChestPlayerSeatState target = matchPlayers.get(targetSeatIndex);
        if (target.getHand().isEmpty()) {
            return false;
        }

        Rank askedRank;
        try {
            askedRank = Rank.fromOrdinal(rankOrdinal);
        } catch (IllegalArgumentException ex) {
            return false;
        }
        if (!active.hasRank(askedRank)) {
            return false;
        }

        botMemory.onRankAsked(active.getUuid(), askedRank);

        if (!target.hasRank(askedRank)) {
            botMemory.onTargetDeniedRank(target.getUuid(), askedRank);
            pendingEvents.add(new ChestEvent(
                    ChestEvent.EventType.QUERY_MISSED,
                    active.getUuid(), target.getUuid(),
                    ChestTurnOutcome.MISS_NO_RANK.ordinal(), askedRank.ordinal()
            ));
            handleMissAndDraw(active, target, targetSeatIndex, askedRank, 0, 0, ChestTurnOutcome.MISS_NO_RANK);
            return true;
        }

        botMemory.onTargetConfirmedHasRank(target.getUuid(), askedRank);

        if (mode == ChestMode.SIMPLE) {
            int count = target.countRank(askedRank);
            int mask = target.getSuitMaskForRank(askedRank);
            handleSuccessfulTransfer(active, target, targetSeatIndex, askedRank, count, mask);
            return true;
        }

        // Classic mode: target confirms having the rank → proceed to GUESS_COUNT
        queryTargetIndex = targetSeatIndex;
        queryState = new ChestQueryState(
                active.getUuid(), active.getName(),
                target.getUuid(), target.getName(),
                askedRank, 0, 0, 0,
                ChestTurnOutcome.ASKED_HAS_RANK,
                false, null
        );
        pendingEvents.add(new ChestEvent(
                ChestEvent.EventType.RANK_CONFIRMED,
                active.getUuid(), target.getUuid(),
                askedRank.ordinal(), 0
        ));
        phase = ChestPhase.GUESS_COUNT;
        setStatus("gui.overdeck.chest.status.guess_count", active.getName(), askedRank.getShortLabel());
        return true;
    }

    public boolean guessCount(UUID actorUuid, int guessedCount) {
        if (phase != ChestPhase.GUESS_COUNT || actorUuid == null) return false;
        ChestPlayerSeatState active = getActiveSeat();
        if (active == null || !active.getUuid().equals(actorUuid)) return false;
        if (queryTargetIndex < 0 || queryTargetIndex >= matchPlayers.size()) return false;
        ChestPlayerSeatState target = matchPlayers.get(queryTargetIndex);
        Rank askedRank = queryState.askedRank();
        if (askedRank == null) return false;

        int maxValid = computeMaxValidGuessCount(active, target, askedRank);
        if (guessedCount < 1 || guessedCount > maxValid) {
            return false;
        }

        int actualCount = target.countRank(askedRank);
        if (guessedCount != actualCount) {
            pendingEvents.add(new ChestEvent(
                    ChestEvent.EventType.QUERY_MISSED,
                    active.getUuid(), target.getUuid(),
                    ChestTurnOutcome.MISS_WRONG_COUNT.ordinal(), askedRank.ordinal()
            ));
            handleMissAndDraw(active, target, queryTargetIndex, askedRank, guessedCount, 0, ChestTurnOutcome.MISS_WRONG_COUNT);
            return true;
        }

        botMemory.onTargetConfirmedCount(target.getUuid(), askedRank, guessedCount);
        pendingEvents.add(new ChestEvent(
                ChestEvent.EventType.COUNT_CONFIRMED,
                active.getUuid(), target.getUuid(),
                askedRank.ordinal(), guessedCount
        ));
        queryState = new ChestQueryState(
                active.getUuid(), active.getName(),
                target.getUuid(), target.getName(),
                askedRank, guessedCount, 0, 0,
                ChestTurnOutcome.COUNT_CONFIRMED,
                false, null
        );
        phase = ChestPhase.GUESS_SUITS;
        setStatus("gui.overdeck.chest.status.guess_suits", active.getName(), String.valueOf(guessedCount));
        return true;
    }

    public boolean guessSuits(UUID actorUuid, int suitMask) {
        if (phase != ChestPhase.GUESS_SUITS || actorUuid == null) return false;
        ChestPlayerSeatState active = getActiveSeat();
        if (active == null || !active.getUuid().equals(actorUuid)) return false;
        if (queryTargetIndex < 0 || queryTargetIndex >= matchPlayers.size()) return false;
        ChestPlayerSeatState target = matchPlayers.get(queryTargetIndex);
        Rank askedRank = queryState.askedRank();
        int guessedCount = queryState.guessedCount();
        if (askedRank == null || guessedCount < 1) return false;

        if (suitMask <= 0 || (suitMask & ~0xF) != 0) return false;
        if (Integer.bitCount(suitMask) != guessedCount) return false;
        // Cannot guess suits that the active player already holds for this rank
        if ((suitMask & active.getSuitMaskForRank(askedRank)) != 0) return false;

        int actualSuitMask = target.getSuitMaskForRank(askedRank);
        if (suitMask == actualSuitMask) {
            handleSuccessfulTransfer(active, target, queryTargetIndex, askedRank, guessedCount, suitMask);
            return true;
        }

        botMemory.onTargetRejectedSuits(target.getUuid(), askedRank, suitMask);
        pendingEvents.add(new ChestEvent(
                ChestEvent.EventType.QUERY_MISSED,
                active.getUuid(), target.getUuid(),
                ChestTurnOutcome.MISS_WRONG_SUITS.ordinal(), askedRank.ordinal()
        ));
        handleMissAndDraw(active, target, queryTargetIndex, askedRank, guessedCount, suitMask, ChestTurnOutcome.MISS_WRONG_SUITS);
        return true;
    }

    private void handleSuccessfulTransfer(
            ChestPlayerSeatState active,
            ChestPlayerSeatState target,
            int targetIdx,
            Rank askedRank,
            int guessedCount,
            int suitMask
    ) {
        List<Card> transferred = target.removeCardsOfRank(askedRank);
        active.getHand().addAll(transferred);
        botMemory.onCardsTransferred(active.getUuid(), target.getUuid(), askedRank);

        pendingEvents.add(new ChestEvent(
                ChestEvent.EventType.CARDS_TRANSFERRED,
                active.getUuid(), target.getUuid(),
                askedRank.ordinal(), transferred.size()
        ));

        Rank chestFromActive = resolveChestsAndRefill(active, true, askedRank);
        Rank chestFromTarget = resolveChestsAndRefill(target, true, null);

        boolean chestCollected = chestFromActive != null || chestFromTarget != null;
        UUID reportedChestCollector = chestFromActive != null ? active.getUuid()
                : (chestFromTarget != null ? target.getUuid() : null);

        active.recordQuestion(new ChestQuestionRecord(
                target.getName(), askedRank, guessedCount, suitMask, ChestTurnOutcome.HIT_TRANSFER
        ));

        queryTargetIndex = targetIdx;
        queryState = new ChestQueryState(
                active.getUuid(), active.getName(),
                target.getUuid(), target.getName(),
                askedRank, guessedCount, suitMask, transferred.size(),
                ChestTurnOutcome.HIT_TRANSFER,
                chestCollected, reportedChestCollector
        );
        pendingKeepTurn = true;
        phase = ChestPhase.RESOLVE_RESULT;
        phaseTimerTicks = RESOLVE_RESULT_TICKS;
        updateResolveStatus();
    }

    private void handleMissAndDraw(
            ChestPlayerSeatState active,
            ChestPlayerSeatState target,
            int targetIdx,
            Rank askedRank,
            int guessedCount,
            int suitMask,
            ChestTurnOutcome missOutcome
    ) {
        boolean luckyBonus = false;
        if (!drawPile.isEmpty()) {
            Card drawn = drawPile.remove(0);
            active.getHand().add(drawn);
            luckyBonus = luckyDrawEnabled && drawn.rank() == askedRank;
            if (luckyBonus) {
                botMemory.onRankAsked(active.getUuid(), drawn.rank());
                pendingEvents.add(new ChestEvent(
                        ChestEvent.EventType.DECK_DRAWN,
                        active.getUuid(), null,
                        drawn.rank().ordinal(), 1
                ));
            } else {
                botMemory.onPlayerDrewFromDeck(active.getUuid());
                pendingEvents.add(new ChestEvent(
                        ChestEvent.EventType.DECK_DRAWN,
                        active.getUuid(), null,
                        -1, 0
                ));
            }
        }

        Rank chestRank = resolveChestsAndRefill(active, true, luckyBonus ? askedRank : null);
        if (!luckyBonus) {
            pendingBettingPenaltyActors.add(active.getUuid());
        }
        ChestTurnOutcome finalOutcome = luckyBonus ? ChestTurnOutcome.LUCKY_DRAW_BONUS : missOutcome;

        active.recordQuestion(new ChestQuestionRecord(
                target.getName(), askedRank, guessedCount, suitMask, finalOutcome
        ));

        queryTargetIndex = targetIdx;
        queryState = new ChestQueryState(
                active.getUuid(), active.getName(),
                target.getUuid(), target.getName(),
                askedRank, guessedCount, suitMask, 0,
                finalOutcome,
                chestRank != null, chestRank != null ? active.getUuid() : null
        );
        pendingKeepTurn = luckyBonus;
        phase = ChestPhase.RESOLVE_RESULT;
        phaseTimerTicks = RESOLVE_RESULT_TICKS;
        updateResolveStatus();
    }

    /**
     * Collects any complete 4-of-a-kind chests in {@code seat}'s hand and immediately draws 1 card
     * if the hand becomes empty while {@link #drawPile} is non-empty.
     * Chest rank is NEVER leaked in public events; bot memory is only notified if the completed rank
     * was publicly deducible (e.g. just transferred or lucky-drawn).
     *
     * @return the last collected chest rank (or {@code null} if none was collected).
     */
    private Rank resolveChestsAndRefill(ChestPlayerSeatState seat, boolean emitDrawEvents, Rank publicDeducedRank) {
        Rank lastCollected = null;
        boolean progress = true;
        while (progress) {
            progress = false;
            Map<Rank, Integer> counts = new EnumMap<>(Rank.class);
            for (Card c : seat.getHand()) {
                counts.merge(c.rank(), 1, Integer::sum);
            }
            for (Map.Entry<Rank, Integer> entry : counts.entrySet()) {
                if (entry.getValue() == 4) {
                    Rank r = entry.getKey();
                    seat.removeCardsOfRank(r);
                    seat.getCollectedChests().add(r);
                    if (r == publicDeducedRank) {
                        botMemory.onChestCollected(r);
                    }
                    lastCollected = r;
                    pendingEvents.add(new ChestEvent(
                            ChestEvent.EventType.CHEST_COLLECTED,
                            seat.getUuid(), null,
                            -1, seat.getChestCount()
                    ));
                    progress = true;
                }
            }
            if (seat.getHand().isEmpty() && !drawPile.isEmpty()) {
                Card refill = drawPile.remove(0);
                seat.getHand().add(refill);
                botMemory.onPlayerDrewFromDeck(seat.getUuid());
                if (emitDrawEvents) {
                    pendingEvents.add(new ChestEvent(
                            ChestEvent.EventType.DECK_DRAWN,
                            seat.getUuid(), null,
                            -1, 0
                    ));
                }
                progress = true;
            }
        }
        return lastCollected;
    }

    private void updateResolveStatus() {
        String asker = queryState.askerName();
        String target = queryState.targetName();
        switch (queryState.outcome()) {
            case HIT_TRANSFER -> setStatus("gui.overdeck.chest.status.hit", asker, target);
            case LUCKY_DRAW_BONUS -> setStatus("gui.overdeck.chest.status.lucky_draw", asker,
                    queryState.askedRank() != null ? queryState.askedRank().getShortLabel() : "");
            case MISS_NO_RANK -> setStatus("gui.overdeck.chest.status.miss_no_rank", target,
                    queryState.askedRank() != null ? queryState.askedRank().getShortLabel() : "");
            case MISS_WRONG_COUNT -> setStatus("gui.overdeck.chest.status.miss_count", asker, "");
            case MISS_WRONG_SUITS -> setStatus("gui.overdeck.chest.status.miss_suits", asker, "");
            default -> setStatus("gui.overdeck.chest.status.turn", asker, "");
        }
    }

    public int computeMaxValidGuessCount(ChestPlayerSeatState active, ChestPlayerSeatState target, Rank askedRank) {
        if (active == null || target == null || askedRank == null) return 0;
        int missing = 4 - active.countRank(askedRank);
        return Math.max(0, Math.min(3, Math.min(missing, target.getHand().size())));
    }

    // ---- Tick & Turn Progression ----

    @Override
    public boolean tickEngine() {
        if (phase == ChestPhase.DEALING) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                if (phaseTimerTicks > 0) return false;
            }
            if (isMatchComplete()) {
                finishRound();
                return true;
            }
            phase = ChestPhase.CHOOSE_QUERY;
            ChestPlayerSeatState active = getActiveSeat();
            setStatus("gui.overdeck.chest.status.turn", active != null ? active.getName() : "", "");
            persistenceDirty = true;
            return true;
        }

        if (phase == ChestPhase.RESOLVE_RESULT) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                if (phaseTimerTicks > 0) return false;
            }
            return completeResolveTransition();
        }

        return false;
    }

    private boolean completeResolveTransition() {
        if (isMatchComplete()) {
            finishRound();
            return true;
        }

        // Determine next active player
        int nextIdx;
        if (pendingKeepTurn && activePlayerIndex >= 0 && activePlayerIndex < matchPlayers.size()
                && !matchPlayers.get(activePlayerIndex).getHand().isEmpty()
                && countPlayersWithCardsExcluding(activePlayerIndex) > 0) {
            nextIdx = activePlayerIndex;
        } else {
            nextIdx = findNextSeatWithCardsAfter(activePlayerIndex);
        }

        pendingKeepTurn = false;
        queryTargetIndex = -1;

        if (nextIdx < 0 || countPlayersWithCardsExcluding(nextIdx) == 0) {
            // Final safety check: if any player holds cards with empty deck and no opponent has cards,
            // resolve chests and end round cleanly (prevents any theoretical deadlock).
            for (ChestPlayerSeatState ps : matchPlayers) {
                resolveChestsAndRefill(ps, false, null);
            }
            finishRound();
            return true;
        }

        activePlayerIndex = nextIdx;
        phase = ChestPhase.CHOOSE_QUERY;
        ChestPlayerSeatState active = matchPlayers.get(activePlayerIndex);
        setStatus("gui.overdeck.chest.status.turn", active.getName(), "");
        persistenceDirty = true;
        return true;
    }

    private boolean isMatchComplete() {
        if (getTotalCollectedChests() >= deckSize.getTotalChests()) {
            return true;
        }
        if (!drawPile.isEmpty()) {
            return false;
        }
        int playersWithCards = 0;
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (!ps.getHand().isEmpty()) {
                playersWithCards++;
            }
        }
        return playersWithCards <= 1;
    }

    private void finishRound() {
        phase = ChestPhase.ROUND_END;
        roundsPlayed++;
        activePlayerIndex = -1;
        queryTargetIndex = -1;
        pendingKeepTurn = false;

        int maxChests = -1;
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (ps.getChestCount() > maxChests) {
                maxChests = ps.getChestCount();
            }
        }

        winnerUuids.clear();
        List<String> winnerNames = new ArrayList<>();
        for (ChestPlayerSeatState ps : matchPlayers) {
            ChestPlayerSessionStats stats = sessionStats.computeIfAbsent(ps.getUuid(), k -> new ChestPlayerSessionStats());
            if (ps.getChestCount() == maxChests) {
                winnerUuids.add(ps.getUuid());
                winnerNames.add(ps.getName());
                stats.recordWin(ps.getChestCount());
            } else {
                stats.recordLoss(ps.getChestCount());
            }
        }

        if (winnerNames.size() == 1) {
            setStatus("gui.overdeck.chest.status.round_end_winner", winnerNames.get(0), String.valueOf(maxChests));
        } else {
            setStatus("gui.overdeck.chest.status.round_end_tie", String.join(", ", winnerNames), String.valueOf(maxChests));
        }

        UUID firstWinner = winnerUuids.isEmpty() ? null : winnerUuids.get(0);
        pendingEvents.add(new ChestEvent(
                ChestEvent.EventType.ROUND_ENDED,
                firstWinner, null,
                Math.max(0, maxChests), winnerUuids.size()
        ));
        persistenceDirty = true;
    }

    private int findFirstSeatWithCardsFrom(int startIdx) {
        int n = matchPlayers.size();
        for (int offset = 0; offset < n; offset++) {
            int idx = (startIdx + offset) % n;
            if (!matchPlayers.get(idx).getHand().isEmpty()) {
                return idx;
            }
        }
        return -1;
    }

    private int findNextSeatWithCardsAfter(int currentIdx) {
        int n = matchPlayers.size();
        if (n == 0) return -1;
        int start = currentIdx < 0 ? 0 : (currentIdx + 1) % n;
        return findFirstSeatWithCardsFrom(start);
    }

    private int countPlayersWithCardsExcluding(int excludedIdx) {
        int count = 0;
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (i != excludedIdx && !matchPlayers.get(i).getHand().isEmpty()) {
                count++;
            }
        }
        return count;
    }

    // ---- Bot Steps ----

    @Override
    public int getBotActionDelayTicks() {
        return BOT_ACTION_DELAY_TICKS;
    }

    @Override
    public boolean hasPendingBotMove() {
        if (!phase.isInteractiveTurn()) return false;
        ChestPlayerSeatState active = getActiveSeat();
        return active != null && BotIdentityRegistry.isBotUuid(active.getUuid());
    }

    @Override
    public boolean tickBotStep() {
        if (!hasPendingBotMove()) return false;
        ChestPlayerSeatState bot = getActiveSeat();
        if (bot == null) return false;

        boolean acted = switch (phase) {
            case CHOOSE_QUERY -> {
                ChestBotAI.AskDecision decision = ChestBotAI.chooseAskRank(activePlayerIndex, matchPlayers, botMemory, random);
                if (decision == null) {
                    finishRound();
                    yield true;
                }
                yield askRank(bot.getUuid(), decision.targetSeatIndex(), decision.rank().ordinal());
            }
            case GUESS_COUNT -> {
                ChestPlayerSeatState target = (queryTargetIndex >= 0 && queryTargetIndex < matchPlayers.size())
                        ? matchPlayers.get(queryTargetIndex) : null;
                Rank askedRank = queryState.askedRank();
                if (target == null || askedRank == null) yield false;
                int maxValid = computeMaxValidGuessCount(bot, target, askedRank);
                int count = ChestBotAI.chooseGuessCount(bot, target, askedRank, maxValid, botMemory, random);
                yield guessCount(bot.getUuid(), count);
            }
            case GUESS_SUITS -> {
                ChestPlayerSeatState target = (queryTargetIndex >= 0 && queryTargetIndex < matchPlayers.size())
                        ? matchPlayers.get(queryTargetIndex) : null;
                Rank askedRank = queryState.askedRank();
                if (target == null || askedRank == null) yield false;
                int mask = ChestBotAI.chooseGuessSuits(bot, target, askedRank, queryState.guessedCount(), botMemory, random);
                yield guessSuits(bot.getUuid(), mask);
            }
            default -> false;
        };

        if (acted) {
            persistenceDirty = true;
        }
        return acted;
    }

    // ---- Pause Votes & Bot Takeover ----

    public boolean voteReplaceBot(UUID actorUuid) {
        if (phase != ChestPhase.PAUSED || actorUuid == null) return false;
        ChestPlayerSeatState voter = findPlayer(actorUuid);
        if (voter == null || BotIdentityRegistry.isBotUuid(actorUuid) || voter.isLeftTable()) return false;
        if (pausedMissingPlayerUuids.isEmpty()) return false;

        pauseReplaceVotes.add(actorUuid);
        int required = countPresentHumanMatchPlayers();
        if (required <= 0 || pauseReplaceVotes.size() >= required) {
            replaceMissingHumansWithBots();
        }
        return true;
    }

    private void replaceMissingHumansWithBots() {
        List<UUID> missing = new ArrayList<>(pausedMissingPlayerUuids);
        for (UUID oldId : missing) {
            for (int i = 0; i < matchPlayers.size(); i++) {
                ChestPlayerSeatState old = matchPlayers.get(i);
                if (old.getUuid().equals(oldId)) {
                    subBotCounter++;
                    UUID subUuid = BotIdentityRegistry.getSubBotUuid(subBotCounter - 1);
                    String subName = BotIdentityRegistry.formatSubBotName(old.getName());
                    ChestPlayerSeatState replacement = new ChestPlayerSeatState(subUuid, subName, old.getChairSlotIndex());
                    replacement.getHand().addAll(old.getHand());
                    replacement.getCollectedChests().addAll(old.getCollectedChests());
                    replacement.getRecentQuestions().addAll(old.getRecentQuestions());
                    matchPlayers.set(i, replacement);
                    botMemory.remapPlayer(oldId, subUuid);
                    remapUuidReferences(oldId, subUuid, subName);
                    break;
                }
            }
        }
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : ChestPhase.CHOOSE_QUERY;
        restoreActivePhaseStatus();
        persistenceDirty = true;
    }

    public boolean abortPaused(UUID actorUuid) {
        if (phase != ChestPhase.PAUSED || !canControlTable(actorUuid)) return false;
        return forceReturnToLobby();
    }

    @Override
    public boolean replaceBotWithPlayer(int chairSlotIndex, UUID playerUuid, String playerName) {
        if (!phase.isInMatch() || phase == ChestPhase.ROUND_END || playerUuid == null) return false;
        if (BotIdentityRegistry.isBotUuid(playerUuid)) return false;
        if (findPlayer(playerUuid) != null) return false;

        for (int i = 0; i < matchPlayers.size(); i++) {
            ChestPlayerSeatState ps = matchPlayers.get(i);
            if (ps.getChairSlotIndex() == chairSlotIndex && BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                UUID oldBotId = ps.getUuid();
                String cleanName = playerName != null && !playerName.isBlank() ? playerName : "Player";
                ChestPlayerSeatState human = new ChestPlayerSeatState(playerUuid, cleanName, chairSlotIndex);
                human.getHand().addAll(ps.getHand());
                human.getCollectedChests().addAll(ps.getCollectedChests());
                human.getRecentQuestions().addAll(ps.getRecentQuestions());
                matchPlayers.set(i, human);
                botMemory.remapPlayer(oldBotId, playerUuid);
                remapUuidReferences(oldBotId, playerUuid, cleanName);
                if (botCount > 0) {
                    botCount--;
                }
                rebuildEffectiveSeated();
                persistenceDirty = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean relocatePlayerSeat(UUID playerUuid, int newChairSlotIndex) {
        if (playerUuid == null || newChairSlotIndex < 0 || BotIdentityRegistry.isBotUuid(playerUuid) || !phase.isInMatch()) {
            return false;
        }
        ChestPlayerSeatState target = findPlayer(playerUuid);
        if (target == null) {
            return false;
        }
        if (target.getChairSlotIndex() == newChairSlotIndex) {
            return true;
        }
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (!ps.getUuid().equals(playerUuid) && ps.getChairSlotIndex() == newChairSlotIndex) {
                return false;
            }
        }
        target.setChairSlotIndex(newChairSlotIndex);
        persistenceDirty = true;
        return true;
    }

    private void remapUuidReferences(UUID oldId, UUID newId, String newName) {
        if (queryState.hasQuery()) {
            UUID asker = oldId.equals(queryState.askerUuid()) ? newId : queryState.askerUuid();
            String askerName = oldId.equals(queryState.askerUuid()) ? newName : queryState.askerName();
            UUID target = oldId.equals(queryState.targetUuid()) ? newId : queryState.targetUuid();
            String targetName = oldId.equals(queryState.targetUuid()) ? newName : queryState.targetName();
            UUID collector = oldId.equals(queryState.lastChestCollectorUuid()) ? newId : queryState.lastChestCollectorUuid();
            queryState = new ChestQueryState(
                    asker, askerName, target, targetName,
                    queryState.askedRank(), queryState.guessedCount(), queryState.guessedSuitMask(),
                    queryState.transferredCount(), queryState.outcome(),
                    queryState.chestCollected(), collector
            );
        }
        for (int i = 0; i < winnerUuids.size(); i++) {
            if (oldId.equals(winnerUuids.get(i))) {
                winnerUuids.set(i, newId);
            }
        }
    }

    // ---- Snapshot & Helpers ----

    @Override
    public ChestClientSnapshot buildSnapshotFor(UUID viewerUuid) {
        ChestPlayerSeatState viewerSeat = viewerUuid != null ? findPlayer(viewerUuid) : null;
        boolean seatedHuman = false;
        if (viewerUuid != null) {
            for (SeatPlayerInfo info : humanSeated) {
                if (info.uuid().equals(viewerUuid)) {
                    seatedHuman = true;
                    break;
                }
            }
        }
        boolean spectator = phase == ChestPhase.LOBBY ? !seatedHuman : (viewerSeat == null || viewerSeat.isLeftTable());

        List<Card> viewerHand = viewerSeat != null ? List.copyOf(viewerSeat.getHand()) : List.of();
        UUID activeUuid = getActivePlayerUuid();
        UUID targetUuid = getActiveQueryTargetUuid();

        int maxValidCount = 0;
        int ownedSuitMask = 0;
        if (viewerSeat != null && viewerSeat.getUuid().equals(activeUuid) && queryState.askedRank() != null) {
            ownedSuitMask = viewerSeat.getSuitMaskForRank(queryState.askedRank());
            if (phase == ChestPhase.GUESS_COUNT && queryTargetIndex >= 0 && queryTargetIndex < matchPlayers.size()) {
                maxValidCount = computeMaxValidGuessCount(viewerSeat, matchPlayers.get(queryTargetIndex), queryState.askedRank());
            }
        }

        List<ChestClientSnapshot.PlayerView> views = new ArrayList<>();
        if (phase == ChestPhase.LOBBY) {
            for (SeatPlayerInfo info : currentlySeated) {
                ChestPlayerSessionStats st = sessionStats.get(info.uuid());
                views.add(new ChestClientSnapshot.PlayerView(
                        info.uuid(), info.name(), info.chairSlotIndex(),
                        0, 0, List.of(), List.of(), false, false, false,
                        st != null ? st.getWins() : 0,
                        st != null ? st.getTotalChests() : 0
                ));
            }
        } else {
            for (ChestPlayerSeatState ps : matchPlayers) {
                ChestPlayerSessionStats st = sessionStats.get(ps.getUuid());
                boolean revealOwnChests = phase == ChestPhase.ROUND_END
                        || (viewerUuid != null && ps.getUuid().equals(viewerUuid));
                views.add(new ChestClientSnapshot.PlayerView(
                        ps.getUuid(), ps.getName(), ps.getChairSlotIndex(),
                        ps.getHand().size(),
                        ps.getChestCount(),
                        revealOwnChests ? List.copyOf(ps.getCollectedChests()) : List.of(),
                        List.copyOf(ps.getRecentQuestions()),
                        ps.getUuid().equals(activeUuid),
                        ps.getUuid().equals(targetUuid),
                        ps.isLeftTable(),
                        st != null ? st.getWins() : 0,
                        st != null ? st.getTotalChests() : 0
                ));
            }
        }

        int votesRequired = countPresentHumanMatchPlayers();
        boolean viewerVoted = viewerUuid != null && pauseReplaceVotes.contains(viewerUuid);

        return new ChestClientSnapshot(
                phase,
                deckSize,
                mode,
                luckyDrawEnabled,
                selectedCatalogIndex,
                roundsPlayed,
                botCount,
                getHostUuid(),
                viewerUuid,
                spectator,
                activeUuid,
                drawPile.size(),
                deckSize.getTotalChests(),
                viewerHand,
                queryState,
                maxValidCount,
                ownedSuitMask,
                List.copyOf(winnerUuids),
                getPausedLeaverNames(),
                pauseReplaceVotes.size(),
                votesRequired,
                viewerVoted,
                statusKey,
                statusArg1,
                statusArg2,
                autoContinueTicks,
                views
        );
    }

    @Override
    public List<TableGameEvent> drainPendingEvents() {
        if (pendingEvents.isEmpty()) return List.of();
        List<TableGameEvent> out = new ArrayList<>(pendingEvents);
        pendingEvents.clear();
        return out;
    }

    @Override
    public boolean consumePersistenceDirty() {
        boolean d = persistenceDirty;
        persistenceDirty = false;
        return d;
    }

    @Override
    public boolean consumeDeckShuffleTrigger() {
        boolean s = deckShufflePending;
        deckShufflePending = false;
        return s;
    }

    @Override
    public int getSeatIndexForPlayer(UUID playerUuid) {
        ChestPlayerSeatState ps = findPlayer(playerUuid);
        return ps != null ? ps.getChairSlotIndex() : -1;
    }

    @Override
    public int getHandSizeForPlayer(UUID playerUuid) {
        ChestPlayerSeatState ps = findPlayer(playerUuid);
        return ps != null ? ps.getHand().size() : 0;
    }

    public ChestWorldRenderState buildWorldRenderState() {
        UUID activeUuid = getActivePlayerUuid();
        UUID targetUuid = getActiveQueryTargetUuid();
        List<ChestWorldRenderState.SeatVisual> seatVisuals = new ArrayList<>();
        if (phase.isInMatch()) {
            int n = matchPlayers.size();
            for (int i = 0; i < n; i++) {
                ChestPlayerSeatState ps = matchPlayers.get(i);
                float angle = (float) (2.0 * Math.PI * i / Math.max(1, n));
                seatVisuals.add(new ChestWorldRenderState.SeatVisual(
                        ps.getUuid(),
                        ps.getName(),
                        angle,
                        ps.getChairSlotIndex(),
                        ps.getHand().size(),
                        ps.getChestCount(),
                        ps.getUuid().equals(activeUuid) && phase.isInteractiveTurn(),
                        ps.getUuid().equals(targetUuid),
                        ps.isLeftTable()
                ));
            }
        } else {
            int n = currentlySeated.size();
            for (int i = 0; i < n; i++) {
                SeatPlayerInfo info = currentlySeated.get(i);
                float angle = (float) (2.0 * Math.PI * i / Math.max(1, n));
                seatVisuals.add(new ChestWorldRenderState.SeatVisual(
                        info.uuid(),
                        info.name(),
                        angle,
                        info.chairSlotIndex(),
                        0,
                        0,
                        false,
                        false,
                        false
                ));
            }
        }

        return new ChestWorldRenderState(
                phase,
                deckSize,
                mode,
                drawPile.size(),
                activeUuid,
                targetUuid,
                queryState,
                List.copyOf(seatVisuals)
        );
    }

    private ChestPlayerSeatState getActiveSeat() {
        return (activePlayerIndex >= 0 && activePlayerIndex < matchPlayers.size())
                ? matchPlayers.get(activePlayerIndex)
                : null;
    }

    private ChestPlayerSeatState findPlayer(UUID uuid) {
        if (uuid == null) return null;
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(uuid)) return ps;
        }
        return null;
    }

    private int countPresentHumanMatchPlayers() {
        int count = 0;
        for (ChestPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                count++;
            }
        }
        return count;
    }

    private void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key != null ? key : "";
        this.statusArg1 = arg1 != null ? arg1 : "";
        this.statusArg2 = arg2 != null ? arg2 : "";
    }
}
