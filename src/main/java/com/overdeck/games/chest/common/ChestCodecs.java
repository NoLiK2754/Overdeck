package com.overdeck.games.chest.common;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.chest.engine.ChestAction;
import com.overdeck.games.chest.engine.ChestClientSnapshot;
import com.overdeck.games.chest.engine.ChestDeckSize;
import com.overdeck.games.chest.engine.ChestEvent;
import com.overdeck.games.chest.engine.ChestGameEngine;
import com.overdeck.games.chest.engine.ChestMode;
import com.overdeck.games.chest.engine.ChestPhase;
import com.overdeck.games.chest.engine.ChestPlayerSeatState;
import com.overdeck.games.chest.engine.ChestPlayerSessionStats;
import com.overdeck.games.chest.engine.ChestQueryState;
import com.overdeck.games.chest.engine.ChestQuestionRecord;
import com.overdeck.games.chest.engine.ChestTurnOutcome;
import com.overdeck.games.chest.engine.ChestWorldRenderState;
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
 * Network StreamCodecs, NBT persistence, and 3D world-view serializers for Sunduchok (Chest).
 */
public final class ChestCodecs {
    private ChestCodecs() {
    }

    private static void writeOptUuid(RegistryFriendlyByteBuf buf, @Nullable UUID uuid) {
        buf.writeBoolean(uuid != null);
        if (uuid != null) buf.writeUUID(uuid);
    }

    @Nullable
    private static UUID readOptUuid(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readUUID() : null;
    }

    private static void writeOptRank(RegistryFriendlyByteBuf buf, @Nullable Rank rank) {
        buf.writeByte(rank != null ? rank.ordinal() : -1);
    }

    @Nullable
    private static Rank readOptRank(RegistryFriendlyByteBuf buf) {
        int ord = buf.readByte();
        return ord >= 0 && ord < Rank.values().length ? Rank.fromOrdinal(ord) : null;
    }

    private static void encodeQuery(RegistryFriendlyByteBuf buf, ChestQueryState q) {
        ChestQueryState safe = q != null ? q : ChestQueryState.EMPTY;
        writeOptUuid(buf, safe.askerUuid());
        buf.writeUtf(safe.askerName() != null ? safe.askerName() : "", 64);
        writeOptUuid(buf, safe.targetUuid());
        buf.writeUtf(safe.targetName() != null ? safe.targetName() : "", 64);
        writeOptRank(buf, safe.askedRank());
        buf.writeByte(safe.guessedCount());
        buf.writeByte(safe.guessedSuitMask());
        buf.writeByte(safe.transferredCount());
        buf.writeByte(safe.outcome().ordinal());
        buf.writeBoolean(safe.chestCollected());
        writeOptUuid(buf, safe.lastChestCollectorUuid());
    }

    private static ChestQueryState decodeQuery(RegistryFriendlyByteBuf buf) {
        UUID askerUuid = readOptUuid(buf);
        String askerName = buf.readUtf(64);
        UUID targetUuid = readOptUuid(buf);
        String targetName = buf.readUtf(64);
        Rank askedRank = readOptRank(buf);
        int guessedCount = buf.readByte();
        int guessedSuitMask = buf.readByte();
        int transferredCount = buf.readByte();
        ChestTurnOutcome outcome = ChestTurnOutcome.fromOrdinal(buf.readByte());
        boolean chestCollected = buf.readBoolean();
        UUID lastChestCollectorUuid = readOptUuid(buf);
        return new ChestQueryState(
                askerUuid, askerName, targetUuid, targetName,
                askedRank, guessedCount, guessedSuitMask, transferredCount,
                outcome, chestCollected, lastChestCollectorUuid
        );
    }

    public static void encodeAction(RegistryFriendlyByteBuf buf, ChestAction action) {
        buf.writeVarInt(action.type().ordinal());
        buf.writeVarInt(action.valueA());
        buf.writeVarInt(action.valueB());
    }

