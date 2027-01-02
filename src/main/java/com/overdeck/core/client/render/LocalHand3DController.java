package com.overdeck.core.client.render;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.HandOrderState;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.util.TableSeatLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Reusable 3D local-hand controller shared across card games.
 * Manages manual hand ordering/drag-sort, smooth camera-relative fan positioning,
 * per-card hover/select/spread animations, and 3D raycast picking for the hand and sort button.
 */
public final class LocalHand3DController {

    public static final float HAND_CARD_W = 0.25F;
    public static final float HAND_CARD_H = 0.36F;

    public static final float HAND_TOPDOWN_CAM_DIST = 0.78F;
    public static final float HAND_TOPDOWN_Z = 0.56F;
    public static final float HAND_TOPDOWN_TWOROW_Z = 0.62F;
    public static final float HAND_TOPDOWN_TILT_DEG = 12.0F;
    public static final float HAND_TOPDOWN_SCALE = 1.00F;
    public static final float HAND_TOPDOWN_TWOROW_SCALE = 0.88F;

    public static final float HAND_SEATED_Y = 0.14F;
    public static final float HAND_SEATED_Z = 1.32F;
    public static final float HAND_SEATED_TILT_DEG = 48.0F;
    public static final float HAND_SEATED_SCALE = 0.80F;
    public static final float HAND_SEATED_POV_DIST = 1.02F;
    public static final float HAND_SEATED_POV_TWOROW_DIST = 1.06F;
    public static final float HAND_SEATED_POV_DOWN_OFFSET = 0.39F;
    public static final float HAND_SEATED_POV_TWOROW_DOWN_OFFSET = 0.36F;
    public static final float HAND_SEATED_POV_SCALE = 0.78F;
    public static final float HAND_SEATED_POV_TWOROW_SCALE = 0.68F;
    public static final float HAND_HIDE_OFFSET_Y = -0.58F;

    private static final float HAND_TUCK_TOPDOWN_Z = 0.42F;
    private static final float HAND_TUCK_TOPDOWN_TWOROW_Z = 0.44F;
    private static final float HAND_TUCK_TOPDOWN_Y = -0.04F;
    private static final float HAND_TUCK_SEATED_Y = -0.24F;
    private static final float HAND_TUCK_SEATED_TILT_DELTA = 14.0F;
    private static final float HAND_TUCK_SEATED_POV_DOWN_DELTA = 0.56F;

    private static boolean manualHandTucked = false;

    public static boolean isManualHandTucked() {
        return manualHandTucked;
    }

    public static boolean toggleManualHandTucked() {
        manualHandTucked = !manualHandTucked;
        return manualHandTucked;
    }

    public static void resetManualHandTucked() {
        manualHandTucked = false;
    }

    private static final float ANIM_SPEED = 14.0F;
    private static final float LIFT_SELECTED = 0.115F;
    private static final float LIFT_HOVERED = 0.085F;
    private static final float POP_SELECTED = 0.055F;
    private static final float POP_HOVERED = 0.050F;
    private static final float SCALE_SELECTED = 1.15F;
    private static final float SCALE_HOVERED = 1.12F;

    public enum SeatedOffsetMode {
        /** Durak style: places hand at fixed distance from the table rim toward the chair. */
        RIM_OFFSET,
        /** Queen of Spades style: places hand at 62% of chair radius (clamped to 1.36). */
        FRACTIONAL_RADIUS
    }

    private final SeatedOffsetMode seatedOffsetMode;
    private final boolean hideInFreeLook;
    private final HandOrderState handOrder = new HandOrderState();
    @Nullable
    private BlockPos orderTablePos;

    private final float[] handHoverLift = new float[Card.TOTAL_CARDS];
    private final float[] handHoverScale = new float[Card.TOTAL_CARDS];
    private final float[] handSpreadX = new float[Card.TOTAL_CARDS];
    private final float[] handFrontPop = new float[Card.TOTAL_CARDS];
    private final int[] handIndexByCardId = new int[Card.TOTAL_CARDS];

