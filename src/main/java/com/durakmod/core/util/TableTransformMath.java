package com.durakmod.core.util;

/**
 * Pure-Java 90-degree tabletop orientation and coordinate rotation math.
 * Shared by client-side {@code TableClientTransform} and JUnit 5 tests without Minecraft dependencies.
 */
public final class TableTransformMath {
    private static final double DIAGONAL_TIE_EPS = 0.05;
    private static final float ANGLE_EPS = 1e-4F;

    public enum CardinalFacing {
        NORTH,
        WEST,
        SOUTH,
        EAST
    }

    public record Vec3d(double x, double y, double z) {
    }

    private TableTransformMath() {
    }

    /**
     * Snaps a seat offset {@code (dx, dz)} relative to the table center to the nearest
     * 90-degree tabletop orientation ({@code 0° / 90° / 180° / 270°}).
     * Base orientation ({@code 0°}) has the player's side at {@code +Z} (South), facing North.
     */
    public static float snapAngleDegrees(double dx, double dz, CardinalFacing chairFacing) {
        if (Math.abs(Math.abs(dx) - Math.abs(dz)) < DIAGONAL_TIE_EPS && chairFacing != null) {
            return switch (chairFacing) {
                case NORTH -> 0.0F;
                case WEST -> 90.0F;
                case SOUTH -> 180.0F;
                case EAST -> 270.0F;
            };
        }
        if (Math.abs(dz) >= Math.abs(dx)) {
            return dz >= 0.0 ? 0.0F : 180.0F;
        }
        return dx >= 0.0 ? 90.0F : 270.0F;
    }

    /**
     * Rotates vector {@code (x, y, z)} around the {@code +Y} axis by {@code angleDeg} degrees,
     * matching {@code Axis.YP.rotationDegrees(angleDeg)} in right-handed space:
     * {@code x' = x*cos + z*sin}, {@code y' = y}, {@code z' = -x*sin + z*cos}.
     */
    public static Vec3d rotateY(double x, double y, double z, float angleDeg) {
        float norm = angleDeg % 360.0F;
        if (norm < 0.0F) {
            norm += 360.0F;
        }
        if (Math.abs(norm) < ANGLE_EPS || Math.abs(norm - 360.0F) < ANGLE_EPS) {
            return new Vec3d(x, y, z);
        }
        if (Math.abs(norm - 90.0F) < ANGLE_EPS) {
            return new Vec3d(z, y, -x);
        }
        if (Math.abs(norm - 180.0F) < ANGLE_EPS) {
            return new Vec3d(-x, y, -z);
        }
        if (Math.abs(norm - 270.0F) < ANGLE_EPS) {
            return new Vec3d(-z, y, x);
        }
        double rad = Math.toRadians(angleDeg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Vec3d(x * cos + z * sin, y, -x * sin + z * cos);
    }

    /**
     * Wraps an angle in degrees into {@code [-180, 180)}, matching {@code Mth.wrapDegrees(float)}.
     */
    public static float wrapDegrees(float value) {
        float f = value % 360.0F;
        if (f >= 180.0F) {
            f -= 360.0F;
        }
        if (f < -180.0F) {
            f += 360.0F;
        }
        return f;
    }

    /**
     * Computes the Minecraft camera yaw corresponding to the top-down view for {@code clientAngleDeg}:
     * {@code 0° -> -180°} (North), {@code 90° -> 90°} (West), {@code 180° -> 0°} (South), {@code 270° -> -90°} (East).
     */
    public static float topDownCameraYaw(float clientAngleDeg) {
        return wrapDegrees(180.0F - clientAngleDeg);
    }
}
