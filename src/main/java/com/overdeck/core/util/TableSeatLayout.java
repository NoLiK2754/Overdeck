package com.overdeck.core.util;

import com.overdeck.core.lobby.SeatRing;

/**
 * Pure-Java single source of truth for the 5x3 oval/stadium game table geometry:
 * unified per-seat visual anchors (rim nameplate, personal chip rail, floating opponent hand fan,
 * inward normal) and world-fixed peripheral prop zones (radio, seasonal snow globe, shared pot).
 * <p>
 * Canonical {@link SeatRing.TableFacing#NORTH} coordinates:
 * long axis X in {@code [-2.5, +2.5]} (5 blocks), short axis Z in {@code [-1.5, +1.5]} (3 blocks).
 * Rotating canonical coordinates by {@link #tableFacingAngleDegrees(SeatRing.TableFacing)} via
 * {@link TableTransformMath#rotateY(double, double, double, float)} matches
 * {@link SeatRing#localToWorld(int, int, SeatRing.TableFacing)} exactly.
 */
public final class TableSeatLayout {
    public static final float HALF_LEN_LONG = 2.50F;
    public static final float HALF_LEN_SHORT = 1.50F;
    public static final float RAIL_THICKNESS = 0.15625F; // 2.5 / 16 blocks
    public static final float INNER_HALF_LONG = 2.34F;
    public static final float INNER_HALF_SHORT = 1.34F;
    public static final float STRAIGHT_LONG_HALF = 1.75F;
    public static final float STRAIGHT_SHORT_HALF = 0.75F;

    /** Rim nameplate center distance from table center along the seat's normal axis. */
    public static final float NAMEPLATE_LONG_AXIS_DIST = 1.415F;
    public static final float NAMEPLATE_END_AXIS_DIST = 2.415F;
    public static final float MAX_NAMEPLATE_WIDTH_LONG = 0.92F;
    public static final float MAX_NAMEPLATE_WIDTH_END = 0.96F;

    /** Personal chip rail center distance from table center along the seat's normal axis. */
    public static final float CHIPS_LONG_AXIS_DIST = 1.14F;
    public static final float CHIPS_END_AXIS_DIST = 2.12F;

    /** Opponent floating card fan inset from physical chair center toward table center. */
    public static final float HAND_FAN_INSET_FROM_CHAIR = 0.32F;
    public static final float HAND_FAN_LONG_AXIS_DIST = 2.00F - HAND_FAN_INSET_FROM_CHAIR; // 1.68F
    public static final float HAND_FAN_END_AXIS_DIST = 3.00F - HAND_FAN_INSET_FROM_CHAIR;  // 2.68F

    /** World-fixed peripheral props in canonical NORTH local table coordinates (rotated only by TableFacing). */
    public static final float RADIO_CANONICAL_X = 1.90F;
    public static final float RADIO_CANONICAL_Z = -0.92F;
    public static final float RADIO_CANONICAL_YAW_DEG = -35.0F;

    public static final float SNOW_GLOBE_CANONICAL_X = -1.90F;
    public static final float SNOW_GLOBE_CANONICAL_Z = -0.92F;

    public static final float POT_CANONICAL_X = 0.00F;
    public static final float POT_CANONICAL_Z = -1.06F;

    public record PropPose(float x, float z, float yawDeg) {
    }

    public record SeatVisualAnchors(
            boolean endCap,
            float rimX,
            float rimZ,
            float chipsX,
            float chipsZ,
            float chipsYawRad,
            float handFanX,
            float handFanZ,
            float inwardDirX,
            float inwardDirZ,
            float maxNameplateWidth
    ) {
    }

    private TableSeatLayout() {
    }

    /**
     * Returns the Y-axis rotation angle in degrees matching {@link SeatRing#localToWorld(int, int, SeatRing.TableFacing)}
     * when passed to {@link TableTransformMath#rotateY(double, double, double, float)} or
     * {@code Axis.YP.rotationDegrees(angle)}.
     */
    public static float tableFacingAngleDegrees(SeatRing.TableFacing facing) {
        if (facing == null) {
            return 0.0F;
        }
        return switch (facing) {
            case NORTH -> 0.0F;
            case WEST -> 90.0F;
            case SOUTH -> 180.0F;
            case EAST -> 270.0F;
        };
    }

    /**
     * Transforms a canonical NORTH tabletop point {@code (lx, lz)} into world-relative tabletop coordinates
     * for a table with the given {@code facing}.
     */
    public static PropPose canonicalToWorld(float lx, float lz, float localYawDeg, SeatRing.TableFacing facing) {
        float facingDeg = tableFacingAngleDegrees(facing);
        TableTransformMath.Vec3d p = TableTransformMath.rotateY(lx, 0.0, lz, facingDeg);
        return new PropPose((float) p.x(), (float) p.z(), TableTransformMath.wrapDegrees(localYawDeg + facingDeg));
    }

