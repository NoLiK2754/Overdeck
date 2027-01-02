package com.overdeck.games.durak.common;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGameEngine;
import com.overdeck.games.durak.engine.DurakGameMode;
import com.overdeck.games.durak.engine.DurakGamePhase;
import com.overdeck.games.durak.engine.DurakPlayerSeatState;
import com.overdeck.games.durak.engine.DurakPlayerSessionStats;
import com.overdeck.games.durak.engine.DurakSeatAngleLayout;
import com.overdeck.games.durak.engine.DurakTableSlot;
import com.overdeck.games.durak.engine.DurakWorldRenderState;
import com.overdeck.games.durak.engine.DurakAction;
import com.overdeck.games.durak.engine.DurakEvent;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Network StreamCodec, NBT persistence, and 3D world-view serializers for Durak.
 */
public final class DurakCodecs {
    private DurakCodecs() {
    }

    private static void writeOptionalUuid(RegistryFriendlyByteBuf buf, @Nullable UUID uuid) {
        buf.writeBoolean(uuid != null);
        if (uuid != null) {
            buf.writeUUID(uuid);
        }
    }

    @Nullable
    private static UUID readOptionalUuid(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readUUID() : null;
    }

    public static void encodeAction(RegistryFriendlyByteBuf buf, DurakAction action) {
        buf.writeVarInt(action.type().ordinal());
        buf.writeVarInt(action.cardId());
        buf.writeVarInt(action.targetSlotIndex());
        buf.writeBoolean(action.flag());
        if (action.type() == DurakAction.ActionType.MOVE_MAGNIFIER) {
            buf.writeFloat(action.tableX());
            buf.writeFloat(action.tableZ());
        }
    }

    public static DurakAction decodeAction(RegistryFriendlyByteBuf buf) {
        DurakAction.ActionType type = DurakAction.ActionType.fromOrdinal(buf.readVarInt());
        int cardId = buf.readVarInt();
        int targetSlot = buf.readVarInt();
        boolean flag = buf.readBoolean();
        float tx = 0.0F;
        float tz = 0.0F;
        if (type == DurakAction.ActionType.MOVE_MAGNIFIER) {
            tx = buf.readFloat();
            tz = buf.readFloat();
        }
        return new DurakAction(type, cardId, targetSlot, tx, tz, flag);
    }

    public static void encodeEvent(RegistryFriendlyByteBuf buf, DurakEvent event) {
        if (event instanceof DurakEvent.BluffCaught caught) {
            buf.writeByte(0);
            buf.writeVarInt(caught.slotIndex());
            buf.writeUUID(caught.blufferUuid());
            writeOptionalUuid(buf, caught.inspectorUuid());
            buf.writeBoolean(caught.isDefenseCard());
        } else if (event instanceof DurakEvent.MagnifierMiss miss) {
            buf.writeByte(1);
            buf.writeUUID(miss.initiatorUuid());
            buf.writeVarInt(miss.slotIndex());
            buf.writeBoolean(miss.isDefenseCard());
            buf.writeByte(miss.missesNow());
            buf.writeByte(miss.maxMisses());
            buf.writeBoolean(miss.locked());
        } else if (event instanceof DurakEvent.MagnifierCursor cursor) {
            buf.writeByte(2);
            buf.writeUUID(cursor.holderUuid());
            buf.writeFloat(cursor.tableX());
            buf.writeFloat(cursor.tableZ());
        }
    }

    public static DurakEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        int kind = buf.readByte();
        if (kind == 1) {
            return new DurakEvent.MagnifierMiss(
                    buf.readUUID(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readUnsignedByte(),
                    buf.readUnsignedByte(),
                    buf.readBoolean()
            );
        }
        if (kind == 2) {
            return new DurakEvent.MagnifierCursor(
                    buf.readUUID(),
                    buf.readFloat(),
                    buf.readFloat()
            );
        }
        return new DurakEvent.BluffCaught(
                buf.readVarInt(),
                buf.readUUID(),
                readOptionalUuid(buf),
                buf.readBoolean()
        );
    }

