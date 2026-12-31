package com.overdeck.games.kozel.engine;

import com.overdeck.core.game.TableGameEvent;

import java.util.UUID;

/**
 * One-shot client feedback/audio event emitted by {@link KozelGameEngine}.
 */
public record KozelEvent(EventType type, UUID actorUuid, int valueA, int valueB) implements TableGameEvent {
    public enum EventType {
        CARD_PLAYED,
        TRICK_WON,
        ROUND_ENDED,
        MATCH_ENDED;

        public static EventType fromOrdinal(int ordinal) {
            EventType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid KozelEvent ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }
}
