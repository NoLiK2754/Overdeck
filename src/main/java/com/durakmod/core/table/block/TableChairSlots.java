package com.durakmod.core.table.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Defines the 6 fixed symmetric chair slots around a 3x3 game table and provides
 * snapping/lookup helpers shared between placement, server bot sync, and client hints.
 */
public final class TableChairSlots {
    public record Slot(int index, int dx, int dz, Direction facing, float angleRad) {
    }

    public static final List<Slot> SLOTS = List.of(
            new Slot(0, 0, -2, Direction.SOUTH, (float) compassAzimuth(0.0, -2.0)),  // Seat 1: North (12h)
            new Slot(1, 2, -1, Direction.WEST, (float) compassAzimuth(2.0, -1.0)),   // Seat 2: ENE (2h)
            new Slot(2, 2, 1, Direction.WEST, (float) compassAzimuth(2.0, 1.0)),     // Seat 3: ESE (4h)
            new Slot(3, 0, 2, Direction.NORTH, (float) compassAzimuth(0.0, 2.0)),    // Seat 4: South (6h)
            new Slot(4, -2, 1, Direction.EAST, (float) compassAzimuth(-2.0, 1.0)),   // Seat 5: WSW (8h)
            new Slot(5, -2, -1, Direction.EAST, (float) compassAzimuth(-2.0, -1.0))  // Seat 6: WNW (10h)
    );

    private TableChairSlots() {
    }

    /**
     * Computes clockwise compass azimuth in [0, 2*PI) looking down from above:
     * 0 = North (-Z, 12h), PI/2 = East (+X, 3h), PI = South (+Z, 6h), 3*PI/2 = West (-X, 9h).
     */
    public static double compassAzimuth(double dx, double dz) {
        return (Math.atan2(dx, -dz) + 2.0 * Math.PI) % (2.0 * Math.PI);
    }

    public static BlockPos slotPos(BlockPos tablePos, Slot slot) {
        return tablePos.offset(slot.dx(), 0, slot.dz());
    }

    @Nullable
    public static Slot findSlotForTable(BlockPos tablePos, BlockPos chairPos) {
        if (chairPos.getY() != tablePos.getY()) {
            return null;
        }
        int dx = chairPos.getX() - tablePos.getX();
        int dz = chairPos.getZ() - tablePos.getZ();
        for (Slot slot : SLOTS) {
            if (slot.dx() == dx && slot.dz() == dz) {
                return slot;
            }
        }
        return null;
    }

    public static boolean isValidSlotForTable(BlockPos tablePos, BlockPos chairPos) {
        return findSlotForTable(tablePos, chairPos) != null;
    }

    @Nullable
    public static BlockPos findTablePosForChair(Level level, BlockPos chairPos) {
        for (Slot slot : SLOTS) {
            BlockPos tablePos = chairPos.offset(-slot.dx(), 0, -slot.dz());
            if (level.getBlockState(tablePos).getBlock() instanceof TableBlock) {
                return tablePos.immutable();
            }
        }
        return null;
    }

    @Nullable
    public static BlockPos findNearestTableForChairPlacement(Level level, BlockPos targetPos) {
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos candidate = targetPos.offset(dx, dy, dz);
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
        for (Slot slot : SLOTS) {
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
        for (Slot slot : SLOTS) {
            BlockPos tablePos = chairPos.offset(-slot.dx(), 0, -slot.dz());
            if (level.getBlockState(tablePos).getBlock() instanceof TableBlock) {
                return slot;
            }
        }
        return null;
    }

    public static Slot findClosestSlotToAngle(float angleRad) {
        Slot best = SLOTS.get(0);
        double bestDiff = Double.MAX_VALUE;
        for (Slot slot : SLOTS) {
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
