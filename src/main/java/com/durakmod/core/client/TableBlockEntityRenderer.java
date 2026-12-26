package com.durakmod.core.client;

import com.durakmod.core.client.render.CardRenderer;
import com.durakmod.core.game.TableWorldState;
import com.durakmod.core.table.blockentity.TableBlockEntity;
import com.durakmod.core.util.FestiveSeason;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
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

    @Override
    public void render(TableBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        poseStack.pushPose();
        poseStack.translate(0.5D, TABLE_TOP_Y, 0.5D);

        if (FestiveSeason.isNewYearSeason()) {
            renderFestiveGarland(poseStack, bufferSource);
        }

        TableGameWorldRenderer<TableWorldState> renderer = ClientGameRegistry.getWorldRenderer(be.getGameId());
        if (renderer != null) {
            renderer.render(be.getClientRenderState(), partialTick, poseStack, bufferSource, packedLight, packedOverlay);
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

    private void renderFestiveGarland(PoseStack poseStack, MultiBufferSource bufferSource) {
        int[][] colors = {
                {255, 76, 76},
                {255, 224, 96},
                {78, 232, 128},
                {102, 217, 255}
        };
        double timeSec = System.currentTimeMillis() / 1000.0;
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(
                ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png")));
        float rimRadius = 1.38F;
        float y = 0.008F;
        float hs = 0.036F;
        int bulbs = 16;

        for (int i = 0; i < bulbs; i++) {
            double ang = (2.0 * Math.PI * i) / bulbs;
            float x = (float) Math.cos(ang) * rimRadius;
            float z = (float) Math.sin(ang) * rimRadius;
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
        return new AABB(blockEntity.getBlockPos()).inflate(2.0D, 1.0D, 2.0D);
    }
}
