package com.durakmod.core.client.camera;

import com.durakmod.core.client.TableScreen;
import com.durakmod.core.registry.ModBlocks;
import com.durakmod.core.table.block.TableChairSlots;
import com.durakmod.core.table.blockentity.TableBlockEntity;
import com.durakmod.core.table.entity.SeatEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Manages the hybrid first-person / top-down camera for {@link TableScreen}.
 * Remembers the player's preferred view for the session and enforces strict failsafes
 * so the camera can never get stuck above a table.
 */
public final class TableCameraManager {
    public static final double TOP_DOWN_HEIGHT = 1.65;
    public static final float TOP_DOWN_PITCH = 85.0F;
    public static final double TOP_DOWN_BACK_OFFSET = 0.16;
    public static final double MAX_TABLE_DISTANCE = 6.0;
    private static final double MAX_TABLE_DISTANCE_SQ = MAX_TABLE_DISTANCE * MAX_TABLE_DISTANCE;

    private static boolean preferTopDown = false;
    private static boolean topDownActive = false;
    private static boolean freeLookActive = false;
    @Nullable
    private static BlockPos freeLookTablePos;
    @Nullable
    private static TableCameraEntity cameraEntity;
    @Nullable
    private static BlockPos activeTablePos;
    private static boolean wasSeatedOnValidChair = false;
    @Nullable
    private static BlockPos lastSeatedChairPos = null;

    private TableCameraManager() {
    }

    public static boolean isFreeLookActive() {
        return freeLookActive && freeLookTablePos != null;
    }

    @Nullable
    public static BlockPos getFreeLookTablePos() {
        return freeLookTablePos;
    }

    public static void enterFreeLook(BlockPos tablePos) {
        if (!canUseTopDown(Minecraft.getInstance().player)) {
            return;
        }
        if (isTopDownActive()) {
            resetCamera();
        }
        freeLookActive = true;
        freeLookTablePos = tablePos.immutable();
    }

    public static void aimPlayerAtTable(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Vec3 eye = mc.player.getEyePosition();
        double dx = (tablePos.getX() + 0.5) - eye.x;
        double dy = (tablePos.getY() + 1.0) - eye.y;
        double dz = (tablePos.getZ() + 0.5) - eye.z;
        double horiz = Math.hypot(dx, dz);
        if (horiz > 1e-4) {
            float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
            mc.player.yRotO = yaw;
            mc.player.xRotO = pitch;
            mc.player.yHeadRot = yaw;
            mc.player.yHeadRotO = yaw;
        }
    }

    @Nullable
    public static BlockPos exitFreeLookAndAimAtTable() {
        BlockPos pos = freeLookTablePos;
        freeLookActive = false;
        freeLookTablePos = null;
        if (pos != null) {
            aimPlayerAtTable(pos);
        }
        return pos;
    }

    public static void cancelFreeLook() {
        freeLookActive = false;
        freeLookTablePos = null;
    }

    public static boolean canUseTopDown(@Nullable Player player) {
        return player != null
                && player.isAlive()
                && player.isPassenger()
                && player.getVehicle() instanceof SeatEntity;
    }

    public static boolean isTopDownActive() {
        return topDownActive && cameraEntity != null;
    }

    public static void onTableScreenOpened(BlockPos tablePos) {
        cancelFreeLook();
        activeTablePos = tablePos.immutable();
        Player player = Minecraft.getInstance().player;
        if (preferTopDown && canUseTopDown(player)) {
            enableTopDown(tablePos);
        } else {
            resetCamera();
            if (player != null && player.getVehicle() instanceof SeatEntity seat
                    && TableChairSlots.isValidSlotForTable(tablePos, seat.getChairPos())) {
                aimPlayerAtTable(tablePos);
            }
        }
    }

    public static boolean toggleCamera(BlockPos tablePos) {
        if (isTopDownActive()) {
            preferTopDown = false;
            resetCamera();
            return false;
        }
        if (!canUseTopDown(Minecraft.getInstance().player)) {
            return false;
        }
        preferTopDown = true;
        enableTopDown(tablePos);
        return true;
    }

    public static void enableTopDown(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !canUseTopDown(mc.player)) {
            return;
        }

        double centerX = tablePos.getX() + 0.5;
        double centerZ = tablePos.getZ() + 0.5;
        double tabletopY = tablePos.getY() + 1.0;

