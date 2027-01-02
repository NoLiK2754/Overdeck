package com.overdeck.core.client;

import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.game.TableWorldState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Client-side 3D tabletop BlockEntityRenderer delegate for a specific table game.
 */
public interface TableGameWorldRenderer<W extends TableWorldState> {
    /**
     * Optional tabletop corner placement for seasonal decorative props (e.g. snow globe)
     * in client-rotated local coordinates.
     */
    record SnowGlobePlacement(float x, float z, float scale) {
    }

    @Nullable
    default SnowGlobePlacement getSnowGlobePlacement(@Nullable W state) {
        return null;
    }

    default void onGameEvent(BlockPos tablePos, TableGameEvent event) {
    }

    void render(BlockPos tablePos, W state, float clientAngle, float viewerAngle, float partialTick,
                PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay);
}
