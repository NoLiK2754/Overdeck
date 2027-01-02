package com.overdeck.games.poker.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.util.TableSeatLayout;
import com.overdeck.games.poker.engine.PokerClientSnapshot;
import com.overdeck.games.poker.engine.PokerPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Shared 3D tabletop layout, community-card geometry, animation state, and raycast hover picking
 * for Texas Hold'em Poker.
 */
final class PokerTable3DInteraction {
    static final float HAND_CARD_W = LocalHand3DController.HAND_CARD_W;
    static final float HAND_CARD_H = LocalHand3DController.HAND_CARD_H;

    // 5 community cards centered horizontally: Flop (0,1,2) + Turn (3) + River (4)
    static final float COMM_CARD_W = 0.28F;
    static final float COMM_CARD_H = 0.39F;
    static final float COMM_STEP_X = 0.325F;
    static final float COMM_GROUP_GAP = 0.032F;
    static final float COMM_CENTER_Z = -0.02F;

    static final float ENDCAP_COMM_CARD_W = 0.22F;
    static final float ENDCAP_COMM_CARD_H = 0.31F;
    static final float ENDCAP_COMM_STEP_X = 0.250F;
    static final float ENDCAP_COMM_GROUP_GAP = 0.024F;

    record HandCardPose(float x, float y, float z, float yawDeg, float tiltXDeg, float scale) {
    }

    record CommunitySlotPose(float x, float y, float z, float w, float h) {
    }

    record HoveredPokerChips(
            boolean isPot,
            boolean isStreetBet,
            @Nullable UUID ownerUuid,
            String ownerName,
            int chips,
            int streetBet,
            boolean dealer
    ) {
    }

    private static final LocalHand3DController HAND =
            new LocalHand3DController(LocalHand3DController.SeatedOffsetMode.RIM_OFFSET, false);

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static PokerClientSnapshot latestSnapshot;
    private static int hoveredHandCardId = -1;
    private static int hoveredCommunityCardId = -1;
    @Nullable
    private static HoveredPokerChips hoveredChips = null;

    private PokerTable3DInteraction() {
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
        hoveredHandCardId = -1;
        hoveredCommunityCardId = -1;
        hoveredChips = null;
        HAND.clearViewState();
    }

    static void clearState() {
        clearViewState();
        HAND.clearState();
    }

    static void setLatestSnapshot(@Nullable PokerClientSnapshot snap) {
        latestSnapshot = snap;
        if (snap == null || !snap.phase().isInMatch() || snap.spectator()) {
            HAND.resetOrder();
        } else {
            HAND.syncAndOrder(snap.viewerHoleCards());
        }
    }

