package com.overdeck.core.table.block;

import com.overdeck.core.lobby.SeatRing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Defines the 6 fixed symmetric chair slots around a 5x3 oval game table, rotated into
 * world coordinates according to the table's {@link TableBlock#FACING}.
 */
public final class TableChairSlots {
    public record Slot(int index, int dx, int dz, Direction facing, float angleRad) {
    }

    private static final Map<Direction, List<Slot>> SLOTS_BY_FACING = new EnumMap<>(Direction.class);

    static {
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            SeatRing.TableFacing tf = toTableFacing(dir);
            List<Slot> list = new ArrayList<>(SeatRing.SEAT_COUNT);
            for (SeatRing.LocalSeat ls : SeatRing.orderedSeats(tf)) {
                list.add(new Slot(ls.index(), ls.worldDx(), ls.worldDz(), toDirection(ls.chairFacing()), ls.angleRad()));
            }
            SLOTS_BY_FACING.put(dir, Collections.unmodifiableList(list));
        }
    }

    public static final List<Slot> SLOTS = SLOTS_BY_FACING.get(Direction.NORTH);

    private TableChairSlots() {
    }

    public static SeatRing.TableFacing toTableFacing(Direction dir) {
        if (dir == null) {
            return SeatRing.TableFacing.NORTH;
        }
        return switch (dir) {
            case EAST -> SeatRing.TableFacing.EAST;
            case SOUTH -> SeatRing.TableFacing.SOUTH;
            case WEST -> SeatRing.TableFacing.WEST;
            default -> SeatRing.TableFacing.NORTH;
        };
    }

    public static int[] localToWorld(int lx, int lz, Direction tableFacing) {
        return SeatRing.localToWorld(lx, lz, toTableFacing(tableFacing));
    }

    private static Direction toDirection(SeatRing.TableFacing tf) {
        return switch (tf) {
            case EAST -> Direction.EAST;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
            default -> Direction.NORTH;
        };
    }

    public static List<Slot> getSlotsForFacing(Direction facing) {
        return SLOTS_BY_FACING.getOrDefault(facing, SLOTS);
    }

    public static List<Slot> getSlotsForTable(Level level, BlockPos tablePos) {
        if (level == null || tablePos == null) {
            return SLOTS;
        }
        BlockState state = level.getBlockState(tablePos);
        return getSlotsForFacing(TableBlock.getFacing(state));
    }

    public static double compassAzimuth(double dx, double dz) {
        return SeatRing.compassAzimuth(dx, dz);
    }

    public static BlockPos slotPos(BlockPos tablePos, Slot slot) {
        return tablePos.offset(slot.dx(), 0, slot.dz());
    }

    @Nullable
    public static Slot findSlotForTable(BlockPos tablePos, BlockPos chairPos) {
        return findSlotInList(SLOTS, tablePos, chairPos);
    }

    @Nullable
    public static Slot findSlotForTable(Level level, BlockPos tablePos, BlockPos chairPos) {
        return findSlotInList(getSlotsForTable(level, tablePos), tablePos, chairPos);
    }

    @Nullable
    private static Slot findSlotInList(List<Slot> slots, BlockPos tablePos, BlockPos chairPos) {
        if (chairPos.getY() != tablePos.getY()) {
            return null;
        }
        int dx = chairPos.getX() - tablePos.getX();
        int dz = chairPos.getZ() - tablePos.getZ();
        for (Slot slot : slots) {
            if (slot.dx() == dx && slot.dz() == dz) {
                return slot;
            }
        }
        return null;
    }

    public static boolean isValidSlotForTable(BlockPos tablePos, BlockPos chairPos) {
        return findSlotForTable(tablePos, chairPos) != null;
    }

    public static boolean isValidSlotForTable(Level level, BlockPos tablePos, BlockPos chairPos) {
        return findSlotForTable(level, tablePos, chairPos) != null;
    }

    private static final int[][] CHAIR_TO_TABLE_OFFSETS = {
            {-3, 0}, {3, 0}, {0, -3}, {0, 3},
            {-2, -1}, {-2, 1}, {2, -1}, {2, 1},
            {-1, -2}, {1, -2}, {-1, 2}, {1, 2}
    };

    @Nullable
    public static BlockPos findTablePosForChair(Level level, BlockPos chairPos) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int[] off : CHAIR_TO_TABLE_OFFSETS) {
            cursor.set(chairPos.getX() + off[0], chairPos.getY(), chairPos.getZ() + off[1]);
            if (!level.isLoaded(cursor)) {
                continue;
            }
            if (level.getBlockState(cursor).getBlock() instanceof TableBlock
                    && findSlotForTable(level, cursor, chairPos) != null) {
                return cursor.immutable();
            }
        }
        return null;
    }

    @Nullable
    public static BlockPos findNearestTableForChairPlacement(Level level, BlockPos targetPos) {
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos candidate = targetPos.offset(dx, dy, dz);
                    if (!level.isLoaded(candidate)) {
                        continue;
                    }
                    if (level.getBlockState(candidate).getBlock() instanceof TableBlock) {
                        double dSq = targetPos.distSqr(candidate);
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            best = candidate.immutable();
                        }
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    public static Slot findNearestFreeSlot(Level level, BlockPos tablePos, Vec3 clickPos) {
        Slot best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Slot slot : getSlotsForTable(level, tablePos)) {
            BlockPos pos = slotPos(tablePos, slot);
            var state = level.getBlockState(pos);
            if (state.getBlock() instanceof ChairBlock) {
                continue;
            }
            if (!state.canBeReplaced()) {
                continue;
            }
            double cx = pos.getX() + 0.5;
            double cy = pos.getY() + 0.5;
            double cz = pos.getZ() + 0.5;
            double dSq = clickPos.distanceToSqr(cx, cy, cz);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = slot;
            }
        }
        return best;
    }

    @Nullable
    public static Slot findSlotAt(Level level, BlockPos chairPos) {
        BlockPos tablePos = findTablePosForChair(level, chairPos);
        return tablePos != null ? findSlotForTable(level, tablePos, chairPos) : null;
    }

    public static Slot findClosestSlotToAngle(float angleRad) {
        return findClosestSlotToAngle(SLOTS, angleRad);
    }

    public static Slot findClosestSlotToAngle(List<Slot> slots, float angleRad) {
        Slot best = slots.get(0);
        double bestDiff = Double.MAX_VALUE;
        for (Slot slot : slots) {
            double diff = angularDistance(angleRad, slot.angleRad());
            if (diff < bestDiff) {
                bestDiff = diff;
                best = slot;
            }
        }
        return best;
    }

    public static double angularDistance(double a, double b) {
        double d = Math.abs(a - b) % (Math.PI * 2.0);
        return d > Math.PI ? (Math.PI * 2.0) - d : d;
    }

    public static float yawRadForFacing(Direction facing) {
        return switch (facing) {
            case SOUTH -> (float) Math.PI;
            case EAST -> (float) (-Math.PI * 0.5);
            case WEST -> (float) (Math.PI * 0.5);
            default -> 0.0F;
        };
    }
}
