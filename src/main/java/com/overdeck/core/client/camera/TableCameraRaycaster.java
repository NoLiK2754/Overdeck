package com.overdeck.core.client.camera;

import com.overdeck.core.client.TableScreen;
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
    private static final Matrix4f scratchViewProj = new Matrix4f();
    private static final Matrix4f lastInvViewProj = new Matrix4f();
    private static boolean valid = false;

    private TableCameraRaycaster() {
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        if (!(Minecraft.getInstance().screen instanceof TableScreen)) {
            valid = false;
            return;
        }
        scratchViewProj.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        if (Math.abs(scratchViewProj.determinant()) <= 1e-8f) {
            valid = false;
            return;
        }
        scratchViewProj.invert(lastInvViewProj);
        lastCameraPos = event.getCamera().getPosition();
        valid = true;
    }

    @Nullable
    public static Ray screenToWorldRay(double mouseX, double mouseY) {
        if (!valid) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        int guiW;
        int guiH;
        if (mc.screen instanceof TableScreen ts && ts.getVirtualWidth() > 0 && ts.getVirtualHeight() > 0) {
            guiW = ts.getVirtualWidth();
            guiH = ts.getVirtualHeight();
        } else {
            guiW = mc.getWindow().getGuiScaledWidth();
            guiH = mc.getWindow().getGuiScaledHeight();
        }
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

    /**
     * Intersects a local-space ray with an oriented card quad placed at {@code (x, y, z)}
     * and rotated by {@code rotateY(yawDeg)} then {@code rotateX(tiltXDeg)} (matching pose stack order).
     * Avoids allocating {@link Matrix4f} or {@link Vec3} objects in hot hover/render paths.
     *
     * @return positive ray distance {@code t} on hit, or {@code -1.0} if missed.
     */
    public static double intersectCardQuad(Ray ray,
                                           float x,
                                           float y,
                                           float z,
                                           float yawDeg,
                                           float tiltXDeg,
                                           double halfW,
                                           double halfH) {
        double yawRad = Math.toRadians(yawDeg);
        double tiltRad = Math.toRadians(tiltXDeg);
        double cosY = Math.cos(yawRad);
        double sinY = Math.sin(yawRad);
        double cosT = Math.cos(tiltRad);
        double sinT = Math.sin(tiltRad);

        // Normal = Ry(yaw) * Rx(tilt) * (0, 1, 0)
        double nx = sinT * sinY;
        double ny = cosT;
        double nz = sinT * cosY;

        double denom = ray.dir.x * nx + ray.dir.y * ny + ray.dir.z * nz;
        if (Math.abs(denom) < 1e-6) {
            return -1.0;
        }
        double t = ((x - ray.origin.x) * nx + (y - ray.origin.y) * ny + (z - ray.origin.z) * nz) / denom;
        if (t <= 0.0) {
            return -1.0;
        }

        double hx = ray.origin.x + ray.dir.x * t - x;
        double hy = ray.origin.y + ray.dir.y * t - y;
        double hz = ray.origin.z + ray.dir.z * t - z;

        // AxisU = Ry(yaw) * (1, 0, 0) = (cosY, 0, -sinY)
        double u = hx * cosY - hz * sinY;
        if (Math.abs(u) > halfW) {
            return -1.0;
        }

        // AxisV = Ry(yaw) * Rx(tilt) * (0, 0, 1) = (cosT * sinY, -sinT, cosT * cosY)
        double v = hx * (cosT * sinY) - hy * sinT + hz * (cosT * cosY);
        if (Math.abs(v) > halfH) {
            return -1.0;
        }
        return t;
    }

    public static void reset() {
        valid = false;
        lastCameraPos = Vec3.ZERO;
        lastInvViewProj.identity();
    }
}
