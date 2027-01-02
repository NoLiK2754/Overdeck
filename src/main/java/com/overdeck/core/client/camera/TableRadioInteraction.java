package com.overdeck.core.client.camera;

import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.render.TableRadioRenderer;
import com.overdeck.core.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/**
 * Tracks 3D raycast hover state for the tabletop radio from both TableScreen cursor
 * and first-person / free-look player crosshair.
 */
public final class TableRadioInteraction {
    private static final long VISIBLE_TTL_NS = 250_000_000L;
    private static final double MAX_CHECK_DIST_SQ = 64.0D; // 8 blocks (covers 5x3 end-cap chairs)
    private static final Map<BlockPos, Long> VISIBLE_TABLES = new HashMap<>();

    @Nullable
    private static BlockPos hoveredRadioTablePos;

    private TableRadioInteraction() {
    }

    public static void recordVisibleTable(BlockPos tablePos) {
        if (tablePos != null) {
            VISIBLE_TABLES.put(tablePos.immutable(), System.nanoTime());
        }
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

    public static void clearAll() {
        hoveredRadioTablePos = null;
        VISIBLE_TABLES.clear();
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
        boolean hit = TableRadioRenderer.clipRay(tablePos, ray.origin(), end).isPresent();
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
        if (mc.player == null || mc.level == null || VISIBLE_TABLES.isEmpty()) {
            hoveredRadioTablePos = null;
            return;
        }

        long nowNs = System.nanoTime();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getViewVector(1.0F).scale(5.5));

        BlockPos closestTable = null;
        double closestDistSq = Double.MAX_VALUE;

        Iterator<Map.Entry<BlockPos, Long>> it = VISIBLE_TABLES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> entry = it.next();
            if (nowNs - entry.getValue() > VISIBLE_TTL_NS) {
                it.remove();
                continue;
            }
            BlockPos pos = entry.getKey();
            double dx = (pos.getX() + 0.5) - eye.x;
            double dy = (pos.getY() + 1.0) - eye.y;
            double dz = (pos.getZ() + 0.5) - eye.z;
            if (dx * dx + dy * dy + dz * dz > MAX_CHECK_DIST_SQ) {
                continue;
            }
            if (!mc.level.getBlockState(pos).is(ModBlocks.CARD_TABLE.get())) {
                it.remove();
                continue;
            }
            Optional<Vec3> hit = TableRadioRenderer.clipRay(pos, eye, end);
            if (hit.isPresent()) {
                double distSq = hit.get().distanceToSqr(eye);
                if (distSq < closestDistSq) {
                    closestDistSq = distSq;
                    closestTable = pos;
                }
            }
        }
        hoveredRadioTablePos = closestTable;
    }
}
