package com.overdeck.core.client.camera;

import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.registry.ModBlocks;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.entity.SeatEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Manages the hybrid first-person / top-down camera for {@link TableScreen}.
 * Remembers the player's preferred view for the session and enforces strict failsafes
 * so the camera can never get stuck above a table.
 */
public final class TableCameraManager {
    public static final double TOP_DOWN_HEIGHT = 1.68;
    public static final double TOP_DOWN_ENDCAP_HEIGHT = 1.90;
    public static final double MIN_TOP_DOWN_HEIGHT = 1.10;
    public static final double BASE_TOP_DOWN_FOV = 98.0;
    public static final double ZOOMED_TOP_DOWN_FOV = 68.0;
    public static final double SEATED_POV_HEIGHT = 1.46;
    public static final double SEATED_POV_ENDCAP_HEIGHT = 1.68;
    public static final double SEATED_POV_Z = 1.70;
    public static final double SEATED_POV_ENDCAP_Z = 2.66;
    public static final double SEATED_POV_TARGET_Z = -0.04;
    public static final double SEATED_POV_ENDCAP_TARGET_Z = 0.12;
    public static final double SEATED_POV_FOV = 76.0;
    public static final double MIN_ZOOM = 0.0;
    public static final double MAX_ZOOM = 1.0;
    private static final double ZOOM_STEP = 0.14;
    private static final double MAX_PAN_RADIUS = 1.15;
    private static final double EDGE_ZONE_FRACTION = 0.10;
    private static final double EDGE_PAN_SPEED = 1.35;
    private static final double SEATED_LOOK_EDGE_FRACTION = 0.14;
    private static final double SEATED_LOOK_YAW_SPEED_DEG = 95.0;
    private static final double SEATED_LOOK_PITCH_SPEED_DEG = 68.0;
    private static final double SEATED_LOOK_MAX_YAW_DEG = 72.0;
    private static final double SEATED_LOOK_MIN_PITCH_OFFSET_DEG = -48.0;
    private static final double SEATED_LOOK_MAX_PITCH_OFFSET_DEG = 24.0;
    public static final float TOP_DOWN_PITCH = 85.0F;
    public static final double TOP_DOWN_BACK_OFFSET = 0.16;
    public static final double MAX_TABLE_DISTANCE = 7.5;
    private static final double MAX_TABLE_DISTANCE_SQ = MAX_TABLE_DISTANCE * MAX_TABLE_DISTANCE;

    private enum CameraMode {
        NONE,
        SEATED_POV,
        TOP_DOWN
    }

