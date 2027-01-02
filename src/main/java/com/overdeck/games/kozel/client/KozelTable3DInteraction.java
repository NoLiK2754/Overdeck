package com.overdeck.games.kozel.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.util.TableTransformMath;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Shared 3D tabletop layout, center trick geometry, hand animation state, and raycast picking for Kozel.
 */
final class KozelTable3DInteraction {
    static final float HAND_CARD_W = LocalHand3DController.HAND_CARD_W;
    static final float HAND_CARD_H = LocalHand3DController.HAND_CARD_H;

    static final float TRICK_CARD_W = 0.31F;
    static final float TRICK_CARD_H = 0.44F;
    static final float TRICK_RADIUS_LONG = 0.48F;
    static final float TRICK_RADIUS_SHORT = 0.38F;
    static final float TRICK_ZONE_HALF = 0.62F;

    static final float TEAM0_PILE_X = -1.34F;
    static final float TEAM1_PILE_X = 1.34F;
    static final float TEAM_PILE_Z = -0.06F;
    static final float TEAM0_PILE_ROT_DEG = -14.0F;
    static final float TEAM1_PILE_ROT_DEG = 14.0F;

    static float teamPileX(int teamIndex, BlockPos tablePos, float clientAngleDeg) {
        if (TableClientTransform.isEndCapView(tablePos, clientAngleDeg)) {
            return teamIndex == 0 ? -0.82F : 0.82F;
        }
        return teamIndex == 0 ? TEAM0_PILE_X : TEAM1_PILE_X;
    }

    static float teamPileZ(int teamIndex, BlockPos tablePos, float clientAngleDeg) {
        if (TableClientTransform.isEndCapView(tablePos, clientAngleDeg)) {
            return -1.16F;
        }
        return TEAM_PILE_Z;
    }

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
    private static int hoveredTrickIndex = -1;
    private static int hoveredTrickPileTeam = -1;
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
        hoveredTrickIndex = -1;
        hoveredTrickPileTeam = -1;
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

    static float getCurrentHandBaseX() {
        return HAND.getCurrentHandBaseX();
    }

    static float getCurrentHandBaseY() {
        return HAND.getCurrentHandBaseY();
    }

