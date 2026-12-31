package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.game.TableWorldState;

import java.util.List;
import java.util.UUID;

/**
 * Public 3D tabletop render state for Kozel (contains NO secret hands).
 */
public record KozelWorldRenderState(
        KozelPhase phase,
        KozelScoreLimit scoreLimit,
        UUID activePlayerUuid,
        UUID trickWinnerUuid,
        int team0Penalty,
        int team1Penalty,
        int eggsPenalty,
        int team0RoundPoints,
        int team1RoundPoints,
        int team0RoundTricks,
        int team1RoundTricks,
        List<TrickCardVisual> trickCards,
        List<SeatVisual> seats
) implements TableWorldState {

    public static final KozelWorldRenderState EMPTY = new KozelWorldRenderState(
            KozelPhase.LOBBY, KozelScoreLimit.LIMIT_12, null, null, 0, 0, 0, 0, 0, 0, 0, List.of(), List.of()
    );

    public record TrickCardVisual(
            int seatIndex,
            UUID playerUuid,
            String playerName,
            int teamIndex,
            float seatAngleRad,
            Card card
    ) {
    }

    public record SeatVisual(
            UUID playerUuid,
            String playerName,
            float angleRad,
            int chairSlotIndex,
            int teamIndex,
            int cardCount,
            int tricksWon,
            boolean activeTurn,
            boolean leftTable
    ) {
    }

    @Override
    public boolean isMatchActive() {
        return phase.isInMatch();
    }
}
