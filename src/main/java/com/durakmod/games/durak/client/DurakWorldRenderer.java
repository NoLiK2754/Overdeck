package com.durakmod.games.durak.client;

import com.durakmod.core.client.TableBlockEntityRenderer;
import com.durakmod.core.client.TableGameWorldRenderer;
import com.durakmod.core.client.render.CardRenderer;
import com.durakmod.games.durak.engine.DurakClientSnapshot;
import com.durakmod.games.durak.engine.DurakGamePhase;
import com.durakmod.games.durak.engine.DurakWorldRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;

import java.util.List;

/**
 * 3D in-world tabletop renderer for Durak hosted inside {@link TableBlockEntityRenderer}.
 */
public final class DurakWorldRenderer implements TableGameWorldRenderer<DurakWorldRenderState> {

    @Override
    public void render(DurakWorldRenderState state, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (state.phase() == DurakGamePhase.LOBBY) {
            TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, 8, 12.0F);
            return;
        }

        float deckX = -0.82F;
        float deckZ = 0.0F;
        if (state.deckCount() > 0 && state.bottomTrumpCard() != null) {
            TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource,
                    CardRenderer.getCardTexture(state.bottomTrumpCard()),
                    deckX + 0.14F, 0.002F, deckZ,
                    TableBlockEntityRenderer.CARD_W, TableBlockEntityRenderer.CARD_H, 90.0F, packedLight);
            if (state.deckCount() > 1) {
                int layers = Math.min(10, Math.max(1, (state.deckCount() - 1) / 3 + 1));
                TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight,
                        deckX, 0.006F, deckZ, layers, 0.0F);
            }
        } else if (state.trumpSuit() != null) {
            TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource,
                    CardRenderer.getSuitTexture(state.trumpSuit()),
                    deckX + 0.05F, 0.003F, deckZ, 0.24F, 0.24F, 0.0F, packedLight);
        }

        if (state.discardCount() > 0) {
            int discLayers = Math.min(9, Math.max(1, state.discardCount() / 3 + 1));
            TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight,
                    0.82F, 0.002F, 0.0F, discLayers, -18.0F);
        }

        List<DurakClientSnapshot.TableSlotView> slots = state.tableSlots();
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

                DurakClientSnapshot.TableSlotView slot = slots.get(i);
                TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource,
                        CardRenderer.getCardTexture(slot.attackCard()),
                        sx, 0.004F + i * 0.0005F, sz,
                        TableBlockEntityRenderer.CARD_W, TableBlockEntityRenderer.CARD_H, organicTilt, packedLight);

                if (slot.defenseCard() != null) {
                    TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource,
                            CardRenderer.getCardTexture(slot.defenseCard()),
                            sx + 0.055F, 0.011F + i * 0.0005F, sz + 0.055F,
                            TableBlockEntityRenderer.CARD_W, TableBlockEntityRenderer.CARD_H,
                            organicTilt + 14.0F, packedLight);
                }
            }
        }

        for (DurakWorldRenderState.SeatVisual seat : state.seats()) {
            int visible = Math.min(8, seat.cardCount());
            if (visible <= 0) {
                continue;
            }
            float ang = seat.angleRad();
            float rimRadius = 1.06F;
            float px = (float) Math.cos(ang) * rimRadius;
            float pz = (float) Math.sin(ang) * rimRadius;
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
                TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource, CardRenderer.CARD_BACK,
                        cx, c * 0.0018F, cz, miniW, miniH, fanYaw, packedLight);
            }
            poseStack.popPose();
        }
    }
}