    private float currentHandBaseX = 0.0F;
    private float currentHandBaseY = HAND_SEATED_Y;
    private float currentHandBaseZ = HAND_SEATED_Z;
    private float currentHandBaseYawDeg = 0.0F;
    private float currentHandTiltDeg = HAND_SEATED_TILT_DEG;
    private float currentHandScale = HAND_SEATED_SCALE;
    private float currentHandHideOffsetY = 0.0F;
    private float currentHandTuck = 0.0F;
    private long lastAnimTimeNs = 0L;

    public LocalHand3DController(SeatedOffsetMode seatedOffsetMode, boolean hideInFreeLook) {
        this.seatedOffsetMode = seatedOffsetMode;
        this.hideInFreeLook = hideInFreeLook;
        Arrays.fill(handHoverScale, 1.0F);
    }

    /**
     * Updates the table associated with the preserved hand order.
     * Switching to a different table resets the custom card order; reopening the same table preserves it.
     */
    public void onActiveTableChanged(@Nullable BlockPos tablePos) {
        if (tablePos == null) {
            return;
        }
        if (orderTablePos == null || !orderTablePos.equals(tablePos)) {
            handOrder.reset();
            orderTablePos = tablePos.immutable();
        }
        resetHideOffset();
    }

    /**
     * Clears transient hover/animation/drag state when the table screen closes or hides,
     * while preserving the player's custom card order for the current round.
     */
    public void clearViewState() {
        handOrder.setSortModeActive(false);
        Arrays.fill(handHoverLift, 0.0F);
        Arrays.fill(handHoverScale, 1.0F);
        Arrays.fill(handSpreadX, 0.0F);
        Arrays.fill(handFrontPop, 0.0F);
        currentHandBaseX = 0.0F;
        currentHandBaseYawDeg = 0.0F;
        currentHandHideOffsetY = 0.0F;
        currentHandTuck = 0.0F;
    }

    /**
     * Full reset including custom card order (used on logout or client level unload).
     */
    public void clearState() {
        clearViewState();
        handOrder.reset();
        orderTablePos = null;
    }

    public void resetHideOffset() {
        currentHandHideOffsetY = 0.0F;
    }

    public void resetOrder() {
        handOrder.reset();
    }

    public List<Card> syncAndOrder(@Nullable List<Card> rawHand) {
        if (rawHand == null || rawHand.isEmpty()) {
            handOrder.setSortModeActive(false);
            return handOrder.syncAndOrder(List.of());
        }
        List<Card> ordered = handOrder.syncAndOrder(rawHand);
        if (ordered.size() <= 1) {
            handOrder.setSortModeActive(false);
        }
        return ordered;
    }

    public boolean isSortModeActive() {
        return handOrder.isSortModeActive();
    }

    public boolean toggleSortMode() {
        return handOrder.toggleSortMode();
    }

    public void setSortModeActive(boolean active) {
        handOrder.setSortModeActive(active);
    }

    public boolean isDragging() {
        return handOrder.isDragging();
    }

    public int getDraggingCardId() {
        return handOrder.getDraggingCardId();
    }

    public boolean beginDrag(int cardId) {
        return handOrder.beginDrag(cardId);
    }

    public boolean dragOver(int targetCardId) {
        return handOrder.dragOver(targetCardId);
    }

    public void endDrag() {
        handOrder.endDrag();
    }

    public void autoSort(@Nullable List<Card> rawHand, @Nullable Suit trumpSuit) {
        if (rawHand != null) {
            handOrder.setSortModeActive(false);
            handOrder.autoSort(rawHand, trumpSuit);
        }
    }

    public void randomShuffle(@Nullable List<Card> rawHand) {
        if (rawHand != null) {
            handOrder.setSortModeActive(false);
            handOrder.randomShuffle(rawHand);
        }
    }

    public HandSortButton3D.ButtonPose computeSortButtonPose(int handCount) {
        return HandSortButton3D.computePose(
                handCount, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                currentHandHideOffsetY);
    }

