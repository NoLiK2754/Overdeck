package com.overdeck.core.client.render;

import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.lobby.SeatRing;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.entity.SeatEntity;
import com.overdeck.core.util.TableSeatLayout;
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
 * rotating tabletop contents (radio, snow globe, cards, pot, local 3D hand) independently
 * per client to {@code 0° / 90° / 180° / 270°}: chair-snapped for seated players,
 * player-position-snapped for spectators with the table open, and canonical
 * {@link TableBlock#FACING} for bystanders.
 */
public final class TableClientTransform {

    private TableClientTransform() {
    }

    /**
     * Returns the chair position if the local player is seated on a valid chair slot belonging to
     * {@code tablePos}, or {@code null} otherwise. Prevents adjacent tables from rotating.
     */
    @Nullable
    private static BlockPos getValidSeatedChairPos(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        Level level = mc.level;
        if (player != null && level != null && player.getVehicle() instanceof SeatEntity seat) {
            BlockPos chairPos = seat.getChairPos();
            if (TableChairSlots.isValidSlotForTable(level, tablePos, chairPos)) {
                return chairPos;
            }
        }
        return null;
    }

    /**
     * Returns the client-side tabletop rotation angle in degrees ({@code 0, 90, 180, 270}) for the given table:
     * <ul>
     *   <li>Seated on a valid chair of this table: 90-degree snap aligned to the player's side of the square table.</li>
     *   <li>Unseated with {@link TableScreen} open for this table: 90-degree snap from player position.</li>
     *   <li>Bystander / closed table: canonical 90-degree orientation from {@link TableBlock#FACING}.</li>
     * </ul>
     */
    public static float getClientAngleDegrees(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        BlockPos chairPos = getValidSeatedChairPos(tablePos);
        if (chairPos != null) {
            double dx = (chairPos.getX() + 0.5) - (tablePos.getX() + 0.5);
            double dz = (chairPos.getZ() + 0.5) - (tablePos.getZ() + 0.5);
            Direction chairFacing = null;
            if (level != null) {
                BlockState chairState = level.getBlockState(chairPos);
                if (chairState.getBlock() instanceof ChairBlock) {
                    chairFacing = chairState.getValue(ChairBlock.FACING);
                }
            }
            return snapAngleDegrees(dx, dz, chairFacing);
        }

        Player player = mc.player;
        if (player != null
                && mc.screen instanceof TableScreen screen
                && screen.getMenu().getTablePos().equals(tablePos)) {
            double dx = player.getX() - (tablePos.getX() + 0.5);
            double dz = player.getZ() - (tablePos.getZ() + 0.5);
            if (dx * dx + dz * dz > 0.04) {
                return TableTransformMath.snapAngleDegrees(dx, dz, null);
            }
        }

        if (level != null && level.isLoaded(tablePos)) {
            Direction tableFacing = TableBlock.getFacing(level.getBlockState(tablePos));
            return TableTransformMath.facingToAngleDegrees(toCardinalFacing(tableFacing));
        }
        return 0.0F;
    }

    /**
     * Returns the client-side viewing angle ({@code 0, 90, 180, 270}) for orienting rim nameplates
     * so every client reads all 4 table edges naturally without upside-down text.
     */
    public static float getViewerAngleDegrees(BlockPos tablePos) {
        if (getValidSeatedChairPos(tablePos) != null || TableCameraManager.isTopDownActiveForTable(tablePos)) {
            return getClientAngleDegrees(tablePos);
        }
        Minecraft mc = Minecraft.getInstance();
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
     * on a valid chair of this table.
     */
    @Nullable
    public static Vec3 getSeatedChairLocalOffset(BlockPos tablePos, float clientAngleDeg) {
        BlockPos chairPos = getValidSeatedChairPos(tablePos);
        if (chairPos != null) {
            double dx = (chairPos.getX() + 0.5) - (tablePos.getX() + 0.5);
            double dz = (chairPos.getZ() + 0.5) - (tablePos.getZ() + 0.5);
            return rotateY(new Vec3(dx, 0.0, dz), -clientAngleDeg);
        }
        return null;
    }

    @Nullable
    private static TableTransformMath.CardinalFacing toCardinalFacing(@Nullable Direction dir) {
        if (dir == null) {
            return null;
        }
        return switch (dir) {
            case NORTH -> TableTransformMath.CardinalFacing.NORTH;
            case WEST -> TableTransformMath.CardinalFacing.WEST;
            case SOUTH -> TableTransformMath.CardinalFacing.SOUTH;
            case EAST -> TableTransformMath.CardinalFacing.EAST;
            default -> null;
        };
    }

    /**
     * Snaps a seat offset {@code (dx, dz)} relative to the table center to the nearest
     * 90-degree tabletop orientation ({@code 0° / 90° / 180° / 270°}).
     * Base orientation ({@code 0°}) has the player's side at {@code +Z} (South), facing North.
     */
    public static float snapAngleDegrees(double dx, double dz, @Nullable Direction chairFacing) {
        return TableTransformMath.snapAngleDegrees(dx, dz, toCardinalFacing(chairFacing));
    }

    /**
     * Converts a world-space ray into client-rotated local tabletop space using {@code clientAngleDeg}.
     */
    public static TableCameraRaycaster.Ray worldRayToLocal(BlockPos tablePos,
                                                           TableCameraRaycaster.Ray worldRay,
                                                           float clientAngleDeg) {
        return new TableCameraRaycaster.Ray(
                worldToLocal(tablePos, worldRay.origin(), clientAngleDeg),
                worldDirToLocal(worldRay.dir(), clientAngleDeg));
    }

    /**
     * Converts a world-space ray into client-rotated local tabletop space for {@code tablePos}.
     */
    public static TableCameraRaycaster.Ray worldRayToLocal(BlockPos tablePos,
                                                           TableCameraRaycaster.Ray worldRay) {
        return worldRayToLocal(tablePos, worldRay, getClientAngleDegrees(tablePos));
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
     * Returns the canonical {@link SeatRing.TableFacing} of {@code tablePos} if loaded, or {@link SeatRing.TableFacing#NORTH}.
     */
    public static SeatRing.TableFacing getTableFacing(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level != null && tablePos != null && level.isLoaded(tablePos)) {
            return TableChairSlots.toTableFacing(TableBlock.getFacing(level.getBlockState(tablePos)));
        }
        return SeatRing.TableFacing.NORTH;
    }

    /**
     * Returns {@code true} when a client rotated by {@code clientAngleDeg} is viewing from an end-cap
     * of the 5x3 oval table (3 wide x 5 deep), or {@code false} from a long side (5 wide x 3 deep).
     */
    public static boolean isEndCapView(BlockPos tablePos, float clientAngleDeg) {
        return TableSeatLayout.isEndCapView(getTableFacing(tablePos), clientAngleDeg);
    }

    public static float getLocalOuterHalfWidth(BlockPos tablePos, float clientAngleDeg) {
        return TableSeatLayout.localOuterHalfWidth(getTableFacing(tablePos), clientAngleDeg);
    }

    public static float getLocalOuterHalfDepth(BlockPos tablePos, float clientAngleDeg) {
        return TableSeatLayout.localOuterHalfDepth(getTableFacing(tablePos), clientAngleDeg);
    }

    public static float getLocalInnerHalfWidth(BlockPos tablePos, float clientAngleDeg) {
        return TableSeatLayout.localInnerHalfWidth(getTableFacing(tablePos), clientAngleDeg);
    }

    public static float getLocalInnerHalfDepth(BlockPos tablePos, float clientAngleDeg) {
        return TableSeatLayout.localInnerHalfDepth(getTableFacing(tablePos), clientAngleDeg);
    }

    /**
     * Computes the Minecraft camera yaw corresponding to the top-down view for {@code clientAngleDeg}:
     * {@code 0° -> ±180°} (North), {@code 90° -> 90°} (West), {@code 180° -> 0°} (South), {@code 270° -> -90°} (East).
     */
    public static float topDownCameraYaw(float clientAngleDeg) {
        return TableTransformMath.topDownCameraYaw(clientAngleDeg);
    }
}
