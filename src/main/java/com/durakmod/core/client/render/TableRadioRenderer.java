package com.durakmod.core.client.render;

import com.durakmod.DurakMod;
import com.durakmod.core.client.TableBlockEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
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
    public static final float RADIO_X = 0.94F;
    public static final float RADIO_Z = -0.94F;
    public static final float RADIO_YAW_DEG = -32.0F;

    private static final float BODY_HALF_W = 0.18F;   // width 0.36F
    private static final float BODY_BASE_Y = 0.015F;  // lifted on 4 tiny dark feet
    private static final float BODY_TOP_Y = 0.235F;   // height 0.22F
    private static final float BODY_HALF_D = 0.09F;   // depth 0.18F

    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final ResourceLocation RADIO_FRONT =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/block/radio_front.png");
    private static final ResourceLocation RADIO_BACK =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/block/radio_back.png");
    private static final ResourceLocation RADIO_SIDE =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/block/radio_side.png");
    private static final ResourceLocation RADIO_TOP =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/block/radio_top.png");

    private TableRadioRenderer() {
    }

    public static Vec3 getRadioCenterWorldPos(BlockPos tablePos) {
        float yaw = TableBlockEntityRenderer.getPersonalSurfaceYawRad(tablePos);
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        double rx = RADIO_X * cos + RADIO_Z * sin;
        double rz = -RADIO_X * sin + RADIO_Z * cos;
        return new Vec3(
                tablePos.getX() + 0.5 + rx,
                tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y + 0.13,
                tablePos.getZ() + 0.5 + rz);
    }

    public static AABB getLocalAabb() {
        return new AABB(
                RADIO_X - 0.21, 0.0, RADIO_Z - 0.17,
                RADIO_X + 0.21, 0.29, RADIO_Z + 0.17);
    }

    public static Optional<Vec3> clipRay(BlockPos tablePos, Vec3 worldStart, Vec3 worldEnd) {
        float yaw = TableBlockEntityRenderer.getPersonalSurfaceYawRad(tablePos);
        double cx = tablePos.getX() + 0.5;
        double cy = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;
        double cz = tablePos.getZ() + 0.5;
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);

        double sx = worldStart.x - cx;
        double sy = worldStart.y - cy;
        double sz = worldStart.z - cz;
        Vec3 localStart = new Vec3(sx * cos - sz * sin, sy, sx * sin + sz * cos);

        double ex = worldEnd.x - cx;
        double ey = worldEnd.y - cy;
        double ez = worldEnd.z - cz;
        Vec3 localEnd = new Vec3(ex * cos - ez * sin, ey, ex * sin + ez * cos);

        Optional<Vec3> localHit = getLocalAabb().clip(localStart, localEnd);
        if (localHit.isEmpty()) {
            return Optional.empty();
        }
        Vec3 h = localHit.get();
        double wx = cx + (h.x * cos + h.z * sin);
        double wy = cy + h.y;
        double wz = cz + (-h.x * sin + h.z * cos);
        return Optional.of(new Vec3(wx, wy, wz));
    }

    public static AABB getWorldAabb(BlockPos tablePos) {
        return getLocalAabb().move(
                tablePos.getX() + 0.5,
                tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y,
                tablePos.getZ() + 0.5);
    }

    public static void render(PoseStack poseStack, MultiBufferSource bufferSource,
                              int packedLight, boolean playing, boolean hovered) {
        poseStack.pushPose();
        poseStack.translate(RADIO_X, 0.0F, RADIO_Z);
        poseStack.mulPose(Axis.YP.rotationDegrees(RADIO_YAW_DEG));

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
        poseStack.popPose();

        poseStack.popPose();

        // 4. Crisp white wireframe AABB outline when hovered
        if (hovered) {
            AABB box = getLocalAabb().inflate(0.008);
            LevelRenderer.renderLineBox(
                    poseStack,
                    bufferSource.getBuffer(RenderType.lines()),
                    box.minX, box.minY, box.minZ,
                    box.maxX, box.maxY, box.maxZ,
                    1.0F, 1.0F, 1.0F, 1.0F);
        }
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
