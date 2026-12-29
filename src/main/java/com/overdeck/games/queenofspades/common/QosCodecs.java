package com.overdeck.games.queenofspades.common;

import com.overdeck.core.card.Card;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.queenofspades.engine.QosAction;
import com.overdeck.games.queenofspades.engine.QosClientSnapshot;
import com.overdeck.games.queenofspades.engine.QosDeckSize;
import com.overdeck.games.queenofspades.engine.QosEvent;
import com.overdeck.games.queenofspades.engine.QosGameEngine;
import com.overdeck.games.queenofspades.engine.QosGameMode;
import com.overdeck.games.queenofspades.engine.QosPairRule;
import com.overdeck.games.queenofspades.engine.QosPhase;
import com.overdeck.games.queenofspades.engine.QosPlayerSeatState;
import com.overdeck.games.queenofspades.engine.QosPlayerSessionStats;
import com.overdeck.games.queenofspades.engine.QosWorldRenderState;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Network StreamCodecs, NBT persistence, and 3D world-view serializers for Queen of Spades.
 */
public final class QosCodecs {
    private QosCodecs() {
    }

    private static void writeOptUuid(RegistryFriendlyByteBuf buf, @Nullable UUID uuid) {
        buf.writeBoolean(uuid != null);
        if (uuid != null) buf.writeUUID(uuid);
    }

    @Nullable
    private static UUID readOptUuid(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readUUID() : null;
    }

    private static void writeOptCard(RegistryFriendlyByteBuf buf, @Nullable Card card) {
        buf.writeByte(card != null ? card.getId() : -1);
    }

    @Nullable
    private static Card readOptCard(RegistryFriendlyByteBuf buf) {
        int id = buf.readByte();
        return id >= 0 && id < Card.TOTAL_CARDS ? Card.fromId(id) : null;
    }

    public static void encodeAction(RegistryFriendlyByteBuf buf, QosAction action) {
        buf.writeVarInt(action.type().ordinal());
        buf.writeVarInt(action.value());
    }

    public static QosAction decodeAction(RegistryFriendlyByteBuf buf) {
        return new QosAction(QosAction.ActionType.fromOrdinal(buf.readVarInt()), buf.readVarInt());
    }

    public static void encodeEvent(RegistryFriendlyByteBuf buf, QosEvent event) {
        buf.writeVarInt(event.type().ordinal());
        writeOptUuid(buf, event.actorUuid());
        buf.writeVarInt(event.cardAId());
        buf.writeVarInt(event.cardBId());
    }

