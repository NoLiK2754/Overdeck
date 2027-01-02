package com.overdeck.games.poker.common;

import com.overdeck.core.card.Card;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.network.TableCodecUtils;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.poker.engine.PokerAction;
import com.overdeck.games.poker.engine.PokerBlindLevel;
import com.overdeck.games.poker.engine.PokerClientSnapshot;
import com.overdeck.games.poker.engine.PokerDrawHint;
import com.overdeck.games.poker.engine.PokerEvent;
import com.overdeck.games.poker.engine.PokerGameEngine;
import com.overdeck.games.poker.engine.PokerGameMode;
import com.overdeck.games.poker.engine.PokerHandRank;
import com.overdeck.games.poker.engine.PokerHelperMode;
import com.overdeck.games.poker.engine.PokerLastAction;
import com.overdeck.games.poker.engine.PokerPhase;
import com.overdeck.games.poker.engine.PokerPlayerSeatState;
import com.overdeck.games.poker.engine.PokerStartingStack;
import com.overdeck.games.poker.engine.PokerWorldRenderState;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Symmetric network codecs and 3D world-view NBT serializers for Texas Hold'em Poker.
 * Enforces strict symmetric size caps on both encode and decode.
 */
public final class PokerCodecs {
    private static final int MAX_COMMUNITY = 5;
    private static final int MAX_HOLE_CARDS = 2;
    private static final int MAX_BEST_FIVE = 5;
    private static final int MAX_HIGHLIGHTS = 12;
    private static final int MAX_SEATS = 6;
    private static final int MAX_NAME_LEN = 64;
    private static final int MAX_STATUS_LEN = 128;

    private PokerCodecs() {
    }

    // ---- Action ----

    public static void encodeAction(RegistryFriendlyByteBuf buf, PokerAction action) {
        buf.writeVarInt(action.type().ordinal());
        buf.writeVarInt(action.value());
    }

    public static PokerAction decodeAction(RegistryFriendlyByteBuf buf) {
        return new PokerAction(PokerAction.ActionType.fromOrdinal(buf.readVarInt()), buf.readVarInt());
    }

    // ---- Event ----

    public static void encodeEvent(RegistryFriendlyByteBuf buf, PokerEvent event) {
        buf.writeVarInt(event.type().ordinal());
        TableCodecUtils.writeOptionalUuid(buf, event.actorUuid());
        buf.writeVarInt(event.amount());
        buf.writeVarInt(event.extraOrdinal());
    }

