package com.overdeck.core.game;

import java.util.List;
import java.util.UUID;

/**
 * Base contract for an anti-cheat, per-viewer client snapshot of any table game.
 */
public interface TableGameSnapshot {
    record BotSeatOption(int seatIndex, String botName) {
    }

    UUID viewerUuid();

    boolean spectator();

    boolean isLobby();

    boolean isFinished();

    boolean isPaused();

    /**
     * Returns true when the viewer is an active match participant who has stood up from their chair,
     * leaving their seat reserved in the paused match.
     */
    default boolean isPausedLeaverViewer() {
        return false;
    }

    /**
     * Returns the chair slot index reserved for the viewer when {@link #isPausedLeaverViewer()} is true,
     * or {@code -1} otherwise.
     */
    default int pausedLeaverSeatIndex() {
        return -1;
    }

    default List<BotSeatOption> availableBotSeats() {
        return List.of();
    }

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
