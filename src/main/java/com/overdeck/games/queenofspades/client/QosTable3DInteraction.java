package com.overdeck.games.queenofspades.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.games.queenofspades.engine.QosClientSnapshot;
import com.overdeck.games.queenofspades.engine.QosPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Shared 3D tabletop layout, animation state, and raycast picking for Queen of Spades.
 * Supports picking both the local player's face-up hand and the donor's interactive face-down fan.
 */
final class QosTable3DInteraction {
    static final float PLAY_CARD_W = 0.28F;
    static final float PLAY_CARD_H = 0.40F;
    static final float HAND_CARD_W = LocalHand3DController.HAND_CARD_W;
    static final float HAND_CARD_H = LocalHand3DController.HAND_CARD_H;
    static final float DONOR_CARD_W = 0.26F;
    static final float DONOR_CARD_H = 0.38F;

    static final float DISCARD_X = 0.0F;
    static final float DISCARD_Z = -0.35F;
    static final float DONOR_FAN_Z = 0.14F;
    static final float DONOR_FAN_Y = 0.12F;
    static final float DONOR_FAN_TILT_DEG = 24.0F;

    private static final long SHUFFLE_ANIM_DURATION_NS = 650_000_000L;
    private static final float DONOR_HOVER_LIFT = 0.085F;

    record CardPose(float x, float y, float z, float yawDeg, float tiltXDeg, float scale) {
    }

    private static final LocalHand3DController HAND =
            new LocalHand3DController(LocalHand3DController.SeatedOffsetMode.FRACTIONAL_RADIUS, false);

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static QosClientSnapshot latestSnapshot;
    private static int selectedCardId = -1;
    private static int hoveredHandCardId = -1;
    private static int hoveredDonorIndex = -1;
    private static boolean hoveredDiscard = false;
    private static boolean hoveredSortButton3D = false;
    private static long shuffleAnimUntilNs = 0L;
    private static int lastObservedShuffleCount = -1;
    private static final float[] donorHoverLift = new float[Card.TOTAL_CARDS];

    private QosTable3DInteraction() {
    }

    static void setActiveTable(@Nullable BlockPos pos) {
        activeTablePos = pos != null ? pos.immutable() : null;
        if (activeTablePos == null) {
            clearViewState();
        } else {
            HAND.onActiveTableChanged(activeTablePos);
        }
    }

    static boolean isActiveTable(BlockPos pos) {
        return activeTablePos != null && activeTablePos.equals(pos);
    }

    static void clearViewState() {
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
        lastObservedShuffleCount = -1;
        shuffleAnimUntilNs = 0L;
        HAND.clearViewState();
        Arrays.fill(donorHoverLift, 0.0F);
    }

    static void clearState() {
        clearViewState();
        HAND.clearState();
    }

    static void setLatestSnapshot(@Nullable QosClientSnapshot snap) {
        QosClientSnapshot prev = latestSnapshot;
        if (snap != null) {
            if (lastObservedShuffleCount >= 0 && snap.donorShuffleCount() > lastObservedShuffleCount) {
                shuffleAnimUntilNs = System.nanoTime() + SHUFFLE_ANIM_DURATION_NS;
            }
            lastObservedShuffleCount = snap.donorShuffleCount();
        }
        latestSnapshot = snap;
        if (snap == null) {
            HAND.endDrag();
            return;
        }
        if (prev != null && (prev.phase() != snap.phase()
                || !Objects.equals(prev.drawerUuid(), snap.drawerUuid())
                || !Objects.equals(prev.donorUuid(), snap.donorUuid())
                || prev.myHand().size() != snap.myHand().size())) {
            HAND.endDrag();
        }
        if (!snap.phase().isInMatch() || snap.phase() == QosPhase.ROUND_END || snap.spectator()) {
            HAND.resetOrder();
        } else {
            HAND.syncAndOrder(snap.myHand());
        }
    }

    static List<Card> getOrderedHand(@Nullable QosClientSnapshot snap) {
        return snap == null ? List.of() : HAND.syncAndOrder(snap.myHand());
    }

    static boolean isSortModeActive() {
        return HAND.isSortModeActive();
    }

    static boolean toggleSortMode() {
        return HAND.toggleSortMode();
    }

    static void setSortModeActive(boolean active) {
        HAND.setSortModeActive(active);
    }

    static boolean isDraggingHandCard() {
        return HAND.isDragging();
    }

    static int getDraggingHandCardId() {
        return HAND.getDraggingCardId();
    }

    static boolean beginHandDrag(int cardId) {
        return HAND.beginDrag(cardId);
    }

    static boolean dragHandOver(int targetCardId) {
        return HAND.dragOver(targetCardId);
    }

