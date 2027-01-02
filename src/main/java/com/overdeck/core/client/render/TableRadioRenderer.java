package com.overdeck.core.client.render;

import com.overdeck.OverdeckMod;
import com.overdeck.core.table.block.TableBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.util.TableSeatLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Optional;

/**
 * 3D tabletop retro walnut & brass radio with carry handle, telescoping antenna,
 * glowing status LED, and crisp white wireframe AABB hover outline.
 */
public final class TableRadioRenderer {
    public static final float RADIO_X = TableSeatLayout.RADIO_CANONICAL_X;
    public static final float RADIO_Z = TableSeatLayout.RADIO_CANONICAL_Z;
    public static final float RADIO_YAW_DEG = TableSeatLayout.RADIO_CANONICAL_YAW_DEG;

    private static final float BODY_HALF_W = 0.18F;   // width 0.36F
    private static final float BODY_BASE_Y = 0.015F;  // lifted on 4 tiny dark feet
    private static final float BODY_TOP_Y = 0.235F;   // height 0.22F
    private static final float BODY_HALF_D = 0.09F;   // depth 0.18F

    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final ResourceLocation RADIO_FRONT =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/block/radio_front.png");
    private static final ResourceLocation RADIO_BACK =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/block/radio_back.png");
    private static final ResourceLocation RADIO_SIDE =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/block/radio_side.png");
    private static final ResourceLocation RADIO_TOP =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/block/radio_top.png");

    private TableRadioRenderer() {
    }

