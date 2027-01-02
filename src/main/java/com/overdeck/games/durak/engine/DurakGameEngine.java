package com.overdeck.games.durak.engine;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEngine;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamRuleProfile;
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
 * Pure Java, server-authoritative game engine coordinator for classic Russian Durak (36-card deck).
 * Delegates specialized mechanics to package-private subsystems:
 * {@link DurakBotRegistry}, {@link DurakMoveValidator}, {@link DurakBluffManager},
 * {@link DurakDrawManager}, {@link DurakPauseController}, {@link DurakSessionState},
 * {@link DurakSeatingManager}, {@link DurakBoutResolver}, and {@link DurakSnapshotBuilder}.
 */
public final class DurakGameEngine implements TableGameEngine {
    public record BluffCheckResult(boolean caught, int slotIndex, UUID blufferUuid) {
        public static final BluffCheckResult MISS = new BluffCheckResult(false, -1, null);
    }

    public enum MagnifierInspectOutcome {
        REJECTED,
        BLUFF_CAUGHT,
        MISS
    }

    public record MagnifierInspectResult(
            MagnifierInspectOutcome outcome,
            int slotIndex,
            boolean isDefenseCard,
            UUID blufferUuid,
            int missesNow,
            boolean locked
    ) {
        public static final MagnifierInspectResult REJECTED =
                new MagnifierInspectResult(MagnifierInspectOutcome.REJECTED, -1, false, null, 0, false);

        public boolean caught() {
            return outcome == MagnifierInspectOutcome.BLUFF_CAUGHT;
        }
    }

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;
    public static final int TEAM_2V2_PLAYERS = 4;
    public static final int MAX_BOTS = 5;
    public static final int HAND_REFILL_TARGET = 6;
    public static final int INITIAL_BOUT_LIMIT = 5;
    public static final int STANDARD_BOUT_LIMIT = 6;
    public static final int MAX_MAGNIFIER_MISSES_PER_GAME = 5;
    public static final int FINAL_BLUFF_CHECK_BASE_TICKS = 100;      // 5.0 s
    public static final int FINAL_BLUFF_CHECK_HARD_CAP_TICKS = 240;  // 12.0 s

    private final Random random;
    private final DurakSessionState session = new DurakSessionState();
    private final DurakSeatingManager seating = new DurakSeatingManager();
    private final DurakBoutResolver boutResolver = new DurakBoutResolver();
    private final DurakBluffManager bluffManager = new DurakBluffManager();
    private final DurakMagnifierManager magnifierManager = new DurakMagnifierManager();
    private final DurakBotMagnifierController botMagnifierController = new DurakBotMagnifierController();
    private final DurakDrawManager drawManager = new DurakDrawManager();
    private final DurakPauseController pauseController = new DurakPauseController();

    private DurakGamePhase phase = DurakGamePhase.LOBBY;
    private DurakGameMode mode = DurakGameMode.PODKIDNOY;
    private boolean bluffEnabled = true;
    private boolean epoletsEnabled = true;
    private boolean teamMode2v2 = false;
    private String team0Name = "";
    private String team1Name = "";
    private final Map<UUID, Integer> lobbyAssignedTeams = new HashMap<>();
    private int winningTeamIndex = -1;
    private int losingTeamIndex = -1;
    private int selectedCatalogIndex = 0;

    private final List<DurakPlayerSeatState> matchPlayers = new ArrayList<>();
    private final List<Card> deck = new ArrayList<>();
    private Suit trumpSuit;
    private Card bottomTrumpCard;
    private int discardCount;

    private final List<DurakTableSlot> tableSlots = new ArrayList<>();
    private boolean firstBitoHappened;
    private int roundTurnIndex = 1;
    private int cardsPlayedInRound = 0;
    private int mainAttackerIndex = -1;
    private int defenderIndex = -1;

    private final LinkedHashSet<UUID> boutAttackerOrder = new LinkedHashSet<>();
    private final Set<UUID> passedPlayers = new HashSet<>();

    public static final int FIRST_TURN_REVEAL_TICKS = 36;

    private UUID loserUuid;
    private boolean draw;
    private Card firstTurnProofCard;
    private UUID firstTurnProofPlayerUuid;
    private int firstTurnRevealTicks = 0;

    private String statusKey = "gui.overdeck.status.lobby_waiting";
    private String statusArg1 = "";
    private String statusArg2 = "";
    private boolean persistenceDirty = false;
    private boolean deckShufflePending = false;
    private int autoContinueTicks = 0;

    private boolean pendingFinalBoutDefenderTook = false;
    private int finalBluffCheckBaseTicksRemaining = 0;
    private int finalBluffCheckHardCapTicksRemaining = 0;
    private boolean finalBluffCheckLastPaused = false;
    private boolean viewerOnlySyncNeeded = false;
    private boolean cachedBotMoveValid = false;
    private long cachedBotStateSig = 0L;
    private DurakBotRegistry.BotMove cachedBotMove = null;
    private final Set<UUID> finalBluffCheckAccepted = new HashSet<>();

    public DurakGameEngine() {
        this(new java.security.SecureRandom());
    }

    public DurakGameEngine(Random random) {
        this.random = Objects.requireNonNull(random);
    }

    public static boolean isBotUuid(UUID uuid) {
        return DurakBotRegistry.isBotUuid(uuid);
    }

    public static double computeBotBluffDetectChance(int turnIndex) {
        return DurakBluffManager.computeBotBluffDetectChance(turnIndex);
    }

    // ---- Persistence & state accessors ----

    public DurakGameMode getMode() { return mode; }
    public void setMode(DurakGameMode mode) { if (mode != null) this.mode = mode; }
    public boolean isBluffEnabled() { return bluffEnabled; }
    public void setBluffEnabled(boolean bluffEnabled) { this.bluffEnabled = bluffEnabled; }
    public boolean isEpoletsEnabled() { return epoletsEnabled; }
    public void setEpoletsEnabled(boolean epoletsEnabled) { this.epoletsEnabled = epoletsEnabled; }
    public boolean isTeamMode2v2() { return teamMode2v2; }
    public void setTeamMode2v2(boolean teamMode2v2) {
        this.teamMode2v2 = teamMode2v2;
        if (teamMode2v2 && phase == DurakGamePhase.LOBBY) {
            seating.clampBotsForMaxPlayers(TEAM_2V2_PLAYERS);
            syncLobbyMatchPlayers();
        }
    }
    public int getWinningTeamIndex() { return winningTeamIndex; }
    public int getLosingTeamIndex() { return losingTeamIndex; }
    public String getTeam0Name() { return team0Name; }
    public String getTeam1Name() { return team1Name; }
    public int getSelectedCatalogIndex() { return selectedCatalogIndex; }
    public void setSelectedCatalogIndex(int index) { this.selectedCatalogIndex = Math.max(0, index); }
    public UUID getLastLoserUuid() { return session.getLastLoserUuid(); }
    public void setLastLoserUuid(UUID lastLoserUuid) { session.setLastLoserUuid(lastLoserUuid); }
    public int getRoundsPlayed() { return session.getRoundsPlayed(); }
    public void setRoundsPlayed(int roundsPlayed) { session.setRoundsPlayed(roundsPlayed); }
    public Map<UUID, DurakPlayerSessionStats> getSessionStatsView() { return session.getStatsView(); }
    public DurakPlayerSessionStats getOrCreateStats(UUID uuid) { return session.getOrCreateStats(uuid); }
    public void putSessionStats(UUID uuid, DurakPlayerSessionStats stats) { session.putStats(uuid, stats); }
    public void clearSessionStats() { session.clear(); }
    public boolean isLastMatchEpoletsAwarded() { return session.isLastMatchEpoletsAwarded(); }
    public int getLastMatchEpoletsLevel() { return session.getLastMatchEpoletsLevel(); }
    public BluffCheckResult pollLastBluffCaught() { return bluffManager.pollLastBluffCaught(); }
    public int getBotCount() { return seating.getBotCount(); }

    @Override
    public int getLobbyBotCount() { return seating.getBotCount(); }

    @Override
    public void setLobbyBotCount(int count) { seating.setBotCount(count); }

    @Override
    public boolean selectPreviewCatalogIndex(UUID actorUuid, int index) {
        if (phase != DurakGamePhase.LOBBY && phase != DurakGamePhase.FINISHED) return false;
        if (!seating.canControlTable(actorUuid, matchPlayers)) return false;
        int clamped = Math.max(0, index);
        if (this.selectedCatalogIndex == clamped) return false;
        this.selectedCatalogIndex = clamped;
        this.persistenceDirty = true;
        return true;
    }

    public void setBotCount(int count) {
        seating.setBotCount(count);
        if (phase == DurakGamePhase.LOBBY) {
            syncLobbyMatchPlayers();
        }
    }

