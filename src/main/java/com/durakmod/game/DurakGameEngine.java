package com.durakmod.game;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Pure Java, server-authoritative game engine for classic Russian Durak (36-card deck).
 * Supports Podkidnoy and Perevodnoy modes, 2..6 players (humans + AI bots), manual card drawing,
 * session history & score, pause + bot substitution voting, epaulets (погоны), bluffing (ложное покрытие),
 * full edge cases, and anti-cheat snapshots.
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

    private static final String[] BOT_NAMES = {
            "Бот Стив", "Бот Алекс", "Бот Житель", "Бот Голем", "Бот Пиглин"
    };
    private static final UUID[] BOT_UUIDS = new UUID[MAX_BOTS];
    private static final UUID[] SUB_BOT_UUIDS = new UUID[MAX_PLAYERS];
    private static final Set<UUID> BOT_UUID_SET = new HashSet<>();

    static {
        for (int i = 0; i < MAX_BOTS; i++) {
            BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("durakmod:ai_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(BOT_UUIDS[i]);
        }
        for (int i = 0; i < MAX_PLAYERS; i++) {
            SUB_BOT_UUIDS[i] = UUID.nameUUIDFromBytes(("durakmod:sub_bot_" + (i + 1)).getBytes(StandardCharsets.UTF_8));
            BOT_UUID_SET.add(SUB_BOT_UUIDS[i]);
        }
    }

    private final Random random;

    private GamePhase phase = GamePhase.LOBBY;
    private GameMode mode = GameMode.PODKIDNOY;

    // Persisted across matches / world restarts
    private UUID lastLoserUuid;
    private int botCount = 0;
    private int roundsPlayed = 0;
    private final Map<UUID, PlayerSessionStats> sessionStats = new HashMap<>();

    // Live human players seated around the table (clockwise)
    private final List<SeatPlayerInfo> humanSeated = new ArrayList<>();
    // Combined effective seats (humanSeated + virtual AI bots, up to MAX_PLAYERS)
    private final List<SeatPlayerInfo> currentlySeated = new ArrayList<>();

    // Players participating in the current (or just-finished) match, in clockwise order
    private final List<PlayerSeatState> matchPlayers = new ArrayList<>();

    // Hidden server-only deck (index 0 = top to draw, last element = bottom trump card)
    private final List<Card> deck = new ArrayList<>();
    private Suit trumpSuit;
    private Card bottomTrumpCard; // Visible card under deck; null once deck is empty
    private int discardCount;

    private final List<TableSlot> tableSlots = new ArrayList<>();
    private final List<TableSlot> lastResolvedBoutSlots = new ArrayList<>();
    private boolean lastResolvedBoutDefenderTook = false;
    private boolean firstBitoHappened;
    private int mainAttackerIndex = -1;
    private int defenderIndex = -1;

    // Distinct player UUIDs who attacked / threw in / transferred in current bout, in order of participation
    private final LinkedHashSet<UUID> boutAttackerOrder = new LinkedHashSet<>();
    // Players who pressed Bito / Pass during current bout state
    private final Set<UUID> passedPlayers = new HashSet<>();

    // Manual draw queue after each bout (in strict classic Durak draw order, defender last)
    private final List<UUID> drawQueue = new ArrayList<>();
    private boolean pendingBoutDefenderTook = false;

    // Pause / bot substitution state
    private GamePhase phaseBeforePause = null;
    private final Set<UUID> pausedLeaverUuids = new LinkedHashSet<>();
    private final Set<UUID> replaceVotes = new HashSet<>();
    private int subBotCounter = 0;

    // Bluff event queue (consumed by BlockEntity to broadcast sound/highlight packet)
    private BluffCheckResult lastBluffCaughtEvent = null;

    // End-of-match state
    private UUID loserUuid;
    private boolean draw;
    private boolean lastMatchEpoletsAwarded = false;
    private int lastMatchEpoletsLevel = 0;

    // Localized status banner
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
        return uuid != null && BOT_UUID_SET.contains(uuid);
    }

    // ---- Persistence getters/setters ----

    public GameMode getMode() {
        return mode;
    }

    public void setMode(GameMode mode) {
        if (mode != null) {
            this.mode = mode;
        }
    }

    public UUID getLastLoserUuid() {
        return lastLoserUuid;
    }

    public void setLastLoserUuid(UUID lastLoserUuid) {
        this.lastLoserUuid = lastLoserUuid;
    }

    public int getRoundsPlayed() {
        return roundsPlayed;
    }

    public void setRoundsPlayed(int roundsPlayed) {
        this.roundsPlayed = Math.max(0, roundsPlayed);
    }

    public Map<UUID, PlayerSessionStats> getSessionStatsView() {
        return Collections.unmodifiableMap(sessionStats);
    }

    public PlayerSessionStats getOrCreateStats(UUID uuid) {
        return sessionStats.computeIfAbsent(uuid, k -> new PlayerSessionStats());
    }

    public void putSessionStats(UUID uuid, PlayerSessionStats stats) {
        if (uuid != null && stats != null) {
            sessionStats.put(uuid, stats);
        }
    }

    public void clearSessionStats() {
        sessionStats.clear();
        roundsPlayed = 0;
        lastLoserUuid = null;
        lastMatchEpoletsAwarded = false;
        lastMatchEpoletsLevel = 0;
    }

    public boolean isLastMatchEpoletsAwarded() {
        return lastMatchEpoletsAwarded;
    }

    public int getLastMatchEpoletsLevel() {
        return lastMatchEpoletsLevel;
    }

    public BluffCheckResult pollLastBluffCaught() {
        BluffCheckResult result = lastBluffCaughtEvent;
        lastBluffCaughtEvent = null;
        return result;
    }

    public int getBotCount() {
        return botCount;
    }

    public void setBotCount(int count) {
        this.botCount = Math.max(0, Math.min(MAX_BOTS, count));
        rebuildEffectiveSeated();
        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
        }
    }

    public GamePhase getPhase() {
        return phase;
    }

    public Suit getTrumpSuit() {
        return trumpSuit;
    }

    public Card getBottomTrumpCard() {
        return bottomTrumpCard;
    }

    public int getDeckCount() {
        return deck.size();
    }

    public int getDiscardCount() {
        return discardCount;
    }

    public boolean isFirstBitoHappened() {
        return firstBitoHappened;
    }

    public int getMaxBoutCards() {
        return firstBitoHappened ? STANDARD_BOUT_LIMIT : INITIAL_BOUT_LIMIT;
    }

    public UUID getLoserUuid() {
        return loserUuid;
    }

    public boolean isDraw() {
        return draw;
    }

    public boolean hasPassedThisBout(UUID uuid) {
        return passedPlayers.contains(uuid);
    }

    public UUID getCurrentDrawerUuid() {
        if (phase != GamePhase.DRAWING || drawQueue.isEmpty()) {
            return null;
        }
        return drawQueue.get(0);
    }

    public UUID getHostUuid() {
        if (!humanSeated.isEmpty()) {
            return humanSeated.get(0).uuid();
        }
        for (PlayerSeatState p : matchPlayers) {
            if (!p.isLeftTable() && !isBotUuid(p.getUuid())) {
                return p.getUuid();
            }
        }
        return null;
    }

    public UUID getMainAttackerUuid() {
        if (mainAttackerIndex >= 0 && mainAttackerIndex < matchPlayers.size()) {
            return matchPlayers.get(mainAttackerIndex).getUuid();
        }
        return null;
    }

    public UUID getDefenderUuid() {
        if (defenderIndex >= 0 && defenderIndex < matchPlayers.size()) {
            return matchPlayers.get(defenderIndex).getUuid();
        }
        return null;
    }

    public List<TableSlot> getTableSlotsView() {
        return Collections.unmodifiableList(tableSlots);
    }

    public List<PlayerSeatState> getMatchPlayersView() {
        return Collections.unmodifiableList(matchPlayers);
    }

    // ---- Bot Management & Execution ----

    public boolean addBot(UUID actorUuid) {
        if (phase != GamePhase.LOBBY && phase != GamePhase.FINISHED) {
            return false;
        }
        if (!Objects.equals(actorUuid, getHostUuid())) {
            return false;
        }
        int maxAllowedBots = Math.max(0, MAX_PLAYERS - humanSeated.size());
        if (botCount >= maxAllowedBots || botCount >= MAX_BOTS) {
            return false;
        }
        botCount++;
        rebuildEffectiveSeated();
        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
        }
        return true;
    }

    public boolean removeBot(UUID actorUuid) {
        if (phase != GamePhase.LOBBY && phase != GamePhase.FINISHED) {
            return false;
        }
        if (!Objects.equals(actorUuid, getHostUuid())) {
            return false;
        }
        if (botCount <= 0) {
            return false;
        }
        botCount--;
        rebuildEffectiveSeated();
        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
        }
        return true;
    }

    public boolean hasPendingBotMove() {
        return findNextBotDecision() != null;
    }

    public boolean tickBotStep() {
        BotMove next = findNextBotDecision();
        if (next == null) {
            return false;
        }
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

    private record BotMove(UUID botUuid, DurakBotAI.Decision decision) {
    }

    private BotMove findNextBotDecision() {
        if (!phase.isInMatch() || phase == GamePhase.PAUSED) {
            return null;
        }

        // Priority 0: Manual drawing phase
        if (phase == GamePhase.DRAWING) {
            UUID drawer = getCurrentDrawerUuid();
            if (drawer != null && isBotUuid(drawer)) {
                return new BotMove(drawer, DurakBotAI.Decision.DRAW);
            }
            return null;
        }

        // Priority 1: Defender bot during DEFENDING
        if (phase == GamePhase.DEFENDING && defenderIndex >= 0 && defenderIndex < matchPlayers.size()) {
            PlayerSeatState def = matchPlayers.get(defenderIndex);
            if (def.isActive() && isBotUuid(def.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(this, def.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(def.getUuid(), d);
                }
            }
        }

        // Priority 2: Main attacker bot during empty ATTACKING
        if (phase == GamePhase.ATTACKING && tableSlots.isEmpty()
                && mainAttackerIndex >= 0 && mainAttackerIndex < matchPlayers.size()) {
            PlayerSeatState atk = matchPlayers.get(mainAttackerIndex);
            if (atk.isActive() && isBotUuid(atk.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(this, atk.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(atk.getUuid(), d);
                }
            }
        }

        // Priority 3: Any active bot in clockwise order starting from mainAttackerIndex
        int n = matchPlayers.size();
        int start = mainAttackerIndex >= 0 ? mainAttackerIndex : 0;
        for (int offset = 0; offset < n; offset++) {
            PlayerSeatState ps = matchPlayers.get((start + offset) % n);
            if (ps.isActive() && isBotUuid(ps.getUuid())) {
                DurakBotAI.Decision d = DurakBotAI.decide(this, ps.getUuid());
                if (d.type() != DurakBotAI.DecisionType.NONE) {
                    return new BotMove(ps.getUuid(), d);
                }
            }
        }
        return null;
    }

    // ---- Seating synchronization ----

    public boolean syncSeatedPlayers(List<SeatPlayerInfo> seatedClockwise) {
        List<SeatPlayerInfo> clampedHumans = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (SeatPlayerInfo info : seatedClockwise) {
            if (info != null && info.uuid() != null && !isBotUuid(info.uuid()) && seen.add(info.uuid())) {
                clampedHumans.add(info);
                if (clampedHumans.size() >= MAX_PLAYERS) {
                    break;
                }
            }
        }

        boolean humansChanged = !humanSeated.equals(clampedHumans);
        humanSeated.clear();
        humanSeated.addAll(clampedHumans);

        int maxBotsAllowed = Math.max(0, MAX_PLAYERS - humanSeated.size());
        if (botCount > maxBotsAllowed) {
            botCount = maxBotsAllowed;
            humansChanged = true;
        }

        boolean effectiveChanged = rebuildEffectiveSeated();
        boolean changed = humansChanged || effectiveChanged;

        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
            return changed;
        }

        if (phase.isInMatch()) {
            Set<UUID> seatedHumanUuids = new HashSet<>();
            for (SeatPlayerInfo info : humanSeated) {
                seatedHumanUuids.add(info.uuid());
            }
            for (SeatPlayerInfo info : humanSeated) {
                PlayerSeatState ps = findMatchPlayer(info.uuid());
                if (ps != null) {
                    ps.setName(info.name());
                    if (ps.isLeftTable() && pausedLeaverUuids.remove(info.uuid())) {
                        ps.setLeftTable(false);
                        changed = true;
                    }
                }
            }
            if (phase == GamePhase.PAUSED && pausedLeaverUuids.isEmpty() && phaseBeforePause != null) {
                phase = phaseBeforePause;
                phaseBeforePause = null;
                replaceVotes.clear();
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
                if (!phase.isInMatch()) {
                    break;
                }
            }
        }

        return changed;
    }

    private boolean rebuildEffectiveSeated() {
        List<SeatPlayerInfo> next = new ArrayList<>(humanSeated);
        int effectiveBots = Math.min(botCount, Math.max(0, MAX_PLAYERS - next.size()));
        for (int i = 0; i < effectiveBots; i++) {
            next.add(new SeatPlayerInfo(BOT_UUIDS[i], BOT_NAMES[i]));
        }
        boolean changed = !currentlySeated.equals(next);
        currentlySeated.clear();
        currentlySeated.addAll(next);
        return changed;
    }

    private void syncLobbyMatchPlayers() {
        matchPlayers.clear();
        for (SeatPlayerInfo info : currentlySeated) {
            matchPlayers.add(new PlayerSeatState(info.uuid(), info.name()));
        }
        updateLobbyStatus();
    }

    public boolean notifyPlayerLeft(UUID playerUuid) {
        if (isBotUuid(playerUuid)) {
            return false;
        }
        boolean removed = humanSeated.removeIf(p -> p.uuid().equals(playerUuid));
        rebuildEffectiveSeated();
        if (phase == GamePhase.LOBBY) {
            syncLobbyMatchPlayers();
            return removed;
        }
        if (phase.isInMatch()) {
            PlayerSeatState ps = findMatchPlayer(playerUuid);
            if (ps != null && !ps.isLeftTable()) {
                handlePlayerLeftMidMatch(playerUuid);
                return true;
            }
        }
        return removed;
    }

    private void updateLobbyStatus() {
        if (currentlySeated.size() < MIN_PLAYERS) {
            setStatus("gui.durakmod.status.lobby_need_players", String.valueOf(currentlySeated.size()), String.valueOf(MIN_PLAYERS));
        } else {
            String hostName = !humanSeated.isEmpty() ? humanSeated.get(0).name() : currentlySeated.get(0).name();
            setStatus("gui.durakmod.status.lobby_ready", hostName, "");
        }
    }

    // ---- Lobby & Match Lifecycle Actions ----

    public boolean toggleMode(UUID actorUuid) {
        if (phase != GamePhase.LOBBY) {
            return false;
        }
        if (!Objects.equals(actorUuid, getHostUuid())) {
            return false;
        }
        mode = mode.toggled();
        return true;
    }

    public boolean startGame(UUID actorUuid) {
        return startGameWithDeck(actorUuid, null);
    }

    public boolean startNewSession(UUID actorUuid) {
        return startNewSessionWithDeck(actorUuid, null);
    }

    public boolean startNewSessionWithDeck(UUID actorUuid, List<Card> customDeck) {
        if (phase != GamePhase.LOBBY && phase != GamePhase.FINISHED) {
            return false;
        }
        if (!Objects.equals(actorUuid, getHostUuid())) {
            return false;
        }
        clearSessionStats();
        return startGameWithDeck(actorUuid, customDeck);
    }

    public boolean continueSession(UUID actorUuid) {
        return continueSessionWithDeck(actorUuid, null);
    }

    public boolean continueSessionWithDeck(UUID actorUuid, List<Card> customDeck) {
        return startGameWithDeck(actorUuid, customDeck);
    }

    public boolean startGameWithDeck(UUID actorUuid, List<Card> customDeck) {
        if (phase != GamePhase.LOBBY && phase != GamePhase.FINISHED) {
            return false;
        }
        if (!Objects.equals(actorUuid, getHostUuid())) {
            return false;
        }
        rebuildEffectiveSeated();
        if (currentlySeated.size() < MIN_PLAYERS || currentlySeated.size() > MAX_PLAYERS) {
            return false;
        }

        matchPlayers.clear();
        for (SeatPlayerInfo info : currentlySeated) {
            matchPlayers.add(new PlayerSeatState(info.uuid(), info.name()));
        }

        deck.clear();
        if (customDeck != null) {
            if (customDeck.size() != Card.TOTAL_CARDS) {
                throw new IllegalArgumentException("Custom deck must contain exactly 36 cards");
            }
            deck.addAll(customDeck);
        } else {
            for (Suit s : Suit.values()) {
                for (Rank r : Rank.values()) {
                    deck.add(new Card(s, r));
                }
            }
            Collections.shuffle(deck, random);
        }

        tableSlots.clear();
        lastResolvedBoutSlots.clear();
        lastResolvedBoutDefenderTook = false;
        boutAttackerOrder.clear();
        passedPlayers.clear();
        drawQueue.clear();
        pendingBoutDefenderTook = false;
        phaseBeforePause = null;
        pausedLeaverUuids.clear();
        replaceVotes.clear();
        lastBluffCaughtEvent = null;
        discardCount = 0;
        firstBitoHappened = false;
        loserUuid = null;
        draw = false;
        lastMatchEpoletsAwarded = false;
        lastMatchEpoletsLevel = 0;
        roundsPlayed++;

        // Deal 6 cards to each player (round-robin)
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

        determineFirstTurn(trumpReferenceCard);

        phase = GamePhase.ATTACKING;
        updateTurnStatus();
        return true;
    }

    public boolean returnToLobby(UUID actorUuid) {
        if (phase != GamePhase.FINISHED) {
            return false;
        }
        UUID host = getHostUuid();
        if (host != null && !Objects.equals(actorUuid, host)) {
            return false;
        }
        phase = GamePhase.LOBBY;
        tableSlots.clear();
        lastResolvedBoutSlots.clear();
        lastResolvedBoutDefenderTook = false;
        deck.clear();
        boutAttackerOrder.clear();
        passedPlayers.clear();
        drawQueue.clear();
        pendingBoutDefenderTook = false;
        phaseBeforePause = null;
        pausedLeaverUuids.clear();
        replaceVotes.clear();
        lastBluffCaughtEvent = null;
        bottomTrumpCard = null;
        trumpSuit = null;
        discardCount = 0;
        mainAttackerIndex = -1;
        defenderIndex = -1;
        loserUuid = null;
        draw = false;
        lastMatchEpoletsAwarded = false;
        lastMatchEpoletsLevel = 0;

        rebuildEffectiveSeated();
        syncLobbyMatchPlayers();
        return true;
    }

    private void determineFirstTurn(Card trumpReferenceCard) {
        int n = matchPlayers.size();

        if (lastLoserUuid != null) {
            int loserIdx = findMatchPlayerIndex(lastLoserUuid);
            if (loserIdx != -1) {
                defenderIndex = loserIdx;
                mainAttackerIndex = (loserIdx - 1 + n) % n;
                return;
            }
        }

        boolean pickHighest = trumpReferenceCard.rank().isSixToTen();
        int chosenIdx = -1;
        int bestRankValue = pickHighest ? Integer.MIN_VALUE : Integer.MAX_VALUE;

        for (int i = 0; i < n; i++) {
            for (Card c : matchPlayers.get(i).getHand()) {
                if (c.suit() == trumpSuit) {
                    int val = c.rank().getValue();
                    if ((pickHighest && val > bestRankValue) || (!pickHighest && val < bestRankValue)) {
                        bestRankValue = val;
                        chosenIdx = i;
                    }
                }
            }
        }

        if (chosenIdx == -1) {
            chosenIdx = random.nextInt(n);
        }

        mainAttackerIndex = chosenIdx;
        defenderIndex = findNextActiveIndex(mainAttackerIndex);
    }

    // ---- Core Gameplay Actions ----

    public boolean playAttackCard(UUID playerUuid, Card card) {
        if (!phase.isInMatch() || phase == GamePhase.DRAWING || phase == GamePhase.PAUSED || card == null) {
            return false;
        }
        int playerIdx = findMatchPlayerIndex(playerUuid);
        if (playerIdx == -1) {
            return false;
        }
        PlayerSeatState player = matchPlayers.get(playerIdx);
        if (!player.isActive() || !player.getHand().contains(card)) {
            return false;
        }
        if (!canCardAttack(playerIdx, card)) {
            return false;
        }

        player.getHand().remove(card);
        tableSlots.add(new TableSlot(card, playerUuid));
        boutAttackerOrder.add(playerUuid);

        if (phase == GamePhase.TAKING_THROW_IN) {
            passedPlayers.clear();
            checkAutoFinishBout();
        } else {
            passedPlayers.clear();
            phase = GamePhase.DEFENDING;
            updateTurnStatus();
        }
        return true;
    }

    public boolean playDefendCard(UUID playerUuid, Card card, int targetSlotIndex) {
        if (phase != GamePhase.DEFENDING || card == null) {
            return false;
        }
        int playerIdx = findMatchPlayerIndex(playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex) {
            return false;
        }
        PlayerSeatState defender = matchPlayers.get(playerIdx);
        if (!defender.isActive() || !defender.getHand().contains(card)) {
            return false;
        }
        if (targetSlotIndex < 0 || targetSlotIndex >= tableSlots.size()) {
            return false;
        }
        TableSlot slot = tableSlots.get(targetSlotIndex);
        if (slot.isDefended()) {
            return false;
        }

        boolean legal = card.canBeat(slot.getAttackCard(), trumpSuit);
        boolean isBluff = false;
        if (!legal) {
            if (isBotUuid(playerUuid) || getOrCreateStats(playerUuid).hasBluffedThisGame()) {
                return false;
            }
            isBluff = true;
        }

        defender.getHand().remove(card);
        slot.setDefenseCard(card, isBluff);

        if (getUndefendedCount() == 0) {
            phase = GamePhase.ATTACKING;
            passedPlayers.clear();
            if (!checkAutoFinishBout()) {
                updateTurnStatus();
            }
        } else {
            updateTurnStatus();
        }
        return true;
    }

    /**
     * Checks a defended table slot for a bluff ("Ложное покрытие").
     * Only active non-defending players can inspect.
     */
    public BluffCheckResult inspectBluff(UUID inspectorUuid, int slotIndex) {
        if (phase != GamePhase.ATTACKING && phase != GamePhase.DEFENDING && phase != GamePhase.TAKING_THROW_IN) {
            return BluffCheckResult.MISS;
        }
        int inspectorIdx = findMatchPlayerIndex(inspectorUuid);
        if (inspectorIdx == -1 || inspectorIdx != mainAttackerIndex) {
            return BluffCheckResult.MISS;
        }
        PlayerSeatState inspector = matchPlayers.get(inspectorIdx);
        if (!inspector.isActive()) {
            return BluffCheckResult.MISS;
        }
        if (slotIndex < 0 || slotIndex >= tableSlots.size()) {
            return BluffCheckResult.MISS;
        }
        TableSlot slot = tableSlots.get(slotIndex);
        if (!slot.isDefended() || !slot.isBluffed()) {
            return BluffCheckResult.MISS;
        }

        PlayerSeatState defender = matchPlayers.get(defenderIndex);
        getOrCreateStats(defender.getUuid()).setHasBluffedThisGame(true);
        Card falseCard = slot.removeDefenseCard();
        defender.getHand().add(falseCard);
        phase = GamePhase.DEFENDING;
        passedPlayers.clear();
        setStatus("gui.durakmod.status.bluff_caught", inspector.getName(), defender.getName());
        BluffCheckResult result = new BluffCheckResult(true, slotIndex, defender.getUuid());
        lastBluffCaughtEvent = result;
        return result;
    }

    public boolean playTransferCard(UUID playerUuid, Card card) {
        if (phase != GamePhase.DEFENDING || card == null) {
            return false;
        }
        int playerIdx = findMatchPlayerIndex(playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex) {
            return false;
        }
        PlayerSeatState oldDefender = matchPlayers.get(playerIdx);
        if (!oldDefender.isActive() || !oldDefender.getHand().contains(card)) {
            return false;
        }
        if (!canCardTransfer(playerIdx, card)) {
            return false;
        }

        int nextDefIdx = findNextActiveIndex(defenderIndex);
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
        if (phase != GamePhase.DEFENDING) {
            return false;
        }
        int playerIdx = findMatchPlayerIndex(playerUuid);
        if (playerIdx == -1 || playerIdx != defenderIndex) {
            return false;
        }
        if (getUndefendedCount() <= 0) {
            return false;
        }

        phase = GamePhase.TAKING_THROW_IN;
        passedPlayers.clear();
        if (!checkAutoFinishBout()) {
            setStatus("gui.durakmod.status.taking_throw_in", matchPlayers.get(defenderIndex).getName(), "");
        }
        return true;
    }

    public boolean declareBitoOrPass(UUID playerUuid) {
        if (phase != GamePhase.ATTACKING && phase != GamePhase.TAKING_THROW_IN) {
            return false;
        }
        if (tableSlots.isEmpty()) {
            return false;
        }
        int playerIdx = findMatchPlayerIndex(playerUuid);
        if (playerIdx == -1 || playerIdx == defenderIndex) {
            return false;
        }
        PlayerSeatState player = matchPlayers.get(playerIdx);
        if (!player.isActive()) {
            return false;
        }
        if (passedPlayers.contains(playerUuid)) {
            return false;
        }

        passedPlayers.add(playerUuid);
        if (!checkAutoFinishBout()) {
            updateTurnStatus();
        }
        return true;
    }

    /**
     * Manual card draw: the current player in drawQueue pulls ONE card from the top of the deck.
     */
    public boolean drawCardFromDeck(UUID playerUuid) {
        if (phase != GamePhase.DRAWING || deck.isEmpty() || drawQueue.isEmpty()) {
            return false;
        }
        if (!Objects.equals(drawQueue.get(0), playerUuid)) {
            return false;
        }
        PlayerSeatState drawer = findMatchPlayer(playerUuid);
        if (drawer == null || !drawer.isActive() || drawer.getHand().size() >= HAND_REFILL_TARGET) {
            advanceDrawQueue();
            return false;
        }

        drawer.getHand().add(deck.remove(0));
        if (deck.isEmpty()) {
            bottomTrumpCard = null;
        }

        advanceDrawQueue();
        return true;
    }

    // ---- Legality Checks ----

    public boolean canCardAttack(int playerIdx, Card card) {
        if (playerIdx < 0 || playerIdx >= matchPlayers.size() || playerIdx == defenderIndex) {
            return false;
        }
        PlayerSeatState player = matchPlayers.get(playerIdx);
        if (!player.isActive() || !player.getHand().contains(card)) {
            return false;
        }
        PlayerSeatState defender = matchPlayers.get(defenderIndex);

        if (tableSlots.isEmpty()) {
            return phase == GamePhase.ATTACKING && playerIdx == mainAttackerIndex && !defender.getHand().isEmpty();
        }

        if (phase != GamePhase.ATTACKING && phase != GamePhase.DEFENDING && phase != GamePhase.TAKING_THROW_IN) {
            return false;
        }
        if (passedPlayers.contains(player.getUuid())) {
            return false;
        }
        if (tableSlots.size() >= getMaxBoutCards()) {
            return false;
        }
        if (getUndefendedCount() >= defender.getHand().size()) {
            return false;
        }

        return isRankOnTable(card.rank());
    }

    public boolean canCardTransfer(int playerIdx, Card card) {
        if (mode != GameMode.PEREVODNOY || phase != GamePhase.DEFENDING) {
            return false;
        }
        if (playerIdx != defenderIndex || tableSlots.isEmpty()) {
            return false;
        }
        PlayerSeatState defender = matchPlayers.get(playerIdx);
        if (!defender.isActive() || !defender.getHand().contains(card)) {
            return false;
        }
        for (TableSlot slot : tableSlots) {
            if (slot.isDefended()) {
                return false;
            }
        }
        if (tableSlots.size() + 1 > getMaxBoutCards()) {
            return false;
        }
        Rank tableRank = tableSlots.get(0).getAttackCard().rank();
        if (card.rank() != tableRank) {
            return false;
        }
        int nextDefIdx = findNextActiveIndex(defenderIndex);
        if (nextDefIdx == -1 || nextDefIdx == defenderIndex) {
            return false;
        }
        PlayerSeatState nextDefender = matchPlayers.get(nextDefIdx);
        return nextDefender.getHand().size() >= tableSlots.size() + 1;
    }

    private boolean isRankOnTable(Rank rank) {
        for (TableSlot slot : tableSlots) {
            if (slot.getAttackCard().rank() == rank) {
                return true;
            }
            if (slot.getDefenseCard() != null && slot.getDefenseCard().rank() == rank) {
                return true;
            }
        }
        return false;
    }

    private int getUndefendedCount() {
        int count = 0;
        for (TableSlot slot : tableSlots) {
            if (!slot.isDefended()) {
                count++;
            }
        }
        return count;
    }

    // ---- Bout Resolution & Manual Draw Phase ----

    private boolean hasBluffedSlotOnTable() {
        for (TableSlot slot : tableSlots) {
            if (slot.isBluffed()) {
                return true;
            }
        }
        return false;
    }

    private boolean checkAutoFinishBout() {
        if (tableSlots.isEmpty()) {
            return false;
        }
        PlayerSeatState defender = matchPlayers.get(defenderIndex);

        if (phase == GamePhase.ATTACKING && getUndefendedCount() == 0) {
            boolean bluffedOnTable = hasBluffedSlotOnTable();
            boolean limitHit = !bluffedOnTable && tableSlots.size() >= getMaxBoutCards();
            boolean defenderEmpty = !bluffedOnTable && defender.getHand().isEmpty();
            boolean allAttackersDone = allActiveNonDefendersDone();
            if (limitHit || defenderEmpty || allAttackersDone) {
                finishBout(false);
                return true;
            }
        } else if (phase == GamePhase.TAKING_THROW_IN) {
            boolean limitHit = tableSlots.size() >= getMaxBoutCards();
            boolean defenderHandLimitHit = getUndefendedCount() >= defender.getHand().size();
            boolean allAttackersDone = allActiveNonDefendersDone();
            if (limitHit || defenderHandLimitHit || allAttackersDone) {
                finishBout(true);
                return true;
            }
        }
        return false;
    }

    private boolean allActiveNonDefendersDone() {
        boolean bluffedOnTable = hasBluffedSlotOnTable();
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (i == defenderIndex) {
                continue;
            }
            PlayerSeatState ps = matchPlayers.get(i);
            if (!ps.isActive() || passedPlayers.contains(ps.getUuid())) {
                continue;
            }
            if (!ps.getHand().isEmpty() || (bluffedOnTable && i == mainAttackerIndex)) {
                return false;
            }
        }
        return true;
    }

    private void finishBout(boolean defenderTook) {
        PlayerSeatState defender = matchPlayers.get(defenderIndex);

        // Remember final bout cards so they stay visible if this bout ends the match.
        lastResolvedBoutSlots.clear();
        for (TableSlot slot : tableSlots) {
            TableSlot copy = new TableSlot(slot.getAttackCard(), slot.getAttackerUuid());
            if (slot.getDefenseCard() != null) {
                copy.setDefenseCard(slot.getDefenseCard(), false);
            }
            lastResolvedBoutSlots.add(copy);
        }
        lastResolvedBoutDefenderTook = defenderTook;

        if (defenderTook) {
            for (TableSlot slot : tableSlots) {
                defender.getHand().add(slot.getAttackCard());
                if (slot.getDefenseCard() != null) {
                    defender.getHand().add(slot.getDefenseCard());
                }
            }
        } else {
            for (TableSlot slot : tableSlots) {
                discardCount++;
                if (slot.getDefenseCard() != null) {
                    discardCount++;
                }
            }
            firstBitoHappened = true;
        }
        tableSlots.clear();
        passedPlayers.clear();

        pendingBoutDefenderTook = defenderTook;
        beginManualDrawPhase();
    }

    private void beginManualDrawPhase() {
        drawQueue.clear();
        if (deck.isEmpty()) {
            bottomTrumpCard = null;
            finalizeBoutAfterDrawing();
            return;
        }

        // Exact classic draw order:
        // 1) Main attacker and throw-in/transfer participants in order of participation (excluding current defender)
        // 2) Remaining active players clockwise starting from mainAttackerIndex (excluding current defender)
        // 3) Current defender ALWAYS last (even after transfers!)
        Set<UUID> added = new HashSet<>();
        UUID defenderUuid = (defenderIndex >= 0 && defenderIndex < matchPlayers.size())
                ? matchPlayers.get(defenderIndex).getUuid()
                : null;

        for (UUID attackerId : boutAttackerOrder) {
            if (!Objects.equals(attackerId, defenderUuid)) {
                PlayerSeatState ps = findMatchPlayer(attackerId);
                if (ps != null && ps.isActive() && ps.getHand().size() < HAND_REFILL_TARGET && added.add(ps.getUuid())) {
                    drawQueue.add(ps.getUuid());
                }
            }
        }

        int n = matchPlayers.size();
        int start = mainAttackerIndex >= 0 ? mainAttackerIndex : 0;
        for (int offset = 0; offset < n; offset++) {
            int idx = (start + offset) % n;
            PlayerSeatState ps = matchPlayers.get(idx);
            if (!Objects.equals(ps.getUuid(), defenderUuid)
                    && ps.isActive()
                    && ps.getHand().size() < HAND_REFILL_TARGET
                    && added.add(ps.getUuid())) {
                drawQueue.add(ps.getUuid());
            }
        }

        if (defenderUuid != null) {
            PlayerSeatState defender = matchPlayers.get(defenderIndex);
            if (defender.isActive() && defender.getHand().size() < HAND_REFILL_TARGET && added.add(defender.getUuid())) {
                drawQueue.add(defender.getUuid());
            }
        }

        if (drawQueue.isEmpty()) {
            finalizeBoutAfterDrawing();
        } else {
            phase = GamePhase.DRAWING;
            updateDrawingStatus();
        }
    }

    private void advanceDrawQueue() {
        while (!drawQueue.isEmpty()) {
            PlayerSeatState head = findMatchPlayer(drawQueue.get(0));
            if (head == null || !head.isActive() || head.getHand().size() >= HAND_REFILL_TARGET) {
                drawQueue.remove(0);
            } else {
                break;
            }
        }

        if (deck.isEmpty() || drawQueue.isEmpty()) {
            if (deck.isEmpty()) {
                bottomTrumpCard = null;
            }
            finalizeBoutAfterDrawing();
        } else {
            updateDrawingStatus();
        }
    }

    private void finalizeBoutAfterDrawing() {
        drawQueue.clear();

        if (deck.isEmpty()) {
            bottomTrumpCard = null;
            for (PlayerSeatState ps : matchPlayers) {
                if (ps.isActive() && ps.getHand().isEmpty()) {
                    ps.setFinished(true);
                }
            }
        }

        if (checkGameOver()) {
            return;
        }

        PlayerSeatState prevDefender = (defenderIndex >= 0 && defenderIndex < matchPlayers.size())
                ? matchPlayers.get(defenderIndex)
                : null;
        if (!pendingBoutDefenderTook && prevDefender != null && prevDefender.isActive()) {
            mainAttackerIndex = defenderIndex;
        } else {
            mainAttackerIndex = findNextActiveIndex(defenderIndex);
        }
        defenderIndex = findNextActiveIndex(mainAttackerIndex);

        boutAttackerOrder.clear();
        passedPlayers.clear();
        phase = GamePhase.ATTACKING;
        updateTurnStatus();
    }

    private boolean checkGameOver() {
        List<PlayerSeatState> active = new ArrayList<>();
        for (PlayerSeatState ps : matchPlayers) {
            if (ps.isActive()) {
                active.add(ps);
            }
        }

        if (active.isEmpty()) {
            phase = GamePhase.FINISHED;
            draw = true;
            loserUuid = null;
            lastLoserUuid = null;
            for (PlayerSeatState ps : matchPlayers) {
                getOrCreateStats(ps.getUuid()).incrementDraws();
            }
            restoreFinalBoutCards();
            boutAttackerOrder.clear();
            passedPlayers.clear();
            drawQueue.clear();
            setStatus("gui.durakmod.status.draw", "", "");
            return true;
        }

        if (active.size() == 1) {
            PlayerSeatState loser = active.get(0);
            phase = GamePhase.FINISHED;
            draw = false;
            loserUuid = loser.getUuid();
            lastLoserUuid = loser.getUuid();
            for (PlayerSeatState ps : matchPlayers) {
                if (ps.getUuid().equals(loserUuid)) {
                    getOrCreateStats(ps.getUuid()).incrementLosses();
                } else {
                    getOrCreateStats(ps.getUuid()).incrementWins();
                }
            }
            checkAwardEpolets(loser);
            restoreFinalBoutCards();
            boutAttackerOrder.clear();
            passedPlayers.clear();
            drawQueue.clear();
            if (lastMatchEpoletsAwarded) {
                setStatus("gui.durakmod.status.loser_epolets", loser.getName(), EpoletRank.fromLevel(lastMatchEpoletsLevel).getDisplayName());
            } else {
                setStatus("gui.durakmod.status.loser", loser.getName(), "");
            }
            return true;
        }

        return false;
    }

    private void restoreFinalBoutCards() {
        tableSlots.clear();
        tableSlots.addAll(lastResolvedBoutSlots);
    }

    private void checkAwardEpolets(PlayerSeatState loser) {
        if (!deck.isEmpty() || !lastResolvedBoutDefenderTook || lastResolvedBoutSlots.isEmpty()) {
            return;
        }
        PlayerSessionStats loserStats = getOrCreateStats(loser.getUuid());
        if (loserStats.getEpoletLevel() >= EpoletRank.MAX_LEVEL) {
            return;
        }
        Rank targetRank = EpoletRank.fromLevel(loserStats.getEpoletLevel()).getNextTargetRank();
        if (targetRank == null) {
            return;
        }
        List<Rank> undefendedRanks = new ArrayList<>();
        for (TableSlot slot : lastResolvedBoutSlots) {
            if (!slot.isDefended()) {
                undefendedRanks.add(slot.getAttackCard().rank());
            }
        }
        if (undefendedRanks.size() < 2) {
            return;
        }
        for (Rank r : undefendedRanks) {
            if (r != targetRank) {
                return;
            }
        }
        lastMatchEpoletsLevel = loserStats.awardNextEpolet();
        lastMatchEpoletsAwarded = true;
    }

    // ---- Mid-Match Leave Handling (Pause + Bot Substitution Voting) ----

    private void handlePlayerLeftMidMatch(UUID leftUuid) {
        int leftIdx = findMatchPlayerIndex(leftUuid);
        if (leftIdx == -1) {
            return;
        }
        PlayerSeatState leaver = matchPlayers.get(leftIdx);
        if (leaver.isLeftTable()) {
            return;
        }

        leaver.setLeftTable(true);
        pausedLeaverUuids.add(leftUuid);

        int presentHumans = countPresentHumans();
        if (presentHumans == 0) {
            phase = GamePhase.FINISHED;
            draw = true;
            loserUuid = null;
            lastLoserUuid = null;
            phaseBeforePause = null;
            pausedLeaverUuids.clear();
            replaceVotes.clear();
            tableSlots.clear();
            drawQueue.clear();
            setStatus("gui.durakmod.status.draw", "", "");
            return;
        }

        if (phase != GamePhase.PAUSED) {
            phaseBeforePause = phase;
            replaceVotes.clear();
            phase = GamePhase.PAUSED;
        }
        setStatus("gui.durakmod.status.paused_player_left", leaver.getName(), "");
    }

    private int countPresentHumans() {
        int count = 0;
        for (PlayerSeatState ps : matchPlayers) {
            if (!isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                count++;
            }
        }
        return count;
    }

    private int getReplaceVotesNeeded() {
        int humans = countPresentHumans();
        return humans <= 0 ? 1 : (humans / 2) + 1;
    }

    public boolean voteReplaceWithBot(UUID voterUuid) {
        if (phase != GamePhase.PAUSED || pausedLeaverUuids.isEmpty()) {
            return false;
        }
        int voterIdx = findMatchPlayerIndex(voterUuid);
        if (voterIdx == -1) {
            return false;
        }
        PlayerSeatState voter = matchPlayers.get(voterIdx);
        if (isBotUuid(voterUuid) || voter.isLeftTable()) {
            return false;
        }
        replaceVotes.add(voterUuid);

        if (replaceVotes.size() >= getReplaceVotesNeeded()) {
            substitutePausedLeaversWithBots();
        }
        return true;
    }

    private void substitutePausedLeaversWithBots() {
        for (UUID leaverId : new ArrayList<>(pausedLeaverUuids)) {
            int idx = findMatchPlayerIndex(leaverId);
            if (idx == -1) {
                continue;
            }
            PlayerSeatState oldPlayer = matchPlayers.get(idx);
            UUID botId = SUB_BOT_UUIDS[subBotCounter % SUB_BOT_UUIDS.length];
            subBotCounter++;
            String botName = "Бот (" + oldPlayer.getName() + ")";
            PlayerSeatState botReplacement = new PlayerSeatState(botId, botName);
            botReplacement.getHand().addAll(oldPlayer.getHand());
            botReplacement.setFinished(oldPlayer.isFinished());
            botReplacement.setLeftTable(false);
            matchPlayers.set(idx, botReplacement);

            // Remap UUID references in bout tracking & draw queue
            if (boutAttackerOrder.contains(leaverId)) {
                List<UUID> remapped = new ArrayList<>();
                for (UUID u : boutAttackerOrder) {
                    remapped.add(u.equals(leaverId) ? botId : u);
                }
                boutAttackerOrder.clear();
                boutAttackerOrder.addAll(remapped);
            }
            if (passedPlayers.remove(leaverId)) {
                passedPlayers.add(botId);
            }
            for (int i = 0; i < drawQueue.size(); i++) {
                if (drawQueue.get(i).equals(leaverId)) {
                    drawQueue.set(i, botId);
                }
            }
            if (Objects.equals(lastLoserUuid, leaverId)) {
                lastLoserUuid = botId;
            }
        }
        pausedLeaverUuids.clear();
        replaceVotes.clear();
        phase = phaseBeforePause != null ? phaseBeforePause : GamePhase.ATTACKING;
        phaseBeforePause = null;
        if (phase == GamePhase.DRAWING) {
            advanceDrawQueue();
        } else {
            updateTurnStatus();
        }
    }

    public boolean abortPausedMatch(UUID actorUuid) {
        if (phase != GamePhase.PAUSED) {
            return false;
        }
        UUID host = getHostUuid();
        if (host != null && !Objects.equals(actorUuid, host)) {
            return false;
        }
        phase = GamePhase.FINISHED;
        draw = true;
        loserUuid = null;
        lastLoserUuid = null;
        phaseBeforePause = null;
        pausedLeaverUuids.clear();
        replaceVotes.clear();
        tableSlots.clear();
        boutAttackerOrder.clear();
        passedPlayers.clear();
        drawQueue.clear();
        setStatus("gui.durakmod.status.draw", "", "");
        return true;
    }

    // ---- Snapshot Generation (Anti-Cheat, Zero Gameplay Hints) ----

    public ClientGameSnapshot buildSnapshotFor(UUID viewerUuid) {
        UUID hostUuid = getHostUuid();
        int viewerMatchIdx = findMatchPlayerIndex(viewerUuid);
        boolean seatedNow = humanSeated.stream().anyMatch(p -> p.uuid().equals(viewerUuid));
        boolean spectator = phase.isInMatch()
                ? (viewerMatchIdx == -1 || matchPlayers.get(viewerMatchIdx).isLeftTable())
                : !seatedNow;

        List<Card> mySortedHand = new ArrayList<>();
        if (viewerMatchIdx != -1 && phase.isInMatch()) {
            PlayerSeatState viewer = matchPlayers.get(viewerMatchIdx);
            if (!viewer.isLeftTable()) {
                mySortedHand.addAll(viewer.getHand());
                mySortedHand.sort(Card.handDisplayComparator(trumpSuit));
            }
        }

        List<ClientGameSnapshot.TableSlotView> slotViews = new ArrayList<>(tableSlots.size());
        for (TableSlot slot : tableSlots) {
            slotViews.add(new ClientGameSnapshot.TableSlotView(slot.getAttackCard(), slot.getDefenseCard()));
        }

        List<ClientGameSnapshot.PlayerPublicInfo> publicPlayers = new ArrayList<>(matchPlayers.size());
        for (int i = 0; i < matchPlayers.size(); i++) {
            PlayerSeatState ps = matchPlayers.get(i);
            boolean isHost = Objects.equals(ps.getUuid(), hostUuid);
            boolean isBot = isBotUuid(ps.getUuid());
            boolean isMainAttacker = phase.isInMatch() && phase != GamePhase.DRAWING && phase != GamePhase.PAUSED && i == mainAttackerIndex;
            boolean isDefender = phase.isInMatch() && phase != GamePhase.DRAWING && phase != GamePhase.PAUSED && i == defenderIndex;
            boolean passed = phase.isInMatch() && passedPlayers.contains(ps.getUuid());
            PlayerSessionStats st = sessionStats.get(ps.getUuid());
            publicPlayers.add(new ClientGameSnapshot.PlayerPublicInfo(
                    ps.getUuid(),
                    ps.getName(),
                    ps.getHand().size(),
                    isHost,
                    isBot,
                    isMainAttacker,
                    isDefender,
                    passed,
                    ps.isFinished(),
                    ps.isLeftTable(),
                    st != null ? st.getWins() : 0,
                    st != null ? st.getLosses() : 0,
                    st != null ? st.getEpoletLevel() : 0
            ));
        }

        boolean isHost = Objects.equals(viewerUuid, hostUuid);
        boolean canStartGame = phase == GamePhase.LOBBY && isHost
                && currentlySeated.size() >= MIN_PLAYERS && currentlySeated.size() <= MAX_PLAYERS;
        boolean canToggleMode = phase == GamePhase.LOBBY && isHost;
        int maxBotsAllowed = Math.min(MAX_BOTS, Math.max(0, MAX_PLAYERS - humanSeated.size()));
        boolean canAddBot = (phase == GamePhase.LOBBY || phase == GamePhase.FINISHED) && isHost && botCount < maxBotsAllowed;
        boolean canRemoveBot = (phase == GamePhase.LOBBY || phase == GamePhase.FINISHED) && isHost && botCount > 0;
        boolean canContinueSession = phase == GamePhase.FINISHED && isHost
                && currentlySeated.size() >= MIN_PLAYERS && currentlySeated.size() <= MAX_PLAYERS;
        boolean canNewGame = canContinueSession;
        boolean canReturnToLobby = phase == GamePhase.FINISHED && (isHost || hostUuid == null);

        boolean canVoteReplaceBot = phase == GamePhase.PAUSED
                && !isBotUuid(viewerUuid)
                && viewerMatchIdx != -1
                && !matchPlayers.get(viewerMatchIdx).isLeftTable()
                && !replaceVotes.contains(viewerUuid);
        boolean canAbortPausedMatch = phase == GamePhase.PAUSED && (isHost || hostUuid == null);
        String pausedLeaverName = "";
        if (!pausedLeaverUuids.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (UUID lid : pausedLeaverUuids) {
                PlayerSeatState lp = findMatchPlayer(lid);
                if (lp != null) {
                    names.add(lp.getName());
                }
            }
            pausedLeaverName = String.join(", ", names);
        }

        boolean canBitoOrPass = false;
        boolean canTake = false;
        boolean canDrawFromDeck = false;
        if (phase.isInMatch() && phase != GamePhase.PAUSED && viewerMatchIdx != -1) {
            PlayerSeatState viewer = matchPlayers.get(viewerMatchIdx);
            if (viewer.isActive()) {
                if ((phase == GamePhase.ATTACKING || phase == GamePhase.TAKING_THROW_IN)
                        && !tableSlots.isEmpty()
                        && viewerMatchIdx != defenderIndex
                        && !passedPlayers.contains(viewerUuid)) {
                    canBitoOrPass = true;
                }
                if (phase == GamePhase.DEFENDING && viewerMatchIdx == defenderIndex && getUndefendedCount() > 0) {
                    canTake = true;
                }
                if (phase == GamePhase.DRAWING && !deck.isEmpty() && Objects.equals(getCurrentDrawerUuid(), viewerUuid)) {
                    canDrawFromDeck = true;
                }
            }
        }

        PlayerSessionStats viewerStats = sessionStats.get(viewerUuid);
        boolean viewerCanBluff = !isBotUuid(viewerUuid) && (viewerStats == null || !viewerStats.hasBluffedThisGame());

        return new ClientGameSnapshot(
                phase,
                mode,
                hostUuid,
                viewerUuid,
                spectator,
                trumpSuit,
                deck.isEmpty() ? null : bottomTrumpCard,
                deck.size(),
                discardCount,
                firstBitoHappened,
                getMaxBoutCards(),
                mySortedHand,
                slotViews,
                publicPlayers,
                currentlySeated.size(),
                botCount,
                phase.isInMatch() && phase != GamePhase.DRAWING && phase != GamePhase.PAUSED ? getMainAttackerUuid() : null,
                phase.isInMatch() && phase != GamePhase.DRAWING && phase != GamePhase.PAUSED ? getDefenderUuid() : null,
                getCurrentDrawerUuid(),
                loserUuid,
                draw,
                canStartGame,
                canToggleMode,
                canAddBot,
                canRemoveBot,
                canBitoOrPass,
                canTake,
                canDrawFromDeck,
                canContinueSession,
                canNewGame,
                canReturnToLobby,
                roundsPlayed,
                canVoteReplaceBot,
                canAbortPausedMatch,
                pausedLeaverName,
                replaceVotes.size(),
                getReplaceVotesNeeded(),
                lastMatchEpoletsAwarded,
                lastMatchEpoletsLevel,
                viewerCanBluff,
                statusKey,
                statusArg1,
                statusArg2
        );
    }

    // ---- Internal Helpers ----

    private PlayerSeatState findMatchPlayer(UUID uuid) {
        for (PlayerSeatState ps : matchPlayers) {
            if (ps.getUuid().equals(uuid)) {
                return ps;
            }
        }
        return null;
    }

    private int findMatchPlayerIndex(UUID uuid) {
        if (uuid == null) {
            return -1;
        }
        for (int i = 0; i < matchPlayers.size(); i++) {
            if (matchPlayers.get(i).getUuid().equals(uuid)) {
                return i;
            }
        }
        return -1;
    }

    private int findNextActiveIndex(int fromIndex) {
        int n = matchPlayers.size();
        if (n == 0) {
            return -1;
        }
        for (int step = 1; step <= n; step++) {
            int idx = (fromIndex + step) % n;
            if (matchPlayers.get(idx).isActive()) {
                return idx;
            }
        }
        return -1;
    }

    private void updateDrawingStatus() {
        UUID drawerId = getCurrentDrawerUuid();
        PlayerSeatState drawer = drawerId != null ? findMatchPlayer(drawerId) : null;
        if (drawer != null) {
            int needed = Math.min(deck.size(), Math.max(0, HAND_REFILL_TARGET - drawer.getHand().size()));
            setStatus("gui.durakmod.status.drawing", drawer.getName(), String.valueOf(needed));
        }
    }

    private void updateTurnStatus() {
        if (!phase.isInMatch()) {
            return;
        }
        if (phase == GamePhase.DRAWING) {
            updateDrawingStatus();
            return;
        }
        String attackerName = mainAttackerIndex >= 0 ? matchPlayers.get(mainAttackerIndex).getName() : "";
        String defenderName = defenderIndex >= 0 ? matchPlayers.get(defenderIndex).getName() : "";

        switch (phase) {
            case ATTACKING -> {
                if (tableSlots.isEmpty()) {
                    setStatus("gui.durakmod.status.attack_open", attackerName, defenderName);
                } else {
                    setStatus("gui.durakmod.status.attack_throw_in", attackerName, defenderName);
                }
            }
            case DEFENDING -> setStatus("gui.durakmod.status.defending", defenderName, "");
            case TAKING_THROW_IN -> setStatus("gui.durakmod.status.taking_throw_in", defenderName, "");
            default -> {
            }
        }
    }

    private void setStatus(String key, String arg1, String arg2) {
        this.statusKey = key;
        this.statusArg1 = arg1 == null ? "" : arg1;
        this.statusArg2 = arg2 == null ? "" : arg2;
    }
}
