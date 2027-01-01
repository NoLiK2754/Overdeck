package com.overdeck.core.client.camera;

import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.render.TableChipsRenderer;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.TableSeatRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Tracks 3D raycast hover over tabletop casino chip stacks (both the shared pot and each seat's personal stack)
 * so {@code TableScreen} can display a tooltip with chip ownership and exact amount.
 */
public final class TableChipsInteraction {
    public record HoveredChips(
            BlockPos tablePos,
            boolean isPot,
            int seatIndex,
            @Nullable UUID ownerUuid,
            String ownerName,
            int amount
    ) {
    }

    @Nullable
    private static HoveredChips hovered;

    private TableChipsInteraction() {
    }

    @Nullable
    public static HoveredChips getHovered(BlockPos tablePos) {
        return (hovered != null && hovered.tablePos().equals(tablePos)) ? hovered : null;
    }

    public static boolean isPotHovered(BlockPos tablePos) {
        HoveredChips h = getHovered(tablePos);
        return h != null && h.isPot();
    }

    public static boolean isSeatHovered(BlockPos tablePos, int seatIndex) {
        HoveredChips h = getHovered(tablePos);
        return h != null && !h.isPot() && h.seatIndex() == seatIndex;
    }

    public static void clear() {
        hovered = null;
    }

    public static void updateFromScreenMouse(BlockPos tablePos, double mouseX, double mouseY, boolean blocked) {
        if (blocked || tablePos == null) {
            hovered = null;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe)) {
            hovered = null;
            return;
        }
        TableBettingSnapshot snap = tableBe.getClientBettingSnapshot();
        if (snap == null || !snap.config().enabled()) {
            hovered = null;
            return;
        }
        TableCameraRaycaster.Ray ray = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (ray == null || Math.abs(ray.dir().y) < 1e-5) {
            hovered = null;
            return;
        }
        double planeY = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y + 0.025;
        double t = (planeY - ray.origin().y) / ray.dir().y;
        if (t <= 0.0 || t > 14.0) {
            hovered = null;
            return;
        }
        Vec3 hit = ray.origin().add(ray.dir().scale(t));
        double localX = hit.x - (tablePos.getX() + 0.5);
        double localZ = hit.z - (tablePos.getZ() + 0.5);

        // 1. Check shared pot tray (rotated by client angle)
        double clientRad = Math.toRadians(TableClientTransform.getClientAngleDegrees(tablePos));
        double cos = Math.cos(clientRad);
        double sin = Math.sin(clientRad);
        // PoseStack Axis.YP rotates (x, z) -> (x*cos + z*sin, -x*sin + z*cos)
        double potWorldX = TableChipsRenderer.POT_LOCAL_X * cos + TableChipsRenderer.POT_LOCAL_Z * sin;
        double potWorldZ = -TableChipsRenderer.POT_LOCAL_X * sin + TableChipsRenderer.POT_LOCAL_Z * cos;
        double potDistSq = (localX - potWorldX) * (localX - potWorldX) + (localZ - potWorldZ) * (localZ - potWorldZ);
        if (potDistSq <= 0.175 * 0.175) {
            hovered = new HoveredChips(tablePos.immutable(), true, -1, null, "", snap.currentPot());
            return;
        }

        // 2. Check each seated participant's personal chip cluster directly in front of their chair
        UUID localPlayerUuid = mc.player != null ? mc.player.getUUID() : null;
        List<TableChairSlots.Slot> slots = TableChairSlots.getSlotsForTable(mc.level, tablePos);
        HoveredChips best = null;
        double bestDistSq = 0.22 * 0.22;

        for (TableSeatRegistry.SeatSlot seat : tableBe.getSeatRegistry().getSlotsView()) {
            UUID uid = null;
            String rawName = "";
            if (seat.hasPlayer()) {
                uid = seat.getPlayerUuid();
                rawName = seat.getPlayerName() != null ? seat.getPlayerName() : "";
            } else if (seat.hasBot() && seat.getBot() != null) {
                uid = seat.getBot().uuid();
                rawName = seat.getBot().name();
            }
            if (uid == null) {
                continue;
            }
            int slotIdx = seat.getSeatIndex();
            if (slotIdx < 0 || slotIdx >= slots.size()) {
                continue;
            }
            int balance = snap.balanceFor(uid);
            if (balance <= 0) {
                continue;
            }

            TableChairSlots.Slot chairSlot = slots.get(slotIdx);
            double len = Math.hypot(chairSlot.dx(), chairSlot.dz());
            if (len < 1e-4) continue;
            double sx = (chairSlot.dx() / len) * TableChipsRenderer.PERSONAL_RADIUS;
            double sz = (chairSlot.dz() / len) * TableChipsRenderer.PERSONAL_RADIUS;
            double dSq = (localX - sx) * (localX - sx) + (localZ - sz) * (localZ - sz);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                String displayName = resolveOwnerName(uid, rawName, localPlayerUuid);
                best = new HoveredChips(tablePos.immutable(), false, slotIdx, uid, displayName, balance);
            }
        }
        hovered = best;
    }

    private static String resolveOwnerName(UUID uid, String rawName, @Nullable UUID localPlayerUuid) {
        if (uid.equals(localPlayerUuid)) {
            return Component.translatable("gui.overdeck.bet.you").getString();
        }
        if (BotIdentityRegistry.isBotUuid(uid)) {
            return BotNameLocalizer.localize(uid, rawName.isEmpty() ? "Bot" : rawName);
        }
        if (!rawName.isEmpty()) {
            return rawName;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            var info = mc.getConnection().getPlayerInfo(uid);
            if (info != null && info.getProfile() != null) {
                return info.getProfile().getName();
            }
        }
        return uid.toString().substring(0, 8);
    }
}
