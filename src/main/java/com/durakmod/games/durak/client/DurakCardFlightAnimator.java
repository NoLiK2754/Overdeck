package com.durakmod.games.durak.client;

import com.durakmod.core.card.Card;
import com.durakmod.core.client.TableBlockEntityRenderer;
import com.durakmod.core.client.camera.TableCameraManager;
import com.durakmod.core.client.render.CardRenderer;
import com.durakmod.core.client.render.TableClientTransform;
import com.durakmod.core.lobby.BotIdentityRegistry;
import com.durakmod.core.table.block.TableChairSlots;
import com.durakmod.games.durak.engine.DurakClientSnapshot;
import com.durakmod.games.durak.engine.DurakWorldRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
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
 * Animates played Durak attack and defense cards flying in world space (relative to the table center)
 * from the real physical seat/hand of the player or bot to the client's rotated tabletop slot.
 */
final class DurakCardFlightAnimator {
    private static final long FLIGHT_DURATION_NS = 220_000_000L;
    private static final float ARC_HEIGHT = 0.18F;

    private static final Map<BlockPos, TableFlights> FLIGHTS = new HashMap<>();

    private static final class TableFlights {
        @Nullable
        DurakWorldRenderState lastState;
        final List<FlyingCard> active = new ArrayList<>();
    }

    private static final class FlyingCard {
        final int slotIndex;
        final boolean isDefense;
        final Card card;
        final Vec3 startPos;
        final float startYawDeg;
        Vec3 localEndPos;
        float localEndYawDeg;
        final long startTimeNs;

        FlyingCard(int slotIndex,
                   boolean isDefense,
                   Card card,
                   Vec3 startPos,
                   float startYawDeg,
                   Vec3 localEndPos,
                   float localEndYawDeg,
                   long startTimeNs) {
            this.slotIndex = slotIndex;
            this.isDefense = isDefense;
            this.card = card;
            this.startPos = startPos;
            this.startYawDeg = startYawDeg;
            this.localEndPos = localEndPos;
            this.localEndYawDeg = localEndYawDeg;
            this.startTimeNs = startTimeNs;
        }
    }

    private record StartPose(Vec3 pos, float yawDeg) {
    }

    private DurakCardFlightAnimator() {
    }

