package com.overdeck.games.poker.engine;

import com.overdeck.core.game.TableGameEvent;

import java.util.Objects;
import java.util.UUID;

/**
 * Pure Java transient server-to-client FX and audio events for Texas Hold'em Poker.
 */
public record PokerEvent(
        EventType type,
        UUID actorUuid,
        int amount,
        int extraOrdinal
) implements TableGameEvent {
    public enum EventType {
        DEAL_CARDS,
        FLOP_REVEALED,
        TURN_REVEALED,
        RIVER_REVEALED,
        PLAYER_CHECK,
        PLAYER_CALL,
        PLAYER_BET_OR_RAISE,
        PLAYER_ALL_IN,
        PLAYER_FOLD,
        SHOWDOWN_WIN,
        BLINDS_INCREASED;

        public static EventType fromOrdinal(int ordinal) {
            EventType[] values = values();
            return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : DEAL_CARDS;
        }
    }

    public PokerEvent {
        Objects.requireNonNull(type, "type");
    }

    public static PokerEvent dealCards() {
        return new PokerEvent(EventType.DEAL_CARDS, null, 0, 0);
    }

    public static PokerEvent streetRevealed(EventType streetEvent) {
        return new PokerEvent(streetEvent, null, 0, 0);
    }

    public static PokerEvent playerCheck(UUID actorUuid) {
        return new PokerEvent(EventType.PLAYER_CHECK, actorUuid, 0, 0);
    }

    public static PokerEvent playerCall(UUID actorUuid, int amount) {
        return new PokerEvent(EventType.PLAYER_CALL, actorUuid, amount, 0);
    }

    public static PokerEvent playerBetOrRaise(UUID actorUuid, int amount) {
        return new PokerEvent(EventType.PLAYER_BET_OR_RAISE, actorUuid, amount, 0);
    }

    public static PokerEvent playerAllIn(UUID actorUuid, int amount) {
        return new PokerEvent(EventType.PLAYER_ALL_IN, actorUuid, amount, 0);
    }

    public static PokerEvent playerFold(UUID actorUuid) {
        return new PokerEvent(EventType.PLAYER_FOLD, actorUuid, 0, 0);
    }

    public static PokerEvent showdownWin(UUID winnerUuid, int potAmount, PokerHandRank rank) {
        return new PokerEvent(EventType.SHOWDOWN_WIN, winnerUuid, potAmount, rank == null ? -1 : rank.ordinal());
    }

    public static PokerEvent blindsIncreased(int smallBlind, int bigBlind) {
        return new PokerEvent(EventType.BLINDS_INCREASED, null, smallBlind, bigBlind);
    }
}
