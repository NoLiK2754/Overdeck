package com.overdeck.games.chest.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.util.TableSeatLayout;
import com.overdeck.games.chest.engine.ChestClientSnapshot;
import com.overdeck.games.chest.engine.ChestPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Shared 3D tabletop layout, rank-group hand selection, opponent seat raycast picking,
 * and card-flight animation controller for Sunduchok (Chest).
 */
final class ChestTable3DInteraction {
    static final float HAND_CARD_W = LocalHand3DController.HAND_CARD_W;
    static final float HAND_CARD_H = LocalHand3DController.HAND_CARD_H;

    static final float DECK_X = 0.0F;
    static final float DECK_Z = 0.0F;
    static final float DECK_W = 0.28F;
    static final float DECK_H = 0.40F;

    static final float CHEST_CARD_W = 0.145F;
    static final float CHEST_CARD_H = 0.205F;

    private static final long TRANSFER_FLIGHT_NS = 440_000_000L;
    private static final long DRAW_FLIGHT_NS = 360_000_000L;
    private static final long CHEST_FLIGHT_NS = 460_000_000L;

    record HandCardPose(float x, float y, float z, float yawDeg, float tiltXDeg, float scale) {
    }

    record SeatAnchor(float rimX, float rimZ, float inX, float inZ, float tx, float tz, float yawDeg, boolean endCap) {
        Vec3 pointInward(float insetFromRim, float y) {
            return new Vec3(rimX + inX * insetFromRim, y, rimZ + inZ * insetFromRim);
        }

        Vec3 targetPadPos(float y) {
            return pointInward(endCap ? 0.48F : 0.42F, y);
        }

        Vec3 flightHandPos(float y) {
            return pointInward(-0.22F, y);
        }

        Vec3 chestSlotPos(int index, int totalCount) {
            int perRow = 5;
            int row = index / perRow;
            int col = index % perRow;
            int rowCount = Math.min(perRow, totalCount - row * perRow);
            float spacing = 0.172F;
            float offset = (col - (rowCount - 1) * 0.5F) * spacing;
            float inset = (endCap ? 0.68F : 0.56F) + row * 0.175F;
            float x = rimX + inX * inset + tx * offset;
            float z = rimZ + inZ * inset + tz * offset;
            return new Vec3(x, 0.005F, z);
        }
    }

    record FlightCard(
            Vec3 start,
            Vec3 end,
            float arcHeight,
            float startYawDeg,
            float endYawDeg,
            @Nullable Card faceCard,
            long startNs,
            long durationNs
    ) {
        float progress(long nowNs) {
            if (nowNs <= startNs) return 0.0F;
            if (durationNs <= 0L) return 1.0F;
            return Math.min(1.0F, (float) (nowNs - startNs) / (float) durationNs);
        }
    }

    private static final LocalHand3DController HAND =
            new LocalHand3DController(LocalHand3DController.SeatedOffsetMode.RIM_OFFSET, true);

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static ChestClientSnapshot latestSnapshot;
    @Nullable
    private static Rank selectedRank = null;
    private static int selectedTargetSeatIndex = -1;
    private static int hoveredHandCardId = -1;
    @Nullable
    private static Rank hoveredRank = null;
    private static int hoveredTargetSeatIndex = -1;
    private static int hovered2DTargetSeatIndex = -1;
    private static boolean hoveredDrawPile = false;
    private static boolean hoveredSortButton3D = false;

    private static final Map<UUID, SeatAnchor> seatAnchors = new HashMap<>();
    private static final List<FlightCard> activeFlights = new ArrayList<>();

    private ChestTable3DInteraction() {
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
        selectedRank = null;
        selectedTargetSeatIndex = -1;
        hoveredHandCardId = -1;
        hoveredRank = null;
        hoveredTargetSeatIndex = -1;
        hovered2DTargetSeatIndex = -1;
        hoveredDrawPile = false;
        hoveredSortButton3D = false;
        seatAnchors.clear();
        activeFlights.clear();
        HAND.clearViewState();
    }

    static void clearState() {
        clearViewState();
        HAND.clearState();
    }

