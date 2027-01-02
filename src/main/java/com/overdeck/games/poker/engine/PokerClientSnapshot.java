package com.overdeck.games.poker.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.game.TableGameSnapshot;

import java.util.List;
import java.util.UUID;

/**
 * Anti-cheat, per-viewer snapshot of a Texas Hold'em Poker table for the 2D HUD and controls.
 * Opponent hole cards are NEVER populated except during {@link PokerPhase#ALL_IN_RUNOUT}
 * and {@link PokerPhase#HAND_SHOWDOWN} for non-folded players.
 */
public record PokerClientSnapshot(
        UUID viewerUuid,
        boolean spectator,
        PokerPhase phase,
        PokerGameMode gameMode,
        PokerStartingStack startingStack,
        PokerBlindLevel blindLevel,
        PokerHelperMode helperMode,
        int botCount,
        int selectedCatalogIndex,
        int handNumber,
        int blindEscalationLevel,
        int currentSmallBlind,
        int currentBigBlind,
        int potTotal,
        int currentStreetBet,
        int dealerSeatIndex,
        int activeSeatIndex,
        List<Card> communityCards,
        List<Card> viewerHoleCards,
        PokerHandRank viewerHandRank,
        int viewerPrimaryRankValue,
        int viewerSecondaryRankValue,
        PokerDrawHint viewerDrawHint,
        List<Integer> viewerBestFiveCardIds,
        List<Integer> winningHighlightCardIds,
        List<UUID> winnerUuids,
        PokerHandRank winningHandRank,
        UUID matchChampionUuid,
        String matchChampionName,
        List<SeatView> seats,
        boolean viewerTurn,
        boolean canCheck,
        int callAmount,
        int minRaiseTotal,
        int maxRaiseTotal,
        boolean canRebuy,
        String statusKey,
        String statusArg1,
        String statusArg2,
        boolean pausedLeaverViewer,
        int pausedLeaverSeatIndex,
        String pausedMissingPlayerNames,
        int pauseReplaceVotes,
        int pauseReplaceRequired,
        boolean viewerVotedReplace,
        List<BotSeatOption> availableBotSeats,
        int autoContinueTicks
) implements TableGameSnapshot {

    public record SeatView(
            UUID uuid,
            String name,
            boolean bot,
            int chairSlotIndex,
            int chips,
            int streetBet,
            boolean folded,
            boolean allIn,
            boolean busted,
            boolean dealer,
            boolean activeTurn,
            PokerLastAction lastAction,
            int lastActionAmount,
            int holeCardCount,
            List<Card> revealedHoleCards,
            PokerHandRank revealedHandRank,
            int showdownPayout,
            int handsWon
    ) {
        public SeatView {
            revealedHoleCards = revealedHoleCards == null ? List.of() : List.copyOf(revealedHoleCards);
        }
    }

    public PokerClientSnapshot {
        communityCards = communityCards == null ? List.of() : List.copyOf(communityCards);
        viewerHoleCards = viewerHoleCards == null ? List.of() : List.copyOf(viewerHoleCards);
        viewerBestFiveCardIds = viewerBestFiveCardIds == null ? List.of() : List.copyOf(viewerBestFiveCardIds);
        winningHighlightCardIds = winningHighlightCardIds == null ? List.of() : List.copyOf(winningHighlightCardIds);
        winnerUuids = winnerUuids == null ? List.of() : List.copyOf(winnerUuids);
        seats = seats == null ? List.of() : List.copyOf(seats);
        availableBotSeats = availableBotSeats == null ? List.of() : List.copyOf(availableBotSeats);
        statusKey = statusKey == null ? "" : statusKey;
        statusArg1 = statusArg1 == null ? "" : statusArg1;
        statusArg2 = statusArg2 == null ? "" : statusArg2;
        matchChampionName = matchChampionName == null ? "" : matchChampionName;
        pausedMissingPlayerNames = pausedMissingPlayerNames == null ? "" : pausedMissingPlayerNames;
        helperMode = helperMode == null ? PokerHelperMode.STANDARD : helperMode;
    }

    public boolean handHelperEnabled() {
        return helperMode.showsHandHelper();
    }

    public boolean noobCoachEnabled() {
        return helperMode.isNoobCoach();
    }

    @Override
    public boolean isLobby() {
        return phase == PokerPhase.LOBBY;
    }

    @Override
    public boolean isFinished() {
        return phase == PokerPhase.MATCH_END;
    }

    @Override
    public boolean isPaused() {
        return phase == PokerPhase.PAUSED_MISSING_PLAYER;
    }

    @Override
    public boolean isPausedLeaverViewer() {
        return pausedLeaverViewer;
    }

    @Override
    public int pausedLeaverSeatIndex() {
        return pausedLeaverSeatIndex;
    }

    @Override
    public List<BotSeatOption> availableBotSeats() {
        return availableBotSeats;
    }

    @Override
    public int autoContinueTicks() {
        return autoContinueTicks;
    }
}
