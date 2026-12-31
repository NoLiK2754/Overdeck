package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Rank;
import com.overdeck.core.game.TableWorldState;

import java.util.List;
import java.util.UUID;

/**
 * Public 3D tabletop render state for Sunduchok (Chest) (contains NO secret hands).
 */
public record ChestWorldRenderState(
        ChestPhase phase,
        ChestDeckSize deckSize,
        ChestMode mode,
        int drawPileCount,
        UUID activePlayerUuid,
        UUID targetPlayerUuid,
        ChestQueryState query,
        List<SeatVisual> seats
) implements TableWorldState {

    public static final ChestWorldRenderState EMPTY = new ChestWorldRenderState(
            ChestPhase.LOBBY, ChestDeckSize.DECK_36, ChestMode.CLASSIC,
            0, null, null, ChestQueryState.EMPTY, List.of()
    );

    public record SeatVisual(
            UUID playerUuid,
            String playerName,
            float angleRad,
            int chairSlotIndex,
            int cardCount,
            List<Rank> collectedChests,
            boolean activeTurn,
            boolean queryTarget,
            boolean leftTable
    ) {
    }

    @Override
    public boolean isMatchActive() {
        return phase.isInMatch();
    }
}
