package com.overdeck.games.durak.engine;

import com.overdeck.core.game.TableGameEvent;

import java.util.UUID;

/**
 * Transient server-to-client event emitted when the main attacker catches a bluff.
 */
public record DurakBluffCaughtEvent(
        int slotIndex,
        UUID blufferUuid
) implements TableGameEvent {
}
