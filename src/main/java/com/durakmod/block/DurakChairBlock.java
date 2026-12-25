package com.durakmod.block;

import com.durakmod.block.entity.DurakTableBlockEntity;
import com.durakmod.entity.SeatEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

public class DurakChairBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<DurakChairBlock> CODEC = simpleCodec(DurakChairBlock::new);

    private static final VoxelShape COLLISION_SHAPE = Block.box(1, 0, 1, 15, 14, 15);

    private static final VoxelShape BASE_SHAPE = Shapes.or(
            Block.box(1, 6, 1, 15, 10.5, 15), // Massive seat + cushion
            Block.box(1, 0, 1, 4, 6, 4),      // Thick Leg NW
            Block.box(12, 0, 1, 15, 6, 4),    // Thick Leg NE
            Block.box(1, 0, 12, 4, 6, 15),    // Thick Leg SW
            Block.box(12, 0, 12, 15, 6, 15)   // Thick Leg SE
    );

    private static final VoxelShape SHAPE_NORTH = Shapes.or(BASE_SHAPE,
            Block.box(1, 9, 12.5, 15, 21, 15.5),
            Block.box(0.5, 10.5, 1, 3.2, 14, 13.5),
            Block.box(12.8, 10.5, 1, 15.5, 14, 13.5));
    private static final VoxelShape SHAPE_SOUTH = Shapes.or(BASE_SHAPE,
            Block.box(1, 9, 0.5, 15, 21, 3.5),
            Block.box(0.5, 10.5, 2.5, 3.2, 14, 15),
            Block.box(12.8, 10.5, 2.5, 15.5, 14, 15));
    private static final VoxelShape SHAPE_EAST = Shapes.or(BASE_SHAPE,
            Block.box(0.5, 9, 1, 3.5, 21, 15),
            Block.box(2.5, 10.5, 0.5, 15, 14, 3.2),
            Block.box(2.5, 10.5, 12.8, 15, 14, 15.5));
    private static final VoxelShape SHAPE_WEST = Shapes.or(BASE_SHAPE,
            Block.box(12.5, 9, 1, 15.5, 21, 15),
            Block.box(1, 10.5, 0.5, 13.5, 14, 3.2),
            Block.box(1, 10.5, 12.8, 13.5, 14, 15.5));

    public DurakChairBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
            default -> SHAPE_NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISION_SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        return sitPlayerOnChair(level, pos, player) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    public static boolean sitPlayerOnChair(Level level, BlockPos pos, Player player) {
        if (level.isClientSide) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DurakChairBlock)) {
            return false;
        }

        List<SeatEntity> existing = getSeatsAt(level, pos);
        for (SeatEntity seat : existing) {
            if (seat.isVehicle()) {
                if (seat.hasPassenger(player)) {
                    return true;
                }
                return false;
            }
        }
        // Remove any stale unoccupied seats
        for (SeatEntity seat : existing) {
            seat.discard();
        }

        if (player.isPassenger()) {
            player.stopRiding();
        }

        Direction facing = state.getValue(FACING);
        SeatEntity seat = SeatEntity.create(level, pos, facing.toYRot());
        level.addFreshEntity(seat);
        boolean mounted = player.startRiding(seat, true);
        if (!mounted) {
            seat.discard();
            return false;
        }
        DurakTableBlockEntity.refreshNearbyTables(level, pos);
        return true;
    }

    public static boolean isChairOccupied(Level level, BlockPos pos) {
        for (SeatEntity seat : getSeatsAt(level, pos)) {
            if (seat.isVehicle()) {
                return true;
            }
        }
        return false;
    }

    public static List<SeatEntity> getSeatsAt(Level level, BlockPos pos) {
        AABB box = new AABB(pos).inflate(0.1);
        return level.getEntitiesOfClass(SeatEntity.class, box, seat -> seat.getChairPos().equals(pos));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            for (SeatEntity seat : getSeatsAt(level, pos)) {
                var rider = seat.getFirstPassenger();
                seat.ejectPassengers();
                if (rider != null) {
                    DurakTableBlockEntity.notifyNearbyTables(level, pos, rider.getUUID());
                }
                seat.discard();
            }
            DurakTableBlockEntity.refreshNearbyTables(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