    public static PokerEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return new PokerEvent(
                PokerEvent.EventType.fromOrdinal(buf.readVarInt()),
                TableCodecUtils.readOptionalUuid(buf),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    // ---- Snapshot ----

    public static void encodeSnapshot(RegistryFriendlyByteBuf buf, PokerClientSnapshot s) {
        TableCodecUtils.writeOptionalUuid(buf, s.viewerUuid());
        buf.writeBoolean(s.spectator());
        buf.writeByte(s.phase().ordinal());
        buf.writeByte(s.gameMode().ordinal());
        buf.writeByte(s.startingStack().ordinal());
        buf.writeByte(s.blindLevel().ordinal());
        buf.writeByte(s.helperMode().ordinal());
        buf.writeByte(s.botCount());
        buf.writeVarInt(s.selectedCatalogIndex());

        buf.writeVarInt(s.handNumber());
        buf.writeVarInt(s.blindEscalationLevel());
        buf.writeVarInt(s.currentSmallBlind());
        buf.writeVarInt(s.currentBigBlind());
        buf.writeVarInt(s.potTotal());
        buf.writeVarInt(s.currentStreetBet());
        buf.writeByte(s.dealerSeatIndex());
        buf.writeByte(s.activeSeatIndex());

        writeCardList(buf, s.communityCards(), MAX_COMMUNITY);
        writeCardList(buf, s.viewerHoleCards(), MAX_HOLE_CARDS);

        writeOptHandRank(buf, s.viewerHandRank());
        buf.writeByte(s.viewerPrimaryRankValue());
        buf.writeByte(s.viewerSecondaryRankValue());
        buf.writeByte(s.viewerDrawHint().ordinal());

        writeCardIdList(buf, s.viewerBestFiveCardIds(), MAX_BEST_FIVE);
        writeCardIdList(buf, s.winningHighlightCardIds(), MAX_HIGHLIGHTS);

        int winCount = Math.min(s.winnerUuids().size(), MAX_SEATS);
        buf.writeVarInt(winCount);
        for (int i = 0; i < winCount; i++) {
            buf.writeUUID(s.winnerUuids().get(i));
        }

        writeOptHandRank(buf, s.winningHandRank());
        TableCodecUtils.writeOptionalUuid(buf, s.matchChampionUuid());
        buf.writeUtf(truncate(s.matchChampionName(), MAX_NAME_LEN), MAX_NAME_LEN);

        int seatCount = Math.min(s.seats().size(), MAX_SEATS);
        buf.writeVarInt(seatCount);
        for (int i = 0; i < seatCount; i++) {
            PokerClientSnapshot.SeatView sv = s.seats().get(i);
            buf.writeUUID(sv.uuid());
            buf.writeUtf(truncate(sv.name(), MAX_NAME_LEN), MAX_NAME_LEN);
            buf.writeByte(sv.chairSlotIndex());
            buf.writeVarInt(sv.chips());
            buf.writeVarInt(sv.streetBet());
            int flags = (sv.bot() ? 1 : 0)
                    | (sv.folded() ? 2 : 0)
                    | (sv.allIn() ? 4 : 0)
                    | (sv.busted() ? 8 : 0)
                    | (sv.dealer() ? 16 : 0)
                    | (sv.activeTurn() ? 32 : 0);
            buf.writeByte(flags);
            buf.writeByte(sv.lastAction().ordinal());
            buf.writeVarInt(sv.lastActionAmount());
            buf.writeByte(sv.holeCardCount());
            writeCardList(buf, sv.revealedHoleCards(), MAX_HOLE_CARDS);
            writeOptHandRank(buf, sv.revealedHandRank());
            buf.writeVarInt(sv.showdownPayout());
            buf.writeVarInt(sv.handsWon());
        }

        int turnFlags = (s.viewerTurn() ? 1 : 0)
                | (s.canCheck() ? 2 : 0)
                | (s.canRebuy() ? 4 : 0)
                | (s.pausedLeaverViewer() ? 8 : 0)
                | (s.viewerVotedReplace() ? 16 : 0);
        buf.writeByte(turnFlags);
        buf.writeVarInt(s.callAmount());
        buf.writeVarInt(s.minRaiseTotal());
        buf.writeVarInt(s.maxRaiseTotal());

        buf.writeUtf(truncate(s.statusKey(), MAX_STATUS_LEN), MAX_STATUS_LEN);
        buf.writeUtf(truncate(s.statusArg1(), MAX_NAME_LEN), MAX_NAME_LEN);
        buf.writeUtf(truncate(s.statusArg2(), MAX_NAME_LEN), MAX_NAME_LEN);

        buf.writeByte(s.pausedLeaverSeatIndex());
        buf.writeUtf(truncate(s.pausedMissingPlayerNames(), MAX_STATUS_LEN), MAX_STATUS_LEN);
        buf.writeByte(s.pauseReplaceVotes());
        buf.writeByte(s.pauseReplaceRequired());

        int botOptCount = Math.min(s.availableBotSeats().size(), MAX_SEATS);
        buf.writeVarInt(botOptCount);
        for (int i = 0; i < botOptCount; i++) {
            TableGameSnapshot.BotSeatOption opt = s.availableBotSeats().get(i);
            buf.writeByte(opt.seatIndex());
            buf.writeUtf(truncate(opt.botName(), MAX_NAME_LEN), MAX_NAME_LEN);
        }
        buf.writeVarInt(s.autoContinueTicks());
    }

    public static PokerClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        UUID viewerUuid = TableCodecUtils.readOptionalUuid(buf);
        boolean spectator = buf.readBoolean();
        PokerPhase phase = PokerPhase.fromOrdinal(buf.readByte());
        PokerGameMode gameMode = PokerGameMode.fromOrdinal(buf.readByte());
        PokerStartingStack startingStack = PokerStartingStack.fromOrdinal(buf.readByte());
        PokerBlindLevel blindLevel = PokerBlindLevel.fromOrdinal(buf.readByte());
        PokerHelperMode helperMode = PokerHelperMode.fromOrdinal(buf.readByte());
        int botCount = buf.readByte();
        int selectedCatalogIndex = buf.readVarInt();

        int handNumber = buf.readVarInt();
        int blindEscalationLevel = buf.readVarInt();
        int currentSmallBlind = buf.readVarInt();
        int currentBigBlind = buf.readVarInt();
        int potTotal = buf.readVarInt();
        int currentStreetBet = buf.readVarInt();
        int dealerSeatIndex = buf.readByte();
        int activeSeatIndex = buf.readByte();

        List<Card> communityCards = readCardList(buf, MAX_COMMUNITY);
        List<Card> viewerHoleCards = readCardList(buf, MAX_HOLE_CARDS);

        PokerHandRank viewerHandRank = readOptHandRank(buf);
        int viewerPrimaryRank = buf.readByte();
        int viewerSecondaryRank = buf.readByte();
        PokerDrawHint viewerDrawHint = PokerDrawHint.fromOrdinal(buf.readByte());

        List<Integer> viewerBestFive = readCardIdList(buf, MAX_BEST_FIVE);
        List<Integer> winningHighlights = readCardIdList(buf, MAX_HIGHLIGHTS);

        int winCount = Math.max(0, Math.min(buf.readVarInt(), MAX_SEATS));
        List<UUID> winnerUuids = new ArrayList<>(winCount);
        for (int i = 0; i < winCount; i++) {
            winnerUuids.add(buf.readUUID());
        }

        PokerHandRank winningHandRank = readOptHandRank(buf);
        UUID matchChampionUuid = TableCodecUtils.readOptionalUuid(buf);
        String matchChampionName = buf.readUtf(MAX_NAME_LEN);

        int seatCount = Math.max(0, Math.min(buf.readVarInt(), MAX_SEATS));
        List<PokerClientSnapshot.SeatView> seats = new ArrayList<>(seatCount);
        for (int i = 0; i < seatCount; i++) {
            UUID uuid = buf.readUUID();
            String name = buf.readUtf(MAX_NAME_LEN);
            int chairSlot = buf.readByte();
            int chips = buf.readVarInt();
            int streetBet = buf.readVarInt();
            int flags = buf.readByte();
            PokerLastAction lastAction = PokerLastAction.fromOrdinal(buf.readByte());
            int lastActionAmount = buf.readVarInt();
            int holeCardCount = buf.readByte();
            List<Card> revealedHole = readCardList(buf, MAX_HOLE_CARDS);
            PokerHandRank revealedRank = readOptHandRank(buf);
            int showdownPayout = buf.readVarInt();
            int handsWon = buf.readVarInt();
            seats.add(new PokerClientSnapshot.SeatView(
                    uuid, name,
                    (flags & 1) != 0,
                    chairSlot, chips, streetBet,
                    (flags & 2) != 0,
                    (flags & 4) != 0,
                    (flags & 8) != 0,
                    (flags & 16) != 0,
                    (flags & 32) != 0,
                    lastAction, lastActionAmount, holeCardCount,
                    revealedHole, revealedRank, showdownPayout, handsWon
            ));
        }

        int turnFlags = buf.readByte();
        int callAmount = buf.readVarInt();
        int minRaiseTotal = buf.readVarInt();
        int maxRaiseTotal = buf.readVarInt();

        String statusKey = buf.readUtf(MAX_STATUS_LEN);
        String statusArg1 = buf.readUtf(MAX_NAME_LEN);
        String statusArg2 = buf.readUtf(MAX_NAME_LEN);

        int pausedLeaverSeat = buf.readByte();
        String pausedMissingNames = buf.readUtf(MAX_STATUS_LEN);
        int pauseReplaceVotes = buf.readByte();
        int pauseReplaceRequired = buf.readByte();

        int botOptCount = Math.max(0, Math.min(buf.readVarInt(), MAX_SEATS));
        List<TableGameSnapshot.BotSeatOption> botOptions = new ArrayList<>(botOptCount);
        for (int i = 0; i < botOptCount; i++) {
            int seatIdx = buf.readByte();
            String botName = buf.readUtf(MAX_NAME_LEN);
            botOptions.add(new TableGameSnapshot.BotSeatOption(seatIdx, botName));
        }
        int autoContinueTicks = buf.readVarInt();

        return new PokerClientSnapshot(
                viewerUuid, spectator, phase, gameMode, startingStack, blindLevel,
                helperMode, botCount, selectedCatalogIndex,
                handNumber, blindEscalationLevel, currentSmallBlind, currentBigBlind,
                potTotal, currentStreetBet, dealerSeatIndex, activeSeatIndex,
                communityCards, viewerHoleCards,
                viewerHandRank, viewerPrimaryRank, viewerSecondaryRank, viewerDrawHint,
                viewerBestFive, winningHighlights, winnerUuids, winningHandRank,
                matchChampionUuid, matchChampionName, seats,
                (turnFlags & 1) != 0,
                (turnFlags & 2) != 0,
                callAmount, minRaiseTotal, maxRaiseTotal,
                (turnFlags & 4) != 0,
                statusKey, statusArg1, statusArg2,
                (turnFlags & 8) != 0,
                pausedLeaverSeat, pausedMissingNames, pauseReplaceVotes, pauseReplaceRequired,
                (turnFlags & 16) != 0,
                botOptions, autoContinueTicks
        );
    }

