package com.overdeck.games.kozel.common;

import com.overdeck.core.card.Card;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.kozel.engine.KozelAction;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelEvent;
import com.overdeck.games.kozel.engine.KozelGameEngine;
import com.overdeck.games.kozel.engine.KozelPhase;
import com.overdeck.games.kozel.engine.KozelPlayerSeatState;
import com.overdeck.games.kozel.engine.KozelPlayerSessionStats;
import com.overdeck.games.kozel.engine.KozelRoundRecord;
import com.overdeck.games.kozel.engine.KozelScoreLimit;
import com.overdeck.games.kozel.engine.KozelTrickCard;
import com.overdeck.games.kozel.engine.KozelWorldRenderState;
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
 * Network StreamCodecs, NBT persistence, and 3D world-view serializers for 24-card Kozel.
 */
public final class KozelCodecs {
    private KozelCodecs() {
    }

    private static void writeOptUuid(RegistryFriendlyByteBuf buf, @Nullable UUID uuid) {
        buf.writeBoolean(uuid != null);
        if (uuid != null) buf.writeUUID(uuid);
    }

    @Nullable
    private static UUID readOptUuid(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readUUID() : null;
    }

    public static void encodeAction(RegistryFriendlyByteBuf buf, KozelAction action) {
        buf.writeVarInt(action.type().ordinal());
        buf.writeVarInt(action.value());
        buf.writeUtf(action.text() != null ? action.text() : "", 32);
    }

    public static KozelAction decodeAction(RegistryFriendlyByteBuf buf) {
        return new KozelAction(
                KozelAction.ActionType.fromOrdinal(buf.readVarInt()),
                buf.readVarInt(),
                buf.readUtf(32)
        );
    }

    public static void encodeEvent(RegistryFriendlyByteBuf buf, KozelEvent event) {
        buf.writeVarInt(event.type().ordinal());
        writeOptUuid(buf, event.actorUuid());
        buf.writeVarInt(event.valueA());
        buf.writeVarInt(event.valueB());
    }

