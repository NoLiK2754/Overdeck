package com.durakmod.games.durak.engine;

import com.durakmod.core.game.TableGameEvent;

import java.util.UUID;

/**
 * Transient server-to-client event emitted when the main attacker catches a bluff.
 */
public record DurakBluffCaughtEvent(
        int slotIndex,
        UUID blufferUuid
) implements TableGameEvent {
}
