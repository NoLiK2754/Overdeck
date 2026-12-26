package com.durakmod.games.durak.client;

import com.durakmod.core.card.Card;
import com.durakmod.core.client.TableBlockEntityRenderer;
import com.durakmod.core.client.camera.TableCameraManager;
import com.durakmod.core.client.camera.TableCameraRaycaster;
import com.durakmod.core.table.entity.SeatEntity;
import com.durakmod.games.durak.engine.DurakClientSnapshot;
import com.durakmod.games.durak.engine.DurakGamePhase;
import com.durakmod.games.durak.engine.DurakWorldRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

/**
 * Shared client-side bridge between {@link DurakTableView} and {@link DurakWorldRenderer}.
 * Holds exact 3D tabletop layout constants, smooth hover/selection animations, and performs
 * 3D raycast picking directly against the oriented card quads used for rendering.
 */
final class DurakTable3DInteraction {
    static final float PLAY_CARD_W = 0.27F;
    static final float PLAY_CARD_H = 0.39F;
    static final float HAND_CARD_W = 0.25F;
    static final float HAND_CARD_H = 0.36F;

    static final float DECK_X = -1.02F;
    static final float DECK_Z = -0.92F;
    static final float DISCARD_X = 1.04F;
    static final float DISCARD_Z = 0.86F;

    static final float PLAYFIELD_Z_OFFSET = 0.0F;
    static final float SLOT_SPACING_X = 0.48F;
    static final float SLOT_SPACING_Z = 0.56F;
    static final float DEFENSE_OFFSET_X = 0.065F;
    static final float DEFENSE_OFFSET_Z = 0.070F;
    static final float DEFENSE_ROT_DEG = 12.0F;

    static final float HAND_TOPDOWN_Y = 0.88F;
    static final float HAND_TOPDOWN_Z = 0.74F;
    static final float HAND_TOPDOWN_TILT_DEG = 12.0F;
    static final float HAND_TOPDOWN_SCALE = 1.12F;

    static final float HAND_SEATED_Y = 0.14F;
    static final float HAND_SEATED_Z = 1.32F;
    static final float HAND_SEATED_TILT_DEG = 48.0F;
    static final float HAND_SEATED_SCALE = 0.80F;
    static final float HAND_HIDE_OFFSET_Y = -0.58F;

    record HandCardPose(float x, float y, float z, float fanYawDeg, float tiltXDeg, float scale) {
    }

    record SlotPose(float x, float y, float z, float rotYDeg) {
    }

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static DurakClientSnapshot latestSnapshot;
    @Nullable
    private static DurakWorldRenderState lastWorldState;
    private static int selectedCardId = -1;
    private static int hoveredHandCardId = -1;
    private static int hoveredSlotIndex = -1;
    private static boolean hoveredDeck = false;
    private static boolean interactionBlocked = false;

    private static final float[] handHoverLift = new float[Card.TOTAL_CARDS];
    private static final float[] handHoverScale = new float[Card.TOTAL_CARDS];
    private static float deckHoverLift = 0.0F;
    private static float currentHandBaseY = HAND_SEATED_Y;
    private static float currentHandBaseZ = HAND_SEATED_Z;
    private static float currentHandTiltDeg = HAND_SEATED_TILT_DEG;
    private static float currentHandScale = HAND_SEATED_SCALE;
    private static float currentHandHideOffsetY = 0.0F;
    private static long lastAnimTimeNs = 0L;

    private static int bluffCaughtSlot = -1;
    private static long bluffCaughtUntilNs = 0L;

    private DurakTable3DInteraction() {
    }

    static void setActiveTable(@Nullable BlockPos tablePos) {
        activeTablePos = tablePos != null ? tablePos.immutable() : null;
        if (activeTablePos == null) {
            clearState();
        }
    }