    public static void encodeSnapshot(RegistryFriendlyByteBuf buf, DurakClientSnapshot s) {
        buf.writeByte(s.phase().getId());
        buf.writeByte(s.mode().getId());
        writeOptionalUuid(buf, s.hostUuid());
        buf.writeUUID(s.viewerUuid());
        buf.writeBoolean(s.spectator());

        buf.writeByte(s.trumpSuit() != null ? s.trumpSuit().getId() : -1);
        buf.writeByte(s.bottomTrumpCard() != null ? s.bottomTrumpCard().getId() : -1);
        buf.writeVarInt(s.deckCount());
        buf.writeVarInt(s.discardCount());
        buf.writeBoolean(s.firstBitoHappened());
        buf.writeByte(s.maxBoutCards());

        buf.writeVarInt(s.myHand().size());
        for (Card card : s.myHand()) {
            buf.writeByte(card.getId());
        }

        buf.writeVarInt(s.tableSlots().size());
        for (DurakClientSnapshot.TableSlotView slot : s.tableSlots()) {
            buf.writeByte(slot.attackCard().getId());
            buf.writeByte(slot.defenseCard() != null ? slot.defenseCard().getId() : -1);
            writeOptionalUuid(buf, slot.attackerUuid());
        }

        buf.writeVarInt(s.players().size());
        for (DurakClientSnapshot.PlayerPublicInfo p : s.players()) {
            buf.writeUUID(p.uuid());
            buf.writeUtf(p.name(), 64);
            buf.writeVarInt(p.cardCount());
            buf.writeByte(p.chairSlotIndex());
            int pFlags = (p.host() ? 1 : 0)
                    | (p.bot() ? 2 : 0)
                    | (p.mainAttacker() ? 4 : 0)
                    | (p.defender() ? 8 : 0)
                    | (p.passed() ? 16 : 0)
                    | (p.finished() ? 32 : 0)
                    | (p.leftTable() ? 64 : 0);
            buf.writeByte(pFlags);
            buf.writeVarInt(p.wins());
            buf.writeVarInt(p.losses());
            buf.writeByte(p.epoletLevel());
        }

        buf.writeVarInt(s.currentlySeatedCount());
        buf.writeByte(s.botCount());
        writeOptionalUuid(buf, s.mainAttackerUuid());
        writeOptionalUuid(buf, s.defenderUuid());
        writeOptionalUuid(buf, s.currentDrawerUuid());
        writeOptionalUuid(buf, s.loserUuid());
        buf.writeBoolean(s.draw());

        int actionFlags = (s.canStartGame() ? 1 : 0)
                | (s.canToggleMode() ? 2 : 0)
                | (s.canAddBot() ? 4 : 0)
                | (s.canRemoveBot() ? 8 : 0)
                | (s.canBitoOrPass() ? 16 : 0)
                | (s.canTake() ? 32 : 0)
                | (s.canDrawFromDeck() ? 64 : 0)
                | (s.canContinueSession() ? 128 : 0)
                | (s.canNewGame() ? 256 : 0)
                | (s.canReturnToLobby() ? 512 : 0)
                | (s.canVoteReplaceBot() ? 1024 : 0)
                | (s.canAbortPausedMatch() ? 2048 : 0)
                | (s.lastMatchEpoletsAwarded() ? 4096 : 0)
                | (s.viewerCanBluff() ? 8192 : 0)
                | (s.bluffEnabled() ? 16384 : 0)
                | (s.epoletsEnabled() ? 32768 : 0)
                | (s.finalBluffCheckActive() ? 65536 : 0)
                | (s.finalBluffCheckPaused() ? 131072 : 0)
                | (s.canAcceptFinalBluffCheck() ? 262144 : 0)
                | (s.hasAcceptedFinalBluffCheck() ? 524288 : 0);
        buf.writeVarInt(actionFlags);
        buf.writeVarInt(s.selectedCatalogIndex());
        buf.writeVarInt(s.finalBluffCheckRemainingTicks());

        buf.writeVarInt(s.roundsPlayed());
        buf.writeUtf(s.pausedLeaverName(), 128);
        buf.writeByte(s.replaceVotesHave());
        buf.writeByte(s.replaceVotesNeeded());
        buf.writeByte(s.lastMatchEpoletsLevel());

        buf.writeUtf(s.statusKey(), 128);
        buf.writeUtf(s.statusArg1(), 64);
        buf.writeUtf(s.statusArg2(), 64);
        buf.writeVarInt(s.autoContinueTicks());
        buf.writeByte(s.magnifierMissesThisGame());
        buf.writeByte(s.maxMagnifierMisses());
        buf.writeBoolean(s.holdingMagnifier());
    }

