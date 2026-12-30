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
