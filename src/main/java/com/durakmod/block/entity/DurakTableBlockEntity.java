package com.durakmod.block.entity;

import com.durakmod.block.DurakChairBlock;
import com.durakmod.entity.SeatEntity;
import com.durakmod.game.Card;
import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.DurakGameEngine;
import com.durakmod.game.GameMode;
import com.durakmod.game.GamePhase;
import com.durakmod.game.PlayerSeatState;
import com.durakmod.game.PlayerSessionStats;
import com.durakmod.game.SeatPlayerInfo;
import com.durakmod.game.Suit;
import com.durakmod.game.TableSlot;
import com.durakmod.game.TableWorldRenderState;
import com.durakmod.game.YoutubeUrlValidator;
import com.durakmod.menu.DurakTableMenu;
import com.durakmod.network.DurakActionPayload;
import com.durakmod.network.DurakBluffCaughtPayload;
import com.durakmod.network.DurakEmotePayload;
import com.durakmod.network.DurakMusicControlPayload;
import com.durakmod.network.DurakMusicSyncPayload;
import com.durakmod.network.DurakSetMusicPayload;
import com.durakmod.network.DurakStateSyncPayload;
import com.durakmod.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class DurakTableBlockEntity extends BlockEntity implements MenuProvider {
    // 3x3 round table has radius 1.5 blocks; chairs placed around rim sit at ~2.0..3.5 blocks from center
    public static final double SEAT_RADIUS = 3.5;
    private static final double SEAT_RADIUS_SQ = SEAT_RADIUS * SEAT_RADIUS;
    private static final int BOT_ACTION_DELAY_TICKS = 18;
    private static final int BOT_DRAW_DELAY_TICKS = 8;

    private final DurakGameEngine engine = new DurakGameEngine();
    private final Map<UUID, Float> humanSeatAngles = new HashMap<>();
    private int tickCounter = 0;
    private int botActionCooldown = 0;

    // Synced custom YouTube music state for this table (transient runtime state)
    private int customMusicTrackId = 0;
    private int customMusicControlRev = 0;
    private String customMusicUrl = "";
    private boolean customMusicPaused = false;
    private long customMusicPositionMs = 0L;
    private long customMusicAnchorMs = 0L;
    private String customMusicSetBy = "";

    // Client-side public visual snapshot for 3D BlockEntityRenderer
    private TableWorldRenderState clientRenderState = TableWorldRenderState.EMPTY_LOBBY;

    public DurakTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DURAK_TABLE.get(), pos, state);
    }

    public DurakGameEngine getEngine() {
        return engine;
    }

    public TableWorldRenderState getClientRenderState() {
        return clientRenderState;
    }

    public static boolean isChairInRange(BlockPos tablePos, BlockPos chairPos) {
        int dy = Math.abs(chairPos.getY() - tablePos.getY());
        if (dy > 1) {
            return false;
        }
        double dx = chairPos.getX() - tablePos.getX();
        double dz = chairPos.getZ() - tablePos.getZ();
        double distSq = dx * dx + dz * dz;
        return distSq > 0.01 && distSq <= SEAT_RADIUS_SQ;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DurakTableBlockEntity be) {
        be.tickCounter++;
        if (be.tickCounter % 10 == 0) {
            if (be.refreshSeatedPlayers()) {
                be.broadcastStateToViewers();
            }
        }

        if (be.engine.getPhase().isInMatch() && be.engine.hasPendingBotMove()) {
            if (be.botActionCooldown > 0) {
                be.botActionCooldown--;
            } else {
                UUID prevLoser = be.engine.getLastLoserUuid();
                GamePhase prevPhase = be.engine.getPhase();
                if (be.engine.tickBotStep()) {
                    be.botActionCooldown = be.engine.getPhase() == GamePhase.DRAWING
                            ? BOT_DRAW_DELAY_TICKS
                            : BOT_ACTION_DELAY_TICKS;
                    DurakGameEngine.BluffCheckResult caught = be.engine.pollLastBluffCaught();
                    boolean bluffCaught = caught != null && caught.caught();
                    if (bluffCaught) {
                        be.broadcastBluffCaught(caught.slotIndex(), caught.blufferUuid());
                    }
                    if (bluffCaught
                            || !Objects.equals(prevLoser, be.engine.getLastLoserUuid())
                            || prevPhase != be.engine.getPhase()) {
                        be.setChanged();
                    }
                    be.broadcastStateToViewers();
                }
            }
        } else {
            be.botActionCooldown = be.engine.getPhase() == GamePhase.DRAWING
                    ? BOT_DRAW_DELAY_TICKS
                    : BOT_ACTION_DELAY_TICKS;
        }
    }

    public static void refreshNearbyTables(Level level, BlockPos origin) {
        if (level.isClientSide) {
            return;
        }
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    if (level.getBlockEntity(p) instanceof DurakTableBlockEntity tableBe && isChairInRange(p, origin)) {
                        tableBe.refreshSeatedPlayers();
                        tableBe.broadcastStateToViewers();
                    }
                }
            }
        }
    }

    public static void notifyNearbyTables(Level level, BlockPos origin, @Nullable UUID playerUuid) {
        if (level.isClientSide) {
            return;
        }
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    if (level.getBlockEntity(p) instanceof DurakTableBlockEntity tableBe && isChairInRange(p, origin)) {
                        UUID prevLoser = tableBe.engine.getLastLoserUuid();
                        if (playerUuid != null) {
                            tableBe.engine.notifyPlayerLeft(playerUuid);
                            tableBe.pauseCustomMusic();
                        }
                        tableBe.refreshSeatedPlayers();
                        if (!Objects.equals(prevLoser, tableBe.engine.getLastLoserUuid())) {
                            tableBe.setChanged();
                        }
                        tableBe.broadcastStateToViewers();
                    }
                }
            }
        }
    }

    private record SeatedCandidate(UUID uuid, String name, double angle, double distSq) {
    }

    /**
     * Finds players seated on DurakChairBlocks within 3.5 blocks around this 3x3 round table
     * and sorts them clockwise via Math.atan2(dz, dx) around table center.
     */
    public boolean refreshSeatedPlayers() {
        if (level == null || level.isClientSide) {
            return false;
        }

        double centerX = worldPosition.getX() + 0.5;
        double centerZ = worldPosition.getZ() + 0.5;
        List<SeatedCandidate> candidates = new ArrayList<>();

        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos chairPos = worldPosition.offset(dx, dy, dz);
                    if (!isChairInRange(worldPosition, chairPos)) {
                        continue;
                    }
                    if (!(level.getBlockState(chairPos).getBlock() instanceof DurakChairBlock)) {
                        continue;
                    }
                    for (SeatEntity seat : DurakChairBlock.getSeatsAt(level, chairPos)) {
                        if (seat.getFirstPassenger() instanceof ServerPlayer sp && sp.isAlive() && !sp.hasDisconnected()) {
                            double relX = (chairPos.getX() + 0.5) - centerX;
                            double relZ = (chairPos.getZ() + 0.5) - centerZ;
                            double angle = Math.atan2(relZ, relX);
                            double distSq = relX * relX + relZ * relZ;
                            candidates.add(new SeatedCandidate(sp.getUUID(), sp.getGameProfile().getName(), angle, distSq));
                        }
                    }
                }
            }
        }

        if (candidates.size() > DurakGameEngine.MAX_PLAYERS) {
            candidates.sort(Comparator.comparingDouble(SeatedCandidate::distSq));
            candidates = new ArrayList<>(candidates.subList(0, DurakGameEngine.MAX_PLAYERS));
        }
        candidates.sort(Comparator.comparingDouble(SeatedCandidate::angle));

        Set<UUID> prevSeatedHumans = new HashSet<>(humanSeatAngles.keySet());
        humanSeatAngles.clear();
        List<SeatPlayerInfo> clockwise = new ArrayList<>(candidates.size());
        for (SeatedCandidate c : candidates) {
            humanSeatAngles.put(c.uuid(), (float) c.angle());
            clockwise.add(new SeatPlayerInfo(c.uuid(), c.name()));
        }

        boolean humanLeft = false;
        for (UUID prevId : prevSeatedHumans) {
            if (!humanSeatAngles.containsKey(prevId)) {
                humanLeft = true;
                break;
            }
        }
        if (humanLeft) {
            pauseCustomMusic();
        }

        UUID prevLoser = engine.getLastLoserUuid();
        boolean changed = engine.syncSeatedPlayers(clockwise);
        if (!Objects.equals(prevLoser, engine.getLastLoserUuid())) {
            setChanged();
        }
        return changed;
    }

    public void handleAction(ServerPlayer player, DurakActionPayload payload) {
        if (level == null || level.isClientSide) {
            return;
        }
        if (player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) > 81.0) {
            return;
        }

        refreshSeatedPlayers();

        GameMode prevMode = engine.getMode();
        UUID prevLoser = engine.getLastLoserUuid();
        int prevBots = engine.getBotCount();
        int prevRounds = engine.getRoundsPlayed();
        GamePhase prevPhase = engine.getPhase();

        UUID actor = player.getUUID();
        if (payload.action() == DurakActionPayload.ActionType.SEND_EMOTE) {
            if (payload.cardId() >= 0 && payload.cardId() < 16) {
                broadcastEmote(actor, payload.cardId());
            }
            return;
        }

        boolean changed = switch (payload.action()) {
            case START_GAME -> engine.startGame(actor);
            case TOGGLE_MODE -> engine.toggleMode(actor);
            case ADD_BOT -> engine.addBot(actor);
            case REMOVE_BOT -> engine.removeBot(actor);
            case ATTACK -> {
                if (payload.cardId() >= 0 && payload.cardId() < Card.TOTAL_CARDS) {
                    yield engine.playAttackCard(actor, Card.fromId(payload.cardId()));
                }
                yield false;
            }
            case DEFEND -> {
                if (payload.cardId() >= 0 && payload.cardId() < Card.TOTAL_CARDS) {
                    yield engine.playDefendCard(actor, Card.fromId(payload.cardId()), payload.targetSlotIndex());
                }
                yield false;
            }
            case TRANSFER -> {
                if (payload.cardId() >= 0 && payload.cardId() < Card.TOTAL_CARDS) {
                    yield engine.playTransferCard(actor, Card.fromId(payload.cardId()));
                }
                yield false;
            }
            case TAKE -> engine.declareTake(actor);
            case PASS_OR_BITO -> engine.declareBitoOrPass(actor);
            case DRAW_CARD -> engine.drawCardFromDeck(actor);
            case CONTINUE_SESSION -> engine.continueSession(actor);
            case NEW_GAME -> engine.startNewSession(actor);
            case RETURN_TO_LOBBY -> engine.returnToLobby(actor);
            case VOTE_REPLACE_BOT -> engine.voteReplaceWithBot(actor);
            case ABORT_PAUSED -> engine.abortPausedMatch(actor);
            case INSPECT_BLUFF -> engine.inspectBluff(actor, payload.targetSlotIndex()).caught();
            case SEND_EMOTE -> false;
            case REQUEST_SYNC -> {
                syncToPlayer(player);
                sendMusicSyncToPlayer(player);
                yield false;
            }
        };

        DurakGameEngine.BluffCheckResult caught = engine.pollLastBluffCaught();
        boolean bluffCaught = caught != null && caught.caught();
        if (bluffCaught) {
            broadcastBluffCaught(caught.slotIndex(), caught.blufferUuid());
        }

        if (bluffCaught
                || prevMode != engine.getMode()
                || prevBots != engine.getBotCount()
                || prevRounds != engine.getRoundsPlayed()
                || prevPhase != engine.getPhase()
                || !Objects.equals(prevLoser, engine.getLastLoserUuid())) {
            setChanged();
        }

        if (changed) {
            botActionCooldown = engine.getPhase() == GamePhase.DRAWING
                    ? BOT_DRAW_DELAY_TICKS
                    : BOT_ACTION_DELAY_TICKS;
            broadcastStateToViewers();
        } else if (payload.action() != DurakActionPayload.ActionType.REQUEST_SYNC) {
            syncToPlayer(player);
        }
    }

    public void syncToPlayer(ServerPlayer player) {
        ClientGameSnapshot snapshot = engine.buildSnapshotFor(player.getUUID());
        PacketDistributor.sendToPlayer(player, new DurakStateSyncPayload(worldPosition, snapshot));
    }

    private long getCurrentMusicPositionMs() {
        if (customMusicUrl.isEmpty()) {
            return 0L;
        }
        if (customMusicPaused) {
            return Math.max(0L, customMusicPositionMs);
        }
        return Math.max(0L, customMusicPositionMs + Math.max(0L, System.currentTimeMillis() - customMusicAnchorMs));
    }

    public void sendMusicSyncToPlayer(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new DurakMusicSyncPayload(
                worldPosition,
                customMusicTrackId,
                customMusicControlRev,
                customMusicUrl,
                customMusicPaused,
                getCurrentMusicPositionMs(),
                customMusicSetBy));
    }

    public void pauseCustomMusic() {
        if (customMusicUrl.isEmpty() || customMusicPaused) {
            return;
        }
        customMusicPositionMs = getCurrentMusicPositionMs();
        customMusicAnchorMs = System.currentTimeMillis();
        customMusicPaused = true;
        customMusicControlRev++;
        broadcastMusicSync();
    }

    public void onViewerClosed(ServerPlayer player) {
        if (level == null || level.isClientSide || customMusicUrl.isEmpty()) {
            return;
        }
        boolean wasSeated = humanSeatAngles.containsKey(player.getUUID());
        boolean anyOtherViewerOpen = false;
        if (level instanceof ServerLevel serverLevel) {
            for (ServerPlayer sp : serverLevel.players()) {
                if (sp != player && sp.containerMenu instanceof DurakTableMenu menu && menu.getTablePos().equals(worldPosition)) {
                    anyOtherViewerOpen = true;
                    break;
                }
            }
        }
        if (wasSeated || !anyOtherViewerOpen) {
            pauseCustomMusic();
        }
    }

    public void handleSetMusic(ServerPlayer player, DurakSetMusicPayload payload) {
        if (level == null || level.isClientSide) {
            return;
        }
        if (player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) > 81.0) {
            return;
        }
        refreshSeatedPlayers();
        if (!engine.canControlTable(player.getUUID())) {
            return;
        }
        String normalized = YoutubeUrlValidator.normalizeOrNull(payload.youtubeUrl());
        if (normalized == null) {
            return;
        }
        customMusicTrackId++;
        customMusicControlRev = 0;
        customMusicUrl = normalized;
        customMusicPaused = false;
        customMusicPositionMs = 0L;
        customMusicAnchorMs = normalized.isEmpty() ? 0L : System.currentTimeMillis();
        customMusicSetBy = normalized.isEmpty() ? "" : player.getGameProfile().getName();
        broadcastMusicSync();
    }

    public void handleMusicControl(ServerPlayer player, DurakMusicControlPayload payload) {
        if (level == null || level.isClientSide || customMusicUrl.isEmpty()) {
            return;
        }
        if (player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) > 81.0) {
            return;
        }
        refreshSeatedPlayers();
        if (!engine.canControlTable(player.getUUID())) {
            return;
        }
        long now = System.currentTimeMillis();
        long currentPos = getCurrentMusicPositionMs();
        long reportedPos = payload.valueMs() > 0L ? payload.valueMs() : currentPos;
        switch (payload.action()) {
            case TOGGLE_PAUSE -> {
                customMusicPositionMs = reportedPos;
                customMusicPaused = !customMusicPaused;
            }
            case PAUSE -> {
                customMusicPositionMs = reportedPos;
                customMusicPaused = true;
            }
            case RESUME -> {
                customMusicPositionMs = reportedPos;
                customMusicPaused = false;
            }
            case SEEK -> customMusicPositionMs = Math.max(0L, payload.valueMs());
            case SEEK_DELTA -> customMusicPositionMs = Math.max(0L, currentPos + payload.valueMs());
        }
        customMusicAnchorMs = now;
        customMusicControlRev++;
        broadcastMusicSync();
    }

    public void broadcastMusicSync() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        DurakMusicSyncPayload musicPayload = new DurakMusicSyncPayload(
                worldPosition,
                customMusicTrackId,
                customMusicControlRev,
                customMusicUrl,
                customMusicPaused,
                getCurrentMusicPositionMs(),
                customMusicSetBy);
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof DurakTableMenu menu && menu.getTablePos().equals(worldPosition)) {
                PacketDistributor.sendToPlayer(sp, musicPayload);
            }
        }
    }

    public void broadcastEmote(UUID senderUuid, int emoteId) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        DurakEmotePayload emotePayload = new DurakEmotePayload(worldPosition, senderUuid, emoteId);
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof DurakTableMenu menu && menu.getTablePos().equals(worldPosition)) {
                PacketDistributor.sendToPlayer(sp, emotePayload);
            }
        }
    }

    public void broadcastBluffCaught(int slotIndex, UUID blufferUuid) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        DurakBluffCaughtPayload payload = new DurakBluffCaughtPayload(worldPosition, slotIndex, blufferUuid);
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof DurakTableMenu menu && menu.getTablePos().equals(worldPosition)) {
                PacketDistributor.sendToPlayer(sp, payload);
            }
        }
    }

    public void broadcastStateToViewers() {
        syncWorldVisuals();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof DurakTableMenu menu && menu.getTablePos().equals(worldPosition)) {
                syncToPlayer(sp);
            }
        }
    }

    private void syncWorldVisuals() {
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    // ---- Public World-Visual Sync (Anti-Cheat Safe) ----

    private CompoundTag writeWorldViewTag() {
        CompoundTag view = new CompoundTag();
        view.putByte("Phase", (byte) engine.getPhase().getId());
        view.putByte("Trump", (byte) (engine.getTrumpSuit() != null ? engine.getTrumpSuit().getId() : -1));
        view.putByte("Bottom", (byte) (engine.getBottomTrumpCard() != null ? engine.getBottomTrumpCard().getId() : -1));
        view.putInt("Deck", engine.getDeckCount());
        view.putInt("Discard", engine.getDiscardCount());

        ListTag slotsTag = new ListTag();
        for (TableSlot slot : engine.getTableSlotsView()) {
            CompoundTag st = new CompoundTag();
            st.putByte("A", (byte) slot.getAttackCard().getId());
            st.putByte("D", (byte) (slot.getDefenseCard() != null ? slot.getDefenseCard().getId() : -1));
            slotsTag.add(st);
        }
        view.put("Slots", slotsTag);

        List<PlayerSeatState> players = engine.getMatchPlayersView();
        ListTag seatsTag = new ListTag();
        int n = players.size();
        UUID mainAtk = engine.getMainAttackerUuid();
        UUID def = engine.getDefenderUuid();
        for (int i = 0; i < n; i++) {
            PlayerSeatState ps = players.get(i);
            if (ps.isLeftTable()) {
                continue;
            }
            float angle;
            if (humanSeatAngles.containsKey(ps.getUuid())) {
                angle = humanSeatAngles.get(ps.getUuid());
            } else {
                // Distribute bots evenly around the round table relative to first human
                float baseAngle = humanSeatAngles.values().stream().findFirst().orElse((float) (Math.PI / 2.0));
                angle = baseAngle + (float) (2.0 * Math.PI * i / Math.max(1, n));
            }
            CompoundTag pt = new CompoundTag();
            pt.putFloat("Ang", angle);
            pt.putInt("Cnt", ps.getHand().size());
            pt.putBoolean("Atk", Objects.equals(ps.getUuid(), mainAtk));
            pt.putBoolean("Def", Objects.equals(ps.getUuid(), def));
            seatsTag.add(pt);
        }
        view.put("Seats", seatsTag);
        return view;
    }

    private static TableWorldRenderState readWorldViewTag(CompoundTag view) {
        GamePhase phase = GamePhase.fromId(view.getByte("Phase"));
        int trumpId = view.getByte("Trump");
        Suit trump = trumpId >= 0 ? Suit.fromId(trumpId) : null;
        int bottomId = view.getByte("Bottom");
        Card bottom = bottomId >= 0 ? Card.fromId(bottomId) : null;
        int deckCount = view.getInt("Deck");
        int discardCount = view.getInt("Discard");

        List<ClientGameSnapshot.TableSlotView> slots = new ArrayList<>();
        ListTag slotsTag = view.getList("Slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < slotsTag.size(); i++) {
            CompoundTag st = slotsTag.getCompound(i);
            Card a = Card.fromId(st.getByte("A"));
            int dId = st.getByte("D");
            Card d = dId >= 0 ? Card.fromId(dId) : null;
            slots.add(new ClientGameSnapshot.TableSlotView(a, d));
        }

        List<TableWorldRenderState.SeatVisual> seats = new ArrayList<>();
        ListTag seatsTag = view.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < seatsTag.size(); i++) {
            CompoundTag pt = seatsTag.getCompound(i);
            seats.add(new TableWorldRenderState.SeatVisual(
                    pt.getFloat("Ang"),
                    pt.getInt("Cnt"),
                    pt.getBoolean("Atk"),
                    pt.getBoolean("Def")
            ));
        }

        return new TableWorldRenderState(phase, trump, bottom, deckCount, discardCount, slots, seats);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.put("WorldView", writeWorldViewTag());
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ---- NBT Persistence (1.21.1 HolderLookup.Provider) ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("GameMode", engine.getMode().getId());
        tag.putInt("BotCount", engine.getBotCount());
        tag.putInt("RoundsPlayed", engine.getRoundsPlayed());
        if (engine.getLastLoserUuid() != null) {
            tag.putUUID("LastLoserUuid", engine.getLastLoserUuid());
        }
        ListTag statsList = new ListTag();
        for (Map.Entry<UUID, PlayerSessionStats> entry : engine.getSessionStatsView().entrySet()) {
            CompoundTag st = new CompoundTag();
            PlayerSessionStats val = entry.getValue();
            st.putUUID("Uuid", entry.getKey());
            st.putInt("Wins", val.getWins());
            st.putInt("Losses", val.getLosses());
            st.putInt("Draws", val.getDraws());
            st.putInt("Epolet", val.getEpoletLevel());
            st.putBoolean("Bluffed", val.hasBluffedThisGame());
            statsList.add(st);
        }
        tag.put("SessionStats", statsList);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("GameMode")) {
            engine.setMode(GameMode.fromId(tag.getInt("GameMode")));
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
                    engine.putSessionStats(st.getUUID("Uuid"), new PlayerSessionStats(
                            st.getInt("Wins"),
                            st.getInt("Losses"),
                            st.getInt("Draws"),
                            st.getInt("Epolet"),
                            st.getBoolean("Bluffed")
                    ));
                }
            }
        }
        if (tag.contains("WorldView", Tag.TAG_COMPOUND)) {
            this.clientRenderState = readWorldViewTag(tag.getCompound("WorldView"));
        }
    }

    // ---- MenuProvider ----

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.durakmod.durak_table");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new DurakTableMenu(containerId, playerInventory, worldPosition);
    }
}
