package com.overdeck.core.game;

/**
 * Marker interface for client-to-server gameplay actions handled by a {@link TableGameEngine}.
 */
public interface TableGameAction {
    /**
     * Returns {@code true} for high-frequency cursor-position updates that emit lightweight visual
     * events instead of full state/chunk broadcasts and do not require an immediate full resync.
     */
    default boolean isSilentCursorUpdate() {
        return false;
    }
}
