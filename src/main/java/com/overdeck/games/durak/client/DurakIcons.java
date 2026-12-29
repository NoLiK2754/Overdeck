package com.overdeck.games.durak.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.overdeck.OverdeckMod;
import com.overdeck.games.durak.engine.DurakEpoletRank;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Durak-specific icons: military epaulet ranks, defender shield badge,
 * and 3D billboard magnifier / holder-type (player vs bot) icons.
 */
final class DurakIcons {
    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final ResourceLocation[] EPOLET_TEXTURES = new ResourceLocation[DurakEpoletRank.MAX_LEVEL];

    static {
        for (int i = 0; i < DurakEpoletRank.MAX_LEVEL; i++) {
            EPOLET_TEXTURES[i] = ResourceLocation.fromNamespaceAndPath(
                    OverdeckMod.MOD_ID, "textures/gui/epolets/epolet_" + (i + 1) + ".png");
        }
    }

    private DurakIcons() {
    }

    static void drawEpoletIcon(GuiGraphics graphics, int level, int x, int y, int size) {
        if (level <= 0) {
            return;
        }
        int idx = Math.max(0, Math.min(DurakEpoletRank.MAX_LEVEL - 1, level - 1));
        RenderSystem.enableBlend();
        graphics.blit(EPOLET_TEXTURES[idx], x, y, size, size, 0.0F, 0.0F, 16, 16, 16, 16);
    }

    static void drawShieldIcon(GuiGraphics graphics, int x, int y) {
        int rim = 0xFFB8EEFF;
        int body = 0xFF2E78B8;
        int shine = 0xFFE6FAFF;
        graphics.fill(x, y, x + 7, y + 1, rim);
        graphics.fill(x, y + 1, x + 7, y + 4, rim);
        graphics.fill(x + 1, y + 4, x + 6, y + 6, rim);
        graphics.fill(x + 2, y + 6, x + 5, y + 7, rim);
        graphics.fill(x + 3, y + 7, x + 4, y + 8, rim);

        graphics.fill(x + 1, y + 1, x + 6, y + 4, body);
        graphics.fill(x + 2, y + 4, x + 5, y + 6, body);
        graphics.fill(x + 3, y + 6, x + 4, y + 7, body);

        graphics.fill(x + 1, y + 1, x + 3, y + 3, shine);
        graphics.fill(x + 1, y + 3, x + 2, y + 4, shine);
    }

    /**
     * Renders a compact camera-facing 3D magnifier icon next to an active holder's nameplate/seat.
     */
    static void renderMagnifierIcon3D(PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      float x,
                                      float y,
                                      float z,
                                      float scale,
                                      int r,
                                      int g,
                                      int b,
                                      boolean isBot) {
        Minecraft mc = Minecraft.getInstance();
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(mc.gameRenderer.getMainCamera().rotation());
        poseStack.scale(scale, scale, scale);

        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        Matrix4f mat = poseStack.last().pose();

        // Dark circular/rounded badge backing with seat-colored border
        addBillboardQuad(vc, mat, -0.62F, -0.62F, 0.62F, 0.62F, -0.015F, r, g, b, 220);
        addBillboardQuad(vc, mat, -0.54F, -0.54F, 0.54F, 0.54F, -0.010F,
                isBot ? 16 : 22, isBot ? 28 : 22, isBot ? 38 : 18, 225);

        // Lens ring (centered slightly top-left at (-0.08, 0.12))
        int rimR = isBot ? Math.min(255, (r + 166) / 2) : Math.min(255, (r + 235) / 2);
        int rimG = isBot ? Math.min(255, (g + 224) / 2) : Math.min(255, (g + 195) / 2);
        int rimB = isBot ? Math.min(255, (b + 255) / 2) : Math.min(255, (b + 110) / 2);
        // Outer rim ring (4 edges)
        addBillboardQuad(vc, mat, -0.36F, 0.30F, 0.18F, 0.40F, 0.002F, rimR, rimG, rimB, 255);
        addBillboardQuad(vc, mat, -0.36F, -0.14F, 0.18F, -0.04F, 0.002F, rimR, rimG, rimB, 255);
        addBillboardQuad(vc, mat, -0.36F, -0.04F, -0.26F, 0.30F, 0.002F, rimR, rimG, rimB, 255);
        addBillboardQuad(vc, mat, 0.08F, -0.04F, 0.18F, 0.30F, 0.002F, rimR, rimG, rimB, 255);

        // Glass interior + glint
        addBillboardQuad(vc, mat, -0.26F, -0.04F, 0.08F, 0.30F, 0.001F,
                isBot ? 170 : 196, isBot ? 232 : 240, 255, 175);
        addBillboardQuad(vc, mat, -0.20F, 0.16F, -0.08F, 0.24F, 0.004F, 255, 255, 255, 220);

        // Diagonal wooden handle extending toward bottom-right
        addBillboardQuad(vc, mat, 0.10F, -0.18F, 0.22F, -0.06F, 0.003F, 140, 88, 48, 255);
        addBillboardQuad(vc, mat, 0.18F, -0.28F, 0.32F, -0.14F, 0.003F, 128, 76, 40, 255);
        addBillboardQuad(vc, mat, 0.26F, -0.38F, 0.40F, -0.24F, 0.003F, 118, 68, 34, 255);

        poseStack.popPose();
    }

