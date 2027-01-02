package com.overdeck.games.queenofspades.engine;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.HandShuffler;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEngine;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;

import java.util.ArrayList;
import java.util.Collections;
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
 * Pure Java, server-authoritative game engine for Russian "Queen of Spades" (Old Maid).
 * Supports 2–6 players/bots strictly clockwise around the table, 24/36/52-card decks,
 * By-Color (removes ♣Q) vs Any-Suit (removes ♣Q/♥Q/♦Q) pair matching, manual or automatic
 * pair discarding, and Classic (♠Q loses) vs Reverse (♠Q wins) modes.
 */
public final class QosGameEngine implements TableGameEngine {
    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;
    public static final int MAX_BOTS = 5;
    public static final int DEAL_DURATION_TICKS = 16;
    public static final int AUTO_DISCARD_INTERVAL_TICKS = 8;

    private final Random random;
    private final List<SeatPlayerInfo> humanSeated = new ArrayList<>();
    private final List<SeatPlayerInfo> currentlySeated = new ArrayList<>();
    private int botCount = 0;

    private QosPhase phase = QosPhase.LOBBY;
    private QosPhase phaseBeforePause = QosPhase.LOBBY;
    private QosDeckSize deckSize = QosDeckSize.DECK_36;
    private QosPairRule pairRule = QosPairRule.BY_COLOR;
    private boolean autoDiscardPairs = true;
    private QosGameMode gameMode = QosGameMode.CLASSIC;
    private int selectedCatalogIndex = 1;

    private final List<QosPlayerSeatState> matchPlayers = new ArrayList<>();
    private final Map<UUID, QosPlayerSessionStats> sessionStats = new HashMap<>();
    private int roundsPlayed = 0;

    private int donorIndex = -1;
    private int drawerIndex = -1;
    private Card lastDrawnCard = null;
    private final List<Card> lastDiscardedPair = new ArrayList<>(2);
    private int discardPileCount = 0;
    private Card revealedQueenCard = null;
    private UUID finalHolderUuid = null;

    private int phaseTimerTicks = 0;
    private int botHoverDonorIndex = -1;
    private boolean botDonorShuffleRolled = false;

    private final Set<UUID> pausedMissingPlayerUuids = new LinkedHashSet<>();
    private final Set<UUID> pauseReplaceVotes = new HashSet<>();
    private int subBotCounter = 0;

    private String statusKey = "gui.overdeck.status.lobby_waiting";
    private String statusArg1 = "";
    private String statusArg2 = "";
    private final List<TableGameEvent> pendingEvents = new ArrayList<>();
    private boolean persistenceDirty = false;
    private int lastShuffledSeatIndex = -1;
    private boolean deckShufflePending = false;
    private int autoContinueTicks = 0;

    public QosGameEngine() {
        this(new java.security.SecureRandom());
    }

    public QosGameEngine(Random random) {
        this.random = Objects.requireNonNull(random);
    }

    // ---- Accessors ----

    public QosPhase getPhase() { return phase; }
    public void setPhase(QosPhase phase) { if (phase != null) this.phase = phase; }
    public QosDeckSize getDeckSize() { return deckSize; }
    public void setDeckSize(QosDeckSize deckSize) { if (deckSize != null) this.deckSize = deckSize; }
    public QosPairRule getPairRule() { return pairRule; }
    public void setPairRule(QosPairRule pairRule) { if (pairRule != null) this.pairRule = pairRule; }
    public boolean isAutoDiscardPairs() { return autoDiscardPairs; }
    public void setAutoDiscardPairs(boolean autoDiscardPairs) { this.autoDiscardPairs = autoDiscardPairs; }
    public QosGameMode getGameMode() { return gameMode; }
    public void setGameMode(QosGameMode gameMode) { if (gameMode != null) this.gameMode = gameMode; }
    public int getSelectedCatalogIndex() { return selectedCatalogIndex; }
    public void setSelectedCatalogIndex(int idx) { this.selectedCatalogIndex = Math.max(0, idx); }
    public int getRoundsPlayed() { return roundsPlayed; }
    public void setRoundsPlayed(int roundsPlayed) { this.roundsPlayed = Math.max(0, roundsPlayed); }
    public int getDiscardPileCount() { return discardPileCount; }
    public void setDiscardPileCount(int discardPileCount) { this.discardPileCount = Math.max(0, discardPileCount); }
    public int getDonorIndex() { return donorIndex; }
    public void setDonorIndex(int donorIndex) { this.donorIndex = donorIndex; }
    public int getDrawerIndex() { return drawerIndex; }
    public void setDrawerIndex(int drawerIndex) { this.drawerIndex = drawerIndex; }
    public int getBotHoverDonorIndex() { return botHoverDonorIndex; }
    public UUID getFinalHolderUuid() { return finalHolderUuid; }
    public void setFinalHolderUuid(UUID uuid) { this.finalHolderUuid = uuid; }
    public Card getRevealedQueenCard() { return revealedQueenCard; }
    public void setRevealedQueenCard(Card card) { this.revealedQueenCard = card; }
    public List<Card> getLastDiscardedPairView() { return Collections.unmodifiableList(lastDiscardedPair); }
    public void setLastDiscardedPair(List<Card> pair) {
        lastDiscardedPair.clear();
        if (pair != null) lastDiscardedPair.addAll(pair);
    }
    public List<QosPlayerSeatState> getMatchPlayersView() { return Collections.unmodifiableList(matchPlayers); }
    public List<QosPlayerSeatState> getMutableMatchPlayers() { return matchPlayers; }
    public List<SeatPlayerInfo> getCurrentlySeatedView() { return Collections.unmodifiableList(currentlySeated); }
    public Map<UUID, QosPlayerSessionStats> getSessionStatsView() { return Collections.unmodifiableMap(sessionStats); }
    public void putSessionStats(UUID uuid, QosPlayerSessionStats stats) {
        if (uuid != null && stats != null) sessionStats.put(uuid, stats);
    }

