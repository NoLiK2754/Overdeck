package com.overdeck.games.queenofspades.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.game.TableGameSnapshot;

import java.util.List;
import java.util.UUID;

/**
 * Anti-cheat per-viewer snapshot for Queen of Spades.
 * Only the viewer's own hand and (if drawer) the last drawn card are ever populated.
 */
public record QosClientSnapshot(
        QosPhase phase,
        QosDeckSize deckSize,
        QosPairRule pairRule,
        boolean autoDiscardPairs,
        QosGameMode gameMode,
        int selectedCatalogIndex,
        UUID hostUuid,
        UUID viewerUuid,
        boolean spectator,
        List<Card> myHand,
        UUID donorUuid,
        UUID drawerUuid,
        int donorCardCount,
        int donorShuffleCount,
        int botHoverDonorIndex,
        Card lastDrawnCard,
        List<Card> lastDiscardedPair,
        int discardPileCount,
        Card revealedQueenCard,
        UUID finalHolderUuid,
        List<PlayerPublicInfo> players,
        int currentlySeatedCount,
        int botCount,
        int roundsPlayed,
        String statusKey,
        String statusArg1,
        String statusArg2,
        String pausedPlayerName,
        int pauseVotes,
        int pauseVotesNeeded,
        boolean canEditSettings,
        boolean canAddBot,
        boolean canRemoveBot,
        boolean canStartGame,
        boolean canDiscardPair,
        boolean canShuffleHand,
        boolean canDrawFromDonor,
        boolean canNextRound,
        boolean canNewGame,
        boolean canReturnToLobby,
        boolean canVoteReplaceBot,
        boolean canAbortPaused,
        int autoContinueTicks
) implements TableGameSnapshot {

    public record PlayerPublicInfo(
            UUID uuid,
            String name,
            int chairSlotIndex,
            int cardCount,
            boolean bot,
            boolean host,
            boolean safe,
            boolean donor,
            boolean drawer,
            boolean leftTable,
            int wins,
            int losses
    ) {
    }

    @Override
    public boolean isLobby() {
        return phase == QosPhase.LOBBY;
    }

    @Override
    public boolean isPaused() {
        return phase == QosPhase.PAUSED;
    }

    @Override
    public boolean isPausedLeaverViewer() {
        return pausedLeaverSeatIndex() >= 0;
    }

    @Override
    public int pausedLeaverSeatIndex() {
        if (!phase.isInMatch() || phase == QosPhase.ROUND_END || viewerUuid == null) {
            return -1;
        }
        for (PlayerPublicInfo p : players) {
            if (viewerUuid.equals(p.uuid()) && p.leftTable() && p.chairSlotIndex() >= 0) {
                return p.chairSlotIndex();
            }
        }
        return -1;
    }

    @Override
    public boolean isFinished() {
        return phase == QosPhase.ROUND_END;
    }

    @Override
    public List<BotSeatOption> availableBotSeats() {
        if (!phase.isInMatch() || phase == QosPhase.ROUND_END) {
            return List.of();
        }
        return players.stream()
                .filter(p -> p.bot() && p.chairSlotIndex() >= 0)
                .map(p -> new BotSeatOption(p.chairSlotIndex(), p.name()))
                .toList();
    }

    @Override
    public boolean allowMusicControls() {
        return !spectator;
    }

    @Override
    public boolean allowEmotes() {
        return phase.isInMatch() && !spectator && phase != QosPhase.PAUSED;
    }
}
