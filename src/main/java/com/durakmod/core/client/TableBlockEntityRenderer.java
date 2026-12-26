package com.durakmod.core.client;

import com.durakmod.DurakMod;
import com.durakmod.core.client.audio.TableMusicManager;
import com.durakmod.core.client.camera.TableRadioInteraction;
import com.durakmod.core.client.render.CardRenderer;
import com.durakmod.core.client.render.SnowGlobeRenderer;
import com.durakmod.core.client.render.TableParticipantRenderer;
import com.durakmod.core.client.render.TableRadioRenderer;
import com.durakmod.core.game.TableWorldState;
import com.durakmod.core.table.block.TableChairSlots;
import com.durakmod.core.table.blockentity.TableBlockEntity;
import com.durakmod.core.table.entity.SeatEntity;
import com.durakmod.core.util.FestiveSeason;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/**
 * Universal 3D BlockEntityRenderer for the 3x3 round game table.
 * Renders seasonal rim garland and delegates tabletop contents to the active {@link TableGameWorldRenderer}.
 */
public class TableBlockEntityRenderer implements BlockEntityRenderer<TableBlockEntity> {
    public static final float CARD_W = 0.23F;
    public static final float CARD_H = 0.33F;
    public static final float TABLE_TOP_Y = 1.004F;

