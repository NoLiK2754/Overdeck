package com.overdeck.games.queenofspades.engine;

import com.overdeck.core.game.TableGameAction;

/**
 * Client-to-server action payload for Queen of Spades.
 */
public record QosAction(ActionType type, int value) implements TableGameAction {
    public enum ActionType {
        CYCLE_DECK_SIZE,
        TOGGLE_PAIR_RULE,
        TOGGLE_AUTO_DISCARD,
        TOGGLE_MODE,
        ADD_BOT,
        REMOVE_BOT,
        START_GAME,
        DISCARD_PAIR,
        SHUFFLE_HAND,
        DRAW_CARD,
        NEXT_ROUND,
        NEW_GAME,
        RETURN_TO_LOBBY,
        VOTE_REPLACE_BOT,
        ABORT_PAUSED;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid QosAction ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }

    public static QosAction simple(ActionType type) {
        return new QosAction(type, -1);
    }

    public static QosAction withValue(ActionType type, int value) {
        return new QosAction(type, value);
    }
}
