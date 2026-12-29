package com.overdeck.core.lobby;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Pure Java geometry for the 6 symmetric seats around a 3x3 table, rotated into
 * world coordinates according to the table block's horizontal facing.
 * Seat 1 (index 0) starts at the table's canonical north (-Z) edge and proceeds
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
            new BaseSeat(0, 0, -2, TableFacing.SOUTH),  // Seat 1: North (12h)
            new BaseSeat(1, 2, -1, TableFacing.WEST),   // Seat 2: ENE (2h)
            new BaseSeat(2, 2, 1, TableFacing.WEST),    // Seat 3: ESE (4h)
            new BaseSeat(3, 0, 2, TableFacing.NORTH),   // Seat 4: South (6h)
            new BaseSeat(4, -2, 1, TableFacing.EAST),   // Seat 5: WSW (8h)
            new BaseSeat(5, -2, -1, TableFacing.EAST)   // Seat 6: WNW (10h)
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
