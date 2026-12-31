package com.overdeck.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Shared 3D tabletop peripheral prop trays, mats, and coasters rendered in the outer ring
 * of the 3x3 round table to visually separate utility accessories from the central playfield.
 */
public final class TablePropsRenderer {
    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    private TablePropsRenderer() {
    }

    /**
     * Renders a dark-walnut and brass coaster centered at the current local origin
     * (designed to be called inside {@link TableRadioRenderer}'s translated/rotated pose).
     */
    public static void renderRadioCoaster(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));

        float hw = 0.215F;
        float hd = 0.125F;
        float baseY = 0.0008F;
        float topY = 0.0075F;

        // Outer walnut coaster plinth
        drawBox(vc, m, -hw, baseY, -hd, hw, topY, hd, 66, 40, 22, 255, packedLight);
        // Subtle brass bevel rim around top perimeter
        float rimT = 0.009F;
        float rimY1 = topY;
        float rimY2 = topY + 0.0022F;
        drawBox(vc, m, -hw + 0.004F, rimY1, -hd + 0.004F, hw - 0.004F, rimY2, -hd + 0.004F + rimT, 196, 158, 78, 255, packedLight);
        drawBox(vc, m, -hw + 0.004F, rimY1, hd - 0.004F - rimT, hw - 0.004F, rimY2, hd - 0.004F, 196, 158, 78, 255, packedLight);
        drawBox(vc, m, -hw + 0.004F, rimY1, -hd + 0.004F + rimT, -hw + 0.004F + rimT, rimY2, hd - 0.004F - rimT, 196, 158, 78, 255, packedLight);
        drawBox(vc, m, hw - 0.004F - rimT, rimY1, -hd + 0.004F + rimT, hw - 0.004F, rimY2, hd - 0.004F - rimT, 196, 158, 78, 255, packedLight);
        // Recessed deep-emerald felt pad inside the coaster
        drawBox(vc, m, -hw + 0.016F, topY, -hd + 0.016F, hw - 0.016F, topY + 0.0012F, hd - 0.016F, 16, 48, 28, 255, packedLight);
    }

    /**
     * Renders a low-profile wooden and brass dealing tray beneath a card deck.
     * When {@code openRightForTrump} is true, the +X lip is left open so a sideways bottom trump
     * card slides naturally out of the tray without clipping.
     */
    public static void renderDeckTray(PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight,
                                      float x, float z,
                                      float cardW, float cardH,
                                      float rotYDeg,
                                      boolean openRightForTrump) {
        poseStack.pushPose();
        poseStack.translate(x, 0.0F, z);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }

        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));

        float padX = 0.032F;
        float padZ = 0.030F;
        float hw = cardW * 0.5F + padX;
        float hh = cardH * 0.5F + padZ;
        float bedY0 = 0.0008F;
        float bedY1 = 0.0034F;
        float railH = 0.016F;
        float railT = 0.018F;

        // Recessed dark-oak base bed
        drawBox(vc, m, -hw, bedY0, -hh, hw, bedY1, hh, 56, 34, 19, 255, packedLight);
        // Dark velvet inner liner
        drawBox(vc, m, -hw + railT, bedY1, -hh + railT, hw - (openRightForTrump ? 0.006F : railT), bedY1 + 0.0008F, hh - railT,
                14, 42, 24, 255, packedLight);

        // Low side rails (Top -Z, Bottom +Z, Left -X, and optionally Right +X)
        drawBox(vc, m, -hw, bedY1, -hh, hw, railH, -hh + railT, 84, 52, 28, 255, packedLight);
        drawBox(vc, m, -hw, bedY1, hh - railT, hw, railH, hh, 84, 52, 28, 255, packedLight);
        drawBox(vc, m, -hw, bedY1, -hh + railT, -hw + railT, railH, hh - railT, 84, 52, 28, 255, packedLight);
        if (!openRightForTrump) {
            drawBox(vc, m, hw - railT, bedY1, -hh + railT, hw, railH, hh - railT, 84, 52, 28, 255, packedLight);
        }

        // Brass corner accents on top of the rails
        float capL = 0.044F;
        float capY0 = railH;
        float capY1 = railH + 0.0024F;
        // Top-left & bottom-left brass L-caps
        drawBox(vc, m, -hw, capY0, -hh, -hw + capL, capY1, -hh + railT, 206, 166, 82, 255, packedLight);
        drawBox(vc, m, -hw, capY0, -hh, -hw + railT, capY1, -hh + capL, 206, 166, 82, 255, packedLight);
        drawBox(vc, m, -hw, capY0, hh - railT, -hw + capL, capY1, hh, 206, 166, 82, 255, packedLight);
        drawBox(vc, m, -hw, capY0, hh - capL, -hw + railT, capY1, hh, 206, 166, 82, 255, packedLight);
        // Top-right & bottom-right brass end caps
        drawBox(vc, m, hw - capL, capY0, -hh, hw, capY1, -hh + railT, 206, 166, 82, 255, packedLight);
        drawBox(vc, m, hw - capL, capY0, hh - railT, hw, capY1, hh, 206, 166, 82, 255, packedLight);

        poseStack.popPose();
    }

    /**
     * Renders a flat dark-emerald recessed felt mat with thin brass corner brackets
     * to neatly frame a discard pile zone on the table.
     */
    public static void renderDiscardZoneMat(PoseStack poseStack,
                                            MultiBufferSource bufferSource,
                                            int packedLight,
                                            float x, float z,
                                            float w, float h,
                                            float rotYDeg) {
        poseStack.pushPose();
        poseStack.translate(x, 0.0F, z);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }

        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));

        float hw = w * 0.5F;
        float hh = h * 0.5F;
        float yMat = 0.0009F;
        float yTrim = 0.0014F;

        // Subtle recessed deeper-emerald mat
        addTopQuad(vc, m, -hw, -hh, hw, hh, yMat, 14, 54, 29, 255, packedLight);

        // Thin brass corner brackets (L-shaped corners)
        float arm = Math.min(0.068F, Math.min(w, h) * 0.24F);
        float t = 0.0095F;
        // Top-left
        addTopQuad(vc, m, -hw, -hh, -hw + arm, -hh + t, yTrim, 198, 158, 76, 255, packedLight);
        addTopQuad(vc, m, -hw, -hh, -hw + t, -hh + arm, yTrim, 198, 158, 76, 255, packedLight);
        // Top-right
        addTopQuad(vc, m, hw - arm, -hh, hw, -hh + t, yTrim, 198, 158, 76, 255, packedLight);
        addTopQuad(vc, m, hw - t, -hh, hw, -hh + arm, yTrim, 198, 158, 76, 255, packedLight);
        // Bottom-left
        addTopQuad(vc, m, -hw, hh - t, -hw + arm, hh, yTrim, 198, 158, 76, 255, packedLight);
        addTopQuad(vc, m, -hw, hh - arm, -hw + t, hh, yTrim, 198, 158, 76, 255, packedLight);
        // Bottom-right
        addTopQuad(vc, m, hw - arm, hh - t, hw, hh, yTrim, 198, 158, 76, 255, packedLight);
        addTopQuad(vc, m, hw - t, hh - arm, hw, hh, yTrim, 198, 158, 76, 255, packedLight);

        poseStack.popPose();
    }

    /**
     * Renders a stitched saddle-leather pad with small brass corner studs
     * designed to rest beneath the Durak bluff-inspection magnifier dispenser.
     */
    public static void renderLeatherPad(PoseStack poseStack,
                                        MultiBufferSource bufferSource,
                                        int packedLight,
                                        float x, float z,
                                        float w, float h,
                                        float rotYDeg) {
        poseStack.pushPose();
        poseStack.translate(x, 0.0F, z);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }

        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));

        float hw = w * 0.5F;
        float hh = h * 0.5F;
        float y0 = 0.0008F;
        float y1 = 0.0036F;

        // Warm dark-leather bevel body
        drawBox(vc, m, -hw, y0, -hh, hw, y1, hh, 96, 56, 30, 255, packedLight);
        // Lighter saddle-leather top surface inset
        float inset = 0.012F;
        addTopQuad(vc, m, -hw + inset, -hh + inset, hw - inset, hh - inset, y1 + 0.0004F,
                118, 72, 39, 255, packedLight);

        // Subtle inner tan stitching frame
        float st = 0.018F;
        float stW = 0.005F;
        float ySt = y1 + 0.0008F;
        addTopQuad(vc, m, -hw + st, -hh + st, hw - st, -hh + st + stW, ySt, 168, 124, 72, 255, packedLight);
        addTopQuad(vc, m, -hw + st, hh - st - stW, hw - st, hh - st, ySt, 168, 124, 72, 255, packedLight);
        addTopQuad(vc, m, -hw + st, -hh + st, -hw + st + stW, hh - st, ySt, 168, 124, 72, 255, packedLight);
        addTopQuad(vc, m, hw - st - stW, -hh + st, hw - st, hh - st, ySt, 168, 124, 72, 255, packedLight);

        // 4 tiny brass corner studs
        float studOff = 0.020F;
        float studR = 0.0075F;
        float sx = hw - studOff;
        float sz = hh - studOff;
        drawBox(vc, m, -sx - studR, y1, -sz - studR, -sx + studR, y1 + 0.0022F, -sz + studR, 212, 174, 86, 255, packedLight);
        drawBox(vc, m, sx - studR, y1, -sz - studR, sx + studR, y1 + 0.0022F, -sz + studR, 212, 174, 86, 255, packedLight);
        drawBox(vc, m, -sx - studR, y1, sz - studR, -sx + studR, y1 + 0.0022F, sz + studR, 212, 174, 86, 255, packedLight);
        drawBox(vc, m, sx - studR, y1, sz - studR, sx + studR, y1 + 0.0022F, sz + studR, 212, 174, 86, 255, packedLight);

        poseStack.popPose();
    }

    /**
     * Renders a subtle recessed emerald felt lane strip with thin brass end ticks and a
     * framed center anchor slot (used by Devyatka's 4 horizontal suit tracks).
     */
    public static void renderSuitLaneGuide(PoseStack poseStack,
                                           MultiBufferSource bufferSource,
                                           int packedLight,
                                           float minX, float maxX,
                                           float centerX, float z,
                                           float cardW, float cardH,
                                           int centerBracketRgb) {
        poseStack.pushPose();
        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));

        float laneH = cardH * 0.88F;
        float halfH = laneH * 0.5F;
        float padX = cardW * 0.52F;
        float x1 = minX - padX;
        float x2 = maxX + padX;
        float yLane = 0.0007F;
        float yTrim = 0.0011F;

        int br = (centerBracketRgb >> 16) & 0xFF;
        int bg = (centerBracketRgb >> 8) & 0xFF;
        int bb = centerBracketRgb & 0xFF;
        // Softly muted lane border tint derived from bracket accent
        int lr = Math.round(br * 0.58F + 42 * 0.42F);
        int lg = Math.round(bg * 0.58F + 72 * 0.42F);
        int lb = Math.round(bb * 0.58F + 46 * 0.42F);

        // Subtle deeper-emerald lane strip
        addTopQuad(vc, m, x1, z - halfH, x2, z + halfH, yLane, 15, 58, 32, 255, packedLight);

        // Delicate horizontal hairlines along top/bottom lane edges
        float lineT = 0.0045F;
        addTopQuad(vc, m, x1 + 0.02F, z - halfH, x2 - 0.02F, z - halfH + lineT, yTrim, lr, lg, lb, 255, packedLight);
        addTopQuad(vc, m, x1 + 0.02F, z + halfH - lineT, x2 - 0.02F, z + halfH, yTrim, lr, lg, lb, 255, packedLight);

        // Thin center-anchor corner brackets around the 9 slot in the active deck's suit accent color
        float hw = cardW * 0.52F;
        float hh = cardH * 0.52F;
        float arm = Math.min(0.045F, cardW * 0.24F);
        float t = 0.0065F;
        float cx1 = centerX - hw;
        float cx2 = centerX + hw;
        float cz1 = z - hh;
        float cz2 = z + hh;
        addTopQuad(vc, m, cx1, cz1, cx1 + arm, cz1 + t, yTrim, br, bg, bb, 255, packedLight);
        addTopQuad(vc, m, cx1, cz1, cx1 + t, cz1 + arm, yTrim, br, bg, bb, 255, packedLight);
        addTopQuad(vc, m, cx2 - arm, cz1, cx2, cz1 + t, yTrim, br, bg, bb, 255, packedLight);
        addTopQuad(vc, m, cx2 - t, cz1, cx2, cz1 + arm, yTrim, br, bg, bb, 255, packedLight);
        addTopQuad(vc, m, cx1, cz2 - t, cx1 + arm, cz2, yTrim, br, bg, bb, 255, packedLight);
        addTopQuad(vc, m, cx1, cz2 - arm, cx1 + t, cz2, yTrim, br, bg, bb, 255, packedLight);
        addTopQuad(vc, m, cx2 - arm, cz2 - t, cx2, cz2, yTrim, br, bg, bb, 255, packedLight);
        addTopQuad(vc, m, cx2 - t, cz2 - arm, cx2, cz2, yTrim, br, bg, bb, 255, packedLight);

        poseStack.popPose();
    }

    private static void addTopQuad(VertexConsumer vc, Matrix4f m,
                                   float x1, float z1, float x2, float z2, float y,
                                   int r, int g, int b, int a, int light) {
        vc.addVertex(m, x1, y, z2).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(m, x1, y, z1).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(m, x2, y, z1).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(m, x2, y, z2).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
    }

    private static void addQuad(VertexConsumer vc, Matrix4f m,
                                float x1, float y1, float z1,
                                float x2, float y2, float z2,
                                float x3, float y3, float z3,
                                float x4, float y4, float z4,
                                int r, int g, int b, int a, int light,
                                float nx, float ny, float nz) {
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(m, x4, y4, z4).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
    }

    private static void drawBox(VertexConsumer vc, Matrix4f m,
                                float x1, float y1, float z1,
                                float x2, float y2, float z2,
                                int r, int g, int b, int a, int light) {
        addQuad(vc, m, x2, y1, z1, x2, y2, z1, x1, y2, z1, x1, y1, z1, r, g, b, a, light, 0, 0, -1);
        addQuad(vc, m, x1, y1, z2, x1, y2, z2, x2, y2, z2, x2, y1, z2, r, g, b, a, light, 0, 0, 1);
        addQuad(vc, m, x1, y1, z1, x1, y2, z1, x1, y2, z2, x1, y1, z2, r, g, b, a, light, -1, 0, 0);
        addQuad(vc, m, x2, y1, z2, x2, y2, z2, x2, y2, z1, x2, y1, z1, r, g, b, a, light, 1, 0, 0);
        addQuad(vc, m, x1, y2, z2, x1, y2, z1, x2, y2, z1, x2, y2, z2, r, g, b, a, light, 0, 1, 0);
        addQuad(vc, m, x1, y1, z1, x1, y1, z2, x2, y1, z2, x2, y1, z1, r, g, b, a, light, 0, -1, 0);
    }
}