    static void observe(BlockPos tablePos,
                        @Nullable DurakWorldRenderState state,
                        float clientAngleDeg,
                        float partialTick,
                        @Nullable DurakClientSnapshot localSnap,
                        long nowNs) {
        BlockPos key = tablePos.immutable();
        if (state == null || !state.isMatchActive()) {
            clear(key);
            return;
        }

        TableFlights tf = FLIGHTS.computeIfAbsent(key, k -> new TableFlights());
        DurakWorldRenderState prev = tf.lastState;
        if (prev == state) {
            return;
        }
        tf.lastState = state;

        if (prev == null || !prev.isMatchActive()) {
            tf.active.clear();
            return;
        }

        List<DurakClientSnapshot.TableSlotView> curSlots = state.tableSlots();
        List<DurakClientSnapshot.TableSlotView> prevSlots = prev.tableSlots();
        if (curSlots.isEmpty()) {
            tf.active.clear();
            return;
        }

        int slotCount = curSlots.size();

        // Remove expired or out-of-range flights, and keep remaining destinations aligned with slot layout
        Iterator<FlyingCard> it = tf.active.iterator();
        while (it.hasNext()) {
            FlyingCard fc = it.next();
            if (nowNs - fc.startTimeNs >= FLIGHT_DURATION_NS || fc.slotIndex >= slotCount) {
                it.remove();
            } else {
                DurakTable3DInteraction.SlotPose sp = DurakTable3DInteraction.computeSlotPose(fc.slotIndex, slotCount);
                if (fc.isDefense) {
                    fc.localEndPos = new Vec3(
                            sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                            sp.y() + 0.008F,
                            sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                    fc.localEndYawDeg = sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG;
                } else {
                    fc.localEndPos = new Vec3(sp.x(), sp.y(), sp.z());
                    fc.localEndYawDeg = sp.rotYDeg();
                }
            }
        }

        DurakWorldRenderState.SeatVisual attackerSeat = findAttackActor(prev, state);
        DurakWorldRenderState.SeatVisual defenderSeat = findDefenderSeat(state, prev);

        for (int i = 0; i < slotCount; i++) {
            DurakClientSnapshot.TableSlotView curSlot = curSlots.get(i);
            DurakClientSnapshot.TableSlotView prevSlot = i < prevSlots.size() ? prevSlots.get(i) : null;
            DurakTable3DInteraction.SlotPose sp = DurakTable3DInteraction.computeSlotPose(i, slotCount);

            if (curSlot.attackCard() != null
                    && (prevSlot == null || !Objects.equals(prevSlot.attackCard(), curSlot.attackCard()))) {
                StartPose start = computeSeatHandStartPose(tablePos, attackerSeat, clientAngleDeg, partialTick, localSnap);
                Vec3 localEnd = new Vec3(sp.x(), sp.y(), sp.z());
                replaceFlight(tf.active, new FlyingCard(
                        i, false, curSlot.attackCard(), start.pos(), start.yawDeg(), localEnd, sp.rotYDeg(), nowNs));
            }

            if (curSlot.defenseCard() != null
                    && (prevSlot == null || !Objects.equals(prevSlot.defenseCard(), curSlot.defenseCard()))) {
                StartPose start = computeSeatHandStartPose(tablePos, defenderSeat, clientAngleDeg, partialTick, localSnap);
                Vec3 localEnd = new Vec3(
                        sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                        sp.y() + 0.008F,
                        sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                float localEndYaw = sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG;
                replaceFlight(tf.active, new FlyingCard(
                        i, true, curSlot.defenseCard(), start.pos(), start.yawDeg(), localEnd, localEndYaw, nowNs));
            }
        }
    }

    static boolean isCardInFlight(BlockPos tablePos, int slotIndex, boolean isDefense, long nowNs) {
        TableFlights tf = FLIGHTS.get(tablePos);
        if (tf == null || tf.active.isEmpty()) {
            return false;
        }
        for (FlyingCard fc : tf.active) {
            if (fc.slotIndex == slotIndex && fc.isDefense == isDefense
                    && (nowNs - fc.startTimeNs) < FLIGHT_DURATION_NS) {
                return true;
            }
        }
        return false;
    }

    static void renderFlyingCards(BlockPos tablePos,
                                  float clientAngleDeg,
                                  long nowNs,
                                  PoseStack poseStack,
                                  MultiBufferSource bufferSource,
                                  int packedLight) {
        TableFlights tf = FLIGHTS.get(tablePos);
        if (tf == null || tf.active.isEmpty()) {
            return;
        }

        Iterator<FlyingCard> it = tf.active.iterator();
        while (it.hasNext()) {
            FlyingCard fc = it.next();
            long elapsed = nowNs - fc.startTimeNs;
            if (elapsed >= FLIGHT_DURATION_NS) {
                it.remove();
                continue;
            }

            float u = Mth.clamp(elapsed / (float) FLIGHT_DURATION_NS, 0.0F, 1.0F);
            float inv = 1.0F - u;
            float ease = 1.0F - inv * inv * inv;
            float arcY = 4.0F * u * inv * ARC_HEIGHT;

            Vec3 endWorldRel = TableClientTransform.rotateY(fc.localEndPos, clientAngleDeg);
            float x = (float) Mth.lerp(ease, fc.startPos.x, endWorldRel.x);
            float y = (float) Mth.lerp(ease, fc.startPos.y, endWorldRel.y) + arcY;
            float z = (float) Mth.lerp(ease, fc.startPos.z, endWorldRel.z);

            float targetYaw = clientAngleDeg + fc.localEndYawDeg;
            float deltaYaw = Mth.wrapDegrees(targetYaw - fc.startYawDeg);
            float yaw = fc.startYawDeg + deltaYaw * ease;

            TableBlockEntityRenderer.renderFlatQuad(
                    poseStack,
                    bufferSource,
                    CardRenderer.getCardTexture(fc.card),
                    x, y, z,
                    DurakTable3DInteraction.PLAY_CARD_W,
                    DurakTable3DInteraction.PLAY_CARD_H,
                    yaw,
                    packedLight);
        }
    }

    static void clear(BlockPos tablePos) {
        FLIGHTS.remove(tablePos);
    }

    static void clearAll() {
        FLIGHTS.clear();
    }

    private static void replaceFlight(List<FlyingCard> list, FlyingCard next) {
        list.removeIf(fc -> fc.slotIndex == next.slotIndex && fc.isDefense == next.isDefense);
        list.add(next);
    }

    @Nullable
    private static DurakWorldRenderState.SeatVisual findAttackActor(DurakWorldRenderState prev,
                                                                    DurakWorldRenderState cur) {
        Map<UUID, Integer> prevCounts = new HashMap<>();
        for (DurakWorldRenderState.SeatVisual seat : prev.seats()) {
            prevCounts.put(seat.playerUuid(), seat.cardCount());
        }
        for (DurakWorldRenderState.SeatVisual seat : cur.seats()) {
            if (seat.defender()) {
                continue;
            }
            Integer oldCount = prevCounts.get(seat.playerUuid());
            if (oldCount != null && seat.cardCount() < oldCount) {
                return seat;
            }
        }
        for (DurakWorldRenderState.SeatVisual seat : cur.seats()) {
            if (seat.mainAttacker()) {
                return seat;
            }
        }
        for (DurakWorldRenderState.SeatVisual seat : prev.seats()) {
            if (seat.mainAttacker()) {
                return seat;
            }
        }
        return null;
    }

    @Nullable
    private static DurakWorldRenderState.SeatVisual findDefenderSeat(DurakWorldRenderState cur,
                                                                     DurakWorldRenderState prev) {
        for (DurakWorldRenderState.SeatVisual seat : cur.seats()) {
            if (seat.defender()) {
                return seat;
            }
        }
        for (DurakWorldRenderState.SeatVisual seat : prev.seats()) {
            if (seat.defender()) {
                return seat;
            }
        }
        return null;
    }

    private static StartPose computeSeatHandStartPose(BlockPos tablePos,
                                                      @Nullable DurakWorldRenderState.SeatVisual seat,
                                                      float clientAngleDeg,
                                                      float partialTick,
                                                      @Nullable DurakClientSnapshot localSnap) {
        if (seat == null) {
            return new StartPose(new Vec3(0.0, 0.25, 0.0), clientAngleDeg);
        }

        boolean isLocalHandVisible = localSnap != null
                && !localSnap.spectator()
                && Objects.equals(seat.playerUuid(), localSnap.viewerUuid())
                && !TableCameraManager.isFreeLookActive();
        if (isLocalHandVisible) {
            Vec3 localHandBase = new Vec3(
                    DurakTable3DInteraction.getCurrentHandBaseX(),
                    DurakTable3DInteraction.getCurrentHandBaseY(),
                    DurakTable3DInteraction.getCurrentHandBaseZ());
            Vec3 worldRel = TableClientTransform.rotateY(localHandBase, clientAngleDeg);
            return new StartPose(worldRel, clientAngleDeg + DurakTable3DInteraction.getCurrentHandBaseYawDeg());
        }

        TableChairSlots.Slot chairSlot = TableChairSlots.findClosestSlotToAngle(seat.angleRad());
        float yawRad = TableChairSlots.yawRadForFacing(chairSlot.facing());
        float yawDeg = (float) Math.toDegrees(yawRad);

        if (BotIdentityRegistry.isBotUuid(seat.playerUuid())) {
            Vec3 forwardOffset = TableClientTransform.rotateY(new Vec3(0.0, 0.0, -0.40), yawDeg);
            Vec3 pos = new Vec3(
                    chairSlot.dx() + forwardOffset.x,
                    1.12F - TableBlockEntityRenderer.TABLE_TOP_Y,
                    chairSlot.dz() + forwardOffset.z);
            return new StartPose(pos, yawDeg);
        }

        Level level = Minecraft.getInstance().level;
        Player remote = level != null ? level.getPlayerByUUID(seat.playerUuid()) : null;
        Vec3 forwardOffset = TableClientTransform.rotateY(new Vec3(0.0, 0.0, -0.38), yawDeg);
        if (remote != null && !seat.leftTable()) {
            double wx = Mth.lerp(partialTick, remote.xo, remote.getX());
            double wy = Mth.lerp(partialTick, remote.yo, remote.getY());
            double wz = Mth.lerp(partialTick, remote.zo, remote.getZ());
            double px = wx - (tablePos.getX() + 0.5D);
            double py = (wy + 0.92D) - (tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y);
            double pz = wz - (tablePos.getZ() + 0.5D);
            return new StartPose(new Vec3(px + forwardOffset.x, py, pz + forwardOffset.z), yawDeg);
        }

        Vec3 fallbackPos = new Vec3(
                chairSlot.dx() + forwardOffset.x,
                1.12F - TableBlockEntityRenderer.TABLE_TOP_Y,
                chairSlot.dz() + forwardOffset.z);
        return new StartPose(fallbackPos, yawDeg);
    }
}
