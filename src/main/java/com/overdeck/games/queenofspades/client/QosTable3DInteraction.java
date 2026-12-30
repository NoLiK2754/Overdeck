package com.overdeck.games.queenofspades.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.HandOrderState;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.games.queenofspades.engine.QosClientSnapshot;
import com.overdeck.games.queenofspades.engine.QosPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Shared 3D tabletop layout, animation state, and raycast picking for Queen of Spades.
 * Supports picking both the local player's face-up hand and the donor's interactive face-down fan.
 */
final class QosTable3DInteraction {
    static final float PLAY_CARD_W = 0.28F;
    static final float PLAY_CARD_H = 0.40F;
    static final float HAND_CARD_W = 0.25F;
    static final float HAND_CARD_H = 0.36F;
    static final float DONOR_CARD_W = 0.26F;
    static final float DONOR_CARD_H = 0.38F;

    static final float DISCARD_X = 0.0F;
    static final float DISCARD_Z = -0.35F;
    static final float DONOR_FAN_Z = 0.14F;
    static final float DONOR_FAN_Y = 0.12F;
    static final float DONOR_FAN_TILT_DEG = 24.0F;

    static final float HAND_TOPDOWN_Y = 0.88F;
    static final float HAND_TOPDOWN_Z = 0.74F;
    static final float HAND_TOPDOWN_TILT_DEG = 12.0F;
    static final float HAND_TOPDOWN_SCALE = 1.12F;

    static final float HAND_SEATED_Y = 0.14F;
    static final float HAND_SEATED_Z = 1.32F;
    static final float HAND_SEATED_TILT_DEG = 48.0F;
    static final float HAND_SEATED_SCALE = 0.80F;

    record CardPose(float x, float y, float z, float yawDeg, float tiltXDeg, float scale) {
    }

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static QosClientSnapshot latestSnapshot;
    private static int selectedCardId = -1;
    private static int hoveredHandCardId = -1;
    private static int hoveredDonorIndex = -1;
    private static boolean hoveredDiscard = false;
    private static boolean hoveredSortButton3D = false;
    private static final HandOrderState handOrder = new HandOrderState();
    private static long shuffleAnimUntilNs = 0L;
    private static int lastObservedShuffleCount = -1;

    private static float currentHandBaseX = 0.0F;
    private static float currentHandBaseY = HAND_SEATED_Y;
    private static float currentHandBaseZ = HAND_SEATED_Z;
    private static float currentHandBaseYawDeg = 0.0F;
    private static float currentHandTiltDeg = HAND_SEATED_TILT_DEG;
    private static float currentHandScale = HAND_SEATED_SCALE;
    private static long lastAnimNs = 0L;

    private static final float[] handHoverLift = new float[Card.TOTAL_CARDS];
    private static final float[] handHoverScale = new float[Card.TOTAL_CARDS];
    private static final float[] handSpreadX = new float[Card.TOTAL_CARDS];
    private static final float[] handFrontPop = new float[Card.TOTAL_CARDS];
    private static final float[] donorHoverLift = new float[Card.TOTAL_CARDS];

    private QosTable3DInteraction() {
    }

    static void setActiveTable(@Nullable BlockPos pos) {
        activeTablePos = pos != null ? pos.immutable() : null;
        if (activeTablePos == null) {
            clearState();
        }
    }

    static boolean isActiveTable(BlockPos pos) {
        return activeTablePos != null && activeTablePos.equals(pos);
    }

