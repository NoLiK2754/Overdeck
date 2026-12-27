package com.durakmod.core.game;

import java.util.UUID;

/**
 * Base contract for an anti-cheat, per-viewer client snapshot of any table game.
 */
public interface TableGameSnapshot {
    UUID viewerUuid();

    boolean spectator();

    boolean isLobby();

    boolean isFinished();

    boolean isPaused();

    default boolean allowEmotes() {
        return !spectator() && !isLobby();
    }

    default boolean allowMusicControls() {
        return !spectator();
    }

    default int autoContinueTicks() {
        return 0;
    }
}