    static void endHandDrag() {
        HAND.endDrag();
    }

    static void autoSortHand(@Nullable QosClientSnapshot snap) {
        if (snap != null) {
            HAND.randomShuffle(snap.myHand());
        }
    }

    static boolean isHoveredSortButton3D() {
        return hoveredSortButton3D;
    }

    static boolean shouldShowSortButton(int handCount) {
        return HAND.shouldShowSortButton(handCount);
    }

    static HandSortButton3D.ButtonPose computeSortButtonPose(int handCount) {
        return HAND.computeSortButtonPose(handCount);
    }

    static float getCurrentHandBaseX() {
        return HAND.getCurrentHandBaseX();
    }

    static float getCurrentHandBaseY() {
        return HAND.getCurrentHandBaseY();
    }

    static float getCurrentHandBaseZ() {
        return HAND.getCurrentHandBaseZ();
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
        float rem = (shuffleAnimUntilNs - nowNs) / (float) SHUFFLE_ANIM_DURATION_NS;
        return (float) Math.sin((nowNs / 35_000_000.0) + index * 1.4) * 0.06F * rem;
    }

    static CardPose computeHandPose(int index, int count, int cardId) {
        HandFanLayout.CardPose p = HAND.computeCardPose(index, count, cardId);
        return new CardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static CardPose computeDonorCardPose(int index, int count, long nowNs) {
        float lift = (index >= 0 && index < Card.TOTAL_CARDS) ? donorHoverLift[index] : 0.0F;
        return computeDonorPoseWithLift(index, count, nowNs, lift);
    }

    private static CardPose computeDonorPoseWithLift(int index, int count, long nowNs, float lift) {
        float norm = count <= 1 ? 0.0F : ((float) index / (count - 1)) - 0.5F;
        float maxSpan = Math.min(1.38F, 0.17F * Math.max(1, count - 1));
        float x = norm * maxSpan + getShuffleJiggle(index, nowNs);
        float z = DONOR_FAN_Z + norm * norm * 0.16F + index * 0.004F;
        float y = DONOR_FAN_Y + index * 0.006F + lift;
        float yaw = -norm * Math.min(28.0F, Math.max(0.0F, (count - 1) * 3.5F));
        return new CardPose(x, y, z, yaw, DONOR_FAN_TILT_DEG, 1.0F);
    }

    static void advanceAnimations() {
        List<Card> orderedHand = latestSnapshot != null ? getOrderedHand(latestSnapshot) : null;
        float alpha = HAND.advanceAnimations(activeTablePos, orderedHand, selectedCardId, hoveredHandCardId, false);
        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            float targetDonor = (i == hoveredDonorIndex) ? DONOR_HOVER_LIFT : 0.0F;
            donorHoverLift[i] = Mth.lerp(alpha, donorHoverLift[i], targetDonor);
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
        TableCameraRaycaster.Ray localRay = new TableCameraRaycaster.Ray(localOrigin, localDir);

        if (!snap.spectator() && hitTestPlayerInteractables(localRay, snap)) {
            return;
        }

        if (TableCameraRaycaster.intersectCardQuad(
                localRay, DISCARD_X, 0.025F, DISCARD_Z, 0.0F, 0.0F,
                PLAY_CARD_W * 0.95, PLAY_CARD_H * 0.725) > 0.0) {
            hoveredDiscard = true;
        }
    }

    private static boolean hitTestPlayerInteractables(TableCameraRaycaster.Ray localRay, QosClientSnapshot snap) {
        List<Card> orderedHand = getOrderedHand(snap);
        if (HAND.hitTestSortButton(localRay, orderedHand.size())) {
            hoveredSortButton3D = true;
            return true;
        }
        if (!HAND.isSortModeActive() && snap.canDrawFromDonor() && snap.donorCardCount() > 0) {
            long nowNs = System.nanoTime();
            int n = snap.donorCardCount();
            for (int i = n - 1; i >= 0; i--) {
                CardPose pose = computeDonorPoseWithLift(i, n, nowNs, 0.0F);
                if (TableCameraRaycaster.intersectCardQuad(
                        localRay, pose.x(), pose.y(), pose.z(), pose.yawDeg(), pose.tiltXDeg(),
                        DONOR_CARD_W * 0.5, DONOR_CARD_H * 0.5) > 0.0) {
                    hoveredDonorIndex = i;
                    return true;
                }
            }
        }
        int hitCard = HAND.hitTestHandCard(localRay, orderedHand);
        if (hitCard >= 0) {
            hoveredHandCardId = hitCard;
            return true;
        }
        return false;
    }
}