    static void setLatestSnapshot(@Nullable ChestClientSnapshot snap) {
        ChestClientSnapshot prev = latestSnapshot;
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
        if (!snap.phase().isInMatch() || snap.phase() == ChestPhase.ROUND_END || snap.spectator()) {
            HAND.resetOrder();
            selectedRank = null;
            selectedTargetSeatIndex = -1;
        } else {
            HAND.syncAndOrder(snap.viewerHand());
            // Keep selectedRank valid only while viewer still holds that rank
            if (selectedRank != null) {
                boolean stillHeld = false;
                for (Card c : snap.viewerHand()) {
                    if (c.rank() == selectedRank) {
                        stillHeld = true;
                        break;
                    }
                }
                if (!stillHeld) {
                    selectedRank = null;
                }
            }
            if (snap.phase() != ChestPhase.CHOOSE_QUERY
                    || !Objects.equals(snap.viewerUuid(), snap.activePlayerUuid())) {
                selectedTargetSeatIndex = -1;
            } else if (selectedTargetSeatIndex >= 0) {
                if (selectedTargetSeatIndex >= snap.players().size()) {
                    selectedTargetSeatIndex = -1;
                } else {
                    ChestClientSnapshot.PlayerView pv = snap.players().get(selectedTargetSeatIndex);
                    if (pv.cardCount() <= 0 || Objects.equals(pv.uuid(), snap.viewerUuid())) {
                        selectedTargetSeatIndex = -1;
                    }
                }
            }
        }
    }

    @Nullable
    static ChestClientSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    static List<Card> getOrderedHand(@Nullable ChestClientSnapshot snap) {
        return snap == null ? List.of() : HAND.syncAndOrder(snap.viewerHand());
    }

    static boolean isSortModeActive() { return HAND.isSortModeActive(); }
    static boolean toggleSortMode() { return HAND.toggleSortMode(); }
    static void setSortModeActive(boolean active) { HAND.setSortModeActive(active); }
    static boolean isDraggingHandCard() { return HAND.isDragging(); }
    static int getDraggingHandCardId() { return HAND.getDraggingCardId(); }
    static boolean beginHandDrag(int cardId) { return HAND.beginDrag(cardId); }
    static boolean dragHandOver(int targetCardId) { return HAND.dragOver(targetCardId); }
    static void endHandDrag() { HAND.endDrag(); }
    static void autoSortHand(@Nullable ChestClientSnapshot snap) {
        if (snap != null) HAND.autoSort(snap.viewerHand(), null);
    }

    static boolean isHoveredSortButton3D() { return hoveredSortButton3D; }
    static boolean shouldShowSortButton(int handCount) { return HAND.shouldShowSortButton(handCount); }
    static HandSortButton3D.ButtonPose computeSortButtonPose(int handCount) { return HAND.computeSortButtonPose(handCount); }
    static float getCurrentHandHideOffsetY() { return HAND.getCurrentHandHideOffsetY(); }
    static float getCurrentHandBaseX() { return HAND.getCurrentHandBaseX(); }
    static float getCurrentHandBaseY() { return HAND.getCurrentHandBaseY(); }
    static float getCurrentHandBaseZ() { return HAND.getCurrentHandBaseZ(); }

    @Nullable
    static Rank getSelectedRank() { return selectedRank; }
    static void setSelectedRank(@Nullable Rank rank) { selectedRank = rank; }

    static int getSelectedTargetSeatIndex() { return selectedTargetSeatIndex; }
    static void setSelectedTargetSeatIndex(int idx) { selectedTargetSeatIndex = idx; }

    static int getHoveredHandCardId() { return hoveredHandCardId; }
    @Nullable
    static Rank getHoveredRank() { return hoveredRank; }
    static int getHoveredTargetSeatIndex() { return hoveredTargetSeatIndex; }
    static int getHovered2DTargetSeatIndex() { return hovered2DTargetSeatIndex; }
    static void setHovered2DTargetSeatIndex(int idx) { hovered2DTargetSeatIndex = idx; }
    static boolean isHoveredDrawPile() { return hoveredDrawPile; }

