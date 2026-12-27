package com.durakmod.games.durak.engine;

import com.durakmod.core.card.Card;
import com.durakmod.core.card.Suit;
import com.durakmod.core.game.TableWorldState;
import java.util.List;
import java.util.UUID;

/**
 * Public-only (anti-cheat safe) visual snapshot of the Durak table for 3D in-world rendering.
 * Never includes any hidden player card faces or closed deck contents.
 */
public record DurakWorldRenderState(
        DurakGamePhase phase,
        Suit trumpSuit,
        Card bottomTrumpCard,
        int deckCount,
        int discardCount,
        List<DurakClientSnapshot.TableSlotView> tableSlots,
        List<SeatVisual> seats,
        Card firstTurnProofCard,
        UUID firstTurnProofPlayerUuid
) implements TableWorldState {
    public static final DurakWorldRenderState EMPTY_LOBBY = new DurakWorldRenderState(
            DurakGamePhase.LOBBY, null, null, 36, 0, List.of(), List.of(), null, null
    );

    @Override
    public boolean isMatchActive() {
        return phase != null && phase != DurakGamePhase.LOBBY;
    }

    public record SeatVisual(
            UUID playerUuid,
            String playerName,
            float angleRad,
            int chairSlotIndex,
            int cardCount,
            boolean mainAttacker,
            boolean defender,
            boolean passed,
            boolean finished,
            boolean canThrowIn,
            boolean leftTable
    ) {
    }
}
