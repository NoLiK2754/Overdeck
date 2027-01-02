package com.overdeck.core.lobby;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;

/**
 * Pure Java single source of truth for the 6 table seats (indices {@code 0..5}, clockwise
 * relative to the table's facing).
 * <p>
 * Hard invariant enforced on every mutation:
 * <ul>
 *   <li>A slot may contain at most one participant: a human player OR a bot, never both.</li>
 *   <li>No human player UUID or bot UUID may appear in more than one slot.</li>
 *   <li>Every bot entry's {@code chairSlotIndex} equals its containing slot index.</li>
 * </ul>
 */
public final class TableSeatRegistry {
    public static final int SEAT_COUNT = SeatRing.SEAT_COUNT;

    public enum RightClickDecision {
        ALREADY_SEATED_DO_NOTHING,
        SIT_ON_RESERVED_SLOT,
        SIT_ON_FREE_SLOT
    }

    public static final class SeatSlot {
        private final int seatIndex;
        private UUID playerUuid;
        private String playerName;
        private SeatPlayerInfo bot;

        SeatSlot(int seatIndex) {
            this.seatIndex = seatIndex;
        }

        public int getSeatIndex() {
            return seatIndex;
        }

        public UUID getPlayerUuid() {
            return playerUuid;
        }

        public String getPlayerName() {
            return playerName;
        }

        public SeatPlayerInfo getBot() {
            return bot;
        }

        public boolean hasPlayer() {
            return playerUuid != null;
        }

        public boolean hasBot() {
            return bot != null;
        }

        public boolean isEmpty() {
            return playerUuid == null && bot == null;
        }

        public boolean isOccupied() {
            return !isEmpty();
        }

        void clearPlayer() {
            this.playerUuid = null;
            this.playerName = null;
        }

        void setPlayer(UUID uuid, String name) {
            this.playerUuid = uuid;
            this.playerName = name != null ? name : "";
        }

        void setBot(SeatPlayerInfo bot) {
            this.bot = bot;
        }
    }

    private final SeatSlot[] slots = new SeatSlot[SEAT_COUNT];
    private final List<SeatSlot> slotsView;

    public TableSeatRegistry() {
        List<SeatSlot> list = new ArrayList<>(SEAT_COUNT);
        for (int i = 0; i < SEAT_COUNT; i++) {
            slots[i] = new SeatSlot(i);
            list.add(slots[i]);
        }
        this.slotsView = Collections.unmodifiableList(list);
    }

    private static boolean isValidIndex(int seatIndex) {
        return seatIndex >= 0 && seatIndex < SEAT_COUNT;
    }

    public static int resolveSeatIndexForOffset(int dx, int dz, SeatRing.TableFacing facing) {
        return SeatRing.seatIndexForWorldOffset(dx, dz, facing);
    }

    public SeatSlot getSlot(int seatIndex) {
        if (!isValidIndex(seatIndex)) {
            throw new IllegalArgumentException("Invalid seatIndex: " + seatIndex);
        }
        return slots[seatIndex];
    }

    public List<SeatSlot> getSlotsView() {
        return slotsView;
    }