    static void clearHover() {
        hoveredHandCardId = -1;
        hoveredRank = null;
        hoveredTargetSeatIndex = -1;
        hoveredDrawPile = false;
        hoveredSortButton3D = false;
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        HandFanLayout.CardPose p = HAND.computeCardPose(index, count, cardId);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static SeatAnchor computeSeatAnchor(TableChairSlots.Slot slot) {
        TableSeatLayout.SeatVisualAnchors a = TableSeatLayout.computeSeatAnchors(slot.dx(), slot.dz());
        float inX = a.inwardDirX();
        float inZ = a.inwardDirZ();
        float tx = -inZ;
        float tz = inX;
        float yawDeg = (float) Math.toDegrees(Math.atan2(-inX, -inZ));
        return new SeatAnchor(a.rimX(), a.rimZ(), inX, inZ, tx, tz, yawDeg, a.endCap());
    }

    static void recordSeatAnchor(UUID playerUuid, SeatAnchor anchor) {
        if (playerUuid != null && anchor != null) {
            seatAnchors.put(playerUuid, anchor);
        }
    }

    static void spawnTransferFlights(@Nullable UUID fromUuid, @Nullable UUID toUuid, @Nullable Rank rank, int count) {
        SeatAnchor from = fromUuid != null ? seatAnchors.get(fromUuid) : null;
        SeatAnchor to = toUuid != null ? seatAnchors.get(toUuid) : null;
        if (from == null || to == null || count <= 0) return;
        long now = System.nanoTime();
        int clamped = Math.min(3, count);
        for (int i = 0; i < clamped; i++) {
            float jitter = (i - (clamped - 1) * 0.5F) * 0.08F;
            Vec3 start = from.flightHandPos(0.16F)
                    .add(from.tx() * jitter, 0.0, from.tz() * jitter);
            Vec3 end = to.flightHandPos(0.16F)
                    .add(to.tx() * jitter, 0.0, to.tz() * jitter);
            Card face = rank != null ? new Card(Suit.fromId(i % 4), rank) : null;
            activeFlights.add(new FlightCard(
                    start, end, 0.24F + i * 0.03F,
                    from.yawDeg(), to.yawDeg(),
                    face, now + i * 75_000_000L, TRANSFER_FLIGHT_NS
            ));
        }
    }

    static void spawnDeckDrawFlight(@Nullable UUID drawerUuid) {
        SeatAnchor to = drawerUuid != null ? seatAnchors.get(drawerUuid) : null;
        if (to == null) return;
        long now = System.nanoTime();
        Vec3 start = new Vec3(DECK_X, 0.06F, DECK_Z);
        Vec3 end = to.flightHandPos(0.16F);
        activeFlights.add(new FlightCard(
                start, end, 0.22F,
                0.0F, to.yawDeg(),
                null, now, DRAW_FLIGHT_NS
        ));
    }

    static void spawnChestCollectFlight(@Nullable UUID collectorUuid, int newChestCount) {
        SeatAnchor anchor = collectorUuid != null ? seatAnchors.get(collectorUuid) : null;
        if (anchor == null) return;
        long now = System.nanoTime();
        int total = Math.max(1, newChestCount);
        Vec3 start = anchor.flightHandPos(0.20F);
        Vec3 end = anchor.chestSlotPos(total - 1, total).add(0.0, 0.025, 0.0);
        // Always fly face-down so opponents cannot see the rank of a newly formed chest
        activeFlights.add(new FlightCard(
                start, end, 0.18F,
                anchor.yawDeg(), anchor.yawDeg(),
                null, now, CHEST_FLIGHT_NS
        ));
    }

    static List<FlightCard> getActiveFlights(long nowNs) {
        Iterator<FlightCard> it = activeFlights.iterator();
        while (it.hasNext()) {
            FlightCard f = it.next();
            if (nowNs >= f.startNs() + f.durationNs()) {
                it.remove();
            }
        }
        return activeFlights;
    }

    static void advanceAnimations() {
        List<Card> orderedHand = latestSnapshot != null ? getOrderedHand(latestSnapshot) : null;
        // Pass -1 for single selected cardId; ChestWorldRenderer applies clean rank-group lift & highlight
        HAND.advanceAnimations(activeTablePos, orderedHand, -1, hoveredHandCardId, false);
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        hoveredHandCardId = -1;
        hoveredRank = null;
        hoveredTargetSeatIndex = -1;
        hovered2DTargetSeatIndex = -1;
        hoveredDrawPile = false;
        hoveredSortButton3D = false;
        if (blocked || activeTablePos == null || latestSnapshot == null) {
            return;
        }
        ChestClientSnapshot snap = latestSnapshot;
        if (snap.phase() == ChestPhase.LOBBY || snap.phase() == ChestPhase.PAUSED || snap.phase() == ChestPhase.ROUND_END) {
            return;
        }

        TableCameraRaycaster.Ray worldRay = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (worldRay == null) {
            return;
        }

        TableCameraRaycaster.Ray localRay = TableClientTransform.worldRayToLocal(activeTablePos, worldRay);

        // 1. Local 3D hand & sort button (seated players only)
        if (!snap.spectator()) {
            List<Card> orderedHand = getOrderedHand(snap);
            if (HAND.hitTestSortButton(localRay, orderedHand.size())) {
                hoveredSortButton3D = true;
                return;
            }
            int hitHand = HAND.hitTestHandCard(localRay, orderedHand);
            if (hitHand >= 0) {
                hoveredHandCardId = hitHand;
                hoveredRank = Card.fromId(hitHand).rank();
                return;
            }
        }

        // 2. Opponent 3D player/bot models (unrotated world tabletop frame) when it's local player's CHOOSE_QUERY turn.
        // Raycast strictly against the seated player/bot body bounds (outside the table rim) so hovering
        // over tabletop chip stacks near the seat never triggers opponent selection.
        boolean canPickTarget = !snap.spectator()
                && !HAND.isSortModeActive()
                && snap.phase() == ChestPhase.CHOOSE_QUERY
                && Objects.equals(snap.viewerUuid(), snap.activePlayerUuid());
        if (canPickTarget) {
            Level level = Minecraft.getInstance().level;
            if (level != null) {
                TableCameraRaycaster.Ray unrotRay = TableClientTransform.worldRayToLocal(activeTablePos, worldRay, 0.0F);
                Vec3 rayEnd = unrotRay.origin().add(unrotRay.dir().scale(16.0));
                double tableCenterX = activeTablePos.getX() + 0.5;
                double tableTopY = activeTablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;
                double tableCenterZ = activeTablePos.getZ() + 0.5;
                double floorY = -TableBlockEntityRenderer.TABLE_TOP_Y;

                List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, activeTablePos);
                double bestDistSq = Double.MAX_VALUE;
                int bestIdx = -1;

                for (int i = 0; i < snap.players().size(); i++) {
                    ChestClientSnapshot.PlayerView pv = snap.players().get(i);
                    if (Objects.equals(pv.uuid(), snap.viewerUuid()) || pv.cardCount() <= 0) {
                        continue;
                    }
                    int slotIdx = pv.chairSlotIndex();
                    if (slotIdx < 0 || slotIdx >= tableSlots.size()) {
                        continue;
                    }
                    TableChairSlots.Slot slot = tableSlots.get(slotIdx);

                    AABB targetBox;
                    Player remote = (!BotIdentityRegistry.isBotUuid(pv.uuid()))
                            ? level.getPlayerByUUID(pv.uuid())
                            : null;
                    if (remote != null) {
                        targetBox = remote.getBoundingBox()
                                .inflate(0.10, 0.08, 0.10)
                                .move(-tableCenterX, -tableTopY, -tableCenterZ);
                    } else {
                        targetBox = new AABB(
                                slot.dx() - 0.42, floorY + 0.15, slot.dz() - 0.42,
                                slot.dx() + 0.42, floorY + 1.85, slot.dz() + 0.42);
                    }

                    var hitOpt = targetBox.clip(unrotRay.origin(), rayEnd);
                    if (hitOpt.isPresent()) {
                        double dSq = unrotRay.origin().distanceToSqr(hitOpt.get());
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            bestIdx = i;
                        }
                    }
                }

                if (bestIdx >= 0) {
                    hoveredTargetSeatIndex = bestIdx;
                    return;
                }
            }
        }

        // 3. Center draw pile hover (for tooltip)
        if (snap.drawPileCount() > 0) {
            double tDeck = TableCameraRaycaster.intersectCardQuad(
                    localRay, DECK_X, 0.03F, DECK_Z, 0.0F, 0.0F, DECK_W * 0.58, DECK_H * 0.58);
            if (tDeck > 0.0) {
                hoveredDrawPile = true;
            }
        }
    }
}
