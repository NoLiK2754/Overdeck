package com.overdeck.games.durak.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGamePhase;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Shared client-side bridge between {@link DurakTableView} and {@link DurakWorldRenderer}.
 * Holds exact 3D tabletop layout constants, smooth hover/selection animations, and performs
 * 3D raycast picking directly against the oriented card quads used for rendering.
 */
final class DurakTable3DInteraction {
    static final float PLAY_CARD_W = 0.30F;
    static final float PLAY_CARD_H = 0.43F;
    static final float HAND_CARD_W = LocalHand3DController.HAND_CARD_W;
    static final float HAND_CARD_H = LocalHand3DController.HAND_CARD_H;

    static final float DECK_X = -1.42F;
    static final float DECK_Z = -0.62F;
    static final float DISCARD_X = 1.42F;
    static final float DISCARD_Z = 0.58F;
    static final float DISCARD_ROT_DEG = -26.0F;
    static final float MAGNIFIER_BASE_X = -1.42F;
    static final float MAGNIFIER_BASE_Z = 0.58F;
    static final float MAGNIFIER_HIT_HALF_W = 0.16F;
    static final float MAGNIFIER_HIT_HALF_H = 0.22F;
    static final float MAGNIFIER_BASE_YAW_DEG = 26.0F;

    static float deckX(BlockPos tablePos, float clientAngleDeg) {
        return TableClientTransform.isEndCapView(tablePos, clientAngleDeg) ? -0.84F : DECK_X;
    }

    static float deckZ(BlockPos tablePos, float clientAngleDeg) {
        return TableClientTransform.isEndCapView(tablePos, clientAngleDeg) ? -1.42F : DECK_Z;
    }

    static float discardX(BlockPos tablePos, float clientAngleDeg) {
        return TableClientTransform.isEndCapView(tablePos, clientAngleDeg) ? 0.84F : DISCARD_X;
    }

    static float discardZ(BlockPos tablePos, float clientAngleDeg) {
        return TableClientTransform.isEndCapView(tablePos, clientAngleDeg) ? 1.34F : DISCARD_Z;
    }

    static float magnifierBaseX(BlockPos tablePos, float clientAngleDeg) {
        return TableClientTransform.isEndCapView(tablePos, clientAngleDeg) ? -0.84F : MAGNIFIER_BASE_X;
    }

    static float magnifierBaseZ(BlockPos tablePos, float clientAngleDeg) {
        return TableClientTransform.isEndCapView(tablePos, clientAngleDeg) ? 1.34F : MAGNIFIER_BASE_Z;
    }

    static final float PLAYFIELD_Z_OFFSET = 0.0F;
    static final float SLOT_SPACING_X = 0.56F;
    static final float SLOT_SPACING_Z = 0.62F;
    static final float DEFENSE_OFFSET_X = 0.075F;
    static final float DEFENSE_OFFSET_Z = 0.080F;
    static final float DEFENSE_ROT_DEG = 12.0F;
    private static final float DECK_HOVER_LIFT_TARGET = 0.032F;
    private static final float CURSOR_TABLE_CLAMP = 1.50F;

    record HandCardPose(float x, float y, float z, float fanYawDeg, float tiltXDeg, float scale) {
    }

    record SlotPose(float x, float y, float z, float rotYDeg) {
    }

    private static final LocalHand3DController HAND =
            new LocalHand3DController(LocalHand3DController.SeatedOffsetMode.RIM_OFFSET, true);

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static DurakClientSnapshot latestSnapshot;
    private static int selectedCardId = -1;
    private static int hoveredHandCardId = -1;
    private static int hoveredSlotIndex = -1;
    private static boolean hoveredSlotDefense = false;
    private static boolean hoveredDeck = false;
    private static boolean hoveredDiscard = false;
    private static boolean hoveredMagnifierBase = false;
    private static boolean hoveredSortButton3D = false;
    private static boolean hasCursorOnTable = false;
    private static float cursorTableX = MAGNIFIER_BASE_X;
    private static float cursorTableZ = MAGNIFIER_BASE_Z;
    private static boolean interactionBlocked = false;
    private static float deckHoverLift = 0.0F;

    private static int bluffCaughtSlot = -1;
    private static long bluffCaughtUntilNs = 0L;

    private DurakTable3DInteraction() {
    }

    static void setActiveTable(@Nullable BlockPos tablePos) {
        activeTablePos = tablePos != null ? tablePos.immutable() : null;
        if (activeTablePos == null) {
            clearViewState();
        } else {
            HAND.onActiveTableChanged(activeTablePos);
        }
    }

