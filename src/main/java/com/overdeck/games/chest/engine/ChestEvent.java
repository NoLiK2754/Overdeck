package com.overdeck.games.chest.engine;

import com.overdeck.core.game.TableGameEvent;

import java.util.UUID;

/**
 * One-shot client feedback/animation/audio event emitted by {@link ChestGameEngine}.
 * Contains no private information (non-lucky deck draws pass {@code valueA = -1}).
 */
public record ChestEvent(
        EventType type,
        UUID actorUuid,
        UUID secondaryUuid,
        int valueA,
        int valueB
) implements TableGameEvent {

    public enum EventType {
        RANK_CONFIRMED,
        COUNT_CONFIRMED,
        CARDS_TRANSFERRED,
        DECK_DRAWN,
        QUERY_MISSED,
        CHEST_COLLECTED,
        ROUND_ENDED;

        public static EventType fromOrdinal(int ordinal) {
            EventType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid ChestEvent ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }
}
