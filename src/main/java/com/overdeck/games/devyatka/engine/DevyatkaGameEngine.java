package com.overdeck.games.devyatka.engine;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEngine;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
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
 * Pure Java, server-authoritative game engine for Russian "Devyatka" (Nines / Fantan).
 * Supports 2–6 players/bots strictly clockwise around the table, 36 or 52-card decks,
 * mandatory 9♦ opening move, classic or free-pass rules, and First-Winner or Until-Last end modes.
 */
public final class DevyatkaGameEngine implements TableGameEngine {
    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;
    public static final int MAX_BOTS = 5;
    public static final int DEAL_DURATION_TICKS = 14;
    public static final int DEFAULT_CATALOG_INDEX = 2;

    private final Random random;
    private final List<SeatPlayerInfo> humanSeated = new ArrayList<>();
    private final List<SeatPlayerInfo> currentlySeated = new ArrayList<>();
    private int botCount = 0;

    private DevyatkaPhase phase = DevyatkaPhase.LOBBY;
    private DevyatkaPhase phaseBeforePause = DevyatkaPhase.LOBBY;
    private DevyatkaDeckSize deckSize = DevyatkaDeckSize.DECK_36;
    private DevyatkaEndMode endMode = DevyatkaEndMode.FIRST_WINNER;
    private boolean freePassEnabled = false;
    private int selectedCatalogIndex = DEFAULT_CATALOG_INDEX;

    private DevyatkaBoardState board = new DevyatkaBoardState(DevyatkaDeckSize.DECK_36);
    private final List<DevyatkaPlayerSeatState> matchPlayers = new ArrayList<>();
    private final Map<UUID, DevyatkaPlayerSessionStats> sessionStats = new HashMap<>();
    private int roundsPlayed = 0;

    private int activePlayerIndex = -1;
    private int consecutivePasses = 0;
    private int nextFinishPlace = 1;
    private Card lastPlayedCard = null;
    private UUID lastPlayedByUuid = null;
    private UUID winnerUuid = null;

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

    public DevyatkaGameEngine() {
        this(new SecureRandom());
    }