    /**
     * Draws a tiny crisp Player (head+shoulders) or Bot (ghost-bot head with cyan eyes) icon
     * inside an already billboard-aligned pose stack (e.g. inside a name plaque).
     */
    static void drawHolderTypeIconInBillboard(VertexConsumer vc,
                                              Matrix4f mat,
                                              float cx,
                                              float cy,
                                              float halfSize,
                                              boolean isBot,
                                              int seatR,
                                              int seatG,
                                              int seatB,
                                              int alpha) {
        if (isBot) {
            // Ghost-bot villager/bot silhouette: translucent icy-cyan head + glowing eyes + antenna/brow
            addBillboardQuad(vc, mat,
                    cx - halfSize * 0.75F, cy - halfSize * 0.85F,
                    cx + halfSize * 0.75F, cy + halfSize * 0.75F,
                    0.002F, 155, 220, 255, Math.round(alpha * 0.85F));
            // Seat-colored brow/visor band
            addBillboardQuad(vc, mat,
                    cx - halfSize * 0.75F, cy + halfSize * 0.42F,
                    cx + halfSize * 0.75F, cy + halfSize * 0.75F,
                    0.003F, seatR, seatG, seatB, alpha);
            // Glowing bot eyes
            addBillboardQuad(vc, mat,
                    cx - halfSize * 0.48F, cy - halfSize * 0.05F,
                    cx - halfSize * 0.14F, cy + halfSize * 0.24F,
                    0.004F, 22, 46, 68, alpha);
            addBillboardQuad(vc, mat,
                    cx + halfSize * 0.14F, cy - halfSize * 0.05F,
                    cx + halfSize * 0.48F, cy + halfSize * 0.24F,
                    0.004F, 22, 46, 68, alpha);
            // Bright cyan pupils
            addBillboardQuad(vc, mat,
                    cx - halfSize * 0.40F, cy + halfSize * 0.02F,
                    cx - halfSize * 0.22F, cy + halfSize * 0.18F,
                    0.005F, 160, 248, 255, alpha);
            addBillboardQuad(vc, mat,
                    cx + halfSize * 0.22F, cy + halfSize * 0.02F,
                    cx + halfSize * 0.40F, cy + halfSize * 0.18F,
                    0.005F, 160, 248, 255, alpha);
        } else {
            // Human player silhouette: skin-tone head + seat-colored shoulders
            addBillboardQuad(vc, mat,
                    cx - halfSize * 0.46F, cy + halfSize * 0.05F,
                    cx + halfSize * 0.46F, cy + halfSize * 0.82F,
                    0.003F, 236, 204, 174, alpha);
            // Hair cap
            addBillboardQuad(vc, mat,
                    cx - halfSize * 0.48F, cy + halfSize * 0.56F,
                    cx + halfSize * 0.48F, cy + halfSize * 0.84F,
                    0.004F, 92, 62, 42, alpha);
            // Shoulders in seat color
            addBillboardQuad(vc, mat,
                    cx - halfSize * 0.80F, cy - halfSize * 0.82F,
                    cx + halfSize * 0.80F, cy - halfSize * 0.04F,
                    0.003F, seatR, seatG, seatB, alpha);
        }
    }