    @Nullable
    static PokerClientSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    static List<Card> getOrderedHoleCards(@Nullable PokerClientSnapshot snap) {
        return snap == null ? List.of() : HAND.syncAndOrder(snap.viewerHoleCards());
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

    static int getHoveredHandCardId() {
        return hoveredHandCardId;
    }

    static int getHoveredCommunityCardId() {
        return hoveredCommunityCardId;
    }

    @Nullable
    static HoveredPokerChips getHoveredChips() {
        return hoveredChips;
    }

    static CommunitySlotPose computeCommunitySlotPose(int index, BlockPos tablePos, float clientAngleDeg) {
        boolean endCap = TableClientTransform.isEndCapView(tablePos, clientAngleDeg);
        return computeCommunitySlotPose(index, endCap);
    }

    static CommunitySlotPose computeCommunitySlotPose(int index) {
        boolean endCap = activeTablePos != null
                && TableClientTransform.isEndCapView(activeTablePos, TableClientTransform.getClientAngleDegrees(activeTablePos));
        return computeCommunitySlotPose(index, endCap);
    }

    private static CommunitySlotPose computeCommunitySlotPose(int index, boolean endCap) {
        float w = endCap ? ENDCAP_COMM_CARD_W : COMM_CARD_W;
        float h = endCap ? ENDCAP_COMM_CARD_H : COMM_CARD_H;
        float step = endCap ? ENDCAP_COMM_STEP_X : COMM_STEP_X;
        float gap = endCap ? ENDCAP_COMM_GROUP_GAP : COMM_GROUP_GAP;

        // Slight visual breathing room between Flop (0,1,2), Turn (3), and River (4)
        float baseX = (index - 2.0F) * step;
        if (index >= 3) {
            baseX += gap;
        }
        if (index >= 4) {
            baseX += gap;
        }
        // Re-center overall 5-card strip around X=0
        baseX -= gap * 0.7F;
        return new CommunitySlotPose(baseX, 0.0045F, COMM_CENTER_Z, w, h);
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        HandFanLayout.CardPose p = HAND.computeCardPose(index, count, cardId);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static void advanceAnimations() {
        List<Card> orderedHand = latestSnapshot != null ? getOrderedHoleCards(latestSnapshot) : null;
        HAND.advanceAnimations(activeTablePos, orderedHand, -1, hoveredHandCardId, false);
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        hoveredHandCardId = -1;
        hoveredCommunityCardId = -1;
        hoveredChips = null;
        if (blocked || activeTablePos == null || latestSnapshot == null) {
            return;
        }
        PokerClientSnapshot snap = latestSnapshot;
        if (snap.phase() == PokerPhase.LOBBY || snap.phase() == PokerPhase.PAUSED_MISSING_PLAYER) {
            return;
        }

        TableCameraRaycaster.Ray ray = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (ray == null) {
            return;
        }
        TableCameraRaycaster.Ray localRay = TableClientTransform.worldRayToLocal(activeTablePos, ray);

        if (!snap.spectator() && !snap.viewerHoleCards().isEmpty()) {
            List<Card> ordered = getOrderedHoleCards(snap);
            int hitHand = HAND.hitTestHandCard(localRay, ordered);
            if (hitHand >= 0) {
                hoveredHandCardId = hitHand;
                return;
            }
        }

        List<Card> community = snap.communityCards();
        for (int i = 0; i < community.size(); i++) {
            CommunitySlotPose pose = computeCommunitySlotPose(i);
            if (TableCameraRaycaster.intersectCardQuad(
                    localRay, pose.x(), pose.y(), pose.z(), 0.0F, 0.0F,
                    pose.w() * 0.52, pose.h() * 0.52) > 0.0) {
                hoveredCommunityCardId = community.get(i).getId();
                return;
            }
        }

        // Raycast against 3D poker chips (central pot in client-local space, seat stacks & bets in world-local space)
        if (Math.abs(localRay.dir().y) > 1e-5) {
            double tLocal = (0.025 - localRay.origin().y) / localRay.dir().y;
            if (tLocal > 0.0 && tLocal <= 14.0 && snap.potTotal() > 0) {
                Vec3 localHit = localRay.origin().add(localRay.dir().scale(tLocal));
                double dx = localHit.x;
                double dz = localHit.z - (-0.42);
                if (dx * dx + dz * dz <= 0.19 * 0.19) {
                    hoveredChips = new HoveredPokerChips(true, false, null, "", snap.potTotal(), 0, false);
                    return;
                }
            }
        }

        Level level = Minecraft.getInstance().level;
        if (level != null && Math.abs(ray.dir().y) > 1e-5) {
            double planeY = activeTablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y + 0.025;
            double tWorld = (planeY - ray.origin().y) / ray.dir().y;
            if (tWorld > 0.0 && tWorld <= 14.0) {
                Vec3 hit = ray.origin().add(ray.dir().scale(tWorld));
                double wx = hit.x - (activeTablePos.getX() + 0.5);
                double wz = hit.z - (activeTablePos.getZ() + 0.5);
                List<TableChairSlots.Slot> slots = TableChairSlots.getSlotsForTable(level, activeTablePos);
                HoveredPokerChips best = null;
                double bestDistSq = 0.24 * 0.24;

                for (PokerClientSnapshot.SeatView seat : snap.seats()) {
                    int sIdx = seat.chairSlotIndex();
                    if (sIdx < 0 || sIdx >= slots.size()) {
                        continue;
                    }
                    TableChairSlots.Slot slot = slots.get(sIdx);
                    TableSeatLayout.SeatVisualAnchors anchors = TableSeatLayout.computeSeatAnchors(slot.dx(), slot.dz());

                    if (seat.chips() > 0) {
                        double dx = wx - anchors.chipsX();
                        double dz = wz - anchors.chipsZ();
                        double d2 = dx * dx + dz * dz;
                        if (d2 < bestDistSq) {
                            bestDistSq = d2;
                            best = new HoveredPokerChips(false, false, seat.uuid(), seat.name(),
                                    seat.chips(), seat.streetBet(), seat.dealer());
                        }
                    }
                    if (seat.streetBet() > 0) {
                        double bx = anchors.chipsX() * 0.68;
                        double bz = anchors.chipsZ() * 0.68;
                        double dx = wx - bx;
                        double dz = wz - bz;
                        double d2 = dx * dx + dz * dz;
                        if (d2 < bestDistSq && d2 <= 0.16 * 0.16) {
                            bestDistSq = d2;
                            best = new HoveredPokerChips(false, true, seat.uuid(), seat.name(),
                                    seat.chips(), seat.streetBet(), seat.dealer());
                        }
                    }
                }
                hoveredChips = best;
            }
        }
    }
}
