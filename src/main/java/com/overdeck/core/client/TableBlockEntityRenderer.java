package com.overdeck.core.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.camera.TableRadioInteraction;
import com.overdeck.core.client.render.CardRenderTypes;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.DeckStyle;
import com.overdeck.core.client.render.DeckStyleRegistry;
import com.overdeck.core.client.render.SnowGlobeRenderer;
import com.overdeck.core.client.render.TableChipsRenderer;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableRadioRenderer;
import com.overdeck.core.game.TableWorldState;
import com.overdeck.core.table.block.TableBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.util.FestiveSeason;
import com.overdeck.core.util.TableSeatLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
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
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * Universal 3D BlockEntityRenderer for the 5x3 oval game table.
 * Renders world-anchored seasonal decor &amp; radio in dedicated outer wings, and delegates
 * tabletop game contents to the active {@link TableGameWorldRenderer}.
 */
public class TableBlockEntityRenderer implements BlockEntityRenderer<TableBlockEntity> {
    public static final float CARD_W = 0.23F;
    public static final float CARD_H = 0.33F;
    public static final float TABLE_TOP_Y = 0.9415F;
    private static final int TABLE_VIEW_DISTANCE = 40;
    private static final double DETAIL_LOD_DIST_SQ = 22.0D * 22.0D;

    public TableBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(TableBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        BlockPos pos = be.getBlockPos();
        TableRadioInteraction.recordVisibleTable(pos);

        Vec3 camPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double dx = camPos.x - (pos.getX() + 0.5D);
        double dy = camPos.y - (pos.getY() + TABLE_TOP_Y);
        double dz = camPos.z - (pos.getZ() + 0.5D);
        boolean highDetail = (dx * dx + dy * dy + dz * dz) <= DETAIL_LOD_DIST_SQ;

        poseStack.pushPose();
        poseStack.translate(0.5D, TABLE_TOP_Y, 0.5D);

        if (highDetail && be.getLevel() != null && (be.getClientRenderState() == null || !be.getClientRenderState().isMatchActive())) {
            TableParticipantRenderer.renderGhostChairHints(
                    be.getLevel(), pos, poseStack, bufferSource, packedLight, packedOverlay);
        }

        boolean newYearSeason = highDetail && FestiveSeason.isNewYearSeason();
        TableGameWorldRenderer<TableWorldState> renderer = ClientGameRegistry.getWorldRenderer(be.getGameId());

        float tableFacingAngle = TableSeatLayout.tableFacingAngleDegrees(
                TableChairSlots.toTableFacing(TableBlock.getFacing(be.getBlockState())));
        float clientAngle = TableClientTransform.getClientAngleDegrees(pos);
        float viewerAngle = TableClientTransform.getViewerAngleDegrees(pos);

        // World-fixed tabletop accessories (garland, seasonal snow globe, retro radio) stay anchored
        // to the table's canonical free wing corners and never rotate over seated players.
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(tableFacingAngle));

        if (newYearSeason) {
            renderFestiveGarland(poseStack, bufferSource);
            SnowGlobeRenderer.render(poseStack, bufferSource, packedLight);
        }

        TableRadioRenderer.render(
                poseStack,
                bufferSource,
                packedLight,
                TableMusicManager.isPlayingForTable(pos),
                TableRadioInteraction.isRadioHovered(pos));

        poseStack.popPose();

        if (renderer != null) {
            renderer.render(pos, be.getClientRenderState(), clientAngle, viewerAngle,
                    partialTick, poseStack, bufferSource, packedLight, packedOverlay);
        }

        if (highDetail) {
            TableChipsRenderer.render(be, clientAngle, poseStack, bufferSource, packedLight);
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
        renderCardStack(poseStack, bufferSource, light, x, baseY, z, CARD_W, CARD_H, layers, 0.005F, baseRotDeg, 0.0F, null);
    }