    public HandFanLayout.CardPose computeCardPose(int index, int count, int cardId) {
        boolean valid = cardId >= 0 && cardId < Card.TOTAL_CARDS;
        float lift = valid ? handHoverLift[cardId] : 0.0F;
        float frontPop = valid ? handFrontPop[cardId] : 0.0F;
        float spreadX = valid ? handSpreadX[cardId] : 0.0F;
        float hoverScale = valid ? handHoverScale[cardId] : 1.0F;
        return HandFanLayout.computeCardPose(
                index, count, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                currentHandHideOffsetY, lift, frontPop, spreadX, hoverScale);
    }

    public HandFanLayout.CardPose computeBaseCardPose(int index, int count) {
        return HandFanLayout.computeCardPose(
                index, count, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                currentHandHideOffsetY, 0.0F, 0.0F, 0.0F, 1.0F);
    }

    /**
     * Advances hand fan base pose and per-card hover/select/spread animations.
     *
     * @return the clamped interpolation factor {@code alpha} for callers to reuse on game-specific animations.
     */
    public float advanceAnimations(@Nullable BlockPos activeTablePos,
                                   @Nullable List<Card> orderedHand,
                                   int selectedCardId,
                                   int hoveredHandCardId,
                                   boolean interactionBlocked) {
        long now = System.nanoTime();
        float dt = lastAnimTimeNs == 0L ? 0.016F : Mth.clamp((now - lastAnimTimeNs) / 1_000_000_000.0F, 0.001F, 0.1F);
        lastAnimTimeNs = now;
        float alpha = Mth.clamp(dt * ANIM_SPEED, 0.05F, 0.6F);

        int handSize = orderedHand != null ? orderedHand.size() : 0;
        if (handSize <= 1 || manualHandTucked) {
            handOrder.setSortModeActive(false);
            if (manualHandTucked) {
                handOrder.endDrag();
            }
        }

        advanceBasePose(activeTablePos, handSize, alpha);
        advanceCardAnimations(activeTablePos, orderedHand,
                manualHandTucked ? -1 : selectedCardId,
                manualHandTucked ? -1 : hoveredHandCardId,
                interactionBlocked || manualHandTucked, alpha);
        return alpha;
    }

