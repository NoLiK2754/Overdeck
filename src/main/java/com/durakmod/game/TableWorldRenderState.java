package com.durakmod.game;

import java.util.List;

/**
 * Public-only (anti-cheat safe) visual snapshot of the Durak table for 3D in-world rendering.
 * Never includes any hidden player card faces or closed deck contents.
 */
public record TableWorldRenderState(
        GamePhase phase,
        Suit trumpSuit,
        Card bottomTrumpCard,
        int deckCount,
        int discardCount,
        List<ClientGameSnapshot.TableSlotView> tableSlots,
        List<SeatVisual> seats
) {
    public static final TableWorldRenderState EMPTY_LOBBY = new TableWorldRenderState(
            GamePhase.LOBBY, null, null, 36, 0, List.of(), List.of()
    );

    public record SeatVisual(
            float angleRad,
            int cardCount,
            boolean mainAttacker,
            boolean defender
    ) {
    }
}
