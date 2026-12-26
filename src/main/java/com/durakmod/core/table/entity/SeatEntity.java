package com.durakmod.core.table.entity;

import com.durakmod.core.registry.ModEntities;
import com.durakmod.core.table.block.ChairBlock;
import com.durakmod.core.table.blockentity.TableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public class SeatEntity extends Entity {
    private BlockPos chairPos = BlockPos.ZERO;
    private UUID lastPassengerUuid;
    private int idleTicks = 0;

    public SeatEntity(EntityType<? extends SeatEntity> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
    }

    public static SeatEntity create(Level level, BlockPos chairPos, float yRot) {
        SeatEntity seat = new SeatEntity(ModEntities.SEAT.get(), level);
        seat.chairPos = chairPos.immutable();
        seat.setPos(chairPos.getX() + 0.5, chairPos.getY() + 0.935, chairPos.getZ() + 0.5);
        seat.setYRot(yRot);
        seat.setXRot(0.0F);
        return seat;
    }

    public BlockPos getChairPos() {
        return chairPos.equals(BlockPos.ZERO) ? blockPosition() : chairPos;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("ChairX")) {
            this.chairPos = new BlockPos(tag.getInt("ChairX"), tag.getInt("ChairY"), tag.getInt("ChairZ"));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        BlockPos pos = getChairPos();
        tag.putInt("ChairX", pos.getX());
        tag.putInt("ChairY", pos.getY());
        tag.putInt("ChairZ", pos.getZ());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }

        BlockPos pos = getChairPos();
        boolean validChair = level().getBlockState(pos).getBlock() instanceof ChairBlock;
        if (!validChair) {
            UUID rider = getCurrentOrLastPassengerUuid();
            ejectPassengers();
            TableBlockEntity.notifyNearbyTables(level(), pos, rider);
            discard();
            return;
        }

        if (isVehicle()) {
            Entity first = getFirstPassenger();
            if (first != null) {
                lastPassengerUuid = first.getUUID();
            }
            idleTicks = 0;
        } else {
            idleTicks++;
            if (idleTicks >= 2) {
                if (lastPassengerUuid != null) {
                    TableBlockEntity.notifyNearbyTables(level(), pos, lastPassengerUuid);
                    lastPassengerUuid = null;
                }
                discard();
            }
        }
    }

    private UUID getCurrentOrLastPassengerUuid() {
        Entity first = getFirstPassenger();
        return first != null ? first.getUUID() : lastPassengerUuid;
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (!level().isClientSide) {
            lastPassengerUuid = passenger.getUUID();
            TableBlockEntity.refreshNearbyTables(level(), getChairPos());
        }
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide) {
            BlockPos pos = getChairPos();
            TableBlockEntity.notifyNearbyTables(level(), pos, passenger.getUUID());
            lastPassengerUuid = null;
        }
    }

    @Override
    public Vec3 getPassengerRidingPosition(Entity entity) {
        return new Vec3(getX(), getY() + 0.12, getZ());
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        BlockPos pos = getChairPos();
        BlockState state = level().getBlockState(pos);
        Direction facing = state.getBlock() instanceof ChairBlock
                ? state.getValue(ChairBlock.FACING)
                : Direction.NORTH;

        Vec3 dest = findSafeDismountLocation(pos, facing, passenger);
        passenger.setPose(Pose.STANDING);

        if (!level().isClientSide && passenger instanceof ServerPlayer sp && sp.connection != null) {
            sp.connection.teleport(dest.x, dest.y, dest.z, sp.getYRot(), sp.getXRot(), RelativeMovement.ROTATION);
        }
        return dest;
    }

    private Vec3 findSafeDismountLocation(BlockPos pos, Direction facing, LivingEntity passenger) {
        Vec3 onTop = new Vec3(pos.getX() + 0.5, pos.getY() + 1.01, pos.getZ() + 0.5);
        if (DismountHelper.canDismountTo(level(), onTop, passenger, Pose.STANDING)) {
            return onTop;
        }

        Direction[] directions = {facing, facing.getClockWise(), facing.getCounterClockWise(), facing.getOpposite()};
        for (Direction dir : directions) {
            BlockPos adj = pos.relative(dir);
            double floorY = level().getBlockFloorHeight(adj);
            if (DismountHelper.isBlockFloorValid(floorY)) {
                Vec3 candidate = Vec3.upFromBottomCenterOf(adj, floorY);
                if (DismountHelper.canDismountTo(level(), candidate, passenger, Pose.STANDING)) {
                    return candidate;
                }
            } else {
                BlockPos adjBelow = adj.below();
                double belowFloorY = level().getBlockFloorHeight(adjBelow);
                if (DismountHelper.isBlockFloorValid(belowFloorY)) {
                    Vec3 candidate = Vec3.upFromBottomCenterOf(adjBelow, belowFloorY);
                    if (DismountHelper.canDismountTo(level(), candidate, passenger, Pose.STANDING)) {
                        return candidate;
                    }
                }
            }
        }
        return onTop;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isInvulnerable() {
        return true;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty();
    }
}