    public int findPlayerSeatIndex(UUID playerUuid) {
        if (playerUuid == null) {
            return -1;
        }
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (playerUuid.equals(slots[i].playerUuid)) {
                return i;
            }
        }
        return -1;
    }

    public boolean isPlayerSeatedOrReserved(UUID playerUuid) {
        return findPlayerSeatIndex(playerUuid) >= 0;
    }

    public boolean isSlotFree(int seatIndex) {
        return isValidIndex(seatIndex) && slots[seatIndex].isEmpty();
    }

    public boolean isSlotOccupiedByOther(int seatIndex, UUID playerUuid) {
        if (!isValidIndex(seatIndex)) {
            return true;
        }
        SeatSlot slot = slots[seatIndex];
        if (slot.hasBot()) {
            return true;
        }
        return slot.hasPlayer() && !slot.playerUuid.equals(playerUuid);
    }

    /**
     * Lobby sitting check: only another seated human blocks sitting on this chair.
     * Lobby bots do not block a human from sitting down (the bot is relocated on reconcile).
     */
    public boolean isSlotBlockedForLobbySitting(int seatIndex, UUID playerUuid) {
        if (!isValidIndex(seatIndex)) {
            return true;
        }
        SeatSlot slot = slots[seatIndex];
        return slot.hasPlayer() && !slot.playerUuid.equals(playerUuid);
    }

    /**
     * Self-healing during an active match: removes any player or bot entry whose UUID is not
     * present in the engine's authoritative active participant set.
     */
    public boolean pruneInvalidMatchOccupants(Set<UUID> activeParticipants) {
        Set<UUID> valid = activeParticipants != null ? activeParticipants : Collections.emptySet();
        boolean changed = false;
        for (int i = 0; i < SEAT_COUNT; i++) {
            SeatSlot slot = slots[i];
            if (slot.hasPlayer() && !valid.contains(slot.playerUuid)) {
                slot.clearPlayer();
                changed = true;
            }
            if (slot.hasBot() && !valid.contains(slot.bot.uuid())) {
                slot.setBot(null);
                changed = true;
            }
        }
        assertInvariants();
        return changed;
    }

    public boolean hasPlayer(int seatIndex) {
        return isValidIndex(seatIndex) && slots[seatIndex].hasPlayer();
    }

    public boolean hasBot(int seatIndex) {
        return isValidIndex(seatIndex) && slots[seatIndex].hasBot();
    }

    public int getHumanCount() {
        int count = 0;
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (slots[i].hasPlayer()) {
                count++;
            }
        }
        return count;
    }

    public int getBotCount() {
        int count = 0;
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (slots[i].hasBot()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Strict participant validation: returns {@code true} ONLY when the player sits on a physical chair
     * at a valid table slot, rides a {@code SeatEntity} bound to this table/chair, and is registered in
     * {@code seats[physicalSeatIndex]}.
     */
    public boolean isValidSeatedPlayer(UUID playerUuid,
                                       boolean hasPhysicalChair,
                                       boolean ridingBoundSeat,
                                       int physicalSeatIndex) {
        if (playerUuid == null || BotIdentityRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        if (!hasPhysicalChair || !ridingBoundSeat || !isValidIndex(physicalSeatIndex)) {
            return false;
        }
        return playerUuid.equals(slots[physicalSeatIndex].playerUuid);
    }

    /**
     * Checks start-game preconditions: actor must be a valid seated player, at least 1 real human must be seated,
     * total seated participants must be within {@code [minPlayers, maxPlayers]}, and the selected game must be playable.
     */
    public boolean canStartGame(UUID actorUuid,
                                boolean actorIsValidSeated,
                                int minPlayers,
                                int maxPlayers,
                                boolean gamePlayable) {
        if (!actorIsValidSeated || !gamePlayable || findPlayerSeatIndex(actorUuid) < 0) {
            return false;
        }
        int humans = getHumanCount();
        if (humans < 1) {
            return false;
        }
        int total = humans + getBotCount();
        return total >= minPlayers && total <= maxPlayers;
    }

    /**
     * Handles physical chair removal at {@code seatIndex}. In lobby, immediately clears any human or bot
     * occupying that slot so broken chairs never leave stale participants behind.
     */
    public boolean onChairRemoved(int seatIndex, boolean matchActive) {
        if (!isValidIndex(seatIndex) || matchActive) {
            return false;
        }
        SeatSlot slot = slots[seatIndex];
        boolean changed = slot.hasPlayer() || slot.hasBot();
        slot.clearPlayer();
        slot.setBot(null);
        assertInvariants();
        return changed;
    }

    public RightClickDecision decideTableRightClick(UUID playerUuid,
                                                    boolean physicallySeatedAtThisTable,
                                                    boolean matchActive) {
        if (physicallySeatedAtThisTable) {
            return RightClickDecision.ALREADY_SEATED_DO_NOTHING;
        }
        if (findPlayerSeatIndex(playerUuid) >= 0) {
            return matchActive
                    ? RightClickDecision.SIT_ON_RESERVED_SLOT
                    : RightClickDecision.ALREADY_SEATED_DO_NOTHING;
        }
        return RightClickDecision.SIT_ON_FREE_SLOT;
    }

    public boolean seatPlayer(int seatIndex, UUID playerUuid, String playerName, boolean matchActive) {
        if (!isValidIndex(seatIndex) || playerUuid == null || BotIdentityRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        int existing = findPlayerSeatIndex(playerUuid);
        if (existing >= 0) {
            if (existing == seatIndex) {
                slots[existing].playerName = playerName != null ? playerName : slots[existing].playerName;
                assertInvariants();
                return true;
            }
            if (matchActive) {
                return false;
            }
            if (!slots[seatIndex].isEmpty()) {
                return false;
            }
            slots[existing].clearPlayer();
            slots[seatIndex].setPlayer(playerUuid, playerName);
            assertInvariants();
            return true;
        }

        if (!slots[seatIndex].isEmpty()) {
            return false;
        }
        slots[seatIndex].setPlayer(playerUuid, playerName);
        assertInvariants();
        return true;
    }

    public boolean replaceBotWithPlayer(int seatIndex, UUID playerUuid, String playerName) {
        if (!isValidIndex(seatIndex) || playerUuid == null || BotIdentityRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        if (findPlayerSeatIndex(playerUuid) >= 0) {
            return false;
        }
        if (slots[seatIndex].hasPlayer()) {
            return false;
        }
        slots[seatIndex].setBot(null);
        slots[seatIndex].setPlayer(playerUuid, playerName);
        assertInvariants();
        return true;
    }

    public boolean replacePlayerWithBot(int seatIndex, UUID botUuid, String botName) {
        if (!isValidIndex(seatIndex) || botUuid == null || !BotIdentityRegistry.isBotUuid(botUuid)) {
            return false;
        }
        slots[seatIndex].clearPlayer();
        slots[seatIndex].setBot(new SeatPlayerInfo(botUuid, botName != null ? botName : "", seatIndex));
        assertInvariants();
        return true;
    }

    /**
     * Relocates an already-registered human player to a different empty slot (e.g. when their
     * original chair was broken mid-match and they sit on another free chair at the same table).
     */
    public boolean relocatePlayer(UUID playerUuid, int newSeatIndex) {
        if (!isValidIndex(newSeatIndex) || playerUuid == null || BotIdentityRegistry.isBotUuid(playerUuid)) {
            return false;
        }
        int oldIdx = findPlayerSeatIndex(playerUuid);
        if (oldIdx < 0) {
            return false;
        }
        if (oldIdx == newSeatIndex) {
            return true;
        }
        if (!slots[newSeatIndex].isEmpty()) {
            return false;
        }
        String name = slots[oldIdx].playerName;
        slots[oldIdx].clearPlayer();
        slots[newSeatIndex].setPlayer(playerUuid, name);
        assertInvariants();
        return true;
    }

    public boolean onPlayerStandUp(UUID playerUuid, boolean matchActive) {
        if (playerUuid == null) {
            return false;
        }
        int idx = findPlayerSeatIndex(playerUuid);
        if (idx < 0) {
            return false;
        }
        if (matchActive) {
            // Preserve the player's reservation during an active match.
            assertInvariants();
            return false;
        }
        slots[idx].clearPlayer();
        assertInvariants();
        return true;
    }

    public void reconcileSeatedPlayers(Map<Integer, SeatPlayerInfo> physicallySeatedBySlot, boolean matchActive) {
        if (physicallySeatedBySlot == null) {
            physicallySeatedBySlot = Collections.emptyMap();
        }

        if (!matchActive) {
            Set<UUID> physicallyPresent = new HashSet<>();
            for (SeatPlayerInfo info : physicallySeatedBySlot.values()) {
                if (info != null && info.uuid() != null && !BotIdentityRegistry.isBotUuid(info.uuid())) {
                    physicallyPresent.add(info.uuid());
                }
            }
            for (int i = 0; i < SEAT_COUNT; i++) {
                if (slots[i].hasPlayer() && !physicallyPresent.contains(slots[i].playerUuid)) {
                    slots[i].clearPlayer();
                }
            }
            for (Map.Entry<Integer, SeatPlayerInfo> entry : physicallySeatedBySlot.entrySet()) {
                int slotIdx = entry.getKey();
                SeatPlayerInfo info = entry.getValue();
                if (!isValidIndex(slotIdx) || info == null || info.uuid() == null
                        || BotIdentityRegistry.isBotUuid(info.uuid())) {
                    continue;
                }
                int oldIdx = findPlayerSeatIndex(info.uuid());
                if (oldIdx >= 0 && oldIdx != slotIdx) {
                    slots[oldIdx].clearPlayer();
                }
                if (slots[slotIdx].hasBot()) {
                    SeatPlayerInfo displacedBot = slots[slotIdx].getBot();
                    slots[slotIdx].setBot(null);
                    int freeSlot = findFirstEmptySlotExcept(slotIdx);
                    if (freeSlot >= 0) {
                        slots[freeSlot].setBot(new SeatPlayerInfo(displacedBot.uuid(), displacedBot.name(), freeSlot));
                    }
                }
                slots[slotIdx].setPlayer(info.uuid(), info.name());
            }
        } else {
            // During an active match, preserve all reserved player slots and update names only.
            for (Map.Entry<Integer, SeatPlayerInfo> entry : physicallySeatedBySlot.entrySet()) {
                SeatPlayerInfo info = entry.getValue();
                if (info == null || info.uuid() == null || BotIdentityRegistry.isBotUuid(info.uuid())) {
                    continue;
                }
                int reservedIdx = findPlayerSeatIndex(info.uuid());
                if (reservedIdx >= 0) {
                    slots[reservedIdx].playerName = info.name() != null ? info.name() : slots[reservedIdx].playerName;
                } else {
                    int slotIdx = entry.getKey();
                    if (isValidIndex(slotIdx) && slots[slotIdx].isEmpty()) {
                        slots[slotIdx].setPlayer(info.uuid(), info.name());
                    }
                }
            }
        }

        assertInvariants();
    }

    private int findFirstEmptySlotExcept(int excludedSlot) {
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (i != excludedSlot && slots[i].isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    public int addBot(IntPredicate isChairPhysicallyEmpty) {
        if (getBotCount() >= BotIdentityRegistry.MAX_LOBBY_BOTS) {
            return -1;
        }
        IntPredicate physicalCheck = isChairPhysicallyEmpty != null ? isChairPhysicallyEmpty : idx -> true;
        int targetSlot = -1;
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (!slots[i].hasPlayer() && !slots[i].hasBot() && physicalCheck.test(i)) {
                targetSlot = i;
                break;
            }
        }
        if (targetSlot < 0) {
            return -1;
        }

        Set<UUID> usedBotUuids = new HashSet<>();
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (slots[i].hasBot()) {
                usedBotUuids.add(slots[i].bot.uuid());
            }
        }
        int botIdentityIndex = -1;
        for (int k = 0; k < BotIdentityRegistry.MAX_LOBBY_BOTS; k++) {
            UUID candidate = BotIdentityRegistry.getBotInfo(k, targetSlot).uuid();
            if (!usedBotUuids.contains(candidate)) {
                botIdentityIndex = k;
                break;
            }
        }
        if (botIdentityIndex < 0) {
            return -1;
        }

        slots[targetSlot].setBot(BotIdentityRegistry.getBotInfo(botIdentityIndex, targetSlot));
        assertInvariants();
        return targetSlot;
    }

    public int removeBot() {
        for (int i = SEAT_COUNT - 1; i >= 0; i--) {
            if (slots[i].hasBot()) {
                slots[i].setBot(null);
                assertInvariants();
                return i;
            }
        }
        return -1;
    }

    /**
     * Rebuilds lobby bots symmetrically via {@link SmartSeatPlanner#chooseBotSlots} so that
     * {@code targetBotCount} bots (if room allows) occupy the same balanced slots as
     * {@link BotIdentityRegistry#buildEffectiveSeats}.
     */
    public void syncBotsFromCount(int targetBotCount, IntPredicate isChairPhysicallyEmpty) {
        int clamped = Math.max(0, Math.min(BotIdentityRegistry.MAX_LOBBY_BOTS, targetBotCount));
        IntPredicate physicalCheck = isChairPhysicallyEmpty != null ? isChairPhysicallyEmpty : idx -> true;
        clearBots();
        if (clamped <= 0) {
            assertInvariants();
            return;
        }
        Set<Integer> humanSlots = new HashSet<>();
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (slots[i].hasPlayer()) {
                humanSlots.add(i);
            }
        }
        List<Integer> chosen = SmartSeatPlanner.chooseBotSlots(
                humanSlots, clamped, idx -> !slots[idx].hasPlayer() && physicalCheck.test(idx));
        for (int k = 0; k < chosen.size(); k++) {
            int slotIdx = chosen.get(k);
            slots[slotIdx].setBot(BotIdentityRegistry.getBotInfo(k, slotIdx));
        }
        assertInvariants();
    }

    /**
     * Synchronizes lobby bots directly to explicit engine-planned participant slots (used by
     * team-enabled games where bots arrange themselves opposite their human teammates).
     */
    public void syncBotsFromParticipants(List<SeatPlayerInfo> participants, IntPredicate isChairPhysicallyEmpty) {
        IntPredicate physicalCheck = isChairPhysicallyEmpty != null ? isChairPhysicallyEmpty : idx -> true;
        clearBots();
        if (participants != null) {
            Set<UUID> placedBotIds = new HashSet<>();
            for (SeatPlayerInfo p : participants) {
                if (p == null || p.uuid() == null || !BotIdentityRegistry.isBotUuid(p.uuid())) {
                    continue;
                }
                int slotIdx = p.chairSlotIndex();
                if (isValidIndex(slotIdx)
                        && !slots[slotIdx].hasPlayer()
                        && !slots[slotIdx].hasBot()
                        && physicalCheck.test(slotIdx)
                        && placedBotIds.add(p.uuid())) {
                    slots[slotIdx].setBot(new SeatPlayerInfo(p.uuid(), p.name(), slotIdx));
                }
            }
        }
        assertInvariants();
    }

    public List<SeatPlayerInfo> toOrderedHumanList() {
        List<SeatPlayerInfo> humans = new ArrayList<>();
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (slots[i].hasPlayer()) {
                humans.add(new SeatPlayerInfo(slots[i].playerUuid, slots[i].playerName, i));
            }
        }
        return humans;
    }

    public List<SeatPlayerInfo> toOrderedParticipants() {
        List<SeatPlayerInfo> list = new ArrayList<>();
        for (int i = 0; i < SEAT_COUNT; i++) {
            if (slots[i].hasPlayer()) {
                list.add(new SeatPlayerInfo(slots[i].playerUuid, slots[i].playerName, i));
            } else if (slots[i].hasBot()) {
                list.add(slots[i].bot);
            }
        }
        return list;
    }

    public void clearBots() {
        for (int i = 0; i < SEAT_COUNT; i++) {
            slots[i].setBot(null);
        }
        assertInvariants();
    }

    public void clearAll() {
        for (int i = 0; i < SEAT_COUNT; i++) {
            slots[i].clearPlayer();
            slots[i].setBot(null);
        }
        assertInvariants();
    }

    public void loadSlot(int seatIndex, UUID playerUuid, String playerName, UUID botUuid, String botName) {
        if (!isValidIndex(seatIndex)) {
            return;
        }
        if (playerUuid != null && botUuid != null) {
            throw new IllegalStateException("Slot " + seatIndex + " cannot contain both player and bot");
        }
        slots[seatIndex].clearPlayer();
        slots[seatIndex].setBot(null);
        if (playerUuid != null && !BotIdentityRegistry.isBotUuid(playerUuid)) {
            slots[seatIndex].setPlayer(playerUuid, playerName);
        } else if (botUuid != null) {
            slots[seatIndex].setBot(new SeatPlayerInfo(botUuid, botName != null ? botName : "", seatIndex));
        }
        assertInvariants();
    }

    public void assertInvariants() {
        Set<UUID> seenPlayers = new HashSet<>();
        Set<UUID> seenBots = new HashSet<>();
        for (int i = 0; i < SEAT_COUNT; i++) {
            SeatSlot slot = slots[i];
            if (slot.hasPlayer() && slot.hasBot()) {
                throw new IllegalStateException("Invariant violated: slot " + i + " has both player and bot");
            }
            if (slot.hasPlayer() && !seenPlayers.add(slot.playerUuid)) {
                throw new IllegalStateException("Invariant violated: duplicate player UUID " + slot.playerUuid);
            }
            if (slot.hasBot()) {
                if (slot.bot.chairSlotIndex() != i) {
                    throw new IllegalStateException("Invariant violated: bot in slot " + i
                            + " has chairSlotIndex " + slot.bot.chairSlotIndex());
                }
                if (!seenBots.add(slot.bot.uuid())) {
                    throw new IllegalStateException("Invariant violated: duplicate bot UUID " + slot.bot.uuid());
                }
            }
        }
    }
}
