package com.overdeck.games.devyatka.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableGameSnapshot;

import java.util.List;
import java.util.UUID;

/**
 * Viewer-scoped state snapshot for Devyatka (Nines) sent to a single client.
 */
public record DevyatkaClientSnapshot(
        DevyatkaPhase phase,
        DevyatkaDeckSize deckSize,
        DevyatkaEndMode endMode,
        boolean freePassEnabled,
        int selectedCatalogIndex,
        int roundsPlayed,
        int lobbyBotCount,
        UUID hostUuid,
        UUID viewerUuid,
        boolean spectator,
        UUID activePlayerUuid,
        boolean firstTurn,
        int consecutivePasses,
        boolean canPlayCard,
        boolean canPass,
        List<Integer> legalCardIds,
        List<Card> viewerHand,
        List<TrackView> tracks,
        Card lastPlayedCard,
        UUID lastPlayedByUuid,
        UUID winnerUuid,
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

    public record TrackView(
            Suit suit,
            boolean opened,
            Rank low,
            Rank high
    ) {
    }

    public record PlayerView(
            UUID uuid,
            String name,
            int chairSlotIndex,
            int cardCount,
            int finishPlace,
            boolean activeTurn,
            boolean passedLastTurn,
            boolean leftTable,
            int wins,
            int losses,
            int remainingRankSum
    ) {
    }

    @Override
    public boolean isLobby() {
        return phase == DevyatkaPhase.LOBBY;
    }

    @Override
    public boolean isFinished() {
        return phase == DevyatkaPhase.ROUND_END;
    }

    @Override
    public boolean isPaused() {
        return phase == DevyatkaPhase.PAUSED;
    }

    @Override
    public boolean isPausedLeaverViewer() {
        return pausedLeaverSeatIndex() >= 0;
    }

    @Override
    public int pausedLeaverSeatIndex() {
        if (!phase.isInMatch() || phase == DevyatkaPhase.ROUND_END || viewerUuid == null) {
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
        if (!phase.isInMatch() || phase == DevyatkaPhase.ROUND_END) {
            return List.of();
        }
        List<BotSeatOption> result = new java.util.ArrayList<>();
        for (PlayerView pv : players) {
            if (com.overdeck.core.lobby.BotIdentityRegistry.isBotUuid(pv.uuid())) {
                result.add(new BotSeatOption(pv.chairSlotIndex(), pv.name()));
            }
        }
        return result;
    }
}