    public static DurakClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        DurakGamePhase phase = DurakGamePhase.fromId(buf.readByte());
        DurakGameMode mode = DurakGameMode.fromId(buf.readByte());
        UUID hostUuid = readOptionalUuid(buf);
        UUID viewerUuid = buf.readUUID();
        boolean spectator = buf.readBoolean();

        int trumpId = buf.readByte();
        Suit trumpSuit = trumpId >= 0 ? Suit.fromId(trumpId) : null;
        int bottomId = buf.readByte();
        Card bottomCard = bottomId >= 0 ? Card.fromId(bottomId) : null;
        int deckCount = buf.readVarInt();
        int discardCount = buf.readVarInt();
        boolean firstBito = buf.readBoolean();
        int maxBoutCards = buf.readByte();

        int handSize = buf.readVarInt();
        List<Card> myHand = new ArrayList<>(handSize);
        for (int i = 0; i < handSize; i++) {
            myHand.add(Card.fromId(buf.readByte()));
        }

        int slotCount = buf.readVarInt();
        List<DurakClientSnapshot.TableSlotView> slots = new ArrayList<>(slotCount);
        for (int i = 0; i < slotCount; i++) {
            Card atk = Card.fromId(buf.readByte());
            int defId = buf.readByte();
            Card def = defId >= 0 ? Card.fromId(defId) : null;
            UUID attackerUuid = readOptionalUuid(buf);
            slots.add(new DurakClientSnapshot.TableSlotView(atk, def, attackerUuid));
        }

        int playerCount = buf.readVarInt();
        List<DurakClientSnapshot.PlayerPublicInfo> players = new ArrayList<>(playerCount);
        for (int i = 0; i < playerCount; i++) {
            UUID uuid = buf.readUUID();
            String name = buf.readUtf(64);
            int cardCount = buf.readVarInt();
            int chairSlotIndex = buf.readByte();
            int pFlags = buf.readUnsignedByte();
            int wins = buf.readVarInt();
            int losses = buf.readVarInt();
            int epoletLevel = buf.readUnsignedByte();
            players.add(new DurakClientSnapshot.PlayerPublicInfo(
                    uuid,
                    name,
                    cardCount,
                    chairSlotIndex,
                    (pFlags & 1) != 0,
                    (pFlags & 2) != 0,
                    (pFlags & 4) != 0,
                    (pFlags & 8) != 0,
                    (pFlags & 16) != 0,
                    (pFlags & 32) != 0,
                    (pFlags & 64) != 0,
                    wins,
                    losses,
                    epoletLevel
            ));
        }

        int currentlySeatedCount = buf.readVarInt();
        int botCount = buf.readUnsignedByte();
        UUID mainAttackerUuid = readOptionalUuid(buf);
        UUID defenderUuid = readOptionalUuid(buf);
        UUID currentDrawerUuid = readOptionalUuid(buf);
        UUID loserUuid = readOptionalUuid(buf);
        boolean draw = buf.readBoolean();