    static void clearViewState() {
        if (activeTablePos != null) {
            TableVisualSyncState.reportLocalHover(activeTablePos, -1);
        }
        activeTablePos = null;
        latestSnapshot = null;
        selectedCardId = -1;
        hoveredHandCardId = -1;
        hoveredSlotIndex = -1;
        hoveredSlotDefense = false;
        hoveredDeck = false;
        hoveredDiscard = false;
        hoveredMagnifierBase = false;
        hoveredSortButton3D = false;
        hasCursorOnTable = false;
        cursorTableX = MAGNIFIER_BASE_X;
        cursorTableZ = MAGNIFIER_BASE_Z;
        interactionBlocked = false;
        bluffCaughtSlot = -1;
        bluffCaughtUntilNs = 0L;
        deckHoverLift = 0.0F;
        HAND.clearViewState();
    }

    static void clearState() {
        clearViewState();
        HAND.clearState();
    }

    static boolean isActiveTable(BlockPos tablePos) {
        return activeTablePos != null && activeTablePos.equals(tablePos);
    }

    static void setLatestSnapshot(@Nullable DurakClientSnapshot snapshot) {
        latestSnapshot = snapshot;
        if (snapshot == null) {
            HAND.endDrag();
            return;
        }
        if (!snapshot.phase().isInMatch() || snapshot.phase() == DurakGamePhase.FINISHED || snapshot.spectator()) {
            HAND.resetOrder();
        } else {
            HAND.syncAndOrder(snapshot.myHand());
        }
    }

