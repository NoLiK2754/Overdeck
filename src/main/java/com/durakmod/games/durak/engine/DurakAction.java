package com.durakmod.games.durak.engine;

import com.durakmod.core.game.TableGameAction;

/**
 * Client-to-server gameplay actions understood by {@link DurakGameEngine}.
 */
public record DurakAction(
        ActionType type,
        int cardId,
        int targetSlotIndex
) implements TableGameAction {

    public enum ActionType {
        START_GAME,
        TOGGLE_MODE,
        ADD_BOT,
        REMOVE_BOT,
        ATTACK,
        DEFEND,
        TRANSFER,
        TAKE,
        PASS_OR_BITO,
        DRAW_CARD,
        CONTINUE_SESSION,
        NEW_GAME,
        RETURN_TO_LOBBY,
        VOTE_REPLACE_BOT,
        ABORT_PAUSED,
        INSPECT_BLUFF,
        TOGGLE_BLUFF,
        TOGGLE_EPOLETS,
        SELECT_GAME;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return START_GAME;
            }
            return values[ordinal];
        }
    }

    public static DurakAction simple(ActionType type) {
        return new DurakAction(type, -1, -1);
    }

    public static DurakAction card(ActionType type, int cardId) {
        return new DurakAction(type, cardId, -1);
    }

    public static DurakAction defend(int cardId, int targetSlotIndex) {
        return new DurakAction(ActionType.DEFEND, cardId, targetSlotIndex);
    }

    public static DurakAction inspectBluff(int targetSlotIndex) {
        return new DurakAction(ActionType.INSPECT_BLUFF, -1, targetSlotIndex);
    }

    public static DurakAction selectGame(int catalogIndex) {
        return new DurakAction(ActionType.SELECT_GAME, catalogIndex, -1);
    }
}
