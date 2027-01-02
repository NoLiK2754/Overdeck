package com.overdeck.games.kozel.engine;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEngine;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.lobby.SeatRing;
import com.overdeck.core.lobby.SmartSeatPlanner;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamRuleProfile;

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
 * Pure Java, server-authoritative game engine for 24-card Russian "Kozel" (without 7, 8, 9).
 * Strictly 4 seats (2v2, partners sitting opposite each other: seats 0+2 vs 1+3).
 * Empty seats are automatically filled by bots when at least 1 human is seated.
 */
public final class KozelGameEngine implements TableGameEngine {
    public static final int PLAYER_COUNT = KozelRules.PLAYER_COUNT;
    public static final int TEAM_COLOR_COUNT = 8;
    public static final int MAX_TEAM_NAME_LENGTH = 18;
    public static final int DEAL_DURATION_TICKS = 14;
    public static final int TRICK_PAUSE_TICKS = 55;
    public static final int ROUND_SUMMARY_TICKS = 80;
    public static final int BOT_ACTION_DELAY_TICKS = 20;
    public static final int MAX_REDEAL_ATTEMPTS = 50;
    public static final int DEFAULT_CATALOG_INDEX = 4;

    private final Random random;
    private final List<SeatPlayerInfo> humanSeated = new ArrayList<>();
    private final List<SeatPlayerInfo> currentlySeated = new ArrayList<>();
    private int botCount = 0;

    private KozelPhase phase = KozelPhase.LOBBY;
    private KozelPhase phaseBeforePause = KozelPhase.LOBBY;
    private KozelScoreLimit scoreLimit = KozelScoreLimit.LIMIT_12;
    private int lobbyTeamPairing = 0; // 0: (0+2 vs 1+3), 1: (0+1 vs 2+3), 2: (0+3 vs 1+2)
    private String team0Name = "";
    private String team1Name = "";
    private int team0ColorIndex = 0;
    private int team1ColorIndex = 1;
    private final Map<UUID, Integer> lobbyAssignedTeams = new HashMap<>();
    private int selectedCatalogIndex = DEFAULT_CATALOG_INDEX;

    private final List<KozelPlayerSeatState> matchPlayers = new ArrayList<>();
    private final Map<UUID, KozelPlayerSessionStats> sessionStats = new HashMap<>();
    private final List<KozelTrickCard> currentTrick = new ArrayList<>();
    private final List<KozelTrickCard> lastCompletedTrick = new ArrayList<>();
    private final List<List<KozelTrickCard>> completedTricksThisRound = new ArrayList<>();
    private UUID lastTrickWinnerUuid = null;
    private int lastTrickPoints = 0;
    private final List<KozelRoundRecord> roundHistory = new ArrayList<>();

    private int roundNumber = 0;
    private int matchesPlayed = 0;
    private int roundLeadSeatIndex = 0;
    private int activePlayerIndex = -1;
    private int pendingTrickWinnerSeat = -1;
    private UUID trickWinnerUuid = null;
    private boolean sixClubsPlayedThisRound = false;
    private long botMemoryRoundSeed = 0L;

    private int team0Penalty = 0;
    private int team1Penalty = 0;
    private int eggsPenalty = 0;
    private boolean eggsOccurredInMatch = false;
    private int lastRoundWinningTeam = -1;
    private int lastRoundPenaltyApplied = 0;
    private boolean lastRoundDraw = false;
    private int winningTeamIndex = -1;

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

    public KozelGameEngine() {
        this(new SecureRandom());
    }

    public KozelGameEngine(Random random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    // ---- Accessors (for codecs & tests) ----

    public KozelPhase getPhase() { return phase; }
    public void setPhase(KozelPhase phase) { if (phase != null) this.phase = phase; }
    public KozelPhase getPhaseBeforePause() { return phaseBeforePause; }
    public void setPhaseBeforePause(KozelPhase p) { if (p != null) this.phaseBeforePause = p; }
    public KozelScoreLimit getScoreLimit() { return scoreLimit; }
    public void setScoreLimit(KozelScoreLimit limit) { if (limit != null) this.scoreLimit = limit; }
    public int getLobbyTeamPairing() { return lobbyTeamPairing; }
    public void setLobbyTeamPairing(int pairing) { this.lobbyTeamPairing = Math.floorMod(pairing, 3); }
    public String getTeam0Name() { return team0Name; }
    public String getTeam1Name() { return team1Name; }
    public int getTeam0ColorIndex() { return team0ColorIndex; }
    public int getTeam1ColorIndex() { return team1ColorIndex; }

    public int teamIndexForSeat(int seatIndex) {
        int s = Math.floorMod(seatIndex, PLAYER_COUNT);
        if (!lobbyAssignedTeams.isEmpty() && s < currentlySeated.size()) {
            Integer assigned = lobbyAssignedTeams.get(currentlySeated.get(s).uuid());
            if (assigned != null && (assigned == 0 || assigned == 1)) {
                return assigned;
            }
        }
        return switch (lobbyTeamPairing) {
            case 1 -> (s == 0 || s == 1) ? 0 : 1;
            case 2 -> (s == 0 || s == 3) ? 0 : 1;
            default -> (s == 0 || s == 2) ? 0 : 1;
        };
    }

    @Override
    public TeamRuleProfile getTeamRuleProfile() {
        return TeamRuleProfile.TWO_VS_TWO;
    }

    @Override
    public void applyLobbyTeams(TableTeamSnapshot teamSnapshot) {
        if (teamSnapshot == null || !teamSnapshot.isEnabled()) {
            return;
        }
        this.team0Name = teamSnapshot.teamDef(0).customName();
        this.team1Name = teamSnapshot.teamDef(1).customName();
        this.team0ColorIndex = teamSnapshot.teamDef(0).colorIndex();
        this.team1ColorIndex = teamSnapshot.teamDef(1).colorIndex();
        this.lobbyAssignedTeams.clear();
        this.lobbyAssignedTeams.putAll(teamSnapshot.teamByPlayer());
        if (phase == KozelPhase.LOBBY) {
            rebuildEffectiveSeated();
        }
    }

    @Override
    public List<SeatPlayerInfo> getLobbyParticipants() {
        return getCurrentlySeatedView();
    }
    public int getSelectedCatalogIndex() { return selectedCatalogIndex; }
    public void setSelectedCatalogIndex(int idx) { this.selectedCatalogIndex = Math.max(0, idx); }
    public int getRoundNumber() { return roundNumber; }
    public void setRoundNumber(int roundNumber) { this.roundNumber = Math.max(0, roundNumber); }
    public int getMatchesPlayed() { return matchesPlayed; }
    public void setMatchesPlayed(int matchesPlayed) { this.matchesPlayed = Math.max(0, matchesPlayed); }
    public int getRoundLeadSeatIndex() { return roundLeadSeatIndex; }
    public void setRoundLeadSeatIndex(int idx) { this.roundLeadSeatIndex = Math.floorMod(idx, PLAYER_COUNT); }
    public int getActivePlayerIndex() { return activePlayerIndex; }
    public void setActivePlayerIndex(int idx) { this.activePlayerIndex = idx; }
    public int getPendingTrickWinnerSeat() { return pendingTrickWinnerSeat; }
    public void setPendingTrickWinnerSeat(int seat) { this.pendingTrickWinnerSeat = seat; }
    public UUID getTrickWinnerUuid() { return trickWinnerUuid; }
    public void setTrickWinnerUuid(UUID uuid) { this.trickWinnerUuid = uuid; }
    public int getTeam0Penalty() { return team0Penalty; }
    public void setTeam0Penalty(int v) { this.team0Penalty = Math.max(0, v); }
    public int getTeam1Penalty() { return team1Penalty; }
    public void setTeam1Penalty(int v) { this.team1Penalty = Math.max(0, v); }
    public int getEggsPenalty() { return eggsPenalty; }
    public void setEggsPenalty(int v) { this.eggsPenalty = Math.max(0, v); }
    public int getLastRoundWinningTeam() { return lastRoundWinningTeam; }
    public void setLastRoundWinningTeam(int v) { this.lastRoundWinningTeam = v; }
    public int getLastRoundPenaltyApplied() { return lastRoundPenaltyApplied; }
    public void setLastRoundPenaltyApplied(int v) { this.lastRoundPenaltyApplied = Math.max(0, v); }
    public boolean isLastRoundDraw() { return lastRoundDraw; }
    public void setLastRoundDraw(boolean v) { this.lastRoundDraw = v; }
    public int getWinningTeamIndex() { return winningTeamIndex; }
    public void setWinningTeamIndex(int v) { this.winningTeamIndex = v; }
    public int getPhaseTimerTicks() { return phaseTimerTicks; }
    public void setPhaseTimerTicks(int ticks) { this.phaseTimerTicks = Math.max(0, ticks); }
    public String getStatusKey() { return statusKey; }
    public String getStatusArg1() { return statusArg1; }
    public String getStatusArg2() { return statusArg2; }
    public void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key != null ? key : "";
        this.statusArg1 = arg1 != null ? arg1 : "";
        this.statusArg2 = arg2 != null ? arg2 : "";
    }

