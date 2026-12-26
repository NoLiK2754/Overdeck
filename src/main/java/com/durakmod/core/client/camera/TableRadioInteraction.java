package com.durakmod.core.client.camera;

import com.durakmod.core.client.TableScreen;
import com.durakmod.core.client.render.TableRadioRenderer;
import com.durakmod.core.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Tracks 3D raycast hover state for the tabletop radio from both TableScreen cursor
 * and first-person / free-look player crosshair.
 */
public final class TableRadioInteraction {
    @Nullable
    private static BlockPos hoveredRadioTablePos;

    private TableRadioInteraction() {
    }

    public static boolean isRadioHovered(BlockPos tablePos) {
        return hoveredRadioTablePos != null && hoveredRadioTablePos.equals(tablePos);
    }

    @Nullable
    public static BlockPos getHoveredRadioTablePos() {
        return hoveredRadioTablePos;
    }

    public static void clear() {
        hoveredRadioTablePos = null;
    }

    public static void updateFromScreenMouse(BlockPos tablePos, double mouseX, double mouseY, boolean blocked) {
        if (blocked) {
            hoveredRadioTablePos = null;
            return;
        }
        TableCameraRaycaster.Ray ray = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (ray == null) {
            hoveredRadioTablePos = null;
            return;
        }
        Vec3 end = ray.origin().add(ray.dir().scale(12.0));
        boolean hit = TableRadioRenderer.getWorldAabb(tablePos).clip(ray.origin(), end).isPresent();
        hoveredRadioTablePos = hit ? tablePos.immutable() : null;
    }

    public static void updateFromPlayerCrosshair() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            if (!(mc.screen instanceof TableScreen)) {
                hoveredRadioTablePos = null;
            }
            return;
        }
        if (mc.player == null || mc.level == null) {
            hoveredRadioTablePos = null;
            return;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getViewVector(1.0F).scale(5.5));
        BlockPos origin = mc.player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        BlockPos closestTable = null;
        double closestDistSq = Double.MAX_VALUE;

        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -6; dz <= 6; dz++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!mc.level.getBlockState(cursor).is(ModBlocks.DURAK_TABLE.get())) {
                        continue;
                    }
                    Optional<Vec3> hit = TableRadioRenderer.getWorldAabb(cursor).clip(eye, end);
                    if (hit.isPresent()) {
                        double distSq = hit.get().distanceToSqr(eye);
                        if (distSq < closestDistSq) {
                            closestDistSq = distSq;
                            closestTable = cursor.immutable();
                        }
                    }
                }
            }
        }
        hoveredRadioTablePos = closestTable;
    }
}