    public UUID getDonorUuid() {
        return (donorIndex >= 0 && donorIndex < matchPlayers.size()) ? matchPlayers.get(donorIndex).getUuid() : null;
    }

    public UUID getDrawerUuid() {
        return (drawerIndex >= 0 && drawerIndex < matchPlayers.size()) ? matchPlayers.get(drawerIndex).getUuid() : null;
    }

    @Override
    public int getMinPlayers() { return MIN_PLAYERS; }

    @Override
    public int getMaxPlayers() { return MAX_PLAYERS; }

    @Override
    public boolean isInMatch() { return phase.isInMatch(); }

    @Override
    public boolean isFinished() { return phase == QosPhase.ROUND_END; }

    @Override
    public BettingRuleProfile getBettingProfile(TableBettingConfig config) {
        return gameMode == QosGameMode.REVERSE
                ? BettingRuleProfile.winnerTakesAll(1, false)
                : BettingRuleProfile.loserPaysWinners(1);
    }

    @Override
    public boolean isStartMatchAction(TableGameAction action) {
        return action instanceof QosAction qa && qa.type() == QosAction.ActionType.START_GAME;
    }

    @Override
    public List<UUID> getBettingParticipantUuids() {
        if (phase == QosPhase.LOBBY) {
            return currentlySeated.stream().map(SeatPlayerInfo::uuid).toList();
        }
        return matchPlayers.stream().map(QosPlayerSeatState::getUuid).toList();
    }

    @Override
    public Optional<TableMatchOutcome> getMatchOutcome() {
        if (phase != QosPhase.ROUND_END || finalHolderUuid == null) {
            return Optional.empty();
        }
        if (gameMode == QosGameMode.REVERSE) {
            return Optional.of(TableMatchOutcome.winnerTakesAll(List.of(finalHolderUuid)));
        }
        List<UUID> winners = new ArrayList<>();
        for (QosPlayerSeatState ps : matchPlayers) {
            if (!finalHolderUuid.equals(ps.getUuid())) {
                winners.add(ps.getUuid());
            }
        }
        return Optional.of(TableMatchOutcome.loserPaysWinners(finalHolderUuid, winners, 1, ""));
    }

    @Override
    public boolean isLobby() { return phase == QosPhase.LOBBY; }

    @Override
    public int getAutoContinueTicks() { return autoContinueTicks; }

    @Override
    public void setAutoContinueTicks(int ticks) { this.autoContinueTicks = Math.max(0, ticks); }

    @Override
    public boolean autoContinueNextRound() {
        if (phase != QosPhase.ROUND_END) return false;
        if (humanSeated.isEmpty() || currentlySeated.size() < MIN_PLAYERS) {
            return false;
        }
        autoContinueTicks = 0;
        return startWithDeck(null);
    }

