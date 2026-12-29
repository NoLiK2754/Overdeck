package com.overdeck.core.client.render;

import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.entity.SeatEntity;
import com.overdeck.core.util.TableTransformMath;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Client-side 90-degree tabletop orientation and coordinate transform utilities.
 * Keeps the physical table, chairs, and players/bots stationary in world space while
 * rotating tabletop contents (radio, snow globe, cards, local 3D hand) independently
 * per seated client to {@code 0° / 90° / 180° / 270°}.
 */
public final class TableClientTransform {

    private TableClientTransform() {
    }

    /**
     * Returns the client-side tabletop rotation angle in degrees ({@code 0, 90, 180, 270})
     * for the given table, or {@code 0.0F} if the local player is not seated at it.
     */
    public static float getClientAngleDegrees(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        Level level = mc.level;
        if (player != null && player.getVehicle() instanceof SeatEntity seat) {
            BlockPos chairPos = seat.getChairPos();
            if (Math.abs(chairPos.getY() - tablePos.getY()) <= 1) {
                double dx = (chairPos.getX() + 0.5) - (tablePos.getX() + 0.5);
                double dz = (chairPos.getZ() + 0.5) - (tablePos.getZ() + 0.5);
                double distSq = dx * dx + dz * dz;
                if (distSq > 1e-4 && distSq <= 16.0) {
                    Direction chairFacing = null;
                    if (level != null) {
                        BlockState chairState = level.getBlockState(chairPos);
                        if (chairState.getBlock() instanceof ChairBlock) {
                            chairFacing = chairState.getValue(ChairBlock.FACING);
                        }
                    }
                    return snapAngleDegrees(dx, dz, chairFacing);
                }
            }
        }
        return 0.0F;
    }

    /**
     * Returns the client-side viewing angle ({@code 0, 90, 180, 270}) for orienting rim nameplates
     * so every client reads all 4 table edges naturally without upside-down text.
     * Uses {@link #getClientAngleDegrees(BlockPos)} when seated at the table, or snaps the camera
     * position/direction around the table center when spectating.
     */
    public static float getViewerAngleDegrees(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player != null && player.getVehicle() instanceof SeatEntity seat) {
            BlockPos chairPos = seat.getChairPos();
            if (Math.abs(chairPos.getY() - tablePos.getY()) <= 1) {
                double dx = (chairPos.getX() + 0.5) - (tablePos.getX() + 0.5);
                double dz = (chairPos.getZ() + 0.5) - (tablePos.getZ() + 0.5);
                double distSq = dx * dx + dz * dz;
                if (distSq > 1e-4 && distSq <= 16.0) {
                    return getClientAngleDegrees(tablePos);
                }
            }
        }
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        double dx = camPos.x - (tablePos.getX() + 0.5);
        double dz = camPos.z - (tablePos.getZ() + 0.5);
        if (dx * dx + dz * dz > 0.04) {
            return TableTransformMath.snapAngleDegrees(dx, dz, null);
        }
        var look = cam.getLookVector();
        return TableTransformMath.snapAngleDegrees(-look.x, -look.z, null);
    }

    /**
     * Returns the seated player's chair offset relative to the table center in local rotated
     * tabletop coordinates (rotated by {@code -clientAngleDeg}), or {@code null} if not seated
     * at this table.
     */
    @Nullable
    public static Vec3 getSeatedChairLocalOffset(BlockPos tablePos, float clientAngleDeg) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player != null && player.getVehicle() instanceof SeatEntity seat) {
            BlockPos chairPos = seat.getChairPos();
            if (Math.abs(chairPos.getY() - tablePos.getY()) <= 1) {
                double dx = (chairPos.getX() + 0.5) - (tablePos.getX() + 0.5);
                double dz = (chairPos.getZ() + 0.5) - (tablePos.getZ() + 0.5);
                double distSq = dx * dx + dz * dz;
                if (distSq > 1e-4 && distSq <= 16.0) {
                    return rotateY(new Vec3(dx, 0.0, dz), -clientAngleDeg);
                }
            }
        }
        return null;
    }

    /**
     * Snaps a seat offset {@code (dx, dz)} relative to the table center to the nearest
     * 90-degree tabletop orientation ({@code 0° / 90° / 180° / 270°}).
     * Base orientation ({@code 0°}) has the player's side at {@code +Z} (South), facing North.
     */
    public static float snapAngleDegrees(double dx, double dz, @Nullable Direction chairFacing) {
        TableTransformMath.CardinalFacing facing = null;
        if (chairFacing != null) {
            facing = switch (chairFacing) {
                case NORTH -> TableTransformMath.CardinalFacing.NORTH;
                case WEST -> TableTransformMath.CardinalFacing.WEST;
                case SOUTH -> TableTransformMath.CardinalFacing.SOUTH;
                case EAST -> TableTransformMath.CardinalFacing.EAST;
                default -> null;
            };
        }
        return TableTransformMath.snapAngleDegrees(dx, dz, facing);
    }

    /**
     * Rotates vector {@code v} around the {@code +Y} axis by {@code angleDeg} degrees,
     * matching {@code Axis.YP.rotationDegrees(angleDeg)} in Minecraft's right-handed space:
     * {@code x' = x*cos + z*sin}, {@code y' = y}, {@code z' = -x*sin + z*cos}.
     */
    public static Vec3 rotateY(Vec3 v, float angleDeg) {
        TableTransformMath.Vec3d r = TableTransformMath.rotateY(v.x, v.y, v.z, angleDeg);
        return new Vec3(r.x(), r.y(), r.z());
    }

    /**
     * Returns the world-space center point on the top surface of the table.
     */
    public static Vec3 getTableCenterWorldPos(BlockPos tablePos) {
        return new Vec3(
                tablePos.getX() + 0.5,
                tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y,
                tablePos.getZ() + 0.5);
    }

    /**
     * Converts a local tabletop position (relative to table center on the tabletop plane)
     * into world space using {@code +clientAngleDeg}.
     */
    public static Vec3 localToWorld(BlockPos tablePos, Vec3 localPos, float clientAngleDeg) {
        return getTableCenterWorldPos(tablePos).add(rotateY(localPos, clientAngleDeg));
    }

    /**
     * Converts a world-space position into local tabletop coordinates using {@code -clientAngleDeg}.
     */
    public static Vec3 worldToLocal(BlockPos tablePos, Vec3 worldPos, float clientAngleDeg) {
        return rotateY(worldPos.subtract(getTableCenterWorldPos(tablePos)), -clientAngleDeg);
    }

    /**
     * Converts a world-space direction vector into local tabletop coordinates using {@code -clientAngleDeg}.
     */
    public static Vec3 worldDirToLocal(Vec3 worldDir, float clientAngleDeg) {
        return rotateY(worldDir, -clientAngleDeg);
    }

    /**
     * Computes the Minecraft camera yaw corresponding to the top-down view for {@code clientAngleDeg}:
     * {@code 0° -> ±180°} (North), {@code 90° -> 90°} (West), {@code 180° -> 0°} (South), {@code 270° -> -90°} (East).
     */
    public static float topDownCameraYaw(float clientAngleDeg) {
        return TableTransformMath.topDownCameraYaw(clientAngleDeg);
    }
}