    static float getCurrentHandBaseZ() {
        return HAND.getCurrentHandBaseZ();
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

    static int getHoveredTrickIndex() {
        return hoveredTrickIndex;
    }

    static int getHoveredTrickPileTeam() {
        return hoveredTrickPileTeam;
    }

    static boolean isHoveredCenterDrop() {
        return hoveredCenterDrop;
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        HandFanLayout.CardPose p = HAND.computeCardPose(index, count, cardId);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    /**
     * Computes a synchronized tabletop position in client-rotated local space for the
     * {@code orderIndex}-th card of the current trick, placed strictly on the side of the
     * player who threw it across all table facings and viewer seat orientations.
     */
    static TrickPose computeTrickCardPose(BlockPos tablePos, int orderIndex, float seatAngleRad, float clientAngleDeg) {
        TableTransformMath.Vec3d dir = TableTransformMath.seatAzimuthToLocalDir(seatAngleRad, clientAngleDeg);
        float ux = (float) dir.x();
        float uz = (float) dir.z();
        boolean endCap = TableClientTransform.isEndCapView(tablePos, clientAngleDeg);
        float rx = endCap ? TRICK_RADIUS_SHORT : TRICK_RADIUS_LONG;
        float rz = endCap ? TRICK_RADIUS_LONG : TRICK_RADIUS_SHORT;
        float x = ux * rx;
        float z = uz * rz;
        float y = 0.005F + orderIndex * 0.004F;
        float rotDeg = Mth.clamp(-ux * 16.0F, -18.0F, 18.0F) + ((orderIndex % 2 == 0) ? -3.0F : 3.0F);
        return new TrickPose(x, y, z, rotDeg, TRICK_CARD_W, TRICK_CARD_H);
    }

    /**
     * Computes the starting point at the thrower's edge of the table in client-rotated local space
     * so thrown cards visibly fly in from the exact player who played them.
     */
    static float[] computeTrickThrowStart(BlockPos tablePos, float seatAngleRad, float clientAngleDeg) {
        TableTransformMath.Vec3d dir = TableTransformMath.seatAzimuthToLocalDir(seatAngleRad, clientAngleDeg);
        float rx = TableClientTransform.getLocalOuterHalfWidth(tablePos, clientAngleDeg) - 0.16F;
        float rz = TableClientTransform.getLocalOuterHalfDepth(tablePos, clientAngleDeg) - 0.16F;
        return new float[]{(float) dir.x() * rx, (float) dir.z() * rz};
    }

    static float resolveTrickSeatAngleRad(BlockPos tablePos,
                                          KozelClientSnapshot snap,
                                          KozelClientSnapshot.TrickCardView tc) {
        int slotIdx = -1;
        List<KozelClientSnapshot.PlayerView> players = snap.players();
        if (tc.seatIndex() >= 0 && tc.seatIndex() < players.size()) {
            slotIdx = players.get(tc.seatIndex()).chairSlotIndex();
        }
        if (slotIdx < 0) {
            for (KozelClientSnapshot.PlayerView pv : players) {
                if (Objects.equals(pv.uuid(), tc.playerUuid())) {
                    slotIdx = pv.chairSlotIndex();
                    break;
                }
            }
        }
        List<TableChairSlots.Slot> slots = TableChairSlots.getSlotsForTable(Minecraft.getInstance().level, tablePos);
        if (slotIdx >= 0 && slotIdx < slots.size()) {
            return slots.get(slotIdx).angleRad();
        }
        return 0.0F;
    }

    static void advanceAnimations() {
        List<Card> orderedHand = latestSnapshot != null ? getOrderedHand(latestSnapshot) : null;
        HAND.advanceAnimations(activeTablePos, orderedHand, selectedCardId, hoveredHandCardId, false);
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        hoveredHandCardId = -1;
        hoveredTrickIndex = -1;
        hoveredTrickPileTeam = -1;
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
        TableCameraRaycaster.Ray localRay = TableClientTransform.worldRayToLocal(activeTablePos, ray, clientAngle);

        if (!snap.spectator()) {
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
        }

        // Hit-test played trick cards in reverse draw order (topmost overlapping card wins)
        List<KozelClientSnapshot.TrickCardView> trick = snap.currentTrick();
        for (int i = trick.size() - 1; i >= 0; i--) {
            float seatAngleRad = resolveTrickSeatAngleRad(activeTablePos, snap, trick.get(i));
            TrickPose pose = computeTrickCardPose(activeTablePos, i, seatAngleRad, clientAngle);
            if (TableCameraRaycaster.intersectCardQuad(
                    localRay, pose.x(), pose.y(), pose.z(), pose.rotDeg(), 0.0F,
                    pose.w() * 0.52, pose.h() * 0.52) > 0.0) {
                hoveredTrickIndex = i;
                break;
            }
        }

        if (hoveredTrickIndex < 0) {
            float p0x = teamPileX(0, activeTablePos, clientAngle);
            float p0z = teamPileZ(0, activeTablePos, clientAngle);
            float p1x = teamPileX(1, activeTablePos, clientAngle);
            float p1z = teamPileZ(1, activeTablePos, clientAngle);
            if (snap.team0RoundTricks() > 0 && TableCameraRaycaster.intersectCardQuad(
                    localRay, p0x, 0.025F, p0z, TEAM0_PILE_ROT_DEG, 0.0F,
                    TRICK_CARD_W * 0.68, TRICK_CARD_H * 0.68) > 0.0) {
                hoveredTrickPileTeam = 0;
            } else if (snap.team1RoundTricks() > 0 && TableCameraRaycaster.intersectCardQuad(
                    localRay, p1x, 0.025F, p1z, TEAM1_PILE_ROT_DEG, 0.0F,
                    TRICK_CARD_W * 0.68, TRICK_CARD_H * 0.68) > 0.0) {
                hoveredTrickPileTeam = 1;
            }
        }

        if (!snap.spectator() && !HAND.isSortModeActive() && snap.canPlayCard()
                && selectedCardId >= 0 && snap.legalCardIds().contains(selectedCardId)) {
            if (TableCameraRaycaster.intersectCardQuad(
                    localRay, 0.0F, 0.008F, 0.0F, 0.0F, 0.0F,
                    TRICK_ZONE_HALF, TRICK_ZONE_HALF) > 0.0) {
                hoveredCenterDrop = true;
            }
        }
    }
}
