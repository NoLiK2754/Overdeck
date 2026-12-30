package com.overdeck.games.devyatka.common;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.devyatka.engine.DevyatkaAction;
import com.overdeck.games.devyatka.engine.DevyatkaClientSnapshot;
import com.overdeck.games.devyatka.engine.DevyatkaDeckSize;
import com.overdeck.games.devyatka.engine.DevyatkaEndMode;
import com.overdeck.games.devyatka.engine.DevyatkaEvent;
import com.overdeck.games.devyatka.engine.DevyatkaGameEngine;
import com.overdeck.games.devyatka.engine.DevyatkaPhase;
import com.overdeck.games.devyatka.engine.DevyatkaPlayerSeatState;
import com.overdeck.games.devyatka.engine.DevyatkaPlayerSessionStats;
import com.overdeck.games.devyatka.engine.DevyatkaSuitTrack;
import com.overdeck.games.devyatka.engine.DevyatkaWorldRenderState;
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
 * Network StreamCodecs, NBT persistence, and 3D world-view serializers for Devyatka (Nines).
 */
public final class DevyatkaCodecs {
    private DevyatkaCodecs() {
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

    private static void writeOptRank(RegistryFriendlyByteBuf buf, @Nullable Rank rank) {
        buf.writeByte(rank != null ? rank.ordinal() : -1);
    }

    @Nullable
    private static Rank readOptRank(RegistryFriendlyByteBuf buf) {
        int ord = buf.readByte();
        return ord >= 0 && ord < Rank.values().length ? Rank.fromOrdinal(ord) : null;
    }

    public static void encodeAction(RegistryFriendlyByteBuf buf, DevyatkaAction action) {
        buf.writeVarInt(action.type().ordinal());
        buf.writeVarInt(action.value());
    }

    public static DevyatkaAction decodeAction(RegistryFriendlyByteBuf buf) {
        return new DevyatkaAction(DevyatkaAction.ActionType.fromOrdinal(buf.readVarInt()), buf.readVarInt());
    }

    public static void encodeEvent(RegistryFriendlyByteBuf buf, DevyatkaEvent event) {
        buf.writeVarInt(event.type().ordinal());
        writeOptUuid(buf, event.actorUuid());
        buf.writeVarInt(event.valueA());
        buf.writeVarInt(event.valueB());
    }

    public static DevyatkaEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return new DevyatkaEvent(
                DevyatkaEvent.EventType.fromOrdinal(buf.readVarInt()),
                readOptUuid(buf),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void encodeSnapshot(RegistryFriendlyByteBuf buf, DevyatkaClientSnapshot s) {
        buf.writeByte(s.phase().ordinal());
        buf.writeByte(s.deckSize().ordinal());
        buf.writeByte(s.endMode().ordinal());
        buf.writeBoolean(s.freePassEnabled());
        buf.writeVarInt(s.selectedCatalogIndex());
        buf.writeVarInt(s.roundsPlayed());
        buf.writeByte(s.lobbyBotCount());

        writeOptUuid(buf, s.hostUuid());
        writeOptUuid(buf, s.viewerUuid());
        buf.writeBoolean(s.spectator());
        writeOptUuid(buf, s.activePlayerUuid());
        buf.writeBoolean(s.firstTurn());
        buf.writeVarInt(s.consecutivePasses());
        buf.writeBoolean(s.canPlayCard());
        buf.writeBoolean(s.canPass());

        buf.writeVarInt(s.legalCardIds().size());
        for (int id : s.legalCardIds()) {
            buf.writeByte(id);
        }

        buf.writeVarInt(s.viewerHand().size());
        for (Card c : s.viewerHand()) {
            buf.writeByte(c.getId());
        }

        buf.writeVarInt(s.tracks().size());
        for (DevyatkaClientSnapshot.TrackView tv : s.tracks()) {
            buf.writeByte(tv.suit().ordinal());
            buf.writeBoolean(tv.opened());
            writeOptRank(buf, tv.low());
            writeOptRank(buf, tv.high());
        }

        writeOptCard(buf, s.lastPlayedCard());
        writeOptUuid(buf, s.lastPlayedByUuid());
        writeOptUuid(buf, s.winnerUuid());

        buf.writeUtf(s.pausedMissingNames() != null ? s.pausedMissingNames() : "", 128);
        buf.writeByte(s.pauseReplaceVoteCount());
        buf.writeByte(s.pauseReplaceVotesRequired());
        buf.writeBoolean(s.viewerVotedReplace());

        buf.writeUtf(s.statusKey() != null ? s.statusKey() : "", 128);
        buf.writeUtf(s.statusArg1() != null ? s.statusArg1() : "", 64);
        buf.writeUtf(s.statusArg2() != null ? s.statusArg2() : "", 64);
        buf.writeVarInt(s.autoContinueTicks());

        buf.writeVarInt(s.players().size());
        for (DevyatkaClientSnapshot.PlayerView p : s.players()) {
            buf.writeUUID(p.uuid());
            buf.writeUtf(p.name(), 64);
            buf.writeByte(p.chairSlotIndex());
            buf.writeVarInt(p.cardCount());
            buf.writeByte(p.finishPlace());
            int flags = (p.activeTurn() ? 1 : 0)
                    | (p.passedLastTurn() ? 2 : 0)
                    | (p.leftTable() ? 4 : 0);
            buf.writeByte(flags);
            buf.writeVarInt(p.wins());
            buf.writeVarInt(p.losses());
            buf.writeVarInt(p.remainingRankSum());
        }
    }

    public static DevyatkaClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        DevyatkaPhase phase = DevyatkaPhase.fromOrdinal(buf.readByte());
        DevyatkaDeckSize deckSize = DevyatkaDeckSize.fromOrdinal(buf.readByte());
        DevyatkaEndMode endMode = DevyatkaEndMode.fromOrdinal(buf.readByte());
        boolean freePass = buf.readBoolean();
        int catalogIdx = buf.readVarInt();
        int roundsPlayed = buf.readVarInt();
        int lobbyBotCount = buf.readByte();

        UUID hostUuid = readOptUuid(buf);
        UUID viewerUuid = readOptUuid(buf);
        boolean spectator = buf.readBoolean();
        UUID activeUuid = readOptUuid(buf);
        boolean firstTurn = buf.readBoolean();
        int consecutivePasses = buf.readVarInt();
        boolean canPlayCard = buf.readBoolean();
        boolean canPass = buf.readBoolean();

        int legalCount = buf.readVarInt();
        List<Integer> legalIds = new ArrayList<>(legalCount);
        for (int i = 0; i < legalCount; i++) {
            legalIds.add((int) buf.readByte());
        }

        int handSize = buf.readVarInt();
        List<Card> viewerHand = new ArrayList<>(handSize);
        for (int i = 0; i < handSize; i++) {
            int id = buf.readByte();
            if (id >= 0 && id < Card.TOTAL_CARDS) {
                viewerHand.add(Card.fromId(id));
            }
        }

        int trackCount = buf.readVarInt();
        List<DevyatkaClientSnapshot.TrackView> tracks = new ArrayList<>(trackCount);
        for (int i = 0; i < trackCount; i++) {
            Suit suit = Suit.fromId(buf.readByte());
            boolean opened = buf.readBoolean();
            Rank low = readOptRank(buf);
            Rank high = readOptRank(buf);
            tracks.add(new DevyatkaClientSnapshot.TrackView(suit, opened, low, high));
        }

        Card lastPlayedCard = readOptCard(buf);
        UUID lastPlayedByUuid = readOptUuid(buf);
        UUID winnerUuid = readOptUuid(buf);

        String pausedNames = buf.readUtf(128);
        int pauseVotes = buf.readByte();
        int pauseNeeded = buf.readByte();
        boolean viewerVoted = buf.readBoolean();

        String statusKey = buf.readUtf(128);
        String statusArg1 = buf.readUtf(64);
        String statusArg2 = buf.readUtf(64);
        int autoContinueTicks = buf.readVarInt();

        int playerCount = buf.readVarInt();
        List<DevyatkaClientSnapshot.PlayerView> players = new ArrayList<>(playerCount);
        for (int i = 0; i < playerCount; i++) {
            UUID pid = buf.readUUID();
            String name = buf.readUtf(64);
            int slotIdx = buf.readByte();
            int cardCount = buf.readVarInt();
            int finishPlace = buf.readByte();
            int flags = buf.readByte();
            int wins = buf.readVarInt();
            int losses = buf.readVarInt();
            int rankSum = buf.readVarInt();
            players.add(new DevyatkaClientSnapshot.PlayerView(
                    pid, name, slotIdx, cardCount, finishPlace,
                    (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                    wins, losses, rankSum
            ));
        }

        return new DevyatkaClientSnapshot(
                phase, deckSize, endMode, freePass, catalogIdx, roundsPlayed, lobbyBotCount,
                hostUuid, viewerUuid, spectator, activeUuid, firstTurn, consecutivePasses,
                canPlayCard, canPass, legalIds, viewerHand, tracks,
                lastPlayedCard, lastPlayedByUuid, winnerUuid,
                pausedNames, pauseVotes, pauseNeeded, viewerVoted,
                statusKey, statusArg1, statusArg2, autoContinueTicks, players
        );
    }

    public static void saveNbt(DevyatkaGameEngine engine, CompoundTag tag) {
        tag.putInt("DeckSize", engine.getDeckSize().ordinal());
        tag.putInt("EndMode", engine.getEndMode().ordinal());
        tag.putBoolean("FreePass", engine.isFreePassEnabled());
        tag.putInt("BotCount", engine.getLobbyBotCount());
        tag.putInt("CatalogIndex", engine.getSelectedCatalogIndex());
        tag.putInt("RoundsPlayed", engine.getRoundsPlayed());

        ListTag statsList = new ListTag();
        for (Map.Entry<UUID, DevyatkaPlayerSessionStats> entry : engine.getSessionStatsView().entrySet()) {
            CompoundTag st = new CompoundTag();
            st.putUUID("Id", entry.getKey());
            st.putInt("Wins", entry.getValue().wins());
            st.putInt("Losses", entry.getValue().losses());
            statsList.add(st);
        }
        tag.put("Stats", statsList);
    }

    public static void loadNbt(DevyatkaGameEngine engine, CompoundTag tag) {
        if (tag.contains("DeckSize", Tag.TAG_INT)) {
            engine.setDeckSize(DevyatkaDeckSize.fromOrdinal(tag.getInt("DeckSize")));
        }
        if (tag.contains("EndMode", Tag.TAG_INT)) {
            engine.setEndMode(DevyatkaEndMode.fromOrdinal(tag.getInt("EndMode")));
        }
        if (tag.contains("FreePass", Tag.TAG_BYTE)) {
            engine.setFreePassEnabled(tag.getBoolean("FreePass"));
        }
        if (tag.contains("BotCount", Tag.TAG_INT)) {
            engine.setLobbyBotCount(tag.getInt("BotCount"));
        }
        if (tag.contains("CatalogIndex", Tag.TAG_INT)) {
            engine.setSelectedCatalogIndex(tag.getInt("CatalogIndex"));
        }
        if (tag.contains("RoundsPlayed", Tag.TAG_INT)) {
            engine.setRoundsPlayed(tag.getInt("RoundsPlayed"));
        }

        if (tag.contains("Stats", Tag.TAG_LIST)) {
            ListTag statsList = tag.getList("Stats", Tag.TAG_COMPOUND);
            for (int i = 0; i < statsList.size(); i++) {
                CompoundTag st = statsList.getCompound(i);
                if (st.hasUUID("Id")) {
                    engine.putSessionStats(st.getUUID("Id"),
                            new DevyatkaPlayerSessionStats(st.getInt("Wins"), st.getInt("Losses")));
                }
            }
        }
    }

    public static CompoundTag writeWorldState(DevyatkaGameEngine engine, Map<UUID, Float> humanSeatAngles,
                                              Direction tableFacing) {
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForFacing(tableFacing);
        CompoundTag view = new CompoundTag();
        view.putInt("Phase", engine.getPhase().ordinal());
        view.putInt("DeckSize", engine.getDeckSize().ordinal());
        UUID activeUuid = engine.getActivePlayerUuid();
        if (activeUuid != null) {
            view.putUUID("Active", activeUuid);
        }
        view.putBoolean("FirstTurn", engine.getBoard().isEmpty());
        Card lastPlayed = engine.getLastPlayedCard();
        view.putInt("LastPlayed", lastPlayed != null ? lastPlayed.getId() : -1);

        ListTag tracksTag = new ListTag();
        for (Suit s : Suit.values()) {
            DevyatkaSuitTrack t = engine.getBoard().getTrack(s);
            CompoundTag tt = new CompoundTag();
            tt.putInt("Suit", s.ordinal());
            tt.putBoolean("Opened", t.isOpened());
            tt.putInt("Low", t.getLow() != null ? t.getLow().ordinal() : -1);
            tt.putInt("High", t.getHigh() != null ? t.getHigh().ordinal() : -1);
            tracksTag.add(tt);
        }
        view.put("Tracks", tracksTag);

        ListTag seatsTag = new ListTag();
        if (engine.getPhase() == DevyatkaPhase.LOBBY) {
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
                st.putInt("Place", 0);
                st.putBoolean("ActiveTurn", false);
                st.putBoolean("Passed", false);
                st.putBoolean("Left", false);
                seatsTag.add(st);
            }
        } else {
            for (DevyatkaPlayerSeatState ps : engine.getMatchPlayersView()) {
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
                st.putInt("Place", ps.getFinishPlace());
                st.putBoolean("ActiveTurn", engine.getPhase() == DevyatkaPhase.PLAYING
                        && Objects.equals(ps.getUuid(), activeUuid));
                st.putBoolean("Passed", ps.isPassedLastTurn());
                st.putBoolean("Left", ps.isLeftTable());
                seatsTag.add(st);
            }
        }
        view.put("Seats", seatsTag);
        return view;
    }

    public static DevyatkaWorldRenderState readWorldState(CompoundTag view) {
        DevyatkaPhase phase = DevyatkaPhase.fromOrdinal(view.getInt("Phase"));
        DevyatkaDeckSize deckSize = DevyatkaDeckSize.fromOrdinal(view.getInt("DeckSize"));
        UUID active = view.hasUUID("Active") ? view.getUUID("Active") : null;
        boolean firstTurn = view.getBoolean("FirstTurn");
        int lpId = view.contains("LastPlayed") ? view.getInt("LastPlayed") : -1;
        Card lastPlayed = lpId >= 0 && lpId < Card.TOTAL_CARDS ? Card.fromId(lpId) : null;

        List<DevyatkaWorldRenderState.TrackVisual> tracks = new ArrayList<>(4);
        ListTag tracksTag = view.getList("Tracks", Tag.TAG_COMPOUND);
        for (int i = 0; i < tracksTag.size(); i++) {
            CompoundTag tt = tracksTag.getCompound(i);
            Suit s = Suit.fromId(tt.getInt("Suit"));
            boolean opened = tt.getBoolean("Opened");
            int lowOrd = tt.contains("Low") ? tt.getInt("Low") : -1;
            int highOrd = tt.contains("High") ? tt.getInt("High") : -1;
            Rank low = (opened && lowOrd >= 0 && lowOrd < Rank.values().length) ? Rank.fromOrdinal(lowOrd) : null;
            Rank high = (opened && highOrd >= 0 && highOrd < Rank.values().length) ? Rank.fromOrdinal(highOrd) : null;
            tracks.add(new DevyatkaWorldRenderState.TrackVisual(s, opened, low, high));
        }

        List<DevyatkaWorldRenderState.SeatVisual> seats = new ArrayList<>();
        ListTag seatsTag = view.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < seatsTag.size(); i++) {
            CompoundTag st = seatsTag.getCompound(i);
            if (!st.hasUUID("Id")) continue;
            seats.add(new DevyatkaWorldRenderState.SeatVisual(
                    st.getUUID("Id"),
                    st.getString("Name"),
                    st.getFloat("Angle"),
                    st.contains("SlotIdx") ? st.getInt("SlotIdx") : -1,
                    st.getInt("Cards"),
                    st.getInt("Place"),
                    st.getBoolean("ActiveTurn"),
                    st.getBoolean("Passed"),
                    st.getBoolean("Left")
            ));
        }
        return new DevyatkaWorldRenderState(phase, deckSize, active, firstTurn, tracks, lastPlayed, seats);
    }

    public static List<Float> getActiveBotSeatAngles(DevyatkaGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        List<Float> list = new ArrayList<>();
        for (DevyatkaPlayerSeatState ps : engine.getMatchPlayersView()) {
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