    private static boolean preferTopDown = false;
    private static CameraMode activeMode = CameraMode.NONE;
    private static boolean freeLookActive = false;
    private static double targetZoom = 0.0;
    private static double currentZoom = 0.0;
    private static double targetPanX = 0.0;
    private static double currentPanX = 0.0;
    private static double targetPanZ = 0.0;
    private static double currentPanZ = 0.0;
    private static double lastCursorX = 0.0;
    private static double lastCursorY = 0.0;
    private static int lastScreenW = 0;
    private static int lastScreenH = 0;
    private static boolean allowEdgePan = false;
    private static long lastFrameTimeNs = 0L;
    private static double seatedLocalCamX = 0.0;
    private static double seatedLocalCamY = SEATED_POV_HEIGHT;
    private static double seatedLocalCamZ = SEATED_POV_Z;
    private static double seatedLocalTargetX = 0.0;
    private static double seatedLocalTargetZ = SEATED_POV_TARGET_Z;
    private static double targetSeatedYawOffset = 0.0;
    private static double currentSeatedYawOffset = 0.0;
    private static double targetSeatedPitchOffset = 0.0;
    private static double currentSeatedPitchOffset = 0.0;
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
        if (isTableCameraActive()) {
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
        double dy = (tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y) - eye.y;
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

    public static boolean isWithinTableRange(@Nullable Player player, @Nullable BlockPos tablePos) {
        if (player == null || tablePos == null) {
            return false;
        }
        return player.distanceToSqr(
                tablePos.getX() + 0.5,
                tablePos.getY() + 0.5,
                tablePos.getZ() + 0.5) <= MAX_TABLE_DISTANCE_SQ;
    }

    public static boolean canUseTopDown(@Nullable Player player) {
        return player != null
                && player.isAlive()
                && player.isPassenger()
                && player.getVehicle() instanceof SeatEntity;
    }

    public static boolean canUseTopDown(@Nullable Player player, @Nullable BlockPos tablePos) {
        if (player == null || !player.isAlive()) {
            return false;
        }
        if (canUseTopDown(player)) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        return tablePos != null
                && mc.level != null
                && mc.level.isLoaded(tablePos)
                && mc.level.getBlockState(tablePos).is(ModBlocks.CARD_TABLE.get())
                && mc.screen instanceof TableScreen screen
                && screen.getMenu().getTablePos().equals(tablePos)
                && isWithinTableRange(player, tablePos);
    }

    public static boolean canUseSeatedPov(@Nullable Player player, @Nullable BlockPos tablePos) {
        if (player == null || !player.isAlive() || tablePos == null || player.level() == null) {
            return false;
        }
        return player.isPassenger()
                && player.getVehicle() instanceof SeatEntity seat
                && TableChairSlots.isValidSlotForTable(player.level(), tablePos, seat.getChairPos());
    }

    public static boolean isTopDownActive() {
        return activeMode == CameraMode.TOP_DOWN && cameraEntity != null;
    }

    public static boolean isSeatedPovActive() {
        return activeMode == CameraMode.SEATED_POV && cameraEntity != null;
    }

    public static boolean isTableCameraActive() {
        return activeMode != CameraMode.NONE && cameraEntity != null;
    }

    public static boolean isTopDownActiveForTable(@Nullable BlockPos tablePos) {
        return isTopDownActive() && tablePos != null && tablePos.equals(activeTablePos);
    }

    public static boolean isSeatedPovActiveForTable(@Nullable BlockPos tablePos) {
        return isSeatedPovActive() && tablePos != null && tablePos.equals(activeTablePos);
    }

    public static Vec3 getSeatedPovLocalCameraPos() {
        return new Vec3(seatedLocalCamX, seatedLocalCamY, seatedLocalCamZ);
    }

    public static Vec3 getSeatedPovLocalTargetPos() {
        return new Vec3(seatedLocalTargetX, 0.0, seatedLocalTargetZ);
    }

    public static void onTableScreenOpened(BlockPos tablePos) {
        onTableScreenOpened(tablePos, false);
    }

    public static void onTableScreenOpened(BlockPos tablePos, boolean allowMatchCameraNow) {
        cancelFreeLook();
        activeTablePos = tablePos.immutable();
        Player player = Minecraft.getInstance().player;
        if (allowMatchCameraNow) {
            if (preferTopDown && canUseTopDown(player, tablePos)) {
                enableTopDown(tablePos);
                return;
            }
            if (canUseSeatedPov(player, tablePos)) {
                enableSeatedPov(tablePos);
                return;
            }
        }
        resetCamera();
        if (canUseSeatedPov(player, tablePos)) {
            aimPlayerAtTable(tablePos);
        }
    }

    public static void ensureMatchCamera(BlockPos tablePos) {
        if (freeLookActive) {
            return;
        }
        if (isTableCameraActive() && tablePos.equals(activeTablePos)) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (preferTopDown && canUseTopDown(player, tablePos)) {
            enableTopDown(tablePos);
        } else if (canUseSeatedPov(player, tablePos)) {
            enableSeatedPov(tablePos);
        }
    }

    public static void resetZoomAndPan() {
        targetZoom = 0.0;
        currentZoom = 0.0;
        targetPanX = 0.0;
        currentPanX = 0.0;
        targetPanZ = 0.0;
        currentPanZ = 0.0;
        targetSeatedYawOffset = 0.0;
        currentSeatedYawOffset = 0.0;
        targetSeatedPitchOffset = 0.0;
        currentSeatedPitchOffset = 0.0;
        allowEdgePan = false;
        lastFrameTimeNs = 0L;
        if (isTopDownActive() && activeTablePos != null) {
            applyTopDownTransform(activeTablePos);
        } else if (isSeatedPovActive() && activeTablePos != null) {
            applySeatedPovTransform(activeTablePos);
        }
    }

    public static void onMouseScroll(double scrollDeltaY) {
        if (!isTopDownActive() || Math.abs(scrollDeltaY) < 1e-6) {
            return;
        }
        targetZoom = Mth.clamp(targetZoom + scrollDeltaY * ZOOM_STEP, MIN_ZOOM, MAX_ZOOM);
        double allowedPan = MAX_PAN_RADIUS * targetZoom;
        targetPanX = Mth.clamp(targetPanX, -allowedPan, allowedPan);
        targetPanZ = Mth.clamp(targetPanZ, -allowedPan, allowedPan);
    }

    public static void setScreenCursorState(double mouseX, double mouseY, int screenW, int screenH, boolean canEdgePan) {
        lastCursorX = mouseX;
        lastCursorY = mouseY;
        lastScreenW = screenW;
        lastScreenH = screenH;
        allowEdgePan = canEdgePan;
    }

    public static double getTopDownBaseHeight(@Nullable BlockPos tablePos) {
        if (tablePos == null) {
            return TOP_DOWN_HEIGHT;
        }
        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        return TableClientTransform.isEndCapView(tablePos, clientAngle)
                ? TOP_DOWN_ENDCAP_HEIGHT
                : TOP_DOWN_HEIGHT;
    }

    public static double getTopDownFov() {
        return Mth.lerp(currentZoom, BASE_TOP_DOWN_FOV, ZOOMED_TOP_DOWN_FOV);
    }

    public static void onRenderFrame() {
        if (activeMode == CameraMode.NONE || activeTablePos == null || cameraEntity == null) {
            lastFrameTimeNs = 0L;
            return;
        }
        long now = System.nanoTime();
        double dt = lastFrameTimeNs == 0L ? 0.016 : Mth.clamp((now - lastFrameTimeNs) / 1_000_000_000.0, 0.001, 0.05);
        lastFrameTimeNs = now;

        if (activeMode == CameraMode.SEATED_POV) {
            updateSeatedHeadLook(dt);
            applySeatedPovTransform(activeTablePos);
            return;
        }

        if (allowEdgePan && currentZoom > 0.02 && lastScreenW > 0 && lastScreenH > 0) {
            double edgeW = lastScreenW * EDGE_ZONE_FRACTION;
            double edgeH = lastScreenH * EDGE_ZONE_FRACTION;
            double panDirX = 0.0;
            double panDirZ = 0.0;
            if (edgeW > 1e-4) {
                if (lastCursorX >= 0.0 && lastCursorX < edgeW) {
                    panDirX = -Mth.clamp((edgeW - lastCursorX) / edgeW, 0.0, 1.0);
                } else if (lastCursorX <= lastScreenW && lastCursorX > lastScreenW - edgeW) {
                    panDirX = Mth.clamp((lastCursorX - (lastScreenW - edgeW)) / edgeW, 0.0, 1.0);
                }
            }
            if (edgeH > 1e-4) {
                if (lastCursorY >= 0.0 && lastCursorY < edgeH) {
                    panDirZ = -Mth.clamp((edgeH - lastCursorY) / edgeH, 0.0, 1.0);
                } else if (lastCursorY <= lastScreenH && lastCursorY > lastScreenH - edgeH) {
                    panDirZ = Mth.clamp((lastCursorY - (lastScreenH - edgeH)) / edgeH, 0.0, 1.0);
                }
            }
            if (panDirX != 0.0 || panDirZ != 0.0) {
                double speed = EDGE_PAN_SPEED * currentZoom * dt;
                targetPanX += panDirX * speed;
                targetPanZ += panDirZ * speed;
            }
        }

        double alpha = Mth.clamp(dt * 12.0, 0.04, 0.55);
        currentZoom = Mth.lerp(alpha, currentZoom, targetZoom);

        double allowedPan = MAX_PAN_RADIUS * currentZoom;
        targetPanX = Mth.clamp(targetPanX, -allowedPan, allowedPan);
        targetPanZ = Mth.clamp(targetPanZ, -allowedPan, allowedPan);
        currentPanX = Mth.lerp(alpha, currentPanX, targetPanX);
        currentPanZ = Mth.lerp(alpha, currentPanZ, targetPanZ);
        if (currentZoom < 0.005) {
            currentPanX = Mth.clamp(currentPanX, -allowedPan - 1e-4, allowedPan + 1e-4);
            currentPanZ = Mth.clamp(currentPanZ, -allowedPan - 1e-4, allowedPan + 1e-4);
        }

        applyTopDownTransform(activeTablePos);
    }

    private static void updateSeatedHeadLook(double dt) {
        if (!LocalHand3DController.isManualHandTucked()) {
            targetSeatedYawOffset = 0.0;
            targetSeatedPitchOffset = 0.0;
        } else if (allowEdgePan && lastScreenW > 0 && lastScreenH > 0) {
            double edgeW = lastScreenW * SEATED_LOOK_EDGE_FRACTION;
            double edgeH = lastScreenH * SEATED_LOOK_EDGE_FRACTION;
            double yawDir = 0.0;
            double pitchDir = 0.0;
            if (edgeW > 1e-4) {
                if (lastCursorX >= 0.0 && lastCursorX < edgeW) {
                    double t = Mth.clamp((edgeW - lastCursorX) / edgeW, 0.0, 1.0);
                    yawDir = -t * (0.4 + 0.6 * t);
                } else if (lastCursorX <= lastScreenW && lastCursorX > lastScreenW - edgeW) {
                    double t = Mth.clamp((lastCursorX - (lastScreenW - edgeW)) / edgeW, 0.0, 1.0);
                    yawDir = t * (0.4 + 0.6 * t);
                }
            }
            if (edgeH > 1e-4) {
                if (lastCursorY >= 0.0 && lastCursorY < edgeH) {
                    double t = Mth.clamp((edgeH - lastCursorY) / edgeH, 0.0, 1.0);
                    pitchDir = -t * (0.4 + 0.6 * t);
                } else if (lastCursorY <= lastScreenH && lastCursorY > lastScreenH - edgeH) {
                    double t = Mth.clamp((lastCursorY - (lastScreenH - edgeH)) / edgeH, 0.0, 1.0);
                    pitchDir = t * (0.4 + 0.6 * t);
                }
            }
            if (yawDir != 0.0) {
                targetSeatedYawOffset = Mth.clamp(
                        targetSeatedYawOffset + yawDir * SEATED_LOOK_YAW_SPEED_DEG * dt,
                        -SEATED_LOOK_MAX_YAW_DEG, SEATED_LOOK_MAX_YAW_DEG);
            }
            if (pitchDir != 0.0) {
                targetSeatedPitchOffset = Mth.clamp(
                        targetSeatedPitchOffset + pitchDir * SEATED_LOOK_PITCH_SPEED_DEG * dt,
                        SEATED_LOOK_MIN_PITCH_OFFSET_DEG, SEATED_LOOK_MAX_PITCH_OFFSET_DEG);
            }
        }

        double alpha = Mth.clamp(dt * 12.0, 0.05, 0.55);
        currentSeatedYawOffset = Mth.lerp(alpha, currentSeatedYawOffset, targetSeatedYawOffset);
        currentSeatedPitchOffset = Mth.lerp(alpha, currentSeatedPitchOffset, targetSeatedPitchOffset);
        if (Math.abs(currentSeatedYawOffset) < 0.02 && targetSeatedYawOffset == 0.0) {
            currentSeatedYawOffset = 0.0;
        }
        if (Math.abs(currentSeatedPitchOffset) < 0.02 && targetSeatedPitchOffset == 0.0) {
            currentSeatedPitchOffset = 0.0;
        }
    }

    private static void applyTopDownTransform(BlockPos tablePos) {
        if (cameraEntity == null) {
            return;
        }
        double centerX = tablePos.getX() + 0.5;
        double centerZ = tablePos.getZ() + 0.5;
        double tabletopY = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;

        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        float yaw = TableClientTransform.topDownCameraYaw(clientAngle);
        Vec3 localOffset = new Vec3(currentPanX, 0.0, TOP_DOWN_BACK_OFFSET + currentPanZ);
        Vec3 worldOffset = TableClientTransform.rotateY(localOffset, clientAngle);
        double baseHeight = TableClientTransform.isEndCapView(tablePos, clientAngle)
                ? TOP_DOWN_ENDCAP_HEIGHT
                : TOP_DOWN_HEIGHT;
        double camY = tabletopY + Mth.lerp(currentZoom, baseHeight, MIN_TOP_DOWN_HEIGHT);

        cameraEntity.snapToView(centerX + worldOffset.x, camY, centerZ + worldOffset.z, yaw, TOP_DOWN_PITCH);
    }

    private static void applySeatedPovTransform(BlockPos tablePos) {
        if (cameraEntity == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        boolean endCap = TableClientTransform.isEndCapView(tablePos, clientAngle);
        Vec3 chairLocal = TableClientTransform.getSeatedChairLocalOffset(tablePos, clientAngle);

        // On long sides, shift camera gently toward the player's physical seat (+/-0.55) so their
        // 3D hand stays cleanly on their side away from their long-side neighbor while keeping the
        // central playfield framed. On end-caps, pull back and lift slightly for the 5-block depth.
        double localCamX = (!endCap && chairLocal != null)
                ? Mth.clamp(chairLocal.x * 0.55, -0.60, 0.60)
                : 0.0;
        double localCamY = endCap ? SEATED_POV_ENDCAP_HEIGHT : SEATED_POV_HEIGHT;
        double localCamZ = endCap ? SEATED_POV_ENDCAP_Z : SEATED_POV_Z;
        double localTargetX = localCamX * 0.25;
        double localTargetZ = endCap ? SEATED_POV_ENDCAP_TARGET_Z : SEATED_POV_TARGET_Z;

        Vec3 worldCam = TableClientTransform.localToWorld(tablePos, new Vec3(localCamX, localCamY, localCamZ), clientAngle);
        if (mc.level != null) {
            BlockPos ceilingCheck = BlockPos.containing(worldCam.x, worldCam.y + 0.14, worldCam.z);
            if (mc.level.getBlockState(ceilingCheck).isSuffocating(mc.level, ceilingCheck)) {
                double tabletopY = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;
                double clampedY = Math.max(tabletopY + 0.85, ceilingCheck.getY() - 0.16);
                localCamY = clampedY - tabletopY;
                worldCam = new Vec3(worldCam.x, clampedY, worldCam.z);
            }
        }
        Vec3 worldTarget = TableClientTransform.localToWorld(tablePos, new Vec3(localTargetX, 0.0, localTargetZ), clientAngle);

        seatedLocalCamX = localCamX;
        seatedLocalCamY = localCamY;
        seatedLocalCamZ = localCamZ;
        seatedLocalTargetX = localTargetX;
        seatedLocalTargetZ = localTargetZ;

        double dx = worldTarget.x - worldCam.x;
        double dy = worldTarget.y - worldCam.y;
        double dz = worldTarget.z - worldCam.z;
        double horiz = Math.hypot(dx, dz);
        float baseYaw = horiz > 1e-4
                ? (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0)
                : TableClientTransform.topDownCameraYaw(clientAngle);
        float basePitch = horiz > 1e-4
                ? (float) (-Math.toDegrees(Math.atan2(dy, horiz)))
                : 41.0F;

        float finalYaw = baseYaw + (float) currentSeatedYawOffset;
        float finalPitch = Mth.clamp(basePitch + (float) currentSeatedPitchOffset, -35.0F, 82.0F);
        cameraEntity.snapToView(worldCam.x, worldCam.y, worldCam.z, finalYaw, finalPitch);
    }

    public static boolean toggleCamera(BlockPos tablePos) {
        Player player = Minecraft.getInstance().player;
        if (isTopDownActive()) {
            preferTopDown = false;
            if (canUseSeatedPov(player, tablePos)) {
                enableSeatedPov(tablePos);
            } else {
                resetCamera();
            }
            return false;
        }
        if (!canUseTopDown(player, tablePos)) {
            return false;
        }
        preferTopDown = true;
        enableTopDown(tablePos);
        return true;
    }

    public static void enableSeatedPov(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !canUseSeatedPov(mc.player, tablePos)) {
            return;
        }

        resetZoomAndPan();
        if (cameraEntity == null || cameraEntity.level() != mc.level) {
            cameraEntity = new TableCameraEntity(mc.level);
        }
        activeTablePos = tablePos.immutable();
        activeMode = CameraMode.SEATED_POV;
        applySeatedPovTransform(tablePos);
        mc.setCameraEntity(cameraEntity);
    }

    public static void enableTopDown(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !canUseTopDown(mc.player, tablePos)) {
            return;
        }

        resetZoomAndPan();
        if (cameraEntity == null || cameraEntity.level() != mc.level) {
            cameraEntity = new TableCameraEntity(mc.level);
        }
        activeTablePos = tablePos.immutable();
        activeMode = CameraMode.TOP_DOWN;
        applyTopDownTransform(tablePos);
        mc.setCameraEntity(cameraEntity);
    }

