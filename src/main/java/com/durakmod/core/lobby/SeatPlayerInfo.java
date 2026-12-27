package com.durakmod.core.lobby;

import java.util.UUID;

public record SeatPlayerInfo(UUID uuid, String name, int chairSlotIndex) {
    public SeatPlayerInfo(UUID uuid, String name) {
        this(uuid, name, -1);
    }
}
