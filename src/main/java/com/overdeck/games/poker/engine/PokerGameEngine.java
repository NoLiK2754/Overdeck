package com.overdeck.games.poker.engine;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEngine;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.game.TablePauseVotes;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure Java, server-authoritative game engine for No-Limit Texas Hold'em Poker.
 * Supports 2–6 players/bots clockwise, Cash Game (with Rebuy) and Sit & Go Tournament
 * (escalating blinds & elimination), side pots, Heads-Up rules, All-In runout drama,
 * Live Hand Helper, and personality-driven bot AI.
 */
public final class PokerGameEngine implements TableGameEngine {
    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;
    public static final int MAX_BOTS = 5;
    public static final int DEFAULT_CATALOG_INDEX = 5;

    public static final int DEAL_DURATION_TICKS = 14;
    public static final int RUNOUT_STEP_TICKS = 24;
    public static final int SHOWDOWN_DURATION_TICKS = 80;
    public static final int TOURNAMENT_BLIND_INTERVAL = 4;

    private final Random random;
    private final List<SeatPlayerInfo> humanSeated = new ArrayList<>();
    private final List<SeatPlayerInfo> currentlySeated = new ArrayList<>();
    private int botCount = 0;

    private PokerPhase phase = PokerPhase.LOBBY;
    private PokerPhase phaseBeforePause = PokerPhase.LOBBY;
    private PokerGameMode gameMode = PokerGameMode.CASH_GAME;
    private PokerStartingStack startingStack = PokerStartingStack.STACK_1000;
    private PokerBlindLevel blindLevel = PokerBlindLevel.BLINDS_10_20;
    private PokerHelperMode helperMode = PokerHelperMode.STANDARD;
    private int selectedCatalogIndex = DEFAULT_CATALOG_INDEX;

    private Deck deck = Deck.standard52();
    private final List<Card> communityCards = new ArrayList<>(5);
    private final List<PokerPlayerSeatState> matchPlayers = new ArrayList<>();

    private int handNumber = 0;
    private int blindEscalationLevel = 0;
    private int dealerSeatIndex = -1;
    private int activeSeatIndex = -1;
    private int currentStreetBet = 0;
    private int minRaiseIncrement = 20;
    private int eliminationCounter = 0;

    private final List<UUID> winnerUuids = new ArrayList<>();
    private final Map<UUID, Integer> showdownPayouts = new LinkedHashMap<>();
    private final List<Integer> winningHighlightCardIds = new ArrayList<>();
    private PokerHandRank winningHandRank = null;
    private UUID matchChampionUuid = null;
    private String matchChampionName = "";

    private int phaseTimerTicks = 0;
    private final Set<UUID> pausedMissingPlayerUuids = new LinkedHashSet<>();
    private final Set<UUID> pauseReplaceVotes = new HashSet<>();
    private int subBotCounter = 0;

    private String statusKey = "gui.overdeck.status.lobby_waiting";
    private String statusArg1 = "";
    private String statusArg2 = "";
    private final List<TableGameEvent> pendingEvents = new ArrayList<>();
    private boolean persistenceDirty = false;
    private boolean deckShufflePending = false;
    private int autoContinueTicks = 0;

    public PokerGameEngine() {
        this(new SecureRandom());
    }

