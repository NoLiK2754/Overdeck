package com.durakmod.core.table.block;

import com.durakmod.core.lobby.TableSeatRegistry;
import com.durakmod.core.registry.ModBlockEntities;
import com.durakmod.core.registry.ModBlocks;
import com.durakmod.core.table.blockentity.TableBlockEntity;
import com.durakmod.core.table.entity.SeatEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class TableBlock extends BaseEntityBlock {
    public static final MapCodec<TableBlock> CODEC = simpleCodec(TableBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 11, 0, 16, 15, 16),  // Center tabletop
            Block.box(4, 2, 4, 12, 11, 12),   // Central oak pedestal column
            Block.box(1, 0, 1, 15, 2, 15)     // Pedestal base plinth
    );

    public TableBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public static Direction getFacing(BlockState state) {
        return state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos center = context.getClickedPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos partPos = center.offset(dx, 0, dz);
                if (!level.isInWorldBounds(partPos) || !level.getBlockState(partPos).canBeReplaced(context)) {
                    return null;
                }
            }
        }
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) {
            BlockState partBase = ModBlocks.DURAK_TABLE_PART.get().defaultBlockState();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos partPos = pos.offset(dx, 0, dz);
                    BlockState partState = partBase
                            .setValue(TablePartBlock.OFFSET_X, dx + 1)
                            .setValue(TablePartBlock.OFFSET_Z, dz + 1);
                    level.setBlock(partPos, partState, Block.UPDATE_ALL);
                }
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof TableBlockEntity tableBe) {
                tableBe.clearBotGhostedChairs();
                tableBe.stopMusicOnBreak();
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos partPos = pos.offset(dx, 0, dz);
                    BlockState ps = level.getBlockState(partPos);
                    if (ps.is(ModBlocks.DURAK_TABLE_PART.get())
                            && TablePartBlock.getCenterPos(partPos, ps).equals(pos)) {
                        level.setBlock(partPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TableBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.DURAK_TABLE.get(), TableBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        return openTableForPlayer(level, pos, player);
    }

    public static InteractionResult openTableForPlayer(Level level, BlockPos centerPos, Player player) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        BlockEntity be = level.getBlockEntity(centerPos);
        if (!(be instanceof TableBlockEntity tableBe)) {
            return InteractionResult.PASS;
        }

        // Reconcile physical riders with seats[0..5] BEFORE deciding anything, so a seated player
        // is always recognised and never re-seated / teleported by a table right-click.
        tableBe.reconcileSeatedPlayers();
        boolean physicallySeated = isSeatedAtThisTable(level, serverPlayer, centerPos);
        TableSeatRegistry.RightClickDecision decision =
                tableBe.decideTableRightClick(serverPlayer.getUUID(), physicallySeated);

        if (!serverPlayer.isShiftKeyDown()) {
            switch (decision) {
                case ALREADY_SEATED_DO_NOTHING -> {
                    // Strictly no stopRiding/startRiding/teleport/new SeatEntity: only open the table UI.
                }
                case SIT_ON_RESERVED_SLOT -> {
                    BlockPos reservedChair = tableBe.getRegistryChairPos(serverPlayer.getUUID());
                    if (reservedChair != null && !isSeatedOnChair(serverPlayer, reservedChair)) {
                        ChairBlock.sitPlayerOnChair(level, reservedChair, serverPlayer);
                    }
                }
                case SIT_ON_FREE_SLOT -> {
                    BlockPos freeChair = findNearestFreeChair(level, centerPos, serverPlayer, tableBe);
                    if (freeChair != null) {
                        ChairBlock.sitPlayerOnChair(level, freeChair, serverPlayer);
                    }
                }
            }
        }

        tableBe.refreshSeatedPlayers();
        serverPlayer.openMenu(tableBe, buf -> {
            buf.writeBlockPos(centerPos);
            buf.writeResourceLocation(tableBe.getGameId());
        });
        tableBe.syncToPlayer(serverPlayer);
        tableBe.broadcastStateToViewers();
        return InteractionResult.CONSUME;
    }

    /**
     * Facing-aware check: the player rides a {@link SeatEntity} bound to this table (or whose chair
     * is one of this table's 6 slots for the table's actual facing).
     */
    public static boolean isSeatedAtThisTable(Level level, Player player, BlockPos tablePos) {
        if (player.getVehicle() instanceof SeatEntity seat) {
            return seat.isBoundToTable(tablePos)
                    || TableBlockEntity.isChairInRange(level, tablePos, seat.getChairPos());
        }
        return false;
    }

    private static boolean isSeatedOnChair(Player player, BlockPos chairPos) {
        if (player.getVehicle() instanceof SeatEntity seat) {
            return chairPos.equals(seat.getChairPos());
        }
        return false;
    }

    @Nullable
    private static BlockPos findNearestFreeChair(Level level, BlockPos tablePos, Player player, TableBlockEntity tableBe) {
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (TableChairSlots.Slot slot : TableChairSlots.getSlotsForTable(level, tablePos)) {
            BlockPos candidate = TableChairSlots.slotPos(tablePos, slot);
            if (!(level.getBlockState(candidate).getBlock() instanceof ChairBlock)) {
                continue;
            }
            if (tableBe.isSlotReservedByOther(candidate, player.getUUID())
                    || tableBe.isSlotOccupiedByOther(slot.index(), player.getUUID())) {
                continue;
            }
            if (ChairBlock.isChairOccupied(level, candidate)) {
                continue;
            }
            double dSq = player.distanceToSqr(candidate.getX() + 0.5, candidate.getY() + 0.5, candidate.getZ() + 0.5);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = candidate.immutable();
            }
        }
        return best;
    }
}