        int actionFlags = buf.readVarInt();
        int selectedCatalogIndex = buf.readVarInt();
        int finalBluffCheckRemainingTicks = buf.readVarInt();
        int roundsPlayed = buf.readVarInt();
        String pausedLeaverName = buf.readUtf(128);
        int replaceVotesHave = buf.readUnsignedByte();
        int replaceVotesNeeded = buf.readUnsignedByte();
        int lastMatchEpoletsLevel = buf.readUnsignedByte();

        String statusKey = buf.readUtf(128);
        String statusArg1 = buf.readUtf(64);
        String statusArg2 = buf.readUtf(64);
        int autoContinueTicks = buf.readVarInt();
        int magnifierMissesThisGame = buf.readUnsignedByte();
        int maxMagnifierMisses = buf.readUnsignedByte();
        boolean holdingMagnifier = buf.readBoolean();

        return new DurakClientSnapshot(
                phase, mode, hostUuid, viewerUuid, spectator,
                trumpSuit, bottomCard, deckCount, discardCount, firstBito, maxBoutCards,
                myHand, slots, players, currentlySeatedCount, botCount,
                mainAttackerUuid, defenderUuid, currentDrawerUuid, loserUuid, draw,
                (actionFlags & 1) != 0,
                (actionFlags & 2) != 0,
                (actionFlags & 4) != 0,
                (actionFlags & 8) != 0,
                (actionFlags & 16) != 0,
                (actionFlags & 32) != 0,
                (actionFlags & 64) != 0,
                (actionFlags & 128) != 0,
                (actionFlags & 256) != 0,
                (actionFlags & 512) != 0,
                roundsPlayed,
                (actionFlags & 1024) != 0,
                (actionFlags & 2048) != 0,
                pausedLeaverName,
                replaceVotesHave,
                replaceVotesNeeded,
                (actionFlags & 4096) != 0,
                lastMatchEpoletsLevel,
                (actionFlags & 8192) != 0,
                (actionFlags & 16384) != 0,
                (actionFlags & 32768) != 0,
                selectedCatalogIndex,
                statusKey, statusArg1, statusArg2,
                autoContinueTicks,
                magnifierMissesThisGame,
                maxMagnifierMisses,
                holdingMagnifier,
                (actionFlags & 65536) != 0,
                finalBluffCheckRemainingTicks,
                (actionFlags & 131072) != 0,
                (actionFlags & 262144) != 0,
                (actionFlags & 524288) != 0
        );
    }

    public static void saveNbt(DurakGameEngine engine, CompoundTag tag) {
        tag.putInt("DurakGameMode", engine.getMode().getId());
        tag.putBoolean("BluffEnabled", engine.isBluffEnabled());
        tag.putBoolean("EpoletsEnabled", engine.isEpoletsEnabled());
        tag.putInt("BotCount", engine.getBotCount());
        tag.putInt("RoundsPlayed", engine.getRoundsPlayed());
        if (engine.getLastLoserUuid() != null) {
            tag.putUUID("LastLoserUuid", engine.getLastLoserUuid());
        }
        ListTag statsList = new ListTag();
        for (Map.Entry<UUID, DurakPlayerSessionStats> entry : engine.getSessionStatsView().entrySet()) {
            CompoundTag st = new CompoundTag();
            DurakPlayerSessionStats val = entry.getValue();
            st.putUUID("Uuid", entry.getKey());
            st.putInt("Wins", val.getWins());
            st.putInt("Losses", val.getLosses());
            st.putInt("Draws", val.getDraws());
            st.putInt("Epolet", val.getEpoletLevel());
            st.putBoolean("Bluffed", val.isBluffLockedForRound());
            st.putInt("MagnifierMisses", val.getMagnifierMissesThisGame());
            statsList.add(st);
        }
        tag.put("SessionStats", statsList);

        ListTag seatMissesTag = new ListTag();
        for (Map.Entry<Integer, Integer> entry : engine.getMagnifierMissesBySeatView().entrySet()) {
            CompoundTag sm = new CompoundTag();
            sm.putInt("Seat", entry.getKey());
            sm.putInt("Misses", entry.getValue());
            seatMissesTag.add(sm);
        }
        if (!seatMissesTag.isEmpty()) {
            tag.put("MagnifierMissesBySeat", seatMissesTag);
        }

        ListTag caughtBluffsTag = new ListTag();
        for (Map.Entry<Integer, Integer> entry : engine.getCaughtBluffsBySeatView().entrySet()) {
            CompoundTag cb = new CompoundTag();
            cb.putInt("Seat", entry.getKey());
            cb.putInt("Count", entry.getValue());
            caughtBluffsTag.add(cb);
        }
        if (!caughtBluffsTag.isEmpty()) {
            tag.put("CaughtBluffsBySeat", caughtBluffsTag);
        }
        if (engine.isFinalBluffCheckActive()) {
            tag.putBoolean("FinalBluffCheckPending", true);
            tag.putBoolean("FinalBluffCheckDefenderTook", engine.isPendingFinalBoutDefenderTook());
            tag.putInt("FinalBluffCheckBaseTicks", engine.getFinalBluffCheckRemainingTicks());
            tag.putInt("FinalBluffCheckHardCapTicks", engine.getFinalBluffCheckHardCapRemainingTicks());
        }
    }

    public static void loadNbt(DurakGameEngine engine, CompoundTag tag) {
        if (tag.contains("DurakGameMode")) {
            engine.setMode(DurakGameMode.fromId(tag.getInt("DurakGameMode")));
        }
        if (tag.contains("BluffEnabled")) {
            engine.setBluffEnabled(tag.getBoolean("BluffEnabled"));
        }
        if (tag.contains("EpoletsEnabled")) {
            engine.setEpoletsEnabled(tag.getBoolean("EpoletsEnabled"));
        }
        if (tag.contains("BotCount")) {
            engine.setBotCount(tag.getInt("BotCount"));
        }
        if (tag.contains("RoundsPlayed")) {
            engine.setRoundsPlayed(tag.getInt("RoundsPlayed"));
        }
        if (tag.hasUUID("LastLoserUuid")) {
            engine.setLastLoserUuid(tag.getUUID("LastLoserUuid"));
        } else {
            engine.setLastLoserUuid(null);
        }
        if (tag.contains("SessionStats", Tag.TAG_LIST)) {
            ListTag statsList = tag.getList("SessionStats", Tag.TAG_COMPOUND);
            for (int i = 0; i < statsList.size(); i++) {
                CompoundTag st = statsList.getCompound(i);
                if (st.hasUUID("Uuid")) {
                    engine.putSessionStats(st.getUUID("Uuid"), new DurakPlayerSessionStats(
                            st.getInt("Wins"),
                            st.getInt("Losses"),
                            st.getInt("Draws"),
                            st.getInt("Epolet"),
                            st.getBoolean("Bluffed"),
                            st.getInt("MagnifierMisses")
                    ));
                }
            }
        }
        if (tag.contains("MagnifierMissesBySeat", Tag.TAG_LIST)) {
            ListTag seatMissesTag = tag.getList("MagnifierMissesBySeat", Tag.TAG_COMPOUND);
            for (int i = 0; i < seatMissesTag.size(); i++) {
                CompoundTag sm = seatMissesTag.getCompound(i);
                engine.setMagnifierMissesForSeat(sm.getInt("Seat"), sm.getInt("Misses"));
            }
        }
        if (tag.contains("CaughtBluffsBySeat", Tag.TAG_LIST)) {
            ListTag caughtBluffsTag = tag.getList("CaughtBluffsBySeat", Tag.TAG_COMPOUND);
            for (int i = 0; i < caughtBluffsTag.size(); i++) {
                CompoundTag cb = caughtBluffsTag.getCompound(i);
                engine.setCaughtBluffsForSeat(cb.getInt("Seat"), cb.getInt("Count"));
            }
        }
        if (tag.getBoolean("FinalBluffCheckPending") && engine.isFinalBluffCheckActive()) {
            engine.completeDeferredFinalBoutIfActive();
        }
    }

    public static float[] assignSeatAngles(List<DurakPlayerSeatState> players, @Nullable Map<UUID, Float> humanSeatAngles) {
        return assignSeatAngles(players, humanSeatAngles, TableChairSlots.SLOTS);
    }

    /**
     * Assigns each participant the angle of its chair slot in {@code tableSlots} (the slot list for
     * the table's ACTUAL facing). The participant's authoritative {@code chairSlotIndex} always wins;
     * angles are only a fallback. Slots are never pre-reserved from angles, so a bot can never be
     * pushed onto a human's chair.
     */
    public static float[] assignSeatAngles(List<DurakPlayerSeatState> players,
                                           @Nullable Map<UUID, Float> humanSeatAngles,
                                           List<TableChairSlots.Slot> tableSlots) {
        float[] seatAngles = new float[players.size()];
        Arrays.fill(seatAngles, Float.NaN);
        boolean[] assigned = new boolean[players.size()];
        boolean[] usedSlots = new boolean[tableSlots.size()];

        // Pass 0: honor authoritative chairSlotIndex stored directly on each participant
        for (int i = 0; i < players.size(); i++) {
            DurakPlayerSeatState ps = players.get(i);
            int slotIdx = ps.getChairSlotIndex();
            if (slotIdx >= 0 && slotIdx < tableSlots.size() && !usedSlots[slotIdx]) {
                TableChairSlots.Slot slot = tableSlots.get(slotIdx);
                seatAngles[i] = slot.angleRad();
                usedSlots[slotIdx] = true;
                assigned[i] = true;
            }
        }

        // Pass 1: fallback to locked/physical angles for participants without a slot index
        for (int i = 0; i < players.size(); i++) {
            if (assigned[i]) {
                continue;
            }
            DurakPlayerSeatState ps = players.get(i);
            Float lockedAng = humanSeatAngles != null ? humanSeatAngles.get(ps.getUuid()) : null;
            if (lockedAng != null && Float.isFinite(lockedAng)) {
                TableChairSlots.Slot slot = TableChairSlots.findClosestSlotToAngle(tableSlots, lockedAng);
                if (!usedSlots[slot.index()]) {
                    seatAngles[i] = slot.angleRad();
                    usedSlots[slot.index()] = true;
                    assigned[i] = true;
                }
            }
        }

        // Pass 2: unanchored human players in the match (e.g. after world reload)
        for (int i = 0; i < players.size(); i++) {
            DurakPlayerSeatState ps = players.get(i);
            if (assigned[i] || BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                continue;
            }
            for (TableChairSlots.Slot slot : tableSlots) {
                if (!usedSlots[slot.index()]) {
                    usedSlots[slot.index()] = true;
                    seatAngles[i] = slot.angleRad();
                    assigned[i] = true;
                    break;
                }
            }
        }

        // Pass 3: bots take remaining free slots
        for (int i = 0; i < players.size(); i++) {
            DurakPlayerSeatState ps = players.get(i);
            if (assigned[i] || !BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                continue;
            }
            for (TableChairSlots.Slot slot : tableSlots) {
                if (!usedSlots[slot.index()]) {
                    usedSlots[slot.index()] = true;
                    seatAngles[i] = slot.angleRad();
                    assigned[i] = true;
                    break;
                }
            }
        }

        return seatAngles;
    }

    public static CompoundTag writeWorldViewTag(DurakGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        return writeWorldViewTag(engine, humanSeatAngles, Direction.NORTH);
    }

    public static CompoundTag writeWorldViewTag(DurakGameEngine engine, Map<UUID, Float> humanSeatAngles,
                                                Direction tableFacing) {
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForFacing(tableFacing);
        CompoundTag view = new CompoundTag();
        view.putByte("Phase", (byte) engine.getPhase().getId());
        view.putByte("Trump", (byte) (engine.getTrumpSuit() != null ? engine.getTrumpSuit().getId() : -1));
        view.putByte("Bottom", (byte) (engine.getBottomTrumpCard() != null ? engine.getBottomTrumpCard().getId() : -1));
        view.putInt("Deck", engine.getDeckCount());
        view.putInt("Discard", engine.getDiscardCount());

        ListTag slotsTag = new ListTag();
        for (DurakTableSlot slot : engine.getTableSlotsView()) {
            CompoundTag st = new CompoundTag();
            st.putByte("A", (byte) slot.getAttackCard().getId());
            st.putByte("D", (byte) (slot.getDefenseCard() != null ? slot.getDefenseCard().getId() : -1));
            slotsTag.add(st);
        }
        view.put("Slots", slotsTag);

        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        List<DurakPlayerSeatState> activePlayers = new ArrayList<>(players.size());
        for (DurakPlayerSeatState ps : players) {
            activePlayers.add(ps);
        }
        float[] seatAngles = assignSeatAngles(activePlayers, humanSeatAngles, tableSlots);

        ListTag seatsTag = new ListTag();
        UUID mainAtk = engine.getMainAttackerUuid();
        UUID def = engine.getDefenderUuid();
        DurakGamePhase phase = engine.getPhase();
        boolean throwInPhase = phase == DurakGamePhase.ATTACKING
                || phase == DurakGamePhase.DEFENDING
                || phase == DurakGamePhase.TAKING_THROW_IN;

        for (int i = 0; i < activePlayers.size(); i++) {
            DurakPlayerSeatState ps = activePlayers.get(i);
            boolean passed = engine.hasPassedThisBout(ps.getUuid());
            boolean finished = ps.isFinished();
            boolean isNeighborOfDefender = throwInPhase && ps.isActive()
                    && !Objects.equals(ps.getUuid(), mainAtk)
                    && !Objects.equals(ps.getUuid(), def)
                    && !passed
                    && engine.canPlayerThrowIn(i);
            int slotIdx = Float.isFinite(seatAngles[i])
                    ? TableChairSlots.findClosestSlotToAngle(tableSlots, seatAngles[i]).index()
                    : Math.min(i, tableSlots.size() - 1);
            CompoundTag pt = new CompoundTag();
            pt.putUUID("Id", ps.getUuid());
            pt.putString("Nm", ps.getName());
            pt.putFloat("Ang", seatAngles[i]);
            pt.putByte("Sl", (byte) slotIdx);
            pt.putInt("Cnt", ps.getHand().size());
            pt.putBoolean("Atk", Objects.equals(ps.getUuid(), mainAtk));
            pt.putBoolean("Def", Objects.equals(ps.getUuid(), def));
            pt.putBoolean("Pas", passed);
            pt.putBoolean("Fin", finished);
            pt.putBoolean("Thr", isNeighborOfDefender);
            pt.putBoolean("Lft", ps.isLeftTable() && !BotIdentityRegistry.isBotUuid(ps.getUuid()));
            seatsTag.add(pt);
        }
        view.put("Seats", seatsTag);
        Card proofCard = engine.getFirstTurnProofCard();
        UUID proofPlayer = engine.getFirstTurnProofPlayerUuid();
        view.putByte("PrfC", (byte) (proofCard != null ? proofCard.getId() : -1));
        if (proofPlayer != null) {
            view.putUUID("PrfP", proofPlayer);
        }
        view.putBoolean("BluffOn", engine.isBluffEnabled());
        ListTag magTag = new ListTag();
        for (DurakWorldRenderState.MagnifierHolderVisual holder : engine.getActiveMagnifierHolders()) {
            CompoundTag mt = new CompoundTag();
            mt.putUUID("Id", holder.playerUuid());
            mt.putString("Nm", holder.displayName() != null ? holder.displayName() : "");
            mt.putByte("Sl", (byte) holder.seatIndex());
            mt.putBoolean("Bot", holder.isBot());
            mt.putFloat("X", holder.tableX());
            mt.putFloat("Z", holder.tableZ());
            magTag.add(mt);
        }
        view.put("Mags", magTag);
        view.putBoolean("EpAw", engine.isLastMatchEpoletsAwarded());
        return view;
    }

    public static DurakWorldRenderState readWorldViewTag(CompoundTag view) {
        DurakGamePhase phase = DurakGamePhase.fromId(view.getByte("Phase"));
        int trumpId = view.getByte("Trump");
        Suit trump = trumpId >= 0 ? Suit.fromId(trumpId) : null;
        int bottomId = view.getByte("Bottom");
        Card bottom = bottomId >= 0 ? Card.fromId(bottomId) : null;
        int deckCount = view.getInt("Deck");
        int discardCount = view.getInt("Discard");

        List<DurakClientSnapshot.TableSlotView> slots = new ArrayList<>();
        ListTag slotsTag = view.getList("Slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < slotsTag.size(); i++) {
            CompoundTag st = slotsTag.getCompound(i);
            Card a = Card.fromId(st.getByte("A"));
            int dId = st.getByte("D");
            Card d = dId >= 0 ? Card.fromId(dId) : null;
            slots.add(new DurakClientSnapshot.TableSlotView(a, d));
        }

        List<DurakWorldRenderState.SeatVisual> seats = new ArrayList<>();
        ListTag seatsTag = view.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < seatsTag.size(); i++) {
            CompoundTag pt = seatsTag.getCompound(i);
            UUID id = pt.hasUUID("Id") ? pt.getUUID("Id") : new UUID(0L, i);
            String name = pt.contains("Nm", Tag.TAG_STRING) ? pt.getString("Nm") : "";
            float ang = pt.getFloat("Ang");
            int slotIdx = pt.contains("Sl", Tag.TAG_BYTE)
                    ? (pt.getByte("Sl") & 0xFF)
                    : (Float.isFinite(ang) ? TableChairSlots.findClosestSlotToAngle(ang).index() : Math.min(i, TableChairSlots.SLOTS.size() - 1));
            seats.add(new DurakWorldRenderState.SeatVisual(
                    id,
                    name,
                    ang,
                    slotIdx,
                    pt.getInt("Cnt"),
                    pt.getBoolean("Atk"),
                    pt.getBoolean("Def"),
                    pt.getBoolean("Pas"),
                    pt.getBoolean("Fin"),
                    pt.getBoolean("Thr"),
                    pt.getBoolean("Lft")
            ));
        }

        int proofCardId = view.contains("PrfC", Tag.TAG_BYTE) ? view.getByte("PrfC") : -1;
        Card proofCard = proofCardId >= 0 ? Card.fromId(proofCardId) : null;
        UUID proofPlayer = view.hasUUID("PrfP") ? view.getUUID("PrfP") : null;
        boolean bluffEnabled = !view.contains("BluffOn") || view.getBoolean("BluffOn");

        List<DurakWorldRenderState.MagnifierHolderVisual> magHolders = new ArrayList<>();
        if (view.contains("Mags", Tag.TAG_LIST)) {
            ListTag magTag = view.getList("Mags", Tag.TAG_COMPOUND);
            for (int i = 0; i < magTag.size(); i++) {
                CompoundTag mt = magTag.getCompound(i);
                if (mt.hasUUID("Id")) {
                    UUID holderId = mt.getUUID("Id");
                    boolean isBot = mt.contains("Bot") ? mt.getBoolean("Bot") : BotIdentityRegistry.isBotUuid(holderId);
                    magHolders.add(new DurakWorldRenderState.MagnifierHolderVisual(
                            holderId,
                            mt.getString("Nm"),
                            mt.getByte("Sl") & 0xFF,
                            isBot,
                            mt.getFloat("X"),
                            mt.getFloat("Z")
                    ));
                }
            }
        }

        boolean lastMatchEpoletsAwarded = view.getBoolean("EpAw");

        return new DurakWorldRenderState(
                phase, trump, bottom, deckCount, discardCount, slots, seats,
                proofCard, proofPlayer, bluffEnabled, magHolders, lastMatchEpoletsAwarded);
    }
}
