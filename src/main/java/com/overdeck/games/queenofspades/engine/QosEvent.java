package com.overdeck.games.queenofspades.engine;

import com.overdeck.core.game.TableGameEvent;

import java.util.UUID;

/**
 * One-shot server-to-client FX/sound event for Queen of Spades.
 */
public record QosEvent(EventType type, UUID actorUuid, int cardAId, int cardBId) implements TableGameEvent {
    public enum EventType {
        PAIR_DISCARDED,
        HAND_SHUFFLED,
        CARD_DRAWN,
        QUEEN_REVEALED;

        public static EventType fromOrdinal(int ordinal) {
            EventType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid QosEvent ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }
}
