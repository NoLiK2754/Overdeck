package com.durakmod.core.client.camera;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Lightweight client-only camera anchor entity used for the top-down table view.
 * Never registered or spawned on the server or added to level entity lists.
 */
public final class TableCameraEntity extends Entity {
    public TableCameraEntity(Level level) {
        super(EntityType.MARKER, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
    }

    public void snapToView(double x, double y, double z, float yRot, float xRot) {
        this.setPosRaw(x, y, z);
        this.xo = x;
        this.yo = y;
        this.zo = z;
        this.xOld = x;
        this.yOld = y;
        this.zOld = z;

        this.setYRot(yRot);
        this.yRotO = yRot;
        this.setYHeadRot(yRot);

        this.setXRot(xRot);
        this.xRotO = xRot;

        this.setBoundingBox(AABB.ofSize(new Vec3(x, y, z), 0.0, 0.0, 0.0));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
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
    public boolean shouldRender(double x, double y, double z) {
        return false;
    }
}
