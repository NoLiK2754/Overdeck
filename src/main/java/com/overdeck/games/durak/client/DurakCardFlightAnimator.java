package com.overdeck.games.durak.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGamePhase;
import com.overdeck.games.durak.engine.DurakWorldRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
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
 * Animates Durak cards flying in 3D world space (relative to the table center) across all stages:
 * dealing, attack/defense/throw-in/transfer, discard sweep, defender take, bluff return,
 * deck draw, and the first-round trump card proof reveal.
 */
final class DurakCardFlightAnimator {
    private static final long FLIGHT_DURATION_NS = 220_000_000L;
    private static final long DEAL_DURATION_NS = 260_000_000L;
    private static final long DEAL_STAGGER_NS = 35_000_000L;
    private static final long SWEEP_DURATION_NS = 260_000_000L;
    private static final long SWEEP_STAGGER_NS = 25_000_000L;
    private static final long PROOF_LIFT_NS = 300_000_000L;
    private static final long PROOF_HOLD_NS = 1_150_000_000L;
    private static final long PROOF_RETURN_NS = 350_000_000L;
    private static final long PROOF_TOTAL_NS = PROOF_LIFT_NS + PROOF_HOLD_NS + PROOF_RETURN_NS;
    private static final float ARC_HEIGHT = 0.18F;

    private static final int MAX_TRACKED_TABLES = 32;
    private static final Map<BlockPos, TableFlights> FLIGHTS = new HashMap<>();

    private static final class TableFlights {
        @Nullable
        DurakWorldRenderState lastState;
        final List<FlyingCard> active = new ArrayList<>();
        @Nullable
        ProofReveal proofReveal;
        long lastTouchedNs = System.nanoTime();
    }

    private static final class ProofReveal {
        final Card card;
        final UUID playerUuid;
        final Vec3 handWorldRel;
        final float handYawDeg;
        final long startTimeNs;

        ProofReveal(Card card, UUID playerUuid, Vec3 handWorldRel, float handYawDeg, long startTimeNs) {
            this.card = card;
            this.playerUuid = playerUuid;
            this.handWorldRel = handWorldRel;
            this.handYawDeg = handYawDeg;
            this.startTimeNs = startTimeNs;
        }
    }

    private static final class FlyingCard {
        final int slotIndex; // -1 for non-slot flights (deal, draw, discard, take, bluff return)
        final boolean isDefense;
        final boolean faceDown;
        final Card card;
        final Vec3 startPos; // world-rel to table center
        final float startYawDeg;
        Vec3 endPos; // local tabletop if !endIsWorldRel, else world-rel
        float endYawDeg;
        final boolean endIsWorldRel;
        final long startTimeNs;
        final long delayNs;
        final long durationNs;

        FlyingCard(int slotIndex,
                   boolean isDefense,
                   boolean faceDown,
                   @Nullable Card card,
                   Vec3 startPos,
                   float startYawDeg,
                   Vec3 endPos,
                   float endYawDeg,
                   boolean endIsWorldRel,
                   long startTimeNs,
                   long delayNs,
                   long durationNs) {
            this.slotIndex = slotIndex;
            this.isDefense = isDefense;
            this.faceDown = faceDown;
            this.card = card;
            this.startPos = startPos;
            this.startYawDeg = startYawDeg;
            this.endPos = endPos;
            this.endYawDeg = endYawDeg;
            this.endIsWorldRel = endIsWorldRel;
            this.startTimeNs = startTimeNs;
            this.delayNs = delayNs;
            this.durationNs = durationNs;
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

        TableFlights tf = FLIGHTS.get(key);
        if (tf == null) {
            if (FLIGHTS.size() >= MAX_TRACKED_TABLES) {
                BlockPos oldest = null;
                long oldestNs = Long.MAX_VALUE;
                for (Map.Entry<BlockPos, TableFlights> e : FLIGHTS.entrySet()) {
                    if (e.getValue().lastTouchedNs < oldestNs) {
                        oldestNs = e.getValue().lastTouchedNs;
                        oldest = e.getKey();
                    }
                }
                if (oldest != null) {
                    FLIGHTS.remove(oldest);
                }
            }
            tf = new TableFlights();
            FLIGHTS.put(key, tf);
        }
        tf.lastTouchedNs = nowNs;
        DurakWorldRenderState prev = tf.lastState;
        if (prev == state) {
            return;
        }
        tf.lastState = state;

        observeProofReveal(tf, tablePos, state, clientAngleDeg, partialTick, localSnap, nowNs);

        if (prev == null || !prev.isMatchActive()) {
            tf.active.clear();
            spawnDealFlights(tablePos, state, clientAngleDeg, partialTick, localSnap, nowNs, tf.active);
            return;
        }

        List<DurakClientSnapshot.TableSlotView> curSlots = state.tableSlots();
        List<DurakClientSnapshot.TableSlotView> prevSlots = prev.tableSlots();
        pruneAndAlignActiveFlights(tf.active, curSlots.size(), nowNs);

        if (!prevSlots.isEmpty() && curSlots.isEmpty()) {
            spawnBoutEndSweepFlights(tablePos, prev, state, prevSlots, clientAngleDeg, partialTick, localSnap, nowNs, tf.active);
        } else if (DurakTable3DInteraction.isActiveBoutPhase(state.phase())) {
            detectReturnedCards(tablePos, prev, state, clientAngleDeg, partialTick, localSnap, nowNs, tf.active);
        }

        if (state.deckCount() < prev.deckCount()) {
            spawnDrawFlights(tablePos, prev, state, clientAngleDeg, partialTick, localSnap, nowNs, tf.active);
        }
        if (!curSlots.isEmpty()) {
            spawnSlotPlayFlights(tablePos, prev, state, prevSlots, curSlots, clientAngleDeg, partialTick, localSnap, nowNs, tf.active);
        }
    }

