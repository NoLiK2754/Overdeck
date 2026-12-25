package com.durakmod.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
public final class DurakGameEngine {
    public record BluffCheckResult(boolean caught, int slotIndex, UUID blufferUuid) {
        public static final BluffCheckResult MISS = new BluffCheckResult(false, -1, null);
    }

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;
    public static final int MAX_BOTS = 5;
    public static final int HAND_REFILL_TARGET = 6;
    public static final int INITIAL_BOUT_LIMIT = 5;
    public static final int STANDARD_BOUT_LIMIT = 6;

    private final Random random;
    private final DurakSessionState session = new DurakSessionState();
    private final DurakSeatingManager seating = new DurakSeatingManager();
    private final DurakBoutResolver boutResolver = new DurakBoutResolver();
    private final DurakBluffManager bluffManager = new DurakBluffManager();
    private final DurakDrawManager drawManager = new DurakDrawManager();
    private final DurakPauseController pauseController = new DurakPauseController();

    private GamePhase phase = GamePhase.LOBBY;
    private GameMode mode = GameMode.PODKIDNOY;

    private final List<PlayerSeatState> matchPlayers = new ArrayList<>();
    private final List<Card> deck = new ArrayList<>();
    private Suit trumpSuit;
    private Card bottomTrumpCard;
    private int discardCount;

    private final List<TableSlot> tableSlots = new ArrayList<>();
    private boolean firstBitoHappened;
    private int mainAttackerIndex = -1;
    private int defenderIndex = -1;

    private final LinkedHashSet<UUID> boutAttackerOrder = new LinkedHashSet<>();
    private final Set<UUID> passedPlayers = new HashSet<>();

    private UUID loserUuid;
    private boolean draw;

    private String statusKey = "gui.durakmod.status.lobby_waiting";
    private String statusArg1 = "";
    private String statusArg2 = "";

    public DurakGameEngine() {
        this(new Random());
    }

    public DurakGameEngine(Random random) {
        this.random = Objects.requireNonNull(random);
    }

    public static boolean isBotUuid(UUID uuid) {
        return DurakBotRegistry.isBotUuid(uuid);
    }

    // ---- Persistence & state accessors ----

    public GameMode getMode() { return mode; }
    public void setMode(GameMode mode) { if (mode != null) this.mode = mode; }
    public UUID getLastLoserUuid() { return session.getLastLoserUuid(); }
    public void setLastLoserUuid(UUID lastLoserUuid) { session.setLastLoserUuid(lastLoserUuid); }
    public int getRoundsPlayed() { return session.getRoundsPlayed(); }
    public void setRoundsPlayed(int roundsPlayed) { session.setRoundsPlayed(roundsPlayed); }
    public Map<UUID, PlayerSessionStats> getSessionStatsView() { return session.getStatsView(); }
    public PlayerSessionStats getOrCreateStats(UUID uuid) { return session.getOrCreateStats(uuid); }
    public void putSessionStats(UUID uuid, PlayerSessionStats stats) { session.putStats(uuid, stats); }
    public void clearSessionStats() { session.clear(); }
    public boolean isLastMatchEpoletsAwarded() { return session.isLastMatchEpoletsAwarded(); }
    public int getLastMatchEpoletsLevel() { return session.getLastMatchEpoletsLevel(); }
    public BluffCheckResult pollLastBluffCaught() { return bluffManager.pollLastBluffCaught(); }
    public int getBotCount() { return seating.getBotCount(); }

