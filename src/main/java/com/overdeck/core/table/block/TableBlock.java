package com.overdeck.core.table.block;

import com.overdeck.core.lobby.TableSeatRegistry;
import com.overdeck.core.registry.ModBlockEntities;
import com.overdeck.core.registry.ModBlocks;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.table.entity.SeatEntity;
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

    private static final VoxelShape SHAPE_NS = Shapes.or(
            Block.box(0, 11, 0, 16, 15, 16),  // Center tabletop
            Block.box(0, 9, 6, 16, 11, 10),   // Upper apron beam along X
            Block.box(0, 4, 6.5, 16, 6.5, 9.5) // Lower stretcher beam connecting twin pedestals
    );
    private static final VoxelShape SHAPE_EW = Shapes.or(
            Block.box(0, 11, 0, 16, 15, 16),  // Center tabletop
            Block.box(6, 9, 0, 10, 11, 16),   // Upper apron beam along Z
            Block.box(6.5, 4, 0, 9.5, 6.5, 16) // Lower stretcher beam connecting twin pedestals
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
        Direction facing = getFacing(state);
        return (facing == Direction.EAST || facing == Direction.WEST) ? SHAPE_EW : SHAPE_NS;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos center = context.getClickedPos();
        Direction facing = context.getHorizontalDirection().getOpposite();
        for (int lx = -2; lx <= 2; lx++) {
            for (int lz = -1; lz <= 1; lz++) {
                if (lx == 0 && lz == 0) {
                    continue;
                }
                int[] w = TableChairSlots.localToWorld(lx, lz, facing);
                BlockPos partPos = center.offset(w[0], 0, w[1]);
                if (!level.isInWorldBounds(partPos) || !level.getBlockState(partPos).canBeReplaced(context)) {
                    return null;
                }
            }
        }
        return this.defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) {
            Direction facing = getFacing(state);
            BlockState partBase = ModBlocks.CARD_TABLE_PART.get().defaultBlockState()
                    .setValue(TablePartBlock.FACING, facing);
            for (int lx = -2; lx <= 2; lx++) {
                for (int lz = -1; lz <= 1; lz++) {
                    if (lx == 0 && lz == 0) {
                        continue;
                    }
                    int[] w = TableChairSlots.localToWorld(lx, lz, facing);
                    BlockPos partPos = pos.offset(w[0], 0, w[1]);
                    BlockState partState = partBase
                            .setValue(TablePartBlock.OFFSET_X, lx + 2)
                            .setValue(TablePartBlock.OFFSET_Z, lz + 1);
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
            Direction facing = getFacing(state);
            for (int lx = -2; lx <= 2; lx++) {
                for (int lz = -1; lz <= 1; lz++) {
                    if (lx == 0 && lz == 0) {
                        continue;
                    }
                    int[] w = TableChairSlots.localToWorld(lx, lz, facing);
                    BlockPos partPos = pos.offset(w[0], 0, w[1]);
                    if (!level.isLoaded(partPos)) {
                        continue;
                    }
                    BlockState ps = level.getBlockState(partPos);
                    if (ps.is(ModBlocks.CARD_TABLE_PART.get())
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
        return createTickerHelper(type, ModBlockEntities.CARD_TABLE.get(), TableBlockEntity::serverTick);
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

        // Reconcile physical riders with seats[0..5] BEFORE opening the menu.
        // Standing players remain strict spectators (never auto-seated/teleported onto a chair
        // when right-clicking the table); already-seated players are never moved either.
        tableBe.ensurePostLoadCleanup();
        boolean seatStateChanged = tableBe.refreshSeatedPlayers();
        serverPlayer.openMenu(tableBe, buf -> {
            buf.writeBlockPos(centerPos);
            buf.writeResourceLocation(tableBe.getGameId());
        });
        tableBe.syncToPlayerFull(serverPlayer);
        tableBe.sendMusicSyncToPlayer(serverPlayer);
        if (seatStateChanged) {
            tableBe.broadcastStateToViewers();
        }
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
}