    public static ChestAction decodeAction(RegistryFriendlyByteBuf buf) {
        return new ChestAction(
                ChestAction.ActionType.fromOrdinal(buf.readVarInt()),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void encodeEvent(RegistryFriendlyByteBuf buf, ChestEvent event) {
        buf.writeVarInt(event.type().ordinal());
        writeOptUuid(buf, event.actorUuid());
        writeOptUuid(buf, event.secondaryUuid());
        buf.writeVarInt(event.valueA());
        buf.writeVarInt(event.valueB());
    }

    public static ChestEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return new ChestEvent(
                ChestEvent.EventType.fromOrdinal(buf.readVarInt()),
                readOptUuid(buf),
                readOptUuid(buf),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void encodeSnapshot(RegistryFriendlyByteBuf buf, ChestClientSnapshot s) {
        buf.writeByte(s.phase().ordinal());
        buf.writeByte(s.deckSize().ordinal());
        buf.writeByte(s.mode().ordinal());
        buf.writeBoolean(s.luckyDrawEnabled());
        buf.writeVarInt(s.selectedCatalogIndex());
        buf.writeVarInt(s.roundsPlayed());
        buf.writeByte(s.lobbyBotCount());

        writeOptUuid(buf, s.hostUuid());
        writeOptUuid(buf, s.viewerUuid());
        buf.writeBoolean(s.spectator());
        writeOptUuid(buf, s.activePlayerUuid());
        buf.writeVarInt(s.drawPileCount());
        buf.writeByte(s.totalChestsCount());

        buf.writeVarInt(s.viewerHand().size());
        for (Card c : s.viewerHand()) {
            buf.writeByte(c.getId());
        }

        encodeQuery(buf, s.query());
        buf.writeByte(s.maxValidGuessCount());
        buf.writeByte(s.viewerOwnedSuitMaskForAskedRank());

        buf.writeVarInt(s.winnerUuids().size());
        for (UUID w : s.winnerUuids()) {
            buf.writeUUID(w);
        }

        buf.writeUtf(s.pausedMissingNames() != null ? s.pausedMissingNames() : "", 128);
        buf.writeByte(s.pauseReplaceVoteCount());
        buf.writeByte(s.pauseReplaceVotesRequired());
        buf.writeBoolean(s.viewerVotedReplace());

        buf.writeUtf(s.statusKey() != null ? s.statusKey() : "", 128);
        buf.writeUtf(s.statusArg1() != null ? s.statusArg1() : "", 64);
        buf.writeUtf(s.statusArg2() != null ? s.statusArg2() : "", 64);
        buf.writeVarInt(s.autoContinueTicks());

        buf.writeVarInt(s.players().size());
        for (ChestClientSnapshot.PlayerView p : s.players()) {
            buf.writeUUID(p.uuid());
            buf.writeUtf(p.name(), 64);
            buf.writeByte(p.chairSlotIndex());
            buf.writeVarInt(p.cardCount());
            buf.writeByte(p.chestCount());
            buf.writeByte(p.collectedChests().size());
            for (Rank r : p.collectedChests()) {
                buf.writeByte(r.ordinal());
            }
            buf.writeByte(p.recentQuestions().size());
            for (ChestQuestionRecord qr : p.recentQuestions()) {
                buf.writeUtf(qr.targetName() != null ? qr.targetName() : "", 64);
                writeOptRank(buf, qr.askedRank());
                buf.writeByte(qr.guessedCount());
                buf.writeByte(qr.guessedSuitMask());
                buf.writeByte(qr.outcome().ordinal());
            }
            int flags = (p.activeTurn() ? 1 : 0)
                    | (p.queryTarget() ? 2 : 0)
                    | (p.leftTable() ? 4 : 0);
            buf.writeByte(flags);
            buf.writeVarInt(p.wins());
            buf.writeVarInt(p.totalChests());
        }
    }

    public static ChestClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        ChestPhase phase = ChestPhase.fromOrdinal(buf.readByte());
        ChestDeckSize deckSize = ChestDeckSize.fromOrdinal(buf.readByte());
        ChestMode mode = ChestMode.fromOrdinal(buf.readByte());
        boolean luckyDraw = buf.readBoolean();
        int catalogIdx = buf.readVarInt();
        int roundsPlayed = buf.readVarInt();
        int lobbyBotCount = buf.readByte();

        UUID hostUuid = readOptUuid(buf);
        UUID viewerUuid = readOptUuid(buf);
        boolean spectator = buf.readBoolean();
        UUID activeUuid = readOptUuid(buf);
        int drawPileCount = buf.readVarInt();
        int totalChestsCount = buf.readByte();

        int handSize = buf.readVarInt();
        List<Card> viewerHand = new ArrayList<>(handSize);
        for (int i = 0; i < handSize; i++) {
            int id = buf.readByte();
            if (id >= 0 && id < Card.TOTAL_CARDS) {
                viewerHand.add(Card.fromId(id));
            }
        }

        ChestQueryState query = decodeQuery(buf);
        int maxValidGuessCount = buf.readByte();
        int viewerOwnedSuitMask = buf.readByte();

        int winnerCount = buf.readVarInt();
        List<UUID> winnerUuids = new ArrayList<>(winnerCount);
        for (int i = 0; i < winnerCount; i++) {
            winnerUuids.add(buf.readUUID());
        }

        String pausedNames = buf.readUtf(128);
        int pauseVotes = buf.readByte();
        int pauseNeeded = buf.readByte();
        boolean viewerVoted = buf.readBoolean();

        String statusKey = buf.readUtf(128);
        String statusArg1 = buf.readUtf(64);
        String statusArg2 = buf.readUtf(64);
        int autoContinueTicks = buf.readVarInt();

        int playerCount = buf.readVarInt();
        List<ChestClientSnapshot.PlayerView> players = new ArrayList<>(playerCount);
        for (int i = 0; i < playerCount; i++) {
            UUID pid = buf.readUUID();
            String name = buf.readUtf(64);
            int slotIdx = buf.readByte();
            int cardCount = buf.readVarInt();
            int chestCount = buf.readByte();
            int revealedCount = buf.readByte();
            List<Rank> chests = new ArrayList<>(Math.max(0, revealedCount));
            for (int c = 0; c < revealedCount; c++) {
                int ord = buf.readByte();
                if (ord >= 0 && ord < Rank.values().length) {
                    chests.add(Rank.fromOrdinal(ord));
                }
            }
            int historyCount = buf.readByte();
            List<ChestQuestionRecord> history = new ArrayList<>(Math.max(0, historyCount));
            for (int h = 0; h < historyCount; h++) {
                String tName = buf.readUtf(64);
                Rank qRank = readOptRank(buf);
                int qCount = buf.readByte();
                int qMask = buf.readByte();
                ChestTurnOutcome qOut = ChestTurnOutcome.fromOrdinal(buf.readByte());
                history.add(new ChestQuestionRecord(tName, qRank, qCount, qMask, qOut));
            }
            int flags = buf.readByte();
            int wins = buf.readVarInt();
            int totalChests = buf.readVarInt();
            players.add(new ChestClientSnapshot.PlayerView(
                    pid, name, slotIdx, cardCount, Math.max(0, chestCount),
                    List.copyOf(chests), List.copyOf(history),
                    (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                    wins, totalChests
            ));
        }

        return new ChestClientSnapshot(
                phase, deckSize, mode, luckyDraw, catalogIdx, roundsPlayed, lobbyBotCount,
                hostUuid, viewerUuid, spectator, activeUuid, drawPileCount, totalChestsCount,
                viewerHand, query, maxValidGuessCount, viewerOwnedSuitMask, winnerUuids,
                pausedNames, pauseVotes, pauseNeeded, viewerVoted,
                statusKey, statusArg1, statusArg2, autoContinueTicks, players
        );
    }

    public static void saveNbt(ChestGameEngine engine, CompoundTag tag) {
        tag.putInt("DeckSize", engine.getDeckSize().ordinal());
        tag.putInt("Mode", engine.getMode().ordinal());
        tag.putBoolean("LuckyDraw", engine.isLuckyDrawEnabled());
        tag.putInt("BotCount", engine.getLobbyBotCount());
        tag.putInt("CatalogIndex", engine.getSelectedCatalogIndex());
        tag.putInt("RoundsPlayed", engine.getRoundsPlayed());

        ListTag statsList = new ListTag();
        for (Map.Entry<UUID, ChestPlayerSessionStats> entry : engine.getSessionStatsView().entrySet()) {
            CompoundTag st = new CompoundTag();
            st.putUUID("Id", entry.getKey());
            st.putInt("Wins", entry.getValue().getWins());
            st.putInt("Losses", entry.getValue().getLosses());
            st.putInt("TotalChests", entry.getValue().getTotalChests());
            statsList.add(st);
        }
        tag.put("Stats", statsList);
    }

    public static void loadNbt(ChestGameEngine engine, CompoundTag tag) {
        if (tag.contains("DeckSize", Tag.TAG_INT)) {
            engine.setDeckSize(ChestDeckSize.fromOrdinal(tag.getInt("DeckSize")));
        }
        if (tag.contains("Mode", Tag.TAG_INT)) {
            engine.setMode(ChestMode.fromOrdinal(tag.getInt("Mode")));
        }
        if (tag.contains("LuckyDraw", Tag.TAG_BYTE)) {
            engine.setLuckyDrawEnabled(tag.getBoolean("LuckyDraw"));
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
                    engine.putSessionStats(st.getUUID("Id"), new ChestPlayerSessionStats(
                            st.getInt("Wins"),
                            st.getInt("Losses"),
                            st.getInt("TotalChests")
                    ));
                }
            }
        }
    }

    public static CompoundTag writeWorldState(ChestGameEngine engine, Map<UUID, Float> humanSeatAngles,
                                              Direction tableFacing) {
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForFacing(tableFacing);
        CompoundTag view = new CompoundTag();
        view.putInt("Phase", engine.getPhase().ordinal());
        view.putInt("DeckSize", engine.getDeckSize().ordinal());
        view.putInt("Mode", engine.getMode().ordinal());
        view.putInt("DrawPile", engine.getDrawPileView().size());

        UUID activeUuid = engine.getActivePlayerUuid();
        if (activeUuid != null) {
            view.putUUID("Active", activeUuid);
        }
        UUID targetUuid = engine.getActiveQueryTargetUuid();
        if (targetUuid != null) {
            view.putUUID("Target", targetUuid);
        }

        ChestQueryState q = engine.getQueryState();
        if (q != null && q.hasQuery()) {
            CompoundTag qt = new CompoundTag();
            qt.putUUID("AskerId", q.askerUuid());
            qt.putString("AskerName", q.askerName());
            qt.putUUID("TargetId", q.targetUuid());
            qt.putString("TargetName", q.targetName());
            qt.putInt("Rank", q.askedRank().ordinal());
            qt.putInt("Count", q.guessedCount());
            qt.putInt("SuitMask", q.guessedSuitMask());
            qt.putInt("Transferred", q.transferredCount());
            qt.putInt("Outcome", q.outcome().ordinal());
            qt.putBoolean("ChestCollected", q.chestCollected());
            if (q.lastChestCollectorUuid() != null) {
                qt.putUUID("ChestCollector", q.lastChestCollectorUuid());
            }
            view.put("Query", qt);
        }

        ListTag seatsTag = new ListTag();
        if (engine.getPhase() == ChestPhase.LOBBY) {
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
                st.putInt("ChestCount", 0);
                st.putBoolean("ActiveTurn", false);
                st.putBoolean("QueryTarget", false);
                st.putBoolean("Left", false);
                seatsTag.add(st);
            }
        } else {
            for (ChestPlayerSeatState ps : engine.getMatchPlayersView()) {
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
                st.putInt("ChestCount", ps.getChestCount());
                st.putBoolean("ActiveTurn", engine.getPhase().isInteractiveTurn()
                        && Objects.equals(ps.getUuid(), activeUuid));
                st.putBoolean("QueryTarget", Objects.equals(ps.getUuid(), targetUuid));
                st.putBoolean("Left", ps.isLeftTable());
                seatsTag.add(st);
            }
        }
        view.put("Seats", seatsTag);
        return view;
    }