    private void advanceBasePose(@Nullable BlockPos activeTablePos, int handSize, float alpha) {
        boolean topDown = TableCameraManager.isTopDownActive();
        boolean seatedPov = !topDown && TableCameraManager.isSeatedPovActive();
        boolean twoRows = handSize > HandFanLayout.TWO_ROW_THRESHOLD;
        float targetTuck = manualHandTucked ? 1.0F : 0.0F;
        currentHandTuck = Mth.lerp(alpha, currentHandTuck, targetTuck);

        float targetX = 0.0F;
        float targetY;
        float targetZ;
        float targetYaw = 0.0F;
        float targetTilt;
        float targetScale;

        if (topDown) {
            float topDownBaseY = (float) (TableCameraManager.getTopDownBaseHeight(activeTablePos) - HAND_TOPDOWN_CAM_DIST);
            targetY = topDownBaseY + currentHandTuck * HAND_TUCK_TOPDOWN_Y;
            targetZ = (twoRows ? HAND_TOPDOWN_TWOROW_Z : HAND_TOPDOWN_Z)
                    + currentHandTuck * (twoRows ? HAND_TUCK_TOPDOWN_TWOROW_Z : HAND_TUCK_TOPDOWN_Z);
            targetTilt = HAND_TOPDOWN_TILT_DEG;
            targetScale = twoRows ? HAND_TOPDOWN_TWOROW_SCALE : HAND_TOPDOWN_SCALE;
        } else if (seatedPov) {
            Vec3 camLocal = TableCameraManager.getSeatedPovLocalCameraPos();
            Vec3 tgtLocal = TableCameraManager.getSeatedPovLocalTargetPos();
            double dx = tgtLocal.x - camLocal.x;
            double dy = tgtLocal.y - camLocal.y;
            double dz = tgtLocal.z - camLocal.z;
            double horiz = Math.hypot(dx, dz);
            double fx = horiz > 1e-4 ? dx / horiz : 0.0;
            double fz = horiz > 1e-4 ? dz / horiz : -1.0;
            double pitchRad = horiz > 1e-4 ? Math.atan2(-dy, horiz) : Math.toRadians(38.0);
            double cosP = Math.cos(pitchRad);
            double sinP = Math.sin(pitchRad);

            // Camera-frustum forward (F) and downward (D) unit vectors keep the entire hand
            // identically framed above the bottom music bar on both long sides and short end-caps.
            double fwdX = fx * cosP;
            double fwdY = -sinP;
            double fwdZ = fz * cosP;
            double downX = -fx * sinP;
            double downY = -cosP;
            double downZ = -fz * sinP;

            double camDist = twoRows ? HAND_SEATED_POV_TWOROW_DIST : HAND_SEATED_POV_DIST;
            double downOffset = (twoRows ? HAND_SEATED_POV_TWOROW_DOWN_OFFSET : HAND_SEATED_POV_DOWN_OFFSET)
                    + currentHandTuck * HAND_TUCK_SEATED_POV_DOWN_DELTA;

            targetX = (float) (camLocal.x + fwdX * camDist + downX * downOffset);
            targetY = (float) (camLocal.y + fwdY * camDist + downY * downOffset);
            targetZ = (float) (camLocal.z + fwdZ * camDist + downZ * downOffset);
            targetYaw = (float) Math.toDegrees(Math.atan2(-fx, -fz));
            float pitchDeg = (float) Math.toDegrees(pitchRad);
            float baseTilt = Mth.clamp(90.0F - pitchDeg - 16.0F, 30.0F, 48.0F);
            targetTilt = baseTilt + currentHandTuck * HAND_TUCK_SEATED_TILT_DELTA;
            targetScale = twoRows ? HAND_SEATED_POV_TWOROW_SCALE : HAND_SEATED_POV_SCALE;
        } else {
            targetY = HAND_SEATED_Y + currentHandTuck * HAND_TUCK_SEATED_Y;
            targetZ = HAND_SEATED_Z;
            if (activeTablePos != null) {
                float clientAngle = TableClientTransform.getClientAngleDegrees(activeTablePos);
                Vec3 chairLocal = TableClientTransform.getSeatedChairLocalOffset(activeTablePos, clientAngle);
                if (chairLocal != null) {
                    boolean endCap = TableClientTransform.isEndCapView(activeTablePos, clientAngle);
                    double rimDepth = endCap ? TableSeatLayout.HALF_LEN_LONG : TableSeatLayout.HALF_LEN_SHORT;
                    double inset = (seatedOffsetMode == SeatedOffsetMode.RIM_OFFSET) ? 0.18 : 0.24;
                    double desiredZ = Math.max(0.40, rimDepth - inset);
                    // Keep raw 1P hand cleanly aligned directly in front of the player's physical chair rim
                    targetX = endCap ? 0.0F : (float) chairLocal.x;
                    targetZ = (float) (chairLocal.z >= 0.0 ? desiredZ : -desiredZ);
                    targetYaw = 0.0F;
                }
            }
            targetTilt = HAND_SEATED_TILT_DEG + currentHandTuck * HAND_TUCK_SEATED_TILT_DELTA;
            targetScale = HAND_SEATED_SCALE;
        }

        currentHandBaseX = Mth.lerp(alpha, currentHandBaseX, targetX);
        currentHandBaseY = Mth.lerp(alpha, currentHandBaseY, targetY);
        currentHandBaseZ = Mth.lerp(alpha, currentHandBaseZ, targetZ);
        currentHandBaseYawDeg += Mth.wrapDegrees(targetYaw - currentHandBaseYawDeg) * alpha;
        currentHandTiltDeg = Mth.lerp(alpha, currentHandTiltDeg, targetTilt);
        currentHandScale = Mth.lerp(alpha, currentHandScale, targetScale);
        if (hideInFreeLook) {
            float targetHideY = TableCameraManager.isFreeLookActive() ? HAND_HIDE_OFFSET_Y : 0.0F;
            currentHandHideOffsetY = Mth.lerp(alpha, currentHandHideOffsetY, targetHideY);
        }
    }

