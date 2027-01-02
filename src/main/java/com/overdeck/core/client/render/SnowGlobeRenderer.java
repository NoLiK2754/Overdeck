package com.overdeck.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.overdeck.core.util.TableSeatLayout;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Cozy 3D tabletop snow-globe miniature (dark-oak base, tiny cabin with glowing window,
 * spruce tree, swirling snowflakes, and translucent glass dome).
 */
public final class SnowGlobeRenderer {
    public static final float POS_X = TableSeatLayout.SNOW_GLOBE_CANONICAL_X;
    public static final float POS_Z = TableSeatLayout.SNOW_GLOBE_CANONICAL_Z;

    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    private SnowGlobeRenderer() {
    }

    public static void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        render(poseStack, bufferSource, packedLight, POS_X, POS_Z, 1.0F);
    }

    public static void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                              float posX, float posZ, float scale) {
        poseStack.pushPose();
        poseStack.translate(posX, 0.0F, posZ);
        if (scale != 1.0F) {
            poseStack.scale(scale, scale, scale);
        }

        // 1. Solid dark-oak pedestal & brass trim ring
        drawBox(poseStack, bufferSource, -0.145F, 0.0F, -0.145F, 0.145F, 0.045F, 0.145F,
                72, 44, 24, 255, packedLight, false);
        drawBox(poseStack, bufferSource, -0.132F, 0.045F, -0.132F, 0.132F, 0.058F, 0.132F,
                210, 166, 78, 255, packedLight, false);

        // 2. Snowy floor inside the globe
        drawBox(poseStack, bufferSource, -0.118F, 0.058F, -0.118F, 0.118F, 0.072F, 0.118F,
                240, 246, 255, 255, packedLight, false);

        // 3. Cozy miniature cabin (oak walls, crimson pitched roof, snow cap, glowing window)
        drawBox(poseStack, bufferSource, -0.060F, 0.072F, -0.040F, 0.030F, 0.132F, 0.045F,
                148, 102, 58, 255, packedLight, false);
        drawBox(poseStack, bufferSource, -0.070F, 0.132F, -0.050F, 0.040F, 0.156F, 0.055F,
                158, 36, 40, 255, packedLight, false);
        drawBox(poseStack, bufferSource, -0.056F, 0.156F, -0.036F, 0.026F, 0.172F, 0.041F,
                245, 248, 255, 255, packedLight, false);
        // Glowing warm window (front & side)
        drawBox(poseStack, bufferSource, -0.026F, 0.094F, 0.044F, -0.002F, 0.118F, 0.049F,
                255, 224, 118, 255, LightTexture.FULL_BRIGHT, false);
        drawBox(poseStack, bufferSource, 0.029F, 0.094F, -0.008F, 0.034F, 0.118F, 0.016F,
                255, 224, 118, 255, LightTexture.FULL_BRIGHT, false);

        // 4. Tiny spruce tree next to the cabin
        drawBox(poseStack, bufferSource, 0.058F, 0.072F, -0.020F, 0.074F, 0.098F, -0.004F,
                96, 62, 34, 255, packedLight, false);
        drawBox(poseStack, bufferSource, 0.040F, 0.098F, -0.038F, 0.092F, 0.132F, 0.014F,
                34, 102, 54, 255, packedLight, false);
        drawBox(poseStack, bufferSource, 0.048F, 0.132F, -0.030F, 0.084F, 0.160F, 0.006F,
                42, 118, 62, 255, packedLight, false);
        drawBox(poseStack, bufferSource, 0.058F, 0.160F, -0.020F, 0.074F, 0.178F, -0.004F,
                240, 246, 255, 255, packedLight, false);

        // 5. Swirling white snowflakes inside the dome
        double t = System.currentTimeMillis() / 1000.0;
        for (int i = 0; i < 12; i++) {
            double angle = t * (0.85 + (i % 3) * 0.25) + i * (Math.PI * 2.0 / 12.0);
            float rad = 0.055F + (i % 3) * 0.022F;
            float sx = (float) Math.cos(angle) * rad;
            float sz = (float) Math.sin(angle) * rad;
            float sy = 0.085F + (float) (((i * 0.017) + (t * 0.032)) % 0.145);
            float hs = 0.008F;

            poseStack.pushPose();
            poseStack.translate(sx, sy, sz);
            poseStack.mulPose(Axis.YP.rotation((float) -angle));
            Matrix4f sm = poseStack.last().pose();
            VertexConsumer svc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            svc.addVertex(sm, -hs, -hs, 0.0F).setColor(255, 255, 255, 255).setUv(0, 0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
            svc.addVertex(sm, -hs, hs, 0.0F).setColor(255, 255, 255, 255).setUv(0, 1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
            svc.addVertex(sm, hs, hs, 0.0F).setColor(255, 255, 255, 255).setUv(1, 1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
            svc.addVertex(sm, hs, -hs, 0.0F).setColor(255, 255, 255, 255).setUv(1, 0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
            poseStack.popPose();
        }

        // 6. Translucent pale-blue glass dome
        drawBox(poseStack, bufferSource, -0.125F, 0.058F, -0.125F, 0.125F, 0.258F, 0.125F,
                215, 238, 255, 68, LightTexture.FULL_BRIGHT, true);

        poseStack.popPose();
    }

    private static void drawBox(PoseStack poseStack, MultiBufferSource bufferSource,
                                float x1, float y1, float z1, float x2, float y2, float z2,
                                int r, int g, int b, int a, int light, boolean translucent) {
        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(
                translucent ? RenderType.entityTranslucent(WHITE_TEX) : RenderType.entityCutoutNoCull(WHITE_TEX));
        // North (-Z)
        vc.addVertex(m, x2, y1, z1).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x2, y2, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x1, y2, z1).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        // South (+Z)
        vc.addVertex(m, x1, y1, z2).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x1, y2, z2).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(m, x2, y1, z2).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        // West (-X)
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x1, y2, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x1, y2, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(m, x1, y1, z2).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        // East (+X)
        vc.addVertex(m, x2, y1, z2).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x2, y2, z1).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(m, x2, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        // Up (+Y)
        vc.addVertex(m, x1, y2, z2).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x1, y2, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x2, y2, z1).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        // Down (-Y)
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x1, y1, z2).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x2, y1, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(m, x2, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
    }
}
