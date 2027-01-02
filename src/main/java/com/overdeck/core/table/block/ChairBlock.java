package com.overdeck.core.table.block;

import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.table.entity.SeatEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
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
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class ChairBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<ChairBlock> CODEC = simpleCodec(ChairBlock::new);
    public static final BooleanProperty GHOST_OCCUPIED = BooleanProperty.create("ghost_occupied");

    private static final VoxelShape COLLISION_SHAPE = Block.box(0.75, 0, 0.75, 15.25, 11.25, 15.25);

    private static final VoxelShape BASE_SHAPE = Shapes.or(
            Block.box(0.75, 7.5, 0.75, 15.25, 11.25, 15.25),
            Block.box(1.0, 0, 1.0, 3.25, 7.5, 3.25),
            Block.box(12.75, 0, 1.0, 15.0, 7.5, 3.25),
            Block.box(1.0, 0, 12.75, 3.25, 7.5, 15.0),
            Block.box(12.75, 0, 12.75, 15.0, 7.5, 15.0)
    );

    private static final VoxelShape SHAPE_NORTH = Shapes.or(BASE_SHAPE,
            Block.box(0.75, 9.75, 13.0, 15.25, 24.25, 15.25),
            Block.box(0.75, 13.25, 1.25, 2.75, 14.75, 13.0),
            Block.box(13.25, 13.25, 1.25, 15.25, 14.75, 13.0));
    private static final VoxelShape SHAPE_SOUTH = Shapes.or(BASE_SHAPE,
            Block.box(0.75, 9.75, 0.75, 15.25, 24.25, 3.0),
            Block.box(0.75, 13.25, 3.0, 2.75, 14.75, 14.75),
            Block.box(13.25, 13.25, 3.0, 15.25, 14.75, 14.75));
    private static final VoxelShape SHAPE_EAST = Shapes.or(BASE_SHAPE,
            Block.box(0.75, 9.75, 0.75, 3.0, 24.25, 15.25),
            Block.box(3.0, 13.25, 0.75, 14.75, 14.75, 2.75),
            Block.box(3.0, 13.25, 13.25, 14.75, 14.75, 15.25));
    private static final VoxelShape SHAPE_WEST = Shapes.or(BASE_SHAPE,
            Block.box(13.0, 9.75, 0.75, 15.25, 24.25, 15.25),
            Block.box(1.25, 13.25, 0.75, 13.0, 14.75, 2.75),
            Block.box(1.25, 13.25, 13.25, 13.0, 14.75, 15.25));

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
        return RenderShape.MODEL;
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
        // Repeat click on own chair: never re-seat / teleport.
        if (player.getVehicle() instanceof SeatEntity currentSeat && pos.equals(currentSeat.getChairPos())) {
            return true;
        }

        BlockPos tablePos = TableChairSlots.findTablePosForChair(level, pos);
        TableBlockEntity tableBe = tablePos != null && level.getBlockEntity(tablePos) instanceof TableBlockEntity be
                ? be : null;
        BlockPos targetPos = pos;
        int seatIndex = -1;
        if (tablePos != null) {
            if (tableBe != null) {
                tableBe.ensurePostLoadCleanup();
                tableBe.reconcileSeatedPlayers();
                TableChairSlots.Slot clickedSlot = TableChairSlots.findSlotForTable(level, tablePos, pos);
                if (clickedSlot != null
                        && player instanceof ServerPlayer sp
                        && tableBe.isMatchActiveForSeats()
                        && tableBe.isBotOccupyingSlotInMatch(clickedSlot.index())
                        && !tableBe.isPlayerSeatedOrReserved(sp.getUUID())
                        && tableBe.getEngine().getSeatIndexForPlayer(sp.getUUID()) < 0) {
                    return tableBe.tryTakeOverBotSeat(sp, clickedSlot.index());
                }
            }
            BlockPos allowed = TableBlockEntity.resolveAllowedChairForPlayer(level, tablePos, pos, player);
            if (allowed == null) {
                return false;
            }
            targetPos = allowed;
            state = level.getBlockState(targetPos);
            if (!(state.getBlock() instanceof ChairBlock)) {
                return false;
            }
            if (player.getVehicle() instanceof SeatEntity currentSeat && targetPos.equals(currentSeat.getChairPos())) {
                return true;
            }
            TableChairSlots.Slot slot = TableChairSlots.findSlotForTable(level, tablePos, targetPos);
            if (slot == null) {
                return false;
            }
            seatIndex = slot.index();
            // Never sit on a slot owned by another player or an active match bot.
            if (tableBe != null && tableBe.isSlotBlockedForSittingAfterReconcile(seatIndex, player.getUUID())) {
                return false;
            }
        }

        if (state.getValue(GHOST_OCCUPIED)) {
            state = state.setValue(GHOST_OCCUPIED, false);
            level.setBlock(targetPos, state, Block.UPDATE_ALL);
        }

        List<SeatEntity> existing = getSeatsAt(level, targetPos);
        for (SeatEntity seat : existing) {
            Entity rider = seat.getFirstPassenger();
            if (isActivePassenger(rider)) {
                if (seat.hasPassenger(player)) {
                    return true;
                }
                // Never eject a live, connected rider already sitting there.
                return false;
            }
        }
        for (SeatEntity seat : existing) {
            if (seat.isVehicle()) {
                seat.ejectPassengers();
            }
            seat.discard();
        }

        if (player.isPassenger()) {
            player.stopRiding();
        }

        Direction facing = state.getValue(FACING);
        float yRot = facing.toYRot();
        if (tablePos != null) {
            double dx = (tablePos.getX() + 0.5) - (targetPos.getX() + 0.5);
            double dz = (tablePos.getZ() + 0.5) - (targetPos.getZ() + 0.5);
            if (dx * dx + dz * dz > 1e-4) {
                yRot = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            }
        }
        SeatEntity seat = SeatEntity.create(level, targetPos, yRot, tablePos, seatIndex);
        level.addFreshEntity(seat);
        boolean mounted = player.startRiding(seat, true);
        if (!mounted) {
            seat.discard();
            return false;
        }
        if (tableBe != null) {
            if (seatIndex >= 0) {
                tableBe.registerSeatedPlayer(seatIndex, player);
            }
            tableBe.refreshSeatedPlayers();
            tableBe.broadcastStateToViewers();
        }
        return true;
    }

    public static boolean isActivePassenger(@Nullable Entity rider) {
        if (rider == null || !rider.isAlive() || rider.isRemoved()) {
            return false;
        }
        return !(rider instanceof ServerPlayer sp) || !sp.hasDisconnected();
    }

    public static boolean isChairOccupied(Level level, BlockPos pos) {
        for (SeatEntity seat : getSeatsAt(level, pos)) {
            if (isActivePassenger(seat.getFirstPassenger())) {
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
            TableBlockEntity.onChairRemoved(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
