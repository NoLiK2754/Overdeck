package com.durakmod.block;

import com.durakmod.block.entity.DurakTableBlockEntity;
import com.durakmod.entity.SeatEntity;
import com.durakmod.registry.ModBlockEntities;
import com.durakmod.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class DurakTableBlock extends BaseEntityBlock {
    public static final MapCodec<DurakTableBlock> CODEC = simpleCodec(DurakTableBlock::new);

    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 12, 0, 16, 16, 16),  // Center tabletop
            Block.box(4, 2, 4, 12, 12, 12),   // Central oak pedestal column
            Block.box(1, 0, 1, 15, 2, 15)     // Pedestal base plinth
    );

    public DurakTableBlock(Properties properties) {
        super(properties);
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
        // Ensure entire 3x3 footprint is free and replaceable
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
        return this.defaultBlockState();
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
                            .setValue(DurakTablePartBlock.OFFSET_X, dx + 1)
                            .setValue(DurakTablePartBlock.OFFSET_Z, dz + 1);
                    level.setBlock(partPos, partState, Block.UPDATE_ALL);
                }
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos partPos = pos.offset(dx, 0, dz);
                    BlockState ps = level.getBlockState(partPos);
                    if (ps.is(ModBlocks.DURAK_TABLE_PART.get())
                            && DurakTablePartBlock.getCenterPos(partPos, ps).equals(pos)) {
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
        return new DurakTableBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.DURAK_TABLE.get(), DurakTableBlockEntity::serverTick);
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
        if (!(be instanceof DurakTableBlockEntity tableBe)) {
            return InteractionResult.PASS;
        }

        if (!serverPlayer.isShiftKeyDown() && !isSeatedAtThisTable(serverPlayer, centerPos)) {
            BlockPos freeChair = findNearestFreeChair(level, centerPos, serverPlayer);
            if (freeChair != null) {
                DurakChairBlock.sitPlayerOnChair(level, freeChair, serverPlayer);
            }
        }

        tableBe.refreshSeatedPlayers();
        serverPlayer.openMenu(tableBe, buf -> buf.writeBlockPos(centerPos));
        tableBe.syncToPlayer(serverPlayer);
        tableBe.broadcastStateToViewers();
        return InteractionResult.CONSUME;
    }

    private static boolean isSeatedAtThisTable(Player player, BlockPos tablePos) {
        if (player.getVehicle() instanceof SeatEntity seat) {
            return DurakTableBlockEntity.isChairInRange(tablePos, seat.getChairPos());
        }
        return false;
    }

    @Nullable
    private static BlockPos findNearestFreeChair(Level level, BlockPos tablePos, Player player) {
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos candidate = tablePos.offset(dx, dy, dz);
                    if (!DurakTableBlockEntity.isChairInRange(tablePos, candidate)) {
                        continue;
                    }
                    if (!(level.getBlockState(candidate).getBlock() instanceof DurakChairBlock)) {
                        continue;
                    }
                    if (DurakChairBlock.isChairOccupied(level, candidate)) {
                        continue;
                    }
                    double dSq = player.distanceToSqr(candidate.getX() + 0.5, candidate.getY() + 0.5, candidate.getZ() + 0.5);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        best = candidate.immutable();
                    }
                }
            }
        }
        return best;
    }
}