    public DevyatkaGameEngine(Random random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    // ---- Accessors (for codecs & tests) ----

    public DevyatkaPhase getPhase() { return phase; }
    public void setPhase(DevyatkaPhase phase) { if (phase != null) this.phase = phase; }
    public DevyatkaDeckSize getDeckSize() { return deckSize; }
    public void setDeckSize(DevyatkaDeckSize deckSize) {
        if (deckSize != null) {
            this.deckSize = deckSize;
            if (phase == DevyatkaPhase.LOBBY) {
                this.board = new DevyatkaBoardState(deckSize);
            }
        }
    }
    public DevyatkaEndMode getEndMode() { return endMode; }
    public void setEndMode(DevyatkaEndMode endMode) { if (endMode != null) this.endMode = endMode; }
    public boolean isFreePassEnabled() { return freePassEnabled; }
    public void setFreePassEnabled(boolean freePassEnabled) { this.freePassEnabled = freePassEnabled; }
    public int getSelectedCatalogIndex() { return selectedCatalogIndex; }
    public void setSelectedCatalogIndex(int idx) { this.selectedCatalogIndex = Math.max(0, idx); }
    public int getRoundsPlayed() { return roundsPlayed; }
    public void setRoundsPlayed(int roundsPlayed) { this.roundsPlayed = Math.max(0, roundsPlayed); }
    public DevyatkaBoardState getBoard() { return board; }
    public void setBoard(DevyatkaBoardState board) { if (board != null) this.board = board; }
    public int getActivePlayerIndex() { return activePlayerIndex; }
    public void setActivePlayerIndex(int idx) { this.activePlayerIndex = idx; }
    public int getConsecutivePasses() { return consecutivePasses; }
    public void setConsecutivePasses(int passes) { this.consecutivePasses = Math.max(0, passes); }
    public int getNextFinishPlace() { return nextFinishPlace; }
    public void setNextFinishPlace(int place) { this.nextFinishPlace = Math.max(1, place); }
    public Card getLastPlayedCard() { return lastPlayedCard; }
    public void setLastPlayedCard(Card card) { this.lastPlayedCard = card; }
    public UUID getLastPlayedByUuid() { return lastPlayedByUuid; }
    public void setLastPlayedByUuid(UUID uuid) { this.lastPlayedByUuid = uuid; }
    public UUID getWinnerUuid() { return winnerUuid; }
    public void setWinnerUuid(UUID uuid) { this.winnerUuid = uuid; }
    public List<DevyatkaPlayerSeatState> getMatchPlayersView() { return Collections.unmodifiableList(matchPlayers); }
    public List<DevyatkaPlayerSeatState> getMutableMatchPlayers() { return matchPlayers; }
    public List<SeatPlayerInfo> getCurrentlySeatedView() { return Collections.unmodifiableList(currentlySeated); }
    public Map<UUID, DevyatkaPlayerSessionStats> getSessionStatsView() { return Collections.unmodifiableMap(sessionStats); }
    public void putSessionStats(UUID uuid, DevyatkaPlayerSessionStats stats) {
        if (uuid != null && stats != null) sessionStats.put(uuid, stats);
    }

    public UUID getActivePlayerUuid() {
        return (activePlayerIndex >= 0 && activePlayerIndex < matchPlayers.size())
                ? matchPlayers.get(activePlayerIndex).getUuid()
                : null;
    }

    @Override
    public int getMinPlayers() { return MIN_PLAYERS; }

    @Override
    public int getMaxPlayers() { return MAX_PLAYERS; }

    @Override
    public boolean isInMatch() { return phase.isInMatch(); }

    @Override
    public boolean isFinished() { return phase == DevyatkaPhase.ROUND_END; }

    @Override
    public BettingRuleProfile getBettingProfile(TableBettingConfig config) {
        return endMode == DevyatkaEndMode.UNTIL_LAST
                ? BettingRuleProfile.ranked7030(2, true)
                : BettingRuleProfile.winnerTakesAll(2, true);
    }

    @Override
    public boolean isStartMatchAction(TableGameAction action) {
        return action instanceof DevyatkaAction da && da.type() == DevyatkaAction.ActionType.START_GAME;
    }

    @Override
    public List<UUID> getBettingParticipantUuids() {
        if (phase == DevyatkaPhase.LOBBY) {
            return currentlySeated.stream().map(SeatPlayerInfo::uuid).toList();
        }
        return matchPlayers.stream().map(DevyatkaPlayerSeatState::getUuid).toList();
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
        if (phase != DevyatkaPhase.ROUND_END) {
            return Optional.empty();
        }
        if (endMode == DevyatkaEndMode.UNTIL_LAST) {
            List<UUID> ranked = matchPlayers.stream()
                    .sorted(Comparator.comparingInt(ps -> ps.getFinishPlace() > 0 ? ps.getFinishPlace() : Integer.MAX_VALUE))
                    .map(DevyatkaPlayerSeatState::getUuid)
                    .toList();
            return Optional.of(TableMatchOutcome.ranked(ranked));
        }
        if (winnerUuid == null) {
            return Optional.of(TableMatchOutcome.drawOutcome());
        }
        return Optional.of(TableMatchOutcome.winnerTakesAll(List.of(winnerUuid)));
    }

    @Override
    public boolean isLobby() { return phase == DevyatkaPhase.LOBBY; }

    @Override
    public int getAutoContinueTicks() { return autoContinueTicks; }

    @Override
    public void setAutoContinueTicks(int ticks) { this.autoContinueTicks = Math.max(0, ticks); }

    @Override
    public boolean autoContinueNextRound() {
        if (phase != DevyatkaPhase.ROUND_END) return false;
        if (humanSeated.isEmpty() || currentlySeated.size() < MIN_PLAYERS) {
            return false;
        }
        autoContinueTicks = 0;
        return startWithDeck(null);
    }

    @Override
    public boolean forceReturnToLobby() {
        phase = DevyatkaPhase.LOBBY;
        autoContinueTicks = 0;
        matchPlayers.clear();
        sessionStats.clear();
        roundsPlayed = 0;
        setLobbyBotCount(0);
        deckSize = DevyatkaDeckSize.DECK_36;
        endMode = DevyatkaEndMode.FIRST_WINNER;
        freePassEnabled = false;
        selectedCatalogIndex = DEFAULT_CATALOG_INDEX;
        board = new DevyatkaBoardState(deckSize);
        activePlayerIndex = -1;
        consecutivePasses = 0;
        nextFinishPlace = 1;
        lastPlayedCard = null;
        lastPlayedByUuid = null;
        winnerUuid = null;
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
        if (phase != DevyatkaPhase.LOBBY && phase != DevyatkaPhase.ROUND_END) return false;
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
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                if (ps.getUuid().equals(actorUuid)) return true;
            }
        }
        return false;
    }

    private UUID getHostUuid() {
        if (!humanSeated.isEmpty()) return humanSeated.get(0).uuid();
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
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

        if (phase.isActivePlay() || phase == DevyatkaPhase.PAUSED) {
            for (DevyatkaPlayerSeatState ps : matchPlayers) {
                if (!BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                    boolean seatedNow = seen.contains(ps.getUuid());
                    if (seatedNow && ps.isLeftTable()) {
                        ps.setLeftTable(false);
                        pausedMissingPlayerUuids.remove(ps.getUuid());
                        changed = true;
                    }
                }
            }
            if (phase == DevyatkaPhase.PAUSED && pausedMissingPlayerUuids.isEmpty()) {
                pauseReplaceVotes.clear();
                phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : DevyatkaPhase.PLAYING;
                restoreActivePhaseStatus();
                changed = true;
            }
            List<UUID> leftNow = new ArrayList<>();
            for (DevyatkaPlayerSeatState ps : matchPlayers) {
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
        if (phase.isActivePlay() || phase == DevyatkaPhase.PAUSED) {
            if (handlePlayerLeftMidMatch(playerUuid)) {
                return true;
            }
        }
        return removed;
    }

    private boolean handlePlayerLeftMidMatch(UUID playerUuid) {
        DevyatkaPlayerSeatState leaver = findPlayer(playerUuid);
        if (leaver == null || leaver.isLeftTable()) {
            return false;
        }
        leaver.setLeftTable(true);
        pausedMissingPlayerUuids.add(playerUuid);

        int presentHumans = 0;
        int totalHumans = 0;
        int totalBots = 0;
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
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
        if (phase != DevyatkaPhase.PAUSED) {
            phaseBeforePause = phase;
            pauseReplaceVotes.clear();
        }
        phase = DevyatkaPhase.PAUSED;
        setStatus("gui.overdeck.status.paused_player_left", getPausedLeaverNames(), "");
        persistenceDirty = true;
        return true;
    }

    private String getPausedLeaverNames() {
        if (pausedMissingPlayerUuids.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (UUID uid : pausedMissingPlayerUuids) {
            DevyatkaPlayerSeatState ps = findPlayer(uid);
            if (ps != null) {
                names.add(ps.getName());
            }
        }
        return String.join(", ", names);
    }

    private void restoreActivePhaseStatus() {
        if (phase == DevyatkaPhase.DEALING) {
            setStatus("gui.overdeck.devyatka.status.dealing", "", "");
        } else if (phase == DevyatkaPhase.PLAYING) {
            updatePlayingStatus();
        }
    }

    // ---- Actions ----

    @Override
    public boolean handleAction(UUID actorUuid, TableGameAction action) {
        if (!(action instanceof DevyatkaAction dev)) return false;
        boolean changed = switch (dev.type()) {
            case CYCLE_DECK_SIZE -> cycleDeckSize(actorUuid);
            case TOGGLE_END_MODE -> toggleEndMode(actorUuid);
            case TOGGLE_FREE_PASS -> toggleFreePass(actorUuid);
            case ADD_BOT -> addBot(actorUuid);
            case REMOVE_BOT -> removeBot(actorUuid);
            case START_GAME -> startGame(actorUuid);
            case PLAY_CARD -> playCard(actorUuid, dev.value());
            case PASS -> passTurn(actorUuid);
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
        if ((phase != DevyatkaPhase.LOBBY && phase != DevyatkaPhase.ROUND_END) || !canControlTable(actorUuid)) {
            return false;
        }
        deckSize = deckSize.toggle();
        if (phase == DevyatkaPhase.LOBBY) {
            board = new DevyatkaBoardState(deckSize);
        }
        return true;
    }

    public boolean toggleEndMode(UUID actorUuid) {
        if ((phase != DevyatkaPhase.LOBBY && phase != DevyatkaPhase.ROUND_END) || !canControlTable(actorUuid)) {
            return false;
        }
        endMode = endMode.toggle();
        return true;
    }

    public boolean toggleFreePass(UUID actorUuid) {
        if ((phase != DevyatkaPhase.LOBBY && phase != DevyatkaPhase.ROUND_END) || !canControlTable(actorUuid)) {
            return false;
        }
        freePassEnabled = !freePassEnabled;
        return true;
    }

    public boolean addBot(UUID actorUuid) {
        if ((phase != DevyatkaPhase.LOBBY && phase != DevyatkaPhase.ROUND_END) || !canControlTable(actorUuid)) {
            return false;
        }
        int maxBotsAllowed = Math.max(0, MAX_PLAYERS - humanSeated.size());
        if (botCount >= maxBotsAllowed || botCount >= MAX_BOTS) return false;
        botCount++;
        rebuildEffectiveSeated();
        return true;
    }

    public boolean removeBot(UUID actorUuid) {
        if ((phase != DevyatkaPhase.LOBBY && phase != DevyatkaPhase.ROUND_END) || !canControlTable(actorUuid)) {
            return false;
        }
        if (botCount <= 0) return false;
        botCount--;
        rebuildEffectiveSeated();
        return true;
    }

    public boolean startGame(UUID actorUuid) {
        if (phase != DevyatkaPhase.LOBBY && phase != DevyatkaPhase.ROUND_END) return false;
        if (!canControlTable(actorUuid)) return false;
        return startWithDeck(null);
    }

    public boolean startNextRound(UUID actorUuid) {
        if (phase != DevyatkaPhase.ROUND_END || !canControlTable(actorUuid)) return false;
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
     * Starts a match with either a freshly shuffled deck or a deterministic preset deck (for tests).
     * Deals 100% of the deck clockwise and sets the holder of 9♦ as the first active player.
     */
    public boolean startWithDeck(List<Card> presetDeck) {
        if (currentlySeated.size() < MIN_PLAYERS || currentlySeated.size() > MAX_PLAYERS) {
            return false;
        }
        if (presetDeck == null && humanSeated.isEmpty()) {
            return false;
        }

        List<Card> deck = presetDeck != null ? new ArrayList<>(presetDeck) : deckSize.buildDeck();
        if (deck.size() != deckSize.getCardCount()) {
            return false;
        }
        if (presetDeck == null) {
            Deck.fisherYatesShuffle(deck, random);
        }

        matchPlayers.clear();
        for (SeatPlayerInfo info : currentlySeated) {
            matchPlayers.add(new DevyatkaPlayerSeatState(info.uuid(), info.name(), info.chairSlotIndex()));
        }

        int idx = 0;
        for (Card c : deck) {
            matchPlayers.get(idx % matchPlayers.size()).getHand().add(c);
            idx++;
        }

        board = new DevyatkaBoardState(deckSize);
        activePlayerIndex = findNineOfDiamondsHolder();
        if (activePlayerIndex < 0) {
            activePlayerIndex = 0;
        }

        consecutivePasses = 0;
        nextFinishPlace = 1;
        lastPlayedCard = null;
        lastPlayedByUuid = null;
        winnerUuid = null;
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        deckShufflePending = true;
        autoContinueTicks = 0;

        phase = DevyatkaPhase.DEALING;
        phaseTimerTicks = DEAL_DURATION_TICKS;
        setStatus("gui.overdeck.devyatka.status.dealing", "", "");
        persistenceDirty = true;
        return true;
    }

    private int findNineOfDiamondsHolder() {
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (matchPlayers.get(i).getHand().contains(DevyatkaBoardState.STARTING_CARD)) {
                return i;
            }
        }
        return -1;
    }

    public boolean playCard(UUID actorUuid, int cardId) {
        if (phase != DevyatkaPhase.PLAYING || actorUuid == null) return false;
        DevyatkaPlayerSeatState active = getActivePlayerState();
        if (active == null || active.isFinished() || !active.getUuid().equals(actorUuid)) {
            return false;
        }
        if (cardId < 0 || cardId >= Card.TOTAL_CARDS) {
            return false;
        }
        Card card = Card.fromId(cardId);
        if (!active.getHand().contains(card) || !board.canPlay(card)) {
            return false;
        }

        active.getHand().remove(card);
        board.play(card);
        lastPlayedCard = card;
        lastPlayedByUuid = active.getUuid();
        consecutivePasses = 0;
        active.setPassedLastTurn(false);
        pendingEvents.add(new DevyatkaEvent(DevyatkaEvent.EventType.CARD_PLAYED, active.getUuid(), card.getId(), card.suit().ordinal()));

        if (active.getHand().isEmpty()) {
            active.setFinishPlace(nextFinishPlace++);
            pendingEvents.add(new DevyatkaEvent(DevyatkaEvent.EventType.PLAYER_FINISHED, active.getUuid(), active.getFinishPlace(), -1));

            if (endMode == DevyatkaEndMode.FIRST_WINNER) {
                finishRound();
                return true;
            }
            if (countActivePlayers() <= 1) {
                for (DevyatkaPlayerSeatState ps : matchPlayers) {
                    if (!ps.isFinished()) {
                        ps.setFinishPlace(nextFinishPlace++);
                    }
                }
                finishRound();
                return true;
            }
        }

        advanceTurnClockwise();
        return true;
    }

    public boolean passTurn(UUID actorUuid) {
        if (phase != DevyatkaPhase.PLAYING || actorUuid == null) return false;
        DevyatkaPlayerSeatState active = getActivePlayerState();
        if (active == null || active.isFinished() || !active.getUuid().equals(actorUuid)) {
            return false;
        }
        if (!canActivePlayerPass(active)) {
            return false;
        }

        consecutivePasses++;
        active.setPassedLastTurn(true);
        pendingBettingPenaltyActors.add(active.getUuid());
        pendingEvents.add(new DevyatkaEvent(DevyatkaEvent.EventType.PLAYER_PASSED, active.getUuid(), -1, -1));
        advanceTurnClockwise();
        return true;
    }

    public boolean canActivePlayerPass(DevyatkaPlayerSeatState active) {
        if (active == null || active.isFinished() || board.isEmpty()) {
            return false;
        }
        List<Card> legal = board.getLegalCards(active.getHand());
        if (legal.isEmpty()) {
            return true;
        }
        if (!freePassEnabled) {
            return false;
        }
        // Prevent infinite pass cycles: after activePlayers - 1 consecutive passes, a player with a legal card must play
        int activeCount = countActivePlayers();
        return activeCount > 1 && consecutivePasses < activeCount - 1;
    }

    private void advanceTurnClockwise() {
        int next = nextActiveIndex(activePlayerIndex);
        if (next < 0) {
            finishRound();
            return;
        }
        activePlayerIndex = next;
        updatePlayingStatus();
    }

    private void finishRound() {
        phase = DevyatkaPhase.ROUND_END;
        activePlayerIndex = -1;
        roundsPlayed++;

        // Rank any unfinished players (in FIRST_WINNER mode) by ascending hand size, then ascending rank sum
        List<DevyatkaPlayerSeatState> remaining = new ArrayList<>();
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
            if (!ps.isFinished()) {
                remaining.add(ps);
            }
        }
        if (!remaining.isEmpty()) {
            remaining.sort(Comparator.comparingInt((DevyatkaPlayerSeatState ps) -> ps.getHand().size())
                    .thenComparingInt(DevyatkaPlayerSeatState::getRemainingRankSum));
            int rankCursor = nextFinishPlace;
            for (int i = 0; i < remaining.size(); i++) {
                DevyatkaPlayerSeatState cur = remaining.get(i);
                if (i > 0) {
                    DevyatkaPlayerSeatState prev = remaining.get(i - 1);
                    boolean tied = prev.getHand().size() == cur.getHand().size()
                            && prev.getRemainingRankSum() == cur.getRemainingRankSum();
                    if (!tied) {
                        rankCursor = nextFinishPlace + i;
                    }
                }
                cur.setFinishPlace(rankCursor);
            }
        }

        DevyatkaPlayerSeatState winner = null;
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
            if (ps.getFinishPlace() == 1) {
                winner = ps;
                break;
            }
        }
        winnerUuid = winner != null ? winner.getUuid() : null;

        for (DevyatkaPlayerSeatState ps : matchPlayers) {
            DevyatkaPlayerSessionStats stats = sessionStats.getOrDefault(ps.getUuid(), DevyatkaPlayerSessionStats.ZERO);
            boolean won = ps.getFinishPlace() == 1;
            sessionStats.put(ps.getUuid(), won ? stats.addWin() : stats.addLoss());
        }

        String winnerName = winner != null ? winner.getName() : "";
        setStatus("gui.overdeck.devyatka.status.round_end", winnerName, "");
        pendingEvents.add(new DevyatkaEvent(DevyatkaEvent.EventType.ROUND_ENDED, winnerUuid, -1, -1));
        persistenceDirty = true;
    }

    private void updatePlayingStatus() {
        DevyatkaPlayerSeatState active = getActivePlayerState();
        if (active == null) {
            return;
        }
        if (board.isEmpty()) {
            setStatus("gui.overdeck.devyatka.status.first_turn", active.getName(), "");
        } else {
            setStatus("gui.overdeck.devyatka.status.turn", active.getName(), "");
        }
    }

    // ---- Ticking & Bots ----

    @Override
    public boolean tickEngine() {
        if (phase == DevyatkaPhase.DEALING) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                return false;
            }
            phase = DevyatkaPhase.PLAYING;
            updatePlayingStatus();
            persistenceDirty = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean hasPendingBotMove() {
        if (phase != DevyatkaPhase.PLAYING) return false;
        DevyatkaPlayerSeatState active = getActivePlayerState();
        return active != null && !active.isFinished() && BotIdentityRegistry.isBotUuid(active.getUuid());
    }

    @Override
    public boolean tickBotStep() {
        if (!hasPendingBotMove()) return false;
        DevyatkaPlayerSeatState active = getActivePlayerState();
        if (active == null) return false;

        Card chosen = DevyatkaBotAI.chooseCard(board, active.getHand(), random);
        if (chosen != null) {
            return playCard(active.getUuid(), chosen.getId());
        }
        return passTurn(active.getUuid());
    }

    @Override
    public int getBotActionDelayTicks() {
        return board.isEmpty() ? 14 : 16;
    }

    // ---- Pause Handling & Mid-Match Bot Takeover ----

    public boolean voteReplaceBot(UUID actorUuid) {
        if (phase != DevyatkaPhase.PAUSED || pausedMissingPlayerUuids.isEmpty()) return false;
        DevyatkaPlayerSeatState actor = findPlayer(actorUuid);
        if (actor == null || BotIdentityRegistry.isBotUuid(actorUuid) || actor.isLeftTable()) {
            return false;
        }
        for (UUID missingId : new ArrayList<>(pausedMissingPlayerUuids)) {
            for (int i = 0; i < matchPlayers.size(); i++) {
                DevyatkaPlayerSeatState ps = matchPlayers.get(i);
                if (ps.getUuid().equals(missingId)) {
                    UUID subId = BotIdentityRegistry.getSubBotUuid(subBotCounter++);
                    DevyatkaPlayerSeatState replacement = new DevyatkaPlayerSeatState(
                            subId, BotIdentityRegistry.formatSubBotName(ps.getName()), ps.getChairSlotIndex());
                    replacement.getHand().addAll(ps.getHand());
                    replacement.setFinishPlace(ps.getFinishPlace());
                    replacement.setPassedLastTurn(ps.isPassedLastTurn());
                    matchPlayers.set(i, replacement);
                    if (Objects.equals(lastPlayedByUuid, missingId)) {
                        lastPlayedByUuid = subId;
                    }
                    break;
                }
            }
        }
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : DevyatkaPhase.PLAYING;
        restoreActivePhaseStatus();
        persistenceDirty = true;
        return true;
    }

    @Override
    public boolean replaceBotWithPlayer(int seatIndex, UUID playerUuid, String playerName) {
        if (!phase.isInMatch() || phase == DevyatkaPhase.ROUND_END || playerUuid == null
                || BotIdentityRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        if (findPlayer(playerUuid) != null) {
            return false;
        }
        int matchIdx = -1;
        for (int i = 0; i < matchPlayers.size(); i++) {
            DevyatkaPlayerSeatState ps = matchPlayers.get(i);
            if (ps.getChairSlotIndex() == seatIndex && BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                matchIdx = i;
                break;
            }
        }
        if (matchIdx == -1) {
            return false;
        }
        DevyatkaPlayerSeatState oldBot = matchPlayers.get(matchIdx);
        DevyatkaPlayerSeatState humanSeat = new DevyatkaPlayerSeatState(
                playerUuid, playerName != null ? playerName : "", oldBot.getChairSlotIndex());
        humanSeat.getHand().addAll(oldBot.getHand());
        humanSeat.setFinishPlace(oldBot.getFinishPlace());
        humanSeat.setPassedLastTurn(oldBot.isPassedLastTurn());
        humanSeat.setLeftTable(false);
        matchPlayers.set(matchIdx, humanSeat);

        if (phase != DevyatkaPhase.PAUSED) {
            restoreActivePhaseStatus();
        }
        persistenceDirty = true;
        return true;
    }

    @Override
    public boolean relocatePlayerSeat(UUID playerUuid, int newChairSlotIndex) {
        if (playerUuid == null || newChairSlotIndex < 0 || BotIdentityRegistry.isBotUuid(playerUuid) || !phase.isInMatch()) {
            return false;
        }
        DevyatkaPlayerSeatState target = findPlayer(playerUuid);
        if (target == null) {
            return false;
        }
        if (target.getChairSlotIndex() == newChairSlotIndex) {
            return true;
        }
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
            if (!ps.getUuid().equals(playerUuid) && ps.getChairSlotIndex() == newChairSlotIndex) {
                return false;
            }
        }
        target.setChairSlotIndex(newChairSlotIndex);
        persistenceDirty = true;
        return true;
    }

    public boolean abortPaused(UUID actorUuid) {
        if (phase != DevyatkaPhase.PAUSED || !canControlTable(actorUuid)) return false;
        return returnToLobby(actorUuid);
    }

    // ---- Helpers ----

    private DevyatkaPlayerSeatState findPlayer(UUID uuid) {
        if (uuid == null) return null;
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(uuid)) return ps;
        }
        return null;
    }

    private DevyatkaPlayerSeatState getActivePlayerState() {
        return (activePlayerIndex >= 0 && activePlayerIndex < matchPlayers.size())
                ? matchPlayers.get(activePlayerIndex)
                : null;
    }

    public int countActivePlayers() {
        int c = 0;
        for (DevyatkaPlayerSeatState ps : matchPlayers) {
            if (!ps.isFinished()) c++;
        }
        return c;
    }

    private int nextActiveIndex(int fromIdx) {
        int n = matchPlayers.size();
        if (n == 0) return -1;
        for (int step = 1; step <= n; step++) {
            int idx = (fromIdx + step) % n;
            if (!matchPlayers.get(idx).isFinished()) {
                return idx;
            }
        }
        return -1;
    }

    private void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key != null ? key : "";
        this.statusArg1 = arg1 != null ? arg1 : "";
        this.statusArg2 = arg2 != null ? arg2 : "";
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
        boolean triggered = deckShufflePending;
        deckShufflePending = false;
        return triggered;
    }

    @Override
    public int getSeatIndexForPlayer(UUID playerUuid) {
        DevyatkaPlayerSeatState ps = findPlayer(playerUuid);
        return ps != null ? ps.getChairSlotIndex() : -1;
    }

    @Override
    public int getHandSizeForPlayer(UUID playerUuid) {
        DevyatkaPlayerSeatState ps = findPlayer(playerUuid);
        return ps != null ? ps.getHand().size() : 0;
    }

    // ---- Snapshot & World State ----

    @Override
    public DevyatkaClientSnapshot buildSnapshotFor(UUID viewerUuid) {
        boolean inMatch = phase.isInMatch();
        DevyatkaPlayerSeatState viewerState = inMatch ? findPlayer(viewerUuid) : null;
        boolean spectator;
        if (inMatch) {
            spectator = viewerState == null;
        } else {
            spectator = true;
            for (SeatPlayerInfo info : humanSeated) {
                if (info.uuid().equals(viewerUuid)) {
                    spectator = false;
                    break;
                }
            }
        }

        UUID activeUuid = getActivePlayerUuid();
        boolean isViewerTurn = phase == DevyatkaPhase.PLAYING && viewerState != null
                && !viewerState.isFinished() && Objects.equals(viewerUuid, activeUuid);
        List<Card> viewerHand = viewerState != null ? List.copyOf(viewerState.getHand()) : List.of();
        List<Integer> legalCardIds = new ArrayList<>();
        if (isViewerTurn) {
            for (Card c : board.getLegalCards(viewerState.getHand())) {
                legalCardIds.add(c.getId());
            }
        }
        boolean canPlay = isViewerTurn && !legalCardIds.isEmpty();
        boolean canPass = isViewerTurn && canActivePlayerPass(viewerState);

        List<DevyatkaClientSnapshot.TrackView> trackViews = new ArrayList<>(4);
        for (Suit s : Suit.values()) {
            DevyatkaSuitTrack t = board.getTrack(s);
            trackViews.add(new DevyatkaClientSnapshot.TrackView(s, t.isOpened(), t.getLow(), t.getHigh()));
        }

        List<DevyatkaClientSnapshot.PlayerView> playerViews = new ArrayList<>();
        if (inMatch) {
            for (int i = 0; i < matchPlayers.size(); i++) {
                DevyatkaPlayerSeatState ps = matchPlayers.get(i);
                DevyatkaPlayerSessionStats st = sessionStats.getOrDefault(ps.getUuid(), DevyatkaPlayerSessionStats.ZERO);
                playerViews.add(new DevyatkaClientSnapshot.PlayerView(
                        ps.getUuid(), ps.getName(), ps.getChairSlotIndex(), ps.getHand().size(),
                        ps.getFinishPlace(), i == activePlayerIndex && phase == DevyatkaPhase.PLAYING,
                        ps.isPassedLastTurn(), ps.isLeftTable(), st.wins(), st.losses(),
                        phase == DevyatkaPhase.ROUND_END ? ps.getRemainingRankSum() : 0
                ));
            }
        } else {
            for (SeatPlayerInfo info : currentlySeated) {
                DevyatkaPlayerSessionStats st = sessionStats.getOrDefault(info.uuid(), DevyatkaPlayerSessionStats.ZERO);
                playerViews.add(new DevyatkaClientSnapshot.PlayerView(
                        info.uuid(), info.name(), info.chairSlotIndex(), 0,
                        0, false, false, false, st.wins(), st.losses(), 0
                ));
            }
        }

        return new DevyatkaClientSnapshot(
                phase,
                deckSize,
                endMode,
                freePassEnabled,
                selectedCatalogIndex,
                roundsPlayed,
                botCount,
                getHostUuid(),
                viewerUuid,
                spectator,
                activeUuid,
                board.isEmpty(),
                consecutivePasses,
                canPlay,
                canPass,
                List.copyOf(legalCardIds),
                viewerHand,
                List.copyOf(trackViews),
                lastPlayedCard,
                lastPlayedByUuid,
                winnerUuid,
                getPausedLeaverNames(),
                pauseReplaceVotes.size(),
                1,
                viewerUuid != null && pauseReplaceVotes.contains(viewerUuid),
                statusKey,
                statusArg1,
                statusArg2,
                autoContinueTicks,
                List.copyOf(playerViews)
        );
    }

    public DevyatkaWorldRenderState buildWorldRenderState() {
        List<DevyatkaWorldRenderState.TrackVisual> trackVisuals = new ArrayList<>(4);
        for (Suit s : Suit.values()) {
            DevyatkaSuitTrack t = board.getTrack(s);
            trackVisuals.add(new DevyatkaWorldRenderState.TrackVisual(s, t.isOpened(), t.getLow(), t.getHigh()));
        }

        List<DevyatkaWorldRenderState.SeatVisual> seatVisuals = new ArrayList<>();
        if (phase.isInMatch()) {
            int n = matchPlayers.size();
            for (int i = 0; i < n; i++) {
                DevyatkaPlayerSeatState ps = matchPlayers.get(i);
                float angle = (float) (2.0 * Math.PI * i / Math.max(1, n));
                seatVisuals.add(new DevyatkaWorldRenderState.SeatVisual(
                        ps.getUuid(), ps.getName(), angle, ps.getChairSlotIndex(),
                        ps.getHand().size(), ps.getFinishPlace(),
                        i == activePlayerIndex && phase == DevyatkaPhase.PLAYING,
                        ps.isPassedLastTurn(), ps.isLeftTable()
                ));
            }
        } else {
            int n = currentlySeated.size();
            for (int i = 0; i < n; i++) {
                SeatPlayerInfo info = currentlySeated.get(i);
                float angle = (float) (2.0 * Math.PI * i / Math.max(1, n));
                seatVisuals.add(new DevyatkaWorldRenderState.SeatVisual(
                        info.uuid(), info.name(), angle, info.chairSlotIndex(),
                        0, 0, false, false, false
                ));
            }
        }

        return new DevyatkaWorldRenderState(
                phase,
                deckSize,
                getActivePlayerUuid(),
                board.isEmpty(),
                List.copyOf(trackVisuals),
                lastPlayedCard,
                List.copyOf(seatVisuals)
        );
    }
}