    public static PropPose radioWorldPose(SeatRing.TableFacing facing) {
        return canonicalToWorld(RADIO_CANONICAL_X, RADIO_CANONICAL_Z, RADIO_CANONICAL_YAW_DEG, facing);
    }

    public static PropPose snowGlobeWorldPose(SeatRing.TableFacing facing) {
        return canonicalToWorld(SNOW_GLOBE_CANONICAL_X, SNOW_GLOBE_CANONICAL_Z, 0.0F, facing);
    }

    public static PropPose potWorldPose(SeatRing.TableFacing facing) {
        return canonicalToWorld(POT_CANONICAL_X, POT_CANONICAL_Z, 0.0F, facing);
    }

    /**
     * Computes aligned world-relative tabletop anchors (rim nameplate, personal chip rail, floating hand fan,
     * and inward normal) directly from a chair slot's world offset {@code (worldDx, worldDz)} around a 5x3 table.
     * Guarantees that chair, floating fan, nameplate, and personal chips share one axis perpendicular to the rim.
     */
    public static SeatVisualAnchors computeSeatAnchors(int worldDx, int worldDz) {
        int absX = Math.abs(worldDx);
        int absZ = Math.abs(worldDz);
        boolean endCap = Math.max(absX, absZ) >= 3;
        float rimDist = endCap ? NAMEPLATE_END_AXIS_DIST : NAMEPLATE_LONG_AXIS_DIST;
        float chipsDist = endCap ? CHIPS_END_AXIS_DIST : CHIPS_LONG_AXIS_DIST;
        float handDist = endCap ? HAND_FAN_END_AXIS_DIST : HAND_FAN_LONG_AXIS_DIST;
        float maxWidth = endCap ? MAX_NAMEPLATE_WIDTH_END : MAX_NAMEPLATE_WIDTH_LONG;

        if (absZ >= absX) {
            float signZ = worldDz >= 0 ? 1.0F : -1.0F;
            float alignX = endCap ? 0.0F : (float) worldDx;
            float chipsYaw = worldDz >= 0 ? (float) Math.PI : 0.0F;
            return new SeatVisualAnchors(
                    endCap,
                    alignX, signZ * rimDist,
                    alignX, signZ * chipsDist, chipsYaw,
                    alignX, signZ * handDist,
                    0.0F, -signZ,
                    maxWidth);
        } else {
            float signX = worldDx >= 0 ? 1.0F : -1.0F;
            float alignZ = endCap ? 0.0F : (float) worldDz;
            float chipsYaw = worldDx >= 0 ? (float) (-Math.PI * 0.5) : (float) (Math.PI * 0.5);
            return new SeatVisualAnchors(
                    endCap,
                    signX * rimDist, alignZ,
                    signX * chipsDist, alignZ, chipsYaw,
                    signX * handDist, alignZ,
                    -signX, 0.0F,
                    maxWidth);
        }
    }

    /**
     * Returns {@code true} when a client rotated by {@code clientAngleDeg} is looking along the table's
     * long 5-block axis (sitting on or viewing from an end-cap: 3 wide x 5 deep).
     */
    public static boolean isEndCapView(SeatRing.TableFacing tableFacing, float clientAngleDeg) {
        int facingStep = Math.floorMod(Math.round(tableFacingAngleDegrees(tableFacing) / 90.0F) * 90, 360);
        int viewerStep = Math.floorMod(Math.round(clientAngleDeg / 90.0F) * 90, 360);
        int rel = Math.floorMod(viewerStep - facingStep, 360);
        return rel == 90 || rel == 270;
    }

    /** Outer half-width (local X) of the 5x3 tabletop in client-rotated view space. */
    public static float localOuterHalfWidth(SeatRing.TableFacing tableFacing, float clientAngleDeg) {
        return isEndCapView(tableFacing, clientAngleDeg) ? HALF_LEN_SHORT : HALF_LEN_LONG;
    }

    /** Outer half-depth (local Z) of the 5x3 tabletop in client-rotated view space. */
    public static float localOuterHalfDepth(SeatRing.TableFacing tableFacing, float clientAngleDeg) {
        return isEndCapView(tableFacing, clientAngleDeg) ? HALF_LEN_LONG : HALF_LEN_SHORT;
    }

    /** Inner felt half-width (local X) in client-rotated view space. */
    public static float localInnerHalfWidth(SeatRing.TableFacing tableFacing, float clientAngleDeg) {
        return isEndCapView(tableFacing, clientAngleDeg) ? INNER_HALF_SHORT : INNER_HALF_LONG;
    }

    /** Inner felt half-depth (local Z) in client-rotated view space. */
    public static float localInnerHalfDepth(SeatRing.TableFacing tableFacing, float clientAngleDeg) {
        return isEndCapView(tableFacing, clientAngleDeg) ? INNER_HALF_LONG : INNER_HALF_SHORT;
    }
}