    // ---- 3D World Render State (NBT) ----

    public static CompoundTag writeWorldState(PokerGameEngine engine,
                                              Map<UUID, Float> humanSeatAngles,
                                              Direction tableFacing) {
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForFacing(tableFacing);
        CompoundTag tag = new CompoundTag();
        tag.putInt("Phase", engine.getPhase().ordinal());
        tag.putInt("Pot", engine.getPotTotal());

        int dealerIdx = engine.getDealerSeatIndex();
        int activeIdx = engine.getActiveSeatIndex();
        List<PokerPlayerSeatState> players = engine.getMatchPlayersView();

        int dealerSlot = resolveSeatSlot(players, dealerIdx, humanSeatAngles, tableSlots);
        int activeSlot = engine.getPhase().isBettingStreet()
                ? resolveSeatSlot(players, activeIdx, humanSeatAngles, tableSlots)
                : -1;
        tag.putInt("DealerSlot", dealerSlot);
        tag.putInt("ActiveSlot", activeSlot);

        List<Card> community = engine.getCommunityCardsView();
        int[] commIds = new int[Math.min(community.size(), MAX_COMMUNITY)];
        for (int i = 0; i < commIds.length; i++) {
            commIds[i] = community.get(i).getId();
        }
        tag.putIntArray("Community", commIds);

        List<Integer> highlights = engine.getWinningHighlightCardIdsView();
        int[] hlIds = new int[Math.min(highlights.size(), MAX_HIGHLIGHTS)];
        for (int i = 0; i < hlIds.length; i++) {
            hlIds[i] = highlights.get(i);
        }
        tag.putIntArray("Highlights", hlIds);

        PokerWorldRenderState worldState = engine.buildWorldRenderState();
        ListTag seatsTag = new ListTag();
        if (engine.getPhase() == PokerPhase.LOBBY) {
            for (var seat : engine.getCurrentlySeatedView()) {
                CompoundTag st = new CompoundTag();
                st.putInt("SlotIdx", seat.chairSlotIndex());
                st.putUUID("Id", seat.uuid());
                st.putString("Name", seat.name());
                st.putBoolean("Bot", BotIdentityRegistry.isBotUuid(seat.uuid()));
                st.putInt("Chips", engine.getStartingStack().chips());
                st.putInt("StreetBet", 0);
                st.putBoolean("Folded", false);
                st.putBoolean("AllIn", false);
                st.putBoolean("Busted", false);
                st.putInt("LastAction", PokerLastAction.NONE.ordinal());
                st.putInt("LastActionAmt", 0);
                st.putInt("HoleCount", 0);
                st.putIntArray("Revealed", new int[0]);
                seatsTag.add(st);
            }
        } else {
            for (int i = 0; i < worldState.seats().size(); i++) {
                PokerWorldRenderState.SeatRenderEntry entry = worldState.seats().get(i);
                int slotIdx = resolveSeatSlot(players, i, humanSeatAngles, tableSlots);
                CompoundTag st = new CompoundTag();
                st.putInt("SlotIdx", slotIdx);
                st.putUUID("Id", entry.uuid());
                st.putString("Name", entry.name());
                st.putBoolean("Bot", entry.bot());
                st.putInt("Chips", entry.chips());
                st.putInt("StreetBet", entry.streetBet());
                st.putBoolean("Folded", entry.folded());
                st.putBoolean("AllIn", entry.allIn());
                st.putBoolean("Busted", entry.busted());
                st.putInt("LastAction", entry.lastAction().ordinal());
                st.putInt("LastActionAmt", entry.lastActionAmount());
                st.putInt("HoleCount", entry.holeCardCount());
                int[] revIds = new int[Math.min(entry.revealedHoleCards().size(), MAX_HOLE_CARDS)];
                for (int r = 0; r < revIds.length; r++) {
                    revIds[r] = entry.revealedHoleCards().get(r).getId();
                }
                st.putIntArray("Revealed", revIds);
                seatsTag.add(st);
            }
        }
        tag.put("Seats", seatsTag);
        return tag;
    }

