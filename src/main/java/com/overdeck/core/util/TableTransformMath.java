package com.overdeck.core.util;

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
     * Computes the exact tabletop Y-rotation angle in degrees ({@code [0, 360)}) for a seat at
     * {@code (dx, dz)} relative to the table center so the local near side ({@code +Z}) points
     * directly at the seat and the view ray ({@code -Z}) points directly toward the table center.
     * Matches {@link #snapAngleDegrees} on all 4 cardinal axes ({@code 0° / 90° / 180° / 270°}).
     */
    public static float exactSeatAngleDegrees(double dx, double dz) {
        if (dx * dx + dz * dz < 1e-8) {
            return 0.0F;
        }
        double deg = Math.toDegrees(Math.atan2(dx, dz));
        float norm = (float) (deg % 360.0);
        if (norm < 0.0F) {
            norm += 360.0F;
        }
        if (Math.abs(norm) < ANGLE_EPS || Math.abs(norm - 360.0F) < ANGLE_EPS) {
            return 0.0F;
        }
        return norm;
    }

    /**
     * Converts a table's canonical {@link CardinalFacing} into its default tabletop orientation angle
     * ({@code 0° / 90° / 180° / 270°}) for unseated/distant observers.
     */
    public static float facingToAngleDegrees(CardinalFacing tableFacing) {
        if (tableFacing == null) {
            return 0.0F;
        }
        return switch (tableFacing) {
            case NORTH -> 0.0F;
            case WEST -> 90.0F;
            case SOUTH -> 180.0F;
            case EAST -> 270.0F;
        };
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
     * Converts a compass azimuth (radians clockwise from North {@code -Z}, as produced by
     * {@code SeatRing.compassAzimuth(dx, dz)}) into a unit XZ direction vector in client-rotated
     * local tabletop space (rotated by {@code -clientAngleDeg}).
     * Applying {@code rotateY(local, +clientAngleDeg)} reproduces the exact world-space direction
     * from the table center toward the seat.
     */
    public static Vec3d seatAzimuthToLocalDir(double seatAngleRad, float clientAngleDeg) {
        double wx = Math.sin(seatAngleRad);
        double wz = -Math.cos(seatAngleRad);
        return rotateY(wx, 0.0, wz, -clientAngleDeg);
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

    /**
     * Computes the personal Y-axis rotation (in degrees) for a flat rim nameplate at {@code (rimDx, rimDz)}
     * relative to a viewer seated/looking from {@code viewerAngleDeg} ({@code 0° / 90° / 180° / 270°}).
     * Ensures near &amp; far rims are horizontal and left-to-right facing the viewer (never upside down),
     * while left &amp; right rims run naturally along the edge toward the table center.
     */
    public static float computeRimNameplateYawDegrees(double rimDx, double rimDz, float viewerAngleDeg) {
        int rimAngle;
        if (Math.abs(rimDz) >= Math.abs(rimDx)) {
            rimAngle = rimDz >= 0.0 ? 0 : 180;
        } else {
            rimAngle = rimDx >= 0.0 ? 90 : 270;
        }
        int viewerAngle = Math.floorMod(Math.round(viewerAngleDeg / 90.0F) * 90, 360);
        int rel = Math.floorMod(rimAngle - viewerAngle, 360);
        float relYaw = switch (rel) {
            case 270 -> 90.0F;   // Left rim relative to viewer
            case 90 -> -90.0F;   // Right rim relative to viewer
            default -> 0.0F;     // Near (0) & Far (180) rims: always horizontal facing viewer
        };
        return wrapDegrees(viewerAngle + relYaw);
    }

    /**
     * Returns the world-space "up" unit vector on the XZ plane for flat text transformed by
     * {@code Axis.YP.rotationDegrees(yawDeg)} followed by {@code Axis.XP.rotationDegrees(90)}.
     */
    public static Vec3d textUpDirection(float yawDeg) {
        double rad = Math.toRadians(yawDeg);
        return new Vec3d(-Math.sin(rad), 0.0, -Math.cos(rad));
    }

    /**
     * Returns the world-space "right" (reading) unit vector on the XZ plane for flat text transformed by
     * {@code Axis.YP.rotationDegrees(yawDeg)} followed by {@code Axis.XP.rotationDegrees(90)}.
     */
    public static Vec3d textRightDirection(float yawDeg) {
        double rad = Math.toRadians(yawDeg);
        return new Vec3d(Math.cos(rad), 0.0, -Math.sin(rad));
    }
}