    public static QosEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return new QosEvent(
                QosEvent.EventType.fromOrdinal(buf.readVarInt()),
                readOptUuid(buf),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void encodeSnapshot(RegistryFriendlyByteBuf buf, QosClientSnapshot s) {
        buf.writeByte(s.phase().getId());
        buf.writeByte(s.deckSize().getId());
        buf.writeByte(s.pairRule().getId());
        buf.writeBoolean(s.autoDiscardPairs());
        buf.writeByte(s.gameMode().getId());
        buf.writeVarInt(s.selectedCatalogIndex());

        writeOptUuid(buf, s.hostUuid());
        buf.writeUUID(s.viewerUuid());
        buf.writeBoolean(s.spectator());

        buf.writeVarInt(s.myHand().size());
        for (Card c : s.myHand()) {
            buf.writeByte(c.getId());
        }

        writeOptUuid(buf, s.donorUuid());
        writeOptUuid(buf, s.drawerUuid());
        buf.writeVarInt(s.donorCardCount());
        buf.writeVarInt(s.donorShuffleCount());
        buf.writeVarInt(s.botHoverDonorIndex());
        writeOptCard(buf, s.lastDrawnCard());

        buf.writeVarInt(s.lastDiscardedPair().size());
        for (Card c : s.lastDiscardedPair()) {
            buf.writeByte(c.getId());
        }
        buf.writeVarInt(s.discardPileCount());
        writeOptCard(buf, s.revealedQueenCard());
        writeOptUuid(buf, s.finalHolderUuid());

        buf.writeVarInt(s.players().size());
        for (QosClientSnapshot.PlayerPublicInfo p : s.players()) {
            buf.writeUUID(p.uuid());
            buf.writeUtf(p.name(), 64);
            buf.writeByte(p.chairSlotIndex());
            buf.writeVarInt(p.cardCount());
            int flags = (p.bot() ? 1 : 0)
                    | (p.host() ? 2 : 0)
                    | (p.safe() ? 4 : 0)
                    | (p.donor() ? 8 : 0)
                    | (p.drawer() ? 16 : 0)
                    | (p.leftTable() ? 32 : 0);
            buf.writeByte(flags);
            buf.writeVarInt(p.wins());
            buf.writeVarInt(p.losses());
        }

        buf.writeVarInt(s.currentlySeatedCount());
        buf.writeByte(s.botCount());
        buf.writeVarInt(s.roundsPlayed());
        buf.writeUtf(s.statusKey(), 128);
        buf.writeUtf(s.statusArg1(), 64);
        buf.writeUtf(s.statusArg2(), 64);
        buf.writeUtf(s.pausedPlayerName(), 64);
        buf.writeByte(s.pauseVotes());
        buf.writeByte(s.pauseVotesNeeded());

        int perms = (s.canEditSettings() ? 1 : 0)
                | (s.canAddBot() ? 2 : 0)
                | (s.canRemoveBot() ? 4 : 0)
                | (s.canStartGame() ? 8 : 0)
                | (s.canDiscardPair() ? 16 : 0)
                | (s.canShuffleHand() ? 32 : 0)
                | (s.canDrawFromDonor() ? 64 : 0)
                | (s.canNextRound() ? 128 : 0)
                | (s.canNewGame() ? 256 : 0)
                | (s.canReturnToLobby() ? 512 : 0)
                | (s.canVoteReplaceBot() ? 1024 : 0)
                | (s.canAbortPaused() ? 2048 : 0);
        buf.writeVarInt(perms);
        buf.writeVarInt(s.autoContinueTicks());
    }

    public static QosClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        QosPhase phase = QosPhase.fromId(buf.readByte());
        QosDeckSize deckSize = QosDeckSize.fromId(buf.readByte());
        QosPairRule pairRule = QosPairRule.fromId(buf.readByte());
        boolean autoDiscard = buf.readBoolean();
        QosGameMode mode = QosGameMode.fromId(buf.readByte());
        int catalogIdx = buf.readVarInt();

        UUID hostUuid = readOptUuid(buf);
        UUID viewerUuid = buf.readUUID();
        boolean spectator = buf.readBoolean();

        int handSize = buf.readVarInt();
        List<Card> myHand = new ArrayList<>(handSize);
        for (int i = 0; i < handSize; i++) {
            int id = buf.readByte();
            if (id >= 0 && id < Card.TOTAL_CARDS) myHand.add(Card.fromId(id));
        }

        UUID donorUuid = readOptUuid(buf);
        UUID drawerUuid = readOptUuid(buf);
        int donorCardCount = buf.readVarInt();
        int donorShuffleCount = buf.readVarInt();
        int botHoverIdx = buf.readVarInt();
        Card lastDrawn = readOptCard(buf);

        int pairSize = buf.readVarInt();
        List<Card> lastPair = new ArrayList<>(pairSize);
        for (int i = 0; i < pairSize; i++) {
            int id = buf.readByte();
            if (id >= 0 && id < Card.TOTAL_CARDS) lastPair.add(Card.fromId(id));
        }
        int discardCount = buf.readVarInt();
        Card revealedQueen = readOptCard(buf);
        UUID finalHolder = readOptUuid(buf);

        int pCount = buf.readVarInt();
        List<QosClientSnapshot.PlayerPublicInfo> players = new ArrayList<>(pCount);
        for (int i = 0; i < pCount; i++) {
            UUID pid = buf.readUUID();
            String name = buf.readUtf(64);
            int slotIdx = buf.readByte();
            int cardCount = buf.readVarInt();
            int flags = buf.readByte();
            int wins = buf.readVarInt();
            int losses = buf.readVarInt();
            players.add(new QosClientSnapshot.PlayerPublicInfo(
                    pid, name, slotIdx, cardCount,
                    (flags & 1) != 0,
                    (flags & 2) != 0,
                    (flags & 4) != 0,
                    (flags & 8) != 0,
                    (flags & 16) != 0,
                    (flags & 32) != 0,
                    wins, losses
            ));
        }

        int seatedCount = buf.readVarInt();
        int botCount = buf.readByte();
        int roundsPlayed = buf.readVarInt();
        String statusKey = buf.readUtf(128);
        String statusArg1 = buf.readUtf(64);
        String statusArg2 = buf.readUtf(64);
        String pausedName = buf.readUtf(64);
        int pauseVotes = buf.readByte();
        int pauseNeeded = buf.readByte();
        int perms = buf.readVarInt();
        int autoContinueTicks = buf.readVarInt();

        return new QosClientSnapshot(
                phase, deckSize, pairRule, autoDiscard, mode, catalogIdx,
                hostUuid, viewerUuid, spectator, myHand,
                donorUuid, drawerUuid, donorCardCount, donorShuffleCount, botHoverIdx,
                lastDrawn, lastPair, discardCount, revealedQueen, finalHolder,
                players, seatedCount, botCount, roundsPlayed,
                statusKey, statusArg1, statusArg2, pausedName, pauseVotes, pauseNeeded,
                (perms & 1) != 0,
                (perms & 2) != 0,
                (perms & 4) != 0,
                (perms & 8) != 0,
                (perms & 16) != 0,
                (perms & 32) != 0,
                (perms & 64) != 0,
                (perms & 128) != 0,
                (perms & 256) != 0,
                (perms & 512) != 0,
                (perms & 1024) != 0,
                (perms & 2048) != 0,
                autoContinueTicks
        );
    }

