package com.durakmod.core.client;

import com.durakmod.core.game.TableWorldState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * Client-side 3D tabletop BlockEntityRenderer delegate for a specific table game.
 */
public interface TableGameWorldRenderer<W extends TableWorldState> {
    void render(W state, float partialTick, PoseStack poseStack,
                MultiBufferSource bufferSource, int packedLight, int packedOverlay);
}