    public static PokerWorldRenderState readWorldState(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return PokerWorldRenderState.EMPTY;
        }
        PokerPhase phase = PokerPhase.fromOrdinal(tag.getInt("Phase"));
        int potTotal = Math.max(0, tag.getInt("Pot"));
        int dealerSlot = tag.contains("DealerSlot") ? tag.getInt("DealerSlot") : -1;
        int activeSlot = tag.contains("ActiveSlot") ? tag.getInt("ActiveSlot") : -1;

        int[] commIds = tag.getIntArray("Community");
        List<Card> community = new ArrayList<>(Math.min(commIds.length, MAX_COMMUNITY));
        for (int i = 0; i < Math.min(commIds.length, MAX_COMMUNITY); i++) {
            int id = commIds[i];
            if (id >= 0 && id < Card.TOTAL_CARDS) {
                community.add(Card.fromId(id));
            }
        }

        int[] hlIds = tag.getIntArray("Highlights");
        List<Integer> highlights = new ArrayList<>(Math.min(hlIds.length, MAX_HIGHLIGHTS));
        for (int i = 0; i < Math.min(hlIds.length, MAX_HIGHLIGHTS); i++) {
            highlights.add(hlIds[i]);
        }

        ListTag seatsTag = tag.getList("Seats", Tag.TAG_COMPOUND);
        int count = Math.min(seatsTag.size(), MAX_SEATS);
        List<PokerWorldRenderState.SeatRenderEntry> seats = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            CompoundTag st = seatsTag.getCompound(i);
            if (!st.hasUUID("Id")) continue;
            int[] revIds = st.getIntArray("Revealed");
            List<Card> revealed = new ArrayList<>(Math.min(revIds.length, MAX_HOLE_CARDS));
            for (int r = 0; r < Math.min(revIds.length, MAX_HOLE_CARDS); r++) {
                int id = revIds[r];
                if (id >= 0 && id < Card.TOTAL_CARDS) {
                    revealed.add(Card.fromId(id));
                }
            }
            seats.add(new PokerWorldRenderState.SeatRenderEntry(
                    st.contains("SlotIdx") ? st.getInt("SlotIdx") : -1,
                    st.getUUID("Id"),
                    st.getString("Name"),
                    st.getBoolean("Bot"),
                    st.getInt("Chips"),
                    st.getInt("StreetBet"),
                    st.getBoolean("Folded"),
                    st.getBoolean("AllIn"),
                    st.getBoolean("Busted"),
                    PokerLastAction.fromOrdinal(st.getInt("LastAction")),
                    st.getInt("LastActionAmt"),
                    st.getInt("HoleCount"),
                    revealed
            ));
        }

        return new PokerWorldRenderState(
                phase, community, potTotal, dealerSlot, activeSlot, highlights, seats);
    }

    // ---- Helpers ----

    private static int resolveSeatSlot(List<PokerPlayerSeatState> players,
                                       int index,
                                       Map<UUID, Float> humanSeatAngles,
                                       List<TableChairSlots.Slot> tableSlots) {
        if (index < 0 || index >= players.size()) {
            return -1;
        }
        PokerPlayerSeatState ps = players.get(index);
        int slotIdx = ps.getChairSlotIndex();
        if (slotIdx >= 0 && slotIdx < tableSlots.size()) {
            return slotIdx;
        }
        Float humanAng = humanSeatAngles != null ? humanSeatAngles.get(ps.getUuid()) : null;
        if (humanAng != null && !tableSlots.isEmpty()) {
            return TableChairSlots.findClosestSlotToAngle(tableSlots, humanAng).index();
        }
        return slotIdx;
    }

    private static void writeCardList(RegistryFriendlyByteBuf buf, List<Card> cards, int max) {
        int count = cards == null ? 0 : Math.min(cards.size(), max);
        buf.writeByte(count);
        for (int i = 0; i < count; i++) {
            buf.writeByte(cards.get(i).getId());
        }
    }

    private static List<Card> readCardList(RegistryFriendlyByteBuf buf, int max) {
        int count = Math.max(0, Math.min(buf.readByte(), max));
        List<Card> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int id = buf.readByte();
            if (id >= 0 && id < Card.TOTAL_CARDS) {
                list.add(Card.fromId(id));
            }
        }
        return list;
    }

    private static void writeCardIdList(RegistryFriendlyByteBuf buf, List<Integer> ids, int max) {
        int count = ids == null ? 0 : Math.min(ids.size(), max);
        buf.writeByte(count);
        for (int i = 0; i < count; i++) {
            buf.writeByte(ids.get(i));
        }
    }

    private static List<Integer> readCardIdList(RegistryFriendlyByteBuf buf, int max) {
        int count = Math.max(0, Math.min(buf.readByte(), max));
        List<Integer> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add((int) buf.readByte());
        }
        return list;
    }

    private static void writeOptHandRank(RegistryFriendlyByteBuf buf, @Nullable PokerHandRank rank) {
        buf.writeByte(rank == null ? -1 : rank.ordinal());
    }

    @Nullable
    private static PokerHandRank readOptHandRank(RegistryFriendlyByteBuf buf) {
        int ord = buf.readByte();
        return ord < 0 ? null : PokerHandRank.fromOrdinal(ord);
    }

    private static String truncate(@Nullable String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