    @Override
    public boolean forceReturnToLobby() {
        phase = QosPhase.LOBBY;
        autoContinueTicks = 0;
        matchPlayers.clear();
        sessionStats.clear();
        roundsPlayed = 0;
        setLobbyBotCount(0);
        deckSize = QosDeckSize.DECK_36;
        pairRule = QosPairRule.BY_COLOR;
        autoDiscardPairs = true;
        gameMode = QosGameMode.CLASSIC;
        selectedCatalogIndex = 1;
        donorIndex = -1;
        drawerIndex = -1;
        lastDrawnCard = null;
        lastDiscardedPair.clear();
        discardPileCount = 0;
        revealedQueenCard = null;
        finalHolderUuid = null;
        phaseTimerTicks = 0;
        botHoverDonorIndex = -1;
        botDonorShuffleRolled = false;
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
        if (phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) return false;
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
        for (QosPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                if (ps.getUuid().equals(actorUuid)) return true;
            }
        }
        return false;
    }

    private UUID getHostUuid() {
        if (!humanSeated.isEmpty()) return humanSeated.get(0).uuid();
        for (QosPlayerSeatState ps : matchPlayers) {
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

        if (phase.isActivePlay() || phase == QosPhase.PAUSED) {
            for (QosPlayerSeatState ps : matchPlayers) {
                if (!BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                    boolean seatedNow = seen.contains(ps.getUuid());
                    if (seatedNow && ps.isLeftTable()) {
                        ps.setLeftTable(false);
                        pausedMissingPlayerUuids.remove(ps.getUuid());
                        changed = true;
                    }
                }
            }
            if (phase == QosPhase.PAUSED && pausedMissingPlayerUuids.isEmpty()) {
                pauseReplaceVotes.clear();
                phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : QosPhase.DRAWING;
                restoreActivePhaseStatus();
                changed = true;
            }
            List<UUID> leftNow = new ArrayList<>();
            for (QosPlayerSeatState ps : matchPlayers) {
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
        if (phase.isActivePlay() || phase == QosPhase.PAUSED) {
            if (handlePlayerLeftMidMatch(playerUuid)) {
                return true;
            }
        }
        return removed;
    }

    private boolean handlePlayerLeftMidMatch(UUID playerUuid) {
        QosPlayerSeatState leaver = findPlayer(playerUuid);
        if (leaver == null || leaver.isLeftTable()) {
            return false;
        }
        leaver.setLeftTable(true);
        pausedMissingPlayerUuids.add(playerUuid);

        int presentHumans = 0;
        int totalHumans = 0;
        int totalBots = 0;
        for (QosPlayerSeatState ps : matchPlayers) {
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
        if (phase != QosPhase.PAUSED) {
            phaseBeforePause = phase;
            pauseReplaceVotes.clear();
        }
        phase = QosPhase.PAUSED;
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
            QosPlayerSeatState ps = findPlayer(uid);
            if (ps != null) {
                names.add(ps.getName());
            }
        }
        return String.join(", ", names);
    }

    private void restoreActivePhaseStatus() {
        if (phase == QosPhase.DRAWING) {
            updateDrawingStatus();
        } else if (phase == QosPhase.RESOLVE_PAIR) {
            QosPlayerSeatState drawer = getDrawerState();
            setStatus("gui.overdeck.qos.status.resolve_pair", drawer != null ? drawer.getName() : "", "");
        } else if (phase == QosPhase.INITIAL_DISCARD) {
            setStatus("gui.overdeck.qos.status.initial_discard", "", "");
        } else if (phase == QosPhase.DEALING) {
            setStatus("gui.overdeck.qos.status.dealing", "", "");
        }
    }

    // ---- Actions ----

    @Override
    public boolean handleAction(UUID actorUuid, TableGameAction action) {
        if (!(action instanceof QosAction qos)) return false;
        boolean changed = switch (qos.type()) {
            case CYCLE_DECK_SIZE -> cycleDeckSize(actorUuid);
            case TOGGLE_PAIR_RULE -> togglePairRule(actorUuid);
            case TOGGLE_AUTO_DISCARD -> toggleAutoDiscard(actorUuid);
            case TOGGLE_MODE -> toggleMode(actorUuid);
            case ADD_BOT -> addBot(actorUuid);
            case REMOVE_BOT -> removeBot(actorUuid);
            case START_GAME -> startGame(actorUuid);
            case DISCARD_PAIR -> discardPairAction(actorUuid, qos.value());
            case SHUFFLE_HAND -> shuffleDonorHand(actorUuid);
            case DRAW_CARD -> drawFromDonor(actorUuid, qos.value());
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
        if ((phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        deckSize = deckSize.next();
        return true;
    }

    public boolean togglePairRule(UUID actorUuid) {
        if ((phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        pairRule = pairRule.toggle();
        return true;
    }

    public boolean toggleAutoDiscard(UUID actorUuid) {
        if ((phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        autoDiscardPairs = !autoDiscardPairs;
        return true;
    }

    public boolean toggleMode(UUID actorUuid) {
        if ((phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        gameMode = gameMode.toggle();
        return true;
    }

    public boolean addBot(UUID actorUuid) {
        if ((phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        int maxBotsAllowed = Math.max(0, MAX_PLAYERS - humanSeated.size());
        if (botCount >= maxBotsAllowed || botCount >= MAX_BOTS) return false;
        botCount++;
        rebuildEffectiveSeated();
        return true;
    }

    public boolean removeBot(UUID actorUuid) {
        if ((phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) || !canControlTable(actorUuid)) return false;
        if (botCount <= 0) return false;
        botCount--;
        rebuildEffectiveSeated();
        return true;
    }

    public boolean startGame(UUID actorUuid) {
        if (phase != QosPhase.LOBBY && phase != QosPhase.ROUND_END) return false;
        if (!canControlTable(actorUuid)) return false;
        return startWithDeck(null);
    }

    public boolean startNextRound(UUID actorUuid) {
        if (phase != QosPhase.ROUND_END || !canControlTable(actorUuid)) return false;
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

    public boolean startWithDeck(List<Card> presetDeck) {
        if (humanSeated.isEmpty() || currentlySeated.size() < MIN_PLAYERS || currentlySeated.size() > MAX_PLAYERS) return false;

        matchPlayers.clear();
        for (SeatPlayerInfo info : currentlySeated) {
            matchPlayers.add(new QosPlayerSeatState(info.uuid(), info.name(), info.chairSlotIndex()));
        }

        List<Card> deck = presetDeck != null ? new ArrayList<>(presetDeck) : QosPairFinder.buildDeck(deckSize, pairRule);
        if (presetDeck == null) {
            Deck.fisherYatesShuffle(deck, random);
        }

        // Deal entire deck clockwise without auto-sorting hands
        int idx = 0;
        for (Card c : deck) {
            matchPlayers.get(idx % matchPlayers.size()).getHand().add(c);
            idx++;
        }
        deckShufflePending = true;

        donorIndex = -1;
        drawerIndex = -1;
        lastDrawnCard = null;
        lastDiscardedPair.clear();
        discardPileCount = 0;
        revealedQueenCard = null;
        finalHolderUuid = null;
        botHoverDonorIndex = -1;
        botDonorShuffleRolled = false;
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();

        phase = QosPhase.DEALING;
        phaseTimerTicks = DEAL_DURATION_TICKS;
        autoContinueTicks = 0;
        setStatus("gui.overdeck.qos.status.dealing", "", "");
        persistenceDirty = true;
        return true;
    }

    public boolean discardPairAction(UUID actorUuid, int cardId) {
        if (phase != QosPhase.INITIAL_DISCARD && phase != QosPhase.RESOLVE_PAIR) return false;
        QosPlayerSeatState ps = findPlayer(actorUuid);
        if (ps == null || ps.isSafe()) return false;
        if (phase == QosPhase.RESOLVE_PAIR && !Objects.equals(actorUuid, getDrawerUuid())) return false;

        Card[] pair = cardId >= 0
                ? QosPairFinder.findPairContaining(ps.getHand(), cardId, pairRule)
                : QosPairFinder.findFirstPair(ps.getHand(), pairRule);
        if (pair == null) return false;

        executeDiscardPair(ps, pair);
        afterPairDiscarded();
        return true;
    }

    private void executeDiscardPair(QosPlayerSeatState ps, Card[] pair) {
        ps.getHand().remove(pair[0]);
        ps.getHand().remove(pair[1]);
        lastDiscardedPair.clear();
        lastDiscardedPair.add(pair[0]);
        lastDiscardedPair.add(pair[1]);
        discardPileCount += 2;
        if (ps.getHand().isEmpty()) {
            ps.setSafe(true);
        }
        pendingEvents.add(new QosEvent(QosEvent.EventType.PAIR_DISCARDED, ps.getUuid(), pair[0].getId(), pair[1].getId()));
    }

    private void afterPairDiscarded() {
        if (countActivePlayers() <= 1) {
            finishRound();
            return;
        }
        if (phase == QosPhase.INITIAL_DISCARD) {
            if (allActivePlayersHaveNoPairs()) {
                beginDrawingCycle();
            }
        } else if (phase == QosPhase.RESOLVE_PAIR) {
            QosPlayerSeatState drawer = getDrawerState();
            if (drawer != null && !drawer.isSafe() && QosPairFinder.hasAnyPair(drawer.getHand(), pairRule)) {
                phaseTimerTicks = 0;
            } else {
                advanceTurnClockwise();
            }
        }
    }

    public boolean shuffleDonorHand(UUID actorUuid) {
        if (phase != QosPhase.DRAWING) return false;
        QosPlayerSeatState donor = getDonorState();
        if (donor == null || !donor.getUuid().equals(actorUuid) || donor.getHand().size() <= 1) return false;
        if (!HandShuffler.shuffleGuaranteedChange(donor.getHand(), random)) {
            return false;
        }
        donor.incrementShuffleCount();
        botHoverDonorIndex = -1;
        lastShuffledSeatIndex = donor.getChairSlotIndex();
        pendingEvents.add(new QosEvent(QosEvent.EventType.HAND_SHUFFLED, donor.getUuid(), -1, -1));
        return true;
    }

    public boolean drawFromDonor(UUID actorUuid, int cardIndex) {
        if (phase != QosPhase.DRAWING) return false;
        QosPlayerSeatState donor = getDonorState();
        QosPlayerSeatState drawer = getDrawerState();
        if (donor == null || drawer == null || !drawer.getUuid().equals(actorUuid)) return false;
        if (donor.getHand().isEmpty()) {
            donor.setSafe(true);
            advanceTurnClockwise();
            return true;
        }
        if (cardIndex < 0 || cardIndex >= donor.getHand().size()) {
            return false;
        }

        Card drawn = donor.getHand().remove(cardIndex);
        drawer.getHand().add(drawn);
        lastDrawnCard = drawn;
        botHoverDonorIndex = -1;
        pendingEvents.add(new QosEvent(QosEvent.EventType.CARD_DRAWN, drawer.getUuid(), -1, -1));

        if (donor.getHand().isEmpty()) {
            donor.setSafe(true);
        }

        if (countActivePlayers() <= 1) {
            finishRound();
            return true;
        }

        if (QosPairFinder.hasAnyPair(drawer.getHand(), pairRule)) {
            phase = QosPhase.RESOLVE_PAIR;
            phaseTimerTicks = 0;
            setStatus("gui.overdeck.qos.status.resolve_pair", drawer.getName(), "");
        } else {
            advanceTurnClockwise();
        }
        return true;
    }

    private void beginDrawingCycle() {
        if (countActivePlayers() <= 1) {
            finishRound();
            return;
        }
        int first = -1;
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (!matchPlayers.get(i).isSafe()) {
                first = i;
                break;
            }
        }
        donorIndex = first;
        drawerIndex = nextActiveIndex(donorIndex);
        lastDrawnCard = null;
        botHoverDonorIndex = -1;
        botDonorShuffleRolled = false;
        phase = QosPhase.DRAWING;
        updateDrawingStatus();
    }

    private void advanceTurnClockwise() {
        if (countActivePlayers() <= 1) {
            finishRound();
            return;
        }
        QosPlayerSeatState prevDrawer = getDrawerState();
        if (prevDrawer != null && !prevDrawer.isSafe()) {
            donorIndex = drawerIndex;
        } else {
            donorIndex = nextActiveIndex(drawerIndex);
        }
        drawerIndex = nextActiveIndex(donorIndex);
        lastDrawnCard = null;
        botHoverDonorIndex = -1;
        botDonorShuffleRolled = false;
        phase = QosPhase.DRAWING;
        updateDrawingStatus();
    }

    private void finishRound() {
        phase = QosPhase.ROUND_END;
        donorIndex = -1;
        drawerIndex = -1;
        botHoverDonorIndex = -1;
        roundsPlayed++;

        QosPlayerSeatState holder = null;
        for (QosPlayerSeatState ps : matchPlayers) {
            if (!ps.isSafe()) {
                holder = ps;
                break;
            }
        }
        if (holder != null) {
            Card[] leftover;
            while ((leftover = QosPairFinder.findFirstPair(holder.getHand(), pairRule)) != null) {
                holder.getHand().remove(leftover[0]);
                holder.getHand().remove(leftover[1]);
                lastDiscardedPair.clear();
                lastDiscardedPair.add(leftover[0]);
                lastDiscardedPair.add(leftover[1]);
                discardPileCount += 2;
            }
        }
        finalHolderUuid = holder != null ? holder.getUuid() : null;
        revealedQueenCard = QosPairFinder.QUEEN_OF_SPADES;

        for (QosPlayerSeatState ps : matchPlayers) {
            QosPlayerSessionStats stats = sessionStats.getOrDefault(ps.getUuid(), QosPlayerSessionStats.ZERO);
            boolean isHolder = holder != null && ps.getUuid().equals(holder.getUuid());
            boolean won = (gameMode == QosGameMode.CLASSIC) ? !isHolder : isHolder;
            sessionStats.put(ps.getUuid(), won ? stats.addWin() : stats.addLoss());
        }

        String holderName = holder != null ? holder.getName() : "";
        setStatus(gameMode == QosGameMode.CLASSIC
                        ? "gui.overdeck.qos.status.round_end_classic"
                        : "gui.overdeck.qos.status.round_end_reverse",
                holderName, "");
        pendingEvents.add(new QosEvent(QosEvent.EventType.QUEEN_REVEALED, finalHolderUuid,
                QosPairFinder.QUEEN_OF_SPADES.getId(), -1));
        persistenceDirty = true;
    }

    private void updateDrawingStatus() {
        QosPlayerSeatState donor = getDonorState();
        QosPlayerSeatState drawer = getDrawerState();
        if (donor != null && drawer != null) {
            setStatus("gui.overdeck.qos.status.drawing", drawer.getName(), donor.getName());
        }
    }

    // ---- Ticking & Bots ----

    @Override
    public boolean tickEngine() {
        if (phase == QosPhase.DEALING) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                return false;
            }
            phase = QosPhase.INITIAL_DISCARD;
            // Immediately mark anyone who somehow started with 0 cards as safe
            for (QosPlayerSeatState ps : matchPlayers) {
                if (ps.getHand().isEmpty()) ps.setSafe(true);
            }
            if (countActivePlayers() <= 1) {
                finishRound();
                return true;
            }
            if (allActivePlayersHaveNoPairs()) {
                beginDrawingCycle();
            } else {
                phaseTimerTicks = autoDiscardPairs ? AUTO_DISCARD_INTERVAL_TICKS : 0;
                setStatus("gui.overdeck.qos.status.initial_discard", "", "");
            }
            return true;
        }

        if (phase == QosPhase.INITIAL_DISCARD && autoDiscardPairs) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                return false;
            }
            for (QosPlayerSeatState ps : matchPlayers) {
                if (!ps.isSafe()) {
                    Card[] pair = QosPairFinder.findFirstPair(ps.getHand(), pairRule);
                    if (pair != null) {
                        executeDiscardPair(ps, pair);
                        phaseTimerTicks = AUTO_DISCARD_INTERVAL_TICKS;
                        afterPairDiscarded();
                        return true;
                    }
                }
            }
            if (allActivePlayersHaveNoPairs()) {
                beginDrawingCycle();
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean hasPendingBotMove() {
        if (phase == QosPhase.INITIAL_DISCARD && !autoDiscardPairs) {
            for (QosPlayerSeatState ps : matchPlayers) {
                if (BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isSafe()
                        && QosPairFinder.hasAnyPair(ps.getHand(), pairRule)) {
                    return true;
                }
            }
            return false;
        }
        if (phase == QosPhase.DRAWING) {
            QosPlayerSeatState donor = getDonorState();
            QosPlayerSeatState drawer = getDrawerState();
            if (donor != null && BotIdentityRegistry.isBotUuid(donor.getUuid())
                    && !botDonorShuffleRolled && donor.getHand().size() > 1) {
                return true;
            }
            return drawer != null && BotIdentityRegistry.isBotUuid(drawer.getUuid());
        }
        if (phase == QosPhase.RESOLVE_PAIR) {
            QosPlayerSeatState drawer = getDrawerState();
            return drawer != null && BotIdentityRegistry.isBotUuid(drawer.getUuid());
        }
        return false;
    }

    @Override
    public boolean tickBotStep() {
        if (phase == QosPhase.INITIAL_DISCARD && !autoDiscardPairs) {
            for (QosPlayerSeatState ps : matchPlayers) {
                if (BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isSafe()) {
                    Card[] pair = QosPairFinder.findFirstPair(ps.getHand(), pairRule);
                    if (pair != null) {
                        executeDiscardPair(ps, pair);
                        afterPairDiscarded();
                        return true;
                    }
                }
            }
            return false;
        }

        if (phase == QosPhase.DRAWING) {
            QosPlayerSeatState donor = getDonorState();
            QosPlayerSeatState drawer = getDrawerState();
            if (donor != null && BotIdentityRegistry.isBotUuid(donor.getUuid())
                    && !botDonorShuffleRolled && donor.getHand().size() > 1) {
                botDonorShuffleRolled = true;
                if (random.nextDouble() < 0.35) {
                    return shuffleDonorHand(donor.getUuid());
                }
                return false;
            }
            if (drawer != null && BotIdentityRegistry.isBotUuid(drawer.getUuid()) && donor != null) {
                int handSize = donor.getHand().size();
                if (handSize <= 0) {
                    donor.setSafe(true);
                    advanceTurnClockwise();
                    return true;
                }
                if (botHoverDonorIndex < 0 || botHoverDonorIndex >= handSize) {
                    botHoverDonorIndex = random.nextInt(handSize);
                    return true;
                }
                int pick = botHoverDonorIndex;
                botHoverDonorIndex = -1;
                return drawFromDonor(drawer.getUuid(), pick);
            }
        }

        if (phase == QosPhase.RESOLVE_PAIR) {
            QosPlayerSeatState drawer = getDrawerState();
            if (drawer != null && BotIdentityRegistry.isBotUuid(drawer.getUuid())) {
                return discardPairAction(drawer.getUuid(), -1);
            }
        }
        return false;
    }

    @Override
    public int getBotActionDelayTicks() {
        return switch (phase) {
            case INITIAL_DISCARD -> 14;
            case DRAWING -> botHoverDonorIndex >= 0 ? 12 : 18;
            case RESOLVE_PAIR -> 14;
            default -> 16;
        };
    }

    // ---- Pause handling & Mid-Match Bot Takeover ----

    public boolean voteReplaceBot(UUID actorUuid) {
        if (phase != QosPhase.PAUSED || pausedMissingPlayerUuids.isEmpty()) return false;
        QosPlayerSeatState actor = findPlayer(actorUuid);
        if (actor == null || BotIdentityRegistry.isBotUuid(actorUuid) || actor.isLeftTable()) {
            return false;
        }
        if (!pauseReplaceVotes.add(actorUuid)) {
            return false;
        }
        if (pauseReplaceVotes.size() < countRequiredVotes()) {
            return true;
        }
        for (UUID missingId : new ArrayList<>(pausedMissingPlayerUuids)) {
            for (int i = 0; i < matchPlayers.size(); i++) {
                QosPlayerSeatState ps = matchPlayers.get(i);
                if (ps.getUuid().equals(missingId)) {
                    UUID subId = BotIdentityRegistry.getSubBotUuid(subBotCounter++);
                    QosPlayerSeatState replacement = new QosPlayerSeatState(
                            subId, BotIdentityRegistry.formatSubBotName(ps.getName()), ps.getChairSlotIndex());
                    replacement.getHand().addAll(ps.getHand());
                    replacement.setSafe(ps.isSafe());
                    replacement.setShuffleCount(ps.getShuffleCount());
                    matchPlayers.set(i, replacement);
                    break;
                }
            }
        }
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : QosPhase.DRAWING;
        restoreActivePhaseStatus();
        persistenceDirty = true;
        return true;
    }

    @Override
    public boolean replaceBotWithPlayer(int seatIndex, UUID playerUuid, String playerName) {
        if (!phase.isInMatch() || phase == QosPhase.ROUND_END || playerUuid == null
                || BotIdentityRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        if (findPlayer(playerUuid) != null) {
            return false;
        }
        int matchIdx = -1;
        for (int i = 0; i < matchPlayers.size(); i++) {
            QosPlayerSeatState ps = matchPlayers.get(i);
            if (ps.getChairSlotIndex() == seatIndex && BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                matchIdx = i;
                break;
            }
        }
        if (matchIdx == -1) {
            return false;
        }
        QosPlayerSeatState oldBot = matchPlayers.get(matchIdx);
        QosPlayerSeatState humanSeat = new QosPlayerSeatState(
                playerUuid, playerName != null ? playerName : "", oldBot.getChairSlotIndex());
        humanSeat.getHand().addAll(oldBot.getHand());
        humanSeat.setSafe(oldBot.isSafe());
        humanSeat.setShuffleCount(oldBot.getShuffleCount());
        humanSeat.setLeftTable(false);
        matchPlayers.set(matchIdx, humanSeat);

        botHoverDonorIndex = -1;
        botDonorShuffleRolled = false;
        if (phase != QosPhase.PAUSED) {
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
        QosPlayerSeatState target = findPlayer(playerUuid);
        if (target == null) {
            return false;
        }
        if (target.getChairSlotIndex() == newChairSlotIndex) {
            return true;
        }
        for (QosPlayerSeatState ps : matchPlayers) {
            if (!ps.getUuid().equals(playerUuid) && ps.getChairSlotIndex() == newChairSlotIndex) {
                return false;
            }
        }
        target.setChairSlotIndex(newChairSlotIndex);
        persistenceDirty = true;
        return true;
    }

    public boolean abortPaused(UUID actorUuid) {
        if (phase != QosPhase.PAUSED || !canControlTable(actorUuid)) return false;
        return returnToLobby(actorUuid);
    }

    private int countRequiredVotes() {
        int presentHumans = 0;
        for (QosPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                presentHumans++;
            }
        }
        return com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(presentHumans);
    }

    // ---- Helpers ----

    private QosPlayerSeatState findPlayer(UUID uuid) {
        if (uuid == null) return null;
        for (QosPlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(uuid)) return ps;
        }
        return null;
    }

    private QosPlayerSeatState getDonorState() {
        return (donorIndex >= 0 && donorIndex < matchPlayers.size()) ? matchPlayers.get(donorIndex) : null;
    }

    private QosPlayerSeatState getDrawerState() {
        return (drawerIndex >= 0 && drawerIndex < matchPlayers.size()) ? matchPlayers.get(drawerIndex) : null;
    }

    private int countActivePlayers() {
        int c = 0;
        for (QosPlayerSeatState ps : matchPlayers) {
            if (!ps.isSafe()) c++;
        }
        return c;
    }

    private boolean allActivePlayersHaveNoPairs() {
        for (QosPlayerSeatState ps : matchPlayers) {
            if (!ps.isSafe() && QosPairFinder.hasAnyPair(ps.getHand(), pairRule)) {
                return false;
            }
        }
        return true;
    }

    private int nextActiveIndex(int fromIdx) {
        int n = matchPlayers.size();
        if (n == 0) return -1;
        for (int step = 1; step <= n; step++) {
            int idx = Math.floorMod(fromIdx + step, n);
            if (!matchPlayers.get(idx).isSafe()) {
                return idx;
            }
        }
        return -1;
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

    // ---- Snapshot ----

    @Override
    public QosClientSnapshot buildSnapshotFor(UUID viewerUuid) {
        UUID hostUuid = getHostUuid();
        UUID donorUuid = getDonorUuid();
        UUID drawerUuid = getDrawerUuid();
        QosPlayerSeatState donor = getDonorState();
        QosPlayerSeatState viewerState = findPlayer(viewerUuid);
        boolean spectator = phase.isInMatch() ? (viewerState == null) : !canControlTable(viewerUuid);

        List<Card> myHand = viewerState != null
                ? Collections.unmodifiableList(new ArrayList<>(viewerState.getHand()))
                : List.of();
        List<QosClientSnapshot.PlayerPublicInfo> publicPlayers = buildPublicPlayerInfos(hostUuid, donorUuid, drawerUuid);

        boolean canControl = canControlTable(viewerUuid);
        boolean canEditSettings = (phase == QosPhase.LOBBY || phase == QosPhase.ROUND_END) && canControl;
        boolean canAddBot = canEditSettings && humanSeated.size() + botCount < MAX_PLAYERS && botCount < MAX_BOTS;
        boolean canRemoveBot = canEditSettings && botCount > 0;
        boolean canStart = canEditSettings && !humanSeated.isEmpty()
                && currentlySeated.size() >= MIN_PLAYERS && currentlySeated.size() <= MAX_PLAYERS;

        boolean canDiscardPair = viewerState != null && !viewerState.isSafe()
                && ((phase == QosPhase.INITIAL_DISCARD)
                || (phase == QosPhase.RESOLVE_PAIR && Objects.equals(viewerUuid, drawerUuid)))
                && QosPairFinder.hasAnyPair(viewerState.getHand(), pairRule);
        boolean canShuffle = phase == QosPhase.DRAWING && donor != null
                && Objects.equals(viewerUuid, donorUuid) && donor.getHand().size() > 1;
        boolean canDraw = phase == QosPhase.DRAWING && donor != null && donor.getHand().size() > 0
                && Objects.equals(viewerUuid, drawerUuid);
        Card visibleDrawn = (Objects.equals(viewerUuid, drawerUuid) && phase == QosPhase.RESOLVE_PAIR)
                ? lastDrawnCard : null;

        return new QosClientSnapshot(
                phase, deckSize, pairRule, autoDiscardPairs, gameMode, selectedCatalogIndex,
                hostUuid, viewerUuid, spectator, myHand,
                donorUuid, drawerUuid,
                donor != null ? donor.getHand().size() : 0,
                donor != null ? donor.getShuffleCount() : 0,
                botHoverDonorIndex,
                visibleDrawn,
                List.copyOf(lastDiscardedPair),
                discardPileCount,
                revealedQueenCard,
                finalHolderUuid,
                List.copyOf(publicPlayers),
                currentlySeated.size(),
                botCount,
                roundsPlayed,
                statusKey, statusArg1, statusArg2,
                getPausedLeaverNames(),
                pauseReplaceVotes.size(),
                countRequiredVotes(),
                canEditSettings,
                canAddBot,
                canRemoveBot,
                canStart,
                canDiscardPair,
                canShuffle,
                canDraw,
                phase == QosPhase.ROUND_END && canControl,
                canControl && phase != QosPhase.LOBBY,
                canControl && phase != QosPhase.LOBBY,
                phase == QosPhase.PAUSED && canControl,
                phase == QosPhase.PAUSED && canControl,
                autoContinueTicks
        );
    }

    private List<QosClientSnapshot.PlayerPublicInfo> buildPublicPlayerInfos(UUID hostUuid,
                                                                            UUID donorUuid,
                                                                            UUID drawerUuid) {
        List<QosClientSnapshot.PlayerPublicInfo> publicPlayers = new ArrayList<>();
        if (phase == QosPhase.LOBBY) {
            for (SeatPlayerInfo seat : currentlySeated) {
                QosPlayerSessionStats stats = sessionStats.getOrDefault(seat.uuid(), QosPlayerSessionStats.ZERO);
                publicPlayers.add(new QosClientSnapshot.PlayerPublicInfo(
                        seat.uuid(), seat.name(), seat.chairSlotIndex(), 0,
                        BotIdentityRegistry.isBotUuid(seat.uuid()),
                        Objects.equals(seat.uuid(), hostUuid),
                        false, false, false, false, stats.wins(), stats.losses()));
            }
            return publicPlayers;
        }
        for (QosPlayerSeatState ps : matchPlayers) {
            QosPlayerSessionStats stats = sessionStats.getOrDefault(ps.getUuid(), QosPlayerSessionStats.ZERO);
            publicPlayers.add(new QosClientSnapshot.PlayerPublicInfo(
                    ps.getUuid(), ps.getName(), ps.getChairSlotIndex(), ps.getHand().size(),
                    BotIdentityRegistry.isBotUuid(ps.getUuid()),
                    Objects.equals(ps.getUuid(), hostUuid),
                    ps.isSafe(),
                    Objects.equals(ps.getUuid(), donorUuid),
                    Objects.equals(ps.getUuid(), drawerUuid),
                    ps.isLeftTable(),
                    stats.wins(), stats.losses()));
        }
        return publicPlayers;
    }

    @Override
    public int getSeatIndexForPlayer(UUID playerUuid) {
        QosPlayerSeatState ps = findPlayer(playerUuid);
        return ps != null ? ps.getChairSlotIndex() : -1;
    }

    @Override
    public int getHandSizeForPlayer(UUID playerUuid) {
        QosPlayerSeatState ps = findPlayer(playerUuid);
        return ps != null ? ps.getHand().size() : 0;
    }

    @Override
    public int consumeLastShuffledSeatIndex() {
        int s = lastShuffledSeatIndex;
        lastShuffledSeatIndex = -1;
        return s;
    }

    @Override
    public boolean consumeDeckShuffleTrigger() {
        boolean pending = deckShufflePending;
        deckShufflePending = false;
        return pending;
    }

    private void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key;
        this.statusArg1 = arg1 != null ? arg1 : "";
        this.statusArg2 = arg2 != null ? arg2 : "";
    }
}