    public static ChestWorldRenderState readWorldState(CompoundTag view) {
        ChestPhase phase = ChestPhase.fromOrdinal(view.getInt("Phase"));
        ChestDeckSize deckSize = ChestDeckSize.fromOrdinal(view.getInt("DeckSize"));
        ChestMode mode = ChestMode.fromOrdinal(view.getInt("Mode"));
        int drawPile = view.getInt("DrawPile");
        UUID active = view.hasUUID("Active") ? view.getUUID("Active") : null;
        UUID target = view.hasUUID("Target") ? view.getUUID("Target") : null;

        ChestQueryState query = ChestQueryState.EMPTY;
        if (view.contains("Query", Tag.TAG_COMPOUND)) {
            CompoundTag qt = view.getCompound("Query");
            if (qt.hasUUID("AskerId") && qt.hasUUID("TargetId")) {
                int rankOrd = qt.getInt("Rank");
                Rank askedRank = (rankOrd >= 0 && rankOrd < Rank.values().length) ? Rank.fromOrdinal(rankOrd) : null;
                boolean chestCollected = qt.getBoolean("ChestCollected");
                UUID chestCollector = qt.hasUUID("ChestCollector") ? qt.getUUID("ChestCollector") : null;
                query = new ChestQueryState(
                        qt.getUUID("AskerId"),
                        qt.getString("AskerName"),
                        qt.getUUID("TargetId"),
                        qt.getString("TargetName"),
                        askedRank,
                        qt.getInt("Count"),
                        qt.getInt("SuitMask"),
                        qt.getInt("Transferred"),
                        ChestTurnOutcome.fromOrdinal(qt.getInt("Outcome")),
                        chestCollected,
                        chestCollector
                );
            }
        }

        List<ChestWorldRenderState.SeatVisual> seats = new ArrayList<>();
        ListTag seatsTag = view.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < seatsTag.size(); i++) {
            CompoundTag st = seatsTag.getCompound(i);
            if (!st.hasUUID("Id")) continue;
            seats.add(new ChestWorldRenderState.SeatVisual(
                    st.getUUID("Id"),
                    st.getString("Name"),
                    st.getFloat("Angle"),
                    st.contains("SlotIdx") ? st.getInt("SlotIdx") : -1,
                    st.getInt("Cards"),
                    Math.max(0, st.getInt("ChestCount")),
                    st.getBoolean("ActiveTurn"),
                    st.getBoolean("QueryTarget"),
                    st.getBoolean("Left")
            ));
        }

        return new ChestWorldRenderState(phase, deckSize, mode, drawPile, active, target, query, seats);
    }

    public static List<Float> getActiveBotSeatAngles(ChestGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        List<Float> list = new ArrayList<>();
        for (ChestPlayerSeatState ps : engine.getMatchPlayersView()) {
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