    public TableBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static float getPersonalSurfaceYawRad(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player != null && player.getVehicle() instanceof SeatEntity seat) {
            TableChairSlots.Slot slot = TableChairSlots.findSlotForTable(tablePos, seat.getChairPos());
            if (slot != null) {
                return (float) (Math.PI * 0.5) - slot.angleRad();
            }
        }
        return 0.0F;
    }

    @Override
    public void render(TableBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        poseStack.pushPose();
        poseStack.translate(0.5D, TABLE_TOP_Y, 0.5D);

        if (be.getLevel() != null && (be.getClientRenderState() == null || !be.getClientRenderState().isMatchActive())) {
            TableParticipantRenderer.renderGhostChairHints(
                    be.getLevel(), be.getBlockPos(), poseStack, bufferSource, packedLight, packedOverlay);
        }

        boolean newYearSeason = FestiveSeason.isNewYearSeason();
        if (newYearSeason) {
            renderFestiveGarland(poseStack, bufferSource);
        }

        float surfaceYawRad = getPersonalSurfaceYawRad(be.getBlockPos());
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotation(surfaceYawRad));

        if (newYearSeason) {
            SnowGlobeRenderer.render(poseStack, bufferSource, packedLight);
        }

        TableRadioRenderer.render(
                poseStack,
                bufferSource,
                packedLight,
                TableMusicManager.isPlayingForTable(be.getBlockPos()),
                TableRadioInteraction.isRadioHovered(be.getBlockPos()));

        poseStack.popPose();

        TableGameWorldRenderer<TableWorldState> renderer = ClientGameRegistry.getWorldRenderer(be.getGameId());
        if (renderer != null) {
            renderer.render(be.getBlockPos(), be.getClientRenderState(), partialTick, poseStack, bufferSource, packedLight, packedOverlay);
        }

        poseStack.popPose();
    }

    public static void renderCardStack(PoseStack poseStack, MultiBufferSource bufferSource, int light,
                                       float x, float baseY, float z, int layers, float baseRotDeg) {
        for (int i = 0; i < layers; i++) {
            float jitterRot = baseRotDeg + ((i % 3) - 1) * 2.2F;
            float jx = x + ((i % 2 == 0) ? -0.004F : 0.004F);
            float jz = z + ((i % 3 == 0) ? 0.003F : -0.003F);
            renderFlatQuad(poseStack, bufferSource, CardRenderer.CARD_BACK,
                    jx, baseY + i * 0.004F, jz, CARD_W, CARD_H, jitterRot, light);
        }
    }

    public static void renderFlatQuad(PoseStack poseStack, MultiBufferSource bufferSource, ResourceLocation texture,
                                      float x, float y, float z, float w, float h, float rotYDeg, int packedLight) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);

        poseStack.popPose();
    }

    public static void renderQuad3D(PoseStack poseStack, MultiBufferSource bufferSource, ResourceLocation texture,
                                    float w, float h, int packedLight, int r, int g, int b, int a) {
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
    }

    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png");
    private static final ResourceLocation GARLAND_GLOW_TEX =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/block/garland_glow.png");

    public static void renderColoredQuad3D(PoseStack poseStack, MultiBufferSource bufferSource,
                                           float w, float h, int packedLight, int r, int g, int b, int a) {
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
    }

    private void renderFestiveGarland(PoseStack poseStack, MultiBufferSource bufferSource) {
        int[][] colors = {
                {255, 76, 76},
                {255, 224, 96},
                {78, 232, 128},
                {102, 217, 255}
        };
        double timeSec = System.currentTimeMillis() / 1000.0;
        float rimHalf = 1.42F;
        float chamferLimit = 2.46F;
        float y = 0.009F;
        float hs = 0.032F;
        float hsGlow = 0.115F;
        int bulbs = 16;

        // Pass 1: glow halos (never hold two VertexConsumers from MultiBufferSource at once)
        VertexConsumer glowVc = bufferSource.getBuffer(RenderType.entityTranslucent(GARLAND_GLOW_TEX));
        for (int i = 0; i < bulbs; i++) {
            double ang = (2.0 * Math.PI * i) / bulbs;
            float cx = (float) Math.cos(ang);
            float sz = (float) Math.sin(ang);
            float scale = rimHalf / Math.max(Math.abs(cx), Math.abs(sz));
            float x = cx * scale;
            float z = sz * scale;
            float sum = Math.abs(x) + Math.abs(z);
            if (sum > chamferLimit) {
                float factor = chamferLimit / sum;
                x *= factor;
                z *= factor;
            }
            double twinkle = 0.55 + 0.45 * Math.sin(timeSec * 3.8 + i * 1.15);
            int[] base = colors[i % colors.length];
            int glowA = (int) Math.min(255, 118 * twinkle);

            poseStack.pushPose();
            poseStack.translate(x, y - 0.003F, z);
            Matrix4f glowMat = poseStack.last().pose();
            glowVc.addVertex(glowMat, -hsGlow, 0.0F, -hsGlow).setColor(base[0], base[1], base[2], glowA).setUv(0.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            glowVc.addVertex(glowMat, -hsGlow, 0.0F, hsGlow).setColor(base[0], base[1], base[2], glowA).setUv(0.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            glowVc.addVertex(glowMat, hsGlow, 0.0F, hsGlow).setColor(base[0], base[1], base[2], glowA).setUv(1.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            glowVc.addVertex(glowMat, hsGlow, 0.0F, -hsGlow).setColor(base[0], base[1], base[2], glowA).setUv(1.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            poseStack.popPose();
        }

        // Pass 2: solid bulbs
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        for (int i = 0; i < bulbs; i++) {
            double ang = (2.0 * Math.PI * i) / bulbs;
            float cx = (float) Math.cos(ang);
            float sz = (float) Math.sin(ang);
            float scale = rimHalf / Math.max(Math.abs(cx), Math.abs(sz));
            float x = cx * scale;
            float z = sz * scale;
            float sum = Math.abs(x) + Math.abs(z);
            if (sum > chamferLimit) {
                float factor = chamferLimit / sum;
                x *= factor;
                z *= factor;
            }
            double twinkle = 0.55 + 0.45 * Math.sin(timeSec * 3.8 + i * 1.15);
            int[] base = colors[i % colors.length];
            int r = (int) Math.min(255, base[0] * twinkle);
            int g = (int) Math.min(255, base[1] * twinkle);
            int b = (int) Math.min(255, base[2] * twinkle);

            poseStack.pushPose();
            poseStack.translate(x, y, z);
            poseStack.mulPose(Axis.YP.rotationDegrees(45.0F));
            Matrix4f mat = poseStack.last().pose();
            vc.addVertex(mat, -hs, 0.0F, -hs).setColor(r, g, b, 255).setUv(0.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(mat, -hs, 0.0F, hs).setColor(r, g, b, 255).setUv(0.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(mat, hs, 0.0F, hs).setColor(r, g, b, 255).setUv(1.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            vc.addVertex(mat, hs, 0.0F, -hs).setColor(r, g, b, 255).setUv(1.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            poseStack.popPose();
        }
    }

    @Override
    public boolean shouldRenderOffScreen(TableBlockEntity blockEntity) {
        return true;
    }

    @Override
    public AABB getRenderBoundingBox(TableBlockEntity blockEntity) {
        return new AABB(blockEntity.getBlockPos()).inflate(3.5D, 2.5D, 3.5D);
    }
}
