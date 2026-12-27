package com.durakmod.core.table.blockentity;

import com.durakmod.core.catalog.CardGameDescriptor;
import com.durakmod.core.catalog.GameCatalogRegistry;
import com.durakmod.core.game.TableGameEngine;
import com.durakmod.core.game.TableGameEvent;
import com.durakmod.core.game.TableGameSnapshot;
import com.durakmod.core.game.TableWorldState;
import com.durakmod.core.lobby.SeatPlayerInfo;
import com.durakmod.core.lobby.TableHandHoverTracker;
import com.durakmod.core.media.YoutubeUrlValidator;
import com.durakmod.core.network.payload.RadioLimitRejectedPayload;
import com.durakmod.core.network.payload.TableActionPayload;
import com.durakmod.core.network.payload.TableDeckShuffleS2CPayload;
import com.durakmod.core.network.payload.TableEmotePayload;
import com.durakmod.core.network.payload.TableEventPayload;
import com.durakmod.core.network.payload.TableHandHoverS2CPayload;
import com.durakmod.core.network.payload.TableHandShuffleS2CPayload;
import com.durakmod.core.network.payload.TableMusicControlPayload;
import com.durakmod.core.network.payload.TableMusicSyncPayload;
import com.durakmod.core.network.payload.TableSetMusicPayload;
import com.durakmod.core.network.payload.TableStateSyncPayload;
import com.durakmod.core.radio.ActiveRadioManager;
import com.durakmod.core.radio.RadioSource;
import com.durakmod.core.registry.ModBlockEntities;
import com.durakmod.core.table.TableGameDefinition;
import com.durakmod.core.table.TableGameRegistry;
import com.durakmod.core.table.TableMusicState;
import com.durakmod.core.table.block.ChairBlock;
import com.durakmod.core.table.block.TableChairSlots;
import com.durakmod.core.table.entity.SeatEntity;
import com.durakmod.core.table.menu.TableMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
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
import java.util.Set;
import java.util.UUID;

/**
 * Game-agnostic table BlockEntity hosting any registered {@link TableGameEngine},
 * chair seating detection, bot ticking, emotes, synced music, and anti-cheat snapshots.
 */
public class TableBlockEntity extends BlockEntity implements MenuProvider, RadioSource {
    public static final double SEAT_RADIUS = 3.5;
    private static final double SEAT_RADIUS_SQ = SEAT_RADIUS * SEAT_RADIUS;
    private static final int EMOTE_COUNT = 16;
    private static final int EMPTY_TABLE_MUSIC_TIMEOUT_TICKS = 200;

    private ResourceLocation gameId;
    @SuppressWarnings("rawtypes")
    private TableGameDefinition definition;
    private TableGameEngine engine;
    private final TableMusicState musicState = new TableMusicState();
    private final TableHandHoverTracker hoverTracker = new TableHandHoverTracker();
    private final Map<UUID, Long> syncedMusicStampByPlayer = new HashMap<>();
    private final Map<UUID, Float> humanSeatAngles = new HashMap<>();
    private final Map<UUID, Float> matchHumanSeatAngles = new HashMap<>();
    private final Map<Integer, UUID> reservedSlotToParticipant = new HashMap<>();
    private final Map<UUID, Integer> participantToReservedSlot = new HashMap<>();
    private int tickCounter = 0;
    private int botActionCooldown = 0;
    private int emptyTableMusicTicks = 0;

    // Client-side public visual snapshot for 3D BlockEntityRenderer
    private TableWorldState clientRenderState;