    static List<Card> getOrderedHand(@Nullable DurakClientSnapshot snap) {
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

    static void autoSortHand(@Nullable DurakClientSnapshot snap) {
        if (snap != null) {
            HAND.autoSort(snap.myHand(), snap.trumpSuit());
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

    @Nullable
    static DurakClientSnapshot getLatestSnapshot() {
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

    static int getHoveredSlotIndex() {
        return hoveredSlotIndex;
    }

    static boolean isHoveredSlotDefense() {
        return hoveredSlotDefense;
    }

    static boolean isHoveredMagnifierBase() {
        return hoveredMagnifierBase;
    }

    static boolean hasCursorOnTable() {
        return hasCursorOnTable;
    }

    static float getCursorTableX() {
        return cursorTableX;
    }

    static float getCursorTableZ() {
        return cursorTableZ;
    }

    static boolean isActiveBoutPhase(DurakGamePhase phase) {
        return phase == DurakGamePhase.ATTACKING
                || phase == DurakGamePhase.DEFENDING
                || phase == DurakGamePhase.TAKING_THROW_IN
                || phase == DurakGamePhase.FINAL_BLUFF_CHECK;
    }

    static boolean canViewerPickUpMagnifier(@Nullable DurakClientSnapshot snap) {
        if (snap == null || !snap.bluffEnabled() || snap.spectator() || !isActiveBoutPhase(snap.phase())) {
            return false;
        }
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (Objects.equals(p.uuid(), snap.viewerUuid())) {
                return !p.finished() && !p.leftTable();
            }
        }
        return false;
    }

    static boolean isSlotAccessibleForMagnifier(@Nullable DurakClientSnapshot snap, int slotIndex) {
        if (snap == null || !snap.bluffEnabled() || snap.spectator() || !isActiveBoutPhase(snap.phase())) {
            return false;
        }
        if (slotIndex < 0 || slotIndex >= snap.tableSlots().size()) {
            return false;
        }
        if (!canViewerPickUpMagnifier(snap)) {
            return false;
        }
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        if (isDefender) {
            return true;
        }
        DurakClientSnapshot.TableSlotView slot = snap.tableSlots().get(slotIndex);
        return slot.isDefended() && Objects.equals(snap.viewerUuid(), slot.attackerUuid());
    }

    static boolean canClientInspectSlot(@Nullable DurakClientSnapshot snap, int slotIndex, boolean hitDefense) {
        if (!isSlotAccessibleForMagnifier(snap, slotIndex)) {
            return false;
        }
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        if (isDefender) {
            return !hitDefense;
        }
        return hitDefense && snap.tableSlots().get(slotIndex).isDefended();
    }

    static boolean isHoveredDeck() {
        return hoveredDeck;
    }

    static boolean isHoveredDiscard() {
        return hoveredDiscard;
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
        return HAND.getHandHoverScale(cardId);
    }

    static float getDeckHoverLift() {
        return deckHoverLift;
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

    static float getCurrentHandBaseYawDeg() {
        return HAND.getCurrentHandBaseYawDeg();
    }

    static SlotPose computeSlotPose(int index, int count) {
        // Unified 3x2 playfield layout matching DurakMagnifierManager across all 6 seats
        // (both long sides and end-caps) so bot and remote-player magnifiers track exact cards.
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

    static SlotPose computeSlotPose(int index, int count, BlockPos tablePos, float clientAngleDeg) {
        return computeSlotPose(index, count);
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        HandFanLayout.CardPose p = HAND.computeCardPose(index, count, cardId);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static void advanceAnimations() {
        DurakClientSnapshot snap = latestSnapshot;
        List<Card> orderedHand = snap != null ? getOrderedHand(snap) : null;
        float alpha = HAND.advanceAnimations(activeTablePos, orderedHand, selectedCardId, hoveredHandCardId, interactionBlocked);

        boolean allowDeckGlow = snap != null && snap.canDrawFromDeck() && !interactionBlocked;
        float targetDeckLift = (allowDeckGlow && hoveredDeck) ? DECK_HOVER_LIFT_TARGET : 0.0F;
        deckHoverLift = Mth.lerp(alpha, deckHoverLift, targetDeckLift);
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        interactionBlocked = blocked;
        resetHoverFlags();

        DurakClientSnapshot snap = latestSnapshot;
        BlockPos tablePos = activeTablePos;
        if (blocked || snap == null || tablePos == null
                || !snap.phase().isInMatch() || snap.phase() == DurakGamePhase.PAUSED) {
            return;
        }

        TableCameraRaycaster.Ray ray = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (ray == null) {
            return;
        }

        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        TableCameraRaycaster.Ray localRay = TableClientTransform.worldRayToLocal(tablePos, ray, clientAngle);
        updateCursorTableProjection(tablePos, clientAngle, localRay.origin(), localRay.dir());

        boolean showMagBase = snap.bluffEnabled() && isActiveBoutPhase(snap.phase());
        boolean holdingMag = snap.holdingMagnifier() && showMagBase;
        boolean finalBluffCheck = snap.finalBluffCheckActive() || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK;

        if (holdingMag) {
            updateHoverWhileHoldingMagnifier(tablePos, clientAngle, localRay, snap, showMagBase, finalBluffCheck);
            return;
        }

        if (!finalBluffCheck && !snap.spectator() && hitTestHandAndSort(localRay, snap)) {
            return;
        }
        if (showMagBase && hitTestMagnifierBase(tablePos, clientAngle, localRay)) {
            hoveredMagnifierBase = true;
            return;
        }
        if (hitTestDeckOrDiscard(tablePos, clientAngle, localRay)) {
            return;
        }
        hitTestTableSlots(tablePos, clientAngle, localRay, snap);
    }

    private static void resetHoverFlags() {
        hoveredHandCardId = -1;
        hoveredSlotIndex = -1;
        hoveredSlotDefense = false;
        hoveredDeck = false;
        hoveredDiscard = false;
        hoveredMagnifierBase = false;
        hoveredSortButton3D = false;
        hasCursorOnTable = false;
    }

    private static void updateCursorTableProjection(BlockPos tablePos, float clientAngleDeg,
                                                    Vec3 localOrigin, Vec3 localDir) {
        if (Math.abs(localDir.y) > 1e-5) {
            double planeT = (0.02 - localOrigin.y) / localDir.y;
            if (planeT > 0.0) {
                float clampX = Math.max(CURSOR_TABLE_CLAMP, TableClientTransform.getLocalInnerHalfWidth(tablePos, clientAngleDeg));
                float clampZ = Math.max(CURSOR_TABLE_CLAMP, TableClientTransform.getLocalInnerHalfDepth(tablePos, clientAngleDeg));
                cursorTableX = Mth.clamp((float) (localOrigin.x + localDir.x * planeT), -clampX, clampX);
                cursorTableZ = Mth.clamp((float) (localOrigin.z + localDir.z * planeT), -clampZ, clampZ);
                hasCursorOnTable = true;
            }
        }
    }

    private static void updateHoverWhileHoldingMagnifier(BlockPos tablePos,
                                                         float clientAngleDeg,
                                                         TableCameraRaycaster.Ray localRay,
                                                         DurakClientSnapshot snap,
                                                         boolean showMagBase,
                                                         boolean finalBluffCheck) {
        hitTestTableSlots(tablePos, clientAngleDeg, localRay, snap);
        if (hoveredSlotIndex >= 0) {
            return;
        }
        if (showMagBase && hitTestMagnifierBase(tablePos, clientAngleDeg, localRay)) {
            hoveredMagnifierBase = true;
            return;
        }
        if (!finalBluffCheck && !snap.spectator()) {
            hitTestHandCards(localRay, snap);
        }
    }

    private static boolean hitTestHandAndSort(TableCameraRaycaster.Ray localRay, DurakClientSnapshot snap) {
        List<Card> orderedHand = getOrderedHand(snap);
        if (HAND.hitTestSortButton(localRay, orderedHand.size())) {
            hoveredSortButton3D = true;
            return true;
        }
        return hitTestHandCards(localRay, snap);
    }

    private static boolean hitTestDeckOrDiscard(BlockPos tablePos, float clientAngleDeg, TableCameraRaycaster.Ray localRay) {
        float dx = deckX(tablePos, clientAngleDeg);
        float dz = deckZ(tablePos, clientAngleDeg);
        if (TableCameraRaycaster.intersectCardQuad(
                localRay, dx + 0.05F, 0.018F, dz, 0.0F, 0.0F,
                PLAY_CARD_W * 0.85, PLAY_CARD_H * 0.65) > 0.0) {
            hoveredDeck = true;
            return true;
        }
        float rx = discardX(tablePos, clientAngleDeg);
        float rz = discardZ(tablePos, clientAngleDeg);
        if (TableCameraRaycaster.intersectCardQuad(
                localRay, rx, 0.018F, rz, DISCARD_ROT_DEG, 0.0F,
                PLAY_CARD_W * 0.68, PLAY_CARD_H * 0.68) > 0.0) {
            hoveredDiscard = true;
            return true;
        }
        return false;
    }

    private static boolean hitTestHandCards(TableCameraRaycaster.Ray localRay, DurakClientSnapshot snap) {
        int hitId = HAND.hitTestHandCard(localRay, getOrderedHand(snap));
        if (hitId >= 0) {
            hoveredHandCardId = hitId;
            return true;
        }
        return false;
    }

    private static boolean hitTestMagnifierBase(BlockPos tablePos, float clientAngleDeg, TableCameraRaycaster.Ray localRay) {
        return TableCameraRaycaster.intersectCardQuad(
                localRay, magnifierBaseX(tablePos, clientAngleDeg), 0.018F,
                magnifierBaseZ(tablePos, clientAngleDeg), MAGNIFIER_BASE_YAW_DEG, 0.0F,
                MAGNIFIER_HIT_HALF_W, MAGNIFIER_HIT_HALF_H) > 0.0;
    }

    private static void hitTestTableSlots(BlockPos tablePos, float clientAngleDeg,
                                          TableCameraRaycaster.Ray localRay, DurakClientSnapshot snap) {
        List<DurakClientSnapshot.TableSlotView> slots = snap.tableSlots();
        double bestSlotT = Double.MAX_VALUE;
        int bestSlotIdx = -1;
        boolean bestSlotDefense = false;
        for (int i = 0; i < slots.size(); i++) {
            DurakClientSnapshot.TableSlotView slot = slots.get(i);
            SlotPose pose = computeSlotPose(i, slots.size(), tablePos, clientAngleDeg);
            double t = TableCameraRaycaster.intersectCardQuad(
                    localRay, pose.x, pose.y, pose.z, pose.rotYDeg, 0.0F,
                    PLAY_CARD_W * 0.52, PLAY_CARD_H * 0.52);
            boolean hitDefense = false;
            if (slot.defenseCard() != null) {
                double td = TableCameraRaycaster.intersectCardQuad(
                        localRay,
                        pose.x + DEFENSE_OFFSET_X, pose.y + 0.008F, pose.z + DEFENSE_OFFSET_Z,
                        pose.rotYDeg + DEFENSE_ROT_DEG, 0.0F,
                        PLAY_CARD_W * 0.52, PLAY_CARD_H * 0.52);
                if (td > 0.0 && (t < 0.0 || td < t)) {
                    t = td;
                    hitDefense = true;
                }
            }
            if (t > 0.0 && t < bestSlotT) {
                bestSlotT = t;
                bestSlotIdx = i;
                bestSlotDefense = hitDefense;
            }
        }
        hoveredSlotIndex = bestSlotIdx;
        hoveredSlotDefense = bestSlotDefense;
    }
}
