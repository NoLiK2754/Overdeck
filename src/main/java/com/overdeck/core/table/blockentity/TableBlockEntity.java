package com.overdeck.core.table.blockentity;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableBettingSession;
import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.game.TableAutoContinueController;
import com.overdeck.core.game.TableGameEngine;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.game.TableWorldState;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.lobby.SmartSeatPlanner;
import com.overdeck.core.lobby.TableSeatRegistry;
import com.overdeck.core.lobby.TableHandHoverTracker;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.overdeck.core.network.payload.RadioLimitRejectedPayload;
import com.overdeck.core.network.payload.TableActionPayload;
import com.overdeck.core.network.payload.TableBettingActionC2SPayload;
import com.overdeck.core.network.payload.TableBettingSyncS2CPayload;
import com.overdeck.core.network.payload.TableDeckShuffleS2CPayload;
import com.overdeck.core.network.payload.TableEmotePayload;
import com.overdeck.core.network.payload.TableEventPayload;
import com.overdeck.core.network.payload.TableHandHoverS2CPayload;
import com.overdeck.core.network.payload.TableHandShuffleS2CPayload;
import com.overdeck.core.network.payload.TableMusicControlPayload;
import com.overdeck.core.network.payload.TableMusicSyncPayload;
import com.overdeck.core.network.payload.TableSetMusicPayload;
import com.overdeck.core.network.payload.TableStateSyncPayload;
import com.overdeck.core.network.payload.TableTeamActionC2SPayload;
import com.overdeck.core.network.payload.TableTeamSyncS2CPayload;
import com.overdeck.core.team.TableTeamSession;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamRuleProfile;
import com.overdeck.core.radio.ActiveRadioManager;
import com.overdeck.core.radio.RadioSource;
import com.overdeck.core.registry.ModBlockEntities;
import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.core.table.TableGameRegistry;
import com.overdeck.core.table.TableMusicState;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.entity.SeatEntity;
import com.overdeck.core.table.menu.TableMenu;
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
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
    private final TableBettingSession bettingSession = new TableBettingSession();
    private final TableTeamSession teamSession = new TableTeamSession();
    private final TableHandHoverTracker hoverTracker = new TableHandHoverTracker();
    private final TableAutoContinueController autoContinue = new TableAutoContinueController();
    private static final long HOVER_SERVER_RATE_LIMIT_MS = 45L;
    private static final int REQUEST_SYNC_DEDUP_TICKS = 10;

    private final Map<UUID, Long> syncedMusicStampByPlayer = new HashMap<>();
    private final Map<UUID, TableBettingSnapshot> lastSentBettingByPlayer = new HashMap<>();
    private final Map<UUID, TableTeamSnapshot> lastSentTeamByPlayer = new HashMap<>();
    private final Map<UUID, Integer> lastFullSyncTickByPlayer = new HashMap<>();
    private final Map<UUID, Long> lastHoverTimeMsByPlayer = new HashMap<>();
    private final Map<UUID, Float> humanSeatAngles = new HashMap<>();
    private final Map<UUID, Float> matchHumanSeatAngles = new HashMap<>();
    private final Map<Integer, UUID> reservedSlotToParticipant = new HashMap<>();
    private final Map<UUID, Integer> participantToReservedSlot = new HashMap<>();
    private final TableSeatRegistry seatRegistry = new TableSeatRegistry();
    private final List<SeatPlayerInfo> physicallySeated = new ArrayList<>();
    private int tickCounter = 0;
    private int botActionCooldown = 0;
    private int emptyTableMusicTicks = 0;
    private boolean needsPostLoadCleanup = false;
    private boolean dirtyAfterPostLoadCleanup = false;

    // Client-side public visual snapshot for 3D BlockEntityRenderer
    private TableWorldState clientRenderState;
    private TableBettingSnapshot clientBettingSnapshot = TableBettingSnapshot.EMPTY;
    private TableTeamSnapshot clientTeamSnapshot = TableTeamSnapshot.EMPTY;

    public TableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CARD_TABLE.get(), pos, state);
        this.gameId = TableGameRegistry.DEFAULT_GAME_ID;
        this.definition = TableGameRegistry.getOrThrow(this.gameId);
        this.engine = this.definition.createEngine();
        this.clientRenderState = this.definition.emptyWorldState();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            this.needsPostLoadCleanup = true;
        }
    }

    /**
     * Runs once after a server-side chunk/world load so unfinished matches, reserved seats,
     * bots, orphaned {@link SeatEntity} instances, and legacy {@code ghost_occupied} chair states
     * are never carried over across world restarts.
     */
    public void ensurePostLoadCleanup() {
        if (!needsPostLoadCleanup || level == null || level.isClientSide) {
            return;
        }
        needsPostLoadCleanup = false;
        boolean shouldSave = dirtyAfterPostLoadCleanup;
        dirtyAfterPostLoadCleanup = false;
        resetTransientStateForCurrentGame();
        discardStaleSeatsAroundTable();
        clearBotGhostedChairs();
        if (shouldSave) {
            setChanged();
        }
        broadcastStateToViewers();
    }

    private void resetTransientStateForCurrentGame() {
        this.autoContinue.cancel(this.engine);
        this.bettingSession.cancelMatchAndRefund();
        this.bettingSession.resetAllBanks(List.of());
        this.engine = this.definition.createEngine();
        this.clientRenderState = this.definition.emptyWorldState();
        this.clientBettingSnapshot = TableBettingSnapshot.EMPTY;
        this.teamSession.clearAssignments();
        this.clientTeamSnapshot = TableTeamSnapshot.EMPTY;
        this.humanSeatAngles.clear();
        this.matchHumanSeatAngles.clear();
        this.reservedSlotToParticipant.clear();
        this.participantToReservedSlot.clear();
        this.seatRegistry.clearAll();
        this.physicallySeated.clear();
        this.hoverTracker.clearAll();
        this.syncedMusicStampByPlayer.clear();
        this.lastSentBettingByPlayer.clear();
        this.lastSentTeamByPlayer.clear();
        this.lastFullSyncTickByPlayer.clear();
        this.lastHoverTimeMsByPlayer.clear();
        this.botActionCooldown = 0;
        this.emptyTableMusicTicks = 0;
    }

    private void discardStaleSeatsAroundTable() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (TableChairSlots.Slot slot : tableSlots()) {
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slot);
            if (!level.isLoaded(chairPos)) {
                continue;
            }
            for (SeatEntity seat : ChairBlock.getSeatsAt(level, chairPos)) {
                if (seat.isVehicle()) {
                    seat.ejectPassengers();
                }
                seat.discard();
            }
        }
        AABB box = new AABB(worldPosition).inflate(SEAT_RADIUS, 1.5, SEAT_RADIUS);
        for (SeatEntity seat : level.getEntitiesOfClass(SeatEntity.class, box, s -> s.isBoundToTable(worldPosition))) {
            if (seat.isVehicle()) {
                seat.ejectPassengers();
            }
            seat.discard();
        }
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

    public TableBettingSession getBettingSession() {
        return bettingSession;
    }

    public TableBettingSnapshot getClientBettingSnapshot() {
        return clientBettingSnapshot;
    }

    public void setClientBettingSnapshot(TableBettingSnapshot snapshot) {
        this.clientBettingSnapshot = snapshot == null ? TableBettingSnapshot.EMPTY : snapshot;
    }

    public TableTeamSnapshot getClientTeamSnapshot() {
        return clientTeamSnapshot;
    }

    public void setClientTeamSnapshot(TableTeamSnapshot snapshot) {
        this.clientTeamSnapshot = snapshot == null ? TableTeamSnapshot.EMPTY : snapshot;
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

    /**
     * Legacy NORTH-only check. Do NOT use for seating decisions: on EAST/WEST tables the slot
     * offsets are rotated and this returns {@code false} for real chairs of the table.
     */
    @Deprecated
    public static boolean isChairInRange(BlockPos tablePos, BlockPos chairPos) {
        return TableChairSlots.isValidSlotForTable(tablePos, chairPos);
    }

    /** Facing-aware check whether {@code chairPos} is one of this table's 6 seat slots. */
    public static boolean isChairInRange(Level level, BlockPos tablePos, BlockPos chairPos) {
        return TableChairSlots.isValidSlotForTable(level, tablePos, chairPos);
    }

    // ---- Unified seats[0..5] registry (single source of truth) ----

    public TableSeatRegistry getSeatRegistry() {
        return seatRegistry;
    }

    public boolean isMatchActiveForSeats() {
        return engine.isInMatch() && !engine.isFinished();
    }

    @SuppressWarnings("unchecked")
    public boolean isBotOccupyingSlotInMatch(int seatIndex) {
        if (!isMatchActiveForSeats() || seatIndex < 0) {
            return false;
        }
        UUID reserved = reservedSlotToParticipant.get(seatIndex);
        if (reserved != null) {
            return BotIdentityRegistry.isBotUuid(reserved);
        }
        Map<UUID, Integer> participantSlots = definition.getParticipantSlots(engine);
        for (Map.Entry<UUID, Integer> entry : participantSlots.entrySet()) {
            if (Integer.valueOf(seatIndex).equals(entry.getValue())
                    && BotIdentityRegistry.isBotUuid(entry.getKey())) {
                return true;
            }
        }
        return false;
    }

    public boolean tryTakeOverBotSeat(ServerPlayer player, int seatIndex) {
        if (level == null || level.isClientSide || player == null || !player.isAlive() || player.hasDisconnected()) {
            return false;
        }
        ensurePostLoadCleanup();
        if (!isPlayerInInteractRange(player) || !isMatchActiveForSeats()) {
            return false;
        }
        reconcileSeatedPlayers();
        UUID playerUuid = player.getUUID();
        if (engine.getSeatIndexForPlayer(playerUuid) >= 0 || seatRegistry.isPlayerSeatedOrReserved(playerUuid)) {
            return false;
        }
        List<TableChairSlots.Slot> slots = tableSlots();
        if (seatIndex < 0 || seatIndex >= slots.size() || !isBotOccupyingSlotInMatch(seatIndex)) {
            return false;
        }
        BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slots.get(seatIndex));
        BlockState chairState = level.getBlockState(chairPos);
        if (!(chairState.getBlock() instanceof ChairBlock) || ChairBlock.isChairOccupied(level, chairPos)) {
            return false;
        }
        String playerName = player.getGameProfile().getName();
        if (!engine.replaceBotWithPlayer(seatIndex, playerUuid, playerName)) {
            return false;
        }

        UUID oldBotId = reservedSlotToParticipant.put(seatIndex, playerUuid);
        if (oldBotId != null) {
            participantToReservedSlot.remove(oldBotId);
            bettingSession.transferParticipant(oldBotId, playerUuid);
            teamSession.transferParticipant(oldBotId, playerUuid);
        }
        participantToReservedSlot.put(playerUuid, seatIndex);
        seatRegistry.replaceBotWithPlayer(seatIndex, playerUuid, playerName);

        for (SeatEntity stale : ChairBlock.getSeatsAt(level, chairPos)) {
            if (!stale.isVehicle()) {
                stale.discard();
            }
        }
        if (player.isPassenger()) {
            player.stopRiding();
        }
        double dx = (worldPosition.getX() + 0.5) - (chairPos.getX() + 0.5);
        double dz = (worldPosition.getZ() + 0.5) - (chairPos.getZ() + 0.5);
        float yRot = (dx * dx + dz * dz > 1e-4)
                ? (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0)
                : chairState.getValue(ChairBlock.FACING).toYRot();
        SeatEntity seat = SeatEntity.create(level, chairPos, yRot, worldPosition, seatIndex);
        level.addFreshEntity(seat);
        if (!player.startRiding(seat, true)) {
            seat.discard();
        }
        if (chairState.getValue(ChairBlock.GHOST_OCCUPIED)) {
            level.setBlock(chairPos, chairState.setValue(ChairBlock.GHOST_OCCUPIED, false), Block.UPDATE_ALL);
        }

        refreshSeatedPlayers();
        syncMatchHumanSeatAngles();
        broadcastStateToViewers();
        return true;
    }

    public void handleTakeBotSeat(ServerPlayer player, int seatIndex) {
        if (level == null || level.isClientSide) {
            return;
        }
        if (!tryTakeOverBotSeat(player, seatIndex)) {
            syncToPlayer(player);
        }
    }

    public boolean tryReturnToOwnSeat(ServerPlayer player) {
        if (level == null || level.isClientSide || player == null || !player.isAlive() || player.hasDisconnected()) {
            return false;
        }
        ensurePostLoadCleanup();
        if (!isPlayerInInteractRange(player) || !isMatchActiveForSeats()) {
            return false;
        }
        reconcileSeatedPlayers();
        UUID playerUuid = player.getUUID();
        Integer reservedSlot = participantToReservedSlot.get(playerUuid);
        int seatIndex = reservedSlot != null ? reservedSlot : engine.getSeatIndexForPlayer(playerUuid);
        List<TableChairSlots.Slot> slots = tableSlots();
        if (seatIndex < 0 || seatIndex >= slots.size()) {
            return false;
        }
        BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slots.get(seatIndex));
        if (!level.isLoaded(chairPos)) {
            return false;
        }
        BlockState chairState = level.getBlockState(chairPos);
        if (!(chairState.getBlock() instanceof ChairBlock)) {
            return false;
        }
        if (player.getVehicle() instanceof SeatEntity currentSeat && chairPos.equals(currentSeat.getChairPos())) {
            refreshSeatedPlayers();
            broadcastStateToViewers();
            return true;
        }
        if (ChairBlock.isChairOccupied(level, chairPos)) {
            return false;
        }
        for (SeatEntity stale : ChairBlock.getSeatsAt(level, chairPos)) {
            if (!stale.isVehicle()) {
                stale.discard();
            }
        }
        if (player.isPassenger()) {
            player.stopRiding();
        }
        double dx = (worldPosition.getX() + 0.5) - (chairPos.getX() + 0.5);
        double dz = (worldPosition.getZ() + 0.5) - (chairPos.getZ() + 0.5);
        float yRot = (dx * dx + dz * dz > 1e-4)
                ? (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0)
                : chairState.getValue(ChairBlock.FACING).toYRot();
        SeatEntity seat = SeatEntity.create(level, chairPos, yRot, worldPosition, seatIndex);
        level.addFreshEntity(seat);
        if (!player.startRiding(seat, true)) {
            seat.discard();
            return false;
        }
        if (chairState.getValue(ChairBlock.GHOST_OCCUPIED)) {
            level.setBlock(chairPos, chairState.setValue(ChairBlock.GHOST_OCCUPIED, false), Block.UPDATE_ALL);
        }
        refreshSeatedPlayers();
        syncMatchHumanSeatAngles();
        broadcastStateToViewers();
        return true;
    }

    public void handleReturnToSeat(ServerPlayer player) {
        if (level == null || level.isClientSide) {
            return;
        }
        if (!tryReturnToOwnSeat(player)) {
            syncToPlayer(player);
        }
    }

    private List<TableChairSlots.Slot> tableSlots() {
        return TableChairSlots.getSlotsForTable(level, worldPosition);
    }

    /**
     * Scans the 6 physical chairs of this table (for its actual facing) and makes sure every real
     * player currently riding a {@link SeatEntity} here is recorded in exactly its seat index.
     */
    public void reconcileSeatedPlayers() {
        if (level == null || level.isClientSide) {
            return;
        }
        ensurePostLoadCleanup();
        physicallySeated.clear();
        humanSeatAngles.clear();
        Map<Integer, SeatPlayerInfo> bySlot = new HashMap<>();
        for (TableChairSlots.Slot slot : tableSlots()) {
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slot);
            if (!level.isLoaded(chairPos)) {
                continue;
            }
            if (!(level.getBlockState(chairPos).getBlock() instanceof ChairBlock)) {
                continue;
            }
            for (SeatEntity seat : ChairBlock.getSeatsAt(level, chairPos)) {
                if (seat.getFirstPassenger() instanceof ServerPlayer sp && sp.isAlive() && !sp.hasDisconnected()) {
                    SeatPlayerInfo info = new SeatPlayerInfo(sp.getUUID(), sp.getGameProfile().getName(), slot.index());
                    bySlot.put(slot.index(), info);
                    physicallySeated.add(info);
                    humanSeatAngles.put(sp.getUUID(), slot.angleRad());
                    break;
                }
            }
        }
        seatRegistry.reconcileSeatedPlayers(bySlot, isMatchActiveForSeats());
    }

    public TableSeatRegistry.RightClickDecision decideTableRightClick(UUID playerUuid, boolean physicallySeatedHere) {
        return seatRegistry.decideTableRightClick(playerUuid, physicallySeatedHere, isMatchActiveForSeats());
    }

    public boolean isPlayerSeatedOrReserved(UUID playerUuid) {
        return seatRegistry.isPlayerSeatedOrReserved(playerUuid);
    }

    /**
     * Strict server-side participant check: returns {@code true} ONLY when ALL hold simultaneously:
     * 1) a physical {@link ChairBlock} exists at one of this table's valid slots (1..6, facing-aware);
     * 2) the player is physically riding a {@link SeatEntity} bound to this {@code tablePos} and that chair;
     * 3) {@code player.getUUID()} is registered in {@code seats[slotIndex]} of this table.
     */
    public boolean isValidSeatedPlayer(@Nullable Player player) {
        if (level == null || player == null || !player.isAlive()) {
            return false;
        }
        if (!(player.getVehicle() instanceof SeatEntity seat)) {
            return false;
        }
        BlockPos chairPos = seat.getChairPos();
        if (chairPos == null) {
            return false;
        }
        TableChairSlots.Slot slot = TableChairSlots.findSlotForTable(level, worldPosition, chairPos);
        if (slot == null) {
            return false;
        }
        boolean boundToTable = seat.isBoundToTable(worldPosition) || seat.getTablePos() == null;
        if (!boundToTable) {
            return false;
        }
        BlockPos expectedChairPos = TableChairSlots.slotPos(worldPosition, slot);
        boolean hasPhysicalChair = expectedChairPos.equals(chairPos)
                && level.getBlockState(expectedChairPos).getBlock() instanceof ChairBlock;
        if (!hasPhysicalChair) {
            return false;
        }
        if (level.isClientSide) {
            return true;
        }
        return seatRegistry.isValidSeatedPlayer(player.getUUID(), true, true, slot.index());
    }

    /** Client-side equivalent for UI gating: verifies physical chair + bound {@link SeatEntity} at this table. */
    public static boolean isClientValidSeatedPlayer(@Nullable Level level, @Nullable BlockPos tablePos, @Nullable Player player) {
        if (level == null || tablePos == null || player == null) {
            return false;
        }
        if (!(player.getVehicle() instanceof SeatEntity seat)) {
            return false;
        }
        BlockPos chairPos = seat.getChairPos();
        if (chairPos == null) {
            return false;
        }
        if (seat.getTablePos() != null && !seat.isBoundToTable(tablePos)) {
            return false;
        }
        TableChairSlots.Slot slot = TableChairSlots.findSlotForTable(level, tablePos, chairPos);
        if (slot == null) {
            return false;
        }
        BlockPos expectedChairPos = TableChairSlots.slotPos(tablePos, slot);
        return expectedChairPos.equals(chairPos)
                && level.getBlockState(expectedChairPos).getBlock() instanceof ChairBlock;
    }

    /** Chair of the player's seat in {@code seats[0..5]} (falls back to the locked match reservation). */
    @Nullable
    public BlockPos getRegistryChairPos(UUID playerUuid) {
        int idx = seatRegistry.findPlayerSeatIndex(playerUuid);
        List<TableChairSlots.Slot> slots = tableSlots();
        if (idx >= 0 && idx < slots.size()) {
            return TableChairSlots.slotPos(worldPosition, slots.get(idx));
        }
        return getReservedChairPos(playerUuid);
    }

    /** {@code true} if the slot holds a bot or another (seated or reserved) player. */
    public boolean isSlotOccupiedByOther(int seatIndex, UUID playerUuid) {
        if (seatRegistry.isSlotOccupiedByOther(seatIndex, playerUuid)) {
            return true;
        }
        if (hasLockedSeatAssignments()) {
            UUID owner = reservedSlotToParticipant.get(seatIndex);
            return owner != null && !owner.equals(playerUuid);
        }
        return false;
    }

    /**
     * Self-healing occupancy check used when a player right-clicks a physical chair.
     * In lobby, only another physically seated human blocks sitting (lobby bots relocate);
     * in an active match, stale non-participant entries are pruned before checking ownership.
     */
    public boolean isSlotBlockedForSitting(int seatIndex, UUID playerUuid) {
        ensurePostLoadCleanup();
        reconcileSeatedPlayers();
        return isSlotBlockedForSittingAfterReconcile(seatIndex, playerUuid);
    }

    public boolean isSlotBlockedForSittingAfterReconcile(int seatIndex, UUID playerUuid) {
        if (!isMatchActiveForSeats()) {
            reservedSlotToParticipant.clear();
            participantToReservedSlot.clear();
            syncLobbyBotsWithEngine(new ArrayList<>(physicallySeated));
            return seatRegistry.isSlotBlockedForLobbySitting(seatIndex, playerUuid);
        }
        pruneStaleMatchOccupants();
        return isSlotOccupiedByOther(seatIndex, playerUuid);
    }

    @SuppressWarnings("unchecked")
    private void pruneStaleMatchOccupants() {
        Set<UUID> activeParticipants = new HashSet<>(definition.getParticipantOrder(engine));
        boolean changed = seatRegistry.pruneInvalidMatchOccupants(activeParticipants);
        var it = reservedSlotToParticipant.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, UUID> entry = it.next();
            if (!activeParticipants.contains(entry.getValue())) {
                participantToReservedSlot.remove(entry.getValue());
                it.remove();
            }
        }
    }

    public boolean isChairPhysicallyEmpty(int seatIndex) {
        if (level == null) {
            return true;
        }
        List<TableChairSlots.Slot> slots = tableSlots();
        if (seatIndex < 0 || seatIndex >= slots.size()) {
            return false;
        }
        return !ChairBlock.isChairOccupied(level, TableChairSlots.slotPos(worldPosition, slots.get(seatIndex)));
    }

    /** Called together with {@code player.startRiding(seat)}: records the player in {@code seats[seatIndex]}. */
    public void registerSeatedPlayer(int seatIndex, Player player) {
        if (level == null || level.isClientSide) {
            return;
        }
        boolean matchActive = isMatchActiveForSeats();
        if (matchActive) {
            UUID playerUuid = player.getUUID();
            Integer oldReserved = participantToReservedSlot.get(playerUuid);
            int oldRegSlot = seatRegistry.findPlayerSeatIndex(playerUuid);
            int existingSlot = oldReserved != null ? oldReserved : oldRegSlot;
            if (existingSlot >= 0 && existingSlot != seatIndex) {
                relocateReservedPlayer(playerUuid, existingSlot, seatIndex, player.getGameProfile().getName());
                return;
            }
        } else if (seatRegistry.hasBot(seatIndex)) {
            // Physical seating always wins over a lobby bot: move the bot (reconcile relocates it).
            reconcileSeatedPlayers();
        }
        seatRegistry.seatPlayer(seatIndex, player.getUUID(), player.getGameProfile().getName(), matchActive);
    }

    private void relocateReservedPlayer(UUID playerUuid, int oldSlot, int newSlot, String playerName) {
        if (oldSlot == newSlot || newSlot < 0) {
            return;
        }
        List<TableChairSlots.Slot> slots = tableSlots();
        if (newSlot >= slots.size()) {
            return;
        }
        if (seatRegistry.isSlotOccupiedByOther(newSlot, playerUuid)) {
            return;
        }
        UUID existingOwner = reservedSlotToParticipant.get(newSlot);
        if (existingOwner != null && !existingOwner.equals(playerUuid)) {
            return;
        }
        if (playerUuid.equals(reservedSlotToParticipant.get(oldSlot))) {
            reservedSlotToParticipant.remove(oldSlot);
        }
        reservedSlotToParticipant.put(newSlot, playerUuid);
        participantToReservedSlot.put(playerUuid, newSlot);
        if (!seatRegistry.relocatePlayer(playerUuid, newSlot)) {
            seatRegistry.seatPlayer(newSlot, playerUuid, playerName, true);
        }
        engine.relocatePlayerSeat(playerUuid, newSlot);
        if (hoverTracker.clearSeat(oldSlot)) {
            broadcastToNearbyPlayers(new TableHandHoverS2CPayload(worldPosition, oldSlot, -1));
        }
        float newAngle = slots.get(newSlot).angleRad();
        humanSeatAngles.put(playerUuid, newAngle);
        matchHumanSeatAngles.put(playerUuid, newAngle);
    }

    /** Keeps lobby bots in {@code seats[0..5]} and the engine bot count in lock-step. */
    private boolean syncLobbyBotsWithEngine(List<SeatPlayerInfo> humans) {
        if (isMatchActiveForSeats()) {
            return false;
        }
        boolean changed = false;
        List<SeatPlayerInfo> engineLobby = engine.getLobbyParticipants();
        if (engineLobby != null && !engineLobby.isEmpty()) {
            seatRegistry.syncBotsFromParticipants(engineLobby, this::isChairPhysicallyEmpty);
        } else {
            seatRegistry.syncBotsFromCount(engine.getLobbyBotCount(), this::isChairPhysicallyEmpty);
        }
        if (seatRegistry.getBotCount() != engine.getLobbyBotCount()) {
            engine.setLobbyBotCount(seatRegistry.getBotCount());
            engine.syncSeatedPlayers(humans);
            changed = true;
        }
        return changed;
    }

    private boolean hasNearbyPlayer(ServerLevel serverLevel, double rangeSq) {
        double cx = worldPosition.getX() + 0.5;
        double cy = worldPosition.getY() + 0.5;
        double cz = worldPosition.getZ() + 0.5;
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.distanceToSqr(cx, cy, cz) <= rangeSq) {
                return true;
            }
        }
        return false;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TableBlockEntity be) {
        be.ensurePostLoadCleanup();
        be.tickCounter++;
        if (be.tickCounter % 10 == 0) {
            boolean tableIdle = !be.engine.isInMatch()
                    && be.humanSeatAngles.isEmpty()
                    && be.seatRegistry.getBotCount() == 0;
            boolean shouldPoll = !tableIdle
                    || (level instanceof ServerLevel sl && be.hasNearbyPlayer(sl, 100.0));
            if (shouldPoll && be.refreshSeatedPlayers()) {
                be.broadcastStateToViewers();
            }
        }
        if (be.tickCounter % 20 == 0 && level instanceof ServerLevel serverLevel) {
            if (!be.musicState.isIdleEmpty() || !be.syncedMusicStampByPlayer.isEmpty()) {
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
                if (!be.syncedMusicStampByPlayer.isEmpty() && serverLevel.getServer() != null) {
                    var playerList = serverLevel.getServer().getPlayerList();
                    be.syncedMusicStampByPlayer.keySet().removeIf(uuid -> {
                        ServerPlayer p = playerList.getPlayer(uuid);
                        return p == null || p.level() != serverLevel;
                    });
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

        if (be.engine.isInMatch()) {
            if (be.engine.tickEngine()) {
                be.flushBettingUpdates();
                be.flushEventsAndDirty();
                be.flushVisualEvents();
                be.broadcastStateToViewers();
            } else {
                be.flushVisualEvents();
                if (be.engine.consumeViewerOnlySyncNeeded()) {
                    be.broadcastViewerSnapshotsOnly();
                }
            }
        }

        if (be.engine.isInMatch() && be.engine.hasPendingBotMove()) {
            if (be.botActionCooldown > 0) {
                be.botActionCooldown--;
            } else if (be.engine.tickBotStep()) {
                be.syncMatchHumanSeatAngles();
                be.botActionCooldown = be.engine.getBotActionDelayTicks();
                be.flushBettingUpdates();
                be.flushEventsAndDirty();
                be.broadcastStateToViewers();
            }
        } else {
            be.botActionCooldown = be.engine.getBotActionDelayTicks();
        }

        TableAutoContinueController.TickOutcome acOutcome =
                be.autoContinue.tick(be.engine, !be.humanSeatAngles.isEmpty());
        if (acOutcome == TableAutoContinueController.TickOutcome.ALL_HUMANS_LEFT) {
            be.resetTableToInitialLobby();
            be.broadcastStateToViewers();
        } else if (acOutcome == TableAutoContinueController.TickOutcome.TRIGGERED) {
            if (be.bettingSession.isEnabled()
                    && !be.bettingSession.startAutoContinueMatch(be.bettingParticipants(), be.currentBettingProfile())) {
                be.engine.forceReturnToLobby();
                be.syncBettingParticipants();
            }
            be.syncMatchHumanSeatAngles();
            be.botActionCooldown = be.engine.getBotActionDelayTicks();
            be.flushBettingUpdates();
            be.flushEventsAndDirty();
            be.flushVisualTriggers();
            be.broadcastStateToViewers();
        } else if (acOutcome == TableAutoContinueController.TickOutcome.TICK_SYNC) {
            be.broadcastViewerSnapshotsOnly();
        } else if (acOutcome == TableAutoContinueController.TickOutcome.STARTED
                || acOutcome == TableAutoContinueController.TickOutcome.CANCELLED) {
            be.broadcastStateToViewers();
        }
        be.flushVisualTriggers();
    }

    public static void refreshNearbyTables(Level level, BlockPos origin) {
        if (level.isClientSide) {
            return;
        }
        BlockPos tablePos = TableChairSlots.findTablePosForChair(level, origin);
        if (tablePos != null && level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe) {
            tableBe.ensurePostLoadCleanup();
            tableBe.refreshSeatedPlayers();
            tableBe.broadcastStateToViewers();
        }
    }

    /** Called when a physical chair block is broken/removed near a table. */
    public static void onChairRemoved(Level level, BlockPos chairPos) {
        if (level.isClientSide) {
            return;
        }
        BlockPos tablePos = TableChairSlots.findTablePosForChair(level, chairPos);
        if (tablePos != null && level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe) {
            TableChairSlots.Slot slot = TableChairSlots.findSlotForTable(level, tablePos, chairPos);
            if (slot != null && !tableBe.isMatchActiveForSeats()) {
                boolean hadBot = tableBe.seatRegistry.hasBot(slot.index());
                if (tableBe.seatRegistry.onChairRemoved(slot.index(), false) && hadBot) {
                    tableBe.engine.setLobbyBotCount(tableBe.seatRegistry.getBotCount());
                }
            }
            tableBe.refreshSeatedPlayers();
            tableBe.broadcastStateToViewers();
        }
    }

    public static void notifyNearbyTables(Level level, BlockPos origin, @Nullable UUID playerUuid) {
        if (level.isClientSide) {
            return;
        }
        if (level.getServer() != null && !level.getServer().isRunning()) {
            return;
        }
        BlockPos tablePos = TableChairSlots.findTablePosForChair(level, origin);
        if (tablePos != null && level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe) {
            tableBe.ensurePostLoadCleanup();
            if (playerUuid != null) {
                tableBe.seatRegistry.onPlayerStandUp(playerUuid, tableBe.isMatchActiveForSeats());
                int seatIdx = tableBe.engine.getSeatIndexForPlayer(playerUuid);
                if (seatIdx >= 0 && tableBe.hoverTracker.clearSeat(seatIdx)) {
                    tableBe.broadcastToNearbyPlayers(new TableHandHoverS2CPayload(tableBe.worldPosition, seatIdx, -1));
                }
                tableBe.engine.notifyPlayerLeft(playerUuid);
            }
            tableBe.refreshSeatedPlayers();
            if (tableBe.engine.isFinished() && tableBe.humanSeatAngles.isEmpty()) {
                tableBe.autoContinue.cancel(tableBe.engine);
                tableBe.resetTableToInitialLobby();
            }
            tableBe.engine.consumePersistenceDirty();
            tableBe.broadcastStateToViewers();
        }
    }

    public boolean refreshSeatedPlayers() {
        if (level == null || level.isClientSide) {
            return false;
        }

        // seats[0..5] reconciled strictly 1..6 clockwise relative to the table's facing.
        reconcileSeatedPlayers();
        List<SeatPlayerInfo> clockwise = new ArrayList<>(physicallySeated);
        if (!humanSeatAngles.isEmpty()) {
            emptyTableMusicTicks = 0;
        }

        boolean changed = engine.syncSeatedPlayers(clockwise);
        syncTeamParticipants();
        if (syncLobbyBotsWithEngine(clockwise)) {
            changed = true;
        }
        syncBettingParticipants();
        syncMatchHumanSeatAngles();
        engine.consumePersistenceDirty();
        return changed;
    }

    private void syncMatchHumanSeatAngles() {
        if (!engine.isLobby()) {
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
            assignInitialMatchSeats(participants, tableSlots);
            return;
        }
        remapSubstitutedMatchSeats(participants);
    }

    @SuppressWarnings("unchecked")
    private void assignInitialMatchSeats(List<UUID> participants, List<TableChairSlots.Slot> tableSlots) {
        // Pass 0: honor authoritative chairSlotIndex assigned by the engine (humans & bots clockwise)
        Map<UUID, Integer> engineSlots = definition.getParticipantSlots(engine);
        for (UUID pid : participants) {
            Integer slotIdx = engineSlots.get(pid);
            if (slotIdx != null && slotIdx >= 0 && slotIdx < tableSlots.size()
                    && !reservedSlotToParticipant.containsKey(slotIdx)) {
                bindReservedSeat(slotIdx, pid);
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
                    bindReservedSeat(slotIdx, pid);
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
                    bindReservedSeat(slot.index(), pid);
                    break;
                }
            }
        }
    }

    private void bindReservedSeat(int slotIdx, UUID participantId) {
        reservedSlotToParticipant.put(slotIdx, participantId);
        participantToReservedSlot.put(participantId, slotIdx);
    }

    private void remapSubstitutedMatchSeats(List<UUID> participants) {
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
        if (orphanedSlots.isEmpty() || newParticipants.isEmpty()) {
            return;
        }
        int count = Math.min(orphanedSlots.size(), newParticipants.size());
        for (int i = 0; i < count; i++) {
            int slotIdx = orphanedSlots.get(i);
            UUID newId = newParticipants.get(i);
            UUID oldId = reservedSlotToParticipant.put(slotIdx, newId);
            if (oldId != null) {
                participantToReservedSlot.remove(oldId);
                bettingSession.transferParticipant(oldId, newId);
                teamSession.transferParticipant(oldId, newId);
            }
            participantToReservedSlot.put(newId, slotIdx);
            if (BotIdentityRegistry.isBotUuid(newId)) {
                seatRegistry.replacePlayerWithBot(slotIdx, newId, "");
            }
        }
    }

    public boolean hasLockedSeatAssignments() {
        return isMatchActiveForSeats() && !reservedSlotToParticipant.isEmpty();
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
            if (level.getBlockState(reserved).getBlock() instanceof ChairBlock) {
                return reserved;
            }
            // Reserved chair was broken during the match: allow relocating onto any free unreserved chair.
            if (!tableBe.isSlotReservedByOther(requestedChairPos, player.getUUID())) {
                TableChairSlots.Slot reqSlot = TableChairSlots.findSlotForTable(level, tablePos, requestedChairPos);
                if (reqSlot != null && !tableBe.isSlotOccupiedByOther(reqSlot.index(), player.getUUID())) {
                    return requestedChairPos;
                }
            }
            return null;
        }
        if (tableBe.isSlotReservedByOther(requestedChairPos, player.getUUID())) {
            return null;
        }
        return requestedChairPos;
    }

    private Map<UUID, Float> effectiveHumanSeatAngles() {
        if (engine.isLobby()) {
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

        if (payload.action().isSilentCursorUpdate()) {
            if (isValidSeatedPlayer(player)) {
                engine.handleAction(player.getUUID(), payload.action());
                flushVisualEvents();
            }
            return;
        }

        refreshSeatedPlayers();
        if (!isValidSeatedPlayer(player)) {
            return;
        }
        syncMatchHumanSeatAngles();
        int actorSeat = engine.getSeatIndexForPlayer(player.getUUID());
        if (actorSeat >= 0 && hoverTracker.clearSeat(actorSeat)) {
            broadcastToNearbyPlayers(new TableHandHoverS2CPayload(worldPosition, actorSeat, -1));
        }
        boolean wasLobby = engine.isLobby();
        boolean wasNotLobby = !wasLobby;
        if (wasLobby && engine.isStartMatchAction(payload.action())) {
            syncBettingParticipants();
            syncTeamParticipants();
            TeamRuleProfile teamProfile = engine.getTeamRuleProfile();
            if (teamProfile != null && teamProfile.enabled()) {
                List<UUID> participants = bettingParticipants();
                if (!teamSession.isBalanced(participants, teamProfile)) {
                    syncToPlayer(player);
                    return;
                }
                TableTeamSnapshot teamSnap = teamSession.buildSnapshot(participants, teamProfile);
                arrangeTeamSeatsForMatchStart(teamSnap, teamProfile);
                participants = bettingParticipants();
                engine.applyLobbyTeams(teamSession.buildSnapshot(participants, teamProfile));
            }
            if (bettingSession.isEnabled()
                    && !bettingSession.canStartMatch(bettingParticipants(), currentBettingProfile())) {
                syncToPlayer(player);
                return;
            }
        }
        boolean changed = engine.handleAction(player.getUUID(), payload.action());
        if (changed) {
            // +Bot / -Bot / phase / team-mode change: re-sync seats[0..5] and team assignments.
            List<SeatPlayerInfo> humans = new ArrayList<>(physicallySeated);
            syncLobbyBotsWithEngine(humans);
            syncTeamParticipants();
            syncBettingParticipants();
            if (wasLobby && !engine.isLobby() && bettingSession.isEnabled()) {
                bettingSession.startMatch(bettingParticipants(), currentBettingProfile());
            } else if (wasNotLobby && engine.isLobby() && bettingSession.isMatchActive()) {
                bettingSession.cancelMatchAndRefund();
            }
        }
        if (changed && wasNotLobby && engine.isLobby()) {
            autoContinue.cancel(engine);
            resetTableToInitialLobby();
            broadcastStateToViewers();
            return;
        }
        syncMatchHumanSeatAngles();
        flushBettingUpdates();
        TableAutoContinueController.TickOutcome acOutcome =
                autoContinue.onStateChanged(engine, !humanSeatAngles.isEmpty());
        if (acOutcome == TableAutoContinueController.TickOutcome.ALL_HUMANS_LEFT) {
            resetTableToInitialLobby();
            broadcastStateToViewers();
            return;
        }
        flushEventsAndDirty();
        flushVisualEvents();
        flushVisualTriggers();

        if (changed) {
            botActionCooldown = engine.getBotActionDelayTicks();
            broadcastStateToViewers();
        } else {
            syncToPlayer(player);
        }
    }

    public void handleBettingAction(ServerPlayer player, TableBettingActionC2SPayload.ActionType action) {
        if (level == null || level.isClientSide || action == null || !isPlayerInInteractRange(player)) {
            return;
        }
        refreshSeatedPlayers();
        if (!isValidSeatedPlayer(player) || !engine.isLobby()) {
            syncToPlayer(player);
            return;
        }
        syncBettingParticipants();
        List<UUID> participants = bettingParticipants();
        BettingRuleProfile profile = currentBettingProfile();
        TableBettingConfig cfg = bettingSession.getConfig();

        boolean changed = switch (action) {
            case TOGGLE_ENABLED -> bettingSession.updateConfig(cfg.withEnabled(!cfg.enabled()));
            case CYCLE_STARTING_BANK -> bettingSession.updateConfig(cfg.cycleStartingBank());
            case CYCLE_ANTE -> bettingSession.updateConfig(cfg.cycleAnte());
            case TOGGLE_CHEST_MISS_PENALTY ->
                    bettingSession.updateConfig(cfg.withChestMissPenaltyEnabled(!cfg.chestMissPenaltyEnabled()));
            case TOGGLE_READY -> bettingSession.toggleReady(player.getUUID(), profile);
            case RESET_ALL_BANKS -> bettingSession.resetAllBanks(participants);
            case REFILL_BANKRUPT -> bettingSession.refillBankrupt(participants, profile);
        };

        boolean configPersistedChanged = changed && (action == TableBettingActionC2SPayload.ActionType.TOGGLE_ENABLED
                || action == TableBettingActionC2SPayload.ActionType.CYCLE_STARTING_BANK
                || action == TableBettingActionC2SPayload.ActionType.CYCLE_ANTE
                || action == TableBettingActionC2SPayload.ActionType.TOGGLE_CHEST_MISS_PENALTY);

        if (changed) {
            if (configPersistedChanged) {
                setChanged();
            }
            broadcastStateToViewers();
        } else {
            syncToPlayer(player);
        }
    }

    @SuppressWarnings("unchecked")
    private List<UUID> bettingParticipants() {
        List<UUID> fromEngine = engine.getBettingParticipantUuids();
        if (fromEngine != null && !fromEngine.isEmpty()) {
            return fromEngine;
        }
        List<UUID> fromDef = definition.getParticipantOrder(engine);
        if (fromDef != null && !fromDef.isEmpty()) {
            return fromDef;
        }
        List<UUID> fallback = new ArrayList<>();
        for (TableSeatRegistry.SeatSlot slot : seatRegistry.getSlotsView()) {
            if (slot.hasPlayer() && slot.getPlayerUuid() != null) {
                fallback.add(slot.getPlayerUuid());
            } else if (slot.hasBot() && slot.getBot() != null) {
                fallback.add(slot.getBot().uuid());
            }
        }
        return fallback;
    }

    private BettingRuleProfile currentBettingProfile() {
        BettingRuleProfile profile = engine.getBettingProfile(bettingSession.getConfig());
        return profile != null ? profile : BettingRuleProfile.DEFAULT;
    }

    public void handleTeamAction(ServerPlayer player, TableTeamActionC2SPayload payload) {
        if (level == null || level.isClientSide || payload == null || !isPlayerInInteractRange(player)) {
            return;
        }
        refreshSeatedPlayers();
        if (!isValidSeatedPlayer(player) || !engine.isLobby()) {
            syncToPlayer(player);
            return;
        }
        TeamRuleProfile profile = engine.getTeamRuleProfile();
        if (profile == null || !profile.enabled()) {
            syncToPlayer(player);
            return;
        }
        List<UUID> participants = bettingParticipants();
        teamSession.syncParticipants(participants, profile);

        boolean changed = switch (payload.action()) {
            case MOVE_PLAYER -> teamSession.movePlayerToTeam(payload.targetUuid(), payload.teamIndex(), profile);
            case SET_NAME -> teamSession.setTeamName(payload.teamIndex(), payload.text(), profile);
            case SET_COLOR -> teamSession.setTeamColor(payload.teamIndex(), payload.intValue(), profile);
            case SHUFFLE -> teamSession.shuffleTeams(participants, profile, java.util.concurrent.ThreadLocalRandom.current());
            case AUTO_BALANCE -> teamSession.autoBalance(participants, profile);
        };
        if (changed) {
            engine.applyLobbyTeams(teamSession.buildSnapshot(participants, profile));
            syncLobbyBotsWithEngine(new ArrayList<>(physicallySeated));
            broadcastStateToViewers();
        } else {
            syncToPlayer(player);
        }
    }

    private boolean isSlotUsableForTeamHumanReseat(int seatIndex, Set<UUID> matchHumans) {
        if (level == null || level.isClientSide) {
            return false;
        }
        List<TableChairSlots.Slot> slots = tableSlots();
        if (seatIndex < 0 || seatIndex >= slots.size()) {
            return false;
        }
        BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slots.get(seatIndex));
        if (!level.isLoaded(chairPos) || !(level.getBlockState(chairPos).getBlock() instanceof ChairBlock)) {
            return false;
        }
        for (SeatEntity seat : ChairBlock.getSeatsAt(level, chairPos)) {
            var rider = seat.getFirstPassenger();
            if (ChairBlock.isActivePassenger(rider) && !matchHumans.contains(rider.getUUID())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Ensures teammates sit strictly opposite each other (and turn order strictly alternates by team)
     * before a team match starts. Moves the mathematical minimum number of human players onto
     * physical chairs; never teleports onto missing chairs or evicts non-participating bystanders.
     */
    private void arrangeTeamSeatsForMatchStart(TableTeamSnapshot teamSnap, TeamRuleProfile profile) {
        if (!(level instanceof ServerLevel serverLevel) || serverLevel.getServer() == null) {
            return;
        }
        List<SeatPlayerInfo> roster = engine.getLobbyParticipants();
        if (roster == null || roster.isEmpty()) {
            roster = seatRegistry.toOrderedParticipants();
        }
        if (roster.isEmpty()) {
            return;
        }
        Set<UUID> matchHumans = new HashSet<>();
        for (SeatPlayerInfo p : roster) {
            if (p != null && p.uuid() != null && !BotIdentityRegistry.isBotUuid(p.uuid())) {
                matchHumans.add(p.uuid());
            }
        }
        SmartSeatPlanner.TeamSeatingPlan plan = SmartSeatPlanner.planTeamSeating(
                roster,
                teamSnap.teamByPlayer(),
                profile,
                slotIdx -> isSlotUsableForTeamHumanReseat(slotIdx, matchHumans),
                true
        );
        if (!plan.strictAlternating() || plan.humansMoved() <= 0) {
            return;
        }

        Map<UUID, Integer> moves = new LinkedHashMap<>();
        for (SeatPlayerInfo p : roster) {
            if (p == null || p.uuid() == null || BotIdentityRegistry.isBotUuid(p.uuid())) {
                continue;
            }
            Integer targetSlot = plan.seatByParticipant().get(p.uuid());
            int currentSlot = seatRegistry.findPlayerSeatIndex(p.uuid());
            if (targetSlot != null && targetSlot >= 0 && targetSlot != currentSlot) {
                moves.put(p.uuid(), targetSlot);
            }
        }
        if (moves.isEmpty()) {
            return;
        }

        List<TableChairSlots.Slot> slots = tableSlots();
        var playerList = serverLevel.getServer().getPlayerList();
        Map<UUID, ServerPlayer> movingPlayers = new LinkedHashMap<>(moves.size());
        for (Map.Entry<UUID, Integer> entry : moves.entrySet()) {
            ServerPlayer sp = playerList.getPlayer(entry.getKey());
            int targetSlot = entry.getValue();
            if (sp == null || !sp.isAlive() || sp.hasDisconnected() || sp.level() != serverLevel) {
                return;
            }
            if (targetSlot < 0 || targetSlot >= slots.size()) {
                return;
            }
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slots.get(targetSlot));
            if (!serverLevel.isLoaded(chairPos) || !(serverLevel.getBlockState(chairPos).getBlock() instanceof ChairBlock)) {
                return;
            }
            for (SeatEntity seat : ChairBlock.getSeatsAt(serverLevel, chairPos)) {
                var rider = seat.getFirstPassenger();
                if (ChairBlock.isActivePassenger(rider) && !moves.containsKey(rider.getUUID())) {
                    return;
                }
            }
            movingPlayers.put(entry.getKey(), sp);
        }

        // Phase 1: silently dismount all moving players so swaps/cycles never collide or trigger leave events
        for (ServerPlayer sp : movingPlayers.values()) {
            if (sp.getVehicle() instanceof SeatEntity oldSeat) {
                oldSeat.setSuppressDismountNotify(true);
                sp.stopRiding();
                oldSeat.discard();
            } else if (sp.isPassenger()) {
                sp.stopRiding();
            }
        }

        // Phase 2: mount each moving player onto their target physical chair facing the table center
        for (Map.Entry<UUID, Integer> entry : moves.entrySet()) {
            ServerPlayer sp = movingPlayers.get(entry.getKey());
            int targetSlot = entry.getValue();
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slots.get(targetSlot));
            BlockState chairState = serverLevel.getBlockState(chairPos);
            for (SeatEntity stale : ChairBlock.getSeatsAt(serverLevel, chairPos)) {
                if (!stale.isVehicle()) {
                    stale.discard();
                }
            }
            if (chairState.getValue(ChairBlock.GHOST_OCCUPIED)) {
                serverLevel.setBlock(chairPos, chairState.setValue(ChairBlock.GHOST_OCCUPIED, false), Block.UPDATE_ALL);
            }
            double dx = (worldPosition.getX() + 0.5) - (chairPos.getX() + 0.5);
            double dz = (worldPosition.getZ() + 0.5) - (chairPos.getZ() + 0.5);
            float yRot = (dx * dx + dz * dz > 1e-4)
                    ? (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0)
                    : chairState.getValue(ChairBlock.FACING).toYRot();
            SeatEntity newSeat = SeatEntity.create(serverLevel, chairPos, yRot, worldPosition, targetSlot);
            serverLevel.addFreshEntity(newSeat);
            if (!sp.startRiding(newSeat, true)) {
                newSeat.discard();
            }
        }

        // Phase 3: reconcile seats and update engine & registry atomically
        reconcileSeatedPlayers();
        List<SeatPlayerInfo> updatedHumans = new ArrayList<>(physicallySeated);
        engine.syncSeatedPlayers(updatedHumans);
        engine.applyLobbyTeams(teamSession.buildSnapshot(bettingParticipants(), profile));
        syncLobbyBotsWithEngine(updatedHumans);
    }

    private void syncTeamParticipants() {
        TeamRuleProfile profile = engine.getTeamRuleProfile();
        if (profile != null && profile.enabled()) {
            List<UUID> participants = bettingParticipants();
            teamSession.syncParticipants(participants, profile);
            if (engine.isLobby()) {
                engine.applyLobbyTeams(teamSession.buildSnapshot(participants, profile));
            }
        }
    }

    private void syncBettingParticipants() {
        bettingSession.syncParticipants(bettingParticipants());
    }

    private void flushBettingUpdates() {
        if (!bettingSession.isMatchActive()) {
            engine.drainPendingBettingPenaltyActors();
            return;
        }
        BettingRuleProfile profile = currentBettingProfile();
        List<UUID> penaltyActors = engine.drainPendingBettingPenaltyActors();
        if (profile.supportsDynamicPenalty() && !penaltyActors.isEmpty()) {
            int penaltyAmount = bettingSession.getConfig().dynamicPenaltyAmount();
            for (UUID actor : penaltyActors) {
                bettingSession.applyDynamicPenalty(actor, penaltyAmount);
            }
        }
        bettingSession.setActiveMultiplier(
                engine.getLiveBettingMultiplier(),
                engine.getLiveBettingMultiplierReasonKey()
        );
        if (engine.isFinished()) {
            engine.getMatchOutcome().ifPresent(outcome -> bettingSession.settleMatch(outcome, profile));
        }
    }

    public void handleHandHover(ServerPlayer player, int cardIndex) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player) || !engine.isInMatch()) {
            return;
        }
        if (cardIndex >= 0) {
            long nowMs = System.currentTimeMillis();
            Long prevMs = lastHoverTimeMsByPlayer.get(player.getUUID());
            if (prevMs != null && (nowMs - prevMs) < HOVER_SERVER_RATE_LIMIT_MS) {
                return;
            }
            lastHoverTimeMsByPlayer.put(player.getUUID(), nowMs);
        } else {
            lastHoverTimeMsByPlayer.remove(player.getUUID());
        }
        if (!isValidSeatedPlayer(player)) {
            return;
        }
        int engineSeatIdx = engine.getSeatIndexForPlayer(player.getUUID());
        if (engineSeatIdx < 0) {
            return;
        }
        int physicalSlotIdx = engineSeatIdx;
        if (player.getVehicle() instanceof SeatEntity seat) {
            TableChairSlots.Slot physicalSlot = TableChairSlots.findSlotForTable(level, worldPosition, seat.getChairPos());
            if (physicalSlot != null) {
                physicalSlotIdx = physicalSlot.index();
            }
        }
        int handSize = engine.getHandSizeForPlayer(player.getUUID());
        if (hoverTracker.setHoveredIndex(physicalSlotIdx, cardIndex, handSize)) {
            broadcastToNearbyPlayers(new TableHandHoverS2CPayload(worldPosition, physicalSlotIdx, hoverTracker.getHoveredIndex(physicalSlotIdx)));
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
            broadcastToNearbyPlayers(new TableHandHoverS2CPayload(worldPosition, -1, -1));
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
        boolean gameIdChanged = !TableGameRegistry.DEFAULT_GAME_ID.equals(this.gameId);
        this.autoContinue.cancel(this.engine);
        this.bettingSession.cancelMatchAndRefund();
        this.bettingSession.resetAllBanks(List.of());
        this.gameId = TableGameRegistry.DEFAULT_GAME_ID;
        this.definition = TableGameRegistry.getOrThrow(this.gameId);
        this.engine = this.definition.createEngine();
        this.clientRenderState = this.definition.emptyWorldState();
        this.matchHumanSeatAngles.clear();
        this.reservedSlotToParticipant.clear();
        this.participantToReservedSlot.clear();
        this.seatRegistry.clearAll();
        this.hoverTracker.clearAll();
        this.lastSentBettingByPlayer.clear();
        this.lastSentTeamByPlayer.clear();
        this.lastFullSyncTickByPlayer.clear();
        this.lastHoverTimeMsByPlayer.clear();
        this.botActionCooldown = 0;
        clearBotGhostedChairs();
        refreshSeatedPlayers();
        broadcastToNearbyPlayers(new TableDeckShuffleS2CPayload(worldPosition));
        if (gameIdChanged) {
            setChanged();
        }
    }

    public void handleRequestSync(ServerPlayer player) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        Integer lastTick = lastFullSyncTickByPlayer.get(player.getUUID());
        if (lastTick != null && (tickCounter - lastTick) >= 0 && (tickCounter - lastTick) <= REQUEST_SYNC_DEDUP_TICKS) {
            return;
        }
        refreshSeatedPlayers();
        syncToPlayerFull(player);
        sendMusicSyncToPlayer(player);
    }

    public void handleSelectGame(ServerPlayer player, ResourceLocation targetGameId) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player) || targetGameId == null) {
            return;
        }
        refreshSeatedPlayers();
        if (!isValidSeatedPlayer(player)) {
            return;
        }
        if (!engine.isLobby() || !engine.canControlTable(player.getUUID())) {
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
                this.bettingSession.clearReadyHumans();
                refreshSeatedPlayers();
            }
            boolean previewChanged = this.engine.selectPreviewCatalogIndex(player.getUUID(), catalogIdx);
            if (switched) {
                setChanged();
            }
            if (switched || previewChanged) {
                broadcastStateToViewers();
            } else {
                syncToPlayer(player);
            }
        } else {
            if (this.engine.selectPreviewCatalogIndex(player.getUUID(), catalogIdx)) {
                broadcastStateToViewers();
            } else {
                syncToPlayer(player);
            }
        }
    }

    public void handleSendEmote(ServerPlayer player, int emoteId) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player) || !isValidSeatedPlayer(player)) {
            return;
        }
        if (emoteId >= 0 && emoteId < EMOTE_COUNT) {
            broadcastEmote(player.getUUID(), emoteId);
        }
    }

    public void handleSetMusic(ServerPlayer player, TableSetMusicPayload payload) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player) || !isValidSeatedPlayer(player)) {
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
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player) || !isValidSeatedPlayer(player)) {
            return;
        }
        TableMusicControlPayload.ControlAction action = payload.action();
        if (action == TableMusicControlPayload.ControlAction.STOP) {
            musicState.stop();
            releaseRadioSlot();
            emptyTableMusicTicks = 0;
            broadcastMusicSync();
            return;
        }
        if (action == TableMusicControlPayload.ControlAction.SET_VOLUME) {
            // Volume is strictly client-local and not synchronized through the server.
            return;
        }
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
        UUID uuid = player.getUUID();
        lastSentBettingByPlayer.remove(uuid);
        lastSentTeamByPlayer.remove(uuid);
        lastFullSyncTickByPlayer.remove(uuid);
        lastHoverTimeMsByPlayer.remove(uuid);
    }

    public void syncToPlayerFull(ServerPlayer player) {
        syncToPlayerInternal(player, true);
    }

    public void syncToPlayer(ServerPlayer player) {
        syncToPlayerInternal(player, false);
    }

    private void syncToPlayerInternal(ServerPlayer player, boolean forceAux) {
        UUID uuid = player.getUUID();
        TableGameSnapshot snapshot = engine.buildSnapshotFor(uuid);
        PacketDistributor.sendToPlayer(player, new TableStateSyncPayload(worldPosition, gameId, snapshot));

        List<UUID> participants = bettingParticipants();
        TableBettingSnapshot bettingSnap = bettingSession.buildSnapshot(participants, currentBettingProfile());
        if (forceAux || !bettingSnap.equals(lastSentBettingByPlayer.get(uuid))) {
            PacketDistributor.sendToPlayer(player, new TableBettingSyncS2CPayload(worldPosition, bettingSnap));
            lastSentBettingByPlayer.put(uuid, bettingSnap);
        }

        TeamRuleProfile teamProfile = engine.getTeamRuleProfile();
        TableTeamSnapshot teamSnap = (teamProfile != null && teamProfile.enabled())
                ? teamSession.buildSnapshot(participants, teamProfile)
                : TableTeamSnapshot.EMPTY;
        if (forceAux || !teamSnap.equals(lastSentTeamByPlayer.get(uuid))) {
            PacketDistributor.sendToPlayer(player, new TableTeamSyncS2CPayload(worldPosition, teamSnap));
            lastSentTeamByPlayer.put(uuid, teamSnap);
        }

        if (forceAux) {
            lastFullSyncTickByPlayer.put(uuid, tickCounter);
        }
    }

    private void broadcastViewerSnapshotsOnly() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        for (ServerPlayer sp : serverLevel.players()) {
            if (sp.containerMenu instanceof TableMenu menu && menu.getTablePos().equals(worldPosition)) {
                TableGameSnapshot snapshot = engine.buildSnapshotFor(sp.getUUID());
                PacketDistributor.sendToPlayer(sp, new TableStateSyncPayload(worldPosition, gameId, snapshot));
            }
        }
    }

    private void flushVisualEvents() {
        List<TableGameEvent> visualEvents = engine.drainPendingVisualEvents();
        if (visualEvents.isEmpty()) {
            return;
        }
        for (TableGameEvent ev : visualEvents) {
            broadcastToNearbyPlayers(new TableEventPayload(worldPosition, gameId, ev));
        }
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

    public void syncBotGhostedChairs() {
        clearBotGhostedChairs();
    }

    public void clearBotGhostedChairs() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (TableChairSlots.Slot slot : TableChairSlots.getSlotsForTable(level, worldPosition)) {
            BlockPos chairPos = TableChairSlots.slotPos(worldPosition, slot);
            if (!level.isLoaded(chairPos)) {
                continue;
            }
            BlockState cs = level.getBlockState(chairPos);
            if (cs.getBlock() instanceof ChairBlock && cs.getValue(ChairBlock.GHOST_OCCUPIED)) {
                level.setBlock(chairPos, cs.setValue(ChairBlock.GHOST_OCCUPIED, false), Block.UPDATE_ALL);
            }
        }
    }

    private void flushEventsAndDirty() {
        List<TableGameEvent> events = engine.drainPendingEvents();
        if (!events.isEmpty()) {
            for (TableGameEvent ev : events) {
                broadcastGameEvent(ev);
            }
        }
        engine.consumePersistenceDirty();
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
        return definition.writeWorldState(engine, effectiveHumanSeatAngles(), TableBlock.getFacing(getBlockState()));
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
        tag.put("SeatSlots", writeSeatSlotsTag());
        tag.put("BettingView", writeBettingViewTag());
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // Only persist long-lived table configuration (selected gameId and betting config).
        // Active matches, seated players, bots, and reserved seats are intentionally transient
        // and reset cleanly to an empty lobby on every world restart.
        tag.putString("GameId", gameId.toString());
        tag.put("BettingConfig", writeBettingConfigTag(bettingSession.getConfig()));
    }

    private CompoundTag writeBettingConfigTag(TableBettingConfig cfg) {
        CompoundTag bt = new CompoundTag();
        bt.putBoolean("Enabled", cfg.enabled());
        bt.putInt("StartingBank", cfg.startingBank());
        bt.putInt("Ante", cfg.ante());
        bt.putBoolean("ChestMissPenalty", cfg.chestMissPenaltyEnabled());
        return bt;
    }

    private TableBettingConfig readBettingConfigTag(CompoundTag bt) {
        return new TableBettingConfig(
                bt.getBoolean("Enabled"),
                bt.getInt("StartingBank"),
                bt.getInt("Ante"),
                bt.getBoolean("ChestMissPenalty")
        );
    }

    private CompoundTag writeBettingViewTag() {
        TableBettingSnapshot snap = bettingSession.buildSnapshot(bettingParticipants(), currentBettingProfile());
        CompoundTag tag = new CompoundTag();
        tag.put("Config", writeBettingConfigTag(snap.config()));
        tag.putBoolean("MatchActive", snap.matchActive());
        tag.putInt("CurrentPot", snap.currentPot());
        tag.putInt("RequiredMin", snap.requiredMinimum());
        tag.putInt("ActiveMult", snap.activeMultiplier());
        tag.putString("MultReason", snap.activeMultiplierReasonKey());
        tag.putBoolean("CanStart", snap.canStartMatch());
        tag.putBoolean("HasBankrupt", snap.hasBankruptParticipant());
        ListTag balList = new ListTag();
        for (Map.Entry<UUID, Integer> e : snap.balancesByPlayer().entrySet()) {
            CompoundTag bt = new CompoundTag();
            bt.putUUID("Uuid", e.getKey());
            bt.putInt("Bal", e.getValue());
            balList.add(bt);
        }
        tag.put("Balances", balList);
        return tag;
    }

    private TableBettingSnapshot readBettingViewTag(CompoundTag tag) {
        TableBettingConfig cfg = tag.contains("Config", Tag.TAG_COMPOUND)
                ? readBettingConfigTag(tag.getCompound("Config"))
                : TableBettingConfig.DEFAULT;
        Map<UUID, Integer> balances = new LinkedHashMap<>();
        if (tag.contains("Balances", Tag.TAG_LIST)) {
            ListTag balList = tag.getList("Balances", Tag.TAG_COMPOUND);
            for (int i = 0; i < balList.size(); i++) {
                CompoundTag bt = balList.getCompound(i);
                if (bt.hasUUID("Uuid")) {
                    balances.put(bt.getUUID("Uuid"), Math.max(0, bt.getInt("Bal")));
                }
            }
        }
        return new TableBettingSnapshot(
                cfg,
                tag.getBoolean("MatchActive"),
                tag.getInt("CurrentPot"),
                tag.getInt("RequiredMin"),
                Math.max(1, tag.getInt("ActiveMult")),
                tag.getString("MultReason"),
                tag.getBoolean("CanStart"),
                tag.getBoolean("HasBankrupt"),
                balances,
                clientBettingSnapshot.readyHumans(),
                clientBettingSnapshot.roundContributions(),
                clientBettingSnapshot.lastSettlement()
        );
    }

    private ListTag writeSeatSlotsTag() {
        ListTag list = new ListTag();
        for (TableSeatRegistry.SeatSlot slot : seatRegistry.getSlotsView()) {
            CompoundTag st = new CompoundTag();
            st.putInt("Slot", slot.getSeatIndex());
            if (slot.hasPlayer()) {
                st.putUUID("PlayerUuid", slot.getPlayerUuid());
                st.putString("PlayerName", slot.getPlayerName() != null ? slot.getPlayerName() : "");
            } else if (slot.hasBot()) {
                st.putUUID("BotUuid", slot.getBot().uuid());
                st.putString("BotName", slot.getBot().name());
            }
            list.add(st);
        }
        return list;
    }

    private void readSeatSlotsTag(ListTag list) {
        seatRegistry.clearAll();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag st = list.getCompound(i);
            try {
                seatRegistry.loadSlot(st.getInt("Slot"),
                        st.hasUUID("PlayerUuid") ? st.getUUID("PlayerUuid") : null,
                        st.getString("PlayerName"),
                        st.hasUUID("BotUuid") ? st.getUUID("BotUuid") : null,
                        st.getString("BotName"));
            } catch (IllegalStateException ignored) {
                // Corrupt/legacy entry: skip it, server reconcile rebuilds a valid state.
            }
        }
    }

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

        if (tag.contains("WorldView", Tag.TAG_COMPOUND)) {
            // Client-side sync packet from getUpdateTag / getUpdatePacket.
            if (tag.contains("SeatSlots", Tag.TAG_LIST)) {
                readSeatSlotsTag(tag.getList("SeatSlots", Tag.TAG_COMPOUND));
            }
            if (tag.contains("BettingView", Tag.TAG_COMPOUND)) {
                this.clientBettingSnapshot = readBettingViewTag(tag.getCompound("BettingView"));
            }
            this.clientRenderState = readWorldViewTag(tag.getCompound("WorldView"));
            return;
        }

        // Server-side load from disk (including legacy saves that persisted GameData / ReservedSeats / SeatSlots):
        // always reset into a fresh empty lobby for the saved gameId, preserving betting config.
        TableBettingConfig loadedBettingCfg = tag.contains("BettingConfig", Tag.TAG_COMPOUND)
                ? readBettingConfigTag(tag.getCompound("BettingConfig"))
                : TableBettingConfig.DEFAULT;
        this.bettingSession.loadPersistedState(loadedBettingCfg, Map.of());
        resetTransientStateForCurrentGame();
        this.dirtyAfterPostLoadCleanup = tag.contains("GameData")
                || tag.contains("ReservedSeats")
                || tag.contains("SeatSlots")
                || tag.contains("Balances");
        this.needsPostLoadCleanup = true;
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
