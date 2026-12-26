package com.durakmod.core.table.block;

import com.durakmod.core.table.blockentity.TableBlockEntity;
import com.durakmod.core.table.entity.SeatEntity;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

public class ChairBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<ChairBlock> CODEC = simpleCodec(ChairBlock::new);
    public static final BooleanProperty GHOST_OCCUPIED = BooleanProperty.create("ghost_occupied");

    private static final VoxelShape COLLISION_SHAPE = Block.box(1.25, 0, 1.25, 14.75, 10.5, 14.75);

    private static final VoxelShape BASE_SHAPE = Shapes.or(
            Block.box(1.25, 7, 1.25, 14.75, 10.5, 14.75),
            Block.box(1.5, 0, 1.5, 3.5, 7, 3.5),
            Block.box(12.5, 0, 1.5, 14.5, 7, 3.5),
            Block.box(1.5, 0, 12.5, 3.5, 7, 14.5),
            Block.box(12.5, 0, 12.5, 14.5, 7, 14.5)
    );

    private static final VoxelShape SHAPE_NORTH = Shapes.or(BASE_SHAPE,
            Block.box(1.25, 9.25, 12.75, 14.75, 23.25, 14.75),
            Block.box(1.25, 12.5, 1.5, 3.25, 14, 12.75),
            Block.box(12.75, 12.5, 1.5, 14.75, 14, 12.75));
    private static final VoxelShape SHAPE_SOUTH = Shapes.or(BASE_SHAPE,
            Block.box(1.25, 9.25, 1.25, 14.75, 23.25, 3.25),
            Block.box(1.25, 12.5, 3.25, 3.25, 14, 14.5),
            Block.box(12.75, 12.5, 3.25, 14.75, 14, 14.5));
    private static final VoxelShape SHAPE_EAST = Shapes.or(BASE_SHAPE,
            Block.box(1.25, 9.25, 1.25, 3.25, 23.25, 14.75),
            Block.box(3.25, 12.5, 1.25, 14.5, 14, 3.25),
            Block.box(3.25, 12.5, 12.75, 14.5, 14, 14.75));
    private static final VoxelShape SHAPE_WEST = Shapes.or(BASE_SHAPE,
            Block.box(12.75, 9.25, 1.25, 14.75, 23.25, 14.75),
            Block.box(1.5, 12.5, 1.25, 12.75, 14, 3.25),
            Block.box(1.5, 12.5, 12.75, 12.75, 14, 14.75));

    public ChairBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(GHOST_OCCUPIED, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, GHOST_OCCUPIED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return state.getValue(GHOST_OCCUPIED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        TableChairSlots.Slot slot = TableChairSlots.findSlotAt(context.getLevel(), context.getClickedPos());
        Direction facing = slot != null ? slot.facing() : context.getHorizontalDirection().getOpposite();
        return this.defaultBlockState().setValue(FACING, facing).setValue(GHOST_OCCUPIED, false);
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
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return false;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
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
        if (!(state.getBlock() instanceof ChairBlock)) {
            return false;
        }

        List<SeatEntity> existing = getSeatsAt(level, pos);
        for (SeatEntity seat : existing) {
            if (seat.isVehicle()) {
                return seat.hasPassenger(player);
            }
        }
        for (SeatEntity seat : existing) {
            seat.discard();
        }

        if (player.isPassenger()) {
            player.stopRiding();
        }

        Direction facing = state.getValue(FACING);
        float yRot = facing.toYRot();
        BlockPos tablePos = TableChairSlots.findTablePosForChair(level, pos);
        if (tablePos != null) {
            double dx = (tablePos.getX() + 0.5) - (pos.getX() + 0.5);
            double dz = (tablePos.getZ() + 0.5) - (pos.getZ() + 0.5);
            if (dx * dx + dz * dz > 1e-4) {
                yRot = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            }
        }
        SeatEntity seat = SeatEntity.create(level, pos, yRot);
        level.addFreshEntity(seat);
        boolean mounted = player.startRiding(seat, true);
        if (!mounted) {
            seat.discard();
            return false;
        }
        TableBlockEntity.refreshNearbyTables(level, pos);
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
                    TableBlockEntity.notifyNearbyTables(level, pos, rider.getUUID());
                }
                seat.discard();
            }
            TableBlockEntity.refreshNearbyTables(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
