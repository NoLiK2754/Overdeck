package com.overdeck.core.lobby;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Pure Java geometry for the 6 symmetric seats around a 5x3 oval game table, rotated into
 * world coordinates according to the table block's horizontal facing.
 * Canonical {@link TableFacing#NORTH} has long axis X ({@code [-2..+2]}) and short axis Z ({@code [-1..+1]}).
 * Seat 1 (index 0) starts at the far-left north slot {@code (-1, -2)} and proceeds
 * strictly clockwise: 1 -> 2 -> 3 -> 4 -> 5 -> 6.
 */
public final class SeatRing {
    public static final int SEAT_COUNT = 6;

    public enum TableFacing {
        NORTH(0),
        EAST(1),
        SOUTH(2),
        WEST(3);

        private final int cwSteps;

        TableFacing(int cwSteps) {
            this.cwSteps = cwSteps;
        }

        public TableFacing rotateCW(int steps) {
            TableFacing[] vals = values();
            return vals[Math.floorMod(this.cwSteps + steps, vals.length)];
        }
    }

    public record LocalSeat(int index, int worldDx, int worldDz, TableFacing chairFacing, float angleRad) {
    }

    private record BaseSeat(int index, int localDx, int localDz, TableFacing localChairFacing) {
    }

    private static final List<BaseSeat> CANONICAL_NORTH = List.of(
            new BaseSeat(0, -1, -2, TableFacing.SOUTH), // Seat 1: NNW long side (11h)
            new BaseSeat(1, 1, -2, TableFacing.SOUTH),  // Seat 2: NNE long side (1h)
            new BaseSeat(2, 3, 0, TableFacing.WEST),    // Seat 3: East end-cap (3h)
            new BaseSeat(3, 1, 2, TableFacing.NORTH),   // Seat 4: SSE long side (5h)
            new BaseSeat(4, -1, 2, TableFacing.NORTH),  // Seat 5: SSW long side (7h)
            new BaseSeat(5, -3, 0, TableFacing.EAST)    // Seat 6: West end-cap (9h)
    );

    private static final Map<TableFacing, List<LocalSeat>> ORDERED_BY_FACING = new EnumMap<>(TableFacing.class);

    static {
        for (TableFacing facing : TableFacing.values()) {
            List<LocalSeat> list = new ArrayList<>(SEAT_COUNT);
            for (BaseSeat base : CANONICAL_NORTH) {
                int[] w = localToWorld(base.localDx(), base.localDz(), facing);
                TableFacing chairFacing = base.localChairFacing().rotateCW(facing.cwSteps);
                float azimuth = (float) compassAzimuth(w[0], w[1]);
                list.add(new LocalSeat(base.index(), w[0], w[1], chairFacing, azimuth));
            }
            ORDERED_BY_FACING.put(facing, Collections.unmodifiableList(list));
        }
    }

    private SeatRing() {
    }

    public static List<LocalSeat> orderedSeats(TableFacing facing) {
        return ORDERED_BY_FACING.get(facing != null ? facing : TableFacing.NORTH);
    }

    public static int seatIndexForWorldOffset(int dx, int dz, TableFacing facing) {
        int[] local = worldToLocal(dx, dz, facing != null ? facing : TableFacing.NORTH);
        for (BaseSeat base : CANONICAL_NORTH) {
            if (base.localDx() == local[0] && base.localDz() == local[1]) {
                return base.index();
            }
        }
        return -1;
    }

    public static int[] localToWorld(int lx, int lz, TableFacing facing) {
        return switch (facing) {
            case NORTH -> new int[]{lx, lz};
            case EAST -> new int[]{-lz, lx};
            case SOUTH -> new int[]{-lx, -lz};
            case WEST -> new int[]{lz, -lx};
        };
    }

    public static int[] worldToLocal(int dx, int dz, TableFacing facing) {
        return switch (facing) {
            case NORTH -> new int[]{dx, dz};
            case EAST -> new int[]{dz, -dx};
            case SOUTH -> new int[]{-dx, -dz};
            case WEST -> new int[]{-dz, dx};
        };
    }

    public static double compassAzimuth(double dx, double dz) {
        return (Math.atan2(dx, -dz) + 2.0 * Math.PI) % (2.0 * Math.PI);
    }
}
