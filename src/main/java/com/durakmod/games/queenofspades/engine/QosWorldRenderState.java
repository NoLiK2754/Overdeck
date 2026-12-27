package com.durakmod.games.queenofspades.engine;

import com.durakmod.core.card.Card;
import com.durakmod.core.game.TableWorldState;

import java.util.List;
import java.util.UUID;

/**
 * Public 3D tabletop render state for Queen of Spades (contains NO secret hands).
 */
public record QosWorldRenderState(
        QosPhase phase,
        UUID donorUuid,
        UUID drawerUuid,
        int donorCardCount,
        int donorShuffleCount,
        int botHoverDonorIndex,
        List<Card> lastDiscardedPair,
        int discardPileCount,
        Card revealedQueenCard,
        List<SeatVisual> seats
) implements TableWorldState {

    public static final QosWorldRenderState EMPTY = new QosWorldRenderState(
            QosPhase.LOBBY, null, null, 0, 0, -1, List.of(), 0, null, List.of()
    );

    public record SeatVisual(
            UUID playerUuid,
            String playerName,
            float angleRad,
            int chairSlotIndex,
            int cardCount,
            boolean safe,
            boolean donor,
            boolean drawer,
            boolean leftTable
    ) {
    }

    @Override
    public boolean isMatchActive() {
        return phase.isInMatch();
    }
}
