package com.overdeck.games.devyatka.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.games.devyatka.engine.DevyatkaClientSnapshot;
import com.overdeck.games.devyatka.engine.DevyatkaDeckSize;
import com.overdeck.games.devyatka.engine.DevyatkaPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Shared 3D tabletop layout, cascade slot geometry, animation state, and raycast picking
 * for Devyatka (Nines). Fits 4 suit cascades comfortably inside the 3x3 round table without
 * overlapping the radio, snow globe, or local 3D hand.
 */
final class DevyatkaTable3DInteraction {
    static final float HAND_CARD_W = LocalHand3DController.HAND_CARD_W;
    static final float HAND_CARD_H = LocalHand3DController.HAND_CARD_H;

    // Alternating black/red suit row order from far (-Z) to near (+Z), shifted upward so the
    // near diamonds row stays well above two-row hands in top-down view
    static final Suit[] ROW_SUITS = {Suit.SPADES, Suit.HEARTS, Suit.CLUBS, Suit.DIAMONDS};
    static final float ROW_BASE_Z = -0.54F;
    static final float ROW_STEP_Z = 0.295F;

    static final float CARD_W_36 = 0.20F;
    static final float CARD_H_36 = 0.28F;
    static final float STEP_X_36 = 0.145F;
    static final float CENTER_X_36 = -0.145F;

    static final float CARD_W_52 = 0.185F;
    static final float CARD_H_52 = 0.26F;
    static final float STEP_X_52 = 0.122F;
    static final float CENTER_X_52 = 0.122F;

    record HandCardPose(float x, float y, float z, float yawDeg, float tiltXDeg, float scale) {
    }

    record BoardSlotPose(float x, float y, float z, float w, float h) {
    }

    private static final LocalHand3DController HAND =
            new LocalHand3DController(LocalHand3DController.SeatedOffsetMode.RIM_OFFSET, true);

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static DevyatkaClientSnapshot latestSnapshot;
    private static int selectedCardId = -1;
    private static int hoveredHandCardId = -1;
    private static int hoveredTargetCardId = -1;
    private static int hoveredBoardCardId = -1;
    @Nullable
    private static Suit hoveredUnopenedSuit = null;
    private static boolean hoveredSortButton3D = false;

    private DevyatkaTable3DInteraction() {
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
        hoveredTargetCardId = -1;
        hoveredBoardCardId = -1;
        hoveredUnopenedSuit = null;
        hoveredSortButton3D = false;
        HAND.clearViewState();
    }

    static void clearState() {
        clearViewState();
        HAND.clearState();
    }

    static void setLatestSnapshot(@Nullable DevyatkaClientSnapshot snap) {
        DevyatkaClientSnapshot prev = latestSnapshot;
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
        if (!snap.phase().isInMatch() || snap.phase() == DevyatkaPhase.ROUND_END || snap.spectator()) {
            HAND.resetOrder();
        } else {
            HAND.syncAndOrder(snap.viewerHand());
        }
    }

