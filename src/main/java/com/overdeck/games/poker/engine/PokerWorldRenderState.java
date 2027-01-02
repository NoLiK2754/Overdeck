package com.overdeck.games.poker.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.game.TableWorldState;

import java.util.List;
import java.util.UUID;

/**
 * Public, anti-cheat-safe 3D world render state for Texas Hold'em Poker.
 * Hidden hole cards are NEVER included; {@code revealedHoleCards} is populated ONLY during
 * {@link PokerPhase#ALL_IN_RUNOUT} and {@link PokerPhase#HAND_SHOWDOWN} for non-folded seats.
 */
public record PokerWorldRenderState(
        PokerPhase phase,
        List<Card> communityCards,
        int potTotal,
        int dealerChairSlot,
        int activeChairSlot,
        List<Integer> winningHighlightCardIds,
        List<SeatRenderEntry> seats
) implements TableWorldState {

    public record SeatRenderEntry(
            int chairSlotIndex,
            UUID uuid,
            String name,
            boolean bot,
            int chips,
            int streetBet,
            boolean folded,
            boolean allIn,
            boolean busted,
            PokerLastAction lastAction,
            int lastActionAmount,
            int holeCardCount,
            List<Card> revealedHoleCards
    ) {
        public SeatRenderEntry {
            revealedHoleCards = revealedHoleCards == null ? List.of() : List.copyOf(revealedHoleCards);
        }
    }

    public static final PokerWorldRenderState EMPTY = new PokerWorldRenderState(
            PokerPhase.LOBBY,
            List.of(),
            0,
            -1,
            -1,
            List.of(),
            List.of()
    );

    public PokerWorldRenderState {
        phase = phase == null ? PokerPhase.LOBBY : phase;
        communityCards = communityCards == null ? List.of() : List.copyOf(communityCards);
        winningHighlightCardIds = winningHighlightCardIds == null ? List.of() : List.copyOf(winningHighlightCardIds);
        seats = seats == null ? List.of() : List.copyOf(seats);
    }

    @Override
    public boolean isMatchActive() {
        return phase.isInMatch();
    }
}
