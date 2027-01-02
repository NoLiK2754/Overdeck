package com.overdeck.games.durak.engine;

import com.overdeck.core.game.TableGameAction;

/**
 * Client-to-server gameplay actions understood by {@link DurakGameEngine}.
 */
public record DurakAction(
        ActionType type,
        int cardId,
        int targetSlotIndex,
        float tableX,
        float tableZ,
        boolean flag
) implements TableGameAction {

    public DurakAction(ActionType type, int cardId, int targetSlotIndex) {
        this(type, cardId, targetSlotIndex, 0.0F, 0.0F, false);
    }

    @Override
    public boolean isSilentCursorUpdate() {
        return type == ActionType.MOVE_MAGNIFIER;
    }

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
        TOGGLE_TEAM_MODE,
        SELECT_GAME,
        TOGGLE_MAGNIFIER,
        MOVE_MAGNIFIER,
        INSPECT_CARD_WITH_MAGNIFIER,
        ACCEPT_FINAL_BLUFF_CHECK;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return START_GAME;
            }
            return values[ordinal];
        }
    }

    public static DurakAction simple(ActionType type) {
        return new DurakAction(type, -1, -1, 0.0F, 0.0F, false);
    }

    public static DurakAction card(ActionType type, int cardId) {
        return new DurakAction(type, cardId, -1, 0.0F, 0.0F, false);
    }

    public static DurakAction defend(int cardId, int targetSlotIndex) {
        return new DurakAction(ActionType.DEFEND, cardId, targetSlotIndex, 0.0F, 0.0F, false);
    }

    public static DurakAction inspectBluff(int targetSlotIndex) {
        return new DurakAction(ActionType.INSPECT_BLUFF, -1, targetSlotIndex, 0.0F, 0.0F, false);
    }

    public static DurakAction selectGame(int catalogIndex) {
        return new DurakAction(ActionType.SELECT_GAME, catalogIndex, -1, 0.0F, 0.0F, false);
    }

    public static DurakAction toggleMagnifier(boolean pickup) {
        return new DurakAction(ActionType.TOGGLE_MAGNIFIER, -1, -1, 0.0F, 0.0F, pickup);
    }

    public static DurakAction moveMagnifier(float tableX, float tableZ) {
        return new DurakAction(ActionType.MOVE_MAGNIFIER, -1, -1, tableX, tableZ, false);
    }

    public static DurakAction inspectCardWithMagnifier(int slotIndex, boolean isDefenseCard) {
        return new DurakAction(ActionType.INSPECT_CARD_WITH_MAGNIFIER, -1, slotIndex, 0.0F, 0.0F, isDefenseCard);
    }

    public static DurakAction acceptFinalBluffCheck() {
        return simple(ActionType.ACCEPT_FINAL_BLUFF_CHECK);
    }
}