    public DurakGamePhase getPhase() { return phase; }
    public Suit getTrumpSuit() { return trumpSuit; }
    public Card getBottomTrumpCard() { return bottomTrumpCard; }
    public int getDeckCount() { return deck.size(); }
    public int getDiscardCount() { return discardCount; }
    public boolean isFirstBitoHappened() { return firstBitoHappened; }
    public int getRoundTurnIndex() { return roundTurnIndex; }
    public int getCardsPlayedInRound() { return cardsPlayedInRound; }
    public int getMaxBoutCards() { return firstBitoHappened ? STANDARD_BOUT_LIMIT : INITIAL_BOUT_LIMIT; }
    public UUID getLoserUuid() { return loserUuid; }
    public boolean isDraw() { return draw; }
    public Card getFirstTurnProofCard() { return firstTurnRevealTicks > 0 ? firstTurnProofCard : null; }
    public UUID getFirstTurnProofPlayerUuid() { return firstTurnRevealTicks > 0 ? firstTurnProofPlayerUuid : null; }
    public boolean isFirstTurnRevealActive() { return firstTurnRevealTicks > 0; }
    public boolean isFinalBluffCheckActive() { return phase == DurakGamePhase.FINAL_BLUFF_CHECK; }
    public int getFinalBluffCheckRemainingTicks() {
        return phase == DurakGamePhase.FINAL_BLUFF_CHECK ? finalBluffCheckBaseTicksRemaining : 0;
    }
    public int getFinalBluffCheckHardCapRemainingTicks() {
        return phase == DurakGamePhase.FINAL_BLUFF_CHECK ? finalBluffCheckHardCapTicksRemaining : 0;
    }
    public boolean isPendingFinalBoutDefenderTook() { return pendingFinalBoutDefenderTook; }
    public boolean isFinalBluffCheckPaused() {
        if (phase != DurakGamePhase.FINAL_BLUFF_CHECK) {
            return false;
        }
        for (DurakPlayerSeatState ps : matchPlayers) {
            UUID id = ps.getUuid();
            if (ps.isActive()
                    && !finalBluffCheckAccepted.contains(id)
                    && isEligibleFinalBluffInspector(id)
                    && magnifierManager.isHolding(id)) {
                return true;
            }
        }
        return false;
    }
    public boolean canAcceptFinalBluffCheck(UUID playerUuid) {
        return phase == DurakGamePhase.FINAL_BLUFF_CHECK
                && playerUuid != null
                && !finalBluffCheckAccepted.contains(playerUuid)
                && isEligibleFinalBluffInspector(playerUuid);
    }
    public boolean hasAcceptedFinalBluffCheck(UUID playerUuid) {
        return phase == DurakGamePhase.FINAL_BLUFF_CHECK
                && playerUuid != null
                && finalBluffCheckAccepted.contains(playerUuid);
    }
    public boolean acceptFinalBluffCheck(UUID actorUuid) {
        if (!canAcceptFinalBluffCheck(actorUuid)) {
            return false;
        }
        finalBluffCheckAccepted.add(actorUuid);
        magnifierManager.drop(actorUuid);
        if (areAllEligibleInspectorsDone()) {
            completeDeferredFinalBout();
        }
        persistenceDirty = true;
        return true;
    }
    public void completeDeferredFinalBoutIfActive() {
        if (phase == DurakGamePhase.FINAL_BLUFF_CHECK) {
            completeDeferredFinalBout();
        }
    }
    public boolean canPlayerThrowIn(int playerIdx) { return DurakMoveValidator.isThrowInEligible(matchPlayers, defenderIndex, playerIdx, teamMode2v2); }
    public boolean hasPassedThisBout(UUID uuid) { return passedPlayers.contains(uuid); }
    public UUID getCurrentDrawerUuid() { return phase == DurakGamePhase.DRAWING ? drawManager.getCurrentDrawerUuid() : null; }
    public UUID getHostUuid() { return seating.getHostUuid(matchPlayers); }
    public int getMinPlayers() { return teamMode2v2 ? TEAM_2V2_PLAYERS : MIN_PLAYERS; }
    public int getMaxPlayers() { return teamMode2v2 ? TEAM_2V2_PLAYERS : MAX_PLAYERS; }
    public boolean isInMatch() { return phase.isInMatch(); }
    @Override
    public boolean isFinished() { return phase == DurakGamePhase.FINISHED; }

    @Override
    public TeamRuleProfile getTeamRuleProfile() {
        return teamMode2v2 ? TeamRuleProfile.TWO_VS_TWO : TeamRuleProfile.NONE;
    }

    @Override
    public void applyLobbyTeams(TableTeamSnapshot teamSnapshot) {
        if (teamSnapshot == null || !teamSnapshot.isEnabled()) {
            return;
        }
        this.team0Name = teamSnapshot.teamDef(0).customName();
        this.team1Name = teamSnapshot.teamDef(1).customName();
        this.lobbyAssignedTeams.clear();
        this.lobbyAssignedTeams.putAll(teamSnapshot.teamByPlayer());
    }

    @Override
    public List<SeatPlayerInfo> getLobbyParticipants() {
        return Collections.unmodifiableList(seating.getCurrentlySeated());
    }

    @Override
    public BettingRuleProfile getBettingProfile(TableBettingConfig config) {
        int mult = epoletsEnabled ? 2 : 1;
        return teamMode2v2
                ? BettingRuleProfile.teamSplit5050(mult)
                : BettingRuleProfile.loserPaysWinners(mult);
    }

    @Override
    public boolean isStartMatchAction(TableGameAction action) {
        return action instanceof DurakAction da
                && (da.type() == DurakAction.ActionType.START_GAME || da.type() == DurakAction.ActionType.NEW_GAME);
    }

    @Override
    public List<UUID> getBettingParticipantUuids() {
        if (phase == DurakGamePhase.LOBBY) {
            return seating.getCurrentlySeated().stream().map(SeatPlayerInfo::uuid).toList();
        }
        return matchPlayers.stream().map(DurakPlayerSeatState::getUuid).toList();
    }

