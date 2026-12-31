package com.overdeck.games.kozel.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Shared 3D tabletop layout, center trick geometry, hand animation state, and raycast picking for Kozel.
 */
final class KozelTable3DInteraction {
    static final float HAND_CARD_W = LocalHand3DController.HAND_CARD_W;
    static final float HAND_CARD_H = LocalHand3DController.HAND_CARD_H;

    static final float TRICK_CARD_W = 0.24F;
    static final float TRICK_CARD_H = 0.34F;
    static final float TRICK_RADIUS = 0.23F;
    static final float TRICK_ZONE_HALF = 0.42F;

    record HandCardPose(float x, float y, float z, float yawDeg, float tiltXDeg, float scale) {
    }

    record TrickPose(float x, float y, float z, float rotDeg, float w, float h) {
    }

    private static final LocalHand3DController HAND =
            new LocalHand3DController(LocalHand3DController.SeatedOffsetMode.RIM_OFFSET, true);

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static KozelClientSnapshot latestSnapshot;
    private static int selectedCardId = -1;
    private static int hoveredHandCardId = -1;
    private static boolean hoveredCenterDrop = false;
    private static boolean hoveredSortButton3D = false;

    private KozelTable3DInteraction() {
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
        hoveredCenterDrop = false;
        hoveredSortButton3D = false;
        HAND.clearViewState();
    }

    static void clearState() {
        clearViewState();
        HAND.clearState();
    }

    static void setLatestSnapshot(@Nullable KozelClientSnapshot snap) {
        KozelClientSnapshot prev = latestSnapshot;
        latestSnapshot = snap;
        if (snap == null) {
            HAND.endDrag();
            return;
        }
        if (prev != null && (prev.phase() != snap.phase()
                || !Objects.equals(prev.activePlayerUuid(), snap.activePlayerUuid())
                || prev.viewerHand().size() != snap.viewerHand().size())) {
            HAND.endDrag();
        }
        if (!snap.phase().isInMatch() || snap.phase() == KozelPhase.MATCH_END || snap.spectator()) {
            HAND.resetOrder();
        } else {
            HAND.syncAndOrder(snap.viewerHand());
        }
    }

    @Nullable
    static KozelClientSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    static List<Card> getOrderedHand(@Nullable KozelClientSnapshot snap) {
        return snap == null ? List.of() : HAND.syncAndOrder(snap.viewerHand());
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

    static void autoSortHand(@Nullable KozelClientSnapshot snap) {
        if (snap != null) {
            HAND.autoSort(snap.viewerHand(), Suit.CLUBS);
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

    static float getCurrentHandHideOffsetY() {
        return HAND.getCurrentHandHideOffsetY();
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

    static boolean isHoveredCenterDrop() {
        return hoveredCenterDrop;
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        HandFanLayout.CardPose p = HAND.computeCardPose(index, count, cardId);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    /**
     * Computes a clean position in client-rotated tabletop space for the {@code orderIndex}-th card
     * of the current trick, offset slightly toward the player who played it.
     */
    static TrickPose computeTrickCardPose(int orderIndex, float seatAngleRad, float clientAngleDeg) {
        double relRad = seatAngleRad - Math.toRadians(clientAngleDeg);
        float x = (float) Math.sin(relRad) * TRICK_RADIUS;
        float z = (float) Math.cos(relRad) * TRICK_RADIUS;
        float y = 0.005F + orderIndex * 0.004F;
        float rotDeg = (float) Math.toDegrees(relRad) + ((orderIndex % 2 == 0) ? -4.0F : 4.0F);
        return new TrickPose(x, y, z, rotDeg, TRICK_CARD_W, TRICK_CARD_H);
    }

    static void advanceAnimations() {
        List<Card> orderedHand = latestSnapshot != null ? getOrderedHand(latestSnapshot) : null;
        HAND.advanceAnimations(activeTablePos, orderedHand, selectedCardId, hoveredHandCardId, false);
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        hoveredHandCardId = -1;
        hoveredCenterDrop = false;
        hoveredSortButton3D = false;
        if (blocked || activeTablePos == null || latestSnapshot == null) {
            return;
        }
        KozelClientSnapshot snap = latestSnapshot;
        if (snap.phase() == KozelPhase.LOBBY || snap.phase() == KozelPhase.PAUSED || snap.phase() == KozelPhase.MATCH_END) {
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

        if (snap.spectator()) {
            return;
        }

        List<Card> orderedHand = getOrderedHand(snap);
        if (HAND.hitTestSortButton(localRay, orderedHand.size())) {
            hoveredSortButton3D = true;
            return;
        }

        int hitHand = HAND.hitTestHandCard(localRay, orderedHand);
        if (hitHand >= 0) {
            hoveredHandCardId = hitHand;
            return;
        }

        if (!HAND.isSortModeActive() && snap.canPlayCard()
                && selectedCardId >= 0 && snap.legalCardIds().contains(selectedCardId)) {
            if (TableCameraRaycaster.intersectCardQuad(
                    localRay, 0.0F, 0.008F, 0.0F, 0.0F, 0.0F,
                    TRICK_ZONE_HALF, TRICK_ZONE_HALF) > 0.0) {
                hoveredCenterDrop = true;
            }
        }
    }
}