    static void clearState() {
        if (activeTablePos != null) {
            TableVisualSyncState.reportLocalHover(activeTablePos, -1);
        }
        activeTablePos = null;
        latestSnapshot = null;
        selectedCardId = -1;
        hoveredHandCardId = -1;
        hoveredDonorIndex = -1;
        hoveredDiscard = false;
        hoveredSortButton3D = false;
        handOrder.reset();
        lastObservedShuffleCount = -1;
        shuffleAnimUntilNs = 0L;
        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            handHoverLift[i] = 0.0F;
            handHoverScale[i] = 1.0F;
            handSpreadX[i] = 0.0F;
            handFrontPop[i] = 0.0F;
            donorHoverLift[i] = 0.0F;
        }
    }

    static void setLatestSnapshot(@Nullable QosClientSnapshot snap) {
        if (snap != null) {
            if (lastObservedShuffleCount >= 0 && snap.donorShuffleCount() > lastObservedShuffleCount) {
                shuffleAnimUntilNs = System.nanoTime() + 650_000_000L;
            }
            lastObservedShuffleCount = snap.donorShuffleCount();
        }
        latestSnapshot = snap;
        if (snap == null || !snap.phase().isInMatch() || snap.phase() == QosPhase.ROUND_END || snap.spectator()) {
            handOrder.reset();
        } else {
            handOrder.syncAndOrder(snap.myHand());
        }
    }

    static List<Card> getOrderedHand(@Nullable QosClientSnapshot snap) {
        if (snap == null) {
            return List.of();
        }
        return handOrder.syncAndOrder(snap.myHand());
    }

    static boolean isSortModeActive() {
        return handOrder.isSortModeActive();
    }

    static boolean toggleSortMode() {
        return handOrder.toggleSortMode();
    }

    static void setSortModeActive(boolean active) {
        handOrder.setSortModeActive(active);
    }

    static boolean isDraggingHandCard() {
        return handOrder.isDragging();
    }

    static int getDraggingHandCardId() {
        return handOrder.getDraggingCardId();
    }

    static boolean beginHandDrag(int cardId) {
        return handOrder.beginDrag(cardId);
    }

    static boolean dragHandOver(int targetCardId) {
        return handOrder.dragOver(targetCardId);
    }

    static void endHandDrag() {
        handOrder.endDrag();
    }

    static void autoSortHand(@Nullable QosClientSnapshot snap) {
        if (snap != null) {
            handOrder.autoSort(snap.myHand(), null);
        }
    }

    static boolean isHoveredSortButton3D() {
        return hoveredSortButton3D;
    }

    static HandSortButton3D.ButtonPose computeSortButtonPose(int handCount) {
        return HandSortButton3D.computePose(
                handCount, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                0.0F);
    }

    @Nullable
    static QosClientSnapshot getLatestSnapshot() {
        return latestSnapshot;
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

    static int getHoveredDonorIndex() {
        return hoveredDonorIndex;
    }

    static boolean isHoveredDiscard() {
        return hoveredDiscard;
    }

    static float getShuffleJiggle(int index, long nowNs) {
        if (nowNs >= shuffleAnimUntilNs) return 0.0F;
        float rem = (shuffleAnimUntilNs - nowNs) / 650_000_000.0F;
        return (float) Math.sin((nowNs / 35_000_000.0) + index * 1.4) * 0.06F * rem;
    }

    static CardPose computeHandPose(int index, int count, int cardId) {
        boolean valid = cardId >= 0 && cardId < Card.TOTAL_CARDS;
        float lift = valid ? handHoverLift[cardId] : 0.0F;
        float frontPop = valid ? handFrontPop[cardId] : 0.0F;
        float spreadX = valid ? handSpreadX[cardId] : 0.0F;
        float hoverScale = valid ? handHoverScale[cardId] : 1.0F;
        HandFanLayout.CardPose p = HandFanLayout.computeCardPose(
                index, count, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                0.0F, lift, frontPop, spreadX, hoverScale);
        return new CardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static CardPose computeBaseHandPose(int index, int count) {
        HandFanLayout.CardPose p = HandFanLayout.computeCardPose(
                index, count, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                0.0F, 0.0F, 0.0F, 0.0F, 1.0F);
        return new CardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static CardPose computeDonorCardPose(int index, int count, long nowNs) {
        float norm = count <= 1 ? 0.0F : ((float) index / (count - 1)) - 0.5F;
        float maxSpan = Math.min(1.38F, 0.17F * Math.max(1, count - 1));
        float x = norm * maxSpan + getShuffleJiggle(index, nowNs);
        float z = DONOR_FAN_Z + norm * norm * 0.16F + index * 0.004F;
        float lift = (index >= 0 && index < Card.TOTAL_CARDS) ? donorHoverLift[index] : 0.0F;
        float y = DONOR_FAN_Y + index * 0.006F + lift;
        float yaw = -norm * Math.min(28.0F, Math.max(0.0F, (count - 1) * 3.5F));
        return new CardPose(x, y, z, yaw, DONOR_FAN_TILT_DEG, 1.0F);
    }

    static CardPose computeBaseDonorCardPose(int index, int count, long nowNs) {
        float norm = count <= 1 ? 0.0F : ((float) index / (count - 1)) - 0.5F;
        float maxSpan = Math.min(1.38F, 0.17F * Math.max(1, count - 1));
        float x = norm * maxSpan + getShuffleJiggle(index, nowNs);
        float z = DONOR_FAN_Z + norm * norm * 0.16F + index * 0.004F;
        float y = DONOR_FAN_Y + index * 0.006F;
        float yaw = -norm * Math.min(28.0F, Math.max(0.0F, (count - 1) * 3.5F));
        return new CardPose(x, y, z, yaw, DONOR_FAN_TILT_DEG, 1.0F);
    }

    static void advanceAnimations() {
        long now = System.nanoTime();
        float dt = lastAnimNs == 0L ? 0.016F : Mth.clamp((now - lastAnimNs) / 1_000_000_000.0F, 0.001F, 0.1F);
        lastAnimNs = now;
        float alpha = Mth.clamp(dt * 14.0F, 0.05F, 0.6F);

        boolean topDown = TableCameraManager.isTopDownActive();
        float targetX = 0.0F;
        float targetY = topDown ? HAND_TOPDOWN_Y : HAND_SEATED_Y;
        float targetZ = topDown ? HAND_TOPDOWN_Z : HAND_SEATED_Z;
        float targetYaw = 0.0F;
        if (!topDown && activeTablePos != null) {
            float clientAngle = TableClientTransform.getClientAngleDegrees(activeTablePos);
            Vec3 chairLocal = TableClientTransform.getSeatedChairLocalOffset(activeTablePos, clientAngle);
            if (chairLocal != null) {
                double dist = Math.hypot(chairLocal.x, chairLocal.z);
                if (dist > 0.75) {
                    double desiredR = Math.min(1.36, dist * 0.62);
                    targetX = (float) (chairLocal.x / dist * desiredR);
                    targetZ = (float) (chairLocal.z / dist * desiredR);
                    targetYaw = (float) Math.toDegrees(Math.atan2(chairLocal.x, chairLocal.z));
                }
            }
        }
        currentHandBaseX = Mth.lerp(alpha, currentHandBaseX, targetX);
        currentHandBaseY = Mth.lerp(alpha, currentHandBaseY, targetY);
        currentHandBaseZ = Mth.lerp(alpha, currentHandBaseZ, targetZ);
        currentHandBaseYawDeg = Mth.rotLerp(alpha, currentHandBaseYawDeg, targetYaw);
        currentHandTiltDeg = Mth.lerp(alpha, currentHandTiltDeg, topDown ? HAND_TOPDOWN_TILT_DEG : HAND_SEATED_TILT_DEG);
        currentHandScale = Mth.lerp(alpha, currentHandScale, topDown ? HAND_TOPDOWN_SCALE : HAND_SEATED_SCALE);

        int hoveredIndex = -1;
        int[] handIndexByCardId = new int[Card.TOTAL_CARDS];
        java.util.Arrays.fill(handIndexByCardId, -1);
        int handSize = 0;
        if (latestSnapshot != null) {
            List<Card> hand = getOrderedHand(latestSnapshot);
            handSize = hand.size();
            for (int i = 0; i < handSize; i++) {
                int cid = hand.get(i).getId();
                if (cid >= 0 && cid < Card.TOTAL_CARDS) {
                    handIndexByCardId[cid] = i;
                }
                if (cid == hoveredHandCardId) {
                    hoveredIndex = i;
                }
            }
        }

        TableVisualSyncState.reportLocalHover(activeTablePos, hoveredIndex);

        int draggingId = handOrder.getDraggingCardId();
        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            boolean isSelected = (i == selectedCardId) || (i == draggingId);
            boolean isHovered = (i == hoveredHandCardId);
            float tHand = isSelected ? 0.115F : (isHovered ? 0.085F : 0.0F);
            float tPop = isSelected ? 0.055F : (isHovered ? 0.050F : 0.0F);
            float tScale = isSelected ? 1.15F : (isHovered ? 1.12F : 1.0F);
            float tSpread = (handIndexByCardId[i] >= 0)
                    ? HandFanLayout.computeTargetSpread(handIndexByCardId[i], hoveredIndex, handSize, currentHandScale)
                    : 0.0F;
            handHoverLift[i] = Mth.lerp(alpha, handHoverLift[i], tHand);
            handFrontPop[i] = Mth.lerp(alpha, handFrontPop[i], tPop);
            handHoverScale[i] = Mth.lerp(alpha, handHoverScale[i], tScale);
            handSpreadX[i] = Mth.lerp(alpha, handSpreadX[i], tSpread);
            float tDonor = (i == hoveredDonorIndex) ? 0.085F : 0.0F;
            donorHoverLift[i] = Mth.lerp(alpha, donorHoverLift[i], tDonor);
        }
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        hoveredHandCardId = -1;
        hoveredDonorIndex = -1;
        hoveredDiscard = false;
        hoveredSortButton3D = false;
        if (blocked || activeTablePos == null || latestSnapshot == null) {
            return;
        }
        QosClientSnapshot snap = latestSnapshot;
        if (snap.phase() == QosPhase.LOBBY || snap.phase() == QosPhase.PAUSED || snap.phase() == QosPhase.ROUND_END) {
            return;
        }

        TableCameraRaycaster.Ray ray = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (ray == null) {
            return;
        }
        float clientAngle = TableClientTransform.getClientAngleDegrees(activeTablePos);
        Vec3 localOrigin = TableClientTransform.worldToLocal(activeTablePos, ray.origin(), clientAngle);
        Vec3 localDir = TableClientTransform.worldDirToLocal(ray.dir(), clientAngle);
        long nowNs = System.nanoTime();

        if (!snap.spectator()) {
            List<Card> orderedHand = getOrderedHand(snap);
            if (orderedHand.size() > 1 && HandSortButton3D.hitTest(
                    new TableCameraRaycaster.Ray(localOrigin, localDir), computeSortButtonPose(orderedHand.size()))) {
                hoveredSortButton3D = true;
                return;
            }
            // 1. Check interactive donor fan if viewer is the drawer (reverse draw order, un-lifted bounds)
            if (!handOrder.isSortModeActive() && snap.canDrawFromDonor() && snap.donorCardCount() > 0) {
                int n = snap.donorCardCount();
                for (int i = n - 1; i >= 0; i--) {
                    CardPose pose = computeBaseDonorCardPose(i, n, nowNs);
                    float hit = raycastCardQuad(localOrigin, localDir, pose, DONOR_CARD_W, DONOR_CARD_H);
                    if (hit >= 0.0F) {
                        hoveredDonorIndex = i;
                        return;
                    }
                }
            }

            // 2. Check local hand (strict reverse draw order, un-lifted base bounds)
            for (int i = orderedHand.size() - 1; i >= 0; i--) {
                int cid = orderedHand.get(i).getId();
                CardPose pose = computeBaseHandPose(i, orderedHand.size());
                float hit = raycastCardQuad(localOrigin, localDir, pose, HAND_CARD_W * pose.scale(), HAND_CARD_H * pose.scale());
                if (hit >= 0.0F) {
                    hoveredHandCardId = cid;
                    return;
                }
            }
        }

        // 3. Check discard pile for approximate count tooltip
        CardPose discardPose = new CardPose(DISCARD_X, 0.025F, DISCARD_Z, 0.0F, 0.0F, 1.0F);
        if (raycastCardQuad(localOrigin, localDir, discardPose, PLAY_CARD_W * 1.9F, PLAY_CARD_H * 1.45F) >= 0.0F) {
            hoveredDiscard = true;
        }
    }

    private static float raycastCardQuad(Vec3 origin, Vec3 dir, CardPose pose, float w, float h) {
        Matrix4f mat = new Matrix4f();
        mat.translate(pose.x(), pose.y(), pose.z());
        mat.rotateY((float) Math.toRadians(pose.yawDeg()));
        mat.rotateX((float) Math.toRadians(pose.tiltXDeg()));
        Matrix4f inv = new Matrix4f(mat).invert();

        Vector3f o = inv.transformPosition(new Vector3f((float) origin.x, (float) origin.y, (float) origin.z));
        Vector3f d = inv.transformDirection(new Vector3f((float) dir.x, (float) dir.y, (float) dir.z));
        if (Math.abs(d.y) < 1e-5F) {
            return -1.0F;
        }
        float t = -o.y / d.y;
        if (t <= 0.0F) {
            return -1.0F;
        }
        float hx = o.x + d.x * t;
        float hz = o.z + d.z * t;
        if (Math.abs(hx) <= w * 0.5F && Math.abs(hz) <= h * 0.5F) {
            return t;
        }
        return -1.0F;
    }
}