    @Override
    public Optional<TableMatchOutcome> getMatchOutcome() {
        if (phase != DurakGamePhase.FINISHED) {
            return Optional.empty();
        }
        if (draw || (teamMode2v2 ? winningTeamIndex < 0 : loserUuid == null)) {
            return Optional.of(TableMatchOutcome.drawOutcome());
        }
        int mult = (epoletsEnabled && session.isLastMatchEpoletsAwarded()) ? 2 : 1;
        String reason = mult > 1 ? "gui.overdeck.bet.mult.epolets" : "";
        if (teamMode2v2) {
            List<UUID> winners = new ArrayList<>();
            List<UUID> losers = new ArrayList<>();
            for (DurakPlayerSeatState ps : matchPlayers) {
                if (ps.getTeamIndex() == winningTeamIndex) {
                    winners.add(ps.getUuid());
                } else {
                    losers.add(ps.getUuid());
                }
            }
            return Optional.of(TableMatchOutcome.teamWin(winners, losers, mult, reason));
        }
        List<UUID> winners = new ArrayList<>();
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (!loserUuid.equals(ps.getUuid())) {
                winners.add(ps.getUuid());
            }
        }
        return Optional.of(TableMatchOutcome.loserPaysWinners(loserUuid, winners, mult, reason));
    }
    @Override
    public boolean isLobby() { return phase == DurakGamePhase.LOBBY; }
    @Override
    public int getAutoContinueTicks() { return autoContinueTicks; }
    @Override
    public void setAutoContinueTicks(int ticks) { this.autoContinueTicks = Math.max(0, ticks); }
    @Override
    public boolean autoContinueNextRound() {
        if (phase != DurakGamePhase.FINISHED) return false;
        seating.rebuildEffectiveSeated();
        int seatedCount = seating.getCurrentlySeated().size();
        boolean validCount = teamMode2v2 ? (seatedCount == TEAM_2V2_PLAYERS) : (seatedCount >= MIN_PLAYERS);
        if (seating.getHumanSeated().isEmpty() || !validCount) {
            return false;
        }
        UUID host = getHostUuid();
        if (host == null) return false;
        autoContinueTicks = 0;
        return startGameWithDeck(host, null);
    }
    @Override
    public boolean forceReturnToLobby() {
        phase = DurakGamePhase.LOBBY;
        autoContinueTicks = 0;
        deck.clear();
        resetRoundState();
        session.clear();
        seating.setBotCount(0);
        mode = DurakGameMode.PODKIDNOY;
        bluffEnabled = true;
        epoletsEnabled = true;
        teamMode2v2 = false;
        team0Name = "";
        team1Name = "";
        lobbyAssignedTeams.clear();
        winningTeamIndex = -1;
        losingTeamIndex = -1;
        selectedCatalogIndex = 0;
        discardCount = 0;
        loserUuid = null;
        draw = false;
        bottomTrumpCard = null;
        trumpSuit = null;
        mainAttackerIndex = -1;
        defenderIndex = -1;
        setStatus("gui.overdeck.status.lobby_waiting", "", "");
        seating.rebuildEffectiveSeated();
        syncLobbyMatchPlayers();
        persistenceDirty = true;
        return true;
    }
    public int getBotActionDelayTicks() { return phase == DurakGamePhase.DRAWING ? 8 : 18; }
    public boolean canControlTable(UUID actorUuid) { return seating.canControlTable(actorUuid, matchPlayers); }
    public boolean consumePersistenceDirty() {
        boolean d = persistenceDirty;
        persistenceDirty = false;
        return d;
    }

    @Override
    public boolean tickEngine() {
        boolean changed = false;
        if (firstTurnRevealTicks > 0) {
            firstTurnRevealTicks--;
            if (firstTurnRevealTicks == 0) {
                firstTurnProofCard = null;
                firstTurnProofPlayerUuid = null;
                changed = true;
            }
        }
        if (firstTurnRevealTicks == 0 && botMagnifierController.tick(this, magnifierManager, random)) {
            changed = true;
        }
        if (phase == DurakGamePhase.FINAL_BLUFF_CHECK) {
            if (areAllEligibleInspectorsDone()) {
                completeDeferredFinalBout();
                changed = true;
            } else {
                boolean paused = isFinalBluffCheckPaused();
                finalBluffCheckHardCapTicksRemaining = Math.max(0, finalBluffCheckHardCapTicksRemaining - 1);
                if (!paused) {
                    finalBluffCheckBaseTicksRemaining = Math.max(0, finalBluffCheckBaseTicksRemaining - 1);
                }
                if (finalBluffCheckHardCapTicksRemaining <= 0 || finalBluffCheckBaseTicksRemaining <= 0) {
                    completeDeferredFinalBout();
                    changed = true;
                } else {
                    if (paused != finalBluffCheckLastPaused) {
                        changed = true;
                    } else if (finalBluffCheckBaseTicksRemaining % 5 == 0
                            || finalBluffCheckHardCapTicksRemaining % 20 == 0) {
                        viewerOnlySyncNeeded = true;
                    }
                    finalBluffCheckLastPaused = paused;
                }
            }
        }
        if (magnifierManager.consumePositionDirty()) {
            changed = true;
        }
        return changed;
    }

    @Override
    public boolean consumeViewerOnlySyncNeeded() {
        boolean needed = viewerOnlySyncNeeded;
        viewerOnlySyncNeeded = false;
        return needed;
    }

    @Override
    public List<TableGameEvent> drainPendingVisualEvents() {
        List<DurakEvent> cursorEvents = magnifierManager.drainCursorEvents();
        if (cursorEvents.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(cursorEvents);
    }

    @Override
    public boolean handleAction(UUID actorUuid, TableGameAction action) {
        if (!(action instanceof DurakAction durakAction)) {
            return false;
        }
        if (firstTurnRevealTicks > 0) {
            switch (durakAction.type()) {
                case ATTACK, DEFEND, TRANSFER, TAKE, PASS_OR_BITO -> {
                    return false;
                }
                default -> {
                }
            }
        }
        DurakGameMode prevMode = mode;
        boolean prevBluff = bluffEnabled;
        boolean prevEpolets = epoletsEnabled;
        boolean prevTeamMode = teamMode2v2;
        int prevSelected = selectedCatalogIndex;
        UUID prevLoser = session.getLastLoserUuid();
        int prevBots = seating.getBotCount();
        int prevRounds = session.getRoundsPlayed();
        DurakGamePhase prevPhase = phase;

        boolean changed = switch (durakAction.type()) {
            case START_GAME -> startGame(actorUuid);
            case TOGGLE_MODE -> toggleMode(actorUuid);
            case TOGGLE_BLUFF -> toggleBluff(actorUuid);
            case TOGGLE_EPOLETS -> toggleEpolets(actorUuid);
            case TOGGLE_TEAM_MODE -> toggleTeamMode(actorUuid);
            case SELECT_GAME -> selectCatalogGame(actorUuid, durakAction.cardId());
            case ADD_BOT -> addBot(actorUuid);
            case REMOVE_BOT -> removeBot(actorUuid);
            case ATTACK -> durakAction.cardId() >= 0 && durakAction.cardId() < Card.TOTAL_CARDS
                    && playAttackCard(actorUuid, Card.fromId(durakAction.cardId()));
            case DEFEND -> durakAction.cardId() >= 0 && durakAction.cardId() < Card.TOTAL_CARDS
                    && playDefendCard(actorUuid, Card.fromId(durakAction.cardId()), durakAction.targetSlotIndex());
            case TRANSFER -> durakAction.cardId() >= 0 && durakAction.cardId() < Card.TOTAL_CARDS
                    && playTransferCard(actorUuid, Card.fromId(durakAction.cardId()));
            case TAKE -> declareTake(actorUuid);
            case PASS_OR_BITO -> declareBitoOrPass(actorUuid);
            case DRAW_CARD -> drawCardFromDeck(actorUuid);
            case CONTINUE_SESSION -> continueSession(actorUuid);
            case NEW_GAME -> startNewSession(actorUuid);
            case RETURN_TO_LOBBY -> returnToLobby(actorUuid);
            case VOTE_REPLACE_BOT -> voteReplaceWithBot(actorUuid);
            case ABORT_PAUSED -> abortPausedMatch(actorUuid);
            case INSPECT_BLUFF -> false; // Legacy direct-click bluff inspection disabled for humans; use magnifier.
            case TOGGLE_MAGNIFIER -> toggleMagnifier(actorUuid, durakAction.flag());
            case MOVE_MAGNIFIER -> {
                moveMagnifier(actorUuid, durakAction.tableX(), durakAction.tableZ());
                yield false; // Synced on next tickEngine() without resetting botActionCooldown or dirtying chunk.
            }
            case INSPECT_CARD_WITH_MAGNIFIER -> {
                MagnifierInspectResult res = inspectCardWithMagnifier(
                        actorUuid, durakAction.targetSlotIndex(), durakAction.flag());
                yield res.caught() || res.locked();
            }
            case ACCEPT_FINAL_BLUFF_CHECK -> acceptFinalBluffCheck(actorUuid);
        };

        if (prevMode != mode
                || prevBluff != bluffEnabled
                || prevEpolets != epoletsEnabled
                || prevTeamMode != teamMode2v2
                || prevSelected != selectedCatalogIndex
                || prevBots != seating.getBotCount()
                || prevRounds != session.getRoundsPlayed()
                || prevPhase != phase
                || !Objects.equals(prevLoser, session.getLastLoserUuid())) {
            persistenceDirty = true;
        }
        return changed;
    }

    @Override
    public List<TableGameEvent> drainPendingEvents() {
        List<TableGameEvent> events = new ArrayList<>();
        BluffCheckResult caught = pollLastBluffCaught();
        if (caught != null && caught.caught()) {
            persistenceDirty = true;
            events.add(new DurakEvent.BluffCaught(caught.slotIndex(), caught.blufferUuid(), null, false));
        }
        List<DurakEvent> magEvents = magnifierManager.drainEvents();
        if (!magEvents.isEmpty()) {
            persistenceDirty = true;
            events.addAll(magEvents);
        }
        return events.isEmpty() ? List.of() : List.copyOf(events);
    }
    public List<DurakTableSlot> getTableSlotsView() { return Collections.unmodifiableList(tableSlots); }
    public List<DurakPlayerSeatState> getMatchPlayersView() { return Collections.unmodifiableList(matchPlayers); }

    public UUID getMainAttackerUuid() {
        return (mainAttackerIndex >= 0 && mainAttackerIndex < matchPlayers.size())
                ? matchPlayers.get(mainAttackerIndex).getUuid() : null;
    }

    public UUID getDefenderUuid() {
        return (defenderIndex >= 0 && defenderIndex < matchPlayers.size())
                ? matchPlayers.get(defenderIndex).getUuid() : null;
    }

    // ---- Bot Management & Execution ----

    public boolean addBot(UUID actorUuid) {
        if (!seating.addBot(phase, actorUuid, matchPlayers, getMaxPlayers())) return false;
        if (phase == DurakGamePhase.LOBBY) syncLobbyMatchPlayers();
        return true;
    }

    public boolean removeBot(UUID actorUuid) {
        if (!seating.removeBot(phase, actorUuid, matchPlayers)) return false;
        if (phase == DurakGamePhase.LOBBY) syncLobbyMatchPlayers();
        return true;
    }

    private long computeBotStateSignature() {
        long h = phase.ordinal();
        h = h * 31L + (firstTurnRevealTicks > 0 ? 1 : 0);
        h = h * 31L + mainAttackerIndex;
        h = h * 31L + defenderIndex;
        h = h * 31L + tableSlots.size();
        int defended = 0;
        for (int i = 0; i < tableSlots.size(); i++) {
            if (tableSlots.get(i).isDefended()) {
                defended++;
            }
        }
        h = h * 31L + defended;
        h = h * 31L + deck.size();
        h = h * 31L + cardsPlayedInRound;
        h = h * 31L + passedPlayers.size();
        h = h * 31L + (firstBitoHappened ? 1 : 0);
        UUID drawer = getCurrentDrawerUuid();
        h = h * 31L + (drawer != null ? drawer.hashCode() : 0);
        int activeMask = 0;
        int busyMask = 0;
        int handTotal = 0;
        for (int i = 0; i < matchPlayers.size(); i++) {
            DurakPlayerSeatState ps = matchPlayers.get(i);
            if (ps.isActive()) {
                activeMask |= (1 << i);
                handTotal += ps.getHand().size();
                if (botMagnifierController.isBotBusy(ps.getUuid())) {
                    busyMask |= (1 << i);
                }
            }
        }
        h = h * 31L + activeMask;
        h = h * 31L + handTotal;
        h = h * 31L + busyMask;
        return h;
    }

    public boolean hasPendingBotMove() {
        if (firstTurnRevealTicks > 0
                || !phase.isInMatch()
                || phase == DurakGamePhase.PAUSED
                || phase == DurakGamePhase.FINAL_BLUFF_CHECK) {
            cachedBotMoveValid = false;
            cachedBotMove = null;
            return false;
        }
        long sig = computeBotStateSignature();
        if (cachedBotMoveValid && cachedBotStateSig == sig) {
            return cachedBotMove != null;
        }
        cachedBotMove = DurakBotRegistry.findNextBotDecision(
                this, phase, matchPlayers, tableSlots, mainAttackerIndex, defenderIndex,
                getCurrentDrawerUuid(), botMagnifierController::isBotBusy);
        cachedBotStateSig = sig;
        cachedBotMoveValid = true;
        return cachedBotMove != null;
    }

    public boolean tickBotStep() {
        UUID prevLoser = session.getLastLoserUuid();
        DurakGamePhase prevPhase = phase;
        DurakBotRegistry.BotMove next;
        long sig = computeBotStateSignature();
        if (cachedBotMoveValid && cachedBotStateSig == sig) {
            next = cachedBotMove;
        } else {
            next = DurakBotRegistry.findNextBotDecision(
                    this, phase, matchPlayers, tableSlots, mainAttackerIndex, defenderIndex,
                    getCurrentDrawerUuid(), botMagnifierController::isBotBusy);
        }
        cachedBotMoveValid = false;
        cachedBotMove = null;
        if (next == null) return false;
        DurakBotAI.Decision d = next.decision();
        UUID botId = next.botUuid();
        boolean changed = switch (d.type()) {
            case ATTACK -> playAttackCard(botId, d.card());
            case DEFEND -> playDefendCard(botId, d.card(), d.targetSlotIndex());
            case TRANSFER -> playTransferCard(botId, d.card());
            case TAKE -> declareTake(botId);
            case PASS_OR_BITO -> declareBitoOrPass(botId);
            case DRAW -> drawCardFromDeck(botId);
            case INSPECT_BLUFF -> inspectBluff(botId, d.targetSlotIndex()).caught();
            case NONE -> false;
        };
        if (!Objects.equals(prevLoser, session.getLastLoserUuid()) || prevPhase != phase) {
            persistenceDirty = true;
        }
        return changed;
    }

    // ---- Seating synchronization ----

    public boolean syncSeatedPlayers(List<SeatPlayerInfo> seatedClockwise) {
        UUID prevLoser = session.getLastLoserUuid();
        boolean changed = seating.syncHumans(seatedClockwise, getMaxPlayers());
        if (phase == DurakGamePhase.LOBBY) {
            syncLobbyMatchPlayers();
            if (!Objects.equals(prevLoser, session.getLastLoserUuid())) persistenceDirty = true;
            return changed;
        }
        if (phase.isInMatch()) {
            Set<UUID> seatedHumanUuids = new HashSet<>();
            for (SeatPlayerInfo info : seating.getHumanSeated()) {
                seatedHumanUuids.add(info.uuid());
                DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, info.uuid());
                if (ps != null) {
                    ps.setName(info.name());
                    if (pauseController.handlePlayerReturned(info.uuid(), ps)) changed = true;
                }
            }
            DurakGamePhase resumed = pauseController.tryResumeIfAllReturned(phase);
            if (resumed != null) {
                phase = resumed;
                updateTurnStatus();
                changed = true;
            }
            List<UUID> leftNow = new ArrayList<>();
            for (DurakPlayerSeatState ps : matchPlayers) {
                if (!isBotUuid(ps.getUuid()) && !ps.isLeftTable() && !seatedHumanUuids.contains(ps.getUuid())) {
                    leftNow.add(ps.getUuid());
                }
            }
            for (UUID leftId : leftNow) {
                handlePlayerLeftMidMatch(leftId);
                changed = true;
                if (!phase.isInMatch()) break;
            }
        }
        if (!Objects.equals(prevLoser, session.getLastLoserUuid())) persistenceDirty = true;
        return changed;
    }

    public boolean notifyPlayerLeft(UUID playerUuid) {
        if (isBotUuid(playerUuid)) return false;
        UUID prevLoser = session.getLastLoserUuid();
        boolean removed = seating.removeHuman(playerUuid);
        if (phase == DurakGamePhase.LOBBY) {
            syncLobbyMatchPlayers();
            if (!Objects.equals(prevLoser, session.getLastLoserUuid())) persistenceDirty = true;
            return removed;
        }
        if (phase.isInMatch()) {
            DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, playerUuid);
            if (ps != null && !ps.isLeftTable()) {
                handlePlayerLeftMidMatch(playerUuid);
                if (!Objects.equals(prevLoser, session.getLastLoserUuid())) persistenceDirty = true;
                return true;
            }
        }
        if (!Objects.equals(prevLoser, session.getLastLoserUuid())) persistenceDirty = true;
        return removed;
    }

    private void syncLobbyMatchPlayers() {
        seating.populateMatchPlayers(matchPlayers);
        applyStatus(DurakBoutResolver.lobbyStatus(seating, teamMode2v2));
    }

    // ---- Lobby & Match Lifecycle Actions ----

    public boolean toggleMode(UUID actorUuid) {
        if (phase != DurakGamePhase.LOBBY || !seating.canControlTable(actorUuid, matchPlayers)) return false;
        mode = mode.toggled();
        return true;
    }

    public boolean toggleBluff(UUID actorUuid) {
        if (phase != DurakGamePhase.LOBBY || !seating.canControlTable(actorUuid, matchPlayers)) return false;
        bluffEnabled = !bluffEnabled;
        return true;
    }

    public boolean toggleEpolets(UUID actorUuid) {
        if (phase != DurakGamePhase.LOBBY || !seating.canControlTable(actorUuid, matchPlayers)) return false;
        epoletsEnabled = !epoletsEnabled;
        return true;
    }

    public boolean toggleTeamMode(UUID actorUuid) {
        if (phase != DurakGamePhase.LOBBY || !seating.canControlTable(actorUuid, matchPlayers)) return false;
        teamMode2v2 = !teamMode2v2;
        if (teamMode2v2) {
            seating.clampBotsForMaxPlayers(TEAM_2V2_PLAYERS);
        }
        syncLobbyMatchPlayers();
        return true;
    }

    public boolean selectCatalogGame(UUID actorUuid, int index) {
        if (phase != DurakGamePhase.LOBBY || !seating.canControlTable(actorUuid, matchPlayers)) return false;
        int clamped = Math.max(0, index);
        if (selectedCatalogIndex == clamped) return false;
        selectedCatalogIndex = clamped;
        return true;
    }

    public boolean startGame(UUID actorUuid) { return startGameWithDeck(actorUuid, null); }
    public boolean startNewSession(UUID actorUuid) { return startNewSessionWithDeck(actorUuid, null); }
    public boolean continueSession(UUID actorUuid) { return startGameWithDeck(actorUuid, null); }
    public boolean continueSessionWithDeck(UUID actorUuid, List<Card> customDeck) { return startGameWithDeck(actorUuid, customDeck); }

    public boolean isSoloVsBots() {
        int humans = 0;
        int bots = 0;
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (isBotUuid(ps.getUuid())) {
                bots++;
            } else {
                humans++;
            }
        }
        return humans == 1 && bots > 0;
    }

    public boolean startNewSessionWithDeck(UUID actorUuid, List<Card> customDeck) {
        boolean restartInMatch = phase.isInMatch();
        if (!restartInMatch && phase != DurakGamePhase.LOBBY && phase != DurakGamePhase.FINISHED) {
            return false;
        }
        if (!seating.canControlTable(actorUuid, matchPlayers)) {
            return false;
        }
        session.clear();
        if (restartInMatch) {
            phase = DurakGamePhase.LOBBY;
        }
        return startGameWithDeck(actorUuid, customDeck);
    }

    public boolean startGameWithDeck(UUID actorUuid, List<Card> customDeck) {
        if ((phase != DurakGamePhase.LOBBY && phase != DurakGamePhase.FINISHED) || !seating.canControlTable(actorUuid, matchPlayers)) {
            return false;
        }
        if (phase == DurakGamePhase.LOBBY && selectedCatalogIndex != 0) {
            return false;
        }
        seating.rebuildEffectiveSeated();
        if (seating.getHumanSeated().isEmpty()) return false;
        int seatedCount = seating.getCurrentlySeated().size();
        if (teamMode2v2) {
            if (seatedCount != TEAM_2V2_PLAYERS) return false;
        } else if (seatedCount < MIN_PLAYERS || seatedCount > MAX_PLAYERS) {
            return false;
        }

        seating.populateMatchPlayers(matchPlayers);
        if (teamMode2v2) {
            assignAndOrderTeamsFor2v2();
        } else {
            for (DurakPlayerSeatState ps : matchPlayers) {
                ps.setTeamIndex(-1);
            }
        }
        deck.clear();
        if (customDeck != null) {
            if (customDeck.size() != 36) {
                throw new IllegalArgumentException("Custom deck must contain exactly 36 cards");
            }
            deck.addAll(customDeck);
        } else {
            for (Suit s : Suit.values()) {
                for (Rank r : Rank.values()) {
                    if (r.getValue() >= 6) deck.add(new Card(s, r));
                }
            }
            Deck.fisherYatesShuffle(deck, random);
        }

        resetRoundState();
        session.incrementRoundsPlayed();

        Card lastDealtCard = null;
        for (int round = 0; round < HAND_REFILL_TARGET; round++) {
            for (DurakPlayerSeatState ps : matchPlayers) {
                Card c = deck.remove(0);
                ps.getHand().add(c);
                lastDealtCard = c;
            }
        }

        final Card trumpReferenceCard;
        if (!deck.isEmpty()) {
            bottomTrumpCard = deck.get(deck.size() - 1);
            trumpSuit = bottomTrumpCard.suit();
            trumpReferenceCard = bottomTrumpCard;
        } else {
            bottomTrumpCard = null;
            trumpSuit = lastDealtCard.suit();
            trumpReferenceCard = lastDealtCard;
        }

        DurakMoveValidator.FirstTurnResult turn = DurakMoveValidator.determineFirstTurn(matchPlayers, trumpSuit, trumpReferenceCard, session.getLastLoserUuid(), random);
        mainAttackerIndex = turn.attackerIndex();
        defenderIndex = teamMode2v2
                ? DurakMoveValidator.findNextActiveOpponentIndex(matchPlayers, mainAttackerIndex, true)
                : turn.defenderIndex();
        if (turn.proofTrumpCard() != null && mainAttackerIndex >= 0 && mainAttackerIndex < matchPlayers.size()) {
            firstTurnProofCard = turn.proofTrumpCard();
            firstTurnProofPlayerUuid = matchPlayers.get(mainAttackerIndex).getUuid();
            firstTurnRevealTicks = FIRST_TURN_REVEAL_TICKS;
        } else {
            firstTurnProofCard = null;
            firstTurnProofPlayerUuid = null;
            firstTurnRevealTicks = 0;
        }
        phase = DurakGamePhase.ATTACKING;
        deckShufflePending = true;
        updateTurnStatus();
        return true;
    }

    public boolean returnToLobby(UUID actorUuid) {
        if (!phase.isInMatch() && phase != DurakGamePhase.FINISHED) return false;
        if (!seating.canControlTable(actorUuid, matchPlayers)) return false;

        phase = DurakGamePhase.LOBBY;
        autoContinueTicks = 0;
        deck.clear();
        resetRoundState();
        session.clear();
        seating.setBotCount(0);
        mode = DurakGameMode.PODKIDNOY;
        bluffEnabled = true;
        epoletsEnabled = true;
        teamMode2v2 = false;
        team0Name = "";
        team1Name = "";
        lobbyAssignedTeams.clear();
        winningTeamIndex = -1;
        losingTeamIndex = -1;
        selectedCatalogIndex = 0;
        discardCount = 0;
        loserUuid = null;
        draw = false;
        bottomTrumpCard = null;
        trumpSuit = null;
        mainAttackerIndex = -1;
        defenderIndex = -1;
        setStatus("gui.overdeck.status.lobby_waiting", "", "");
        seating.rebuildEffectiveSeated();
        syncLobbyMatchPlayers();
        return true;
    }

    private void resetRoundState() {
        tableSlots.clear();
        boutResolver.clearLastBout();
        boutAttackerOrder.clear();
        passedPlayers.clear();
        drawManager.reset();
        pauseController.resetMatchPauseState();
        bluffManager.clear();
        magnifierManager.clearRoundState();
        botMagnifierController.resetForNewGame();
        session.resetMatchEpolets();
        session.resetRoundBluffFlags();
        discardCount = 0;
        firstBitoHappened = false;
        roundTurnIndex = 1;
        cardsPlayedInRound = 0;
        loserUuid = null;
        winningTeamIndex = -1;
        losingTeamIndex = -1;
        draw = false;
        firstTurnProofCard = null;
        firstTurnProofPlayerUuid = null;
        firstTurnRevealTicks = 0;
        autoContinueTicks = 0;
        clearFinalBluffCheckState();
    }

    private void clearFinalBluffCheckState() {
        pendingFinalBoutDefenderTook = false;
        finalBluffCheckBaseTicksRemaining = 0;
        finalBluffCheckHardCapTicksRemaining = 0;
        finalBluffCheckLastPaused = false;
        finalBluffCheckAccepted.clear();
    }

    // ---- Core Gameplay Actions ----

    public boolean playAttackCard(UUID playerUuid, Card card) {
        if (!phase.isInMatch() || phase == DurakGamePhase.DRAWING || phase == DurakGamePhase.PAUSED
                || phase == DurakGamePhase.FINAL_BLUFF_CHECK || card == null) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx == defenderIndex) return false;
        DurakPlayerSeatState player = matchPlayers.get(playerIdx);
        if (!player.isActive() || !player.getHand().contains(card)) return false;

        boolean legal = canCardAttack(playerIdx, card);
        boolean isAttackBluff = false;
        if (!legal) {
            boolean canTryAttackBluff = !tableSlots.isEmpty()
                    && defenderIndex >= 0 && defenderIndex < matchPlayers.size()
                    && (phase == DurakGamePhase.ATTACKING || phase == DurakGamePhase.DEFENDING || phase == DurakGamePhase.TAKING_THROW_IN)
                    && !passedPlayers.contains(playerUuid)
                    && DurakMoveValidator.isThrowInEligible(matchPlayers, defenderIndex, playerIdx, teamMode2v2)
                    && tableSlots.size() < getMaxBoutCards()
                    && DurakMoveValidator.countUndefended(tableSlots) < matchPlayers.get(defenderIndex).getHand().size()
                    && bluffEnabled
                    && bluffManager.canPlayerBluff(playerUuid, session.getStats(playerUuid));
            if (!canTryAttackBluff) return false;
            isAttackBluff = true;
        }

        if (firstTurnRevealTicks > 0) {
            firstTurnRevealTicks = 0;
            firstTurnProofCard = null;
            firstTurnProofPlayerUuid = null;
        }

        boolean botDetected = isAttackBluff && random.nextDouble() < computeBotBluffDetectChance(roundTurnIndex);
        player.getHand().remove(card);
        cardsPlayedInRound++;
        DurakTableSlot slot = new DurakTableSlot(card, playerUuid, resolveSeatIndex(playerIdx), isAttackBluff, botDetected);
        tableSlots.add(slot);
        bluffManager.recordPlay(slot, false, card);
        boutAttackerOrder.add(playerUuid);
        passedPlayers.clear();
        if (phase == DurakGamePhase.TAKING_THROW_IN) {
            checkAutoFinishBout();
        } else {
            phase = DurakGamePhase.DEFENDING;
            updateTurnStatus();
        }
        return true;
    }

    public boolean playDefendCard(UUID playerUuid, Card card, int targetSlotIndex) {
        if (phase != DurakGamePhase.DEFENDING || card == null) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex) return false;
        DurakPlayerSeatState defender = matchPlayers.get(playerIdx);
        if (!defender.isActive() || !defender.getHand().contains(card)) return false;
        if (targetSlotIndex < 0 || targetSlotIndex >= tableSlots.size()) return false;
        DurakTableSlot slot = tableSlots.get(targetSlotIndex);
        if (slot.isDefended()) return false;

        boolean legal = DurakMoveValidator.canBeat(card, slot.getAttackCard(), trumpSuit);
        boolean isBluff = false;
        if (!legal) {
            if (!bluffEnabled || !bluffManager.canPlayerBluff(playerUuid, session.getStats(playerUuid))) return false;
            isBluff = true;
        }

        boolean botDetected = isBluff && random.nextDouble() < computeBotBluffDetectChance(roundTurnIndex);
        defender.getHand().remove(card);
        cardsPlayedInRound++;
        slot.setDefenseCard(card, isBluff, botDetected);
        bluffManager.recordPlay(slot, true, card);
        if (DurakMoveValidator.countUndefended(tableSlots) == 0) {
            phase = DurakGamePhase.ATTACKING;
            passedPlayers.clear();
            if (!checkAutoFinishBout()) updateTurnStatus();
        } else {
            updateTurnStatus();
        }
        return true;
    }

    public BluffCheckResult inspectBluff(UUID inspectorUuid, int slotIndex) {
        if (defenderIndex < 0 || defenderIndex >= matchPlayers.size()) return BluffCheckResult.MISS;
        DurakBluffManager.InspectionOutcome outcome = bluffManager.inspectBluffDetailed(
                phase, matchPlayers, defenderIndex, boutAttackerOrder, tableSlots, trumpSuit, inspectorUuid, slotIndex, teamMode2v2);
        BluffCheckResult result = outcome.result();
        if (result.caught()) {
            session.getOrCreateStats(result.blufferUuid()).setBluffLockedForRound(true);
            int blufferSeat = resolveSeatIndexForPlayer(result.blufferUuid());
            if (blufferSeat >= 0) {
                magnifierManager.incrementCaughtBluffsForSeat(blufferSeat);
            }
            DurakPlayerSeatState inspector = DurakMoveValidator.findPlayer(matchPlayers, inspectorUuid);
            DurakPlayerSeatState bluffer = DurakMoveValidator.findPlayer(matchPlayers, result.blufferUuid());
            if (outcome.rolledBack()) {
                boutAttackerOrder.removeIf(uuid -> {
                    for (DurakTableSlot s : tableSlots) {
                        if (Objects.equals(s.getAttackerUuid(), uuid)) {
                            return false;
                        }
                    }
                    return true;
                });
                if (tableSlots.isEmpty() || DurakMoveValidator.countUndefended(tableSlots) == 0) {
                    phase = DurakGamePhase.ATTACKING;
                    passedPlayers.clear();
                } else if (phase != DurakGamePhase.TAKING_THROW_IN) {
                    phase = DurakGamePhase.DEFENDING;
                    passedPlayers.clear();
                }
            }
            setStatus("gui.overdeck.status.bluff_caught",
                    inspector != null ? inspector.getName() : "",
                    bluffer != null ? bluffer.getName() : "");
        }
        return result;
    }

    // ---- 3D Magnifier Dispenser & Inspection ----

    int resolveSeatIndex(int matchIdx) {
        if (matchIdx < 0 || matchIdx >= matchPlayers.size()) {
            return -1;
        }
        int chair = matchPlayers.get(matchIdx).getChairSlotIndex();
        return chair >= 0 ? chair : matchIdx;
    }

    int resolveSeatIndexForPlayer(UUID playerUuid) {
        int idx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        return resolveSeatIndex(idx);
    }

    public boolean isHoldingMagnifier(UUID playerUuid) {
        return magnifierManager.isHolding(playerUuid);
    }

    public boolean isBotBusyWithMagnifier(UUID botUuid) {
        return botMagnifierController.isBotBusy(botUuid);
    }

    void setBotAttentionFactorForTest(int seatIndex, double factor) {
        botMagnifierController.setAttentionFactorForTest(seatIndex, factor);
    }

    void setForcedFinalCheckActionForTest(DurakBotBluffEvaluator.EvaluationAction action) {
        botMagnifierController.setForcedFinalCheckActionForTest(action);
    }

    void setForcedFinalCheckCatchForTest(Boolean catchOutcome) {
        botMagnifierController.setForcedFinalCheckCatchForTest(catchOutcome);
    }

    boolean hasBotMagnifierTaskForSeat(int seatIndex) {
        return botMagnifierController.hasActiveTaskForSeat(seatIndex);
    }

    boolean hasBotLookAroundPending(int seatIndex) {
        return botMagnifierController.hasLookAroundPending(seatIndex);
    }

    public int getMagnifierMissesThisGame(UUID playerUuid) {
        int seatIdx = resolveSeatIndexForPlayer(playerUuid);
        int seatMisses = seatIdx >= 0 ? magnifierManager.getMissesForSeat(seatIdx) : 0;
        DurakPlayerSessionStats stats = session.getStats(playerUuid);
        int statMisses = stats != null ? stats.getMagnifierMissesThisGame() : 0;
        return Math.max(seatMisses, statMisses);
    }

    public int getMagnifierMissesForSeat(int seatIndex) {
        return magnifierManager.getMissesForSeat(seatIndex);
    }

    public void setMagnifierMissesForSeat(int seatIndex, int misses) {
        magnifierManager.setMissesForSeat(seatIndex, misses);
    }

    public Map<Integer, Integer> getMagnifierMissesBySeatView() {
        return magnifierManager.getMissesBySeatView();
    }

    public int getCaughtBluffsForSeat(int seatIndex) {
        return magnifierManager.getCaughtBluffsForSeat(seatIndex);
    }

    public void setCaughtBluffsForSeat(int seatIndex, int count) {
        magnifierManager.setCaughtBluffsForSeat(seatIndex, count);
    }

    public Map<Integer, Integer> getCaughtBluffsBySeatView() {
        return magnifierManager.getCaughtBluffsBySeatView();
    }

    public List<DurakWorldRenderState.MagnifierHolderVisual> getActiveMagnifierHolders() {
        Map<UUID, DurakMagnifierManager.HeldPosition> holders = magnifierManager.getActiveHoldersView();
        if (holders.isEmpty()) {
            return List.of();
        }
        List<DurakWorldRenderState.MagnifierHolderVisual> list = new ArrayList<>(holders.size());
        for (Map.Entry<UUID, DurakMagnifierManager.HeldPosition> entry : holders.entrySet()) {
            UUID id = entry.getKey();
            int matchIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, id);
            if (matchIdx < 0) {
                continue;
            }
            DurakPlayerSeatState ps = matchPlayers.get(matchIdx);
            if (!ps.isActive()) {
                continue;
            }
            DurakMagnifierManager.HeldPosition pos = entry.getValue();
            list.add(new DurakWorldRenderState.MagnifierHolderVisual(
                    id, ps.getName(), resolveSeatIndex(matchIdx), DurakBotRegistry.isBotUuid(id),
                    pos.tableX(), pos.tableZ()));
        }
        return list;
    }

    public boolean toggleMagnifier(UUID playerUuid, boolean pickup) {
        if (!pickup) {
            return magnifierManager.drop(playerUuid);
        }
        int seatIdx = resolveSeatIndexForPlayer(playerUuid);
        if (!magnifierManager.canUseMagnifier(bluffEnabled, phase, matchPlayers, playerUuid, seatIdx, session.getStats(playerUuid))) {
            return false;
        }
        return magnifierManager.pickup(playerUuid);
    }

    public boolean moveMagnifier(UUID playerUuid, float tableX, float tableZ) {
        int seatIdx = resolveSeatIndexForPlayer(playerUuid);
        if (!magnifierManager.canUseMagnifier(bluffEnabled, phase, matchPlayers, playerUuid, seatIdx, session.getStats(playerUuid))) {
            magnifierManager.drop(playerUuid);
            return false;
        }
        return magnifierManager.updatePosition(playerUuid, tableX, tableZ);
    }

    public MagnifierInspectResult inspectCardWithMagnifier(UUID inspectorUuid, int slotIndex, boolean isDefenseCard) {
        if (!bluffEnabled || !magnifierManager.isHolding(inspectorUuid)) {
            return MagnifierInspectResult.REJECTED;
        }
        int inspectorSeat = resolveSeatIndexForPlayer(inspectorUuid);
        DurakPlayerSessionStats existingStats = session.getStats(inspectorUuid);
        if (!magnifierManager.canUseMagnifier(bluffEnabled, phase, matchPlayers, inspectorUuid, inspectorSeat, existingStats)) {
            magnifierManager.drop(inspectorUuid);
            return MagnifierInspectResult.REJECTED;
        }
        if (!DurakBluffManager.canInspectCardWithMagnifier(
                phase, matchPlayers, defenderIndex, tableSlots, inspectorUuid, slotIndex, isDefenseCard)) {
            // Foreign pair or invalid card role: reject silently without spending a miss.
            return MagnifierInspectResult.REJECTED;
        }

        DurakBluffManager.InspectionOutcome outcome = bluffManager.inspectAuthorizedWithMagnifier(
                matchPlayers, defenderIndex, tableSlots, trumpSuit, inspectorUuid, slotIndex, isDefenseCard);
        if (outcome.result().caught()) {
            return handleMagnifierBluffCaught(inspectorUuid, slotIndex, isDefenseCard, outcome);
        }
        return handleMagnifierMiss(inspectorUuid, inspectorSeat, slotIndex, isDefenseCard);
    }

    private MagnifierInspectResult handleMagnifierBluffCaught(UUID inspectorUuid,
                                                              int slotIndex,
                                                              boolean isDefenseCard,
                                                              DurakBluffManager.InspectionOutcome outcome) {
        BluffCheckResult result = outcome.result();
        boolean wasFinalBluffCheck = (phase == DurakGamePhase.FINAL_BLUFF_CHECK);
        boolean wasDefenderTaking = pendingFinalBoutDefenderTook;
        if (wasFinalBluffCheck) {
            clearFinalBluffCheckState();
        }
        session.getOrCreateStats(result.blufferUuid()).setBluffLockedForRound(true);
        int blufferSeat = resolveSeatIndexForPlayer(result.blufferUuid());
        if (blufferSeat >= 0) {
            magnifierManager.incrementCaughtBluffsForSeat(blufferSeat);
        }
        if (outcome.rolledBack()) {
            restorePhaseAfterBluffRollback(wasFinalBluffCheck, wasDefenderTaking);
        }
        DurakPlayerSeatState inspector = DurakMoveValidator.findPlayer(matchPlayers, inspectorUuid);
        DurakPlayerSeatState bluffer = DurakMoveValidator.findPlayer(matchPlayers, result.blufferUuid());
        setStatus("gui.overdeck.status.bluff_caught",
                inspector != null ? inspector.getName() : "",
                bluffer != null ? bluffer.getName() : "");
        magnifierManager.enqueueEvent(new DurakEvent.BluffCaught(
                slotIndex, result.blufferUuid(), inspectorUuid, isDefenseCard));
        persistenceDirty = true;
        return new MagnifierInspectResult(
                MagnifierInspectOutcome.BLUFF_CAUGHT, slotIndex, isDefenseCard,
                result.blufferUuid(), getMagnifierMissesThisGame(inspectorUuid), false);
    }

    private void restorePhaseAfterBluffRollback(boolean wasFinalBluffCheck, boolean wasDefenderTaking) {
        boutAttackerOrder.removeIf(uuid -> {
            for (DurakTableSlot s : tableSlots) {
                if (Objects.equals(s.getAttackerUuid(), uuid)) {
                    return false;
                }
            }
            return true;
        });
        if (tableSlots.isEmpty() || DurakMoveValidator.countUndefended(tableSlots) == 0) {
            phase = DurakGamePhase.ATTACKING;
        } else if (wasFinalBluffCheck ? wasDefenderTaking : (phase == DurakGamePhase.TAKING_THROW_IN)) {
            phase = DurakGamePhase.TAKING_THROW_IN;
        } else {
            phase = DurakGamePhase.DEFENDING;
        }
        passedPlayers.clear();
    }

    private MagnifierInspectResult handleMagnifierMiss(UUID inspectorUuid,
                                                       int inspectorSeat,
                                                       int slotIndex,
                                                       boolean isDefenseCard) {
        int missesNow = inspectorSeat >= 0
                ? magnifierManager.incrementMissesForSeat(inspectorSeat)
                : session.getOrCreateStats(inspectorUuid).incrementMagnifierMissesThisGame();
        session.getOrCreateStats(inspectorUuid).setMagnifierMissesThisGame(missesNow);
        boolean locked = missesNow >= MAX_MAGNIFIER_MISSES_PER_GAME;
        if (locked) {
            magnifierManager.drop(inspectorUuid);
            if (phase == DurakGamePhase.FINAL_BLUFF_CHECK && areAllEligibleInspectorsDone()) {
                completeDeferredFinalBout();
            }
        }
        persistenceDirty = true;
        // Bot misses are strictly private (silent on server; indistinguishable from FAKE_HOVER to observers).
        if (!DurakBotRegistry.isBotUuid(inspectorUuid)) {
            magnifierManager.enqueueEvent(new DurakEvent.MagnifierMiss(
                    inspectorUuid, slotIndex, isDefenseCard, missesNow, MAX_MAGNIFIER_MISSES_PER_GAME, locked));
        }
        return new MagnifierInspectResult(
                MagnifierInspectOutcome.MISS, slotIndex, isDefenseCard, null, missesNow, locked);
    }

    public boolean playTransferCard(UUID playerUuid, Card card) {
        if (phase != DurakGamePhase.DEFENDING || card == null) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex) return false;
        DurakPlayerSeatState oldDefender = matchPlayers.get(playerIdx);
        if (!oldDefender.isActive() || !oldDefender.getHand().contains(card) || !canCardTransfer(playerIdx, card)) return false;

        int nextDefIdx = DurakMoveValidator.findNextActiveOpponentIndex(matchPlayers, defenderIndex, teamMode2v2);
        oldDefender.getHand().remove(card);
        cardsPlayedInRound++;
        DurakTableSlot slot = new DurakTableSlot(card, playerUuid, resolveSeatIndex(playerIdx), false, false);
        tableSlots.add(slot);
        bluffManager.recordPlay(slot, false, card);
        boutAttackerOrder.add(playerUuid);
        mainAttackerIndex = defenderIndex;
        defenderIndex = nextDefIdx;
        passedPlayers.clear();
        phase = DurakGamePhase.DEFENDING;
        setStatus("gui.overdeck.status.transferred", oldDefender.getName(), matchPlayers.get(defenderIndex).getName());
        return true;
    }

    public boolean declareTake(UUID playerUuid) {
        if (phase != DurakGamePhase.DEFENDING) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex || DurakMoveValidator.countUndefended(tableSlots) <= 0) return false;
        phase = DurakGamePhase.TAKING_THROW_IN;
        passedPlayers.clear();
        if (!checkAutoFinishBout()) {
            setStatus("gui.overdeck.status.taking_throw_in", matchPlayers.get(defenderIndex).getName(), "");
        }
        return true;
    }

    public boolean declareBitoOrPass(UUID playerUuid) {
        if ((phase != DurakGamePhase.ATTACKING && phase != DurakGamePhase.TAKING_THROW_IN) || tableSlots.isEmpty()) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || !DurakMoveValidator.isThrowInEligible(matchPlayers, defenderIndex, playerIdx, teamMode2v2)) return false;
        DurakPlayerSeatState player = matchPlayers.get(playerIdx);
        if (!player.isActive() || passedPlayers.contains(playerUuid)) return false;
        passedPlayers.add(playerUuid);
        if (!checkAutoFinishBout()) updateTurnStatus();
        return true;
    }

    public boolean drawCardFromDeck(UUID playerUuid) {
        if (phase != DurakGamePhase.DRAWING) return false;
        boolean drew = drawManager.drawOne(playerUuid, deck, matchPlayers, HAND_REFILL_TARGET);
        if (drew && deck.isEmpty()) bottomTrumpCard = null;
        if (drawManager.advanceQueue(deck, matchPlayers, HAND_REFILL_TARGET)) {
            finalizeBoutAfterDrawing();
        } else {
            updateDrawingStatus();
        }
        return drew;
    }

    public Rank getDefenderNextEpoletRank() {
        if (!epoletsEnabled || !deck.isEmpty() || defenderIndex < 0 || defenderIndex >= matchPlayers.size()) {
            return null;
        }
        DurakPlayerSeatState defender = matchPlayers.get(defenderIndex);
        DurakPlayerSessionStats stats = session.getStats(defender.getUuid());
        int level = stats != null ? stats.getEpoletLevel() : 0;
        return DurakEpoletRank.fromLevel(level).getNextTargetRank();
    }

    public boolean canCardAttack(int playerIdx, Card card) {
        return DurakMoveValidator.canCardAttack(
                phase, matchPlayers, mainAttackerIndex, defenderIndex,
                tableSlots, passedPlayers, getMaxBoutCards(), playerIdx, card, getDefenderNextEpoletRank(), teamMode2v2);
    }

    public boolean canCardTransfer(int playerIdx, Card card) {
        return DurakMoveValidator.canCardTransfer(
                mode, phase, matchPlayers, defenderIndex, tableSlots, getMaxBoutCards(), playerIdx, card, teamMode2v2);
    }

    // ---- Bout Resolution & Match End ----

    private boolean checkAutoFinishBout() {
        boolean wouldBitoEnd = wouldFinishBoutEndGame(false);
        boolean wouldTakeEnd = wouldFinishBoutEndGame(true);
        DurakBoutResolver.AutoFinishOutcome outcome = boutResolver.checkAutoFinish(
                phase, matchPlayers, mainAttackerIndex, defenderIndex, tableSlots, passedPlayers,
                getMaxBoutCards(), getDefenderNextEpoletRank(), wouldBitoEnd, wouldTakeEnd, teamMode2v2);
        if (outcome == DurakBoutResolver.AutoFinishOutcome.BITO) {
            finishBout(false);
            return true;
        }
        if (outcome == DurakBoutResolver.AutoFinishOutcome.DEFENDER_TOOK) {
            finishBout(true);
            return true;
        }
        return false;
    }

    private boolean wouldFinishBoutEndGame(boolean defenderTook) {
        if (!deck.isEmpty()) {
            return false;
        }
        if (teamMode2v2) {
            boolean team0Remains = false;
            boolean team1Remains = false;
            for (int i = 0; i < matchPlayers.size(); i++) {
                DurakPlayerSeatState ps = matchPlayers.get(i);
                if (!ps.isActive()) {
                    continue;
                }
                boolean willHaveCards = !ps.getHand().isEmpty()
                        || (defenderTook && i == defenderIndex && !tableSlots.isEmpty());
                if (willHaveCards) {
                    if (ps.getTeamIndex() == 0) team0Remains = true;
                    else if (ps.getTeamIndex() == 1) team1Remains = true;
                }
            }
            return !(team0Remains && team1Remains);
        }
        int remainingActive = 0;
        for (int i = 0; i < matchPlayers.size(); i++) {
            DurakPlayerSeatState ps = matchPlayers.get(i);
            if (!ps.isActive()) {
                continue;
            }
            boolean willHaveCards = !ps.getHand().isEmpty()
                    || (defenderTook && i == defenderIndex && !tableSlots.isEmpty());
            if (willHaveCards) {
                remainingActive++;
            }
        }
        return remainingActive <= 1;
    }

    private boolean isEligibleFinalBluffInspector(UUID playerUuid) {
        if (!bluffEnabled || playerUuid == null || tableSlots.isEmpty()) {
            return false;
        }
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1) {
            return false;
        }
        DurakPlayerSeatState ps = matchPlayers.get(playerIdx);
        if (!ps.isActive()) {
            return false;
        }
        if (getMagnifierMissesThisGame(playerUuid) >= MAX_MAGNIFIER_MISSES_PER_GAME) {
            return false;
        }
        if (playerIdx == defenderIndex) {
            for (DurakTableSlot slot : tableSlots) {
                if (!slot.isDefended() && !Objects.equals(slot.getAttackerUuid(), playerUuid)) {
                    return true;
                }
            }
            return false;
        }
        int playerSeat = resolveSeatIndex(playerIdx);
        for (DurakTableSlot slot : tableSlots) {
            if (slot.isDefended()) {
                boolean owns = playerUuid.equals(slot.getAttackerUuid())
                        || (slot.getAttackerSeatIndex() >= 0 && slot.getAttackerSeatIndex() == playerSeat);
                if (owns) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasAnyEligibleFinalBluffInspector() {
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (ps.isActive() && isEligibleFinalBluffInspector(ps.getUuid())) {
                return true;
            }
        }
        return false;
    }

    private boolean areAllEligibleInspectorsDone() {
        for (DurakPlayerSeatState ps : matchPlayers) {
            UUID id = ps.getUuid();
            if (ps.isActive() && isEligibleFinalBluffInspector(id) && !finalBluffCheckAccepted.contains(id)) {
                return false;
            }
        }
        return true;
    }

    private void enterFinalBluffCheck(boolean defenderTook) {
        phase = DurakGamePhase.FINAL_BLUFF_CHECK;
        pendingFinalBoutDefenderTook = defenderTook;
        finalBluffCheckBaseTicksRemaining = FINAL_BLUFF_CHECK_BASE_TICKS;
        finalBluffCheckHardCapTicksRemaining = FINAL_BLUFF_CHECK_HARD_CAP_TICKS;
        finalBluffCheckLastPaused = false;
        finalBluffCheckAccepted.clear();
        botMagnifierController.onEnterFinalBluffCheck(magnifierManager);
        setStatus("gui.overdeck.status.final_bluff_check", "", "");
        persistenceDirty = true;
    }

    private void completeDeferredFinalBout() {
        boolean defenderTook = pendingFinalBoutDefenderTook;
        clearFinalBluffCheckState();
        executeFinishBout(defenderTook);
        persistenceDirty = true;
    }

    private void finishBout(boolean defenderTook) {
        if (bluffEnabled && deck.isEmpty() && wouldFinishBoutEndGame(defenderTook) && hasAnyEligibleFinalBluffInspector()) {
            enterFinalBluffCheck(defenderTook);
            return;
        }
        executeFinishBout(defenderTook);
    }

    private void executeFinishBout(boolean defenderTook) {
        discardCount += boutResolver.applyBoutFinish(defenderTook, matchPlayers.get(defenderIndex), tableSlots);
        bluffManager.clearPlayHistory();
        magnifierManager.clearHolders();
        botMagnifierController.resetForNewBout();
        firstBitoHappened = true;
        passedPlayers.clear();
        drawManager.setPendingBoutDefenderTook(defenderTook);
        if (deck.isEmpty()) {
            bottomTrumpCard = null;
            finalizeBoutAfterDrawing();
            return;
        }
        if (drawManager.buildQueue(matchPlayers, mainAttackerIndex, defenderIndex, boutAttackerOrder, HAND_REFILL_TARGET)) {
            phase = DurakGamePhase.DRAWING;
            updateDrawingStatus();
        } else {
            finalizeBoutAfterDrawing();
        }
    }

    private void finalizeBoutAfterDrawing() {
        drawManager.clear();
        if (deck.isEmpty()) {
            bottomTrumpCard = null;
            for (DurakPlayerSeatState ps : matchPlayers) {
                if (ps.isActive() && ps.getHand().isEmpty()) ps.setFinished(true);
            }
        }
        if (checkGameOver()) return;

        roundTurnIndex++;
        DurakPlayerSeatState prevDefender = (defenderIndex >= 0 && defenderIndex < matchPlayers.size())
                ? matchPlayers.get(defenderIndex) : null;
        if (!drawManager.isPendingBoutDefenderTook() && prevDefender != null && prevDefender.isActive()) {
            mainAttackerIndex = defenderIndex;
        } else {
            mainAttackerIndex = DurakMoveValidator.findNextActiveIndex(matchPlayers, defenderIndex);
        }
        defenderIndex = DurakMoveValidator.findNextActiveOpponentIndex(matchPlayers, mainAttackerIndex, teamMode2v2);
        boutAttackerOrder.clear();
        passedPlayers.clear();
        phase = DurakGamePhase.ATTACKING;
        updateTurnStatus();
    }

    private void assignAndOrderTeamsFor2v2() {
        // Assign team 0 / 1 to each player using lobby team assignments (or fallback i % 2)
        int t0Count = 0;
        int t1Count = 0;
        for (int i = 0; i < matchPlayers.size(); i++) {
            DurakPlayerSeatState ps = matchPlayers.get(i);
            Integer assigned = lobbyAssignedTeams.get(ps.getUuid());
            int team = (assigned != null && (assigned == 0 || assigned == 1)) ? assigned : (i % 2);
            ps.setTeamIndex(team);
            if (team == 0) t0Count++;
            else t1Count++;
        }
        // Guarantee strict 2v2 balance if unit tests didn't set lobbyAssignedTeams
        if (t0Count != 2 || t1Count != 2) {
            for (int i = 0; i < matchPlayers.size(); i++) {
                matchPlayers.get(i).setTeamIndex(i % 2);
            }
        }
        // Preserve physical clockwise order if teams already alternate (0,1,0,1) or (1,0,1,0);
        // otherwise interleave so teammates strictly sit opposite each other (indices 0&2 vs 1&3).
        if (matchPlayers.size() == TEAM_2V2_PLAYERS) {
            int t0 = matchPlayers.get(0).getTeamIndex();
            int t1 = matchPlayers.get(1).getTeamIndex();
            int t2 = matchPlayers.get(2).getTeamIndex();
            int t3 = matchPlayers.get(3).getTeamIndex();
            boolean alreadyAlternating = (t0 != t1) && (t0 == t2) && (t1 == t3);
            if (!alreadyAlternating) {
                List<DurakPlayerSeatState> team0 = new ArrayList<>(2);
                List<DurakPlayerSeatState> team1 = new ArrayList<>(2);
                for (DurakPlayerSeatState ps : matchPlayers) {
                    if (ps.getTeamIndex() == 0) team0.add(ps);
                    else team1.add(ps);
                }
                matchPlayers.clear();
                matchPlayers.add(team0.get(0));
                matchPlayers.add(team1.get(0));
                matchPlayers.add(team0.get(1));
                matchPlayers.add(team1.get(1));
            }
        }
    }

    private boolean checkGameOver() {
        List<DurakPlayerSeatState> active = new ArrayList<>();
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (ps.isActive()) active.add(ps);
        }

        if (teamMode2v2) {
            boolean team0Active = false;
            boolean team1Active = false;
            for (DurakPlayerSeatState ps : active) {
                if (ps.getTeamIndex() == 0) team0Active = true;
                else if (ps.getTeamIndex() == 1) team1Active = true;
            }
            if (team0Active && team1Active) {
                return false;
            }
            phase = DurakGamePhase.FINISHED;
            botMagnifierController.cancelAll(magnifierManager);
            magnifierManager.clearHolders();
            boutResolver.restoreFinalBoutCards(tableSlots);
            boutAttackerOrder.clear();
            passedPlayers.clear();
            drawManager.clear();

            if (!team0Active && !team1Active) {
                draw = true;
                loserUuid = null;
                winningTeamIndex = -1;
                losingTeamIndex = -1;
                session.recordDraw(matchPlayers);
                setStatus("gui.overdeck.status.draw", "", "");
            } else {
                losingTeamIndex = team0Active ? 0 : 1;
                winningTeamIndex = 1 - losingTeamIndex;
                draw = false;
                UUID lastDefId = boutResolver.getLastResolvedBoutDefenderUuid();
                DurakPlayerSeatState primaryLoser = null;
                for (DurakPlayerSeatState ps : active) {
                    if (ps.getTeamIndex() == losingTeamIndex && ps.getUuid().equals(lastDefId)) {
                        primaryLoser = ps;
                        break;
                    }
                }
                if (primaryLoser == null) {
                    primaryLoser = active.get(0);
                }
                loserUuid = primaryLoser.getUuid();
                boolean loserWasDefender = primaryLoser.getUuid().equals(lastDefId);
                session.recordTeamMatchLoss(matchPlayers, losingTeamIndex, primaryLoser, deck.isEmpty(),
                        loserWasDefender, boutResolver.getLastResolvedBoutSlots(), epoletsEnabled);
                String winTeamLabel = winningTeamIndex == 0
                        ? (team0Name != null && !team0Name.isBlank() ? team0Name : "1")
                        : (team1Name != null && !team1Name.isBlank() ? team1Name : "2");
                setStatus("gui.overdeck.status.team_winner", winTeamLabel, "");
            }
            persistenceDirty = true;
            return true;
        }

        if (active.size() > 1) return false;

        phase = DurakGamePhase.FINISHED;
        botMagnifierController.cancelAll(magnifierManager);
        magnifierManager.clearHolders();
        boutResolver.restoreFinalBoutCards(tableSlots);
        boutAttackerOrder.clear();
        passedPlayers.clear();
        drawManager.clear();

        if (active.isEmpty()) {
            draw = true;
            loserUuid = null;
            session.recordDraw(matchPlayers);
            setStatus("gui.overdeck.status.draw", "", "");
        } else {
            DurakPlayerSeatState loser = active.get(0);
            draw = false;
            loserUuid = loser.getUuid();
            boolean loserWasDefender = loser.getUuid().equals(boutResolver.getLastResolvedBoutDefenderUuid());
            session.recordMatchLoss(matchPlayers, loser, deck.isEmpty(),
                    loserWasDefender, boutResolver.getLastResolvedBoutSlots(), epoletsEnabled);
            if (session.isLastMatchEpoletsAwarded()) {
                setStatus("gui.overdeck.status.loser_epolets",
                        loser.getName(), DurakEpoletRank.fromLevel(session.getLastMatchEpoletsLevel()).getDisplayName());
            } else {
                setStatus("gui.overdeck.status.loser", loser.getName(), "");
            }
        }
        persistenceDirty = true;
        return true;
    }

    // ---- Mid-Match Leave Handling (Pause + Bot Substitution Voting) ----

    private void handlePlayerLeftMidMatch(UUID leftUuid) {
        magnifierManager.drop(leftUuid);
        DurakPauseController.LeaveOutcome outcome = pauseController.onPlayerLeft(leftUuid, matchPlayers, phase);
        if (outcome == DurakPauseController.LeaveOutcome.IGNORED) return;
        if (outcome == DurakPauseController.LeaveOutcome.ALL_HUMANS_LEFT) {
            endPausedAsDraw();
            return;
        }
        phase = DurakGamePhase.PAUSED;
        botMagnifierController.cancelAll(magnifierManager);
        magnifierManager.clearHolders();
        DurakPlayerSeatState leaver = DurakMoveValidator.findPlayer(matchPlayers, leftUuid);
        setStatus("gui.overdeck.status.paused_player_left", leaver != null ? leaver.getName() : "", "");
    }

    public boolean voteReplaceWithBot(UUID voterUuid) {
        if (phase != DurakGamePhase.PAUSED || !pauseController.hasPausedLeavers()) return false;
        int voterIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, voterUuid);
        if (!pauseController.canVoteReplace(phase, voterUuid, matchPlayers, voterIdx)) return false;
        if (pauseController.recordVoteAndCheckReady(voterUuid, matchPlayers)) {
            DurakPauseController.SubstitutionResult res = pauseController.substituteLeaversWithBots(
                    matchPlayers, tableSlots, boutAttackerOrder, passedPlayers, drawManager, session.getLastLoserUuid());
            session.setLastLoserUuid(res.updatedLastLoserUuid());
            for (DurakPauseController.SeatSubstitution sub : res.substitutions()) {
                magnifierManager.drop(sub.oldUuid());
                if (finalBluffCheckAccepted.remove(sub.oldUuid())) {
                    finalBluffCheckAccepted.add(sub.newBotUuid());
                }
                int inheritedMisses = magnifierManager.getMissesForSeat(sub.seatIndex());
                DurakPlayerSessionStats oldStats = session.getStats(sub.oldUuid());
                if (oldStats != null) {
                    inheritedMisses = Math.max(inheritedMisses, oldStats.getMagnifierMissesThisGame());
                }
                magnifierManager.setMissesForSeat(sub.seatIndex(), inheritedMisses);
                session.getOrCreateStats(sub.newBotUuid()).setMagnifierMissesThisGame(inheritedMisses);
                botMagnifierController.onPlayerReplacedByBot(sub.seatIndex(), random);
            }
            phase = res.resumedPhase();
            if (phase == DurakGamePhase.DRAWING) {
                if (drawManager.advanceQueue(deck, matchPlayers, HAND_REFILL_TARGET)) {
                    finalizeBoutAfterDrawing();
                } else {
                    updateDrawingStatus();
                }
            } else {
                updateTurnStatus();
            }
            persistenceDirty = true;
        }
        return true;
    }

    /**
     * Replaces an active bot at {@code seatIndex} with a human player mid-match.
     * Immediately interrupts any active bot magnifier cycle, drops the bot's magnifier,
     * and transfers remaining magnifier attempts, caught-bluff reputation, and table pair ownership.
     */
    @Override
    public boolean replaceBotWithPlayer(int seatIndex, UUID playerUuid, String playerName) {
        if (!phase.isInMatch() || phase == DurakGamePhase.FINISHED || playerUuid == null || DurakBotRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        if (DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid) != -1) {
            return false;
        }
        int matchIdx = -1;
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (resolveSeatIndex(i) == seatIndex && DurakBotRegistry.isBotUuid(matchPlayers.get(i).getUuid())) {
                matchIdx = i;
                break;
            }
        }
        if (matchIdx == -1) {
            return false;
        }
        DurakPlayerSeatState oldBot = matchPlayers.get(matchIdx);
        UUID botUuid = oldBot.getUuid();

        botMagnifierController.onBotReplacedByPlayer(seatIndex, botUuid, magnifierManager);

        DurakPlayerSeatState humanSeat = new DurakPlayerSeatState(
                playerUuid, playerName != null ? playerName : "", oldBot.getChairSlotIndex());
        humanSeat.getHand().addAll(oldBot.getHand());
        humanSeat.setFinished(oldBot.isFinished());
        humanSeat.setLeftTable(false);
        humanSeat.setTeamIndex(oldBot.getTeamIndex());
        matchPlayers.set(matchIdx, humanSeat);

        for (DurakTableSlot slot : tableSlots) {
            slot.remapAttackerUuid(botUuid, playerUuid);
        }
        if (boutAttackerOrder.contains(botUuid)) {
            List<UUID> remapped = new ArrayList<>();
            for (UUID u : boutAttackerOrder) {
                remapped.add(u.equals(botUuid) ? playerUuid : u);
            }
            boutAttackerOrder.clear();
            boutAttackerOrder.addAll(remapped);
        }
        if (passedPlayers.remove(botUuid)) {
            passedPlayers.add(playerUuid);
        }
        if (finalBluffCheckAccepted.remove(botUuid)) {
            finalBluffCheckAccepted.add(playerUuid);
        }
        drawManager.remapUuid(botUuid, playerUuid);
        if (Objects.equals(session.getLastLoserUuid(), botUuid)) {
            session.setLastLoserUuid(playerUuid);
        }
        if (Objects.equals(firstTurnProofPlayerUuid, botUuid)) {
            firstTurnProofPlayerUuid = playerUuid;
        }

        int inheritedMisses = magnifierManager.getMissesForSeat(seatIndex);
        DurakPlayerSessionStats botStats = session.getStats(botUuid);
        if (botStats != null) {
            inheritedMisses = Math.max(inheritedMisses, botStats.getMagnifierMissesThisGame());
        }
        magnifierManager.setMissesForSeat(seatIndex, inheritedMisses);
        session.getOrCreateStats(playerUuid).setMagnifierMissesThisGame(inheritedMisses);
        if (phase != DurakGamePhase.PAUSED) {
            updateTurnStatus();
        }
        persistenceDirty = true;
        return true;
    }

    @Override
    public boolean relocatePlayerSeat(UUID playerUuid, int newChairSlotIndex) {
        if (playerUuid == null || newChairSlotIndex < 0 || isBotUuid(playerUuid) || !phase.isInMatch()) {
            return false;
        }
        DurakPlayerSeatState target = DurakMoveValidator.findPlayer(matchPlayers, playerUuid);
        if (target == null) {
            return false;
        }
        int oldSlot = target.getChairSlotIndex();
        if (oldSlot == newChairSlotIndex) {
            return true;
        }
        for (DurakPlayerSeatState ps : matchPlayers) {
            if (!ps.getUuid().equals(playerUuid) && ps.getChairSlotIndex() == newChairSlotIndex) {
                return false;
            }
        }
        target.setChairSlotIndex(newChairSlotIndex);
        magnifierManager.relocateSeat(oldSlot, newChairSlotIndex);
        for (DurakTableSlot slot : tableSlots) {
            if (playerUuid.equals(slot.getAttackerUuid())) {
                slot.setAttackerSeatIndex(newChairSlotIndex);
            }
        }
        persistenceDirty = true;
        return true;
    }

    public boolean abortPausedMatch(UUID actorUuid) {
        if (phase != DurakGamePhase.PAUSED) return false;
        if (!seating.canControlTable(actorUuid, matchPlayers)) return false;
        pauseController.resetMatchPauseState();
        boutAttackerOrder.clear();
        passedPlayers.clear();
        endPausedAsDraw();
        return true;
    }

    private void endPausedAsDraw() {
        phase = DurakGamePhase.FINISHED;
        botMagnifierController.cancelAll(magnifierManager);
        magnifierManager.clearHolders();
        draw = true;
        loserUuid = null;
        session.setLastLoserUuid(null);
        tableSlots.clear();
        drawManager.clear();
        setStatus("gui.overdeck.status.draw", "", "");
    }

    // ---- Snapshot & Status ----

    public DurakClientSnapshot buildSnapshotFor(UUID viewerUuid) {
        return DurakSnapshotBuilder.build(
                viewerUuid, phase, mode, getHostUuid(),
                seating.getHumanSeated(), seating.getCurrentlySeated(), seating.getBotCount(),
                matchPlayers, trumpSuit, bottomTrumpCard, deck.size(), discardCount,
                firstBitoHappened, getMaxBoutCards(), tableSlots,
                mainAttackerIndex, defenderIndex, passedPlayers,
                getCurrentDrawerUuid(), getMainAttackerUuid(), getDefenderUuid(),
                loserUuid, draw, session.getRoundsPlayed(), session.getStatsMap(),
                pauseController, bluffManager, magnifierManager,
                session.isLastMatchEpoletsAwarded(), session.getLastMatchEpoletsLevel(),
                bluffEnabled, epoletsEnabled, selectedCatalogIndex,
                statusKey, statusArg1, statusArg2,
                autoContinueTicks,
                isFinalBluffCheckActive(),
                getFinalBluffCheckRemainingTicks(),
                isFinalBluffCheckPaused(),
                canAcceptFinalBluffCheck(viewerUuid),
                hasAcceptedFinalBluffCheck(viewerUuid),
                teamMode2v2,
                winningTeamIndex,
                team0Name,
                team1Name);
    }

    private void updateDrawingStatus() {
        applyStatus(DurakBoutResolver.drawingStatus(matchPlayers, getCurrentDrawerUuid(), deck.size(), HAND_REFILL_TARGET));
    }

    private void updateTurnStatus() {
        if (!phase.isInMatch()) return;
        if (phase == DurakGamePhase.DRAWING) {
            updateDrawingStatus();
            return;
        }
        applyStatus(DurakBoutResolver.turnStatus(phase, matchPlayers, mainAttackerIndex, defenderIndex, tableSlots));
    }

    private void applyStatus(DurakBoutResolver.StatusLine line) {
        if (line != null) setStatus(line.key(), line.arg1(), line.arg2());
    }

    List<Card> getDeckFieldForTest() {
        return deck;
    }

    @Override
    public int getSeatIndexForPlayer(UUID playerUuid) {
        DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, playerUuid);
        return ps != null ? ps.getChairSlotIndex() : -1;
    }

    @Override
    public int getHandSizeForPlayer(UUID playerUuid) {
        DurakPlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, playerUuid);
        return ps != null ? ps.getHand().size() : 0;
    }

    @Override
    public boolean consumeDeckShuffleTrigger() {
        boolean pending = deckShufflePending;
        deckShufflePending = false;
        return pending;
    }

    private void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key;
        this.statusArg1 = arg1 == null ? "" : arg1;
        this.statusArg2 = arg2 == null ? "" : arg2;
    }
}
