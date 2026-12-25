package com.durakmod.client;

import com.durakmod.block.entity.DurakTableBlockEntity;
import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.GamePhase;
import com.durakmod.game.TableWorldRenderState;
import com.durakmod.util.FestiveSeason;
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

import java.util.List;

/**
 * 3D in-world BlockEntityRenderer for the 3x3 round Durak table.
 * Renders the live public game directly on the tabletop felt:
 *  - Deck stack with 90°-rotated open bottom trump underneath (or trump suit icon when empty)
 *  - Discard pile ("Бито")
 *  - Face-up attack + offset defense card pairs in the center
 *  - Face-down card fans along the round rim in front of each player's seat
 */
public class DurakTableRenderer implements BlockEntityRenderer<DurakTableBlockEntity> {

    private static final float CARD_W = 0.23F;
    private static final float CARD_H = 0.33F;
    private static final float TABLE_TOP_Y = 1.004F;

    public DurakTableRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(DurakTableBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        TableWorldRenderState state = be.getClientRenderState();

        poseStack.pushPose();
        poseStack.translate(0.5D, TABLE_TOP_Y, 0.5D);

        if (FestiveSeason.isNewYearSeason()) {
            renderFestiveGarland(poseStack, bufferSource);
        }

        if (state.phase() == GamePhase.LOBBY) {
            // Inviting stacked deck resting neatly in the center of the round felt while waiting in lobby
            renderCardStack(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, 8, 12.0F);
            poseStack.popPose();
            return;
        }

        // 1. Deck stack + rotated 90° open bottom trump on the West side of the felt
        float deckX = -0.82F;
        float deckZ = 0.0F;
        if (state.deckCount() > 0 && state.bottomTrumpCard() != null) {
            renderFlatQuad(poseStack, bufferSource, CardRenderer.getCardTexture(state.bottomTrumpCard()),
                    deckX + 0.14F, 0.002F, deckZ, CARD_W, CARD_H, 90.0F, packedLight);
            if (state.deckCount() > 1) {
                int layers = Math.min(10, Math.max(1, (state.deckCount() - 1) / 3 + 1));
                renderCardStack(poseStack, bufferSource, packedLight, deckX, 0.006F, deckZ, layers, 0.0F);
            }
        } else if (state.trumpSuit() != null) {
            renderFlatQuad(poseStack, bufferSource, CardRenderer.getSuitTexture(state.trumpSuit()),
                    deckX + 0.05F, 0.003F, deckZ, 0.24F, 0.24F, 0.0F, packedLight);
        }

        // 2. Discard pile ("Бито") on the East side of the felt
        if (state.discardCount() > 0) {
            int discLayers = Math.min(9, Math.max(1, state.discardCount() / 3 + 1));
            renderCardStack(poseStack, bufferSource, packedLight, 0.82F, 0.002F, 0.0F, discLayers, -18.0F);
        }

        // 3. Center playfield: face-up attack + slightly elevated, offset & tilted defense pairs
        List<ClientGameSnapshot.TableSlotView> slots = state.tableSlots();
        int count = slots.size();
        if (count > 0) {
            int cols = count <= 3 ? count : (count == 4 ? 2 : 3);
            int rows = (count + cols - 1) / cols;
            float spacingX = 0.34F;
            float spacingZ = 0.42F;

            for (int i = 0; i < count; i++) {
                int row = i / cols;
                int col = i % cols;
                int rowCount = (row == rows - 1) ? (count - row * cols) : cols;

                float sx = (col - (rowCount - 1) * 0.5F) * spacingX;
                float sz = (row - (rows - 1) * 0.5F) * spacingZ;
                float organicTilt = ((i % 2 == 0) ? -4.5F : 4.5F);

                ClientGameSnapshot.TableSlotView slot = slots.get(i);
                renderFlatQuad(poseStack, bufferSource, CardRenderer.getCardTexture(slot.attackCard()),
                        sx, 0.004F + i * 0.0005F, sz, CARD_W, CARD_H, organicTilt, packedLight);

                if (slot.defenseCard() != null) {
                    renderFlatQuad(poseStack, bufferSource, CardRenderer.getCardTexture(slot.defenseCard()),
                            sx + 0.055F, 0.011F + i * 0.0005F, sz + 0.055F, CARD_W, CARD_H, organicTilt + 14.0F, packedLight);
                }
            }
        }

        // 4. Each seated player's face-down card fan along the round rim in front of their seat
        for (TableWorldRenderState.SeatVisual seat : state.seats()) {
            int visible = Math.min(8, seat.cardCount());
            if (visible <= 0) {
                continue;
            }
            float ang = seat.angleRad();
            float rimRadius = 1.06F;
            float px = (float) Math.cos(ang) * rimRadius;
            float pz = (float) Math.sin(ang) * rimRadius;
            // Tangent direction along the rim
            float facingDeg = (float) Math.toDegrees(-ang) + 90.0F;

            poseStack.pushPose();
            poseStack.translate(px, 0.005F, pz);
            poseStack.mulPose(Axis.YP.rotationDegrees(facingDeg));

            float miniW = 0.16F;
            float miniH = 0.23F;
            float spread = Math.min(0.085F, 0.44F / Math.max(1, visible));
            for (int c = 0; c < visible; c++) {
                float norm = visible == 1 ? 0.0F : ((float) c / (visible - 1)) - 0.5F;
                float cx = norm * spread * (visible - 1);
                float cz = norm * norm * 0.04F;
                float fanYaw = -norm * 24.0F;
                renderFlatQuad(poseStack, bufferSource, CardRenderer.CARD_BACK,
                        cx, c * 0.0018F, cz, miniW, miniH, fanYaw, packedLight);
            }
            poseStack.popPose();
        }

        poseStack.popPose();
    }

    private void renderFestiveGarland(PoseStack poseStack, MultiBufferSource bufferSource) {
        int[][] colors = {
                {255, 76, 76},   // Red
                {255, 224, 96},  // Gold
                {78, 232, 128},  // Emerald
                {102, 217, 255}  // Ice blue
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

    private void renderCardStack(PoseStack poseStack, MultiBufferSource bufferSource, int light,
                                 float x, float baseY, float z, int layers, float baseRotDeg) {
        for (int i = 0; i < layers; i++) {
            float jitterRot = baseRotDeg + ((i % 3) - 1) * 2.2F;
            float jx = x + ((i % 2 == 0) ? -0.004F : 0.004F);
            float jz = z + ((i % 3 == 0) ? 0.003F : -0.003F);
            renderFlatQuad(poseStack, bufferSource, CardRenderer.CARD_BACK,
                    jx, baseY + i * 0.004F, jz, CARD_W, CARD_H, jitterRot, light);
        }
    }

    private void renderFlatQuad(PoseStack poseStack, MultiBufferSource bufferSource, ResourceLocation texture,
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

        // Top-facing quad (normal +Y)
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

    @Override
    public boolean shouldRenderOffScreen(DurakTableBlockEntity blockEntity) {
        return true;
    }

    @Override
    public AABB getRenderBoundingBox(DurakTableBlockEntity blockEntity) {
        return new AABB(blockEntity.getBlockPos()).inflate(2.0D, 1.0D, 2.0D);
    }
}