    public List<KozelPlayerSeatState> getMatchPlayersView() { return Collections.unmodifiableList(matchPlayers); }
    public List<KozelPlayerSeatState> getMutableMatchPlayers() { return matchPlayers; }
    public List<KozelTrickCard> getCurrentTrickView() { return Collections.unmodifiableList(currentTrick); }
    public List<KozelTrickCard> getMutableCurrentTrick() { return currentTrick; }
    public List<KozelTrickCard> getLastCompletedTrickView() { return Collections.unmodifiableList(lastCompletedTrick); }
    public UUID getLastTrickWinnerUuid() { return lastTrickWinnerUuid; }
    public int getLastTrickPoints() { return lastTrickPoints; }
    public List<KozelRoundRecord> getRoundHistoryView() { return Collections.unmodifiableList(roundHistory); }
    public List<SeatPlayerInfo> getCurrentlySeatedView() { return Collections.unmodifiableList(currentlySeated); }
    public Map<UUID, KozelPlayerSessionStats> getSessionStatsView() { return Collections.unmodifiableMap(sessionStats); }
    public void putSessionStats(UUID uuid, KozelPlayerSessionStats stats) {
        if (uuid != null && stats != null) sessionStats.put(uuid, stats);
    }

    public UUID getActivePlayerUuid() {
        return (activePlayerIndex >= 0 && activePlayerIndex < matchPlayers.size())
                ? matchPlayers.get(activePlayerIndex).getUuid()
                : null;
    }

    @Override
    public int getMinPlayers() { return 1; }

    @Override
    public int getMaxPlayers() { return PLAYER_COUNT; }

    @Override
    public boolean isInMatch() { return phase.isInMatch(); }

    @Override
    public boolean isFinished() { return phase == KozelPhase.MATCH_END; }

    @Override
    public BettingRuleProfile getBettingProfile(TableBettingConfig config) {
        return BettingRuleProfile.teamSplit5050(4);
    }

    @Override
    public int getLiveBettingMultiplier() {
        return eggsOccurredInMatch ? 2 : 1;
    }

    @Override
    public String getLiveBettingMultiplierReasonKey() {
        return eggsOccurredInMatch ? "gui.overdeck.bet.mult.eggs" : "";
    }

    @Override
    public boolean isStartMatchAction(TableGameAction action) {
        return action instanceof KozelAction ka && ka.type() == KozelAction.ActionType.START_GAME;
    }

    @Override
    public List<UUID> getBettingParticipantUuids() {
        if (phase == KozelPhase.LOBBY) {
            return currentlySeated.stream().map(SeatPlayerInfo::uuid).toList();
        }
        return matchPlayers.stream().map(KozelPlayerSeatState::getUuid).toList();
    }

