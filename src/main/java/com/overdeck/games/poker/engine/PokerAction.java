package com.overdeck.games.poker.engine;

import com.overdeck.core.game.TableGameAction;

import java.util.Objects;

/**
 * Pure Java client-to-server gameplay actions for Texas Hold'em Poker.
 */
public record PokerAction(ActionType type, int value) implements TableGameAction {
    public enum ActionType {
        SET_BOT_COUNT,
        CYCLE_GAME_MODE,
        CYCLE_STARTING_STACK,
        CYCLE_BLIND_LEVEL,
        TOGGLE_HAND_HELPER,
        START_GAME,
        FOLD,
        CHECK_OR_CALL,
        BET_OR_RAISE,
        ALL_IN,
        REBUY,
        RETURN_TO_LOBBY,
        VOTE_REPLACE_BOT,
        NEXT_MATCH;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] values = values();
            return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : FOLD;
        }
    }

    public PokerAction {
        Objects.requireNonNull(type, "type");
    }

    public static PokerAction setBotCount(int count) {
        return new PokerAction(ActionType.SET_BOT_COUNT, count);
    }

    public static PokerAction cycleGameMode() {
        return new PokerAction(ActionType.CYCLE_GAME_MODE, 0);
    }

    public static PokerAction cycleStartingStack() {
        return new PokerAction(ActionType.CYCLE_STARTING_STACK, 0);
    }

    public static PokerAction cycleBlindLevel() {
        return new PokerAction(ActionType.CYCLE_BLIND_LEVEL, 0);
    }

    public static PokerAction toggleHandHelper() {
        return new PokerAction(ActionType.TOGGLE_HAND_HELPER, 0);
    }

    public static PokerAction startGame() {
        return new PokerAction(ActionType.START_GAME, 0);
    }

    public static PokerAction fold() {
        return new PokerAction(ActionType.FOLD, 0);
    }

    public static PokerAction checkOrCall() {
        return new PokerAction(ActionType.CHECK_OR_CALL, 0);
    }

    public static PokerAction betOrRaise(int totalStreetBet) {
        return new PokerAction(ActionType.BET_OR_RAISE, Math.max(0, totalStreetBet));
    }

    public static PokerAction allIn() {
        return new PokerAction(ActionType.ALL_IN, 0);
    }

    public static PokerAction rebuy() {
        return new PokerAction(ActionType.REBUY, 0);
    }

    public static PokerAction returnToLobby() {
        return new PokerAction(ActionType.RETURN_TO_LOBBY, 0);
    }

    public static PokerAction voteReplaceBot() {
        return new PokerAction(ActionType.VOTE_REPLACE_BOT, 0);
    }

    public static PokerAction nextMatch() {
        return new PokerAction(ActionType.NEXT_MATCH, 0);
    }
}
