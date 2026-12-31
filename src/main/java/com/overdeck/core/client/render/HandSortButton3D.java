package com.overdeck.core.client.render;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Shared 3D icon toggle button attached to the local player's hand fan for switching manual card sort mode.
 */
public final class HandSortButton3D {
    private static final float BUTTON_SIZE = 0.16F;
    private static final ResourceLocation REFRESH_ICON_TEX =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/sort_refresh.png");

    public record ButtonPose(float x, float y, float z, float yawDeg, float tiltXDeg, float w, float h) {
    }

    private HandSortButton3D() {
    }

    public static ButtonPose computePose(int handCount,
                                         float cardH,
                                         float baseX,
                                         float baseY,
                                         float baseZ,
                                         float baseYawDeg,
                                         float tiltXDeg,
                                         float baseScale,
                                         float hideOffsetY) {
        boolean twoRows = handCount > HandFanLayout.TWO_ROW_THRESHOLD;
        int rowCount = twoRows ? (handCount - (handCount + 1) / 2) : handCount;
        float span;
        if (!twoRows) {
            span = (rowCount <= 8
                    ? Math.min(1.56F, 0.24F * Math.max(1, rowCount - 1))
                    : Math.min(2.16F, 0.205F * Math.max(1, rowCount - 1))) * baseScale;
        } else {
            span = Math.min(2.36F, 0.215F * Math.max(1, rowCount - 1)) * baseScale;
        }

        float size = BUTTON_SIZE * Math.max(0.85F, Math.min(1.15F, baseScale));

        float hx = span * 0.5F + 0.18F * baseScale + size * 0.5F;
        double tiltRad = Math.toRadians(tiltXDeg);
        float cosT = (float) Math.cos(tiltRad);
        float sinT = (float) Math.sin(tiltRad);

        float upOffset = -cardH * baseScale * 0.18F;
        float normalOffset = 0.045F;

        float hy = upOffset * sinT + normalOffset * cosT;
        float hz = 0.04F - upOffset * cosT + normalOffset * sinT;

        double rad = Math.toRadians(baseYawDeg);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float rx = hx * cos + hz * sin;
        float rz = -hx * sin + hz * cos;

        return new ButtonPose(baseX + rx, baseY + hy + hideOffsetY, baseZ + rz, baseYawDeg, tiltXDeg, size, size);
    }

    public static boolean hitTest(TableCameraRaycaster.Ray localRay, ButtonPose pose) {
        if (localRay == null || pose == null) {
            return false;
        }
        Matrix4f mat = new Matrix4f()
                .translate(pose.x(), pose.y(), pose.z())
                .rotateY((float) Math.toRadians(pose.yawDeg()))
                .rotateX((float) Math.toRadians(pose.tiltXDeg()));
        Vector3f c = mat.transformPosition(new Vector3f(0.0F, 0.0F, 0.0F));
        Vector3f u = mat.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).normalize();
        Vector3f v = mat.transformDirection(new Vector3f(0.0F, 0.0F, 1.0F)).normalize();
        Vector3f n = mat.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
        double t = TableCameraRaycaster.intersectOrientedQuad(
                localRay,
                new Vec3(c.x, c.y, c.z),
                new Vec3(u.x, u.y, u.z),
                new Vec3(v.x, v.y, v.z),
                new Vec3(n.x, n.y, n.z),
                pose.w() * 0.60,
                pose.h() * 0.60);
        return t > 0.0;
    }

    public static void render(PoseStack poseStack,
                              MultiBufferSource bufferSource,
                              ButtonPose pose,
                              boolean sortModeActive,
                              boolean hovered,
                              int packedLight) {
        if (pose == null) {
            return;
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        poseStack.pushPose();
        poseStack.translate(pose.x(), pose.y(), pose.z());
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.yawDeg()));
        poseStack.mulPose(Axis.XP.rotationDegrees(pose.tiltXDeg()));

        int medallionLight = TableBlockEntityRenderer.boostCardLight(packedLight);
        float outerSize = pose.w() * 1.14F;
        float brassSize = pose.w() * 1.04F;
        float innerSize = pose.w() * 0.92F;

        // Salon dark-walnut backing, antique-brass frame, and emerald-charcoal face
        poseStack.pushPose();
        poseStack.translate(0.0F, -0.0024F, 0.0F);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(poseStack, bufferSource,
                outerSize, outerSize, medallionLight, 46, 28, 16);
        poseStack.translate(0.0F, 0.0006F, 0.0F);
        int br = sortModeActive ? 118 : (hovered ? 216 : 178);
        int bg = sortModeActive ? 228 : (hovered ? 182 : 142);
        int bb = sortModeActive ? 142 : (hovered ? 92 : 66);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(poseStack, bufferSource,
                brassSize, brassSize, (sortModeActive || hovered) ? LightTexture.FULL_BRIGHT : medallionLight,
                br, bg, bb);
        poseStack.translate(0.0F, 0.0006F, 0.0F);
        int fr = sortModeActive ? 16 : (hovered ? 18 : 12);
        int fg = sortModeActive ? 54 : (hovered ? 44 : 30);
        int fb = sortModeActive ? 32 : (hovered ? 28 : 20);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(poseStack, bufferSource,
                innerSize, innerSize, medallionLight, fr, fg, fb);
        poseStack.popPose();

        int ir = sortModeActive ? 144 : (hovered ? 255 : 238);
        int ig = sortModeActive ? 255 : (hovered ? 236 : 216);
        int ib = sortModeActive ? 172 : (hovered ? 168 : 156);
        int ia = sortModeActive ? 245 : (hovered ? 240 : 215);

        float iconHalfW = pose.w() * 0.36F;
        float iconHalfH = pose.h() * 0.36F;
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(REFRESH_ICON_TEX));
        vc.addVertex(mat, -iconHalfW, 0.0F, -iconHalfH).setColor(ir, ig, ib, ia).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, -iconHalfW, 0.0F, iconHalfH).setColor(ir, ig, ib, ia).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, iconHalfW, 0.0F, iconHalfH).setColor(ir, ig, ib, ia).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, iconHalfW, 0.0F, -iconHalfH).setColor(ir, ig, ib, ia).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);

        poseStack.popPose();
    }
}