    public static KozelEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return new KozelEvent(
                KozelEvent.EventType.fromOrdinal(buf.readVarInt()),
                readOptUuid(buf),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void encodeSnapshot(RegistryFriendlyByteBuf buf, KozelClientSnapshot s) {
        buf.writeByte(s.phase().ordinal());
        buf.writeByte(s.scoreLimit().ordinal());
        buf.writeByte(s.teamPairing());
        buf.writeUtf(s.team0Name() != null ? s.team0Name() : "", 32);
        buf.writeUtf(s.team1Name() != null ? s.team1Name() : "", 32);
        buf.writeByte(s.team0ColorIndex());
        buf.writeByte(s.team1ColorIndex());
        buf.writeVarInt(s.selectedCatalogIndex());
        buf.writeVarInt(s.roundNumber());
        buf.writeVarInt(s.matchesPlayed());
        buf.writeByte(s.lobbyBotCount());

        writeOptUuid(buf, s.hostUuid());
        writeOptUuid(buf, s.viewerUuid());
        buf.writeBoolean(s.spectator());
        buf.writeByte(s.viewerTeamIndex());
        writeOptUuid(buf, s.activePlayerUuid());
        writeOptUuid(buf, s.trickWinnerUuid());

        buf.writeVarInt(s.team0Penalty());
        buf.writeVarInt(s.team1Penalty());
        buf.writeVarInt(s.eggsPenalty());
        buf.writeVarInt(s.team0RoundPoints());
        buf.writeVarInt(s.team1RoundPoints());
        buf.writeByte(s.team0RoundTricks());
        buf.writeByte(s.team1RoundTricks());
        buf.writeByte(s.lastRoundWinningTeam());
        buf.writeVarInt(s.lastRoundPenaltyApplied());
        buf.writeBoolean(s.lastRoundDraw());
        buf.writeByte(s.winningTeamIndex());
        buf.writeBoolean(s.mandatoryFirstTurn());
        buf.writeBoolean(s.canPlayCard());

        buf.writeVarInt(s.legalCardIds().size());
        for (int id : s.legalCardIds()) {
            buf.writeByte(id);
        }

        buf.writeVarInt(s.viewerHand().size());
        for (Card c : s.viewerHand()) {
            buf.writeByte(c.getId());
        }

        buf.writeVarInt(s.currentTrick().size());
        for (KozelClientSnapshot.TrickCardView tc : s.currentTrick()) {
            buf.writeByte(tc.seatIndex());
            buf.writeUUID(tc.playerUuid());
            buf.writeByte(tc.card().getId());
        }

        buf.writeVarInt(s.lastCompletedTrick().size());
        for (KozelClientSnapshot.TrickCardView tc : s.lastCompletedTrick()) {
            buf.writeByte(tc.seatIndex());
            buf.writeUUID(tc.playerUuid());
            buf.writeByte(tc.card().getId());
        }
        writeOptUuid(buf, s.lastTrickWinnerUuid());
        buf.writeVarInt(s.lastTrickPoints());

        buf.writeVarInt(s.roundHistory().size());
        for (KozelRoundRecord rec : s.roundHistory()) {
            buf.writeVarInt(rec.roundNumber());
            buf.writeVarInt(rec.team0Points());
            buf.writeVarInt(rec.team1Points());
            buf.writeByte(rec.team0Tricks());
            buf.writeByte(rec.team1Tricks());
            buf.writeBoolean(rec.draw());
            buf.writeBoolean(rec.queenClubsCaptured());
            buf.writeByte(rec.winningTeam());
            buf.writeVarInt(rec.penaltyApplied());
            buf.writeVarInt(rec.eggsAfter());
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
        for (KozelClientSnapshot.PlayerView p : s.players()) {
            buf.writeUUID(p.uuid());
            buf.writeUtf(p.name(), 64);
            buf.writeByte(p.chairSlotIndex());
            buf.writeByte(p.teamIndex());
            buf.writeVarInt(p.cardCount());
            buf.writeByte(p.tricksWon());
            buf.writeVarInt(p.pointsWon());
            int flags = (p.activeTurn() ? 1 : 0) | (p.leftTable() ? 2 : 0);
            buf.writeByte(flags);
            buf.writeVarInt(p.wins());
            buf.writeVarInt(p.losses());
        }
    }

    public static KozelClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        KozelPhase phase = KozelPhase.fromOrdinal(buf.readByte());
        KozelScoreLimit scoreLimit = KozelScoreLimit.fromOrdinal(buf.readByte());
        int teamPairing = buf.readByte();
        String team0Name = buf.readUtf(32);
        String team1Name = buf.readUtf(32);
        int team0ColorIndex = buf.readByte();
        int team1ColorIndex = buf.readByte();
        int catalogIdx = buf.readVarInt();
        int roundNumber = buf.readVarInt();
        int matchesPlayed = buf.readVarInt();
        int lobbyBotCount = buf.readByte();

        UUID hostUuid = readOptUuid(buf);
        UUID viewerUuid = readOptUuid(buf);
        boolean spectator = buf.readBoolean();
        int viewerTeam = buf.readByte();
        UUID activeUuid = readOptUuid(buf);
        UUID trickWinnerUuid = readOptUuid(buf);

        int t0Pen = buf.readVarInt();
        int t1Pen = buf.readVarInt();
        int eggsPen = buf.readVarInt();
        int t0Pts = buf.readVarInt();
        int t1Pts = buf.readVarInt();
        int t0Tricks = buf.readByte();
        int t1Tricks = buf.readByte();
        int lastRoundWin = buf.readByte();
        int lastRoundPen = buf.readVarInt();
        boolean lastRoundDraw = buf.readBoolean();
        int winTeam = buf.readByte();
        boolean mandatoryFirst = buf.readBoolean();
        boolean canPlayCard = buf.readBoolean();

        int legalCount = buf.readVarInt();
        List<Integer> legalIds = new ArrayList<>(legalCount);
        for (int i = 0; i < legalCount; i++) {
            legalIds.add((int) buf.readByte());
        }

        int handCount = buf.readVarInt();
        List<Card> viewerHand = new ArrayList<>(handCount);
        for (int i = 0; i < handCount; i++) {
            int id = buf.readByte();
            if (id >= 0 && id < Card.TOTAL_CARDS) {
                viewerHand.add(Card.fromId(id));
            }
        }

        int trickCount = buf.readVarInt();
        List<KozelClientSnapshot.TrickCardView> trick = new ArrayList<>(trickCount);
        for (int i = 0; i < trickCount; i++) {
            int seatIdx = buf.readByte();
            UUID pid = buf.readUUID();
            int cid = buf.readByte();
            if (cid >= 0 && cid < Card.TOTAL_CARDS) {
                trick.add(new KozelClientSnapshot.TrickCardView(seatIdx, pid, Card.fromId(cid)));
            }
        }

        int lastTrickCount = buf.readVarInt();
        List<KozelClientSnapshot.TrickCardView> lastTrick = new ArrayList<>(lastTrickCount);
        for (int i = 0; i < lastTrickCount; i++) {
            int seatIdx = buf.readByte();
            UUID pid = buf.readUUID();
            int cid = buf.readByte();
            if (cid >= 0 && cid < Card.TOTAL_CARDS) {
                lastTrick.add(new KozelClientSnapshot.TrickCardView(seatIdx, pid, Card.fromId(cid)));
            }
        }
        UUID lastTrickWinner = readOptUuid(buf);
        int lastTrickPoints = buf.readVarInt();

        int histCount = buf.readVarInt();
        List<KozelRoundRecord> roundHistory = new ArrayList<>(histCount);
        for (int i = 0; i < histCount; i++) {
            roundHistory.add(new KozelRoundRecord(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readByte(),
                    buf.readByte(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readByte(),
                    buf.readVarInt(),
                    buf.readVarInt()
            ));
        }

        String pausedMissingNames = buf.readUtf(128);
        int pauseVotes = buf.readByte();
        int pauseVotesReq = buf.readByte();
        boolean viewerVoted = buf.readBoolean();

        String statusKey = buf.readUtf(128);
        String statusArg1 = buf.readUtf(64);
        String statusArg2 = buf.readUtf(64);
        int autoContinueTicks = buf.readVarInt();

        int playerCount = buf.readVarInt();
        List<KozelClientSnapshot.PlayerView> players = new ArrayList<>(playerCount);
        for (int i = 0; i < playerCount; i++) {
            UUID pid = buf.readUUID();
            String name = buf.readUtf(64);
            int slotIdx = buf.readByte();
            int teamIdx = buf.readByte();
            int cardCount = buf.readVarInt();
            int tricksWon = buf.readByte();
            int pointsWon = buf.readVarInt();
            int flags = buf.readByte();
            int wins = buf.readVarInt();
            int losses = buf.readVarInt();
            players.add(new KozelClientSnapshot.PlayerView(
                    pid, name, slotIdx, teamIdx, cardCount, tricksWon, pointsWon,
                    (flags & 1) != 0, (flags & 2) != 0, wins, losses
            ));
        }

        return new KozelClientSnapshot(
                phase, scoreLimit, teamPairing, team0Name, team1Name, team0ColorIndex, team1ColorIndex,
                catalogIdx, roundNumber, matchesPlayed, lobbyBotCount,
                hostUuid, viewerUuid, spectator, viewerTeam, activeUuid, trickWinnerUuid,
                t0Pen, t1Pen, eggsPen, t0Pts, t1Pts, t0Tricks, t1Tricks,
                lastRoundWin, lastRoundPen, lastRoundDraw, winTeam, mandatoryFirst, canPlayCard,
                legalIds, viewerHand, trick, lastTrick, lastTrickWinner, lastTrickPoints, roundHistory,
                pausedMissingNames, pauseVotes, pauseVotesReq, viewerVoted,
                statusKey, statusArg1, statusArg2, autoContinueTicks, players
        );
    }

    public static void saveNbt(KozelGameEngine engine, CompoundTag tag) {
        tag.putInt("ScoreLimit", engine.getScoreLimit().ordinal());
        tag.putInt("CatalogIndex", engine.getSelectedCatalogIndex());
        tag.putInt("MatchesPlayed", engine.getMatchesPlayed());

        ListTag statsList = new ListTag();
        for (Map.Entry<UUID, KozelPlayerSessionStats> entry : engine.getSessionStatsView().entrySet()) {
            CompoundTag st = new CompoundTag();
            st.putUUID("Id", entry.getKey());
            st.putInt("Wins", entry.getValue().getWins());
            st.putInt("Losses", entry.getValue().getLosses());
            statsList.add(st);
        }
        tag.put("Stats", statsList);
    }

    public static void loadNbt(KozelGameEngine engine, CompoundTag tag) {
        if (tag.contains("ScoreLimit", Tag.TAG_INT)) {
            engine.setScoreLimit(KozelScoreLimit.fromOrdinal(tag.getInt("ScoreLimit")));
        }
        if (tag.contains("CatalogIndex", Tag.TAG_INT)) {
            engine.setSelectedCatalogIndex(tag.getInt("CatalogIndex"));
        }
        if (tag.contains("MatchesPlayed", Tag.TAG_INT)) {
            engine.setMatchesPlayed(tag.getInt("MatchesPlayed"));
        }
        if (tag.contains("Stats", Tag.TAG_LIST)) {
            ListTag statsList = tag.getList("Stats", Tag.TAG_COMPOUND);
            for (int i = 0; i < statsList.size(); i++) {
                CompoundTag st = statsList.getCompound(i);
                if (st.hasUUID("Id")) {
                    engine.putSessionStats(st.getUUID("Id"),
                            new KozelPlayerSessionStats(st.getInt("Wins"), st.getInt("Losses")));
                }
            }
        }
    }

    public static CompoundTag writeWorldState(KozelGameEngine engine, Map<UUID, Float> humanSeatAngles,
                                              Direction tableFacing) {
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForFacing(tableFacing);
        CompoundTag view = new CompoundTag();
        view.putInt("Phase", engine.getPhase().ordinal());
        view.putInt("ScoreLimit", engine.getScoreLimit().ordinal());
        UUID activeUuid = engine.getActivePlayerUuid();
        if (activeUuid != null) {
            view.putUUID("Active", activeUuid);
        }
        UUID trickWinner = engine.getTrickWinnerUuid();
        if (trickWinner != null) {
            view.putUUID("TrickWinner", trickWinner);
        }
        view.putInt("Team0Pen", engine.getTeam0Penalty());
        view.putInt("Team1Pen", engine.getTeam1Penalty());
        view.putInt("EggsPen", engine.getEggsPenalty());
        view.putInt("Team0Pts", engine.getTeamRoundPoints(0));
        view.putInt("Team1Pts", engine.getTeamRoundPoints(1));
        view.putInt("Team0Tricks", engine.getTeamRoundTricks(0));
        view.putInt("Team1Tricks", engine.getTeamRoundTricks(1));

        float[] seatAngles = new float[KozelGameEngine.PLAYER_COUNT];
        ListTag seatsTag = new ListTag();
        if (engine.getPhase() == KozelPhase.LOBBY) {
            var seated = engine.getCurrentlySeatedView();
            for (int i = 0; i < seated.size(); i++) {
                var seat = seated.get(i);
                CompoundTag st = new CompoundTag();
                st.putUUID("Id", seat.uuid());
                st.putString("Name", seat.name());
                int slotIdx = seat.chairSlotIndex();
                float angle = (slotIdx >= 0 && slotIdx < tableSlots.size())
                        ? tableSlots.get(slotIdx).angleRad()
                        : 0.0F;
                if (i < seatAngles.length) seatAngles[i] = angle;
                st.putFloat("Angle", angle);
                st.putInt("SlotIdx", slotIdx);
                st.putInt("Team", engine.teamIndexForSeat(i));
                st.putInt("Cards", 0);
                st.putInt("Tricks", 0);
                st.putBoolean("ActiveTurn", false);
                st.putBoolean("Left", false);
                seatsTag.add(st);
            }
        } else {
            var players = engine.getMatchPlayersView();
            for (int i = 0; i < players.size(); i++) {
                KozelPlayerSeatState ps = players.get(i);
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
                if (i < seatAngles.length) seatAngles[i] = angle;
                st.putFloat("Angle", angle);
                st.putInt("SlotIdx", slotIdx);
                st.putInt("Team", ps.getTeamIndex());
                st.putInt("Cards", ps.getHand().size());
                st.putInt("Tricks", ps.getTricksWon());
                st.putBoolean("ActiveTurn", engine.getPhase() == KozelPhase.PLAYING
                        && Objects.equals(ps.getUuid(), activeUuid));
                st.putBoolean("Left", ps.isLeftTable());
                seatsTag.add(st);
            }
        }
        view.put("Seats", seatsTag);

        ListTag trickTag = new ListTag();
        var matchPlayers = engine.getMatchPlayersView();
        for (KozelTrickCard tc : engine.getCurrentTrickView()) {
            CompoundTag tt = new CompoundTag();
            tt.putInt("Seat", tc.seatIndex());
            tt.putUUID("Id", tc.playerUuid());
            String pName = (tc.seatIndex() >= 0 && tc.seatIndex() < matchPlayers.size())
                    ? matchPlayers.get(tc.seatIndex()).getName() : "";
            int pTeam = (tc.seatIndex() >= 0 && tc.seatIndex() < matchPlayers.size())
                    ? matchPlayers.get(tc.seatIndex()).getTeamIndex() : 0;
            tt.putString("Name", pName);
            tt.putInt("Team", pTeam);
            float ang = (tc.seatIndex() >= 0 && tc.seatIndex() < seatAngles.length)
                    ? seatAngles[tc.seatIndex()]
                    : 0.0F;
            tt.putFloat("Angle", ang);
            tt.putInt("Card", tc.card().getId());
            trickTag.add(tt);
        }
        view.put("Trick", trickTag);
        return view;
    }

    public static KozelWorldRenderState readWorldState(CompoundTag view) {
        KozelPhase phase = KozelPhase.fromOrdinal(view.getInt("Phase"));
        KozelScoreLimit scoreLimit = KozelScoreLimit.fromOrdinal(view.getInt("ScoreLimit"));
        UUID active = view.hasUUID("Active") ? view.getUUID("Active") : null;
        UUID trickWinner = view.hasUUID("TrickWinner") ? view.getUUID("TrickWinner") : null;
        int t0Pen = view.getInt("Team0Pen");
        int t1Pen = view.getInt("Team1Pen");
        int eggsPen = view.getInt("EggsPen");
        int t0Pts = view.getInt("Team0Pts");
        int t1Pts = view.getInt("Team1Pts");
        int t0Tricks = view.getInt("Team0Tricks");
        int t1Tricks = view.getInt("Team1Tricks");

        List<KozelWorldRenderState.TrickCardVisual> trickCards = new ArrayList<>();
        ListTag trickTag = view.getList("Trick", Tag.TAG_COMPOUND);
        for (int i = 0; i < trickTag.size(); i++) {
            CompoundTag tt = trickTag.getCompound(i);
            if (!tt.hasUUID("Id")) continue;
            int cid = tt.getInt("Card");
            if (cid >= 0 && cid < Card.TOTAL_CARDS) {
                trickCards.add(new KozelWorldRenderState.TrickCardVisual(
                        tt.getInt("Seat"),
                        tt.getUUID("Id"),
                        tt.getString("Name"),
                        tt.getInt("Team"),
                        tt.getFloat("Angle"),
                        Card.fromId(cid)
                ));
            }
        }

        List<KozelWorldRenderState.SeatVisual> seats = new ArrayList<>();
        ListTag seatsTag = view.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < seatsTag.size(); i++) {
            CompoundTag st = seatsTag.getCompound(i);
            if (!st.hasUUID("Id")) continue;
            seats.add(new KozelWorldRenderState.SeatVisual(
                    st.getUUID("Id"),
                    st.getString("Name"),
                    st.getFloat("Angle"),
                    st.contains("SlotIdx") ? st.getInt("SlotIdx") : -1,
                    st.getInt("Team"),
                    st.getInt("Cards"),
                    st.getInt("Tricks"),
                    st.getBoolean("ActiveTurn"),
                    st.getBoolean("Left")
            ));
        }

        return new KozelWorldRenderState(
                phase, scoreLimit, active, trickWinner,
                t0Pen, t1Pen, eggsPen, t0Pts, t1Pts, t0Tricks, t1Tricks,
                trickCards, seats
        );
    }

    public static List<Float> getActiveBotSeatAngles(KozelGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        List<Float> list = new ArrayList<>();
        for (KozelPlayerSeatState ps : engine.getMatchPlayersView()) {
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
