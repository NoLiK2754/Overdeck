package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableWorldState;

import java.util.List;
import java.util.UUID;

/**
 * Public 3D tabletop render state for Devyatka (Nines) (contains NO secret hands).
 */
public record DevyatkaWorldRenderState(
        DevyatkaPhase phase,
        DevyatkaDeckSize deckSize,
        UUID activePlayerUuid,
        boolean firstTurn,
        List<TrackVisual> tracks,
        Card lastPlayedCard,
        List<SeatVisual> seats
) implements TableWorldState {

    public static final DevyatkaWorldRenderState EMPTY = new DevyatkaWorldRenderState(
            DevyatkaPhase.LOBBY, DevyatkaDeckSize.DECK_36, null, true, List.of(), null, List.of()
    );

    public record TrackVisual(
            Suit suit,
            boolean opened,
            Rank low,
            Rank high
    ) {
    }

    public record SeatVisual(
            UUID playerUuid,
            String playerName,
            float angleRad,
            int chairSlotIndex,
            int cardCount,
            int finishPlace,
            boolean activeTurn,
            boolean passedLastTurn,
            boolean leftTable
    ) {
    }

    @Override
    public boolean isMatchActive() {
        return phase.isInMatch();
    }
}