    private static void observeProofReveal(TableFlights tf, BlockPos tablePos, DurakWorldRenderState state,
                                           float clientAngleDeg, float partialTick,
                                           @Nullable DurakClientSnapshot localSnap, long nowNs) {
        if (state.firstTurnProofCard() == null || state.firstTurnProofPlayerUuid() == null) {
            return;
        }
        boolean alreadyShowing = tf.proofReveal != null
                && Objects.equals(tf.proofReveal.card, state.firstTurnProofCard())
                && Objects.equals(tf.proofReveal.playerUuid, state.firstTurnProofPlayerUuid());
        if (!alreadyShowing) {
            DurakWorldRenderState.SeatVisual proofSeat = findSeatByUuid(state, state.firstTurnProofPlayerUuid());
            StartPose start = computeSeatHandStartPose(tablePos, proofSeat, clientAngleDeg, partialTick, localSnap);
            tf.proofReveal = new ProofReveal(
                    state.firstTurnProofCard(), state.firstTurnProofPlayerUuid(),
                    start.pos(), start.yawDeg(), nowNs);
        }
    }

    private static void pruneAndAlignActiveFlights(List<FlyingCard> active, int curCount, long nowNs) {
        Iterator<FlyingCard> it = active.iterator();
        while (it.hasNext()) {
            FlyingCard fc = it.next();
            if (nowNs - fc.startTimeNs >= fc.delayNs + fc.durationNs) {
                it.remove();
            } else if (fc.slotIndex >= 0) {
                if (fc.slotIndex >= curCount) {
                    it.remove();
                } else {
                    DurakTable3DInteraction.SlotPose sp = DurakTable3DInteraction.computeSlotPose(fc.slotIndex, curCount);
                    if (fc.isDefense) {
                        fc.endPos = new Vec3(
                                sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                                sp.y() + 0.008F,
                                sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                        fc.endYawDeg = sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG;
                    } else {
                        fc.endPos = new Vec3(sp.x(), sp.y(), sp.z());
                        fc.endYawDeg = sp.rotYDeg();
                    }
                }
            }
        }
    }

    private static void spawnBoutEndSweepFlights(BlockPos tablePos,
                                                 DurakWorldRenderState prev,
                                                 DurakWorldRenderState state,
                                                 List<DurakClientSnapshot.TableSlotView> prevSlots,
                                                 float clientAngleDeg,
                                                 float partialTick,
                                                 @Nullable DurakClientSnapshot localSnap,
                                                 long nowNs,
                                                 List<FlyingCard> active) {
        boolean discarded = state.discardCount() > prev.discardCount();
        DurakWorldRenderState.SeatVisual taker = discarded ? null : findDefenderSeat(prev, state);
        StartPose takerPose = taker != null
                ? computeSeatHandStartPose(tablePos, taker, clientAngleDeg, partialTick, localSnap)
                : null;
        Vec3 discardLocal = new Vec3(DurakTable3DInteraction.DISCARD_X, 0.015F, DurakTable3DInteraction.DISCARD_Z);
        int prevCount = prevSlots.size();
        long idx = 0L;
        for (int i = 0; i < prevCount; i++) {
            DurakClientSnapshot.TableSlotView ps = prevSlots.get(i);
            DurakTable3DInteraction.SlotPose sp = DurakTable3DInteraction.computeSlotPose(i, prevCount);
            Vec3 end = discarded ? discardLocal : takerPose.pos();
            float endYaw = discarded ? DurakTable3DInteraction.DISCARD_ROT_DEG : takerPose.yawDeg();
            if (ps.attackCard() != null) {
                Vec3 startWorldRel = TableClientTransform.rotateY(new Vec3(sp.x(), sp.y(), sp.z()), clientAngleDeg);
                active.add(new FlyingCard(
                        -1, false, discarded, ps.attackCard(),
                        startWorldRel, clientAngleDeg + sp.rotYDeg(),
                        end, endYaw, !discarded,
                        nowNs, idx++ * SWEEP_STAGGER_NS, SWEEP_DURATION_NS));
            }
            if (ps.defenseCard() != null) {
                Vec3 startLocal = new Vec3(
                        sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                        sp.y() + 0.008F,
                        sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                Vec3 startWorldRel = TableClientTransform.rotateY(startLocal, clientAngleDeg);
                active.add(new FlyingCard(
                        -1, true, discarded, ps.defenseCard(),
                        startWorldRel, clientAngleDeg + sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG,
                        end, endYaw, !discarded,
                        nowNs, idx++ * SWEEP_STAGGER_NS, SWEEP_DURATION_NS));
            }
        }
    }

    private static void spawnSlotPlayFlights(BlockPos tablePos,
                                             DurakWorldRenderState prev,
                                             DurakWorldRenderState state,
                                             List<DurakClientSnapshot.TableSlotView> prevSlots,
                                             List<DurakClientSnapshot.TableSlotView> curSlots,
                                             float clientAngleDeg,
                                             float partialTick,
                                             @Nullable DurakClientSnapshot localSnap,
                                             long nowNs,
                                             List<FlyingCard> active) {
        DurakWorldRenderState.SeatVisual attackerSeat = findAttackActor(prev, state);
        DurakWorldRenderState.SeatVisual defenderSeat = findDefenderSeat(state, prev);
        int curCount = curSlots.size();
        int prevCount = prevSlots.size();

        for (int i = 0; i < curCount; i++) {
            DurakClientSnapshot.TableSlotView curSlot = curSlots.get(i);
            DurakClientSnapshot.TableSlotView prevSlot = i < prevCount ? prevSlots.get(i) : null;
            DurakTable3DInteraction.SlotPose sp = DurakTable3DInteraction.computeSlotPose(i, curCount);

            if (curSlot.attackCard() != null
                    && (prevSlot == null || !Objects.equals(prevSlot.attackCard(), curSlot.attackCard()))) {
                StartPose start = computeSeatHandStartPose(tablePos, attackerSeat, clientAngleDeg, partialTick, localSnap);
                replaceSlotFlight(active, new FlyingCard(
                        i, false, false, curSlot.attackCard(),
                        start.pos(), start.yawDeg(),
                        new Vec3(sp.x(), sp.y(), sp.z()), sp.rotYDeg(), false,
                        nowNs, 0L, FLIGHT_DURATION_NS));
            }

            if (curSlot.defenseCard() != null
                    && (prevSlot == null || !Objects.equals(prevSlot.defenseCard(), curSlot.defenseCard()))) {
                StartPose start = computeSeatHandStartPose(tablePos, defenderSeat, clientAngleDeg, partialTick, localSnap);
                Vec3 localEnd = new Vec3(
                        sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                        sp.y() + 0.008F,
                        sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                replaceSlotFlight(active, new FlyingCard(
                        i, true, false, curSlot.defenseCard(),
                        start.pos(), start.yawDeg(),
                        localEnd, sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG, false,
                        nowNs, 0L, FLIGHT_DURATION_NS));
            }
        }
    }

    private static void spawnDealFlights(BlockPos tablePos,
                                         DurakWorldRenderState state,
                                         float clientAngleDeg,
                                         float partialTick,
                                         @Nullable DurakClientSnapshot localSnap,
                                         long nowNs,
                                         List<FlyingCard> out) {
        List<DurakWorldRenderState.SeatVisual> seats = state.seats();
        if (seats.isEmpty()) {
            return;
        }
        int maxCards = 0;
        for (DurakWorldRenderState.SeatVisual seat : seats) {
            maxCards = Math.max(maxCards, seat.cardCount());
        }
        if (maxCards <= 0 || maxCards > 6) {
            return;
        }
        Vec3 deckWorldRel = TableClientTransform.rotateY(
                new Vec3(DurakTable3DInteraction.DECK_X, 0.03F, DurakTable3DInteraction.DECK_Z),
                clientAngleDeg);
        long delayIndex = 0L;
        for (int round = 0; round < maxCards; round++) {
            for (DurakWorldRenderState.SeatVisual seat : seats) {
                if (round < seat.cardCount()) {
                    StartPose target = computeSeatHandStartPose(tablePos, seat, clientAngleDeg, partialTick, localSnap);
                    out.add(new FlyingCard(
                            -1, false, true, null,
                            deckWorldRel, clientAngleDeg,
                            target.pos(), target.yawDeg(), true,
                            nowNs, delayIndex * DEAL_STAGGER_NS, DEAL_DURATION_NS));
                    delayIndex++;
                }
            }
        }
    }

    private static void spawnDrawFlights(BlockPos tablePos,
                                         DurakWorldRenderState prev,
                                         DurakWorldRenderState cur,
                                         float clientAngleDeg,
                                         float partialTick,
                                         @Nullable DurakClientSnapshot localSnap,
                                         long nowNs,
                                         List<FlyingCard> out) {
        Map<UUID, Integer> prevCounts = new HashMap<>();
        for (DurakWorldRenderState.SeatVisual seat : prev.seats()) {
            prevCounts.put(seat.playerUuid(), seat.cardCount());
        }
        Vec3 deckWorldRel = TableClientTransform.rotateY(
                new Vec3(DurakTable3DInteraction.DECK_X, 0.03F, DurakTable3DInteraction.DECK_Z),
                clientAngleDeg);
        long idx = 0L;
        for (DurakWorldRenderState.SeatVisual seat : cur.seats()) {
            int oldCnt = prevCounts.getOrDefault(seat.playerUuid(), seat.cardCount());
            int gained = seat.cardCount() - oldCnt;
            if (gained > 0 && gained <= 6) {
                StartPose target = computeSeatHandStartPose(tablePos, seat, clientAngleDeg, partialTick, localSnap);
                for (int k = 0; k < gained; k++) {
                    out.add(new FlyingCard(
                            -1, false, true, null,
                            deckWorldRel, clientAngleDeg,
                            target.pos(), target.yawDeg(), true,
                            nowNs, idx * SWEEP_STAGGER_NS, DEAL_DURATION_NS));
                    idx++;
                }
            }
        }
    }

    private static void detectReturnedCards(BlockPos tablePos,
                                            DurakWorldRenderState prev,
                                            DurakWorldRenderState cur,
                                            float clientAngleDeg,
                                            float partialTick,
                                            @Nullable DurakClientSnapshot localSnap,
                                            long nowNs,
                                            List<FlyingCard> out) {
        List<DurakClientSnapshot.TableSlotView> prevSlots = prev.tableSlots();
        List<DurakClientSnapshot.TableSlotView> curSlots = cur.tableSlots();
        if (prevSlots.isEmpty()) {
            return;
        }

        Map<UUID, Integer> prevCounts = new HashMap<>();
        for (DurakWorldRenderState.SeatVisual seat : prev.seats()) {
            prevCounts.put(seat.playerUuid(), seat.cardCount());
        }
        DurakWorldRenderState.SeatVisual defenderSeat = findDefenderSeat(cur, prev);
        DurakWorldRenderState.SeatVisual attackBluffer = null;
        for (DurakWorldRenderState.SeatVisual seat : cur.seats()) {
            if (!seat.defender()) {
                int oldCnt = prevCounts.getOrDefault(seat.playerUuid(), seat.cardCount());
                if (seat.cardCount() > oldCnt) {
                    attackBluffer = seat;
                    break;
                }
            }
        }

        // Collect all cards still on the table
        List<Card> curAttackCards = new ArrayList<>(curSlots.size());
        List<Card> curDefenseCards = new ArrayList<>(curSlots.size());
        for (DurakClientSnapshot.TableSlotView s : curSlots) {
            if (s.attackCard() != null) curAttackCards.add(s.attackCard());
            if (s.defenseCard() != null) curDefenseCards.add(s.defenseCard());
        }

        int prevCount = prevSlots.size();
        long idx = 0L;
        for (int i = 0; i < prevCount; i++) {
            DurakClientSnapshot.TableSlotView ps = prevSlots.get(i);
            DurakTable3DInteraction.SlotPose sp = DurakTable3DInteraction.computeSlotPose(i, prevCount);
            if (ps.attackCard() != null && !curAttackCards.remove(ps.attackCard())) {
                DurakWorldRenderState.SeatVisual target = attackBluffer != null ? attackBluffer : defenderSeat;
                if (target != null) {
                    StartPose end = computeSeatHandStartPose(tablePos, target, clientAngleDeg, partialTick, localSnap);
                    Vec3 startWorldRel = TableClientTransform.rotateY(new Vec3(sp.x(), sp.y(), sp.z()), clientAngleDeg);
                    out.add(new FlyingCard(
                            -1, false, false, ps.attackCard(),
                            startWorldRel, clientAngleDeg + sp.rotYDeg(),
                            end.pos(), end.yawDeg(), true,
                            nowNs, idx * SWEEP_STAGGER_NS, SWEEP_DURATION_NS));
                    idx++;
                }
            }
            if (ps.defenseCard() != null && !curDefenseCards.remove(ps.defenseCard()) && defenderSeat != null) {
                StartPose end = computeSeatHandStartPose(tablePos, defenderSeat, clientAngleDeg, partialTick, localSnap);
                Vec3 startLocal = new Vec3(
                        sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                        sp.y() + 0.008F,
                        sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                Vec3 startWorldRel = TableClientTransform.rotateY(startLocal, clientAngleDeg);
                out.add(new FlyingCard(
                        -1, true, false, ps.defenseCard(),
                        startWorldRel, clientAngleDeg + sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG,
                        end.pos(), end.yawDeg(), true,
                        nowNs, idx * SWEEP_STAGGER_NS, SWEEP_DURATION_NS));
                idx++;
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
                    && (nowNs - fc.startTimeNs) < (fc.delayNs + fc.durationNs)) {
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
        if (tf == null) {
            return;
        }
        renderActiveFlightCards(tf.active, clientAngleDeg, nowNs, poseStack, bufferSource, packedLight);
        renderProofRevealCard(tf, clientAngleDeg, nowNs, poseStack, bufferSource);
    }

    private static void renderActiveFlightCards(List<FlyingCard> active,
                                                float clientAngleDeg,
                                                long nowNs,
                                                PoseStack poseStack,
                                                MultiBufferSource bufferSource,
                                                int packedLight) {
        Iterator<FlyingCard> it = active.iterator();
        while (it.hasNext()) {
            FlyingCard fc = it.next();
            long elapsed = nowNs - fc.startTimeNs - fc.delayNs;
            if (elapsed < 0L) {
                continue;
            }
            if (elapsed >= fc.durationNs) {
                it.remove();
                continue;
            }

            float u = Mth.clamp(elapsed / (float) fc.durationNs, 0.0F, 1.0F);
            float inv = 1.0F - u;
            float ease = 1.0F - inv * inv * inv;
            float arcY = 4.0F * u * inv * ARC_HEIGHT;

            Vec3 endWorldRel = fc.endIsWorldRel
                    ? fc.endPos
                    : TableClientTransform.rotateY(fc.endPos, clientAngleDeg);
            float x = (float) Mth.lerp(ease, fc.startPos.x, endWorldRel.x);
            float y = (float) Mth.lerp(ease, fc.startPos.y, endWorldRel.y) + arcY;
            float z = (float) Mth.lerp(ease, fc.startPos.z, endWorldRel.z);

            float targetYaw = fc.endIsWorldRel ? fc.endYawDeg : (clientAngleDeg + fc.endYawDeg);
            float yaw = fc.startYawDeg + Mth.wrapDegrees(targetYaw - fc.startYawDeg) * ease;

            ResourceLocation tex;
            ResourceLocation emissiveTex;
            float flipRollDeg = 0.0F;
            if (fc.faceDown || fc.card == null) {
                tex = CardRenderer.getCardBackTexture();
                emissiveTex = CardRenderer.getCardBackEmissiveTexture();
            } else if (fc.slotIndex >= 0 && ease < 0.45F) {
                tex = CardRenderer.getCardBackTexture();
                emissiveTex = CardRenderer.getCardBackEmissiveTexture();
                flipRollDeg = (ease / 0.45F) * 90.0F;
            } else if (fc.slotIndex >= 0) {
                tex = CardRenderer.getCardTexture(fc.card);
                emissiveTex = CardRenderer.getCardEmissiveTexture(fc.card);
                flipRollDeg = (1.0F - (ease - 0.45F) / 0.55F) * -90.0F;
            } else {
                tex = CardRenderer.getCardTexture(fc.card);
                emissiveTex = CardRenderer.getCardEmissiveTexture(fc.card);
            }

            if (Math.abs(flipRollDeg) > 0.5F) {
                poseStack.pushPose();
                poseStack.translate(x, y, z);
                poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
                poseStack.mulPose(Axis.ZP.rotationDegrees(flipRollDeg));
                TableBlockEntityRenderer.renderCardQuad3D(
                        poseStack, bufferSource, tex, emissiveTex,
                        DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                        packedLight, 255, 255, 255, 255);
                poseStack.popPose();
            } else {
                TableBlockEntityRenderer.renderFlatCard(
                        poseStack, bufferSource, tex, emissiveTex,
                        x, y, z, DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                        yaw, packedLight);
            }
        }
    }

    private static void renderProofRevealCard(TableFlights tf,
                                              float clientAngleDeg,
                                              long nowNs,
                                              PoseStack poseStack,
                                              MultiBufferSource bufferSource) {
        ProofReveal pr = tf.proofReveal;
        if (pr == null) {
            return;
        }
        long elapsed = nowNs - pr.startTimeNs;
        if (elapsed >= PROOF_TOTAL_NS) {
            tf.proofReveal = null;
            return;
        }
        if (elapsed < 0L) {
            return;
        }

        Vec3 showcasePos = new Vec3(0.0, 0.44, 0.0);
        float x;
        float y;
        float z;
        float scale;
        float yawDeg;
        float tiltXDeg;

        if (elapsed < PROOF_LIFT_NS) {
            float u = elapsed / (float) PROOF_LIFT_NS;
            float ease = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
            x = (float) Mth.lerp(ease, pr.handWorldRel.x, showcasePos.x);
            y = (float) Mth.lerp(ease, pr.handWorldRel.y, showcasePos.y);
            z = (float) Mth.lerp(ease, pr.handWorldRel.z, showcasePos.z);
            scale = Mth.lerp(ease, 0.9F, 1.45F);
            yawDeg = pr.handYawDeg + Mth.wrapDegrees(clientAngleDeg - pr.handYawDeg) * ease;
            tiltXDeg = Mth.lerp(ease, 0.0F, 35.0F);
        } else if (elapsed < PROOF_LIFT_NS + PROOF_HOLD_NS) {
            float bob = (float) Math.sin((elapsed - PROOF_LIFT_NS) / 180_000_000.0) * 0.02F;
            x = (float) showcasePos.x;
            y = (float) showcasePos.y + bob;
            z = (float) showcasePos.z;
            scale = 1.45F;
            yawDeg = clientAngleDeg;
            tiltXDeg = 35.0F;
        } else {
            float u = (elapsed - PROOF_LIFT_NS - PROOF_HOLD_NS) / (float) PROOF_RETURN_NS;
            float ease = u * u * u;
            x = (float) Mth.lerp(ease, showcasePos.x, pr.handWorldRel.x);
            y = (float) Mth.lerp(ease, showcasePos.y, pr.handWorldRel.y);
            z = (float) Mth.lerp(ease, showcasePos.z, pr.handWorldRel.z);
            scale = Mth.lerp(ease, 1.45F, 0.9F);
            yawDeg = clientAngleDeg + Mth.wrapDegrees(pr.handYawDeg - clientAngleDeg) * ease;
            tiltXDeg = Mth.lerp(ease, 35.0F, 0.0F);
        }

        float w = DurakTable3DInteraction.PLAY_CARD_W * scale;
        float h = DurakTable3DInteraction.PLAY_CARD_H * scale;
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(tiltXDeg));
        poseStack.pushPose();
        poseStack.translate(0.0F, -0.002F, 0.0F);
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                w + 0.04F, h + 0.04F, LightTexture.FULL_BRIGHT, 255, 215, 90, 200);
        poseStack.popPose();
        TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                CardRenderer.getCardTexture(pr.card), CardRenderer.getCardEmissiveTexture(pr.card),
                w, h, LightTexture.FULL_BRIGHT, 255, 255, 255, 255);
        poseStack.popPose();
    }

    static void clear(BlockPos tablePos) {
        FLIGHTS.remove(tablePos);
    }

    static void clearAll() {
        FLIGHTS.clear();
    }

    private static void replaceSlotFlight(List<FlyingCard> list, FlyingCard next) {
        list.removeIf(fc -> fc.slotIndex == next.slotIndex && fc.isDefense == next.isDefense);
        list.add(next);
    }

    @Nullable
    private static DurakWorldRenderState.SeatVisual findSeatByUuid(DurakWorldRenderState state, UUID uuid) {
        for (DurakWorldRenderState.SeatVisual seat : state.seats()) {
            if (Objects.equals(seat.playerUuid(), uuid)) {
                return seat;
            }
        }
        return null;
    }

    @Nullable
    private static DurakWorldRenderState.SeatVisual findAttackActor(DurakWorldRenderState prev,
                                                                    DurakWorldRenderState cur) {
        Map<UUID, Integer> prevCounts = new HashMap<>();
        for (DurakWorldRenderState.SeatVisual seat : prev.seats()) {
            prevCounts.put(seat.playerUuid(), seat.cardCount());
        }
        // First check non-defender whose hand shrunk (attack / throw-in)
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

        int slotIdx = seat.chairSlotIndex();
        Level level = Minecraft.getInstance().level;
        java.util.List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        TableChairSlots.Slot chairSlot = (slotIdx >= 0 && slotIdx < tableSlots.size())
                ? tableSlots.get(slotIdx)
                : TableChairSlots.findClosestSlotToAngle(tableSlots, seat.angleRad());
        Direction facing = chairSlot.facing();
        if (level != null) {
            BlockState cs = level.getBlockState(TableChairSlots.slotPos(tablePos, chairSlot));
            if (cs.getBlock() instanceof ChairBlock) {
                facing = cs.getValue(ChairBlock.FACING);
            }
        }
        float yawRad = TableChairSlots.yawRadForFacing(facing);
        float yawDeg = (float) Math.toDegrees(yawRad);

        if (BotIdentityRegistry.isBotUuid(seat.playerUuid())) {
            Vec3 forwardOffset = TableClientTransform.rotateY(new Vec3(0.0, 0.0, -0.40), yawDeg);
            Vec3 pos = new Vec3(
                    chairSlot.dx() + forwardOffset.x,
                    1.08F - TableBlockEntityRenderer.TABLE_TOP_Y,
                    chairSlot.dz() + forwardOffset.z);
            return new StartPose(pos, yawDeg);
        }

        Player remote = level != null ? level.getPlayerByUUID(seat.playerUuid()) : null;
        Vec3 forwardOffset = TableClientTransform.rotateY(new Vec3(0.0, 0.0, -0.38), yawDeg);
        if (remote != null && !seat.leftTable()) {
            double wx = Mth.lerp(partialTick, remote.xo, remote.getX());
            double wy = Mth.lerp(partialTick, remote.yo, remote.getY());
            double wz = Mth.lerp(partialTick, remote.zo, remote.getZ());
            double px = wx - (tablePos.getX() + 0.5D);
            double py = Math.max(0.08D, (wy + 0.92D) - (tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y));
            double pz = wz - (tablePos.getZ() + 0.5D);
            return new StartPose(new Vec3(px + forwardOffset.x, py, pz + forwardOffset.z), yawDeg);
        }

        Vec3 fallbackPos = new Vec3(
                chairSlot.dx() + forwardOffset.x,
                0.926F - TableBlockEntityRenderer.TABLE_TOP_Y,
                chairSlot.dz() + forwardOffset.z);
        return new StartPose(fallbackPos, yawDeg);
    }
}
