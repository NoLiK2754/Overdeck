package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.lobby.BotIdentityRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Viewer-scoped state snapshot for Sunduchok (Chest) sent to a single client.
 */
public record ChestClientSnapshot(
        ChestPhase phase,
        ChestDeckSize deckSize,
        ChestMode mode,
        boolean luckyDrawEnabled,
        int selectedCatalogIndex,
        int roundsPlayed,
        int lobbyBotCount,
        UUID hostUuid,
        UUID viewerUuid,
        boolean spectator,
        UUID activePlayerUuid,
        int drawPileCount,
        int totalChestsCount,
        List<Card> viewerHand,
        ChestQueryState query,
        int maxValidGuessCount,
        int viewerOwnedSuitMaskForAskedRank,
        List<UUID> winnerUuids,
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

    public record PlayerView(
            UUID uuid,
            String name,
            int chairSlotIndex,
            int cardCount,
            int chestCount,
            List<Rank> collectedChests,
            List<ChestQuestionRecord> recentQuestions,
            boolean activeTurn,
            boolean queryTarget,
            boolean leftTable,
            int wins,
            int totalChests
    ) {
    }

    @Override
    public boolean isLobby() {
        return phase == ChestPhase.LOBBY;
    }

    @Override
    public boolean isFinished() {
        return phase == ChestPhase.ROUND_END;
    }

    @Override
    public boolean isPaused() {
        return phase == ChestPhase.PAUSED;
    }

    @Override
    public boolean isPausedLeaverViewer() {
        return pausedLeaverSeatIndex() >= 0;
    }

    @Override
    public int pausedLeaverSeatIndex() {
        if (!phase.isInMatch() || phase == ChestPhase.ROUND_END || viewerUuid == null) {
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
        if (!phase.isInMatch() || phase == ChestPhase.ROUND_END) {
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