    @Override
    public Optional<TableMatchOutcome> getMatchOutcome() {
        if (phase != KozelPhase.MATCH_END || winningTeamIndex < 0) {
            return Optional.empty();
        }
        List<UUID> winners = new ArrayList<>();
        List<UUID> losers = new ArrayList<>();
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (ps.getTeamIndex() == winningTeamIndex) {
                winners.add(ps.getUuid());
            } else {
                losers.add(ps.getUuid());
            }
        }
        boolean shutout = (winningTeamIndex == 0 ? team0Penalty : team1Penalty) == 0;
        int mult = (eggsOccurredInMatch ? 2 : 1) * (shutout ? 2 : 1);
        String reason;
        if (eggsOccurredInMatch && shutout) {
            reason = "gui.overdeck.bet.mult.eggs_shutout";
        } else if (eggsOccurredInMatch) {
            reason = "gui.overdeck.bet.mult.eggs";
        } else if (shutout) {
            reason = "gui.overdeck.bet.mult.shutout";
        } else {
            reason = "";
        }
        return Optional.of(TableMatchOutcome.teamWin(winners, losers, mult, reason));
    }

    @Override
    public boolean isLobby() { return phase == KozelPhase.LOBBY; }

    @Override
    public int getAutoContinueTicks() { return autoContinueTicks; }

    @Override
    public void setAutoContinueTicks(int ticks) { this.autoContinueTicks = Math.max(0, ticks); }

    @Override
    public boolean autoContinueNextRound() {
        if (phase != KozelPhase.MATCH_END) return false;
        if (humanSeated.isEmpty()) return false;
        autoContinueTicks = 0;
        return startMatchInternal(null);
    }

    @Override
    public boolean forceReturnToLobby() {
        phase = KozelPhase.LOBBY;
        autoContinueTicks = 0;
        matchPlayers.clear();
        sessionStats.clear();
        currentTrick.clear();
        lastCompletedTrick.clear();
        completedTricksThisRound.clear();
        lastTrickWinnerUuid = null;
        lastTrickPoints = 0;
        roundHistory.clear();
        roundNumber = 0;
        matchesPlayed = 0;
        roundLeadSeatIndex = 0;
        activePlayerIndex = -1;
        pendingTrickWinnerSeat = -1;
        trickWinnerUuid = null;
        team0Penalty = 0;
        team1Penalty = 0;
        eggsPenalty = 0;
        eggsOccurredInMatch = false;
        lastRoundWinningTeam = -1;
        lastRoundPenaltyApplied = 0;
        lastRoundDraw = false;
        winningTeamIndex = -1;
        phaseTimerTicks = 0;
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        scoreLimit = KozelScoreLimit.LIMIT_12;
        lobbyTeamPairing = 0;
        selectedCatalogIndex = DEFAULT_CATALOG_INDEX;
        rebuildEffectiveSeated();
        setStatus("gui.overdeck.status.lobby_waiting", "", "");
        persistenceDirty = true;
        return true;
    }

    @Override
    public int getLobbyBotCount() { return botCount; }

    @Override
    public void setLobbyBotCount(int count) {
        // Kozel is strictly 4 seats (2v2); empty seats are auto-filled by bots whenever humans are seated.
        rebuildEffectiveSeated();
    }

    @Override
    public boolean selectPreviewCatalogIndex(UUID actorUuid, int index) {
        if (phase != KozelPhase.LOBBY && phase != KozelPhase.MATCH_END) return false;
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
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                if (ps.getUuid().equals(actorUuid)) return true;
            }
        }
        return false;
    }

    private UUID getHostUuid() {
        if (!humanSeated.isEmpty()) return humanSeated.get(0).uuid();
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                return ps.getUuid();
            }
        }
        return null;
    }

    /**
     * Builds 4 clockwise seats around the 6-chair ring: preserves each human's actual chair slot
     * and arranges bots symmetrically via {@link SmartSeatPlanner} (putting bot teammates strictly
     * opposite their human partners whenever lobby team assignments are active).
     */
    private void rebuildEffectiveSeated() {
        Map<UUID, Integer> prevBotSlots = new HashMap<>();
        for (SeatPlayerInfo prev : currentlySeated) {
            if (prev != null && BotIdentityRegistry.isBotUuid(prev.uuid()) && prev.chairSlotIndex() >= 0) {
                prevBotSlots.put(prev.uuid(), prev.chairSlotIndex());
            }
        }
        currentlySeated.clear();
        if (humanSeated.isEmpty()) {
            botCount = 0;
            return;
        }
        int neededBots = Math.max(0, PLAYER_COUNT - humanSeated.size());
        botCount = neededBots;

        boolean hasChairIndices = false;
        for (SeatPlayerInfo h : humanSeated) {
            if (h.chairSlotIndex() >= 0 && h.chairSlotIndex() < SeatRing.SEAT_COUNT) {
                hasChairIndices = true;
                break;
            }
        }
        if (!hasChairIndices) {
            currentlySeated.addAll(humanSeated);
            for (int i = 0; i < neededBots; i++) {
                currentlySeated.add(BotIdentityRegistry.getBotInfo(i, -1));
            }
            return;
        }

        SeatPlayerInfo[] ring = new SeatPlayerInfo[SeatRing.SEAT_COUNT];
        Set<Integer> humanSlotSet = new HashSet<>();
        List<SeatPlayerInfo> normalizedHumans = new ArrayList<>(humanSeated.size());
        for (SeatPlayerInfo h : humanSeated) {
            int slot = h.chairSlotIndex();
            if (slot >= 0 && slot < SeatRing.SEAT_COUNT && ring[slot] == null) {
                ring[slot] = h;
                humanSlotSet.add(slot);
                normalizedHumans.add(h);
            }
        }
        // Fallback for humans without a valid slot
        for (SeatPlayerInfo h : humanSeated) {
            boolean placed = false;
            for (SeatPlayerInfo r : ring) {
                if (r != null && r.uuid().equals(h.uuid())) {
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                for (int s = 0; s < SeatRing.SEAT_COUNT; s++) {
                    if (ring[s] == null) {
                        SeatPlayerInfo fixed = new SeatPlayerInfo(h.uuid(), h.name(), s);
                        ring[s] = fixed;
                        humanSlotSet.add(s);
                        normalizedHumans.add(fixed);
                        break;
                    }
                }
            }
        }

        if (!lobbyAssignedTeams.isEmpty()) {
            List<SeatPlayerInfo> allParticipants = new ArrayList<>(PLAYER_COUNT);
            allParticipants.addAll(normalizedHumans);
            for (int i = 0; i < neededBots; i++) {
                SeatPlayerInfo baseBot = BotIdentityRegistry.getBotInfo(i, -1);
                int prevSlot = prevBotSlots.getOrDefault(baseBot.uuid(), -1);
                allParticipants.add(BotIdentityRegistry.getBotInfo(i, prevSlot));
            }
            SmartSeatPlanner.TeamSeatingPlan plan = SmartSeatPlanner.planTeamSeating(
                    allParticipants,
                    lobbyAssignedTeams,
                    TeamRuleProfile.TWO_VS_TWO,
                    s -> true,
                    false
            );
            currentlySeated.addAll(plan.orderedParticipants());
            return;
        }

        List<Integer> preferredBotSlots = SmartSeatPlanner.chooseBotSlots(
                humanSlotSet, neededBots, s -> ring[s] == null);
        for (int i = 0; i < preferredBotSlots.size(); i++) {
            int slot = preferredBotSlots.get(i);
            ring[slot] = BotIdentityRegistry.getBotInfo(i, slot);
        }

        for (int s = 0; s < SeatRing.SEAT_COUNT; s++) {
            if (ring[s] != null) {
                currentlySeated.add(ring[s]);
            }
        }
    }

    // ---- Seating & Pause Management ----

    @Override
    public boolean syncSeatedPlayers(List<SeatPlayerInfo> seatedClockwise) {
        List<SeatPlayerInfo> clamped = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (SeatPlayerInfo info : seatedClockwise) {
            if (info != null && info.uuid() != null && !BotIdentityRegistry.isBotUuid(info.uuid()) && seen.add(info.uuid())) {
                clamped.add(info);
                if (clamped.size() >= PLAYER_COUNT) break;
            }
        }
        boolean changed = !humanSeated.equals(clamped);
        humanSeated.clear();
        humanSeated.addAll(clamped);

        List<SeatPlayerInfo> prev = new ArrayList<>(currentlySeated);
        rebuildEffectiveSeated();
        if (!prev.equals(currentlySeated)) {
            changed = true;
        }

        if (phase.isActivePlay() || phase == KozelPhase.PAUSED) {
            for (KozelPlayerSeatState ps : matchPlayers) {
                if (!BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                    boolean seatedNow = seen.contains(ps.getUuid());
                    if (seatedNow && ps.isLeftTable()) {
                        ps.setLeftTable(false);
                        pausedMissingPlayerUuids.remove(ps.getUuid());
                        changed = true;
                    }
                }
            }
            if (phase == KozelPhase.PAUSED && pausedMissingPlayerUuids.isEmpty()) {
                pauseReplaceVotes.clear();
                phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : KozelPhase.PLAYING;
                restoreActivePhaseStatus();
                changed = true;
            }
            List<UUID> leftNow = new ArrayList<>();
            for (KozelPlayerSeatState ps : matchPlayers) {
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
        if (phase.isActivePlay() || phase == KozelPhase.PAUSED) {
            if (handlePlayerLeftMidMatch(playerUuid)) {
                return true;
            }
        }
        return removed;
    }

    private boolean handlePlayerLeftMidMatch(UUID playerUuid) {
        KozelPlayerSeatState leaver = findPlayer(playerUuid);
        if (leaver == null || leaver.isLeftTable()) {
            return false;
        }
        leaver.setLeftTable(true);
        pausedMissingPlayerUuids.add(playerUuid);

        int presentHumans = 0;
        int totalHumans = 0;
        int totalBots = 0;
        for (KozelPlayerSeatState ps : matchPlayers) {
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
        if (phase != KozelPhase.PAUSED) {
            phaseBeforePause = phase;
            pauseReplaceVotes.clear();
        }
        phase = KozelPhase.PAUSED;
        setStatus("gui.overdeck.status.paused_player_left", getPausedLeaverNames(), "");
        persistenceDirty = true;
        return true;
    }

    private String getPausedLeaverNames() {
        if (pausedMissingPlayerUuids.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        for (UUID uid : pausedMissingPlayerUuids) {
            KozelPlayerSeatState ps = findPlayer(uid);
            if (ps != null) names.add(ps.getName());
        }
        return String.join(", ", names);
    }

    private void restoreActivePhaseStatus() {
        if (phase == KozelPhase.DEALING) {
            setStatus("gui.overdeck.kozel.status.dealing", "", "");
        } else if (phase == KozelPhase.PLAYING) {
            updatePlayingStatus();
        } else if (phase == KozelPhase.TRICK_PAUSE) {
            KozelPlayerSeatState w = (pendingTrickWinnerSeat >= 0 && pendingTrickWinnerSeat < matchPlayers.size())
                    ? matchPlayers.get(pendingTrickWinnerSeat) : null;
            setStatus("gui.overdeck.kozel.status.trick_won", w != null ? w.getName() : "", "");
        }
    }

    // ---- Actions ----

    @Override
    public boolean handleAction(UUID actorUuid, TableGameAction action) {
        if (!(action instanceof KozelAction kozel)) return false;
        boolean changed = switch (kozel.type()) {
            case CYCLE_SCORE_LIMIT -> cycleScoreLimit(actorUuid);
            case CYCLE_TEAM_PAIRING -> cycleTeamPairing(actorUuid);
            case CYCLE_TEAM_COLOR -> cycleTeamColor(actorUuid, kozel.value());
            case SET_TEAM_NAME -> setTeamName(actorUuid, kozel.value(), kozel.text());
            case SWAP_SEAT_TEAM -> swapSeatTeam(actorUuid, kozel.value());
            case START_GAME -> startGame(actorUuid);
            case PLAY_CARD -> playCard(actorUuid, kozel.value());
            case NEXT_MATCH -> startNextMatch(actorUuid);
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

    public boolean cycleScoreLimit(UUID actorUuid) {
        if ((phase != KozelPhase.LOBBY && phase != KozelPhase.MATCH_END) || !canControlTable(actorUuid)) {
            return false;
        }
        scoreLimit = scoreLimit.toggle();
        return true;
    }

    public boolean cycleTeamPairing(UUID actorUuid) {
        if (phase != KozelPhase.LOBBY || !canControlTable(actorUuid)) {
            return false;
        }
        lobbyTeamPairing = (lobbyTeamPairing + 1) % 3;
        return true;
    }

    public boolean cycleTeamColor(UUID actorUuid, int teamIdx) {
        if (phase != KozelPhase.LOBBY || !canControlTable(actorUuid) || (teamIdx != 0 && teamIdx != 1)) {
            return false;
        }
        int otherColor = teamIdx == 0 ? team1ColorIndex : team0ColorIndex;
        int next = ((teamIdx == 0 ? team0ColorIndex : team1ColorIndex) + 1) % TEAM_COLOR_COUNT;
        if (next == otherColor) {
            next = (next + 1) % TEAM_COLOR_COUNT;
        }
        if (teamIdx == 0) {
            team0ColorIndex = next;
        } else {
            team1ColorIndex = next;
        }
        return true;
    }

    public boolean setTeamName(UUID actorUuid, int teamIdx, String rawName) {
        if (phase != KozelPhase.LOBBY || !canControlTable(actorUuid) || (teamIdx != 0 && teamIdx != 1)) {
            return false;
        }
        String sanitized = rawName == null ? "" : rawName.trim().replaceAll("[\\r\\n\\t]+", " ");
        if (sanitized.length() > MAX_TEAM_NAME_LENGTH) {
            sanitized = sanitized.substring(0, MAX_TEAM_NAME_LENGTH).trim();
        }
        if (teamIdx == 0) {
            if (sanitized.equals(team0Name)) return false;
            team0Name = sanitized;
        } else {
            if (sanitized.equals(team1Name)) return false;
            team1Name = sanitized;
        }
        return true;
    }

    /**
     * Intuitive 1-click lobby sorting: clicking a player on Team 2 moves them to Team 1
     * (paired with seat 0); clicking a player on Team 1 moves them to Team 2.
     */
    public boolean swapSeatTeam(UUID actorUuid, int seatIndex) {
        if (phase != KozelPhase.LOBBY || !canControlTable(actorUuid) || seatIndex < 0 || seatIndex >= PLAYER_COUNT) {
            return false;
        }
        if (seatIndex == 0) {
            lobbyTeamPairing = (lobbyTeamPairing + 1) % 3;
            return true;
        }
        int currentTeam = teamIndexForSeat(seatIndex);
        if (currentTeam == 1) {
            lobbyTeamPairing = switch (seatIndex) {
                case 1 -> 1; // 0+1 vs 2+3
                case 2 -> 0; // 0+2 vs 1+3
                case 3 -> 2; // 0+3 vs 1+2
                default -> lobbyTeamPairing;
            };
        } else {
            lobbyTeamPairing = (lobbyTeamPairing + 1) % 3;
        }
        return true;
    }

    public boolean startGame(UUID actorUuid) {
        if (phase != KozelPhase.LOBBY || !canControlTable(actorUuid)) {
            return false;
        }
        if (humanSeated.isEmpty() || currentlySeated.size() != PLAYER_COUNT) {
            return false;
        }
        return startMatchInternal(null);
    }

    public boolean startNextMatch(UUID actorUuid) {
        if (phase != KozelPhase.MATCH_END || !canControlTable(actorUuid)) {
            return false;
        }
        if (humanSeated.isEmpty() || currentlySeated.size() != PLAYER_COUNT) {
            return false;
        }
        autoContinueTicks = 0;
        return startMatchInternal(null);
    }

    public boolean startNewSession(UUID actorUuid) {
        if (!canControlTable(actorUuid)) {
            return false;
        }
        sessionStats.clear();
        matchesPlayed = 0;
        autoContinueTicks = 0;
        rebuildEffectiveSeated();
        if (currentlySeated.size() != PLAYER_COUNT) {
            return false;
        }
        return startMatchInternal(null);
    }

    public boolean returnToLobby(UUID actorUuid) {
        if (!canControlTable(actorUuid)) {
            return false;
        }
        return forceReturnToLobby();
    }

    /**
     * Starts a new Kozel match; package-visible helper accepts an optional forced deck for deterministic tests.
     */
    public boolean startMatchWithDeck(Deck forcedDeck) {
        return startMatchInternal(forcedDeck);
    }

    private boolean startMatchInternal(Deck forcedDeck) {
        rebuildEffectiveSeated();
        if (currentlySeated.size() != PLAYER_COUNT) {
            return false;
        }
        matchPlayers.clear();
        for (int i = 0; i < PLAYER_COUNT; i++) {
            SeatPlayerInfo seat = currentlySeated.get(i);
            int teamIndex = teamIndexForSeat(i);
            matchPlayers.add(new KozelPlayerSeatState(seat.uuid(), seat.name(), seat.chairSlotIndex(), teamIndex));
            sessionStats.computeIfAbsent(seat.uuid(), k -> new KozelPlayerSessionStats());
        }
        team0Penalty = 0;
        team1Penalty = 0;
        eggsPenalty = 0;
        eggsOccurredInMatch = false;
        lastCompletedTrick.clear();
        completedTricksThisRound.clear();
        lastTrickWinnerUuid = null;
        lastTrickPoints = 0;
        roundHistory.clear();
        roundNumber = 1;
        roundLeadSeatIndex = 0;
        lastRoundWinningTeam = -1;
        lastRoundPenaltyApplied = 0;
        lastRoundDraw = false;
        winningTeamIndex = -1;
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        autoContinueTicks = 0;

        dealRound(forcedDeck);
        persistenceDirty = true;
        return true;
    }

    /**
     * Deals 6 cards to each of the 4 players with silent auto-redeal on 0 trumps / 4 sixes / 4 queens.
     * Exposed for deterministic tests.
     */
    public void dealRound(Deck forcedDeck) {
        currentTrick.clear();
        completedTricksThisRound.clear();
        pendingTrickWinnerSeat = -1;
        trickWinnerUuid = null;
        for (KozelPlayerSeatState ps : matchPlayers) {
            ps.resetForRound();
        }

        List<List<Card>> hands = new ArrayList<>(PLAYER_COUNT);
        for (int i = 0; i < PLAYER_COUNT; i++) {
            hands.add(new ArrayList<>(KozelRules.HAND_SIZE));
        }

        if (forcedDeck != null) {
            dealFromDeck(forcedDeck, hands);
        } else {
            for (int attempt = 0; attempt < MAX_REDEAL_ATTEMPTS; attempt++) {
                for (List<Card> h : hands) {
                    h.clear();
                }
                Deck deck = KozelRules.buildDeck24();
                deck.shuffle(random);
                dealFromDeck(deck, hands);
                if (!KozelRules.shouldRedeal(hands)) {
                    break;
                }
            }
        }

        for (int i = 0; i < PLAYER_COUNT; i++) {
            List<Card> hand = hands.get(i);
            KozelRules.sortHand(hand);
            matchPlayers.get(i).getHand().addAll(hand);
        }

        if (roundNumber == 1) {
            roundLeadSeatIndex = findSeatWithCard(KozelRules.FIRST_ROUND_LEAD_CARD);
            if (roundLeadSeatIndex < 0) {
                roundLeadSeatIndex = 0;
            }
        } else {
            roundLeadSeatIndex = (roundLeadSeatIndex + 1) % PLAYER_COUNT;
        }
        activePlayerIndex = roundLeadSeatIndex;

        sixClubsPlayedThisRound = false;
        botMemoryRoundSeed = random.nextLong();
        deckShufflePending = true;
        phase = KozelPhase.DEALING;
        phaseTimerTicks = DEAL_DURATION_TICKS;
        setStatus("gui.overdeck.kozel.status.dealing", "", "");
    }

    private static void dealFromDeck(Deck deck, List<List<Card>> hands) {
        for (int r = 0; r < KozelRules.HAND_SIZE; r++) {
            for (int p = 0; p < PLAYER_COUNT; p++) {
                Card c = deck.draw();
                if (c != null) {
                    hands.get(p).add(c);
                }
            }
        }
    }

    private int findSeatWithCard(Card target) {
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (matchPlayers.get(i).getHand().contains(target)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns true on the very first card of Round 1 of Match 1, where the lead player
     * MUST open strictly with the Ace of Diamonds (A♦).
     */
    public boolean isMandatoryOpeningAceOfDiamonds() {
        return phase == KozelPhase.PLAYING
                && matchesPlayed == 0
                && roundNumber == 1
                && getTeamRoundTricks(0) == 0
                && getTeamRoundTricks(1) == 0
                && currentTrick.isEmpty();
    }

    public boolean playCard(UUID actorUuid, int cardId) {
        if (phase != KozelPhase.PLAYING || actorUuid == null) {
            return false;
        }
        if (activePlayerIndex < 0 || activePlayerIndex >= matchPlayers.size()) {
            return false;
        }
        KozelPlayerSeatState active = matchPlayers.get(activePlayerIndex);
        if (!active.getUuid().equals(actorUuid)) {
            return false;
        }
        Card card = null;
        for (Card c : active.getHand()) {
            if (c.getId() == cardId) {
                card = c;
                break;
            }
        }
        if (card == null) {
            return false;
        }
        if (isMandatoryOpeningAceOfDiamonds()
                && active.getHand().contains(KozelRules.FIRST_ROUND_LEAD_CARD)
                && !KozelRules.FIRST_ROUND_LEAD_CARD.equals(card)) {
            return false;
        }
        Card leadCard = currentTrick.isEmpty() ? null : currentTrick.get(0).card();
        if (!KozelRules.isLegalPlay(card, active.getHand(), leadCard)) {
            return false;
        }

        active.getHand().remove(card);
        currentTrick.add(new KozelTrickCard(activePlayerIndex, actorUuid, card));
        pendingEvents.add(new KozelEvent(KozelEvent.EventType.CARD_PLAYED, actorUuid, card.getId(), activePlayerIndex));

        if (currentTrick.size() < PLAYER_COUNT) {
            activePlayerIndex = (activePlayerIndex + 1) % PLAYER_COUNT;
            updatePlayingStatus();
        } else {
            KozelTrickCard winner = KozelRules.determineTrickWinner(currentTrick);
            pendingTrickWinnerSeat = winner != null ? winner.seatIndex() : activePlayerIndex;
            trickWinnerUuid = winner != null ? winner.playerUuid() : actorUuid;
            int trickPts = KozelRules.trickPoints(currentTrick);
            phase = KozelPhase.TRICK_PAUSE;
            phaseTimerTicks = TRICK_PAUSE_TICKS;
            KozelPlayerSeatState winnerSeat = matchPlayers.get(pendingTrickWinnerSeat);
            setStatus("gui.overdeck.kozel.status.trick_won", winnerSeat.getName(), String.valueOf(trickPts));
            pendingEvents.add(new KozelEvent(KozelEvent.EventType.TRICK_WON, trickWinnerUuid, pendingTrickWinnerSeat, trickPts));
        }
        return true;
    }

    private void resolveCompletedTrick() {
        int pts = KozelRules.trickPoints(currentTrick);
        int queenClubsLosingTeam = findQueenClubsCapturedLosingTeam(currentTrick);
        for (KozelTrickCard tc : currentTrick) {
            if (KozelRules.SIX_OF_CLUBS.equals(tc.card())) {
                sixClubsPlayedThisRound = true;
                break;
            }
        }
        lastCompletedTrick.clear();
        lastCompletedTrick.addAll(currentTrick);
        completedTricksThisRound.add(List.copyOf(currentTrick));
        lastTrickWinnerUuid = trickWinnerUuid;
        lastTrickPoints = pts;
        if (pendingTrickWinnerSeat >= 0 && pendingTrickWinnerSeat < matchPlayers.size()) {
            matchPlayers.get(pendingTrickWinnerSeat).addTrick(pts);
        }
        currentTrick.clear();
        trickWinnerUuid = null;

        if (queenClubsLosingTeam >= 0) {
            pendingTrickWinnerSeat = -1;
            finishRoundByQueenClubsCapture(queenClubsLosingTeam);
            return;
        }

        boolean roundDone = true;
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (!ps.getHand().isEmpty()) {
                roundDone = false;
                break;
            }
        }
        if (!roundDone) {
            activePlayerIndex = pendingTrickWinnerSeat >= 0 ? pendingTrickWinnerSeat : 0;
            pendingTrickWinnerSeat = -1;
            phase = KozelPhase.PLAYING;
            updatePlayingStatus();
        } else {
            pendingTrickWinnerSeat = -1;
            finishRound();
        }
    }

    /**
     * Hard rule: if both 6♣ and Q♣ are played in the same trick, 6♣ beats Q♣ and
     * Q♣'s team immediately suffers +4 penalty (plus carried eggs) and the round ends at once.
     */
    private int findQueenClubsCapturedLosingTeam(List<KozelTrickCard> trick) {
        boolean hasSixClubs = false;
        int queenClubsTeam = -1;
        for (KozelTrickCard tc : trick) {
            if (KozelRules.SIX_OF_CLUBS.equals(tc.card())) {
                hasSixClubs = true;
            } else if (KozelRules.QUEEN_OF_CLUBS.equals(tc.card())) {
                if (tc.seatIndex() >= 0 && tc.seatIndex() < matchPlayers.size()) {
                    queenClubsTeam = matchPlayers.get(tc.seatIndex()).getTeamIndex();
                }
            }
        }
        return (hasSixClubs && queenClubsTeam >= 0) ? queenClubsTeam : -1;
    }

    private void finishRoundByQueenClubsCapture(int losingTeam) {
        int winningTeam = 1 - losingTeam;
        int t0Pts = getTeamRoundPoints(0);
        int t1Pts = getTeamRoundPoints(1);
        int t0Tricks = getTeamRoundTricks(0);
        int t1Tricks = getTeamRoundTricks(1);

        int applied = KozelRules.QUEEN_CLUBS_CAPTURE_PENALTY + Math.max(0, eggsPenalty);
        eggsPenalty = 0;
        lastRoundDraw = false;
        lastRoundWinningTeam = winningTeam;
        lastRoundPenaltyApplied = applied;

        if (losingTeam == 0) {
            team0Penalty += applied;
        } else {
            team1Penalty += applied;
        }
        roundHistory.add(new KozelRoundRecord(
                roundNumber, t0Pts, t1Pts, t0Tricks, t1Tricks,
                false, true, winningTeam, applied, 0
        ));

        pendingEvents.add(new KozelEvent(KozelEvent.EventType.ROUND_ENDED, null, winningTeam, applied));

        int limit = scoreLimit.getPoints();
        if (team0Penalty >= limit || team1Penalty >= limit) {
            winningTeamIndex = team0Penalty >= limit ? 1 : 0;
            matchesPlayed++;
            for (KozelPlayerSeatState ps : matchPlayers) {
                KozelPlayerSessionStats stats = sessionStats.computeIfAbsent(ps.getUuid(), k -> new KozelPlayerSessionStats());
                if (ps.getTeamIndex() == winningTeamIndex) {
                    stats.recordWin();
                } else {
                    stats.recordLoss();
                }
            }
            phase = KozelPhase.MATCH_END;
            activePlayerIndex = -1;
            autoContinueTicks = AUTO_CONTINUE_TICKS;
            setStatus("gui.overdeck.kozel.status.match_end",
                    String.valueOf(winningTeamIndex + 1),
                    String.valueOf(1 - winningTeamIndex + 1));
            pendingEvents.add(new KozelEvent(KozelEvent.EventType.MATCH_ENDED, null, winningTeamIndex, limit));
        } else {
            phase = KozelPhase.ROUND_SUMMARY;
            phaseTimerTicks = ROUND_SUMMARY_TICKS;
            activePlayerIndex = -1;
            setStatus("gui.overdeck.kozel.status.queen_clubs_beaten",
                    String.valueOf(losingTeam + 1),
                    String.valueOf(applied));
        }
        persistenceDirty = true;
    }

    private void finishRound() {
        int t0Pts = getTeamRoundPoints(0);
        int t1Pts = getTeamRoundPoints(1);
        int t0Tricks = getTeamRoundTricks(0);
        int t1Tricks = getTeamRoundTricks(1);

        KozelRules.RoundOutcome outcome = KozelRules.scoreRound(t0Pts, t1Pts, t0Tricks, t1Tricks, eggsPenalty);
        eggsPenalty = outcome.nextEggsPenalty();
        if (outcome.draw() || eggsPenalty > 0) {
            eggsOccurredInMatch = true;
        }
        lastRoundDraw = outcome.draw();
        lastRoundWinningTeam = outcome.winningTeam();
        lastRoundPenaltyApplied = outcome.appliedPenalty();

        if (!outcome.draw()) {
            if (outcome.losingTeam() == 0) {
                team0Penalty += outcome.appliedPenalty();
            } else {
                team1Penalty += outcome.appliedPenalty();
            }
        }
        roundHistory.add(new KozelRoundRecord(
                roundNumber, t0Pts, t1Pts, t0Tricks, t1Tricks,
                outcome.draw(), false, outcome.winningTeam(), outcome.appliedPenalty(), eggsPenalty
        ));

        pendingEvents.add(new KozelEvent(KozelEvent.EventType.ROUND_ENDED, null, outcome.winningTeam(), outcome.appliedPenalty()));

        int limit = scoreLimit.getPoints();
        if (team0Penalty >= limit || team1Penalty >= limit) {
            winningTeamIndex = team0Penalty >= limit ? 1 : 0;
            matchesPlayed++;
            for (KozelPlayerSeatState ps : matchPlayers) {
                KozelPlayerSessionStats stats = sessionStats.computeIfAbsent(ps.getUuid(), k -> new KozelPlayerSessionStats());
                if (ps.getTeamIndex() == winningTeamIndex) {
                    stats.recordWin();
                } else {
                    stats.recordLoss();
                }
            }
            phase = KozelPhase.MATCH_END;
            activePlayerIndex = -1;
            autoContinueTicks = AUTO_CONTINUE_TICKS;
            setStatus("gui.overdeck.kozel.status.match_end",
                    String.valueOf(winningTeamIndex + 1),
                    String.valueOf(1 - winningTeamIndex + 1));
            pendingEvents.add(new KozelEvent(KozelEvent.EventType.MATCH_ENDED, null, winningTeamIndex, limit));
        } else {
            phase = KozelPhase.ROUND_SUMMARY;
            phaseTimerTicks = ROUND_SUMMARY_TICKS;
            activePlayerIndex = -1;
            if (outcome.draw()) {
                setStatus("gui.overdeck.kozel.status.round_draw", String.valueOf(eggsPenalty), "");
            } else {
                setStatus("gui.overdeck.kozel.status.round_won",
                        String.valueOf(outcome.winningTeam() + 1),
                        String.valueOf(outcome.appliedPenalty()));
            }
        }
        persistenceDirty = true;
    }

    private void updatePlayingStatus() {
        if (activePlayerIndex >= 0 && activePlayerIndex < matchPlayers.size()) {
            String key = isMandatoryOpeningAceOfDiamonds()
                    ? "gui.overdeck.kozel.status.first_turn"
                    : "gui.overdeck.kozel.status.turn";
            setStatus(key, matchPlayers.get(activePlayerIndex).getName(), "");
        }
    }

    // ---- Pause Voting & Bot Takeover ----

    private boolean voteReplaceBot(UUID actorUuid) {
        if (phase != KozelPhase.PAUSED || actorUuid == null || BotIdentityRegistry.isBotUuid(actorUuid)) {
            return false;
        }
        KozelPlayerSeatState voter = findPlayer(actorUuid);
        if (voter == null || voter.isLeftTable()) {
            return false;
        }
        if (!pauseReplaceVotes.add(actorUuid)) {
            return false;
        }
        if (pauseReplaceVotes.size() >= getPauseReplaceVotesRequired()) {
            replaceMissingPlayersWithBots();
        }
        return true;
    }

    private int getPauseReplaceVotesRequired() {
        int presentHumans = 0;
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (!BotIdentityRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                presentHumans++;
            }
        }
        return com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(presentHumans);
    }

    private void replaceMissingPlayersWithBots() {
        for (UUID missingId : new ArrayList<>(pausedMissingPlayerUuids)) {
            KozelPlayerSeatState ps = findPlayer(missingId);
            if (ps != null) {
                UUID subUuid = BotIdentityRegistry.getSubBotUuid(subBotCounter++);
                String subName = BotIdentityRegistry.formatSubBotName(ps.getName());
                if (Objects.equals(trickWinnerUuid, missingId)) {
                    trickWinnerUuid = subUuid;
                }
                for (int i = 0; i < currentTrick.size(); i++) {
                    KozelTrickCard tc = currentTrick.get(i);
                    if (tc.playerUuid().equals(missingId)) {
                        currentTrick.set(i, new KozelTrickCard(tc.seatIndex(), subUuid, tc.card()));
                    }
                }
                ps.setUuid(subUuid);
                ps.setName(subName);
                ps.setLeftTable(false);
                sessionStats.computeIfAbsent(subUuid, k -> new KozelPlayerSessionStats());
            }
        }
        pausedMissingPlayerUuids.clear();
        pauseReplaceVotes.clear();
        phase = phaseBeforePause.isActivePlay() ? phaseBeforePause : KozelPhase.PLAYING;
        restoreActivePhaseStatus();
        persistenceDirty = true;
    }

    private boolean abortPaused(UUID actorUuid) {
        if (phase != KozelPhase.PAUSED || !canControlTable(actorUuid)) {
            return false;
        }
        return forceReturnToLobby();
    }

    // ---- Ticking & Bots ----

    @Override
    public boolean tickEngine() {
        if (phase == KozelPhase.DEALING) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                if (phaseTimerTicks == 0) {
                    phase = KozelPhase.PLAYING;
                    updatePlayingStatus();
                    persistenceDirty = true;
                    return true;
                }
            }
        } else if (phase == KozelPhase.TRICK_PAUSE) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                if (phaseTimerTicks == 0) {
                    resolveCompletedTrick();
                    persistenceDirty = true;
                    return true;
                }
            }
        } else if (phase == KozelPhase.ROUND_SUMMARY) {
            if (phaseTimerTicks > 0) {
                phaseTimerTicks--;
                if (phaseTimerTicks == 0) {
                    roundNumber++;
                    dealRound(null);
                    persistenceDirty = true;
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean hasPendingBotMove() {
        if (phase != KozelPhase.PLAYING) {
            return false;
        }
        if (activePlayerIndex < 0 || activePlayerIndex >= matchPlayers.size()) {
            return false;
        }
        return BotIdentityRegistry.isBotUuid(matchPlayers.get(activePlayerIndex).getUuid());
    }

    @Override
    public boolean tickBotStep() {
        if (!hasPendingBotMove()) {
            return false;
        }
        KozelPlayerSeatState bot = matchPlayers.get(activePlayerIndex);
        Card chosen;
        if (isMandatoryOpeningAceOfDiamonds() && bot.getHand().contains(KozelRules.FIRST_ROUND_LEAD_CARD)) {
            chosen = KozelRules.FIRST_ROUND_LEAD_CARD;
        } else {
            chosen = KozelBotAI.chooseCard(
                    activePlayerIndex,
                    bot.getTeamIndex(),
                    bot.getHandView(),
                    currentTrick,
                    completedTricksThisRound,
                    matchPlayers,
                    sixClubsPlayedThisRound,
                    botMemoryRoundSeed);
        }
        if (chosen == null) {
            return false;
        }
        boolean ok = playCard(bot.getUuid(), chosen.getId());
        if (ok) {
            persistenceDirty = true;
        }
        return ok;
    }

    @Override
    public int getBotActionDelayTicks() {
        return BOT_ACTION_DELAY_TICKS;
    }

    // ---- Mid-match Seat Takeover & Relocation ----

    @Override
    public boolean replaceBotWithPlayer(int chairSlotIndex, UUID playerUuid, String playerName) {
        if (!phase.isInMatch() || phase == KozelPhase.MATCH_END || playerUuid == null) {
            return false;
        }
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(playerUuid)) {
                return false;
            }
        }
        KozelPlayerSeatState target = null;
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (ps.getChairSlotIndex() == chairSlotIndex && BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                target = ps;
                break;
            }
        }
        if (target == null) {
            return false;
        }
        UUID oldUuid = target.getUuid();
        target.setUuid(playerUuid);
        target.setName(playerName != null ? playerName : "Player");
        target.setLeftTable(false);
        if (Objects.equals(trickWinnerUuid, oldUuid)) {
            trickWinnerUuid = playerUuid;
        }
        for (int i = 0; i < currentTrick.size(); i++) {
            KozelTrickCard tc = currentTrick.get(i);
            if (tc.playerUuid().equals(oldUuid)) {
                currentTrick.set(i, new KozelTrickCard(tc.seatIndex(), playerUuid, tc.card()));
            }
        }
        sessionStats.computeIfAbsent(playerUuid, k -> new KozelPlayerSessionStats());
        if (phase == KozelPhase.PLAYING) {
            updatePlayingStatus();
        }
        persistenceDirty = true;
        return true;
    }

    @Override
    public boolean relocatePlayerSeat(UUID playerUuid, int newChairSlotIndex) {
        if (playerUuid == null || newChairSlotIndex < 0) return false;
        KozelPlayerSeatState ps = findPlayer(playerUuid);
        if (ps == null || ps.getChairSlotIndex() == newChairSlotIndex) return false;
        ps.setChairSlotIndex(newChairSlotIndex);
        persistenceDirty = true;
        return true;
    }

    // ---- Events, Dirty Flags & Queries ----

    @Override
    public List<TableGameEvent> drainPendingEvents() {
        if (pendingEvents.isEmpty()) return List.of();
        List<TableGameEvent> copy = new ArrayList<>(pendingEvents);
        pendingEvents.clear();
        return copy;
    }

    @Override
    public boolean consumePersistenceDirty() {
        boolean was = persistenceDirty;
        persistenceDirty = false;
        return was;
    }

    @Override
    public boolean consumeDeckShuffleTrigger() {
        boolean was = deckShufflePending;
        deckShufflePending = false;
        return was;
    }

    @Override
    public int getSeatIndexForPlayer(UUID playerUuid) {
        if (playerUuid == null) return -1;
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (matchPlayers.get(i).getUuid().equals(playerUuid)) return i;
        }
        return -1;
    }

    @Override
    public int getHandSizeForPlayer(UUID playerUuid) {
        KozelPlayerSeatState ps = findPlayer(playerUuid);
        return ps != null ? ps.getHand().size() : 0;
    }

    public int getTeamRoundPoints(int teamIndex) {
        int sum = 0;
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (ps.getTeamIndex() == teamIndex) {
                sum += ps.getPointsWon();
            }
        }
        return sum;
    }

    public int getTeamRoundTricks(int teamIndex) {
        int sum = 0;
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (ps.getTeamIndex() == teamIndex) {
                sum += ps.getTricksWon();
            }
        }
        return sum;
    }

    private KozelPlayerSeatState findPlayer(UUID uuid) {
        if (uuid == null) return null;
        for (KozelPlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(uuid)) return ps;
        }
        return null;
    }

    // ---- Snapshot ----

    @Override
    public KozelClientSnapshot buildSnapshotFor(UUID viewerUuid) {
        boolean inMatch = phase.isInMatch();
        List<KozelClientSnapshot.PlayerView> playerViews = new ArrayList<>();
        KozelPlayerSeatState viewerSeat = null;

        if (inMatch) {
            for (int i = 0; i < matchPlayers.size(); i++) {
                KozelPlayerSeatState ps = matchPlayers.get(i);
                if (viewerUuid != null && ps.getUuid().equals(viewerUuid)) {
                    viewerSeat = ps;
                }
                KozelPlayerSessionStats st = sessionStats.getOrDefault(ps.getUuid(), KozelPlayerSessionStats.ZERO);
                playerViews.add(new KozelClientSnapshot.PlayerView(
                        ps.getUuid(),
                        ps.getName(),
                        ps.getChairSlotIndex(),
                        ps.getTeamIndex(),
                        ps.getHand().size(),
                        ps.getTricksWon(),
                        ps.getPointsWon(),
                        phase == KozelPhase.PLAYING && i == activePlayerIndex,
                        ps.isLeftTable(),
                        st.getWins(),
                        st.getLosses()
                ));
            }
        } else {
            for (int i = 0; i < currentlySeated.size(); i++) {
                SeatPlayerInfo seat = currentlySeated.get(i);
                KozelPlayerSessionStats st = sessionStats.getOrDefault(seat.uuid(), KozelPlayerSessionStats.ZERO);
                playerViews.add(new KozelClientSnapshot.PlayerView(
                        seat.uuid(),
                        seat.name(),
                        seat.chairSlotIndex(),
                        teamIndexForSeat(i),
                        0,
                        0,
                        0,
                        false,
                        false,
                        st.getWins(),
                        st.getLosses()
                ));
            }
        }

        boolean spectator;
        int viewerTeam = -1;
        if (inMatch) {
            spectator = viewerSeat == null;
            viewerTeam = viewerSeat != null ? viewerSeat.getTeamIndex() : -1;
        } else {
            spectator = viewerUuid == null || currentlySeated.stream().noneMatch(s -> s.uuid().equals(viewerUuid));
            if (!spectator) {
                for (int i = 0; i < currentlySeated.size(); i++) {
                    if (currentlySeated.get(i).uuid().equals(viewerUuid)) {
                        viewerTeam = teamIndexForSeat(i);
                        break;
                    }
                }
            }
        }

        List<Card> viewerHand = viewerSeat != null ? new ArrayList<>(viewerSeat.getHand()) : List.of();
        boolean isViewerTurn = phase == KozelPhase.PLAYING
                && viewerSeat != null
                && Objects.equals(getActivePlayerUuid(), viewerUuid);
        boolean mandatoryFirst = isMandatoryOpeningAceOfDiamonds();
        List<Integer> legalIds = new ArrayList<>();
        if (isViewerTurn) {
            if (mandatoryFirst && viewerSeat.getHand().contains(KozelRules.FIRST_ROUND_LEAD_CARD)) {
                legalIds.add(KozelRules.FIRST_ROUND_LEAD_CARD.getId());
            } else {
                Card leadCard = currentTrick.isEmpty() ? null : currentTrick.get(0).card();
                for (Card c : KozelRules.getLegalPlays(viewerSeat.getHand(), leadCard)) {
                    legalIds.add(c.getId());
                }
            }
        }

        List<KozelClientSnapshot.TrickCardView> trickViews = new ArrayList<>(currentTrick.size());
        for (KozelTrickCard tc : currentTrick) {
            trickViews.add(new KozelClientSnapshot.TrickCardView(tc.seatIndex(), tc.playerUuid(), tc.card()));
        }
        List<KozelClientSnapshot.TrickCardView> lastTrickViews = new ArrayList<>(lastCompletedTrick.size());
        for (KozelTrickCard tc : lastCompletedTrick) {
            lastTrickViews.add(new KozelClientSnapshot.TrickCardView(tc.seatIndex(), tc.playerUuid(), tc.card()));
        }

        return new KozelClientSnapshot(
                phase,
                scoreLimit,
                lobbyTeamPairing,
                team0Name,
                team1Name,
                team0ColorIndex,
                team1ColorIndex,
                selectedCatalogIndex,
                roundNumber,
                matchesPlayed,
                botCount,
                getHostUuid(),
                viewerUuid,
                spectator,
                viewerTeam,
                getActivePlayerUuid(),
                trickWinnerUuid,
                team0Penalty,
                team1Penalty,
                eggsPenalty,
                getTeamRoundPoints(0),
                getTeamRoundPoints(1),
                getTeamRoundTricks(0),
                getTeamRoundTricks(1),
                lastRoundWinningTeam,
                lastRoundPenaltyApplied,
                lastRoundDraw,
                winningTeamIndex,
                mandatoryFirst,
                isViewerTurn && !legalIds.isEmpty(),
                legalIds,
                viewerHand,
                trickViews,
                lastTrickViews,
                lastTrickWinnerUuid,
                lastTrickPoints,
                new ArrayList<>(roundHistory),
                getPausedLeaverNames(),
                pauseReplaceVotes.size(),
                getPauseReplaceVotesRequired(),
                viewerUuid != null && pauseReplaceVotes.contains(viewerUuid),
                statusKey,
                statusArg1,
                statusArg2,
                autoContinueTicks,
                playerViews
        );
    }
}
