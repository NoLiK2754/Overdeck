package com.overdeck.core.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.camera.TableRadioInteraction;
import com.overdeck.core.client.render.CardRenderTypes;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.DeckStyle;
import com.overdeck.core.client.render.DeckStyleRegistry;
import com.overdeck.core.client.render.SnowGlobeRenderer;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableRadioRenderer;
import com.overdeck.core.game.TableWorldState;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.util.FestiveSeason;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * Universal 3D BlockEntityRenderer for the 3x3 round game table.
 * Renders seasonal rim garland and delegates tabletop contents to the active {@link TableGameWorldRenderer}.
 */
public class TableBlockEntityRenderer implements BlockEntityRenderer<TableBlockEntity> {
    public static final float CARD_W = 0.23F;
    public static final float CARD_H = 0.33F;
    public static final float TABLE_TOP_Y = 0.9415F;

    public TableBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static float getPersonalSurfaceYawRad(BlockPos tablePos) {
        return (float) Math.toRadians(TableClientTransform.getClientAngleDegrees(tablePos));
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

        TableGameWorldRenderer<TableWorldState> renderer = ClientGameRegistry.getWorldRenderer(be.getGameId());

        float clientAngle = TableClientTransform.getClientAngleDegrees(be.getBlockPos());
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));

        if (newYearSeason) {
            TableGameWorldRenderer.SnowGlobePlacement globe =
                    renderer != null ? renderer.getSnowGlobePlacement(be.getClientRenderState()) : null;
            if (globe != null) {
                SnowGlobeRenderer.render(poseStack, bufferSource, packedLight, globe.x(), globe.z(), globe.scale());
            } else {
                SnowGlobeRenderer.render(poseStack, bufferSource, packedLight);
            }
        }

        TableRadioRenderer.render(
                poseStack,
                bufferSource,
                packedLight,
                TableMusicManager.isPlayingForTable(be.getBlockPos()),
                TableRadioInteraction.isRadioHovered(be.getBlockPos()));

        poseStack.popPose();

        if (renderer != null) {
            renderer.render(be.getBlockPos(), be.getClientRenderState(), partialTick, poseStack, bufferSource, packedLight, packedOverlay);
        }

        poseStack.popPose();
    }

    public static int boostCardLight(int packedLight) {
        int block = Math.max(10, LightTexture.block(packedLight));
        int sky = Math.max(10, LightTexture.sky(packedLight));
        return LightTexture.pack(block, sky);
    }

    public static void renderCardStack(PoseStack poseStack, MultiBufferSource bufferSource, int light,
                                       float x, float baseY, float z, int layers, float baseRotDeg) {
        ResourceLocation backTex = CardRenderer.getCardBackTexture();
        ResourceLocation backEmissive = CardRenderer.getCardBackEmissiveTexture();
        for (int i = 0; i < layers; i++) {
            float jitterRot = baseRotDeg + ((i % 3) - 1) * 2.2F;
            float jx = x + ((i % 2 == 0) ? -0.004F : 0.004F);
            float jz = z + ((i % 3 == 0) ? 0.003F : -0.003F);
            renderFlatCard(poseStack, bufferSource, backTex, backEmissive,
                    jx, baseY + i * 0.005F, jz, CARD_W, CARD_H, jitterRot, light);
        }
    }

    public static void renderFlatCard(PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      ResourceLocation texture,
                                      @Nullable ResourceLocation emissiveTexture,
                                      float x, float y, float z,
                                      float w, float h,
                                      float rotYDeg,
                                      int packedLight) {
        DeckStyle style = DeckStyleRegistry.getActive();
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }
        renderCardSurface3D(poseStack, bufferSource, texture, w, h, packedLight,
                style.tintR(), style.tintG(), style.tintB(), 255);
        if (emissiveTexture != null) {
            poseStack.translate(0.0F, 0.0012F, 0.0F);
            renderEmissiveQuad3D(poseStack, bufferSource, emissiveTexture, w, h, 255);
        }
        poseStack.popPose();
    }

    public static void renderFlatQuad(PoseStack poseStack, MultiBufferSource bufferSource, ResourceLocation texture,
                                      float x, float y, float z, float w, float h, float rotYDeg, int packedLight) {
        renderTintedFlatQuad(poseStack, bufferSource, texture, x, y, z, w, h, rotYDeg, packedLight, 0xFFFFFF);
    }

    public static void renderTintedFlatQuad(PoseStack poseStack, MultiBufferSource bufferSource, ResourceLocation texture,
                                            float x, float y, float z, float w, float h, float rotYDeg,
                                            int packedLight, int rgb) {
        int cardLight = boostCardLight(packedLight);
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(r, g, b, 255).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(r, g, b, 255).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(r, g, b, 255).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(r, g, b, 255).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);

        poseStack.popPose();
    }

    /**
     * Renders a flat tabletop suit emblem styled to match the currently selected deck style.
     */
    public static void renderActiveSuitEmblem(PoseStack poseStack, MultiBufferSource bufferSource, Suit suit,
                                              float x, float y, float z, float size, float rotYDeg, int packedLight) {
        if (suit == null) {
            return;
        }
        renderTintedFlatQuad(poseStack, bufferSource,
                CardRenderer.getActiveSuitTexture(suit),
                x, y, z, size, size, rotYDeg, packedLight,
                CardRenderer.getActiveSuitIconColorRgb(suit));
    }

    public static void renderCardQuad3D(PoseStack poseStack,
                                        MultiBufferSource bufferSource,
                                        ResourceLocation texture,
                                        @Nullable ResourceLocation emissiveTexture,
                                        float w, float h,
                                        int packedLight,
                                        int r, int g, int b, int a) {
        DeckStyle style = DeckStyleRegistry.getActive();
        int tr = (r * style.tintR()) / 255;
        int tg = (g * style.tintG()) / 255;
        int tb = (b * style.tintB()) / 255;
        renderCardSurface3D(poseStack, bufferSource, texture, w, h, packedLight, tr, tg, tb, a);
        if (emissiveTexture != null) {
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0012F, 0.0F);
            renderEmissiveQuad3D(poseStack, bufferSource, emissiveTexture, w, h, a);
            poseStack.popPose();
        }
    }

    private static void renderCardSurface3D(PoseStack poseStack,
                                            MultiBufferSource bufferSource,
                                            ResourceLocation texture,
                                            float w, float h,
                                            int packedLight,
                                            int r, int g, int b, int a) {
        int cardLight = boostCardLight(packedLight);
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(CardRenderTypes.cardCutout(texture));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
    }

    private static void renderEmissiveQuad3D(PoseStack poseStack,
                                             MultiBufferSource bufferSource,
                                             ResourceLocation emissiveTexture,
                                             float w, float h, int a) {
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(CardRenderTypes.cardEmissive(emissiveTexture));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(255, 255, 255, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(255, 255, 255, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(255, 255, 255, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(255, 255, 255, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
    }

    /**
     * Renders Minecraft's animated enchantment glint directly over an already-rendered 3D card quad.
     * Uses {@code RENDERTYPE_ENTITY_GLINT_SHADER} with {@code LEQUAL_DEPTH_TEST} and a slight
     * surface offset so the glint renders cleanly in both vanilla and Iris/Oculus shaderpacks.
     */
    public static void renderEnchantmentGlint3D(PoseStack poseStack,
                                                MultiBufferSource bufferSource,
                                                float w, float h) {
        poseStack.pushPose();
        poseStack.translate(0.0F, 0.0014F, 0.0F);
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(CardRenderTypes.cardGlint(ItemRenderer.ENCHANTED_GLINT_ITEM));
        float hw = w * 0.485F;
        float hh = h * 0.485F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setUv(0.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setUv(0.0F, 1.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setUv(1.0F, 1.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setUv(1.0F, 0.0F);
        poseStack.popPose();
    }

    public static void renderQuad3D(PoseStack poseStack, MultiBufferSource bufferSource, ResourceLocation texture,
                                    float w, float h, int packedLight, int r, int g, int b, int a) {
        int cardLight = boostCardLight(packedLight);
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0.0F, 1.0F, 0.0F);
    }

    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png");
    private static final ResourceLocation GARLAND_GLOW_TEX =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/block/garland_glow.png");

    public static void renderOpaqueColoredQuad3D(PoseStack poseStack, MultiBufferSource bufferSource,
                                                 float w, float h, int packedLight, int r, int g, int b) {
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        float hw = w * 0.5F;
        float hh = h * 0.5F;

        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(r, g, b, 255).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(r, g, b, 255).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(r, g, b, 255).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(r, g, b, 255).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(0.0F, 1.0F, 0.0F);
    }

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

    private static final int GARLAND_BULB_COUNT = 16;
    private static final float GARLAND_GLOW_HALF_SIZE = 0.115F;
    private static final int[][] GARLAND_COLORS = {
            {255, 76, 76},
            {255, 224, 96},
            {78, 232, 128},
            {102, 217, 255}
    };
    private static final float[] GARLAND_BULB_X = new float[GARLAND_BULB_COUNT];
    private static final float[] GARLAND_BULB_Z = new float[GARLAND_BULB_COUNT];
    static {
        float rimHalf = 1.42F;
        float chamferLimit = 2.46F;
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            double ang = (2.0 * Math.PI * i) / GARLAND_BULB_COUNT;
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
            GARLAND_BULB_X[i] = x;
            GARLAND_BULB_Z[i] = z;
        }
    }

    private final double[] garlandTwinkles = new double[GARLAND_BULB_COUNT];

    private void renderFestiveGarland(PoseStack poseStack, MultiBufferSource bufferSource) {
        double timeSec = System.currentTimeMillis() / 1000.0;
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            garlandTwinkles[i] = 0.55 + 0.45 * Math.sin(timeSec * 3.8 + i * 1.15);
        }
        renderGarlandBulbs(poseStack, bufferSource);
        renderGarlandShells(poseStack, bufferSource);
        renderGarlandHalos(poseStack, bufferSource);
    }

    private void renderGarlandBulbs(PoseStack poseStack, MultiBufferSource bufferSource) {
        VertexConsumer solidVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            int[] base = GARLAND_COLORS[i % GARLAND_COLORS.length];
            double twinkle = garlandTwinkles[i];
            int r = (int) Math.min(255, base[0] * twinkle);
            int g = (int) Math.min(255, base[1] * twinkle);
            int b = (int) Math.min(255, base[2] * twinkle);

            poseStack.pushPose();
            poseStack.translate(GARLAND_BULB_X[i], 0.0F, GARLAND_BULB_Z[i]);
            Matrix4f mat = poseStack.last().pose();
            drawBox(solidVc, mat, -0.017F, 0.0F, -0.017F, 0.017F, 0.016F, 0.017F,
                    58, 52, 46, 255, LightTexture.FULL_BRIGHT);
            drawBox(solidVc, mat, -0.020F, 0.016F, -0.020F, 0.020F, 0.028F, 0.020F,
                    r, g, b, 255, LightTexture.FULL_BRIGHT);
            drawBox(solidVc, mat, -0.030F, 0.028F, -0.030F, 0.030F, 0.062F, 0.030F,
                    r, g, b, 255, LightTexture.FULL_BRIGHT);
            drawBox(solidVc, mat, -0.018F, 0.062F, -0.018F, 0.018F, 0.076F, 0.018F,
                    r, g, b, 255, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
    }

    private void renderGarlandShells(PoseStack poseStack, MultiBufferSource bufferSource) {
        VertexConsumer shellVc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            int[] base = GARLAND_COLORS[i % GARLAND_COLORS.length];
            int shellA = (int) Math.min(255, Math.round(70.0 * garlandTwinkles[i]));
            poseStack.pushPose();
            poseStack.translate(GARLAND_BULB_X[i], 0.0F, GARLAND_BULB_Z[i]);
            drawBox(shellVc, poseStack.last().pose(), -0.044F, 0.018F, -0.044F, 0.044F, 0.084F, 0.044F,
                    base[0], base[1], base[2], shellA, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
    }

    private void renderGarlandHalos(PoseStack poseStack, MultiBufferSource bufferSource) {
        VertexConsumer glowVc = bufferSource.getBuffer(RenderType.entityTranslucent(GARLAND_GLOW_TEX));
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            int[] base = GARLAND_COLORS[i % GARLAND_COLORS.length];
            int glowA = (int) Math.min(255, 118 * garlandTwinkles[i]);
            poseStack.pushPose();
            poseStack.translate(GARLAND_BULB_X[i], 0.004F, GARLAND_BULB_Z[i]);
            Matrix4f glowMat = poseStack.last().pose();
            glowVc.addVertex(glowMat, -GARLAND_GLOW_HALF_SIZE, 0.0F, -GARLAND_GLOW_HALF_SIZE).setColor(base[0], base[1], base[2], glowA).setUv(0.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            glowVc.addVertex(glowMat, -GARLAND_GLOW_HALF_SIZE, 0.0F, GARLAND_GLOW_HALF_SIZE).setColor(base[0], base[1], base[2], glowA).setUv(0.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            glowVc.addVertex(glowMat, GARLAND_GLOW_HALF_SIZE, 0.0F, GARLAND_GLOW_HALF_SIZE).setColor(base[0], base[1], base[2], glowA).setUv(1.0F, 1.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            glowVc.addVertex(glowMat, GARLAND_GLOW_HALF_SIZE, 0.0F, -GARLAND_GLOW_HALF_SIZE).setColor(base[0], base[1], base[2], glowA).setUv(1.0F, 0.0F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
            poseStack.popPose();
        }
    }

    private static void drawBox(VertexConsumer vc, Matrix4f m,
                                float x1, float y1, float z1, float x2, float y2, float z2,
                                int r, int g, int b, int a, int light) {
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

    @Override
    public boolean shouldRenderOffScreen(TableBlockEntity blockEntity) {
        return true;
    }

    @Override
    public AABB getRenderBoundingBox(TableBlockEntity blockEntity) {
        return new AABB(blockEntity.getBlockPos()).inflate(3.5D, 2.5D, 3.5D);
    }
}
