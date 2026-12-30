package com.overdeck.games.devyatka.engine;

import com.overdeck.core.game.TableGameEvent;

import java.util.UUID;

/**
 * One-shot client feedback/audio event emitted by {@link DevyatkaGameEngine}.
 */
public record DevyatkaEvent(EventType type, UUID actorUuid, int valueA, int valueB) implements TableGameEvent {
    public enum EventType {
        CARD_PLAYED,
        PLAYER_PASSED,
        PLAYER_FINISHED,
        ROUND_ENDED;

        public static EventType fromOrdinal(int ordinal) {
            EventType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid DevyatkaEvent ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }
}