    public static void saveNbt(QosGameEngine engine, CompoundTag tag) {
        tag.putInt("DeckSize", engine.getDeckSize().getId());
        tag.putInt("PairRule", engine.getPairRule().getId());
        tag.putBoolean("AutoDiscard", engine.isAutoDiscardPairs());
        tag.putInt("GameMode", engine.getGameMode().getId());
        tag.putInt("BotCount", engine.getLobbyBotCount());
        tag.putInt("CatalogIndex", engine.getSelectedCatalogIndex());
        tag.putInt("RoundsPlayed", engine.getRoundsPlayed());

        ListTag statsList = new ListTag();
        for (Map.Entry<UUID, QosPlayerSessionStats> entry : engine.getSessionStatsView().entrySet()) {
            CompoundTag st = new CompoundTag();
            st.putUUID("Id", entry.getKey());
            st.putInt("Wins", entry.getValue().wins());
            st.putInt("Losses", entry.getValue().losses());
            statsList.add(st);
        }
        tag.put("Stats", statsList);
    }

    public static void loadNbt(QosGameEngine engine, CompoundTag tag) {
        if (tag.contains("DeckSize", Tag.TAG_INT)) engine.setDeckSize(QosDeckSize.fromId(tag.getInt("DeckSize")));
        if (tag.contains("PairRule", Tag.TAG_INT)) engine.setPairRule(QosPairRule.fromId(tag.getInt("PairRule")));
        if (tag.contains("AutoDiscard", Tag.TAG_BYTE)) engine.setAutoDiscardPairs(tag.getBoolean("AutoDiscard"));
        if (tag.contains("GameMode", Tag.TAG_INT)) engine.setGameMode(QosGameMode.fromId(tag.getInt("GameMode")));
        if (tag.contains("BotCount", Tag.TAG_INT)) engine.setLobbyBotCount(tag.getInt("BotCount"));
        if (tag.contains("CatalogIndex", Tag.TAG_INT)) engine.setSelectedCatalogIndex(tag.getInt("CatalogIndex"));
        if (tag.contains("RoundsPlayed", Tag.TAG_INT)) engine.setRoundsPlayed(tag.getInt("RoundsPlayed"));

        if (tag.contains("Stats", Tag.TAG_LIST)) {
            ListTag statsList = tag.getList("Stats", Tag.TAG_COMPOUND);
            for (int i = 0; i < statsList.size(); i++) {
                CompoundTag st = statsList.getCompound(i);
                if (st.hasUUID("Id")) {
                    engine.putSessionStats(st.getUUID("Id"), new QosPlayerSessionStats(st.getInt("Wins"), st.getInt("Losses")));
                }
            }
        }
    }

    public static CompoundTag writeWorldState(QosGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        return writeWorldState(engine, humanSeatAngles, Direction.NORTH);
    }

