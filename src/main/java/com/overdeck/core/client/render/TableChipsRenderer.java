package com.overdeck.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.overdeck.OverdeckMod;
import com.overdeck.core.betting.ChipDenomination;
import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.camera.TableChipsInteraction;
import com.overdeck.core.lobby.TableSeatRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Full 3D casino-chip renderer for the 3x3 round table.
 * Renders both the shared pot stack (on a walnut/brass tray) and personal chip stacks
 * directly in front of every seated player and bot (aligned to their physical chair vector),
 * using each denomination's unique texture and striped rim.
 */
public final class TableChipsRenderer {
    // Placed on the outer felt ring between the playfield circle and rim-aligned personal chip trays
    public static final float POT_LOCAL_X = -0.38F;
    public static final float POT_LOCAL_Z = -0.86F;
    public static final float PERSONAL_RIM_OFFSET = 1.16F;

    public record PersonalChipAnchor(float x, float z, float yawRad) {
    }

    /**
     * Computes the world-local tabletop position and rim-parallel yaw for a seat's personal chip rail,
     * hugging the wooden rim directly in front of the player's nameplate so it stays clear of the
     * shared pot tray and corner props even in 6-player matches.
     */
    public static PersonalChipAnchor computePersonalChipAnchor(TableChairSlots.Slot chairSlot) {
        double maxAxis = Math.max(Math.abs(chairSlot.dx()), Math.abs(chairSlot.dz()));
        if (maxAxis < 1e-4) {
            return new PersonalChipAnchor(0.0F, 0.0F, 0.0F);
        }
        float px = (float) ((chairSlot.dx() / maxAxis) * PERSONAL_RIM_OFFSET);
        float pz = (float) ((chairSlot.dz() / maxAxis) * PERSONAL_RIM_OFFSET);
        float yawRad;
        if (Math.abs(chairSlot.dz()) >= Math.abs(chairSlot.dx())) {
            yawRad = chairSlot.dz() >= 0 ? (float) Math.PI : 0.0F;
        } else {
            yawRad = chairSlot.dx() >= 0 ? (float) (-Math.PI * 0.5) : (float) (Math.PI * 0.5);
        }
        return new PersonalChipAnchor(px, pz, yawRad);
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

    /**
     * Renders all 3D chips on the table when betting is enabled:
     * 1) Shared pot cluster on the pot tray (greedy largest-first stacks).
     * 2) Personal chip clusters centered directly in front of each occupied chair along the rim.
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

        // 1. Shared pot tray (rotates with client angle, placed clear of cards)
        boolean potHovered = TableChipsInteraction.isPotHovered(be.getBlockPos());
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));
        renderPotZone(poseStack, bufferSource, light, snap.currentPot(), potHovered);
        poseStack.popPose();

        // 2. Personal chip stacks centered directly in front of every occupied chair (using exact chair dx/dz)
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
            renderPersonalCluster(poseStack, bufferSource, light, balance, slotIdx, seatHovered);
            poseStack.popPose();
        }
    }

    private static void renderPotZone(PoseStack poseStack, MultiBufferSource bufferSource,
                                      int light, int potAmount, boolean hovered) {
        poseStack.pushPose();
        poseStack.translate(POT_LOCAL_X, 0.0010F, POT_LOCAL_Z);
        renderPotTray(poseStack, bufferSource, light, potAmount > 0, hovered);

        if (potAmount > 0) {
            Map<ChipDenomination, Integer> greedy = ChipDenomination.decomposeGreedy(potAmount);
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
                renderChipStack(poseStack, bufferSource, light, entry.getKey(), count, ox, 0.0055F, oz, idx * 19 + 7);
                idx++;
            }
        }
        poseStack.popPose();
    }

    private static void renderPersonalCluster(PoseStack poseStack,
                                              MultiBufferSource bufferSource,
                                              int light,
                                              int balance,
                                              int seatSeed,
                                              boolean hovered) {
        Map<ChipDenomination, Integer> stacks = ChipDenomination.decomposeCasinoStack(balance);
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
            renderChipStack(poseStack, bufferSource, light, entry.getKey(), count,
                    rowOffset, 0.0046F, 0.0F, seatSeed * 31 + idx * 13);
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

    private static void renderChipStack(PoseStack poseStack,
                                        MultiBufferSource bufferSource,
                                        int light,
                                        ChipDenomination denom,
                                        int count,
                                        float baseX,
                                        float baseY,
                                        float baseZ,
                                        int seed) {
        if (count <= 0) {
            return;
        }
        Matrix4f baseMat = poseStack.last().pose();
        VertexConsumer shadowVc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        drawDisc(shadowVc, baseMat, baseX + 0.003F, Math.max(0.0005F, baseY - 0.0004F), baseZ + 0.004F,
                CHIP_RADIUS * 1.06F, 6, 12, 8, 86, light);

        int pr = (denom.primaryArgb() >> 16) & 0xFF;
        int pg = (denom.primaryArgb() >> 8) & 0xFF;
        int pb = denom.primaryArgb() & 0xFF;
        int sr = (denom.stripeArgb() >> 16) & 0xFF;
        int sg = (denom.stripeArgb() >> 8) & 0xFF;
        int sb = denom.stripeArgb() & 0xFF;

        ResourceLocation faceTex = CHIP_TEXTURES.get(denom);

        for (int i = 0; i < count; i++) {
            int hash = (seed + i * 29) & 0xFF;
            float jx = (((hash % 7) - 3) * 0.0009F);
            float jz = ((((hash / 7) % 7) - 3) * 0.0009F);
            float rotDeg = (hash * 17) % 360;
            float y0 = baseY + i * CHIP_HEIGHT;
            float y1 = y0 + CHIP_HEIGHT;

            poseStack.pushPose();
            poseStack.translate(baseX + jx, 0.0F, baseZ + jz);
            poseStack.mulPose(Axis.YP.rotationDegrees(rotDeg));
            Matrix4f m = poseStack.last().pose();

            VertexConsumer wallVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            drawCylinderWall(wallVc, m, 0.0F, y0, y1, 0.0F, CHIP_RADIUS, pr, pg, pb, sr, sg, sb, light);

            if (i == count - 1) {
                VertexConsumer faceVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(faceTex));
                drawTexturedCap(faceVc, m, y1 + 0.0002F, CHIP_RADIUS, light);
            }
            poseStack.popPose();
        }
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
