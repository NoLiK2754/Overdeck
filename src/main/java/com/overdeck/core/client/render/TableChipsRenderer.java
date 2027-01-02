package com.overdeck.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.overdeck.OverdeckMod;
import com.overdeck.core.betting.ChipDenomination;
import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.camera.TableChipsInteraction;
import com.overdeck.core.lobby.SeatRing;
import com.overdeck.core.lobby.TableSeatRegistry;
import com.overdeck.core.table.block.TableBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.util.TableSeatLayout;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Full 3D casino-chip renderer for the 5x3 oval table.
 * Renders both the world-fixed shared pot stack (centered in the open far long-side bay)
 * and personal chip stacks directly in front of every seated player and bot (aligned to their
 * physical chair and nameplate via {@link TableSeatLayout}), using each denomination's unique
 * texture and striped rim.
 */
public final class TableChipsRenderer {
    public static final float POT_LOCAL_X = TableSeatLayout.POT_CANONICAL_X;
    public static final float POT_LOCAL_Z = TableSeatLayout.POT_CANONICAL_Z;

    public record PersonalChipAnchor(float x, float z, float yawRad) {
    }

    /**
     * Computes the world-local tabletop position and rim-parallel yaw for a seat's personal chip rail,
     * aligned directly in front of the player's chair and nameplate on the 5x3 table.
     */
    public static PersonalChipAnchor computePersonalChipAnchor(TableChairSlots.Slot chairSlot) {
        TableSeatLayout.SeatVisualAnchors anchors = TableSeatLayout.computeSeatAnchors(chairSlot.dx(), chairSlot.dz());
        return new PersonalChipAnchor(anchors.chipsX(), anchors.chipsZ(), anchors.chipsYawRad());
    }

    /**
     * Computes the world-relative tabletop pose of the shared pot tray for the given table block state.
     */
    public static TableSeatLayout.PropPose computePotWorldPose(TableBlockEntity be) {
        SeatRing.TableFacing facing = TableChairSlots.toTableFacing(TableBlock.getFacing(be.getBlockState()));
        return TableSeatLayout.potWorldPose(facing);
    }

    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    private static final Map<ChipDenomination, ResourceLocation> CHIP_TEXTURES = new EnumMap<>(ChipDenomination.class);
    static {
        for (ChipDenomination d : ChipDenomination.values()) {
            CHIP_TEXTURES.put(d, ResourceLocation.fromNamespaceAndPath(
                    OverdeckMod.MOD_ID, "textures/gui/chips/" + d.textureName() + ".png"));
        }
    }

    private static final int CYLINDER_SEGMENTS = 12;
    private static final float CHIP_RADIUS = 0.036F;
    private static final float CHIP_HEIGHT = 0.0105F;
    private static final int MAX_CHIPS_PER_COLUMN = 14;

