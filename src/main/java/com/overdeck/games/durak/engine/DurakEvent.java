package com.overdeck.games.durak.engine;

import com.overdeck.core.game.TableGameEvent;
import java.util.UUID;

/**
 * Transient server-to-client gameplay events for Durak.
 */
public sealed interface DurakEvent extends TableGameEvent
        permits DurakEvent.BluffCaught, DurakEvent.MagnifierMiss, DurakEvent.MagnifierCursor {

    /**
     * Public event emitted when a bluff is caught (by magnifier or bot).
     */
    record BluffCaught(
            int slotIndex,
            UUID blufferUuid,
            UUID inspectorUuid,
            boolean isDefenseCard
    ) implements DurakEvent {
    }

    /**
     * Private feedback event emitted when a player inspects an honest card or already-covered bluff
     * with the magnifier. Clients MUST process this strictly for {@code initiatorUuid}.
     */
    record MagnifierMiss(
            UUID initiatorUuid,
            int slotIndex,
            boolean isDefenseCard,
            int missesNow,
            int maxMisses,
            boolean locked
    ) implements DurakEvent {
    }

    /**
     * Lightweight 3D cursor update emitted while a player or bot glides the magnifier over the table.
     * Avoids full chunk NBT block-entity broadcasts at 10 Hz.
     */
    record MagnifierCursor(
            UUID holderUuid,
            float tableX,
            float tableZ
    ) implements DurakEvent {
    }
}
