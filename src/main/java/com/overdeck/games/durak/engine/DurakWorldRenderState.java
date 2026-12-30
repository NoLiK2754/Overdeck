package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableWorldState;
import java.util.List;
import java.util.UUID;

/**
 * Public-only (anti-cheat safe) visual snapshot of the Durak table for 3D in-world rendering.
 * Never includes any hidden player card faces, closed deck contents, or private magnifier damage/misses.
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
        UUID firstTurnProofPlayerUuid,
        boolean bluffEnabled,
        List<MagnifierHolderVisual> magnifierHolders,
        boolean lastMatchEpoletsAwarded
) implements TableWorldState {
    public static final DurakWorldRenderState EMPTY_LOBBY = new DurakWorldRenderState(
            DurakGamePhase.LOBBY, null, null, 36, 0, List.of(), List.of(), null, null, true, List.of(), false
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

    /**
     * Public visual info for a player or bot currently holding a magnifier copy over the table.
     * Deliberately omits any private damage stage or miss counter.
     */
    public record MagnifierHolderVisual(
            UUID playerUuid,
            String displayName,
            int seatIndex,
            boolean isBot,
            float tableX,
            float tableZ
    ) {
        public String playerName() {
            return displayName;
        }
    }
}