    public static void resetCamera() {
        Minecraft mc = Minecraft.getInstance();
        if (cameraEntity != null) {
            if (mc.getCameraEntity() == cameraEntity) {
                mc.setCameraEntity(mc.player);
            }
            cameraEntity.discard();
            cameraEntity = null;
        } else if (activeMode != CameraMode.NONE && mc.player != null && mc.getCameraEntity() != mc.player) {
            mc.setCameraEntity(mc.player);
        }
        activeMode = CameraMode.NONE;
        activeTablePos = null;
        resetZoomAndPan();
    }

    public static void onClientTickPost() {
        Minecraft mc = Minecraft.getInstance();
        if (freeLookActive) {
            boolean validFreeLook = mc.level != null
                    && mc.player != null
                    && canUseTopDown(mc.player)
                    && freeLookTablePos != null
                    && mc.level.isLoaded(freeLookTablePos)
                    && mc.level.getBlockState(freeLookTablePos).is(ModBlocks.CARD_TABLE.get())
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
                    if (!isTableCameraActive()) {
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
        if (activeMode == CameraMode.NONE && cameraEntity == null) {
            return;
        }
        if (mc.level == null || mc.player == null) {
            resetCamera();
            return;
        }
        if (!(mc.screen instanceof TableScreen screen)
                || activeTablePos == null
                || !screen.getMenu().getTablePos().equals(activeTablePos)) {
            resetCamera();
            return;
        }
        if (activeMode == CameraMode.SEATED_POV && !canUseSeatedPov(mc.player, activeTablePos)) {
            resetCamera();
            return;
        }
        if (activeMode == CameraMode.TOP_DOWN && !canUseTopDown(mc.player, activeTablePos)) {
            resetCamera();
            return;
        }
        if (activeTablePos == null
                || !mc.level.isLoaded(activeTablePos)
                || !mc.level.getBlockState(activeTablePos).is(ModBlocks.CARD_TABLE.get())) {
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
