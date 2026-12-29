package com.overdeck.core.client;

import com.overdeck.core.game.TableWorldState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;

/**
 * Client-side 3D tabletop BlockEntityRenderer delegate for a specific table game.
 */
public interface TableGameWorldRenderer<W extends TableWorldState> {
    void render(BlockPos tablePos, W state, float partialTick, PoseStack poseStack,
                MultiBufferSource bufferSource, int packedLight, int packedOverlay);
}