    public static CompoundTag writeWorldState(QosGameEngine engine, Map<UUID, Float> humanSeatAngles,
                                              Direction tableFacing) {
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForFacing(tableFacing);
        CompoundTag view = new CompoundTag();
        view.putInt("Phase", engine.getPhase().getId());
        UUID donorUuid = engine.getDonorUuid();
        UUID drawerUuid = engine.getDrawerUuid();
        if (donorUuid != null) view.putUUID("Donor", donorUuid);
        if (drawerUuid != null) view.putUUID("Drawer", drawerUuid);

        int donorCardCount = 0;
        int donorShuffleCount = 0;
        if (donorUuid != null) {
            for (QosPlayerSeatState ps : engine.getMatchPlayersView()) {
                if (ps.getUuid().equals(donorUuid)) {
                    donorCardCount = ps.getHand().size();
                    donorShuffleCount = ps.getShuffleCount();
                    break;
                }
            }
        }
        view.putInt("DonorCount", donorCardCount);
        view.putInt("DonorShuffle", donorShuffleCount);
        view.putInt("BotHover", engine.getBotHoverDonorIndex());
        view.putInt("DiscardCount", engine.getDiscardPileCount());

        int[] pairIds = engine.getLastDiscardedPairView().stream().mapToInt(Card::getId).toArray();
        view.putIntArray("LastPair", pairIds);

        Card revealed = engine.getRevealedQueenCard();
        view.putInt("RevealedQueen", revealed != null ? revealed.getId() : -1);

        ListTag seatsTag = new ListTag();
        if (engine.getPhase() == QosPhase.LOBBY) {
            for (var seat : engine.getCurrentlySeatedView()) {
                CompoundTag st = new CompoundTag();
                st.putUUID("Id", seat.uuid());
                st.putString("Name", seat.name());
                int slotIdx = seat.chairSlotIndex();
                float angle = (slotIdx >= 0 && slotIdx < tableSlots.size())
                        ? tableSlots.get(slotIdx).angleRad()
                        : 0.0F;
                st.putFloat("Angle", angle);
                st.putInt("SlotIdx", slotIdx);
                st.putInt("Cards", 0);
                st.putBoolean("Safe", false);
                st.putBoolean("Donor", false);
                st.putBoolean("Drawer", false);
                st.putBoolean("Left", false);
                seatsTag.add(st);
            }
        } else {
            for (QosPlayerSeatState ps : engine.getMatchPlayersView()) {
                CompoundTag st = new CompoundTag();
                st.putUUID("Id", ps.getUuid());
                st.putString("Name", ps.getName());
                int slotIdx = ps.getChairSlotIndex();
                float angle;
                if (slotIdx >= 0 && slotIdx < tableSlots.size()) {
                    angle = tableSlots.get(slotIdx).angleRad();
                } else {
                    Float humanAng = humanSeatAngles.get(ps.getUuid());
                    angle = humanAng != null ? humanAng : 0.0F;
                    slotIdx = TableChairSlots.findClosestSlotToAngle(tableSlots, angle).index();
                }
                st.putFloat("Angle", angle);
                st.putInt("SlotIdx", slotIdx);
                st.putInt("Cards", ps.getHand().size());
                st.putBoolean("Safe", ps.isSafe());
                st.putBoolean("Donor", Objects.equals(ps.getUuid(), donorUuid));
                st.putBoolean("Drawer", Objects.equals(ps.getUuid(), drawerUuid));
                st.putBoolean("Left", ps.isLeftTable());
                seatsTag.add(st);
            }
        }
        view.put("Seats", seatsTag);
        return view;
    }

    public static QosWorldRenderState readWorldState(CompoundTag view) {
        QosPhase phase = QosPhase.fromId(view.getInt("Phase"));
        UUID donor = view.hasUUID("Donor") ? view.getUUID("Donor") : null;
        UUID drawer = view.hasUUID("Drawer") ? view.getUUID("Drawer") : null;
        int donorCount = view.getInt("DonorCount");
        int donorShuffle = view.getInt("DonorShuffle");
        int botHover = view.contains("BotHover") ? view.getInt("BotHover") : -1;
        int discardCount = view.getInt("DiscardCount");

        List<Card> lastPair = new ArrayList<>();
        for (int id : view.getIntArray("LastPair")) {
            if (id >= 0 && id < Card.TOTAL_CARDS) lastPair.add(Card.fromId(id));
        }
        int rqId = view.contains("RevealedQueen") ? view.getInt("RevealedQueen") : -1;
        Card revealedQueen = rqId >= 0 && rqId < Card.TOTAL_CARDS ? Card.fromId(rqId) : null;

        List<QosWorldRenderState.SeatVisual> seats = new ArrayList<>();
        ListTag seatsTag = view.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < seatsTag.size(); i++) {
            CompoundTag st = seatsTag.getCompound(i);
            if (!st.hasUUID("Id")) continue;
            seats.add(new QosWorldRenderState.SeatVisual(
                    st.getUUID("Id"),
                    st.getString("Name"),
                    st.getFloat("Angle"),
                    st.contains("SlotIdx") ? st.getInt("SlotIdx") : -1,
                    st.getInt("Cards"),
                    st.getBoolean("Safe"),
                    st.getBoolean("Donor"),
                    st.getBoolean("Drawer"),
                    st.getBoolean("Left")
            ));
        }
        return new QosWorldRenderState(phase, donor, drawer, donorCount, donorShuffle, botHover,
                lastPair, discardCount, revealedQueen, seats);
    }

    public static List<Float> getActiveBotSeatAngles(QosGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        List<Float> list = new ArrayList<>();
        for (QosPlayerSeatState ps : engine.getMatchPlayersView()) {
            if (BotIdentityRegistry.isBotUuid(ps.getUuid())) {
                int slotIdx = ps.getChairSlotIndex();
                if (slotIdx >= 0 && slotIdx < TableChairSlots.SLOTS.size()) {
                    list.add(TableChairSlots.SLOTS.get(slotIdx).angleRad());
                } else {
                    Float a = humanSeatAngles.get(ps.getUuid());
                    if (a != null) list.add(a);
                }
            }
        }
        return list;
    }
}