    public PokerGameEngine(Random random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    // ---- Accessors (for codecs & tests) ----

    public PokerPhase getPhase() { return phase; }
    public void setPhase(PokerPhase phase) { if (phase != null) this.phase = phase; }
    public PokerPhase getPhaseBeforePause() { return phaseBeforePause; }
    public void setPhaseBeforePause(PokerPhase phase) { if (phase != null) this.phaseBeforePause = phase; }
    public PokerGameMode getGameMode() { return gameMode; }
    public void setGameMode(PokerGameMode mode) { if (mode != null) this.gameMode = mode; }
    public PokerStartingStack getStartingStack() { return startingStack; }
    public void setStartingStack(PokerStartingStack stack) { if (stack != null) this.startingStack = stack; }
    public PokerBlindLevel getBlindLevel() { return blindLevel; }
    public void setBlindLevel(PokerBlindLevel level) { if (level != null) this.blindLevel = level; }
    public PokerHelperMode getHelperMode() { return helperMode; }
    public void setHelperMode(PokerHelperMode mode) { if (mode != null) this.helperMode = mode; }
    public boolean isHandHelperEnabled() { return helperMode.showsHandHelper(); }
    public int getSelectedCatalogIndex() { return selectedCatalogIndex; }
    public void setSelectedCatalogIndex(int idx) { this.selectedCatalogIndex = Math.max(0, idx); }

    public int getHandNumber() { return handNumber; }
    public void setHandNumber(int handNumber) { this.handNumber = Math.max(0, handNumber); }
    public int getBlindEscalationLevel() { return blindEscalationLevel; }
    public void setBlindEscalationLevel(int lvl) { this.blindEscalationLevel = Math.max(0, lvl); }
    public int getCurrentSmallBlind() { return blindLevel.effectiveSmallBlind(blindEscalationLevel); }
    public int getCurrentBigBlind() { return blindLevel.effectiveBigBlind(blindEscalationLevel); }
    public int getDealerSeatIndex() { return dealerSeatIndex; }
    public void setDealerSeatIndex(int idx) { this.dealerSeatIndex = idx; }
    public int getActiveSeatIndex() { return activeSeatIndex; }
    public void setActiveSeatIndex(int idx) { this.activeSeatIndex = idx; }
    public int getCurrentStreetBet() { return currentStreetBet; }
    public void setCurrentStreetBet(int bet) { this.currentStreetBet = Math.max(0, bet); }
    public int getMinRaiseIncrement() { return minRaiseIncrement; }
    public void setMinRaiseIncrement(int inc) { this.minRaiseIncrement = Math.max(1, inc); }
    public int getPhaseTimerTicks() { return phaseTimerTicks; }
    public void setPhaseTimerTicks(int ticks) { this.phaseTimerTicks = Math.max(0, ticks); }
    public int getEliminationCounter() { return eliminationCounter; }
    public void setEliminationCounter(int counter) { this.eliminationCounter = Math.max(0, counter); }

    public Deck getDeck() { return deck; }
    public void setDeck(Deck deck) { if (deck != null) this.deck = deck; }
    public List<Card> getCommunityCardsView() { return Collections.unmodifiableList(communityCards); }
    public List<Card> getMutableCommunityCards() { return communityCards; }
    public List<PokerPlayerSeatState> getMatchPlayersView() { return Collections.unmodifiableList(matchPlayers); }
    public List<PokerPlayerSeatState> getMutableMatchPlayers() { return matchPlayers; }
    public List<SeatPlayerInfo> getCurrentlySeatedView() { return Collections.unmodifiableList(currentlySeated); }

    public List<UUID> getWinnerUuidsView() { return Collections.unmodifiableList(winnerUuids); }
    public Map<UUID, Integer> getShowdownPayoutsView() { return Collections.unmodifiableMap(showdownPayouts); }
    public List<Integer> getWinningHighlightCardIdsView() { return Collections.unmodifiableList(winningHighlightCardIds); }
    public PokerHandRank getWinningHandRank() { return winningHandRank; }
    public UUID getMatchChampionUuid() { return matchChampionUuid; }
    public String getMatchChampionName() { return matchChampionName; }
    public void setMatchChampion(UUID uuid, String name) {
        this.matchChampionUuid = uuid;
        this.matchChampionName = name == null ? "" : name;
    }

    public String getStatusKey() { return statusKey; }
    public String getStatusArg1() { return statusArg1; }
    public String getStatusArg2() { return statusArg2; }
    public void setStatusFields(String key, String arg1, String arg2) { setStatus(key, arg1, arg2); }

    public int getPotTotal() {
        int sum = 0;
        for (PokerPlayerSeatState seat : matchPlayers) {
            sum += seat.getTotalHandContribution();
        }
        return sum;
    }

    public UUID getActivePlayerUuid() {
        return (activeSeatIndex >= 0 && activeSeatIndex < matchPlayers.size())
                ? matchPlayers.get(activeSeatIndex).getUuid()
                : null;
    }

    // ---- TableGameEngine contract ----

    @Override
    public int getMinPlayers() { return MIN_PLAYERS; }

    @Override
    public int getMaxPlayers() { return MAX_PLAYERS; }

    @Override
    public boolean isInMatch() { return phase.isInMatch(); }

    @Override
    public boolean isFinished() { return phase == PokerPhase.MATCH_END; }

    @Override
    public int getAutoContinueTicks() { return autoContinueTicks; }

    @Override
    public void setAutoContinueTicks(int ticks) { this.autoContinueTicks = Math.max(0, ticks); }

    @Override
    public int getLobbyBotCount() { return botCount; }

    @Override
    public void setLobbyBotCount(int count) {
        int clamped = Math.max(0, Math.min(MAX_BOTS, count));
        if (clamped != botCount) {
            botCount = clamped;
            rebuildEffectiveLobbySeats();
            persistenceDirty = true;
        }
    }

    @Override
    public List<SeatPlayerInfo> getLobbyParticipants() {
        return Collections.unmodifiableList(currentlySeated);
    }

    @Override
    public boolean selectPreviewCatalogIndex(UUID actorUuid, int index) {
        if (phase != PokerPhase.LOBBY || !canControlTable(actorUuid)) {
            return false;
        }
        int clamped = Math.max(0, index);
        if (clamped == selectedCatalogIndex) {
            return false;
        }
        selectedCatalogIndex = clamped;
        persistenceDirty = true;
        return true;
    }

    @Override
    public int getSeatIndexForPlayer(UUID playerUuid) {
        if (playerUuid == null) return -1;
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.getUuid().equals(playerUuid)) return seat.getChairSlotIndex();
        }
        for (SeatPlayerInfo info : currentlySeated) {
            if (info.uuid().equals(playerUuid)) return info.chairSlotIndex();
        }
        return -1;
    }

    @Override
    public int getHandSizeForPlayer(UUID playerUuid) {
        if (playerUuid == null) return 0;
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.getUuid().equals(playerUuid)) {
                return seat.isFolded() ? 0 : seat.getHoleCards().size();
            }
        }
        return 0;
    }

    @Override
    public boolean consumeDeckShuffleTrigger() {
        boolean val = deckShufflePending;
        deckShufflePending = false;
        return val;
    }

    @Override
    public BettingRuleProfile getBettingProfile(TableBettingConfig config) {
        return gameMode == PokerGameMode.TOURNAMENT
                ? BettingRuleProfile.ranked7030(1, false)
                : BettingRuleProfile.winnerTakesAll(1, false);
    }

    @Override
    public boolean isStartMatchAction(TableGameAction action) {
        return action instanceof PokerAction pa
                && (pa.type() == PokerAction.ActionType.START_GAME || pa.type() == PokerAction.ActionType.NEXT_MATCH);
    }

    @Override
    public List<UUID> getBettingParticipantUuids() {
        if (phase == PokerPhase.LOBBY) {
            return currentlySeated.stream().map(SeatPlayerInfo::uuid).toList();
        }
        return matchPlayers.stream().map(PokerPlayerSeatState::getUuid).toList();
    }

    @Override
    public Optional<TableMatchOutcome> getMatchOutcome() {
        if (phase != PokerPhase.MATCH_END || matchChampionUuid == null) {
            return Optional.empty();
        }
        List<PokerPlayerSeatState> ranked = new ArrayList<>(matchPlayers);
        ranked.sort((a, b) -> {
            if (a.getUuid().equals(matchChampionUuid)) return -1;
            if (b.getUuid().equals(matchChampionUuid)) return 1;
            int elimCmp = Integer.compare(b.getEliminationOrder(), a.getEliminationOrder());
            if (elimCmp != 0) return elimCmp;
            return Integer.compare(b.getChips(), a.getChips());
        });
        List<UUID> ordered = ranked.stream().map(PokerPlayerSeatState::getUuid).toList();
        return Optional.of(TableMatchOutcome.ranked(ordered));
    }

    @Override
    public boolean autoContinueNextRound() {
        if (phase != PokerPhase.MATCH_END) {
            return false;
        }
        rebuildEffectiveLobbySeats();
        if (currentlySeated.size() < MIN_PLAYERS) {
            return forceReturnToLobby();
        }
        return startMatch();
    }

    @Override
    public boolean forceReturnToLobby() {
        if (phase == PokerPhase.LOBBY) {
            return false;
        }
        resetToLobby();
        return true;
    }

    // ---- Seating, pause & bot replacement ----

    @Override
    public boolean syncSeatedPlayers(List<SeatPlayerInfo> seatedClockwise) {
        List<SeatPlayerInfo> incoming = seatedClockwise == null ? List.of() : List.copyOf(seatedClockwise);
        if (incoming.equals(humanSeated)) {
            return false;
        }
        humanSeated.clear();
        humanSeated.addAll(incoming);

        if (phase == PokerPhase.LOBBY) {
            rebuildEffectiveLobbySeats();
            updateLobbyStatus();
            persistenceDirty = true;
            return true;
        }

        if (phase == PokerPhase.MATCH_END) {
            rebuildEffectiveLobbySeats();
            return true;
        }

        // Active match: check if any seated human match participant left or returned
        Set<UUID> presentHumans = new HashSet<>();
        for (SeatPlayerInfo info : humanSeated) {
            presentHumans.add(info.uuid());
        }
        int totalHumans = 0;
        int presentMatchHumans = 0;
        int totalBots = 0;
        Set<UUID> nowMissing = new LinkedHashSet<>();
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.isBot()) {
                totalBots++;
            } else {
                totalHumans++;
                if (presentHumans.contains(seat.getUuid())) {
                    presentMatchHumans++;
                } else {
                    nowMissing.add(seat.getUuid());
                }
            }
        }
        if (totalHumans == 0 || (presentMatchHumans == 0 && !(totalHumans == 1 && totalBots > 0))) {
            resetToLobby();
            return true;
        }
        if (!nowMissing.isEmpty()) {
            if (phase != PokerPhase.PAUSED_MISSING_PLAYER) {
                phaseBeforePause = phase;
                phase = PokerPhase.PAUSED_MISSING_PLAYER;
            }
            pausedMissingPlayerUuids.clear();
            pausedMissingPlayerUuids.addAll(nowMissing);
            pauseReplaceVotes.retainAll(presentHumans);
            setStatus("gui.overdeck.status.paused_missing", buildMissingNames(), "");
            persistenceDirty = true;
            return true;
        } else if (phase == PokerPhase.PAUSED_MISSING_PLAYER) {
            pausedMissingPlayerUuids.clear();
            pauseReplaceVotes.clear();
            phase = phaseBeforePause;
            updateTurnStatus();
            persistenceDirty = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean notifyPlayerLeft(UUID playerUuid) {
        if (playerUuid == null) return false;
        List<SeatPlayerInfo> remaining = new ArrayList<>();
        for (SeatPlayerInfo info : humanSeated) {
            if (!info.uuid().equals(playerUuid)) {
                remaining.add(info);
            }
        }
        return syncSeatedPlayers(remaining);
    }

    @Override
    public boolean canControlTable(UUID actorUuid) {
        if (actorUuid == null) return false;
        for (SeatPlayerInfo info : humanSeated) {
            if (info.uuid().equals(actorUuid)) return true;
        }
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (!seat.isBot() && seat.getUuid().equals(actorUuid)) return true;
        }
        return false;
    }

    @Override
    public boolean replaceBotWithPlayer(int seatIndex, UUID playerUuid, String playerName) {
        if (!phase.isInMatch() || playerUuid == null || playerName == null) {
            return false;
        }
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.isBot() && seat.getChairSlotIndex() == seatIndex) {
                seat.replaceIdentity(playerUuid, playerName, false, null);
                persistenceDirty = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean relocatePlayerSeat(UUID playerUuid, int newChairSlotIndex) {
        if (playerUuid == null || newChairSlotIndex < 0 || newChairSlotIndex >= MAX_PLAYERS) {
            return false;
        }
        boolean changed = false;
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.getUuid().equals(playerUuid) && seat.getChairSlotIndex() != newChairSlotIndex) {
                seat.setChairSlotIndex(newChairSlotIndex);
                changed = true;
            }
        }
        if (changed) {
            persistenceDirty = true;
        }
        return changed;
    }

    // ---- Ticking & bot moves ----

    @Override
    public int getBotActionDelayTicks() {
        return 18;
    }

    @Override
    public boolean hasPendingBotMove() {
        if (!phase.isBettingStreet() || activeSeatIndex < 0 || activeSeatIndex >= matchPlayers.size()) {
            return false;
        }
        PokerPlayerSeatState active = matchPlayers.get(activeSeatIndex);
        return active.isBot() && active.canActInBetting();
    }

    @Override
    public boolean tickBotStep() {
        if (!hasPendingBotMove()) {
            return false;
        }
        PokerPlayerSeatState seat = matchPlayers.get(activeSeatIndex);
        int activeInHand = countInCurrentHand();
        int minRaiseTotal = currentStreetBet + minRaiseIncrement;
        PokerAction action = PokerBotAI.chooseAction(
                seat,
                phase,
                communityCards,
                getPotTotal(),
                currentStreetBet,
                minRaiseTotal,
                getCurrentBigBlind(),
                activeInHand,
                random
        );
        return applyBettingAction(seat, action);
    }

    @Override
    public boolean tickEngine() {
        if (phaseTimerTicks <= 0) {
            return false;
        }
        phaseTimerTicks--;
        if (phaseTimerTicks > 0) {
            return false;
        }
        switch (phase) {
            case DEALING -> {
                finishDealingAndBeginPreflop();
                return true;
            }
            case ALL_IN_RUNOUT -> {
                advanceAllInRunoutStep();
                return true;
            }
            case HAND_SHOWDOWN -> {
                startNextHand();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public List<TableGameEvent> drainPendingEvents() {
        if (pendingEvents.isEmpty()) {
            return List.of();
        }
        List<TableGameEvent> drained = List.copyOf(pendingEvents);
        pendingEvents.clear();
        return drained;
    }

    @Override
    public boolean consumePersistenceDirty() {
        boolean dirty = persistenceDirty;
        persistenceDirty = false;
        return dirty;
    }

    // ---- Action handling ----

    @Override
    public boolean handleAction(UUID actorUuid, TableGameAction rawAction) {
        if (!(rawAction instanceof PokerAction action) || actorUuid == null) {
            return false;
        }
        if (!canControlTable(actorUuid)) {
            return false;
        }
        return switch (action.type()) {
            case SET_BOT_COUNT -> handleSetBotCount(action.value());
            case CYCLE_GAME_MODE -> handleCycleGameMode();
            case CYCLE_STARTING_STACK -> handleCycleStartingStack();
            case CYCLE_BLIND_LEVEL -> handleCycleBlindLevel();
            case TOGGLE_HAND_HELPER -> handleToggleHandHelper();
            case START_GAME -> phase == PokerPhase.LOBBY && startMatch();
            case NEXT_MATCH -> phase == PokerPhase.MATCH_END && autoContinueNextRound();
            case RETURN_TO_LOBBY -> {
                if (phase == PokerPhase.LOBBY) yield false;
                resetToLobby();
                yield true;
            }
            case VOTE_REPLACE_BOT -> handleVoteReplaceBot(actorUuid);
            case REBUY -> handleRebuy(actorUuid);
            case FOLD, CHECK_OR_CALL, BET_OR_RAISE, ALL_IN -> handlePlayerBetAction(actorUuid, action);
        };
    }

    private boolean handleSetBotCount(int count) {
        if (phase != PokerPhase.LOBBY) return false;
        int maxAllowed = Math.min(MAX_BOTS, Math.max(0, MAX_PLAYERS - humanSeated.size()));
        int clamped = Math.max(0, Math.min(maxAllowed, count));
        if (clamped == botCount) return false;
        botCount = clamped;
        rebuildEffectiveLobbySeats();
        updateLobbyStatus();
        persistenceDirty = true;
        return true;
    }

    private boolean handleCycleGameMode() {
        if (phase != PokerPhase.LOBBY) return false;
        gameMode = gameMode.next();
        persistenceDirty = true;
        return true;
    }

    private boolean handleCycleStartingStack() {
        if (phase != PokerPhase.LOBBY) return false;
        startingStack = startingStack.next();
        persistenceDirty = true;
        return true;
    }

    private boolean handleCycleBlindLevel() {
        if (phase != PokerPhase.LOBBY) return false;
        blindLevel = blindLevel.next();
        persistenceDirty = true;
        return true;
    }

    private boolean handleToggleHandHelper() {
        if (phase != PokerPhase.LOBBY) return false;
        helperMode = helperMode.next();
        persistenceDirty = true;
        return true;
    }

    private boolean handleVoteReplaceBot(UUID actorUuid) {
        if (phase != PokerPhase.PAUSED_MISSING_PLAYER || pausedMissingPlayerUuids.contains(actorUuid)) {
            return false;
        }
        if (!pauseReplaceVotes.add(actorUuid)) {
            return false;
        }
        int presentHumans = countPresentHumanMatchPlayers();
        int required = TablePauseVotes.requiredMajorityVotes(presentHumans);
        if (pauseReplaceVotes.size() >= required) {
            for (PokerPlayerSeatState seat : matchPlayers) {
                if (!seat.isBot() && pausedMissingPlayerUuids.contains(seat.getUuid())) {
                    UUID subUuid = BotIdentityRegistry.getSubBotUuid(subBotCounter++);
                    seat.replaceIdentity(
                            subUuid,
                            BotIdentityRegistry.formatSubBotName(seat.getName()),
                            true,
                            PokerBotPersonality.random(random));
                }
            }
            pausedMissingPlayerUuids.clear();
            pauseReplaceVotes.clear();
            phase = phaseBeforePause;
            updateTurnStatus();
        }
        persistenceDirty = true;
        return true;
    }

    private boolean handleRebuy(UUID actorUuid) {
        if (gameMode != PokerGameMode.CASH_GAME || !phase.isInMatch() || phase == PokerPhase.PAUSED_MISSING_PLAYER) {
            return false;
        }
        PokerPlayerSeatState seat = findSeatByUuid(actorUuid);
        if (seat == null || seat.isBot() || seat.getChips() > 0) {
            return false;
        }
        seat.setChips(startingStack.chips());
        seat.setBusted(false);
        seat.setEliminationOrder(0);
        // If table was paused waiting for a rebuy in Cash Game, deal immediately
        if (phase == PokerPhase.HAND_SHOWDOWN && phaseTimerTicks == 0 && countSeatsWithChips() >= 2) {
            startNextHand();
        }
        persistenceDirty = true;
        return true;
    }

    private boolean handlePlayerBetAction(UUID actorUuid, PokerAction action) {
        if (!phase.isBettingStreet() || activeSeatIndex < 0 || activeSeatIndex >= matchPlayers.size()) {
            return false;
        }
        PokerPlayerSeatState seat = matchPlayers.get(activeSeatIndex);
        if (seat.isBot() || !seat.getUuid().equals(actorUuid) || !seat.canActInBetting()) {
            return false;
        }
        return applyBettingAction(seat, action);
    }

    // ---- Core Texas Hold'em match & hand lifecycle ----

    public boolean startMatch() {
        rebuildEffectiveLobbySeats();
        if (currentlySeated.size() < MIN_PLAYERS) {
            return false;
        }
        matchPlayers.clear();
        for (SeatPlayerInfo info : currentlySeated) {
            boolean isBot = BotIdentityRegistry.isBotUuid(info.uuid());
            PokerPlayerSeatState seat = new PokerPlayerSeatState(
                    info.uuid(), info.name(), isBot, info.chairSlotIndex(), startingStack.chips());
            if (isBot) {
                seat.setPersonality(PokerBotPersonality.random(random));
            }
            matchPlayers.add(seat);
        }
        handNumber = 0;
        blindEscalationLevel = 0;
        eliminationCounter = 0;
        matchChampionUuid = null;
        matchChampionName = "";
        autoContinueTicks = 0;
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        dealerSeatIndex = random.nextInt(matchPlayers.size());
        startNextHand();
        return true;
    }

    private void startNextHand() {
        // In Cash Game, bots automatically rebuy when busted so the table stays lively
        if (gameMode == PokerGameMode.CASH_GAME) {
            for (PokerPlayerSeatState seat : matchPlayers) {
                if (seat.isBot() && seat.getChips() <= 0) {
                    seat.setChips(startingStack.chips());
                    seat.setBusted(false);
                }
            }
        }

        // Mark newly busted players
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.getChips() <= 0 && !seat.isBusted()) {
                seat.setBusted(true);
                if (seat.getEliminationOrder() == 0) {
                    seat.setEliminationOrder(++eliminationCounter);
                }
            }
        }

        List<Integer> aliveIndices = getAliveSeatIndices();
        if (aliveIndices.size() < 2) {
            if (gameMode == PokerGameMode.TOURNAMENT) {
                PokerPlayerSeatState champ = aliveIndices.isEmpty()
                        ? matchPlayers.get(0)
                        : matchPlayers.get(aliveIndices.get(0));
                matchChampionUuid = champ.getUuid();
                matchChampionName = champ.getName();
                phase = PokerPhase.MATCH_END;
                phaseTimerTicks = 0;
                activeSeatIndex = -1;
                setStatus("gui.overdeck.poker.status.tournament_winner", champ.getName(), "");
                persistenceDirty = true;
                return;
            } else {
                // Cash Game with < 2 funded players (human busted and needs to click Rebuy)
                phase = PokerPhase.HAND_SHOWDOWN;
                phaseTimerTicks = 0;
                activeSeatIndex = -1;
                setStatus("gui.overdeck.poker.status.waiting_rebuy", "", "");
                persistenceDirty = true;
                return;
            }
        }

        // Advance dealer button clockwise to next alive seat
        if (handNumber > 0) {
            dealerSeatIndex = findNextAliveSeat(dealerSeatIndex);
        } else if (!aliveIndices.contains(dealerSeatIndex)) {
            dealerSeatIndex = aliveIndices.get(0);
        }

        handNumber++;
        if (gameMode == PokerGameMode.TOURNAMENT
                && handNumber > 1
                && (handNumber - 1) % TOURNAMENT_BLIND_INTERVAL == 0) {
            blindEscalationLevel++;
            pendingEvents.add(PokerEvent.blindsIncreased(getCurrentSmallBlind(), getCurrentBigBlind()));
        }

        // Reset hand state
        communityCards.clear();
        winnerUuids.clear();
        showdownPayouts.clear();
        winningHighlightCardIds.clear();
        winningHandRank = null;
        for (PokerPlayerSeatState seat : matchPlayers) {
            seat.resetForNewHand();
        }

        // Shuffle fresh 52-card deck and deal 2 hole cards to each alive seat
        deck = Deck.standard52();
        deck.shuffle(random);
        deckShufflePending = true;
        for (int round = 0; round < 2; round++) {
            for (int idx : aliveIndices) {
                Card c = deck.draw();
                if (c != null) {
                    matchPlayers.get(idx).getMutableHoleCards().add(c);
                }
            }
        }

        // Post blinds (Heads-Up: Dealer = SB, Other = BB; 3+ players: left of Dealer = SB, next = BB)
        int sbSeatIdx = (aliveIndices.size() == 2) ? dealerSeatIndex : findNextAliveSeat(dealerSeatIndex);
        int bbSeatIdx = findNextAliveSeat(sbSeatIdx);

        int sbAmount = getCurrentSmallBlind();
        int bbAmount = getCurrentBigBlind();

        PokerPlayerSeatState sbSeat = matchPlayers.get(sbSeatIdx);
        int sbPaid = sbSeat.commitChips(sbAmount);
        sbSeat.setLastAction(sbSeat.isAllIn() ? PokerLastAction.ALL_IN : PokerLastAction.SMALL_BLIND, sbPaid);

        PokerPlayerSeatState bbSeat = matchPlayers.get(bbSeatIdx);
        int bbPaid = bbSeat.commitChips(bbAmount);
        bbSeat.setLastAction(bbSeat.isAllIn() ? PokerLastAction.ALL_IN : PokerLastAction.BIG_BLIND, bbPaid);

        currentStreetBet = Math.max(sbPaid, bbPaid);
        minRaiseIncrement = bbAmount;

        // First to act preflop: Heads-Up = Dealer (SB); 3+ = left of BB
        int firstPreflop = (aliveIndices.size() == 2) ? sbSeatIdx : findNextAliveSeat(bbSeatIdx);
        activeSeatIndex = findNextActionableSeatInclusive(firstPreflop);

        phase = PokerPhase.DEALING;
        phaseTimerTicks = DEAL_DURATION_TICKS;
        pendingEvents.add(PokerEvent.dealCards());
        setStatus("gui.overdeck.poker.status.dealing", String.valueOf(handNumber), "");
        persistenceDirty = true;
    }

    private void finishDealingAndBeginPreflop() {
        // Check if everyone is already all-in from posting blinds
        if (shouldGoDirectlyToAllInRunout()) {
            enterAllInRunout();
            return;
        }
        phase = PokerPhase.PREFLOP;
        updateTurnStatus();
        persistenceDirty = true;
    }

    private boolean applyBettingAction(PokerPlayerSeatState seat, PokerAction action) {
        int callNeeded = Math.max(0, currentStreetBet - seat.getStreetBet());
        int maxTotal = seat.getStreetBet() + seat.getChips();

        switch (action.type()) {
            case FOLD -> {
                seat.setFolded(true);
                seat.setActedThisStreet(true);
                seat.setLastAction(PokerLastAction.FOLD, 0);
                pendingEvents.add(PokerEvent.playerFold(seat.getUuid()));
                if (countInCurrentHand() <= 1) {
                    resolveUncontestedWin();
                    return true;
                }
            }
            case CHECK_OR_CALL -> {
                if (callNeeded == 0) {
                    seat.setActedThisStreet(true);
                    seat.setLastAction(PokerLastAction.CHECK, 0);
                    pendingEvents.add(PokerEvent.playerCheck(seat.getUuid()));
                } else {
                    int paid = seat.commitChips(callNeeded);
                    seat.setActedThisStreet(true);
                    if (seat.isAllIn()) {
                        seat.setLastAction(PokerLastAction.ALL_IN, seat.getStreetBet());
                        pendingEvents.add(PokerEvent.playerAllIn(seat.getUuid(), paid));
                    } else {
                        seat.setLastAction(PokerLastAction.CALL, paid);
                        pendingEvents.add(PokerEvent.playerCall(seat.getUuid(), paid));
                    }
                }
            }
            case BET_OR_RAISE, ALL_IN -> {
                int targetTotal = (action.type() == PokerAction.ActionType.ALL_IN)
                        ? maxTotal
                        : Math.min(maxTotal, action.value());

                // If target doesn't exceed current bet, treat as call/all-in call if valid
                if (targetTotal <= currentStreetBet) {
                    if (targetTotal == maxTotal && callNeeded > 0) {
                        int paid = seat.commitChips(callNeeded);
                        seat.setActedThisStreet(true);
                        seat.setLastAction(PokerLastAction.ALL_IN, seat.getStreetBet());
                        pendingEvents.add(PokerEvent.playerAllIn(seat.getUuid(), paid));
                    } else {
                        return false;
                    }
                } else {
                    int raiseDelta = targetTotal - currentStreetBet;
                    if (targetTotal < maxTotal && raiseDelta < minRaiseIncrement) {
                        targetTotal = Math.min(maxTotal, currentStreetBet + minRaiseIncrement);
                        raiseDelta = targetTotal - currentStreetBet;
                    }
                    boolean wasOpeningBet = (currentStreetBet == 0);
                    int toCommit = targetTotal - seat.getStreetBet();
                    seat.commitChips(toCommit);
                    currentStreetBet = targetTotal;
                    if (raiseDelta >= minRaiseIncrement) {
                        minRaiseIncrement = raiseDelta;
                    }
                    // Other actionable players must respond to the higher bet
                    for (PokerPlayerSeatState other : matchPlayers) {
                        if (other != seat && other.canActInBetting()) {
                            other.setActedThisStreet(false);
                        }
                    }
                    seat.setActedThisStreet(true);
                    if (seat.isAllIn()) {
                        seat.setLastAction(PokerLastAction.ALL_IN, targetTotal);
                        pendingEvents.add(PokerEvent.playerAllIn(seat.getUuid(), targetTotal));
                    } else {
                        seat.setLastAction(wasOpeningBet ? PokerLastAction.BET : PokerLastAction.RAISE, targetTotal);
                        pendingEvents.add(PokerEvent.playerBetOrRaise(seat.getUuid(), targetTotal));
                    }
                }
            }
            default -> {
                return false;
            }
        }

        advanceTurnOrStreet();
        persistenceDirty = true;
        return true;
    }

    private void advanceTurnOrStreet() {
        if (isBettingRoundComplete()) {
            advanceToNextStreet();
            return;
        }
        int next = findNextActionableSeatExclusive(activeSeatIndex);
        if (next < 0) {
            advanceToNextStreet();
            return;
        }
        activeSeatIndex = next;
        updateTurnStatus();
    }

    private boolean isBettingRoundComplete() {
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.canActInBetting()) {
                if (!seat.hasActedThisStreet() || seat.getStreetBet() < currentStreetBet) {
                    return false;
                }
            }
        }
        return true;
    }

    private void advanceToNextStreet() {
        if (phase == PokerPhase.RIVER) {
            resolveShowdown();
            return;
        }

        // Reset per-street betting state
        for (PokerPlayerSeatState seat : matchPlayers) {
            seat.resetForNewStreet();
        }
        currentStreetBet = 0;
        minRaiseIncrement = getCurrentBigBlind();

        // If 0 or 1 players can still bet, reveal remaining cards dramatically in ALL_IN_RUNOUT
        if (shouldGoDirectlyToAllInRunout()) {
            enterAllInRunout();
            return;
        }

        switch (phase) {
            case PREFLOP -> {
                dealCommunityCards(3);
                phase = PokerPhase.FLOP;
                pendingEvents.add(PokerEvent.streetRevealed(PokerEvent.EventType.FLOP_REVEALED));
            }
            case FLOP -> {
                dealCommunityCards(1);
                phase = PokerPhase.TURN;
                pendingEvents.add(PokerEvent.streetRevealed(PokerEvent.EventType.TURN_REVEALED));
            }
            case TURN -> {
                dealCommunityCards(1);
                phase = PokerPhase.RIVER;
                pendingEvents.add(PokerEvent.streetRevealed(PokerEvent.EventType.RIVER_REVEALED));
            }
            default -> {
                resolveShowdown();
                return;
            }
        }

        // Postflop first to act: first actionable seat clockwise left of Dealer
        activeSeatIndex = findNextActionableSeatExclusive(dealerSeatIndex);
        if (activeSeatIndex < 0) {
            enterAllInRunout();
            return;
        }
        updateTurnStatus();
    }

    private boolean shouldGoDirectlyToAllInRunout() {
        int inHand = countInCurrentHand();
        if (inHand <= 1) {
            return false;
        }
        int canAct = 0;
        boolean anyoneFacingBet = false;
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.canActInBetting()) {
                canAct++;
                if (seat.getStreetBet() < currentStreetBet) {
                    anyoneFacingBet = true;
                }
            }
        }
        return canAct <= 1 && !anyoneFacingBet;
    }

    private void enterAllInRunout() {
        if (communityCards.size() >= 5) {
            resolveShowdown();
            return;
        }
        phase = PokerPhase.ALL_IN_RUNOUT;
        activeSeatIndex = -1;
        phaseTimerTicks = RUNOUT_STEP_TICKS;
        setStatus("gui.overdeck.poker.status.all_in_runout", "", "");
        persistenceDirty = true;
    }

    private void advanceAllInRunoutStep() {
        int boardSize = communityCards.size();
        if (boardSize == 0) {
            dealCommunityCards(3);
            pendingEvents.add(PokerEvent.streetRevealed(PokerEvent.EventType.FLOP_REVEALED));
            phaseTimerTicks = RUNOUT_STEP_TICKS;
        } else if (boardSize == 3) {
            dealCommunityCards(1);
            pendingEvents.add(PokerEvent.streetRevealed(PokerEvent.EventType.TURN_REVEALED));
            phaseTimerTicks = RUNOUT_STEP_TICKS;
        } else if (boardSize == 4) {
            dealCommunityCards(1);
            pendingEvents.add(PokerEvent.streetRevealed(PokerEvent.EventType.RIVER_REVEALED));
            phaseTimerTicks = RUNOUT_STEP_TICKS;
        } else {
            resolveShowdown();
            return;
        }
        persistenceDirty = true;
    }

    private void dealCommunityCards(int count) {
        // Burn 1 card per street (authentic Hold'em)
        deck.draw();
        for (int i = 0; i < count; i++) {
            Card c = deck.draw();
            if (c != null) {
                communityCards.add(c);
            }
        }
    }

    private void resolveUncontestedWin() {
        PokerPlayerSeatState survivor = null;
        for (PokerPlayerSeatState seat : matchPlayers) {
            if (seat.isInCurrentHand()) {
                survivor = seat;
                break;
            }
        }
        int totalPot = getPotTotal();
        winnerUuids.clear();
        showdownPayouts.clear();
        winningHighlightCardIds.clear();
        winningHandRank = null;

        if (survivor != null) {
            survivor.awardChips(totalPot, true);
            survivor.setLastAction(PokerLastAction.WIN, totalPot);
            winnerUuids.add(survivor.getUuid());
            showdownPayouts.put(survivor.getUuid(), totalPot);
            pendingEvents.add(PokerEvent.showdownWin(survivor.getUuid(), totalPot, null));
            setStatus("gui.overdeck.poker.status.fold_win", survivor.getName(), String.valueOf(totalPot));
        }

        phase = PokerPhase.HAND_SHOWDOWN;
        activeSeatIndex = -1;
        phaseTimerTicks = SHOWDOWN_DURATION_TICKS / 2;
        persistenceDirty = true;
    }

    private void resolveShowdown() {
        Map<UUID, Integer> contributions = new LinkedHashMap<>();
        Set<UUID> foldedSet = new HashSet<>();
        Map<UUID, PokerHandEvaluation> evaluations = new HashMap<>();

        for (PokerPlayerSeatState seat : matchPlayers) {
            contributions.put(seat.getUuid(), seat.getTotalHandContribution());
            if (!seat.isInCurrentHand()) {
                foldedSet.add(seat.getUuid());
            } else {
                List<Card> all = new ArrayList<>(seat.getHoleCards().size() + communityCards.size());
                all.addAll(seat.getHoleCards());
                all.addAll(communityCards);
                evaluations.put(seat.getUuid(), PokerHandEvaluator.evaluate(all));
            }
        }

        List<UUID> oddChipOrder = buildClockwiseOrderFromLeftOfDealer();
        PokerPotManager.PayoutResult result = PokerPotManager.resolvePayouts(
                contributions, foldedSet, evaluations, oddChipOrder);

        winnerUuids.clear();
        showdownPayouts.clear();
        winningHighlightCardIds.clear();
        winningHandRank = null;

        winnerUuids.addAll(result.primaryWinnerUuids());
        showdownPayouts.putAll(result.winningsByPlayer());

        Set<Integer> highlightIds = new LinkedHashSet<>();
        for (UUID wUuid : winnerUuids) {
            PokerHandEvaluation eval = evaluations.get(wUuid);
            if (eval != null) {
                if (winningHandRank == null) {
                    winningHandRank = eval.rank();
                }
                for (Card c : eval.bestFiveCards()) {
                    highlightIds.add(c.getId());
                }
            }
        }
        winningHighlightCardIds.addAll(highlightIds);

        for (Map.Entry<UUID, Integer> entry : showdownPayouts.entrySet()) {
            PokerPlayerSeatState seat = findSeatByUuid(entry.getKey());
            if (seat != null && entry.getValue() > 0) {
                boolean isPrimaryWinner = winnerUuids.contains(entry.getKey());
                seat.awardChips(entry.getValue(), isPrimaryWinner);
                if (isPrimaryWinner) {
                    seat.setLastAction(PokerLastAction.WIN, entry.getValue());
                }
            }
        }

        if (!winnerUuids.isEmpty()) {
            UUID firstWinner = winnerUuids.get(0);
            int primaryAmount = showdownPayouts.getOrDefault(firstWinner, 0);
            pendingEvents.add(PokerEvent.showdownWin(firstWinner, primaryAmount, winningHandRank));

            if (winnerUuids.size() == 1) {
                PokerPlayerSeatState wSeat = findSeatByUuid(firstWinner);
                String name = wSeat != null ? wSeat.getName() : "";
                setStatus("gui.overdeck.poker.status.showdown_win", name, String.valueOf(primaryAmount));
            } else {
                setStatus("gui.overdeck.poker.status.split_pot", String.valueOf(winnerUuids.size()), String.valueOf(getPotTotal()));
            }
        }

        phase = PokerPhase.HAND_SHOWDOWN;
        activeSeatIndex = -1;
        phaseTimerTicks = SHOWDOWN_DURATION_TICKS;
        persistenceDirty = true;
    }

    private void resetToLobby() {
        phase = PokerPhase.LOBBY;
        phaseBeforePause = PokerPhase.LOBBY;
        phaseTimerTicks = 0;
        autoContinueTicks = 0;
        botCount = 0;
        selectedCatalogIndex = DEFAULT_CATALOG_INDEX;
        communityCards.clear();
        matchPlayers.clear();
        winnerUuids.clear();
        showdownPayouts.clear();
        winningHighlightCardIds.clear();
        winningHandRank = null;
        matchChampionUuid = null;
        matchChampionName = "";
        activeSeatIndex = -1;
        dealerSeatIndex = -1;
        currentStreetBet = 0;
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        rebuildEffectiveLobbySeats();
        updateLobbyStatus();
        persistenceDirty = true;
    }

    // ---- Snapshot & world render state builders ----

    @Override
    public PokerClientSnapshot buildSnapshotFor(UUID viewerUuid) {
        if (phase == PokerPhase.LOBBY) {
            return buildLobbySnapshot(viewerUuid);
        }

        PokerPlayerSeatState viewerSeat = findSeatByUuid(viewerUuid);
        boolean spectator = (viewerSeat == null);
        boolean pausedLeaver = (phase == PokerPhase.PAUSED_MISSING_PLAYER)
                && viewerUuid != null && pausedMissingPlayerUuids.contains(viewerUuid);
        int pausedLeaverSeat = (pausedLeaver && viewerSeat != null) ? viewerSeat.getChairSlotIndex() : -1;

        List<Card> viewerHole = (viewerSeat != null && !viewerSeat.isFolded())
                ? viewerSeat.getHoleCards() : List.of();

        // Live Hand Helper evaluation (computed for viewer if enabled or during showdown/runout)
        PokerHandRank viewerRank = null;
        int viewerPrimaryVal = 0;
        int viewerSecondaryVal = 0;
        PokerDrawHint viewerDraw = PokerDrawHint.NONE;
        List<Integer> viewerBestIds = List.of();
        if (!viewerHole.isEmpty() && (helperMode.showsHandHelper() || phase.isRevealPhase())) {
            PokerHandEvaluation eval = PokerHandEvaluator.evaluateWithDrawHint(viewerHole, communityCards);
            viewerRank = eval.rank();
            viewerPrimaryVal = eval.primaryRankValue();
            viewerSecondaryVal = eval.secondaryRankValue();
            viewerDraw = helperMode.showsHandHelper() ? eval.drawHint() : PokerDrawHint.NONE;
            viewerBestIds = eval.bestFiveCards().stream().map(Card::getId).toList();
        }

        boolean revealOthers = phase.isRevealPhase() && countInCurrentHand() >= 2;
        List<PokerClientSnapshot.SeatView> seatViews = new ArrayList<>(matchPlayers.size());
        List<TableGameSnapshot.BotSeatOption> botOptions = new ArrayList<>();

        for (int i = 0; i < matchPlayers.size(); i++) {
            PokerPlayerSeatState s = matchPlayers.get(i);
            boolean isViewer = viewerSeat == s;
            boolean showCards = !s.isFolded() && !s.getHoleCards().isEmpty() && (isViewer || revealOthers);
            List<Card> revealed = showCards ? s.getHoleCards() : List.of();
            PokerHandRank revRank = null;
            if (showCards && phase.isRevealPhase() && communityCards.size() >= 3) {
                List<Card> combined = new ArrayList<>(s.getHoleCards().size() + communityCards.size());
                combined.addAll(s.getHoleCards());
                combined.addAll(communityCards);
                revRank = PokerHandEvaluator.evaluate(combined).rank();
            }
            seatViews.add(new PokerClientSnapshot.SeatView(
                    s.getUuid(),
                    s.getName(),
                    s.isBot(),
                    s.getChairSlotIndex(),
                    s.getChips(),
                    s.getStreetBet(),
                    s.isFolded(),
                    s.isAllIn(),
                    s.isBusted(),
                    i == dealerSeatIndex,
                    i == activeSeatIndex && phase.isBettingStreet(),
                    s.getLastAction(),
                    s.getLastActionAmount(),
                    s.isFolded() ? 0 : s.getHoleCards().size(),
                    revealed,
                    revRank,
                    showdownPayouts.getOrDefault(s.getUuid(), 0),
                    s.getHandsWon()
            ));
            if (s.isBot() && phase.isInMatch()) {
                botOptions.add(new TableGameSnapshot.BotSeatOption(s.getChairSlotIndex(), s.getName()));
            }
        }

        boolean viewerTurn = !spectator && phase.isBettingStreet()
                && activeSeatIndex >= 0 && activeSeatIndex < matchPlayers.size()
                && matchPlayers.get(activeSeatIndex) == viewerSeat
                && viewerSeat.canActInBetting();

        int callAmount = viewerTurn ? Math.max(0, currentStreetBet - viewerSeat.getStreetBet()) : 0;
        boolean canCheck = viewerTurn && callAmount == 0;
        int maxRaiseTotal = viewerTurn ? (viewerSeat.getStreetBet() + viewerSeat.getChips()) : 0;
        int minRaiseTotal = viewerTurn ? Math.min(maxRaiseTotal, currentStreetBet + minRaiseIncrement) : 0;
        boolean canRebuy = !spectator && !viewerSeat.isBot()
                && gameMode == PokerGameMode.CASH_GAME
                && viewerSeat.getChips() <= 0
                && phase.isInMatch() && phase != PokerPhase.PAUSED_MISSING_PLAYER;

        int presentHumans = countPresentHumanMatchPlayers();
        int requiredVotes = TablePauseVotes.requiredMajorityVotes(presentHumans);

        return new PokerClientSnapshot(
                viewerUuid,
                spectator,
                phase,
                gameMode,
                startingStack,
                blindLevel,
                helperMode,
                botCount,
                selectedCatalogIndex,
                handNumber,
                blindEscalationLevel,
                getCurrentSmallBlind(),
                getCurrentBigBlind(),
                getPotTotal(),
                currentStreetBet,
                dealerSeatIndex,
                activeSeatIndex,
                communityCards,
                viewerHole,
                viewerRank,
                viewerPrimaryVal,
                viewerSecondaryVal,
                viewerDraw,
                viewerBestIds,
                winningHighlightCardIds,
                winnerUuids,
                winningHandRank,
                matchChampionUuid,
                matchChampionName,
                seatViews,
                viewerTurn,
                canCheck,
                callAmount,
                minRaiseTotal,
                maxRaiseTotal,
                canRebuy,
                statusKey,
                statusArg1,
                statusArg2,
                pausedLeaver,
                pausedLeaverSeat,
                buildMissingNames(),
                pauseReplaceVotes.size(),
                requiredVotes,
                viewerUuid != null && pauseReplaceVotes.contains(viewerUuid),
                botOptions,
                autoContinueTicks
        );
    }

    private PokerClientSnapshot buildLobbySnapshot(UUID viewerUuid) {
        boolean spectator = !canControlTable(viewerUuid);
        List<PokerClientSnapshot.SeatView> seatViews = new ArrayList<>(currentlySeated.size());
        for (SeatPlayerInfo info : currentlySeated) {
            seatViews.add(new PokerClientSnapshot.SeatView(
                    info.uuid(),
                    info.name(),
                    BotIdentityRegistry.isBotUuid(info.uuid()),
                    info.chairSlotIndex(),
                    startingStack.chips(),
                    0,
                    false,
                    false,
                    false,
                    false,
                    false,
                    PokerLastAction.NONE,
                    0,
                    0,
                    List.of(),
                    null,
                    0,
                    0
            ));
        }
        return new PokerClientSnapshot(
                viewerUuid,
                spectator,
                PokerPhase.LOBBY,
                gameMode,
                startingStack,
                blindLevel,
                helperMode,
                botCount,
                selectedCatalogIndex,
                0,
                0,
                blindLevel.smallBlind(),
                blindLevel.bigBlind(),
                0,
                0,
                -1,
                -1,
                List.of(),
                List.of(),
                null,
                0,
                0,
                PokerDrawHint.NONE,
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                "",
                seatViews,
                false,
                false,
                0,
                0,
                0,
                false,
                statusKey,
                statusArg1,
                statusArg2,
                false,
                -1,
                "",
                0,
                1,
                false,
                List.of(),
                0
        );
    }

    public PokerWorldRenderState buildWorldRenderState() {
        if (phase == PokerPhase.LOBBY) {
            return PokerWorldRenderState.EMPTY;
        }
        boolean revealCards = phase.isRevealPhase() && countInCurrentHand() >= 2;
        int dealerSlot = (dealerSeatIndex >= 0 && dealerSeatIndex < matchPlayers.size())
                ? matchPlayers.get(dealerSeatIndex).getChairSlotIndex() : -1;
        int activeSlot = (phase.isBettingStreet() && activeSeatIndex >= 0 && activeSeatIndex < matchPlayers.size())
                ? matchPlayers.get(activeSeatIndex).getChairSlotIndex() : -1;

        List<PokerWorldRenderState.SeatRenderEntry> entries = new ArrayList<>(matchPlayers.size());
        for (PokerPlayerSeatState s : matchPlayers) {
            List<Card> revealed = (revealCards && !s.isFolded()) ? s.getHoleCards() : List.of();
            entries.add(new PokerWorldRenderState.SeatRenderEntry(
                    s.getChairSlotIndex(),
                    s.getUuid(),
                    s.getName(),
                    s.isBot(),
                    s.getChips(),
                    s.getStreetBet(),
                    s.isFolded(),
                    s.isAllIn(),
                    s.isBusted(),
                    s.getLastAction(),
                    s.getLastActionAmount(),
                    s.isFolded() ? 0 : s.getHoleCards().size(),
                    revealed
            ));
        }

        return new PokerWorldRenderState(
                phase,
                communityCards,
                getPotTotal(),
                dealerSlot,
                activeSlot,
                winningHighlightCardIds,
                entries
        );
    }

    // ---- Helpers ----

    private void rebuildEffectiveLobbySeats() {
        int maxAllowedBots = Math.min(MAX_BOTS, Math.max(0, MAX_PLAYERS - humanSeated.size()));
        if (botCount > maxAllowedBots) {
            botCount = maxAllowedBots;
        }
        currentlySeated.clear();
        currentlySeated.addAll(BotIdentityRegistry.buildEffectiveSeats(humanSeated, botCount, MAX_PLAYERS));
    }

    private List<Integer> getAliveSeatIndices() {
        List<Integer> alive = new ArrayList<>(matchPlayers.size());
        for (int i = 0; i < matchPlayers.size(); i++) {
            PokerPlayerSeatState s = matchPlayers.get(i);
            if (!s.isBusted() && s.getChips() > 0) {
                alive.add(i);
            }
        }
        return alive;
    }

    private int countSeatsWithChips() {
        int count = 0;
        for (PokerPlayerSeatState s : matchPlayers) {
            if (s.getChips() > 0) count++;
        }
        return count;
    }

    private int countInCurrentHand() {
        int count = 0;
        for (PokerPlayerSeatState s : matchPlayers) {
            if (s.isInCurrentHand()) count++;
        }
        return count;
    }

    private int findNextAliveSeat(int fromIndex) {
        int n = matchPlayers.size();
        for (int step = 1; step <= n; step++) {
            int idx = Math.floorMod(fromIndex + step, n);
            PokerPlayerSeatState s = matchPlayers.get(idx);
            if (!s.isBusted() && s.getChips() > 0) {
                return idx;
            }
        }
        return -1;
    }

    private int findNextActionableSeatInclusive(int fromIndex) {
        int n = matchPlayers.size();
        for (int step = 0; step < n; step++) {
            int idx = Math.floorMod(fromIndex + step, n);
            if (matchPlayers.get(idx).canActInBetting()) {
                return idx;
            }
        }
        return -1;
    }

    private int findNextActionableSeatExclusive(int fromIndex) {
        int n = matchPlayers.size();
        for (int step = 1; step <= n; step++) {
            int idx = Math.floorMod(fromIndex + step, n);
            if (matchPlayers.get(idx).canActInBetting()) {
                return idx;
            }
        }
        return -1;
    }

    private List<UUID> buildClockwiseOrderFromLeftOfDealer() {
        int n = matchPlayers.size();
        List<UUID> order = new ArrayList<>(n);
        int start = dealerSeatIndex < 0 ? 0 : dealerSeatIndex;
        for (int step = 1; step <= n; step++) {
            order.add(matchPlayers.get(Math.floorMod(start + step, n)).getUuid());
        }
        return order;
    }

    private PokerPlayerSeatState findSeatByUuid(UUID uuid) {
        if (uuid == null) return null;
        for (PokerPlayerSeatState s : matchPlayers) {
            if (s.getUuid().equals(uuid)) return s;
        }
        return null;
    }

    private int countPresentHumanMatchPlayers() {
        int count = 0;
        for (PokerPlayerSeatState s : matchPlayers) {
            if (!s.isBot() && !pausedMissingPlayerUuids.contains(s.getUuid())) {
                count++;
            }
        }
        return count;
    }

    private String buildMissingNames() {
        if (pausedMissingPlayerUuids.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        for (PokerPlayerSeatState s : matchPlayers) {
            if (pausedMissingPlayerUuids.contains(s.getUuid())) {
                names.add(s.getName());
            }
        }
        return String.join(", ", names);
    }

    private void updateLobbyStatus() {
        if (currentlySeated.size() >= MIN_PLAYERS) {
            setStatus("gui.overdeck.status.lobby_ready", String.valueOf(currentlySeated.size()), "");
        } else {
            setStatus("gui.overdeck.status.lobby_waiting", "", "");
        }
    }

    private void updateTurnStatus() {
        if (activeSeatIndex >= 0 && activeSeatIndex < matchPlayers.size()) {
            setStatus("gui.overdeck.poker.status.player_turn", matchPlayers.get(activeSeatIndex).getName(), "");
        }
    }

    private void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key == null ? "" : key;
        this.statusArg1 = arg1 == null ? "" : arg1;
        this.statusArg2 = arg2 == null ? "" : arg2;
    }
}
