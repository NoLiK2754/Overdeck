package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Rank;
import com.overdeck.core.game.TableGameAction;

/**
 * Client-to-server action payload for Sunduchok (Chest).
 */
public record ChestAction(ActionType type, int valueA, int valueB) implements TableGameAction {
    public enum ActionType {
        CYCLE_DECK_SIZE,
        TOGGLE_MODE,
        TOGGLE_LUCKY_DRAW,
        ADD_BOT,
        REMOVE_BOT,
        START_GAME,
        ASK_RANK,
        GUESS_COUNT,
        GUESS_SUITS,
        NEXT_ROUND,
        NEW_GAME,
        RETURN_TO_LOBBY,
        VOTE_REPLACE_BOT,
        ABORT_PAUSED;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                throw new IllegalArgumentException("Invalid ChestAction ordinal: " + ordinal);
            }
            return vals[ordinal];
        }
    }

    public static ChestAction simple(ActionType type) {
        return new ChestAction(type, -1, -1);
    }

    public static ChestAction askRank(int targetSeatIndex, Rank rank) {
        return new ChestAction(ActionType.ASK_RANK, targetSeatIndex, rank != null ? rank.ordinal() : -1);
    }

    public static ChestAction guessCount(int count) {
        return new ChestAction(ActionType.GUESS_COUNT, count, -1);
    }

    public static ChestAction guessSuits(int suitMask) {
        return new ChestAction(ActionType.GUESS_SUITS, suitMask, -1);
    }
}