    private static final float[] COS = new float[CYLINDER_SEGMENTS + 1];
    private static final float[] SIN = new float[CYLINDER_SEGMENTS + 1];
    static {
        for (int i = 0; i <= CYLINDER_SEGMENTS; i++) {
            double a = (Math.PI * 2.0 * i) / CYLINDER_SEGMENTS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
    }

    private TableChipsRenderer() {
    }

    public static ResourceLocation getChipTexture(ChipDenomination denom) {
        return CHIP_TEXTURES.get(denom);
    }

    private static final int DECOMPOSE_CACHE_MAX = 64;
    private static final Map<Integer, Map<ChipDenomination, Integer>> CASINO_STACK_CACHE = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Map<ChipDenomination, Integer>> eldest) {
            return size() > DECOMPOSE_CACHE_MAX;
        }
    };
    private static final Map<Integer, Map<ChipDenomination, Integer>> GREEDY_STACK_CACHE = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Map<ChipDenomination, Integer>> eldest) {
            return size() > DECOMPOSE_CACHE_MAX;
        }
    };

    private static final class QueuedColumn {
        final Matrix4f matrix = new Matrix4f();
        ChipDenomination denom;
        int count;
        float baseY;
    }

    private static final List<QueuedColumn> COLUMN_POOL = new ArrayList<>(40);
    private static int queuedColumnCount = 0;

    private static Map<ChipDenomination, Integer> cachedCasinoStack(int balance) {
        Map<ChipDenomination, Integer> cached = CASINO_STACK_CACHE.get(balance);
        if (cached != null) {
            return cached;
        }
        Map<ChipDenomination, Integer> computed = ChipDenomination.decomposeCasinoStack(balance);
        CASINO_STACK_CACHE.put(balance, computed);
        return computed;
    }

    private static Map<ChipDenomination, Integer> cachedGreedyStack(int amount) {
        Map<ChipDenomination, Integer> cached = GREEDY_STACK_CACHE.get(amount);
        if (cached != null) {
            return cached;
        }
        Map<ChipDenomination, Integer> computed = ChipDenomination.decomposeGreedy(amount);
        GREEDY_STACK_CACHE.put(amount, computed);
        return computed;
    }

    private static void enqueueColumn(PoseStack poseStack, ChipDenomination denom, int count,
                                      float baseX, float baseY, float baseZ, int seed) {
        if (count <= 0) {
            return;
        }
        QueuedColumn col;
        if (queuedColumnCount < COLUMN_POOL.size()) {
            col = COLUMN_POOL.get(queuedColumnCount);
        } else {
            col = new QueuedColumn();
            COLUMN_POOL.add(col);
        }
        queuedColumnCount++;

        int hash = (seed * 29) & 0xFF;
        float rotDeg = (hash * 17) % 360;
        poseStack.pushPose();
        poseStack.translate(baseX, 0.0F, baseZ);
        poseStack.mulPose(Axis.YP.rotationDegrees(rotDeg));
        col.matrix.set(poseStack.last().pose());
        poseStack.popPose();
        col.denom = denom;
        col.count = count;
        col.baseY = baseY;
    }

    /**
     * Renders all 3D chips on the table when betting is enabled using 3 batched GPU passes
     * (trays + single-cylinder walls -> column shadows -> denomination caps grouped by texture).
     */
    public static void render(TableBlockEntity be,
                              float clientAngle,
                              PoseStack poseStack,
                              MultiBufferSource bufferSource,
                              int packedLight) {
        TableBettingSnapshot snap = be.getClientBettingSnapshot();
        if (snap == null || !snap.config().enabled() || be.getLevel() == null) {
            return;
        }
        int light = TableBlockEntityRenderer.boostCardLight(packedLight);
        queuedColumnCount = 0;

        // Pass 1a: Render world-fixed pot tray and personal chip rails with WHITE_TEX cutout
        boolean potHovered = TableChipsInteraction.isPotHovered(be.getBlockPos());
        TableSeatLayout.PropPose potPose = computePotWorldPose(be);
        poseStack.pushPose();
        poseStack.translate(potPose.x(), 0.0010F, potPose.z());
        poseStack.mulPose(Axis.YP.rotationDegrees(potPose.yawDeg()));
        collectPotZone(poseStack, bufferSource, light, snap.currentPot(), potHovered);
        poseStack.popPose();

        List<TableChairSlots.Slot> slots = TableChairSlots.getSlotsForTable(be.getLevel(), be.getBlockPos());
        for (TableSeatRegistry.SeatSlot seat : be.getSeatRegistry().getSlotsView()) {
            UUID participantUuid = null;
            if (seat.hasPlayer()) {
                participantUuid = seat.getPlayerUuid();
            } else if (seat.hasBot() && seat.getBot() != null) {
                participantUuid = seat.getBot().uuid();
            }
            if (participantUuid == null) {
                continue;
            }
            int slotIdx = seat.getSeatIndex();
            if (slotIdx < 0 || slotIdx >= slots.size()) {
                continue;
            }
            int balance = snap.balanceFor(participantUuid);
            if (balance <= 0) {
                continue;
            }

            TableChairSlots.Slot chairSlot = slots.get(slotIdx);
            PersonalChipAnchor anchor = computePersonalChipAnchor(chairSlot);
            boolean seatHovered = TableChipsInteraction.isSeatHovered(be.getBlockPos(), slotIdx);

            poseStack.pushPose();
            poseStack.translate(anchor.x(), 0.0012F, anchor.z());
            poseStack.mulPose(Axis.YP.rotation(anchor.yawRad()));
            collectPersonalCluster(poseStack, bufferSource, light, balance, slotIdx, seatHovered);
            poseStack.popPose();
        }

        if (queuedColumnCount == 0) {
            return;
        }
        flushQueuedColumns(bufferSource, light);
    }

    public record ChipPile(float x, float y, float z, float yawRad, int amount, boolean personalRail, int seed) {
    }

    /**
     * Reusable game-agnostic 3D chip batch renderer for games that manage their own in-match chip
     * stacks, street bets, and central pots (e.g. Texas Hold'em Poker).
     */
    public static void renderCustomChipPiles(PoseStack poseStack,
                                             MultiBufferSource bufferSource,
                                             int packedLight,
                                             List<ChipPile> piles) {
        if (piles == null || piles.isEmpty()) {
            return;
        }
        int light = TableBlockEntityRenderer.boostCardLight(packedLight);
        queuedColumnCount = 0;

        for (ChipPile pile : piles) {
            if (pile == null || pile.amount() <= 0) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(pile.x(), pile.y(), pile.z());
            poseStack.mulPose(Axis.YP.rotation(pile.yawRad()));
            if (pile.personalRail()) {
                collectPersonalCluster(poseStack, bufferSource, light, pile.amount(), pile.seed(), false);
            } else {
                collectGreedyPile(poseStack, pile.amount(), pile.seed());
            }
            poseStack.popPose();
        }

        if (queuedColumnCount == 0) {
            return;
        }
        flushQueuedColumns(bufferSource, light);
    }

    private static void collectGreedyPile(PoseStack poseStack, int amount, int seed) {
        Map<ChipDenomination, Integer> greedy = cachedGreedyStack(amount);
        int totalStacks = greedy.size();
        int idx = 0;
        for (Map.Entry<ChipDenomination, Integer> entry : greedy.entrySet()) {
            int count = Math.min(MAX_CHIPS_PER_COLUMN, entry.getValue());
            float ox;
            float oz;
            if (totalStacks == 1) {
                ox = 0.0F;
                oz = 0.0F;
            } else {
                double a = (Math.PI * 2.0 * idx) / totalStacks + 0.35;
                float spread = totalStacks <= 3 ? 0.044F : 0.056F;
                ox = (float) Math.cos(a) * spread;
                oz = (float) Math.sin(a) * spread;
            }
            enqueueColumn(poseStack, entry.getKey(), count, ox, 0.0020F, oz, seed + idx * 17);
            idx++;
        }
    }

    private static void flushQueuedColumns(MultiBufferSource bufferSource, int light) {
        // Pass 1b: All chip cylinder walls (single extruded striped cylinder per column, same WHITE_TEX cutout)
        VertexConsumer wallVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        for (int i = 0; i < queuedColumnCount; i++) {
            QueuedColumn col = COLUMN_POOL.get(i);
            ChipDenomination denom = col.denom;
            int pr = (denom.primaryArgb() >> 16) & 0xFF;
            int pg = (denom.primaryArgb() >> 8) & 0xFF;
            int pb = denom.primaryArgb() & 0xFF;
            int sr = (denom.stripeArgb() >> 16) & 0xFF;
            int sg = (denom.stripeArgb() >> 8) & 0xFF;
            int sb = denom.stripeArgb() & 0xFF;
            float y0 = col.baseY;
            float y1 = y0 + col.count * CHIP_HEIGHT;
            drawCylinderWall(wallVc, col.matrix, 0.0F, y0, y1, 0.0F, CHIP_RADIUS, pr, pg, pb, sr, sg, sb, light);
        }

        // Pass 2: All column contact shadows in one translucent WHITE_TEX batch
        VertexConsumer shadowVc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        for (int i = 0; i < queuedColumnCount; i++) {
            QueuedColumn col = COLUMN_POOL.get(i);
            drawDisc(shadowVc, col.matrix, 0.003F, Math.max(0.0005F, col.baseY - 0.0004F), 0.004F,
                    CHIP_RADIUS * 1.06F, 6, 12, 8, 86, light);
        }

        // Pass 3: All denomination caps grouped by denomination (at most 5 draw calls for whole table)
        for (ChipDenomination denom : ChipDenomination.values()) {
            VertexConsumer faceVc = null;
            for (int i = 0; i < queuedColumnCount; i++) {
                QueuedColumn col = COLUMN_POOL.get(i);
                if (col.denom != denom) {
                    continue;
                }
                if (faceVc == null) {
                    faceVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(CHIP_TEXTURES.get(denom)));
                }
                float topY = col.baseY + col.count * CHIP_HEIGHT + 0.0002F;
                drawTexturedCap(faceVc, col.matrix, topY, CHIP_RADIUS, light);
            }
        }
        queuedColumnCount = 0;
    }

    private static void collectPotZone(PoseStack poseStack, MultiBufferSource bufferSource,
                                       int light, int potAmount, boolean hovered) {
        poseStack.pushPose();
        renderPotTray(poseStack, bufferSource, light, potAmount > 0, hovered);

        if (potAmount > 0) {
            Map<ChipDenomination, Integer> greedy = cachedGreedyStack(potAmount);
            int totalStacks = greedy.size();
            int idx = 0;
            for (Map.Entry<ChipDenomination, Integer> entry : greedy.entrySet()) {
                int count = Math.min(MAX_CHIPS_PER_COLUMN, entry.getValue());
                float ox;
                float oz;
                if (totalStacks == 1) {
                    ox = 0.0F;
                    oz = 0.0F;
                } else {
                    double a = (Math.PI * 2.0 * idx) / totalStacks + 0.4;
                    float spread = totalStacks <= 3 ? 0.048F : 0.060F;
                    ox = (float) Math.cos(a) * spread;
                    oz = (float) Math.sin(a) * spread;
                }
                enqueueColumn(poseStack, entry.getKey(), count, ox, 0.0055F, oz, idx * 19 + 7);
                idx++;
            }
        }
        poseStack.popPose();
    }

    private static void collectPersonalCluster(PoseStack poseStack,
                                               MultiBufferSource bufferSource,
                                               int light,
                                               int balance,
                                               int seatSeed,
                                               boolean hovered) {
        Map<ChipDenomination, Integer> stacks = cachedCasinoStack(balance);
        if (stacks.isEmpty()) {
            return;
        }
        int total = stacks.size();
        float spacing = CHIP_RADIUS * 2.15F;
        float halfSpan = ((total - 1) * spacing) * 0.5F + CHIP_RADIUS + 0.018F;
        float halfDepth = CHIP_RADIUS + 0.016F;

        // Compact personal walnut & brass chip rail directly beneath the player's own stacks
        renderPersonalRail(poseStack, bufferSource, light, halfSpan, halfDepth, hovered);

        int idx = 0;
        for (Map.Entry<ChipDenomination, Integer> entry : stacks.entrySet()) {
            int count = Math.min(MAX_CHIPS_PER_COLUMN, entry.getValue());
            float rowOffset = (idx - (total - 1) * 0.5F) * spacing;
            enqueueColumn(poseStack, entry.getKey(), count, rowOffset, 0.0046F, 0.0F, seatSeed * 31 + idx * 13);
            idx++;
        }
    }

    private static void renderPersonalRail(PoseStack poseStack, MultiBufferSource bufferSource,
                                           int light, float hw, float hd, boolean hovered) {
        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        float y0 = 0.0006F;
        float y1 = 0.0040F;

        // Base walnut tray
        drawBox(vc, m, -hw, y0, -hd, hw, y1, hd, 56, 34, 19, 255, light);
        // Inner felt liner
        int rimR = hovered ? 245 : 186;
        int rimG = hovered ? 210 : 148;
        int rimB = hovered ? 98 : 70;
        float t = 0.007F;
        drawBox(vc, m, -hw + 0.002F, y1, -hd + 0.002F, hw - 0.002F, y1 + 0.0012F, -hd + 0.002F + t, rimR, rimG, rimB, 255, light);
        drawBox(vc, m, -hw + 0.002F, y1, hd - 0.002F - t, hw - 0.002F, y1 + 0.0012F, hd - 0.002F, rimR, rimG, rimB, 255, light);
        drawBox(vc, m, -hw + 0.002F, y1, -hd + 0.002F + t, -hw + 0.002F + t, y1 + 0.0012F, hd - 0.002F - t, rimR, rimG, rimB, 255, light);
        drawBox(vc, m, hw - 0.002F - t, y1, -hd + 0.002F + t, hw - 0.002F, y1 + 0.0012F, hd - 0.002F - t, rimR, rimG, rimB, 255, light);
        drawBox(vc, m, -hw + t + 0.002F, y1, -hd + t + 0.002F, hw - t - 0.002F, y1 + 0.0006F, hd - t - 0.002F, 14, 46, 26, 255, light);
    }

    private static void renderPotTray(PoseStack poseStack, MultiBufferSource bufferSource,
                                      int light, boolean activePot, boolean hovered) {
        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        float outerR = 0.132F;
        float innerR = 0.114F;
        float baseY = 0.0008F;
        float topY = 0.0052F;

        drawDisc(vc, m, 0.0F, topY, 0.0F, outerR, 64, 38, 22, 255, light);
        int rimR = hovered ? 250 : (activePot ? 210 : 146);
        int rimG = hovered ? 218 : (activePot ? 170 : 118);
        int rimB = hovered ? 104 : (activePot ? 78 : 62);
        drawDisc(vc, m, 0.0F, topY + 0.0004F, 0.0F, innerR + 0.007F, rimR, rimG, rimB, 255, light);
        drawDisc(vc, m, 0.0F, topY + 0.0008F, 0.0F, innerR, 14, 46, 26, 255, light);
        drawCylinderWall(vc, m, 0.0F, baseY, topY, 0.0F, outerR, 52, 30, 18, 52, 30, 18, light);
    }

    private static void drawCylinderWall(VertexConsumer vc,
                                         Matrix4f m,
                                         float cx, float y0, float y1, float cz,
                                         float r,
                                         int pr, int pg, int pb,
                                         int sr, int sg, int sb,
                                         int light) {
        for (int i = 0; i < CYLINDER_SEGMENTS; i++) {
            float x0 = cx + COS[i] * r;
            float z0 = cz + SIN[i] * r;
            float x1 = cx + COS[i + 1] * r;
            float z1 = cz + SIN[i + 1] * r;

            boolean stripe = (i % 3) == 0;
            float shade = 0.84F + 0.16F * Math.abs(COS[i]);
            int cr = Math.min(255, Math.round((stripe ? sr : pr) * shade));
            int cg = Math.min(255, Math.round((stripe ? sg : pg) * shade));
            int cb = Math.min(255, Math.round((stripe ? sb : pb) * shade));

            float nx = (COS[i] + COS[i + 1]) * 0.5F;
            float nz = (SIN[i] + SIN[i + 1]) * 0.5F;

            vc.addVertex(m, x0, y0, z0).setColor(cr, cg, cb, 255).setUv(0.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, 0.0F, nz);
            vc.addVertex(m, x1, y0, z1).setColor(cr, cg, cb, 255).setUv(1.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, 0.0F, nz);
            vc.addVertex(m, x1, y1, z1).setColor(cr, cg, cb, 255).setUv(1.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, 0.0F, nz);
            vc.addVertex(m, x0, y1, z0).setColor(cr, cg, cb, 255).setUv(0.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, 0.0F, nz);
        }
    }

    private static void drawTexturedCap(VertexConsumer vc, Matrix4f m, float y, float r, int light) {
        for (int i = 0; i < CYLINDER_SEGMENTS; i += 2) {
            int i1 = i + 1;
            int i2 = (i + 2) % (CYLINDER_SEGMENTS + 1);
            float x0 = COS[i] * r;
            float z0 = SIN[i] * r;
            float x1 = COS[i1] * r;
            float z1 = SIN[i1] * r;
            float x2 = COS[i2] * r;
            float z2 = SIN[i2] * r;

            float uvScale = 0.47F;
            vc.addVertex(m, 0.0F, y, 0.0F).setColor(255, 255, 255, 255).setUv(0.5F, 0.5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(m, x0, y, z0).setColor(255, 255, 255, 255)
                    .setUv(0.5F + COS[i] * uvScale, 0.5F + SIN[i] * uvScale)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(m, x1, y, z1).setColor(255, 255, 255, 255)
                    .setUv(0.5F + COS[i1] * uvScale, 0.5F + SIN[i1] * uvScale)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(m, x2, y, z2).setColor(255, 255, 255, 255)
                    .setUv(0.5F + COS[i2] * uvScale, 0.5F + SIN[i2] * uvScale)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        }
    }

    private static void drawDisc(VertexConsumer vc,
                                 Matrix4f m,
                                 float cx, float y, float cz,
                                 float r,
                                 int red, int green, int blue, int alpha,
                                 int light) {
        for (int i = 0; i < CYLINDER_SEGMENTS; i += 2) {
            int i1 = i + 1;
            int i2 = (i + 2) % (CYLINDER_SEGMENTS + 1);
            vc.addVertex(m, cx, y, cz).setColor(red, green, blue, alpha).setUv(0.5F, 0.5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(m, cx + COS[i] * r, y, cz + SIN[i] * r).setColor(red, green, blue, alpha).setUv(0.5F, 0.5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(m, cx + COS[i1] * r, y, cz + SIN[i1] * r).setColor(red, green, blue, alpha).setUv(0.5F, 0.5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(m, cx + COS[i2] * r, y, cz + SIN[i2] * r).setColor(red, green, blue, alpha).setUv(0.5F, 0.5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        }
    }

    private static void drawBox(VertexConsumer vc, Matrix4f m,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                int r, int g, int b, int a, int light) {
        // Top
        vc.addVertex(m, x0, y1, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x0, y1, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x1, y1, z0).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        // Front (+Z)
        int sr = Math.round(r * 0.82F), sg = Math.round(g * 0.82F), sb = Math.round(b * 0.82F);
        vc.addVertex(m, x0, y0, z1).setColor(sr, sg, sb, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x1, y0, z1).setColor(sr, sg, sb, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x1, y1, z1).setColor(sr, sg, sb, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x0, y1, z1).setColor(sr, sg, sb, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        // Back (-Z)
        vc.addVertex(m, x1, y0, z0).setColor(sr, sg, sb, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x0, y0, z0).setColor(sr, sg, sb, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x0, y1, z0).setColor(sr, sg, sb, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x1, y1, z0).setColor(sr, sg, sb, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        // Left (-X)
        vc.addVertex(m, x0, y0, z0).setColor(sr, sg, sb, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y0, z1).setColor(sr, sg, sb, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y1, z1).setColor(sr, sg, sb, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x0, y1, z0).setColor(sr, sg, sb, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        // Right (+X)
        vc.addVertex(m, x1, y0, z1).setColor(sr, sg, sb, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y0, z0).setColor(sr, sg, sb, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y1, z0).setColor(sr, sg, sb, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x1, y1, z1).setColor(sr, sg, sb, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
    }
}