    /**
     * Draws a tiny crisp Player (head+shoulders) or Bot (ghost-bot head with cyan eyes) icon
     * on a horizontal tabletop plaque already rotated by {@code Axis.XP.rotationDegrees(90)}.
     * In this plane: +X is viewer-right, +Y is viewer-down, -Z is up toward camera.
     */
    static void drawHolderTypeIconHorizontal(VertexConsumer vc,
                                             Matrix4f mat,
                                             float cx,
                                             float cy,
                                             float halfSize,
                                             boolean isBot,
                                             int seatR,
                                             int seatG,
                                             int seatB,
                                             int alpha) {
        if (isBot) {
            // Ghost-bot head
            addFlatPlaneQuad(vc, mat,
                    cx - halfSize * 0.78F, cy - halfSize * 0.80F,
                    cx + halfSize * 0.78F, cy + halfSize * 0.82F,
                    -0.0004F, 155, 220, 255, Math.round(alpha * 0.90F));
            // Seat-colored top visor band
            addFlatPlaneQuad(vc, mat,
                    cx - halfSize * 0.78F, cy - halfSize * 0.80F,
                    cx + halfSize * 0.78F, cy - halfSize * 0.42F,
                    -0.0006F, seatR, seatG, seatB, alpha);
            // Dark eye sockets
            addFlatPlaneQuad(vc, mat,
                    cx - halfSize * 0.50F, cy - halfSize * 0.22F,
                    cx - halfSize * 0.12F, cy + halfSize * 0.14F,
                    -0.0008F, 22, 46, 68, alpha);
            addFlatPlaneQuad(vc, mat,
                    cx + halfSize * 0.12F, cy - halfSize * 0.22F,
                    cx + halfSize * 0.50F, cy + halfSize * 0.14F,
                    -0.0008F, 22, 46, 68, alpha);
            // Glowing cyan pupils
            addFlatPlaneQuad(vc, mat,
                    cx - halfSize * 0.40F, cy - halfSize * 0.14F,
                    cx - halfSize * 0.22F, cy + halfSize * 0.06F,
                    -0.0010F, 175, 252, 255, alpha);
            addFlatPlaneQuad(vc, mat,
                    cx + halfSize * 0.22F, cy - halfSize * 0.14F,
                    cx + halfSize * 0.40F, cy + halfSize * 0.06F,
                    -0.0010F, 175, 252, 255, alpha);
        } else {
            // Human player silhouette: head on top (-Y), shoulders on bottom (+Y)
            addFlatPlaneQuad(vc, mat,
                    cx - halfSize * 0.48F, cy - halfSize * 0.82F,
                    cx + halfSize * 0.48F, cy - halfSize * 0.04F,
                    -0.0005F, 236, 204, 174, alpha);
            // Hair cap
            addFlatPlaneQuad(vc, mat,
                    cx - halfSize * 0.50F, cy - halfSize * 0.84F,
                    cx + halfSize * 0.50F, cy - halfSize * 0.54F,
                    -0.0007F, 92, 62, 42, alpha);
            // Shoulders in seat color
            addFlatPlaneQuad(vc, mat,
                    cx - halfSize * 0.82F, cy + halfSize * 0.04F,
                    cx + halfSize * 0.82F, cy + halfSize * 0.82F,
                    -0.0005F, seatR, seatG, seatB, alpha);
        }
    }

    private static void addFlatPlaneQuad(VertexConsumer vc,
                                         Matrix4f mat,
                                         float x0,
                                         float y0,
                                         float x1,
                                         float y1,
                                         float z,
                                         int r,
                                         int g,
                                         int b,
                                         int a) {
        vc.addVertex(mat, x0, y0, z).setColor(r, g, b, a).setUv(0, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
        vc.addVertex(mat, x0, y1, z).setColor(r, g, b, a).setUv(0, 1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
        vc.addVertex(mat, x1, y1, z).setColor(r, g, b, a).setUv(1, 1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
        vc.addVertex(mat, x1, y0, z).setColor(r, g, b, a).setUv(1, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
    }

    static void addBillboardQuad(VertexConsumer vc,
                                 Matrix4f mat,
                                 float x0,
                                 float y0,
                                 float x1,
                                 float y1,
                                 float z,
                                 int r,
                                 int g,
                                 int b,
                                 int a) {
        vc.addVertex(mat, x0, y1, z).setColor(r, g, b, a).setUv(0, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(mat, x0, y0, z).setColor(r, g, b, a).setUv(0, 1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(mat, x1, y0, z).setColor(r, g, b, a).setUv(1, 1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(mat, x1, y1, z).setColor(r, g, b, a).setUv(1, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
    }
}