    static void clearState() {
        activeTablePos = null;
        latestSnapshot = null;
        lastWorldState = null;
        selectedCardId = -1;
        hoveredHandCardId = -1;
        hoveredSlotIndex = -1;
        hoveredDeck = false;
        interactionBlocked = false;
        bluffCaughtSlot = -1;
        bluffCaughtUntilNs = 0L;
        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            handHoverLift[i] = 0.0F;
            handHoverScale[i] = 1.0F;
        }
        deckHoverLift = 0.0F;
        currentHandHideOffsetY = 0.0F;
    }

    static boolean isActiveTable(BlockPos tablePos) {
        return activeTablePos != null && activeTablePos.equals(tablePos);
    }

    static void setLatestSnapshot(@Nullable DurakClientSnapshot snapshot) {
        latestSnapshot = snapshot;
    }

    @Nullable
    static DurakClientSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    static void setLastWorldState(@Nullable DurakWorldRenderState state) {
        lastWorldState = state;
    }

    static void setSelectedCardId(int cardId) {
        selectedCardId = cardId;
    }

    static int getSelectedCardId() {
        return selectedCardId;
    }

    static int getHoveredHandCardId() {
        return hoveredHandCardId;
    }

    static int getHoveredSlotIndex() {
        return hoveredSlotIndex;
    }

    static boolean isHoveredDeck() {
        return hoveredDeck;
    }

    static void setBluffCaught(int slotIndex, long untilNs) {
        bluffCaughtSlot = slotIndex;
        bluffCaughtUntilNs = untilNs;
    }

    static boolean isBluffFlashActive(long nowNs) {
        return nowNs < bluffCaughtUntilNs;
    }

    static int getBluffCaughtSlot() {
        return bluffCaughtSlot;
    }

    static float getHandHoverScale(int cardId) {
        if (cardId < 0 || cardId >= Card.TOTAL_CARDS) {
            return 1.0F;
        }
        return handHoverScale[cardId];
    }

    static float getDeckHoverLift() {
        return deckHoverLift;
    }

    static float getCurrentHandHideOffsetY() {
        return currentHandHideOffsetY;
    }

    static float resolveViewerAngle(BlockPos tablePos, @Nullable DurakWorldRenderState worldState) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        double tableX = tablePos.getX() + 0.5;
        double tableZ = tablePos.getZ() + 0.5;

        if (player != null && worldState != null) {
            UUID myId = player.getUUID();
            for (DurakWorldRenderState.SeatVisual seat : worldState.seats()) {
                if (myId.equals(seat.playerUuid())) {
                    return seat.angleRad();
                }
            }
        }
        if (player != null && player.getVehicle() instanceof SeatEntity seat) {
            BlockPos chairPos = seat.getChairPos();
            return (float) Math.atan2((chairPos.getZ() + 0.5) - tableZ, (chairPos.getX() + 0.5) - tableX);
        }
        if (player != null) {
            return (float) Math.atan2(player.getZ() - tableZ, player.getX() - tableX);
        }
        return (float) (Math.PI * 0.5);
    }

    static float tableYawRad(float viewerAngle) {
        return (float) (Math.PI * 0.5) - viewerAngle;
    }

    static SlotPose computeSlotPose(int index, int count) {
        int cols = count <= 3 ? count : (count == 4 ? 2 : 3);
        int rows = (count + cols - 1) / cols;
        int row = index / cols;
        int col = index % cols;
        int rowCount = (row == rows - 1) ? (count - row * cols) : cols;

        float sx = (col - (rowCount - 1) * 0.5F) * SLOT_SPACING_X;
        float sz = PLAYFIELD_Z_OFFSET + (row - (rows - 1) * 0.5F) * SLOT_SPACING_Z;
        float organicTilt = (index % 2 == 0) ? -3.5F : 3.5F;
        return new SlotPose(sx, 0.004F + index * 0.0005F, sz, organicTilt);
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        float norm = count <= 1 ? 0.0F : ((float) index / (count - 1)) - 0.5F;
        float maxArcSpan = Math.min(1.56F, 0.24F * Math.max(1, count - 1)) * currentHandScale;
        float lx = norm * maxArcSpan;
        float lz = currentHandBaseZ + norm * norm * 0.14F - index * 0.004F;
        float lift = (cardId >= 0 && cardId < Card.TOTAL_CARDS) ? handHoverLift[cardId] : 0.0F;
        float hoverScale = (cardId >= 0 && cardId < Card.TOTAL_CARDS) ? handHoverScale[cardId] : 1.0F;
        float scale = hoverScale * currentHandScale;
        float ly = currentHandBaseY + index * 0.003F + lift + currentHandHideOffsetY;
        float fanYawDeg = -norm * Math.min(26.0F, Math.max(0.0F, (count - 1) * 5.0F));
        return new HandCardPose(lx, ly, lz, fanYawDeg, currentHandTiltDeg, scale);
    }

    static void advanceAnimations() {
        long now = System.nanoTime();
        float dt = lastAnimTimeNs == 0L ? 0.016F : Mth.clamp((now - lastAnimTimeNs) / 1_000_000_000.0F, 0.001F, 0.1F);
        lastAnimTimeNs = now;
        float alpha = Mth.clamp(dt * 14.0F, 0.05F, 0.6F);

        boolean topDown = TableCameraManager.isTopDownActive();
        float targetY = topDown ? HAND_TOPDOWN_Y : HAND_SEATED_Y;
        float targetZ = topDown ? HAND_TOPDOWN_Z : HAND_SEATED_Z;
        float targetTilt = topDown ? HAND_TOPDOWN_TILT_DEG : HAND_SEATED_TILT_DEG;
        float targetHandScale = topDown ? HAND_TOPDOWN_SCALE : HAND_SEATED_SCALE;
        currentHandBaseY = Mth.lerp(alpha, currentHandBaseY, targetY);
        currentHandBaseZ = Mth.lerp(alpha, currentHandBaseZ, targetZ);
        currentHandTiltDeg = Mth.lerp(alpha, currentHandTiltDeg, targetTilt);
        currentHandScale = Mth.lerp(alpha, currentHandScale, targetHandScale);
        float targetHideY = TableCameraManager.isFreeLookActive() ? HAND_HIDE_OFFSET_Y : 0.0F;
        currentHandHideOffsetY = Mth.lerp(alpha, currentHandHideOffsetY, targetHideY);

        DurakClientSnapshot snap = latestSnapshot;
        boolean allowDeckGlow = snap != null && snap.canDrawFromDeck() && !interactionBlocked;
        float targetDeckLift = (allowDeckGlow && hoveredDeck) ? 0.032F : 0.0F;
        deckHoverLift = Mth.lerp(alpha, deckHoverLift, targetDeckLift);

        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            boolean isSelected = (i == selectedCardId);
            boolean isHovered = (!interactionBlocked && i == hoveredHandCardId);
            float targetLift = isSelected ? 0.115F : (isHovered ? 0.075F : 0.0F);
            float targetScale = isSelected ? 1.15F : (isHovered ? 1.12F : 1.0F);
            handHoverLift[i] = Mth.lerp(alpha, handHoverLift[i], targetLift);
            handHoverScale[i] = Mth.lerp(alpha, handHoverScale[i], targetScale);
        }
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        interactionBlocked = blocked;
        hoveredHandCardId = -1;
        hoveredSlotIndex = -1;
        hoveredDeck = false;

        DurakClientSnapshot snap = latestSnapshot;
        BlockPos tablePos = activeTablePos;
        if (blocked || snap == null || tablePos == null || snap.spectator()
                || !snap.phase().isInMatch() || snap.phase() == DurakGamePhase.PAUSED) {
            return;
        }

        TableCameraRaycaster.Ray ray = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (ray == null) {
            return;
        }

        float viewerAngle = resolveViewerAngle(tablePos, lastWorldState);
        float yawRad = tableYawRad(viewerAngle);
        double tableOriginX = tablePos.getX() + 0.5;
        double tableOriginY = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;
        double tableOriginZ = tablePos.getZ() + 0.5;

        Matrix4f fixedTableMat = new Matrix4f()
                .translate((float) tableOriginX, (float) tableOriginY, (float) tableOriginZ);
        Matrix4f baseMat = new Matrix4f(fixedTableMat)
                .rotateY(yawRad);

        // 1. Test 3D hand cards (foreground priority; closest hit wins)
        List<Card> hand = snap.myHand();
        double bestHandT = Double.MAX_VALUE;
        int bestHandId = -1;
        for (int i = 0; i < hand.size(); i++) {
            Card card = hand.get(i);
            int cardId = card.getId();
            HandCardPose pose = computeHandCardPose(i, hand.size(), cardId);
            Matrix4f cardMat = new Matrix4f(baseMat)
                    .translate(pose.x, pose.y, pose.z)
                    .rotateY((float) Math.toRadians(pose.fanYawDeg))
                    .rotateX((float) Math.toRadians(pose.tiltXDeg));

            double t = hitTestQuad(ray, cardMat, HAND_CARD_W * pose.scale * 0.5, HAND_CARD_H * pose.scale * 0.5);
            if (t > 0.0 && t < bestHandT) {
                bestHandT = t;
                bestHandId = cardId;
            }
        }
        if (bestHandId >= 0) {
            hoveredHandCardId = bestHandId;
            return;
        }

        // 2. Test 3D deck when drawing (fixed world table coordinates)
        if (snap.canDrawFromDeck()) {
            Matrix4f deckMat = new Matrix4f(fixedTableMat)
                    .translate(DECK_X + 0.05F, 0.018F, DECK_Z);
            double deckT = hitTestQuad(ray, deckMat, PLAY_CARD_W * 0.85, PLAY_CARD_H * 0.65);
            if (deckT > 0.0) {
                hoveredDeck = true;
                return;
            }
        }

        // 3. Test 3D table slots (attack + offset defense bounds)
        List<DurakClientSnapshot.TableSlotView> slots = snap.tableSlots();
        double bestSlotT = Double.MAX_VALUE;
        int bestSlotIdx = -1;
        for (int i = 0; i < slots.size(); i++) {
            DurakClientSnapshot.TableSlotView slot = slots.get(i);
            SlotPose pose = computeSlotPose(i, slots.size());
            Matrix4f atkMat = new Matrix4f(baseMat)
                    .translate(pose.x, pose.y, pose.z)
                    .rotateY((float) Math.toRadians(pose.rotYDeg));
            double t = hitTestQuad(ray, atkMat, PLAY_CARD_W * 0.52, PLAY_CARD_H * 0.52);
            if (slot.defenseCard() != null) {
                Matrix4f defMat = new Matrix4f(baseMat)
                        .translate(pose.x + DEFENSE_OFFSET_X, pose.y + 0.008F, pose.z + DEFENSE_OFFSET_Z)
                        .rotateY((float) Math.toRadians(pose.rotYDeg + DEFENSE_ROT_DEG));
                double td = hitTestQuad(ray, defMat, PLAY_CARD_W * 0.52, PLAY_CARD_H * 0.52);
                if (td > 0.0 && (t < 0.0 || td < t)) {
                    t = td;
                }
            }
            if (t > 0.0 && t < bestSlotT) {
                bestSlotT = t;
                bestSlotIdx = i;
            }
        }
        hoveredSlotIndex = bestSlotIdx;
    }

    private static double hitTestQuad(TableCameraRaycaster.Ray ray, Matrix4f mat, double halfW, double halfH) {
        Vector3f c = mat.transformPosition(new Vector3f(0.0F, 0.0F, 0.0F));
        Vector3f u = mat.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).normalize();
        Vector3f v = mat.transformDirection(new Vector3f(0.0F, 0.0F, 1.0F)).normalize();
        Vector3f n = mat.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
        return TableCameraRaycaster.intersectOrientedQuad(
                ray,
                new Vec3(c.x, c.y, c.z),
                new Vec3(u.x, u.y, u.z),
                new Vec3(v.x, v.y, v.z),
                new Vec3(n.x, n.y, n.z),
                halfW,
                halfH
        );
    }
}