    public void setBotCount(int count) {
        seating.setBotCount(count);
        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
        }
    }

    public GamePhase getPhase() { return phase; }
    public Suit getTrumpSuit() { return trumpSuit; }
    public Card getBottomTrumpCard() { return bottomTrumpCard; }
    public int getDeckCount() { return deck.size(); }
    public int getDiscardCount() { return discardCount; }
    public boolean isFirstBitoHappened() { return firstBitoHappened; }
    public int getMaxBoutCards() { return firstBitoHappened ? STANDARD_BOUT_LIMIT : INITIAL_BOUT_LIMIT; }
    public UUID getLoserUuid() { return loserUuid; }
    public boolean isDraw() { return draw; }
    public boolean hasPassedThisBout(UUID uuid) { return passedPlayers.contains(uuid); }
    public UUID getCurrentDrawerUuid() { return phase == GamePhase.DRAWING ? drawManager.getCurrentDrawerUuid() : null; }
    public UUID getHostUuid() { return seating.getHostUuid(matchPlayers); }
    public boolean canControlTable(UUID actorUuid) { return seating.canControlTable(actorUuid, matchPlayers); }
    public List<TableSlot> getTableSlotsView() { return Collections.unmodifiableList(tableSlots); }
    public List<PlayerSeatState> getMatchPlayersView() { return Collections.unmodifiableList(matchPlayers); }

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
        if (!seating.addBot(phase, actorUuid, matchPlayers)) return false;
        if (phase == GamePhase.LOBBY) syncLobbyMatchPlayers();
        return true;
    }

    public boolean removeBot(UUID actorUuid) {
        if (!seating.removeBot(phase, actorUuid, matchPlayers)) return false;
        if (phase == GamePhase.LOBBY) syncLobbyMatchPlayers();
        return true;
    }

    public boolean hasPendingBotMove() {
        return DurakBotRegistry.findNextBotDecision(
                this, phase, matchPlayers, tableSlots, mainAttackerIndex, defenderIndex, getCurrentDrawerUuid()) != null;
    }

    public boolean tickBotStep() {
        DurakBotRegistry.BotMove next = DurakBotRegistry.findNextBotDecision(
                this, phase, matchPlayers, tableSlots, mainAttackerIndex, defenderIndex, getCurrentDrawerUuid());
        if (next == null) return false;
        DurakBotAI.Decision d = next.decision();
        UUID botId = next.botUuid();
        return switch (d.type()) {
            case ATTACK -> playAttackCard(botId, d.card());
            case DEFEND -> playDefendCard(botId, d.card(), d.targetSlotIndex());
            case TRANSFER -> playTransferCard(botId, d.card());
            case TAKE -> declareTake(botId);
            case PASS_OR_BITO -> declareBitoOrPass(botId);
            case DRAW -> drawCardFromDeck(botId);
            case INSPECT_BLUFF -> inspectBluff(botId, d.targetSlotIndex()).caught();
            case NONE -> false;
        };
    }

    // ---- Seating synchronization ----

    public boolean syncSeatedPlayers(List<SeatPlayerInfo> seatedClockwise) {
        boolean changed = seating.syncHumans(seatedClockwise);
        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
            return changed;
        }
        if (phase.isInMatch()) {
            Set<UUID> seatedHumanUuids = new HashSet<>();
            for (SeatPlayerInfo info : seating.getHumanSeated()) {
                seatedHumanUuids.add(info.uuid());
                PlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, info.uuid());
                if (ps != null) {
                    ps.setName(info.name());
                    if (pauseController.handlePlayerReturned(info.uuid(), ps)) changed = true;
                }
            }
            GamePhase resumed = pauseController.tryResumeIfAllReturned(phase);
            if (resumed != null) {
                phase = resumed;
                updateTurnStatus();
                changed = true;
            }
            List<UUID> leftNow = new ArrayList<>();
            for (PlayerSeatState ps : matchPlayers) {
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
        return changed;
    }

    public boolean notifyPlayerLeft(UUID playerUuid) {
        if (isBotUuid(playerUuid)) return false;
        boolean removed = seating.removeHuman(playerUuid);
        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
            return removed;
        }
        if (phase.isInMatch()) {
            PlayerSeatState ps = DurakMoveValidator.findPlayer(matchPlayers, playerUuid);
            if (ps != null && !ps.isLeftTable()) {
                handlePlayerLeftMidMatch(playerUuid);
                return true;
            }
        }
        return removed;
    }

    private void syncLobbyMatchPlayers() {
        seating.populateMatchPlayers(matchPlayers);
        applyStatus(DurakBoutResolver.lobbyStatus(seating));
    }

    // ---- Lobby & Match Lifecycle Actions ----

    public boolean toggleMode(UUID actorUuid) {
        if (phase != GamePhase.LOBBY || !seating.canControlTable(actorUuid, matchPlayers)) return false;
        mode = mode.toggled();
        return true;
    }

    public boolean startGame(UUID actorUuid) { return startGameWithDeck(actorUuid, null); }
    public boolean startNewSession(UUID actorUuid) { return startNewSessionWithDeck(actorUuid, null); }
    public boolean continueSession(UUID actorUuid) { return startGameWithDeck(actorUuid, null); }
    public boolean continueSessionWithDeck(UUID actorUuid, List<Card> customDeck) { return startGameWithDeck(actorUuid, customDeck); }

    public boolean startNewSessionWithDeck(UUID actorUuid, List<Card> customDeck) {
        if ((phase != GamePhase.LOBBY && phase != GamePhase.FINISHED) || !seating.canControlTable(actorUuid, matchPlayers)) {
            return false;
        }
        session.clear();
        return startGameWithDeck(actorUuid, customDeck);
    }

    public boolean startGameWithDeck(UUID actorUuid, List<Card> customDeck) {
        if ((phase != GamePhase.LOBBY && phase != GamePhase.FINISHED) || !seating.canControlTable(actorUuid, matchPlayers)) {
            return false;
        }
        seating.rebuildEffectiveSeated();
        int seatedCount = seating.getCurrentlySeated().size();
        if (seatedCount < MIN_PLAYERS || seatedCount > MAX_PLAYERS) return false;

        seating.populateMatchPlayers(matchPlayers);
        deck.clear();
        if (customDeck != null) {
            if (customDeck.size() != Card.TOTAL_CARDS) {
                throw new IllegalArgumentException("Custom deck must contain exactly 36 cards");
            }
            deck.addAll(customDeck);
        } else {
            for (Suit s : Suit.values()) {
                for (Rank r : Rank.values()) deck.add(new Card(s, r));
            }
            Collections.shuffle(deck, random);
        }

        resetRoundState();
        session.incrementRoundsPlayed();

        Card lastDealtCard = null;
        for (int round = 0; round < HAND_REFILL_TARGET; round++) {
            for (PlayerSeatState ps : matchPlayers) {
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

        int[] turn = DurakMoveValidator.determineFirstTurn(matchPlayers, trumpSuit, trumpReferenceCard, session.getLastLoserUuid(), random);
        mainAttackerIndex = turn[0];
        defenderIndex = turn[1];
        phase = GamePhase.ATTACKING;
        updateTurnStatus();
        return true;
    }

    public boolean returnToLobby(UUID actorUuid) {
        if (phase != GamePhase.FINISHED) return false;
        if (!seating.canControlTable(actorUuid, matchPlayers)) return false;

        phase = GamePhase.LOBBY;
        deck.clear();
        resetRoundState();
        session.setRoundsPlayed(0);
        bottomTrumpCard = null;
        trumpSuit = null;
        mainAttackerIndex = -1;
        defenderIndex = -1;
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
        session.resetMatchEpolets();
        discardCount = 0;
        firstBitoHappened = false;
        loserUuid = null;
        draw = false;
    }

    // ---- Core Gameplay Actions ----

    public boolean playAttackCard(UUID playerUuid, Card card) {
        if (!phase.isInMatch() || phase == GamePhase.DRAWING || phase == GamePhase.PAUSED || card == null) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1) return false;
        PlayerSeatState player = matchPlayers.get(playerIdx);
        if (!player.isActive() || !player.getHand().contains(card) || !canCardAttack(playerIdx, card)) return false;

        player.getHand().remove(card);
        tableSlots.add(new TableSlot(card, playerUuid));
        boutAttackerOrder.add(playerUuid);
        passedPlayers.clear();
        if (phase == GamePhase.TAKING_THROW_IN) {
            checkAutoFinishBout();
        } else {
            phase = GamePhase.DEFENDING;
            updateTurnStatus();
        }
        return true;
    }

    public boolean playDefendCard(UUID playerUuid, Card card, int targetSlotIndex) {
        if (phase != GamePhase.DEFENDING || card == null) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex) return false;
        PlayerSeatState defender = matchPlayers.get(playerIdx);
        if (!defender.isActive() || !defender.getHand().contains(card)) return false;
        if (targetSlotIndex < 0 || targetSlotIndex >= tableSlots.size()) return false;
        TableSlot slot = tableSlots.get(targetSlotIndex);
        if (slot.isDefended()) return false;

        boolean legal = card.canBeat(slot.getAttackCard(), trumpSuit);
        boolean isBluff = false;
        if (!legal) {
            if (!bluffManager.canDefenderBluff(playerUuid, session.getStats(playerUuid))) return false;
            isBluff = true;
        }

        defender.getHand().remove(card);
        slot.setDefenseCard(card, isBluff);
        if (DurakMoveValidator.countUndefended(tableSlots) == 0) {
            phase = GamePhase.ATTACKING;
            passedPlayers.clear();
            if (!checkAutoFinishBout()) updateTurnStatus();
        } else {
            updateTurnStatus();
        }
        return true;
    }

    public BluffCheckResult inspectBluff(UUID inspectorUuid, int slotIndex) {
        if (defenderIndex < 0 || defenderIndex >= matchPlayers.size()) return BluffCheckResult.MISS;
        PlayerSeatState defender = matchPlayers.get(defenderIndex);
        BluffCheckResult result = bluffManager.inspectBluff(
                phase, matchPlayers, mainAttackerIndex, defenderIndex,
                tableSlots, inspectorUuid, slotIndex, session.getOrCreateStats(defender.getUuid()));
        if (result.caught()) {
            PlayerSeatState inspector = DurakMoveValidator.findPlayer(matchPlayers, inspectorUuid);
            phase = GamePhase.DEFENDING;
            passedPlayers.clear();
            setStatus("gui.durakmod.status.bluff_caught",
                    inspector != null ? inspector.getName() : "", defender.getName());
        }
        return result;
    }

    public boolean playTransferCard(UUID playerUuid, Card card) {
        if (phase != GamePhase.DEFENDING || card == null) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex) return false;
        PlayerSeatState oldDefender = matchPlayers.get(playerIdx);
        if (!oldDefender.isActive() || !oldDefender.getHand().contains(card) || !canCardTransfer(playerIdx, card)) return false;

        int nextDefIdx = DurakMoveValidator.findNextActiveIndex(matchPlayers, defenderIndex);
        oldDefender.getHand().remove(card);
        tableSlots.add(new TableSlot(card, playerUuid));
        boutAttackerOrder.add(playerUuid);
        mainAttackerIndex = defenderIndex;
        defenderIndex = nextDefIdx;
        passedPlayers.clear();
        phase = GamePhase.DEFENDING;
        setStatus("gui.durakmod.status.transferred", oldDefender.getName(), matchPlayers.get(defenderIndex).getName());
        return true;
    }

    public boolean declareTake(UUID playerUuid) {
        if (phase != GamePhase.DEFENDING) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex || DurakMoveValidator.countUndefended(tableSlots) <= 0) return false;
        phase = GamePhase.TAKING_THROW_IN;
        passedPlayers.clear();
        if (!checkAutoFinishBout()) {
            setStatus("gui.durakmod.status.taking_throw_in", matchPlayers.get(defenderIndex).getName(), "");
        }
        return true;
    }

    public boolean declareBitoOrPass(UUID playerUuid) {
        if ((phase != GamePhase.ATTACKING && phase != GamePhase.TAKING_THROW_IN) || tableSlots.isEmpty()) return false;
        int playerIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, playerUuid);
        if (playerIdx == -1 || playerIdx == defenderIndex) return false;
        PlayerSeatState player = matchPlayers.get(playerIdx);
        if (!player.isActive() || passedPlayers.contains(playerUuid)) return false;
        passedPlayers.add(playerUuid);
        if (!checkAutoFinishBout()) updateTurnStatus();
        return true;
    }

    public boolean drawCardFromDeck(UUID playerUuid) {
        if (phase != GamePhase.DRAWING) return false;
        boolean drew = drawManager.drawOne(playerUuid, deck, matchPlayers, HAND_REFILL_TARGET);
        if (drew && deck.isEmpty()) bottomTrumpCard = null;
        if (drawManager.advanceQueue(deck, matchPlayers, HAND_REFILL_TARGET)) {
            finalizeBoutAfterDrawing();
        } else {
            updateDrawingStatus();
        }
        return drew;
    }

    public boolean canCardAttack(int playerIdx, Card card) {
        return DurakMoveValidator.canCardAttack(
                phase, matchPlayers, mainAttackerIndex, defenderIndex,
                tableSlots, passedPlayers, getMaxBoutCards(), playerIdx, card);
    }

    public boolean canCardTransfer(int playerIdx, Card card) {
        return DurakMoveValidator.canCardTransfer(
                mode, phase, matchPlayers, defenderIndex, tableSlots, getMaxBoutCards(), playerIdx, card);
    }

    // ---- Bout Resolution & Match End ----

    private boolean checkAutoFinishBout() {
        DurakBoutResolver.AutoFinishOutcome outcome = boutResolver.checkAutoFinish(
                phase, matchPlayers, mainAttackerIndex, defenderIndex, tableSlots, passedPlayers, getMaxBoutCards());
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

    private void finishBout(boolean defenderTook) {
        discardCount += boutResolver.applyBoutFinish(defenderTook, matchPlayers.get(defenderIndex), tableSlots);
        firstBitoHappened = true;
        passedPlayers.clear();
        drawManager.setPendingBoutDefenderTook(defenderTook);
        if (deck.isEmpty()) {
            bottomTrumpCard = null;
            finalizeBoutAfterDrawing();
            return;
        }
        if (drawManager.buildQueue(matchPlayers, mainAttackerIndex, defenderIndex, boutAttackerOrder, HAND_REFILL_TARGET)) {
            phase = GamePhase.DRAWING;
            updateDrawingStatus();
        } else {
            finalizeBoutAfterDrawing();
        }
    }

    private void finalizeBoutAfterDrawing() {
        drawManager.clear();
        if (deck.isEmpty()) {
            bottomTrumpCard = null;
            for (PlayerSeatState ps : matchPlayers) {
                if (ps.isActive() && ps.getHand().isEmpty()) ps.setFinished(true);
            }
        }
        if (checkGameOver()) return;

        PlayerSeatState prevDefender = (defenderIndex >= 0 && defenderIndex < matchPlayers.size())
                ? matchPlayers.get(defenderIndex) : null;
        if (!drawManager.isPendingBoutDefenderTook() && prevDefender != null && prevDefender.isActive()) {
            mainAttackerIndex = defenderIndex;
        } else {
            mainAttackerIndex = DurakMoveValidator.findNextActiveIndex(matchPlayers, defenderIndex);
        }
        defenderIndex = DurakMoveValidator.findNextActiveIndex(matchPlayers, mainAttackerIndex);
        boutAttackerOrder.clear();
        passedPlayers.clear();
        phase = GamePhase.ATTACKING;
        updateTurnStatus();
    }

    private boolean checkGameOver() {
        List<PlayerSeatState> active = new ArrayList<>();
        for (PlayerSeatState ps : matchPlayers) {
            if (ps.isActive()) active.add(ps);
        }
        if (active.size() > 1) return false;

        phase = GamePhase.FINISHED;
        boutResolver.restoreFinalBoutCards(tableSlots);
        boutAttackerOrder.clear();
        passedPlayers.clear();
        drawManager.clear();

        if (active.isEmpty()) {
            draw = true;
            loserUuid = null;
            session.recordDraw(matchPlayers);
            setStatus("gui.durakmod.status.draw", "", "");
        } else {
            PlayerSeatState loser = active.get(0);
            draw = false;
            loserUuid = loser.getUuid();
            session.recordMatchLoss(matchPlayers, loser, deck.isEmpty(),
                    boutResolver.wasLastBoutDefenderTook(), boutResolver.getLastResolvedBoutSlots());
            if (session.isLastMatchEpoletsAwarded()) {
                setStatus("gui.durakmod.status.loser_epolets",
                        loser.getName(), EpoletRank.fromLevel(session.getLastMatchEpoletsLevel()).getDisplayName());
            } else {
                setStatus("gui.durakmod.status.loser", loser.getName(), "");
            }
        }
        return true;
    }

    // ---- Mid-Match Leave Handling (Pause + Bot Substitution Voting) ----

    private void handlePlayerLeftMidMatch(UUID leftUuid) {
        DurakPauseController.LeaveOutcome outcome = pauseController.onPlayerLeft(leftUuid, matchPlayers, phase);
        if (outcome == DurakPauseController.LeaveOutcome.IGNORED) return;
        if (outcome == DurakPauseController.LeaveOutcome.ALL_HUMANS_LEFT) {
            endPausedAsDraw();
            return;
        }
        phase = GamePhase.PAUSED;
        PlayerSeatState leaver = DurakMoveValidator.findPlayer(matchPlayers, leftUuid);
        setStatus("gui.durakmod.status.paused_player_left", leaver != null ? leaver.getName() : "", "");
    }

    public boolean voteReplaceWithBot(UUID voterUuid) {
        if (phase != GamePhase.PAUSED || !pauseController.hasPausedLeavers()) return false;
        int voterIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, voterUuid);
        if (!pauseController.canVoteReplace(phase, voterUuid, matchPlayers, voterIdx)) return false;
        if (pauseController.recordVoteAndCheckReady(voterUuid, matchPlayers)) {
            DurakPauseController.SubstitutionResult res = pauseController.substituteLeaversWithBots(
                    matchPlayers, boutAttackerOrder, passedPlayers, drawManager, session.getLastLoserUuid());
            session.setLastLoserUuid(res.updatedLastLoserUuid());
            phase = res.resumedPhase();
            if (phase == GamePhase.DRAWING) {
                if (drawManager.advanceQueue(deck, matchPlayers, HAND_REFILL_TARGET)) {
                    finalizeBoutAfterDrawing();
                } else {
                    updateDrawingStatus();
                }
            } else {
                updateTurnStatus();
            }
        }
        return true;
    }

    public boolean abortPausedMatch(UUID actorUuid) {
        if (phase != GamePhase.PAUSED) return false;
        if (!seating.canControlTable(actorUuid, matchPlayers)) return false;
        pauseController.resetMatchPauseState();
        boutAttackerOrder.clear();
        passedPlayers.clear();
        endPausedAsDraw();
        return true;
    }

    private void endPausedAsDraw() {
        phase = GamePhase.FINISHED;
        draw = true;
        loserUuid = null;
        session.setLastLoserUuid(null);
        tableSlots.clear();
        drawManager.clear();
        setStatus("gui.durakmod.status.draw", "", "");
    }

    // ---- Snapshot & Status ----

    public ClientGameSnapshot buildSnapshotFor(UUID viewerUuid) {
        return DurakSnapshotBuilder.build(
                viewerUuid, phase, mode, getHostUuid(),
                seating.getHumanSeated(), seating.getCurrentlySeated(), seating.getBotCount(),
                matchPlayers, trumpSuit, bottomTrumpCard, deck.size(), discardCount,
                firstBitoHappened, getMaxBoutCards(), tableSlots,
                mainAttackerIndex, defenderIndex, passedPlayers,
                getCurrentDrawerUuid(), getMainAttackerUuid(), getDefenderUuid(),
                loserUuid, draw, session.getRoundsPlayed(), session.getStatsMap(),
                pauseController, bluffManager,
                session.isLastMatchEpoletsAwarded(), session.getLastMatchEpoletsLevel(),
                statusKey, statusArg1, statusArg2);
    }

    private void updateDrawingStatus() {
        applyStatus(DurakBoutResolver.drawingStatus(matchPlayers, getCurrentDrawerUuid(), deck.size(), HAND_REFILL_TARGET));
    }

    private void updateTurnStatus() {
        if (!phase.isInMatch()) return;
        if (phase == GamePhase.DRAWING) {
            updateDrawingStatus();
            return;
        }
        applyStatus(DurakBoutResolver.turnStatus(phase, matchPlayers, mainAttackerIndex, defenderIndex, tableSlots));
    }

    private void applyStatus(DurakBoutResolver.StatusLine line) {
        if (line != null) setStatus(line.key(), line.arg1(), line.arg2());
    }

    private void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key;
        this.statusArg1 = arg1 == null ? "" : arg1;
        this.statusArg2 = arg2 == null ? "" : arg2;
    }
}