        SeatEntity seat = (SeatEntity) mc.player.getVehicle();
        BlockPos chairPos = seat.getChairPos();
        double dx = centerX - (chairPos.getX() + 0.5);
        double dz = centerZ - (chairPos.getZ() + 0.5);
        double len = Math.hypot(dx, dz);

        float yaw = len > 1e-4
                ? (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0)
                : seat.getYRot();
        double camX = len > 1e-4 ? centerX - (dx / len) * TOP_DOWN_BACK_OFFSET : centerX;
        double camZ = len > 1e-4 ? centerZ - (dz / len) * TOP_DOWN_BACK_OFFSET : centerZ;
        double camY = tabletopY + TOP_DOWN_HEIGHT;

        if (cameraEntity == null || cameraEntity.level() != mc.level) {
            cameraEntity = new TableCameraEntity(mc.level);
        }
        cameraEntity.snapToView(camX, camY, camZ, yaw, TOP_DOWN_PITCH);
        mc.setCameraEntity(cameraEntity);
        topDownActive = true;
        activeTablePos = tablePos.immutable();
    }

    public static void resetCamera() {
        Minecraft mc = Minecraft.getInstance();
        if (cameraEntity != null) {
            if (mc.getCameraEntity() == cameraEntity) {
                mc.setCameraEntity(mc.player);
            }
            cameraEntity.discard();
            cameraEntity = null;
        } else if (topDownActive && mc.player != null && mc.getCameraEntity() != mc.player) {
            mc.setCameraEntity(mc.player);
        }
        topDownActive = false;
        activeTablePos = null;
    }

    public static void onClientTickPost() {
        Minecraft mc = Minecraft.getInstance();
        if (freeLookActive) {
            boolean validFreeLook = mc.level != null
                    && mc.player != null
                    && canUseTopDown(mc.player)
                    && freeLookTablePos != null
                    && mc.level.isLoaded(freeLookTablePos)
                    && mc.level.getBlockState(freeLookTablePos).is(ModBlocks.DURAK_TABLE.get())
                    && mc.player.distanceToSqr(
                            freeLookTablePos.getX() + 0.5,
                            freeLookTablePos.getY() + 0.5,
                            freeLookTablePos.getZ() + 0.5) <= MAX_TABLE_DISTANCE_SQ;
            if (!validFreeLook) {
                cancelFreeLook();
            }
        }
        if (mc.player != null && mc.level != null && mc.player.getVehicle() instanceof SeatEntity seat) {
            BlockPos chairPos = seat.getChairPos();
            BlockPos tablePos = TableChairSlots.findTablePosForChair(mc.level, chairPos);
            if (tablePos != null) {
                if (!wasSeatedOnValidChair || !chairPos.equals(lastSeatedChairPos)) {
                    if (mc.level.getBlockEntity(tablePos) instanceof TableBlockEntity tbe
                            && tbe.getClientRenderState() != null
                            && tbe.getClientRenderState().isMatchActive()
                            && !isTopDownActive()) {
                        aimPlayerAtTable(tablePos);
                    }
                }
                wasSeatedOnValidChair = true;
                lastSeatedChairPos = chairPos.immutable();
            } else {
                wasSeatedOnValidChair = false;
                lastSeatedChairPos = null;
            }
        } else {
            wasSeatedOnValidChair = false;
            lastSeatedChairPos = null;
        }
        if (!topDownActive && cameraEntity == null) {
            return;
        }
        if (mc.level == null || mc.player == null) {
            resetCamera();
            return;
        }
        if (!(mc.screen instanceof TableScreen)) {
            resetCamera();
            return;
        }
        if (!canUseTopDown(mc.player)) {
            resetCamera();
            return;
        }
        if (activeTablePos == null
                || !mc.level.isLoaded(activeTablePos)
                || !mc.level.getBlockState(activeTablePos).is(ModBlocks.DURAK_TABLE.get())) {
            resetCamera();
            return;
        }
        double distSq = mc.player.distanceToSqr(
                activeTablePos.getX() + 0.5,
                activeTablePos.getY() + 0.5,
                activeTablePos.getZ() + 0.5);
        if (distSq > MAX_TABLE_DISTANCE_SQ) {
            resetCamera();
            return;
        }
        if (mc.getCameraEntity() != cameraEntity) {
            resetCamera();
        }
    }

    public static void onLoggingOut() {
        wasSeatedOnValidChair = false;
        lastSeatedChairPos = null;
        cancelFreeLook();
        resetCamera();
    }
}
