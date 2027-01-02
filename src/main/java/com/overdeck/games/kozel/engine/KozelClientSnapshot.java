package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.lobby.BotIdentityRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Viewer-scoped state snapshot for Kozel (24-card) sent to a single client.
 */
public record KozelClientSnapshot(
        KozelPhase phase,
        KozelScoreLimit scoreLimit,
        int teamPairing,
        String team0Name,
        String team1Name,
        int team0ColorIndex,
        int team1ColorIndex,
        int selectedCatalogIndex,
        int roundNumber,
        int matchesPlayed,
        int lobbyBotCount,
        UUID hostUuid,
        UUID viewerUuid,
        boolean spectator,
        int viewerTeamIndex,
        UUID activePlayerUuid,
        UUID trickWinnerUuid,
        int team0Penalty,
        int team1Penalty,
        int eggsPenalty,
        int team0RoundPoints,
        int team1RoundPoints,
        int team0RoundTricks,
        int team1RoundTricks,
        int lastRoundWinningTeam,
        int lastRoundPenaltyApplied,
        boolean lastRoundDraw,
        int winningTeamIndex,
        boolean mandatoryFirstTurn,
        boolean canPlayCard,
        List<Integer> legalCardIds,
        List<Card> viewerHand,
        List<TrickCardView> currentTrick,
        List<TrickCardView> lastCompletedTrick,
        UUID lastTrickWinnerUuid,
        int lastTrickPoints,
        List<KozelRoundRecord> roundHistory,
        String pausedMissingNames,
        int pauseReplaceVoteCount,
        int pauseReplaceVotesRequired,
        boolean viewerVotedReplace,
        String statusKey,
        String statusArg1,
        String statusArg2,
        int autoContinueTicks,
        List<PlayerView> players
) implements TableGameSnapshot {

    public record TrickCardView(
            int seatIndex,
            UUID playerUuid,
            Card card
    ) {
    }

    public record PlayerView(
            UUID uuid,
            String name,
            int chairSlotIndex,
            int teamIndex,
            int cardCount,
            int tricksWon,
            int pointsWon,
            boolean activeTurn,
            boolean leftTable,
            int wins,
            int losses
    ) {
    }

    @Override
    public boolean isLobby() {
        return phase == KozelPhase.LOBBY;
    }

    @Override
    public boolean isFinished() {
        return phase == KozelPhase.MATCH_END;
    }

    @Override
    public boolean isPaused() {
        return phase == KozelPhase.PAUSED;
    }

    @Override
    public boolean isPausedLeaverViewer() {
        return pausedLeaverSeatIndex() >= 0;
    }

    @Override
    public int pausedLeaverSeatIndex() {
        if (!phase.isInMatch() || phase == KozelPhase.MATCH_END || viewerUuid == null) {
            return -1;
        }
        for (PlayerView pv : players) {
            if (viewerUuid.equals(pv.uuid()) && pv.leftTable() && pv.chairSlotIndex() >= 0) {
                return pv.chairSlotIndex();
            }
        }
        return -1;
    }

    @Override
    public List<BotSeatOption> availableBotSeats() {
        if (!phase.isInMatch() || phase == KozelPhase.MATCH_END) {
            return List.of();
        }
        List<BotSeatOption> result = new ArrayList<>();
        for (PlayerView pv : players) {
            if (BotIdentityRegistry.isBotUuid(pv.uuid())) {
                result.add(new BotSeatOption(pv.chairSlotIndex(), pv.name()));
            }
        }
        return result;
    }
}