    /**
     * Renders a stacked pile of cards as a single extruded card-edge volume + one top card quad
     * (+ optional emissive quad), collapsing up to 18-card piles from 30-54 draw calls down to 3-4.
     */
    public static void renderCardStack(PoseStack poseStack, MultiBufferSource bufferSource, int light,
                                       float x, float baseY, float z,
                                       float w, float h, int layers, float stepY,
                                       float baseRotDeg, float topLift, @Nullable Card topFaceCard) {
        if (layers <= 0) {
            return;
        }
        int cardLight = boostCardLight(light);
        float stackHeight = Math.max(0.003F, (layers - 1) * stepY);

        // 1. Single contact shadow beneath the whole pile
        poseStack.pushPose();
        poseStack.translate(x + 0.008F, Math.max(0.0006F, baseY - 0.0006F), z + 0.010F);
        if (baseRotDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(baseRotDeg));
        }
        renderColoredQuad3D(poseStack, bufferSource, w * 1.04F, h * 1.04F, light, 5, 12, 8, 82);
        poseStack.popPose();

        // 2. Solid extruded stack edges (paper/deck rim) when layers > 1
        if (layers > 1) {
            DeckStyle style = DeckStyleRegistry.getActive();
            int edgeR = Math.max(40, (style.tintR() * 195) / 255);
            int edgeG = Math.max(40, (style.tintG() * 190) / 255);
            int edgeB = Math.max(40, (style.tintB() * 182) / 255);
            poseStack.pushPose();
            poseStack.translate(x, baseY, z);
            if (baseRotDeg != 0.0F) {
                poseStack.mulPose(Axis.YP.rotationDegrees(baseRotDeg));
            }
            Matrix4f m = poseStack.last().pose();
            VertexConsumer sideVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
            float hw = w * 0.495F;
            float hh = h * 0.495F;
            int sr = (edgeR * 215) / 255;
            int sg = (edgeG * 215) / 255;
            int sb = (edgeB * 215) / 255;
            // Front (+Z)
            sideVc.addVertex(m, -hw, 0.0F, hh).setColor(edgeR, edgeG, edgeB, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, 1);
            sideVc.addVertex(m, hw, 0.0F, hh).setColor(edgeR, edgeG, edgeB, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, 1);
            sideVc.addVertex(m, hw, stackHeight, hh).setColor(edgeR, edgeG, edgeB, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, 1);
            sideVc.addVertex(m, -hw, stackHeight, hh).setColor(edgeR, edgeG, edgeB, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, 1);
            // Back (-Z)
            sideVc.addVertex(m, hw, 0.0F, -hh).setColor(edgeR, edgeG, edgeB, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, -1);
            sideVc.addVertex(m, -hw, 0.0F, -hh).setColor(edgeR, edgeG, edgeB, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, -1);
            sideVc.addVertex(m, -hw, stackHeight, -hh).setColor(edgeR, edgeG, edgeB, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, -1);
            sideVc.addVertex(m, hw, stackHeight, -hh).setColor(edgeR, edgeG, edgeB, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(0, 0, -1);
            // Left (-X)
            sideVc.addVertex(m, -hw, 0.0F, -hh).setColor(sr, sg, sb, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(-1, 0, 0);
            sideVc.addVertex(m, -hw, 0.0F, hh).setColor(sr, sg, sb, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(-1, 0, 0);
            sideVc.addVertex(m, -hw, stackHeight, hh).setColor(sr, sg, sb, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(-1, 0, 0);
            sideVc.addVertex(m, -hw, stackHeight, -hh).setColor(sr, sg, sb, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(-1, 0, 0);
            // Right (+X)
            sideVc.addVertex(m, hw, 0.0F, hh).setColor(sr, sg, sb, 255).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(1, 0, 0);
            sideVc.addVertex(m, hw, 0.0F, -hh).setColor(sr, sg, sb, 255).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(1, 0, 0);
            sideVc.addVertex(m, hw, stackHeight, -hh).setColor(sr, sg, sb, 255).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(1, 0, 0);
            sideVc.addVertex(m, hw, stackHeight, hh).setColor(sr, sg, sb, 255).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(cardLight).setNormal(1, 0, 0);
            poseStack.popPose();
        }

        // 3. Top card surface (+ optional emissive)
        float topY = baseY + (layers > 1 ? stackHeight + 0.0005F : 0.0F) + topLift;
        poseStack.pushPose();
        poseStack.translate(x, topY, z);
        if (baseRotDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(baseRotDeg));
        }
        renderCardQuad3D(poseStack, bufferSource, topFaceCard, w, h, light, 255, 255, 255, 255);
        poseStack.popPose();
    }

    /**
     * Reusable zero-GC batch for rendering many flat tabletop cards in 3 GPU draw calls total
     * (all shadows -> all diffuse faces from atlas -> all emissives from atlas).
     */
    public static final class FlatCardBatch {
        private int count = 0;
        private int[] spriteIdx = new int[64];
        private float[] xs = new float[64];
        private float[] ys = new float[64];
        private float[] zs = new float[64];
        private float[] ws = new float[64];
        private float[] hs = new float[64];
        private float[] rots = new float[64];
        private int[] lights = new int[64];

        public void clear() {
            count = 0;
        }

        public void add(@Nullable Card card, float x, float y, float z, float w, float h, float rotYDeg, int packedLight) {
            if (count == spriteIdx.length) {
                int next = spriteIdx.length * 2;
                spriteIdx = java.util.Arrays.copyOf(spriteIdx, next);
                xs = java.util.Arrays.copyOf(xs, next);
                ys = java.util.Arrays.copyOf(ys, next);
                zs = java.util.Arrays.copyOf(zs, next);
                ws = java.util.Arrays.copyOf(ws, next);
                hs = java.util.Arrays.copyOf(hs, next);
                rots = java.util.Arrays.copyOf(rots, next);
                lights = java.util.Arrays.copyOf(lights, next);
            }
            spriteIdx[count] = DeckStyle.spriteIndex(card);
            xs[count] = x;
            ys[count] = y;
            zs[count] = z;
            ws[count] = w;
            hs[count] = h;
            rots[count] = rotYDeg;
            lights[count] = packedLight;
            count++;
        }

        public void flush(PoseStack poseStack, MultiBufferSource bufferSource) {
            if (count == 0) {
                return;
            }
            DeckStyle style = DeckStyleRegistry.getActive();
            int tr = style.tintR();
            int tg = style.tintG();
            int tb = style.tintB();

            // Pass 1: All contact shadows (1 RenderType)
            VertexConsumer shadowVc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
            for (int i = 0; i < count; i++) {
                int l = boostCardLight(lights[i]);
                poseStack.pushPose();
                poseStack.translate(xs[i] + 0.008F, Math.max(0.0006F, ys[i] - 0.0006F), zs[i] + 0.010F);
                if (rots[i] != 0.0F) {
                    poseStack.mulPose(Axis.YP.rotationDegrees(rots[i]));
                }
                emitFlatQuad(shadowVc, poseStack.last().pose(), ws[i] * 1.03F, hs[i] * 1.03F,
                        0.0F, 0.0F, 1.0F, 1.0F, 5, 12, 8, 72, l);
                poseStack.popPose();
            }

            // Pass 2: All card diffuse faces/backs from single deck atlas (1 RenderType)
            VertexConsumer cardVc = bufferSource.getBuffer(CardRenderTypes.cardCutout(style.atlasTexture()));
            for (int i = 0; i < count; i++) {
                int idx = spriteIdx[i];
                int l = boostCardLight(lights[i]);
                poseStack.pushPose();
                poseStack.translate(xs[i], ys[i], zs[i]);
                if (rots[i] != 0.0F) {
                    poseStack.mulPose(Axis.YP.rotationDegrees(rots[i]));
                }
                emitFlatQuad(cardVc, poseStack.last().pose(), ws[i], hs[i],
                        DeckStyle.atlasU0(idx), DeckStyle.atlasV0(idx),
                        DeckStyle.atlasU1(idx), DeckStyle.atlasV1(idx),
                        tr, tg, tb, 255, l);
                poseStack.popPose();
            }

            // Pass 3: All emissive masks from single emissive atlas (1 RenderType, optional)
            ResourceLocation emissiveTex = style.atlasEmissiveTexture();
            if (emissiveTex != null) {
                VertexConsumer emVc = bufferSource.getBuffer(CardRenderTypes.cardEmissive(emissiveTex));
                for (int i = 0; i < count; i++) {
                    int idx = spriteIdx[i];
                    poseStack.pushPose();
                    poseStack.translate(xs[i], ys[i] + 0.0012F, zs[i]);
                    if (rots[i] != 0.0F) {
                        poseStack.mulPose(Axis.YP.rotationDegrees(rots[i]));
                    }
                    emitFlatQuad(emVc, poseStack.last().pose(), ws[i], hs[i],
                            DeckStyle.atlasU0(idx), DeckStyle.atlasV0(idx),
                            DeckStyle.atlasU1(idx), DeckStyle.atlasV1(idx),
                            255, 255, 255, 255, LightTexture.FULL_BRIGHT);
                    poseStack.popPose();
                }
            }
            count = 0;
        }
    }

    public static void renderFlatCard(PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      @Nullable Card card,
                                      float x, float y, float z,
                                      float w, float h,
                                      float rotYDeg,
                                      int packedLight) {
        DeckStyle style = DeckStyleRegistry.getActive();
        int spriteIdx = DeckStyle.spriteIndex(card);
        // Soft tabletop contact shadow directly beneath the card so dark decks stand out cleanly
        poseStack.pushPose();
        poseStack.translate(x + 0.008F, Math.max(0.0006F, y - 0.0006F), z + 0.010F);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }
        renderColoredQuad3D(poseStack, bufferSource, w * 1.03F, h * 1.03F, packedLight, 5, 12, 8, 72);
        poseStack.popPose();

        poseStack.pushPose();
        poseStack.translate(x, y, z);
        if (rotYDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        }
        renderCardSurface3D(poseStack, bufferSource, style.atlasTexture(), spriteIdx, w, h, packedLight,
                style.tintR(), style.tintG(), style.tintB(), 255);
        ResourceLocation emissiveTexture = style.atlasEmissiveTexture();
        if (emissiveTexture != null) {
            poseStack.translate(0.0F, 0.0012F, 0.0F);
            renderEmissiveQuad3D(poseStack, bufferSource, emissiveTexture, spriteIdx, w, h, 255);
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
                                        @Nullable Card card,
                                        float w, float h,
                                        int packedLight,
                                        int r, int g, int b, int a) {
        DeckStyle style = DeckStyleRegistry.getActive();
        int spriteIdx = DeckStyle.spriteIndex(card);
        int tr = (r * style.tintR()) / 255;
        int tg = (g * style.tintG()) / 255;
        int tb = (b * style.tintB()) / 255;
        renderCardSurface3D(poseStack, bufferSource, style.atlasTexture(), spriteIdx, w, h, packedLight, tr, tg, tb, a);
        ResourceLocation emissiveTexture = style.atlasEmissiveTexture();
        if (emissiveTexture != null) {
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0012F, 0.0F);
            renderEmissiveQuad3D(poseStack, bufferSource, emissiveTexture, spriteIdx, w, h, a);
            poseStack.popPose();
        }
    }

    public static void emitFlatQuad(VertexConsumer vc,
                                    Matrix4f mat,
                                    float w, float h,
                                    float u0, float v0, float u1, float v1,
                                    int r, int g, int b, int a,
                                    int light) {
        float hw = w * 0.5F;
        float hh = h * 0.5F;
        vc.addVertex(mat, -hw, 0.0F, -hh).setColor(r, g, b, a).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -hw, 0.0F, hh).setColor(r, g, b, a).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, hh).setColor(r, g, b, a).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, hw, 0.0F, -hh).setColor(r, g, b, a).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
    }

    private static void renderCardSurface3D(PoseStack poseStack,
                                            MultiBufferSource bufferSource,
                                            ResourceLocation atlasTexture,
                                            int spriteIndex,
                                            float w, float h,
                                            int packedLight,
                                            int r, int g, int b, int a) {
        int cardLight = boostCardLight(packedLight);
        VertexConsumer vc = bufferSource.getBuffer(CardRenderTypes.cardCutout(atlasTexture));
        emitFlatQuad(vc, poseStack.last().pose(), w, h,
                DeckStyle.atlasU0(spriteIndex), DeckStyle.atlasV0(spriteIndex),
                DeckStyle.atlasU1(spriteIndex), DeckStyle.atlasV1(spriteIndex),
                r, g, b, a, cardLight);
    }

    private static void renderEmissiveQuad3D(PoseStack poseStack,
                                             MultiBufferSource bufferSource,
                                             ResourceLocation emissiveTexture,
                                             int spriteIndex,
                                             float w, float h, int a) {
        VertexConsumer vc = bufferSource.getBuffer(CardRenderTypes.cardEmissive(emissiveTexture));
        emitFlatQuad(vc, poseStack.last().pose(), w, h,
                DeckStyle.atlasU0(spriteIndex), DeckStyle.atlasV0(spriteIndex),
                DeckStyle.atlasU1(spriteIndex), DeckStyle.atlasV1(spriteIndex),
                255, 255, 255, a, LightTexture.FULL_BRIGHT);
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

    private static final int GARLAND_BULB_COUNT = 24;
    private static final float GARLAND_BASE_Y = 0.0585F; // Flush atop the raised 3D wooden rail (y=16)
    private static final float GARLAND_GLOW_HALF_SIZE = 0.095F;
    private static final int[][] GARLAND_COLORS = {
            {255, 76, 76},
            {255, 224, 96},
            {78, 232, 128},
            {102, 217, 255}
    };
    private static final float[] GARLAND_BULB_X = new float[GARLAND_BULB_COUNT];
    private static final float[] GARLAND_BULB_Z = new float[GARLAND_BULB_COUNT];
    static {
        // Evenly spaced along the 5x3 rounded-stadium outer wooden rail perimeter
        double straightX = TableSeatLayout.STRAIGHT_LONG_HALF * 2.0; // 3.50
        double straightZ = TableSeatLayout.STRAIGHT_SHORT_HALF * 2.0; // 1.50
        double cornerR = 0.728; // matches outer rail rim at +/-2.478, +/-1.478
        double arcLen = Math.PI * 0.5 * cornerR;
        double hx = TableSeatLayout.STRAIGHT_LONG_HALF;  // 1.75
        double hz = TableSeatLayout.STRAIGHT_SHORT_HALF; // 0.75
        double perim = 2.0 * straightX + 2.0 * straightZ + 4.0 * arcLen;

        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            double s = (perim * i) / GARLAND_BULB_COUNT;
            double x;
            double z;
            if (s < straightX) {
                // North straight rail (-X -> +X)
                x = -hx + s;
                z = -(hz + cornerR);
            } else if ((s -= straightX) < arcLen) {
                // NE corner arc (-PI/2 -> 0)
                double a = -Math.PI * 0.5 + (s / cornerR);
                x = hx + Math.cos(a) * cornerR;
                z = -hz + Math.sin(a) * cornerR;
            } else if ((s -= arcLen) < straightZ) {
                // East end-cap straight rail (-Z -> +Z)
                x = hx + cornerR;
                z = -hz + s;
            } else if ((s -= straightZ) < arcLen) {
                // SE corner arc (0 -> +PI/2)
                double a = s / cornerR;
                x = hx + Math.cos(a) * cornerR;
                z = hz + Math.sin(a) * cornerR;
            } else if ((s -= arcLen) < straightX) {
                // South straight rail (+X -> -X)
                x = hx - s;
                z = hz + cornerR;
            } else if ((s -= straightX) < arcLen) {
                // SW corner arc (+PI/2 -> PI)
                double a = Math.PI * 0.5 + (s / cornerR);
                x = -hx + Math.cos(a) * cornerR;
                z = hz + Math.sin(a) * cornerR;
            } else if ((s -= arcLen) < straightZ) {
                // West end-cap straight rail (+Z -> -Z)
                x = -(hx + cornerR);
                z = hz - s;
            } else {
                // NW corner arc (PI -> 3*PI/2)
                s -= straightZ;
                double a = Math.PI + (s / cornerR);
                x = -hx + Math.cos(a) * cornerR;
                z = -hz + Math.sin(a) * cornerR;
            }
            GARLAND_BULB_X[i] = (float) x;
            GARLAND_BULB_Z[i] = (float) z;
        }
    }

    private final double[] garlandTwinkles = new double[GARLAND_BULB_COUNT];

    private void renderFestiveGarland(PoseStack poseStack, MultiBufferSource bufferSource) {
        double timeSec = System.currentTimeMillis() / 1000.0;
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            garlandTwinkles[i] = 0.55 + 0.45 * Math.sin(timeSec * 3.8 + i * 1.15);
        }
        renderGarlandWire(poseStack, bufferSource);
        renderGarlandBulbs(poseStack, bufferSource);
        renderGarlandShells(poseStack, bufferSource);
        renderGarlandHalos(poseStack, bufferSource);
    }

    private void renderGarlandWire(PoseStack poseStack, MultiBufferSource bufferSource) {
        VertexConsumer wireVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            int next = (i + 1) % GARLAND_BULB_COUNT;
            float x1 = GARLAND_BULB_X[i];
            float z1 = GARLAND_BULB_Z[i];
            float x2 = GARLAND_BULB_X[next];
            float z2 = GARLAND_BULB_Z[next];
            float dx = x2 - x1;
            float dz = z2 - z1;
            float segLen = (float) Math.hypot(dx, dz);
            if (segLen < 1e-4F) {
                continue;
            }
            float midX = (x1 + x2) * 0.5F;
            float midZ = (z1 + z2) * 0.5F;
            float yawRad = (float) Math.atan2(dx, dz);

            poseStack.pushPose();
            poseStack.translate(midX, GARLAND_BASE_Y, midZ);
            poseStack.mulPose(Axis.YP.rotation(yawRad));
            drawBox(wireVc, poseStack.last().pose(),
                    -0.005F, 0.0005F, -segLen * 0.5F,
                    0.005F, 0.0055F, segLen * 0.5F,
                    30, 56, 36, 255, LightTexture.pack(10, 10));
            poseStack.popPose();
        }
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
            poseStack.translate(GARLAND_BULB_X[i], GARLAND_BASE_Y, GARLAND_BULB_Z[i]);
            Matrix4f mat = poseStack.last().pose();
            drawBox(solidVc, mat, -0.014F, 0.0F, -0.014F, 0.014F, 0.015F, 0.014F,
                    58, 52, 46, 255, LightTexture.FULL_BRIGHT);
            drawBox(solidVc, mat, -0.018F, 0.015F, -0.018F, 0.018F, 0.026F, 0.018F,
                    r, g, b, 255, LightTexture.FULL_BRIGHT);
            drawBox(solidVc, mat, -0.026F, 0.026F, -0.026F, 0.026F, 0.058F, 0.026F,
                    r, g, b, 255, LightTexture.FULL_BRIGHT);
            drawBox(solidVc, mat, -0.016F, 0.058F, -0.016F, 0.016F, 0.072F, 0.016F,
                    r, g, b, 255, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
    }

    private void renderGarlandShells(PoseStack poseStack, MultiBufferSource bufferSource) {
        VertexConsumer shellVc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            int[] base = GARLAND_COLORS[i % GARLAND_COLORS.length];
            int shellA = (int) Math.min(255, Math.round(62.0 * garlandTwinkles[i]));
            poseStack.pushPose();
            poseStack.translate(GARLAND_BULB_X[i], GARLAND_BASE_Y, GARLAND_BULB_Z[i]);
            drawBox(shellVc, poseStack.last().pose(), -0.042F, 0.018F, -0.042F, 0.042F, 0.082F, 0.042F,
                    base[0], base[1], base[2], shellA, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
    }

    private void renderGarlandHalos(PoseStack poseStack, MultiBufferSource bufferSource) {
        VertexConsumer glowVc = bufferSource.getBuffer(RenderType.entityTranslucent(GARLAND_GLOW_TEX));
        for (int i = 0; i < GARLAND_BULB_COUNT; i++) {
            int[] base = GARLAND_COLORS[i % GARLAND_COLORS.length];
            int glowA = (int) Math.min(255, 102 * garlandTwinkles[i]);
            poseStack.pushPose();
            poseStack.translate(GARLAND_BULB_X[i], GARLAND_BASE_Y + 0.004F, GARLAND_BULB_Z[i]);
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
        return false;
    }

    @Override
    public int getViewDistance() {
        return TABLE_VIEW_DISTANCE;
    }

    @Override
    public AABB getRenderBoundingBox(TableBlockEntity blockEntity) {
        return new AABB(blockEntity.getBlockPos()).inflate(5.0D, 3.0D, 5.0D);
    }
}
