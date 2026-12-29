package com.overdeck.core.client.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Captures the active world camera view-projection matrix during rendering and converts
 * GUI mouse coordinates into 3D world rays for tabletop card picking.
 */
public final class TableCameraRaycaster {
    public record Ray(Vec3 origin, Vec3 dir) {
    }

    private static Vec3 lastCameraPos = Vec3.ZERO;
    private static final Matrix4f lastInvViewProj = new Matrix4f();
    private static boolean valid = false;

    private TableCameraRaycaster() {
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        Matrix4f viewProj = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        if (Math.abs(viewProj.determinant()) <= 1e-8f) {
            valid = false;
            return;
        }
        viewProj.invert(lastInvViewProj);
        lastCameraPos = event.getCamera().getPosition();
        valid = true;
    }

    @Nullable
    public static Ray screenToWorldRay(double mouseX, double mouseY) {
        if (!valid) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        int guiW = mc.getWindow().getGuiScaledWidth();
        int guiH = mc.getWindow().getGuiScaledHeight();
        if (guiW <= 0 || guiH <= 0) {
            return null;
        }

        float ndcX = (float) ((mouseX / (double) guiW) * 2.0 - 1.0);
        float ndcY = (float) (1.0 - (mouseY / (double) guiH) * 2.0);

        Vector4f nearClip = new Vector4f(ndcX, ndcY, -1.0F, 1.0F).mul(lastInvViewProj);
        Vector4f farClip = new Vector4f(ndcX, ndcY, 1.0F, 1.0F).mul(lastInvViewProj);
        if (Math.abs(nearClip.w) < 1e-6f || Math.abs(farClip.w) < 1e-6f) {
            return null;
        }
        nearClip.div(nearClip.w);
        farClip.div(farClip.w);

        Vec3 origin = new Vec3(
                lastCameraPos.x + nearClip.x,
                lastCameraPos.y + nearClip.y,
                lastCameraPos.z + nearClip.z);
        Vec3 diff = new Vec3(
                farClip.x - nearClip.x,
                farClip.y - nearClip.y,
                farClip.z - nearClip.z);
        if (diff.lengthSqr() < 1e-10) {
            return null;
        }
        return new Ray(origin, diff.normalize());
    }

    /**
     * Intersects a world-space ray with a finite oriented rectangle.
     *
     * @return positive ray distance {@code t} on hit, or {@code -1.0} if missed.
     */
    public static double intersectOrientedQuad(Ray ray,
                                               Vec3 center,
                                               Vec3 axisU,
                                               Vec3 axisV,
                                               Vec3 normal,
                                               double halfW,
                                               double halfH) {
        double denom = ray.dir.dot(normal);
        if (Math.abs(denom) < 1e-6) {
            return -1.0;
        }
        double t = center.subtract(ray.origin).dot(normal) / denom;
        if (t <= 0.0) {
            return -1.0;
        }
        Vec3 hitOffset = ray.origin.add(ray.dir.scale(t)).subtract(center);
        double u = hitOffset.dot(axisU);
        double v = hitOffset.dot(axisV);
        if (Math.abs(u) <= halfW && Math.abs(v) <= halfH) {
            return t;
        }
        return -1.0;
    }

    public static void reset() {
        valid = false;
        lastCameraPos = Vec3.ZERO;
        lastInvViewProj.identity();
    }
}
