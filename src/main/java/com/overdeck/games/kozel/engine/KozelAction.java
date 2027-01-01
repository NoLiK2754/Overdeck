package com.overdeck.games.kozel.engine;

import com.overdeck.core.game.TableGameAction;

/**
 * Client-to-server action payload for Kozel (24-card).
 */
public record KozelAction(ActionType type, int value, String text) implements TableGameAction {
    public enum ActionType {
        CYCLE_SCORE_LIMIT,
        CYCLE_TEAM_PAIRING,
        CYCLE_TEAM_COLOR,
        SET_TEAM_NAME,
        SWAP_SEAT_TEAM,
        START_GAME,
        PLAY_CARD,
        NEXT_MATCH,
        NEW_GAME,
        RETURN_TO_LOBBY,
        VOTE_REPLACE_BOT,
        ABORT_PAUSED;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid KozelAction ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }

    public KozelAction {
        text = text == null ? "" : text;
    }

    public KozelAction(ActionType type, int value) {
        this(type, value, "");
    }

    public static KozelAction simple(ActionType type) {
        return new KozelAction(type, -1, "");
    }

    public static KozelAction withValue(ActionType type, int value) {
        return new KozelAction(type, value, "");
    }

    public static KozelAction withText(ActionType type, int value, String text) {
        return new KozelAction(type, value, text);
    }
}