    public TableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DURAK_TABLE.get(), pos, state);
        this.gameId = TableGameRegistry.DEFAULT_GAME_ID;
        this.definition = TableGameRegistry.getOrThrow(this.gameId);
        this.engine = this.definition.createEngine();
        this.clientRenderState = this.definition.emptyWorldState();
    }

    public ResourceLocation getGameId() {
        return gameId;
    }

    public TableGameEngine getEngine() {
        return engine;
    }

    public TableWorldState getClientRenderState() {
        return clientRenderState;
    }

    @Override
    public boolean isRadioPlaying() {
        return musicState.isPlaying();
    }

    @Nullable
    private GlobalPos globalPos() {
        return level != null ? GlobalPos.of(level.dimension(), worldPosition) : null;
    }

    private void releaseRadioSlot() {
        if (level != null && !level.isClientSide) {
            ActiveRadioManager.release(globalPos());
        }
    }

    public static boolean isChairInRange(BlockPos tablePos, BlockPos chairPos) {
        return TableChairSlots.isValidSlotForTable(tablePos, chairPos);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TableBlockEntity be) {
        be.tickCounter++;
        if (be.tickCounter % 10 == 0) {
            if (be.refreshSeatedPlayers()) {
                be.broadcastStateToViewers();
            }
        }
        if (be.tickCounter % 20 == 0 && level instanceof ServerLevel serverLevel) {
            long stamp = be.musicState.getSyncStamp();
            for (ServerPlayer sp : serverLevel.players()) {
                double dSq = sp.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (dSq <= 256.0) {
                    if (!Long.valueOf(stamp).equals(be.syncedMusicStampByPlayer.get(sp.getUUID()))) {
                        be.sendMusicSyncToPlayer(sp);
                    }
                } else if (dSq > 676.0) {
                    be.syncedMusicStampByPlayer.remove(sp.getUUID());
                }
            }
        }

        if (be.musicState.isPlaying()) {
            if (!be.humanSeatAngles.isEmpty()) {
                be.emptyTableMusicTicks = 0;
            } else {
                be.emptyTableMusicTicks++;
                if (be.emptyTableMusicTicks >= EMPTY_TABLE_MUSIC_TIMEOUT_TICKS) {
                    be.emptyTableMusicTicks = 0;
                    if (be.musicState.pause()) {
                        be.releaseRadioSlot();
                        be.broadcastMusicSync();
                    }
                }
            }
        } else {
            be.emptyTableMusicTicks = 0;
        }

        if (be.engine.isInMatch() && be.engine.tickEngine()) {
            be.flushEventsAndDirty();
            be.broadcastStateToViewers();
        }

        if (be.engine.isInMatch() && be.engine.hasPendingBotMove()) {
            if (be.botActionCooldown > 0) {
                be.botActionCooldown--;
            } else if (be.engine.tickBotStep()) {
                be.syncMatchHumanSeatAngles();
                be.botActionCooldown = be.engine.getBotActionDelayTicks();
                be.flushEventsAndDirty();
                be.broadcastStateToViewers();
            }
        } else {
            be.botActionCooldown = be.engine.getBotActionDelayTicks();
        }
        be.flushVisualTriggers();
    }

    public static void refreshNearbyTables(Level level, BlockPos origin) {
        if (level.isClientSide) {
            return;
        }
        BlockPos tablePos = TableChairSlots.findTablePosForChair(level, origin);
        if (tablePos != null && level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe) {
            tableBe.refreshSeatedPlayers();
            tableBe.broadcastStateToViewers();
        }
    }

    public static void notifyNearbyTables(Level level, BlockPos origin, @Nullable UUID playerUuid) {
        if (level.isClientSide) {
            return;
        }
        BlockPos tablePos = TableChairSlots.findTablePosForChair(level, origin);
        if (tablePos != null && level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe) {
            if (playerUuid != null) {
                int seatIdx = tableBe.engine.getSeatIndexForPlayer(playerUuid);
                if (seatIdx >= 0 && tableBe.hoverTracker.clearSeat(seatIdx)) {
                    tableBe.broadcastToNearbyPlayers(new TableHandHoverS2CPayload(tableBe.worldPosition, seatIdx, -1));
                }
                tableBe.engine.notifyPlayerLeft(playerUuid);
            }
            tableBe.refreshSeatedPlayers();
            if (tableBe.engine.consumePersistenceDirty()) {
                tableBe.setChanged();
            }
            tableBe.broadcastStateToViewers();
        }
    }

    public boolean refreshSeatedPlayers() {
        if (level == null || level.isClientSide) {
            return false;
        }

        humanSeatAngles.clear();
        List<SeatPlayerInfo> clockwise = new ArrayList<>();
        int maxPlayers = engine.getMaxPlayers();

        // Strictly ordered 1..6 clockwise relative to the table's facing.
        for (TableChairSlots.Slot slot : TableChairSlots.getSlotsForTable(level, worldPosition)) {
            if (clockwise.size() >= maxPlayers) {
                break;
            }
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slot);
            if (!(level.getBlockState(chairPos).getBlock() instanceof ChairBlock)) {
                continue;
            }
            for (SeatEntity seat : ChairBlock.getSeatsAt(level, chairPos)) {
                if (seat.getFirstPassenger() instanceof ServerPlayer sp && sp.isAlive() && !sp.hasDisconnected()) {
                    humanSeatAngles.put(sp.getUUID(), slot.angleRad());
                    clockwise.add(new SeatPlayerInfo(sp.getUUID(), sp.getGameProfile().getName(), slot.index()));
                    break;
                }
            }
        }
        if (!humanSeatAngles.isEmpty()) {
            emptyTableMusicTicks = 0;
        }

        boolean changed = engine.syncSeatedPlayers(clockwise);
        syncMatchHumanSeatAngles();
        if (engine.consumePersistenceDirty()) {
            setChanged();
        }
        return changed;
    }

    private void syncMatchHumanSeatAngles() {
        if (engine.isInMatch()) {
            matchHumanSeatAngles.putAll(humanSeatAngles);
            lockMatchSeatAssignments();
        } else {
            matchHumanSeatAngles.clear();
            reservedSlotToParticipant.clear();
            participantToReservedSlot.clear();
        }
    }

    @SuppressWarnings("unchecked")
    private void lockMatchSeatAssignments() {
        List<UUID> participants = definition.getParticipantOrder(engine);
        if (participants.isEmpty()) {
            return;
        }
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, worldPosition);
        if (reservedSlotToParticipant.isEmpty()) {
            // Pass 0: honor authoritative chairSlotIndex assigned by the engine (humans & bots clockwise)
            Map<UUID, Integer> engineSlots = definition.getParticipantSlots(engine);
            for (UUID pid : participants) {
                Integer slotIdx = engineSlots.get(pid);
                if (slotIdx != null && slotIdx >= 0 && slotIdx < tableSlots.size()
                        && !reservedSlotToParticipant.containsKey(slotIdx)) {
                    reservedSlotToParticipant.put(slotIdx, pid);
                    participantToReservedSlot.put(pid, slotIdx);
                }
            }
            // Pass 1: fallback to physical human seat angles if any participant had no slot index
            for (UUID pid : participants) {
                if (participantToReservedSlot.containsKey(pid)) {
                    continue;
                }
                Float ang = humanSeatAngles.get(pid);
                if (ang != null && Float.isFinite(ang)) {
                    int slotIdx = TableChairSlots.findClosestSlotToAngle(tableSlots, ang).index();
                    if (!reservedSlotToParticipant.containsKey(slotIdx)) {
                        reservedSlotToParticipant.put(slotIdx, pid);
                        participantToReservedSlot.put(pid, slotIdx);
                    }
                }
            }
            // Pass 2: assign any remaining participants to free slots deterministically
            for (UUID pid : participants) {
                if (participantToReservedSlot.containsKey(pid)) {
                    continue;
                }
                for (TableChairSlots.Slot slot : tableSlots) {
                    if (!reservedSlotToParticipant.containsKey(slot.index())) {
                        reservedSlotToParticipant.put(slot.index(), pid);
                        participantToReservedSlot.put(pid, slot.index());
                        break;
                    }
                }
            }
            setChanged();
            return;
        }

        // Preserve existing bindings; if a participant UUID was replaced (e.g. pause bot substitution),
        // remap the exact same slot index to the new UUID.
        Set<UUID> currentSet = new HashSet<>(participants);
        List<Integer> orphanedSlots = new ArrayList<>();
        for (Map.Entry<Integer, UUID> entry : reservedSlotToParticipant.entrySet()) {
            if (!currentSet.contains(entry.getValue())) {
                orphanedSlots.add(entry.getKey());
            }
        }
        List<UUID> newParticipants = new ArrayList<>();
        for (UUID pid : participants) {
            if (!participantToReservedSlot.containsKey(pid)) {
                newParticipants.add(pid);
            }
        }
        if (!orphanedSlots.isEmpty() && !newParticipants.isEmpty()) {
            int count = Math.min(orphanedSlots.size(), newParticipants.size());
            for (int i = 0; i < count; i++) {
                int slotIdx = orphanedSlots.get(i);
                UUID oldId = reservedSlotToParticipant.put(slotIdx, newParticipants.get(i));
                if (oldId != null) {
                    participantToReservedSlot.remove(oldId);
                }
                participantToReservedSlot.put(newParticipants.get(i), slotIdx);
            }
            setChanged();
        }
    }

    public boolean hasLockedSeatAssignments() {
        return engine.isInMatch() && !reservedSlotToParticipant.isEmpty();
    }

    @Nullable
    public BlockPos getReservedChairPos(UUID participantUuid) {
        if (!hasLockedSeatAssignments() || participantUuid == null) {
            return null;
        }
        Integer slotIdx = participantToReservedSlot.get(participantUuid);
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, worldPosition);
        if (slotIdx == null || slotIdx < 0 || slotIdx >= tableSlots.size()) {
            return null;
        }
        return TableChairSlots.slotPos(worldPosition, tableSlots.get(slotIdx));
    }

    public boolean isSlotReservedByOther(BlockPos chairPos, UUID playerUuid) {
        if (!hasLockedSeatAssignments()) {
            return false;
        }
        TableChairSlots.Slot slot = TableChairSlots.findSlotForTable(level, worldPosition, chairPos);
        if (slot == null) {
            return false;
        }
        UUID owner = reservedSlotToParticipant.get(slot.index());
        return owner != null && !owner.equals(playerUuid);
    }

    @Nullable
    public static BlockPos resolveAllowedChairForPlayer(Level level, BlockPos tablePos, BlockPos requestedChairPos, Player player) {
        if (!(level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe)) {
            return requestedChairPos;
        }
        if (!tableBe.hasLockedSeatAssignments()) {
            return requestedChairPos;
        }
        BlockPos reserved = tableBe.getReservedChairPos(player.getUUID());
        if (reserved != null) {
            return reserved;
        }
        if (tableBe.isSlotReservedByOther(requestedChairPos, player.getUUID())) {
            return null;
        }
        return requestedChairPos;
    }

    private Map<UUID, Float> effectiveHumanSeatAngles() {
        if (!engine.isInMatch()) {
            return humanSeatAngles;
        }
        if (!participantToReservedSlot.isEmpty()) {
            List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, worldPosition);
            Map<UUID, Float> locked = new HashMap<>(participantToReservedSlot.size());
            for (Map.Entry<UUID, Integer> entry : participantToReservedSlot.entrySet()) {
                int slotIdx = entry.getValue();
                if (slotIdx >= 0 && slotIdx < tableSlots.size()) {
                    locked.put(entry.getKey(), tableSlots.get(slotIdx).angleRad());
                }
            }
            return locked;
        }
        Map<UUID, Float> combined = new HashMap<>(matchHumanSeatAngles);
        combined.putAll(humanSeatAngles);
        return combined;
    }

    public void handleGameAction(ServerPlayer player, TableActionPayload payload) {
        if (level == null || level.isClientSide) {
            return;
        }
        if (!isPlayerInInteractRange(player) || !payload.gameId().equals(gameId)) {
            return;
        }

        refreshSeatedPlayers();
        syncMatchHumanSeatAngles();
        int actorSeat = engine.getSeatIndexForPlayer(player.getUUID());
        if (actorSeat >= 0 && hoverTracker.clearSeat(actorSeat)) {
            broadcastToNearbyPlayers(new TableHandHoverS2CPayload(worldPosition, actorSeat, -1));
        }
        boolean wasInMatch = engine.isInMatch();
        boolean changed = engine.handleAction(player.getUUID(), payload.action());
        if (changed && wasInMatch && !engine.isInMatch()) {
            resetTableToInitialLobby();
            broadcastStateToViewers();
            return;
        }
        syncMatchHumanSeatAngles();
        flushEventsAndDirty();
        flushVisualTriggers();

        if (changed) {
            botActionCooldown = engine.getBotActionDelayTicks();
            broadcastStateToViewers();
        } else {
            syncToPlayer(player);
        }
    }

    public void handleHandHover(ServerPlayer player, int cardIndex) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player) || !engine.isInMatch()) {
            return;
        }
        int seatIdx = engine.getSeatIndexForPlayer(player.getUUID());
        if (seatIdx < 0) {
            return;
        }
        int handSize = engine.getHandSizeForPlayer(player.getUUID());
        if (hoverTracker.setHoveredIndex(seatIdx, cardIndex, handSize)) {
            broadcastToNearbyPlayers(new TableHandHoverS2CPayload(worldPosition, seatIdx, hoverTracker.getHoveredIndex(seatIdx)));
        }
    }

    private void flushVisualTriggers() {
        int shuffledSeat = engine.consumeLastShuffledSeatIndex();
        if (shuffledSeat >= 0) {
            hoverTracker.clearSeat(shuffledSeat);
            broadcastToNearbyPlayers(new TableHandShuffleS2CPayload(worldPosition, shuffledSeat));
        }
        if (engine.consumeDeckShuffleTrigger()) {
            hoverTracker.clearAll();
            broadcastToNearbyPlayers(new TableDeckShuffleS2CPayload(worldPosition));
        }
    }

    private void broadcastToNearbyPlayers(CustomPacketPayload payload) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        for (ServerPlayer sp : serverLevel.players()) {
            double distSq = sp.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
            if (distSq <= 576.0
                    || (sp.containerMenu instanceof TableMenu menu && menu.getTablePos().equals(worldPosition))) {
                PacketDistributor.sendToPlayer(sp, payload);
            }
        }
    }

    private void resetTableToInitialLobby() {
        this.gameId = TableGameRegistry.DEFAULT_GAME_ID;
        this.definition = TableGameRegistry.getOrThrow(this.gameId);
        this.engine = this.definition.createEngine();
        this.clientRenderState = this.definition.emptyWorldState();
        this.matchHumanSeatAngles.clear();
        this.reservedSlotToParticipant.clear();
        this.participantToReservedSlot.clear();
        this.hoverTracker.clearAll();
        this.botActionCooldown = 0;
        clearBotGhostedChairs();
        refreshSeatedPlayers();
        broadcastToNearbyPlayers(new TableDeckShuffleS2CPayload(worldPosition));
        setChanged();
    }

    public void handleRequestSync(ServerPlayer player) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        refreshSeatedPlayers();
        syncToPlayer(player);
        sendMusicSyncToPlayer(player);
    }

    public void handleSelectGame(ServerPlayer player, ResourceLocation targetGameId) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player) || targetGameId == null) {
            return;
        }
        refreshSeatedPlayers();
        if (engine.isInMatch() || !engine.canControlTable(player.getUUID())) {
            syncToPlayer(player);
            return;
        }
        CardGameDescriptor desc = GameCatalogRegistry.get(targetGameId);
        int catalogIdx = GameCatalogRegistry.indexOf(targetGameId);
        if (desc == null || catalogIdx < 0) {
            syncToPlayer(player);
            return;
        }
        if (desc.playable() && TableGameRegistry.get(targetGameId) != null) {
            boolean switched = !targetGameId.equals(this.gameId);
            if (switched) {
                int preservedBots = engine.getLobbyBotCount();
                this.gameId = targetGameId;
                this.definition = TableGameRegistry.getOrThrow(targetGameId);
                this.engine = this.definition.createEngine();
                this.clientRenderState = this.definition.emptyWorldState();
                this.engine.setLobbyBotCount(preservedBots);
                this.reservedSlotToParticipant.clear();
                this.participantToReservedSlot.clear();
                this.matchHumanSeatAngles.clear();
                refreshSeatedPlayers();
            }
            boolean previewChanged = this.engine.selectPreviewCatalogIndex(player.getUUID(), catalogIdx);
            if (switched || previewChanged) {
                setChanged();
                broadcastStateToViewers();
            } else {
                syncToPlayer(player);
            }
        } else {
            if (this.engine.selectPreviewCatalogIndex(player.getUUID(), catalogIdx)) {
                setChanged();
                broadcastStateToViewers();
            } else {
                syncToPlayer(player);
            }
        }
    }

    public void handleSendEmote(ServerPlayer player, int emoteId) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        if (emoteId >= 0 && emoteId < EMOTE_COUNT) {
            broadcastEmote(player.getUUID(), emoteId);
        }
    }

    public void handleSetMusic(ServerPlayer player, TableSetMusicPayload payload) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        String normalized = YoutubeUrlValidator.normalizeOrNull(payload.youtubeUrl());
        if (normalized == null) {
            return;
        }
        if (level instanceof ServerLevel sl) {
            if (!ActiveRadioManager.tryAcquire(sl.getServer(), globalPos())) {
                PacketDistributor.sendToPlayer(player, new RadioLimitRejectedPayload(worldPosition));
                return;
            }
        }
        musicState.applySetMusic(normalized, player.getGameProfile().getName());
        emptyTableMusicTicks = 0;
        broadcastMusicSync();
    }

    public void handleMusicControl(ServerPlayer player, TableMusicControlPayload payload) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        TableMusicControlPayload.ControlAction action = payload.action();
        boolean willPlay = action == TableMusicControlPayload.ControlAction.RESUME
                || (action == TableMusicControlPayload.ControlAction.TOGGLE_PAUSE && !musicState.isPlaying());
        if (willPlay && level instanceof ServerLevel sl) {
            if (!ActiveRadioManager.tryAcquire(sl.getServer(), globalPos())) {
                PacketDistributor.sendToPlayer(player, new RadioLimitRejectedPayload(worldPosition));
                return;
            }
        }
        musicState.applyControl(action, payload.valueMs());
        if (!musicState.isPlaying()) {
            releaseRadioSlot();
        }
        emptyTableMusicTicks = 0;
        broadcastMusicSync();
    }

    public void pauseCustomMusic() {
        releaseRadioSlot();
        emptyTableMusicTicks = 0;
        if (musicState.pause()) {
            broadcastMusicSync();
        }
    }

    public void stopMusicOnBreak() {
        releaseRadioSlot();
        emptyTableMusicTicks = 0;
        if (musicState.pause()) {
            broadcastMusicSync();
        }
    }

    @Override
    public void setRemoved() {
        releaseRadioSlot();
        super.setRemoved();
    }

    public void onViewerClosed(ServerPlayer player) {
        // Music continues playing independently of screen open/close state.
    }

    public void syncToPlayer(ServerPlayer player) {
        TableGameSnapshot snapshot = engine.buildSnapshotFor(player.getUUID());
        PacketDistributor.sendToPlayer(player, new TableStateSyncPayload(worldPosition, gameId, snapshot));
    }

    public void sendMusicSyncToPlayer(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, musicState.toSyncPayload(worldPosition));
        syncedMusicStampByPlayer.put(player.getUUID(), musicState.getSyncStamp());
    }

    public void broadcastMusicSync() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        TableMusicSyncPayload musicPayload = musicState.toSyncPayload(worldPosition);
        long stamp = musicState.getSyncStamp();
        for (ServerPlayer sp : serverLevel.players()) {
            double distSq = sp.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
            if (distSq <= 576.0
                    || (sp.containerMenu instanceof TableMenu menu && menu.getTablePos().equals(worldPosition))) {
                PacketDistributor.sendToPlayer(sp, musicPayload);
                syncedMusicStampByPlayer.put(sp.getUUID(), stamp);
            }
        }
    }

    public void broadcastEmote(UUID senderUuid, int emoteId) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        TableEmotePayload emotePayload = new TableEmotePayload(worldPosition, senderUuid, emoteId);
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof TableMenu menu && menu.getTablePos().equals(worldPosition)) {
                PacketDistributor.sendToPlayer(sp, emotePayload);
            }
        }
    }

    public void broadcastGameEvent(TableGameEvent event) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        TableEventPayload payload = new TableEventPayload(worldPosition, gameId, event);
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof TableMenu menu && menu.getTablePos().equals(worldPosition)) {
                PacketDistributor.sendToPlayer(sp, payload);
            }
        }
    }

    public void broadcastStateToViewers() {
        syncBotGhostedChairs();
        syncWorldVisuals();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof TableMenu menu && menu.getTablePos().equals(worldPosition)) {
                syncToPlayer(sp);
            }
        }
    }

    @SuppressWarnings("unchecked")
    public void syncBotGhostedChairs() {
        if (level == null || level.isClientSide) {
            return;
        }
        Set<Integer> ghostSlotIndices = new HashSet<>();
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, worldPosition);
        if (engine.isInMatch()) {
            List<Float> botAngles = definition.getActiveBotSeatAngles(engine, effectiveHumanSeatAngles());
            for (Float ang : botAngles) {
                if (ang != null && Float.isFinite(ang)) {
                    ghostSlotIndices.add(TableChairSlots.findClosestSlotToAngle(tableSlots, ang).index());
                }
            }
        }
        for (TableChairSlots.Slot slot : tableSlots) {
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slot);
            BlockState cs = level.getBlockState(chairPos);
            if (cs.getBlock() instanceof ChairBlock) {
                boolean shouldGhost = ghostSlotIndices.contains(slot.index());
                if (cs.getValue(ChairBlock.GHOST_OCCUPIED) != shouldGhost) {
                    level.setBlock(chairPos, cs.setValue(ChairBlock.GHOST_OCCUPIED, shouldGhost), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    public void clearBotGhostedChairs() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (TableChairSlots.Slot slot : TableChairSlots.getSlotsForTable(level, worldPosition)) {
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slot);
            BlockState cs = level.getBlockState(chairPos);
            if (cs.getBlock() instanceof ChairBlock && cs.getValue(ChairBlock.GHOST_OCCUPIED)) {
                level.setBlock(chairPos, cs.setValue(ChairBlock.GHOST_OCCUPIED, false), Block.UPDATE_CLIENTS);
            }
        }
    }

    private void flushEventsAndDirty() {
        List<TableGameEvent> events = engine.drainPendingEvents();
        if (!events.isEmpty()) {
            for (TableGameEvent ev : events) {
                broadcastGameEvent(ev);
            }
            setChanged();
        }
        if (engine.consumePersistenceDirty()) {
            setChanged();
        }
    }

    private boolean isPlayerInInteractRange(ServerPlayer player) {
        return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 81.0;
    }

    private void syncWorldVisuals() {
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @SuppressWarnings("unchecked")
    private CompoundTag writeWorldViewTag() {
        return definition.writeWorldState(engine, effectiveHumanSeatAngles());
    }

    @SuppressWarnings("unchecked")
    private TableWorldState readWorldViewTag(CompoundTag view) {
        return definition.readWorldState(view);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putString("GameId", gameId.toString());
        tag.put("WorldView", writeWorldViewTag());
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @SuppressWarnings("unchecked")
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("GameId", gameId.toString());
        CompoundTag gameData = new CompoundTag();
        definition.saveNbt(engine, gameData);
        tag.put("GameData", gameData);
        if (!reservedSlotToParticipant.isEmpty()) {
            ListTag reservedTag = new ListTag();
            for (Map.Entry<Integer, UUID> entry : reservedSlotToParticipant.entrySet()) {
                CompoundTag st = new CompoundTag();
                st.putInt("Slot", entry.getKey());
                st.putUUID("Id", entry.getValue());
                reservedTag.add(st);
            }
            tag.put("ReservedSeats", reservedTag);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ResourceLocation loadedId = TableGameRegistry.DEFAULT_GAME_ID;
        if (tag.contains("GameId", Tag.TAG_STRING)) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("GameId"));
            if (parsed != null && TableGameRegistry.get(parsed) != null) {
                loadedId = parsed;
            }
        }
        if (!loadedId.equals(this.gameId)) {
            this.gameId = loadedId;
            this.definition = TableGameRegistry.getOrThrow(loadedId);
            this.engine = this.definition.createEngine();
            this.clientRenderState = this.definition.emptyWorldState();
        }

        if (tag.contains("GameData", Tag.TAG_COMPOUND)) {
            definition.loadNbt(engine, tag.getCompound("GameData"));
        } else {
            // Backwards compatibility for pre-refactor saved Durak tables storing keys at NBT root
            definition.loadNbt(engine, tag);
        }

        reservedSlotToParticipant.clear();
        participantToReservedSlot.clear();
        if (tag.contains("ReservedSeats", Tag.TAG_LIST)) {
            ListTag reservedTag = tag.getList("ReservedSeats", Tag.TAG_COMPOUND);
            for (int i = 0; i < reservedTag.size(); i++) {
                CompoundTag st = reservedTag.getCompound(i);
                int slotIdx = st.getInt("Slot");
                if (st.hasUUID("Id") && slotIdx >= 0 && slotIdx < TableChairSlots.SLOTS.size()) {
                    UUID pid = st.getUUID("Id");
                    reservedSlotToParticipant.put(slotIdx, pid);
                    participantToReservedSlot.put(pid, slotIdx);
                }
            }
        }

        if (tag.contains("WorldView", Tag.TAG_COMPOUND)) {
            this.clientRenderState = readWorldViewTag(tag.getCompound("WorldView"));
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(definition.displayNameKey());
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new TableMenu(containerId, playerInventory, worldPosition, gameId);
    }
}
