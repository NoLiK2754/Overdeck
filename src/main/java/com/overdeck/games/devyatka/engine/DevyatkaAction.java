package com.overdeck.games.devyatka.engine;

import com.overdeck.core.game.TableGameAction;

/**
 * Client-to-server action payload for Devyatka (Nines).
 */
public record DevyatkaAction(ActionType type, int value) implements TableGameAction {
    public enum ActionType {
        CYCLE_DECK_SIZE,
        TOGGLE_END_MODE,
        TOGGLE_FREE_PASS,
        ADD_BOT,
        REMOVE_BOT,
        START_GAME,
        PLAY_CARD,
        PASS,
        NEXT_ROUND,
        NEW_GAME,
        RETURN_TO_LOBBY,
        VOTE_REPLACE_BOT,
        ABORT_PAUSED;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid DevyatkaAction ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }

    public static DevyatkaAction simple(ActionType type) {
        return new DevyatkaAction(type, -1);
    }

    public static DevyatkaAction withValue(ActionType type, int value) {
        return new DevyatkaAction(type, value);
    }
}