    @Nullable
    static DevyatkaClientSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    static List<Card> getOrderedHand(@Nullable DevyatkaClientSnapshot snap) {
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

    static void autoSortHand(@Nullable DevyatkaClientSnapshot snap) {
        if (snap != null) {
            HAND.autoSort(snap.viewerHand(), null);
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

    static int getHoveredTargetCardId() {
        return hoveredTargetCardId;
    }

    static int getHoveredBoardCardId() {
        return hoveredBoardCardId;
    }

    @Nullable
    static Suit getHoveredUnopenedSuit() {
        return hoveredUnopenedSuit;
    }

    static boolean isLegalCard(@Nullable DevyatkaClientSnapshot snap, int cardId) {
        return snap != null && snap.canPlayCard() && snap.legalCardIds().contains(cardId);
    }

    static int suitRowIndex(Suit suit) {
        for (int i = 0; i < ROW_SUITS.length; i++) {
            if (ROW_SUITS[i] == suit) {
                return i;
            }
        }
        return 0;
    }

    static BoardSlotPose computeBoardSlotPose(Suit suit, Rank rank, DevyatkaDeckSize deckSize) {
        boolean deck52 = deckSize == DevyatkaDeckSize.DECK_52;
        float w = deck52 ? CARD_W_52 : CARD_W_36;
        float h = deck52 ? CARD_H_52 : CARD_H_36;
        float stepX = deck52 ? STEP_X_52 : STEP_X_36;
        float centerX = deck52 ? CENTER_X_52 : CENTER_X_36;

        int row = suitRowIndex(suit);
        int offsetFromNine = rank.getValue() - Rank.NINE.getValue();
        float x = centerX + offsetFromNine * stepX;
        float z = ROW_BASE_Z + row * ROW_STEP_Z;
        // Cards grow outward from 9; outer cards sit slightly higher so their full face & corner index stay visible
        float y = 0.004F + Math.abs(offsetFromNine) * 0.0024F + (offsetFromNine > 0 ? 0.0008F : 0.0F);
        return new BoardSlotPose(x, y, z, w, h);
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        HandFanLayout.CardPose p = HAND.computeCardPose(index, count, cardId);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static void advanceAnimations() {
        List<Card> orderedHand = latestSnapshot != null ? getOrderedHand(latestSnapshot) : null;
        HAND.advanceAnimations(activeTablePos, orderedHand, selectedCardId, hoveredHandCardId, false);
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        hoveredHandCardId = -1;
        hoveredTargetCardId = -1;
        hoveredBoardCardId = -1;
        hoveredUnopenedSuit = null;
        hoveredSortButton3D = false;
        if (blocked || activeTablePos == null || latestSnapshot == null) {
            return;
        }
        DevyatkaClientSnapshot snap = latestSnapshot;
        if (snap.phase() == DevyatkaPhase.LOBBY || snap.phase() == DevyatkaPhase.PAUSED || snap.phase() == DevyatkaPhase.ROUND_END) {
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

            if (!HAND.isSortModeActive() && snap.canPlayCard() && !snap.legalCardIds().isEmpty()) {
                // If a legal card is selected, prioritize its target slot; otherwise allow hovering any legal slot
                if (selectedCardId >= 0 && snap.legalCardIds().contains(selectedCardId)) {
                    Card sel = Card.fromId(selectedCardId);
                    BoardSlotPose pose = computeBoardSlotPose(sel.suit(), sel.rank(), snap.deckSize());
                    if (TableCameraRaycaster.intersectCardQuad(
                            localRay, pose.x(), pose.y() + 0.005F, pose.z(), 0.0F, 0.0F,
                            pose.w() * 0.62, pose.h() * 0.58) > 0.0) {
                        hoveredTargetCardId = selectedCardId;
                        return;
                    }
                }
                for (int legalId : snap.legalCardIds()) {
                    Card c = Card.fromId(legalId);
                    BoardSlotPose pose = computeBoardSlotPose(c.suit(), c.rank(), snap.deckSize());
                    if (TableCameraRaycaster.intersectCardQuad(
                            localRay, pose.x(), pose.y() + 0.005F, pose.z(), 0.0F, 0.0F,
                            pose.w() * 0.58, pose.h() * 0.54) > 0.0) {
                        hoveredTargetCardId = legalId;
                        return;
                    }
                }
            }
        }

        // Hit-test face-up cards already placed on the 4 suit tracks (closest ray hit wins)
        double bestT = Double.MAX_VALUE;
        int bestBoardCardId = -1;
        for (DevyatkaClientSnapshot.TrackView tv : snap.tracks()) {
            if (!tv.opened() || tv.low() == null || tv.high() == null) {
                continue;
            }
            for (Rank rank : Rank.values()) {
                if (rank.getValue() < tv.low().getValue() || rank.getValue() > tv.high().getValue()) {
                    continue;
                }
                BoardSlotPose pose = computeBoardSlotPose(tv.suit(), rank, snap.deckSize());
                double t = TableCameraRaycaster.intersectCardQuad(
                        localRay, pose.x(), pose.y(), pose.z(), 0.0F, 0.0F,
                        pose.w() * 0.50, pose.h() * 0.50);
                if (t > 0.0 && t < bestT) {
                    bestT = t;
                    bestBoardCardId = new Card(tv.suit(), rank).getId();
                }
            }
        }
        if (bestBoardCardId >= 0) {
            hoveredBoardCardId = bestBoardCardId;
            return;
        }

        // Fallback: hover unopened suit center markers to show deck-colored suit tooltip
        for (DevyatkaClientSnapshot.TrackView tv : snap.tracks()) {
            if (!tv.opened()) {
                BoardSlotPose centerPose = computeBoardSlotPose(tv.suit(), Rank.NINE, snap.deckSize());
                if (TableCameraRaycaster.intersectCardQuad(
                        localRay, centerPose.x(), centerPose.y() + 0.004F, centerPose.z(), 0.0F, 0.0F,
                        centerPose.w() * 0.54, centerPose.h() * 0.54) > 0.0) {
                    hoveredUnopenedSuit = tv.suit();
                    return;
                }
            }
        }
    }
}