    private static float getTableFacingAngleDegrees(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.isLoaded(tablePos)) {
            return TableSeatLayout.tableFacingAngleDegrees(
                    TableChairSlots.toTableFacing(TableBlock.getFacing(mc.level.getBlockState(tablePos))));
        }
        return 0.0F;
    }

    public static Vec3 getRadioCenterWorldPos(BlockPos tablePos) {
        float angle = getTableFacingAngleDegrees(tablePos);
        return TableClientTransform.localToWorld(tablePos, new Vec3(RADIO_X, 0.13, RADIO_Z), angle);
    }

    public static Optional<Vec3> clipRay(BlockPos tablePos, Vec3 worldStart, Vec3 worldEnd) {
        float angle = getTableFacingAngleDegrees(tablePos);
        Vec3 localStart = TableClientTransform.worldToLocal(tablePos, worldStart, angle);
        Vec3 localEnd = TableClientTransform.worldToLocal(tablePos, worldEnd, angle);

        Vec3 radioStart = TableClientTransform.rotateY(
                localStart.subtract(RADIO_X, 0.0, RADIO_Z), -RADIO_YAW_DEG);
        Vec3 radioEnd = TableClientTransform.rotateY(
                localEnd.subtract(RADIO_X, 0.0, RADIO_Z), -RADIO_YAW_DEG);

        AABB bodyBox = new AABB(
                -BODY_HALF_W - 0.01, 0.0, -BODY_HALF_D - 0.01,
                BODY_HALF_W + 0.01, BODY_TOP_Y + 0.05, BODY_HALF_D + 0.01);
        Optional<Vec3> radioHit = bodyBox.clip(radioStart, radioEnd);
        if (radioHit.isEmpty()) {
            return Optional.empty();
        }
        Vec3 localHit = TableClientTransform.rotateY(radioHit.get(), RADIO_YAW_DEG)
                .add(RADIO_X, 0.0, RADIO_Z);
        return Optional.of(TableClientTransform.localToWorld(tablePos, localHit, angle));
    }

    public static void render(PoseStack poseStack, MultiBufferSource bufferSource,
                              int packedLight, boolean playing, boolean hovered) {
        poseStack.pushPose();
        poseStack.translate(RADIO_X, 0.0F, RADIO_Z);
        poseStack.mulPose(Axis.YP.rotationDegrees(RADIO_YAW_DEG));

        // 0. Dedicated walnut & brass coaster mat grounding the radio in the peripheral zone
        TablePropsRenderer.renderRadioCoaster(poseStack, bufferSource, packedLight);

        // 1. Textured retro radio body (separate render passes per texture so we never hold two VertexConsumers)
        Matrix4f m = poseStack.last().pose();

        // Front face (+Z, facing toward table center)
        VertexConsumer frontVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(RADIO_FRONT));
        addQuad(frontVc, m,
                -BODY_HALF_W, BODY_TOP_Y, BODY_HALF_D, 0.0F, 0.0F,
                -BODY_HALF_W, BODY_BASE_Y, BODY_HALF_D, 0.0F, 1.0F,
                BODY_HALF_W, BODY_BASE_Y, BODY_HALF_D, 1.0F, 1.0F,
                BODY_HALF_W, BODY_TOP_Y, BODY_HALF_D, 1.0F, 0.0F,
                255, 255, 255, 255, packedLight, 0.0F, 0.0F, 1.0F);

        // Back face (-Z)
        VertexConsumer backVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(RADIO_BACK));
        addQuad(backVc, m,
                BODY_HALF_W, BODY_TOP_Y, -BODY_HALF_D, 0.0F, 0.0F,
                BODY_HALF_W, BODY_BASE_Y, -BODY_HALF_D, 0.0F, 1.0F,
                -BODY_HALF_W, BODY_BASE_Y, -BODY_HALF_D, 1.0F, 1.0F,
                -BODY_HALF_W, BODY_TOP_Y, -BODY_HALF_D, 1.0F, 0.0F,
                255, 255, 255, 255, packedLight, 0.0F, 0.0F, -1.0F);

        // Left (-X) & Right (+X) faces
        VertexConsumer sideVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(RADIO_SIDE));
        addQuad(sideVc, m,
                -BODY_HALF_W, BODY_TOP_Y, -BODY_HALF_D, 0.0F, 0.0F,
                -BODY_HALF_W, BODY_BASE_Y, -BODY_HALF_D, 0.0F, 1.0F,
                -BODY_HALF_W, BODY_BASE_Y, BODY_HALF_D, 1.0F, 1.0F,
                -BODY_HALF_W, BODY_TOP_Y, BODY_HALF_D, 1.0F, 0.0F,
                255, 255, 255, 255, packedLight, -1.0F, 0.0F, 0.0F);
        addQuad(sideVc, m,
                BODY_HALF_W, BODY_TOP_Y, BODY_HALF_D, 0.0F, 0.0F,
                BODY_HALF_W, BODY_BASE_Y, BODY_HALF_D, 0.0F, 1.0F,
                BODY_HALF_W, BODY_BASE_Y, -BODY_HALF_D, 1.0F, 1.0F,
                BODY_HALF_W, BODY_TOP_Y, -BODY_HALF_D, 1.0F, 0.0F,
                255, 255, 255, 255, packedLight, 1.0F, 0.0F, 0.0F);

        // Top (+Y) & Bottom (-Y) faces
        VertexConsumer topVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(RADIO_TOP));
        addQuad(topVc, m,
                -BODY_HALF_W, BODY_TOP_Y, -BODY_HALF_D, 0.0F, 0.0F,
                -BODY_HALF_W, BODY_TOP_Y, BODY_HALF_D, 0.0F, 1.0F,
                BODY_HALF_W, BODY_TOP_Y, BODY_HALF_D, 1.0F, 1.0F,
                BODY_HALF_W, BODY_TOP_Y, -BODY_HALF_D, 1.0F, 0.0F,
                255, 255, 255, 255, packedLight, 0.0F, 1.0F, 0.0F);
        addQuad(topVc, m,
                -BODY_HALF_W, BODY_BASE_Y, BODY_HALF_D, 0.0F, 0.0F,
                -BODY_HALF_W, BODY_BASE_Y, -BODY_HALF_D, 0.0F, 1.0F,
                BODY_HALF_W, BODY_BASE_Y, -BODY_HALF_D, 1.0F, 1.0F,
                BODY_HALF_W, BODY_BASE_Y, BODY_HALF_D, 1.0F, 0.0F,
                220, 220, 220, 255, packedLight, 0.0F, -1.0F, 0.0F);

        // 2. Solid geometric accents (feet, metallic carry handle, status LED) using WHITE_TEX
        VertexConsumer solidVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));

        // Four tiny dark rubber/wood feet
        float footW = 0.036F;
        float footX = BODY_HALF_W - 0.032F;
        float footZ = BODY_HALF_D - 0.026F;
        drawBox(solidVc, m, -footX - footW * 0.5F, 0.0F, -footZ - footW * 0.5F,
                -footX + footW * 0.5F, BODY_BASE_Y, -footZ + footW * 0.5F, 34, 24, 18, 255, packedLight);
        drawBox(solidVc, m, footX - footW * 0.5F, 0.0F, -footZ - footW * 0.5F,
                footX + footW * 0.5F, BODY_BASE_Y, -footZ + footW * 0.5F, 34, 24, 18, 255, packedLight);
        drawBox(solidVc, m, -footX - footW * 0.5F, 0.0F, footZ - footW * 0.5F,
                -footX + footW * 0.5F, BODY_BASE_Y, footZ + footW * 0.5F, 34, 24, 18, 255, packedLight);
        drawBox(solidVc, m, footX - footW * 0.5F, 0.0F, footZ - footW * 0.5F,
                footX + footW * 0.5F, BODY_BASE_Y, footZ + footW * 0.5F, 34, 24, 18, 255, packedLight);

        // Metallic brass top carry handle (2 posts + horizontal bar)
        drawBox(solidVc, m, -0.114F, BODY_TOP_Y, -0.010F, -0.096F, BODY_TOP_Y + 0.034F, 0.010F,
                194, 158, 86, 255, packedLight);
        drawBox(solidVc, m, 0.096F, BODY_TOP_Y, -0.010F, 0.114F, BODY_TOP_Y + 0.034F, 0.010F,
                194, 158, 86, 255, packedLight);
        drawBox(solidVc, m, -0.118F, BODY_TOP_Y + 0.028F, -0.012F, 0.118F, BODY_TOP_Y + 0.044F, 0.012F,
                218, 184, 108, 255, packedLight);

        // Glowing status LED on front face (green when playing, warm amber when paused)
        int ledR = playing ? 76 : 235;
        int ledG = playing ? 238 : 178;
        int ledB = playing ? 128 : 72;
        drawBox(solidVc, m, 0.016F, 0.122F, BODY_HALF_D - 0.001F, 0.036F, 0.142F, BODY_HALF_D + 0.005F,
                ledR, ledG, ledB, 255, LightTexture.FULL_BRIGHT);

        // 3. Telescoping silver antenna angled slightly up-back
        poseStack.pushPose();
        poseStack.translate(-0.125F, BODY_TOP_Y, -0.058F);
        poseStack.mulPose(Axis.XP.rotationDegrees(-22.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(10.0F));
        Matrix4f am = poseStack.last().pose();
        VertexConsumer antVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEX));
        // Base mount collar
        drawBox(antVc, am, -0.011F, 0.0F, -0.011F, 0.011F, 0.018F, 0.011F, 128, 134, 144, 255, packedLight);
        // Lower telescoping tube
        drawBox(antVc, am, -0.006F, 0.018F, -0.006F, 0.006F, 0.115F, 0.006F, 186, 194, 206, 255, packedLight);
        // Upper thin rod
        drawBox(antVc, am, -0.0035F, 0.115F, -0.0035F, 0.0035F, 0.215F, 0.0035F, 224, 232, 242, 255, packedLight);
        // Silver tip bead
        drawBox(antVc, am, -0.007F, 0.212F, -0.007F, 0.007F, 0.226F, 0.007F, 242, 246, 252, 255, packedLight);
        if (hovered) {
            VertexConsumer lineVc = bufferSource.getBuffer(RenderType.lines());
            LevelRenderer.renderLineBox(
                    poseStack, lineVc,
                    -0.011F, 0.0F, -0.011F,
                    0.011F, 0.228F, 0.011F,
                    1.0F, 1.0F, 1.0F, 0.95F);
        }
        poseStack.popPose();

        // 4. Crisp white wireframe outline strictly along the rotated radio body & handle contours
        if (hovered) {
            VertexConsumer lineVc = bufferSource.getBuffer(RenderType.lines());
            float pad = 0.003F;
            LevelRenderer.renderLineBox(
                    poseStack, lineVc,
                    -BODY_HALF_W - pad, BODY_BASE_Y - pad, -BODY_HALF_D - pad,
                    BODY_HALF_W + pad, BODY_TOP_Y + pad, BODY_HALF_D + pad,
                    1.0F, 1.0F, 1.0F, 1.0F);
            LevelRenderer.renderLineBox(
                    poseStack, lineVc,
                    -0.118F - pad, BODY_TOP_Y + 0.028F - pad, -0.012F - pad,
                    0.118F + pad, BODY_TOP_Y + 0.044F + pad, 0.012F + pad,
                    1.0F, 1.0F, 1.0F, 0.95F);
        }

        poseStack.popPose();
    }

    private static void addQuad(VertexConsumer vc, Matrix4f m,
                                float x1, float y1, float z1, float u1, float v1,
                                float x2, float y2, float z2, float u2, float v2,
                                float x3, float y3, float z3, float u3, float v3,
                                float x4, float y4, float z4, float u4, float v4,
                                int r, int g, int b, int a, int light,
                                float nx, float ny, float nz) {
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
        vc.addVertex(m, x4, y4, z4).setColor(r, g, b, a).setUv(u4, v4)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
    }

    private static void drawBox(VertexConsumer vc, Matrix4f m,
                                float x1, float y1, float z1, float x2, float y2, float z2,
                                int r, int g, int b, int a, int light) {
        // North (-Z)
        addQuad(vc, m,
                x2, y1, z1, 0, 0, x2, y2, z1, 0, 1, x1, y2, z1, 1, 1, x1, y1, z1, 1, 0,
                r, g, b, a, light, 0, 0, -1);
        // South (+Z)
        addQuad(vc, m,
                x1, y1, z2, 0, 0, x1, y2, z2, 0, 1, x2, y2, z2, 1, 1, x2, y1, z2, 1, 0,
                r, g, b, a, light, 0, 0, 1);
        // West (-X)
        addQuad(vc, m,
                x1, y1, z1, 0, 0, x1, y2, z1, 0, 1, x1, y2, z2, 1, 1, x1, y1, z2, 1, 0,
                r, g, b, a, light, -1, 0, 0);
        // East (+X)
        addQuad(vc, m,
                x2, y1, z2, 0, 0, x2, y2, z2, 0, 1, x2, y2, z1, 1, 1, x2, y1, z1, 1, 0,
                r, g, b, a, light, 1, 0, 0);
        // Up (+Y)
        addQuad(vc, m,
                x1, y2, z2, 0, 0, x1, y2, z1, 0, 1, x2, y2, z1, 1, 1, x2, y2, z2, 1, 0,
                r, g, b, a, light, 0, 1, 0);
        // Down (-Y)
        addQuad(vc, m,
                x1, y1, z1, 0, 0, x1, y1, z2, 0, 1, x2, y1, z2, 1, 1, x2, y1, z1, 1, 0,
                r, g, b, a, light, 0, -1, 0);
    }
}