    private void advanceCardAnimations(@Nullable BlockPos activeTablePos,
                                       @Nullable List<Card> orderedHand,
                                       int selectedCardId,
                                       int hoveredHandCardId,
                                       boolean interactionBlocked,
                                       float alpha) {
        Arrays.fill(handIndexByCardId, -1);
        int hoveredIndex = -1;
        int handSize = 0;
        if (orderedHand != null) {
            handSize = orderedHand.size();
            for (int i = 0; i < handSize; i++) {
                int cid = orderedHand.get(i).getId();
                if (cid >= 0 && cid < Card.TOTAL_CARDS) {
                    handIndexByCardId[cid] = i;
                }
                if (!interactionBlocked && cid == hoveredHandCardId) {
                    hoveredIndex = i;
                }
            }
        }

        TableVisualSyncState.reportLocalHover(activeTablePos, hoveredIndex);

        int draggingId = handOrder.getDraggingCardId();
        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            boolean isSelected = (i == selectedCardId) || (i == draggingId);
            boolean isHovered = (!interactionBlocked && i == hoveredHandCardId);
            float targetLift = isSelected ? LIFT_SELECTED : (isHovered ? LIFT_HOVERED : 0.0F);
            float targetFrontPop = isSelected ? POP_SELECTED : (isHovered ? POP_HOVERED : 0.0F);
            float targetScale = isSelected ? SCALE_SELECTED : (isHovered ? SCALE_HOVERED : 1.0F);
            float targetSpread = (handIndexByCardId[i] >= 0)
                    ? HandFanLayout.computeTargetSpread(handIndexByCardId[i], hoveredIndex, handSize, currentHandScale)
                    : 0.0F;
            handHoverLift[i] = Mth.lerp(alpha, handHoverLift[i], targetLift);
            handFrontPop[i] = Mth.lerp(alpha, handFrontPop[i], targetFrontPop);
            handHoverScale[i] = Mth.lerp(alpha, handHoverScale[i], targetScale);
            handSpreadX[i] = Mth.lerp(alpha, handSpreadX[i], targetSpread);
        }
    }

    public boolean shouldShowSortButton(int handSize) {
        return !manualHandTucked && (handSize > 1 || handOrder.isSortModeActive());
    }

    /**
     * Tests the 3D hand sort button against a local tabletop ray.
     */
    public boolean hitTestSortButton(TableCameraRaycaster.Ray localRay, int handSize) {
        return shouldShowSortButton(handSize) && HandSortButton3D.hitTest(localRay, computeSortButtonPose(handSize));
    }

    /**
     * Tests local hand cards in reverse draw order (front-to-back) using un-lifted base bounds.
     *
     * @return the hit {@link Card#getId()}, or {@code -1} if no card was hit.
     */
    public int hitTestHandCard(TableCameraRaycaster.Ray localRay, List<Card> orderedHand) {
        if (manualHandTucked) {
            return -1;
        }
        int size = orderedHand.size();
        for (int i = size - 1; i >= 0; i--) {
            HandFanLayout.CardPose pose = computeBaseCardPose(i, size);
            double t = TableCameraRaycaster.intersectCardQuad(
                    localRay, pose.x(), pose.y(), pose.z(), pose.yawDeg(), pose.tiltXDeg(),
                    HAND_CARD_W * pose.scale() * 0.5, HAND_CARD_H * pose.scale() * 0.5);
            if (t > 0.0) {
                return orderedHand.get(i).getId();
            }
        }
        return -1;
    }

    public float getHandHoverScale(int cardId) {
        if (cardId < 0 || cardId >= Card.TOTAL_CARDS) {
            return 1.0F;
        }
        return handHoverScale[cardId];
    }

    public float getCurrentHandHideOffsetY() {
        return currentHandHideOffsetY;
    }

    public float getCurrentHandBaseX() {
        return currentHandBaseX;
    }

    public float getCurrentHandBaseY() {
        return currentHandBaseY;
    }

    public float getCurrentHandBaseZ() {
        return currentHandBaseZ;
    }

    public float getCurrentHandBaseYawDeg() {
        return currentHandBaseYawDeg;
    }
}
