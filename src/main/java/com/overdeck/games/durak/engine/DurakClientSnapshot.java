package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.overdeck.core.game.TableGameSnapshot;
import java.util.List;
import java.util.UUID;

/**
 * Filtered anti-cheat snapshot sent to a specific viewer.
 * Contains ONLY the viewer's own cards, public table cards, and public opponent counts/statuses.
 * Closed deck contents and opponent hands are NEVER included.
 */
public record DurakClientSnapshot(
        DurakGamePhase phase,
        DurakGameMode mode,
        UUID hostUuid,
        UUID viewerUuid,
        boolean spectator,
        Suit trumpSuit,
        Card bottomTrumpCard,
        int deckCount,
        int discardCount,
        boolean firstBitoHappened,
        int maxBoutCards,
        List<Card> myHand,
        List<TableSlotView> tableSlots,
        List<PlayerPublicInfo> players,
        int currentlySeatedCount,
        int botCount,
        UUID mainAttackerUuid,
        UUID defenderUuid,
        UUID currentDrawerUuid,
        UUID loserUuid,
        boolean draw,
        boolean canStartGame,
        boolean canToggleMode,
        boolean canAddBot,
        boolean canRemoveBot,
        boolean canBitoOrPass,
        boolean canTake,
        boolean canDrawFromDeck,
        boolean canContinueSession,
        boolean canNewGame,
        boolean canReturnToLobby,
        int roundsPlayed,
        boolean canVoteReplaceBot,
        boolean canAbortPausedMatch,
        String pausedLeaverName,
        int replaceVotesHave,
        int replaceVotesNeeded,
        boolean lastMatchEpoletsAwarded,
        int lastMatchEpoletsLevel,
        boolean viewerCanBluff,
        boolean bluffEnabled,
        boolean epoletsEnabled,
        int selectedCatalogIndex,
        String statusKey,
        String statusArg1,
        String statusArg2,
        int autoContinueTicks,
        int magnifierMissesThisGame,
        int maxMagnifierMisses,
        boolean holdingMagnifier,
        boolean finalBluffCheckActive,
        int finalBluffCheckRemainingTicks,
        boolean finalBluffCheckPaused,
        boolean canAcceptFinalBluffCheck,
        boolean hasAcceptedFinalBluffCheck,
        boolean teamMode2v2,
        int winningTeamIndex,
        String team0Name,
        String team1Name
) implements TableGameSnapshot {
    @Override
    public boolean isLobby() {
        return phase == DurakGamePhase.LOBBY;
    }

    @Override
    public boolean isFinished() {
        return phase == DurakGamePhase.FINISHED;
    }

    @Override
    public boolean isPaused() {
        return phase == DurakGamePhase.PAUSED;
    }

    @Override
    public boolean isPausedLeaverViewer() {
        return pausedLeaverSeatIndex() >= 0;
    }

    @Override
    public int pausedLeaverSeatIndex() {
        if (!phase.isInMatch() || phase == DurakGamePhase.FINISHED || viewerUuid == null) {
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
    public List<BotSeatOption> availableBotSeats() {
        if (!phase.isInMatch() || phase == DurakGamePhase.FINISHED) {
            return List.of();
        }
        return players.stream()
                .filter(p -> p.bot() && p.chairSlotIndex() >= 0)
                .map(p -> new BotSeatOption(p.chairSlotIndex(), p.name()))
                .toList();
    }
    public record TableSlotView(Card attackCard, Card defenseCard, UUID attackerUuid) {
        public TableSlotView(Card attackCard, Card defenseCard) {
            this(attackCard, defenseCard, null);
        }

        public boolean isDefended() {
            return defenseCard != null;
        }
    }

    public record PlayerPublicInfo(
            UUID uuid,
            String name,
            int cardCount,
            int chairSlotIndex,
            boolean host,
            boolean bot,
            boolean mainAttacker,
            boolean defender,
            boolean passed,
            boolean finished,
            boolean leftTable,
            int wins,
            int losses,
            int epoletLevel,
            int teamIndex
    ) {
        public PlayerPublicInfo(
                UUID uuid,
                String name,
                int cardCount,
                int chairSlotIndex,
                boolean host,
                boolean bot,
                boolean mainAttacker,
                boolean defender,
                boolean passed,
                boolean finished,
                boolean leftTable,
                int wins,
                int losses,
                int epoletLevel) {
            this(uuid, name, cardCount, chairSlotIndex, host, bot, mainAttacker, defender,
                    passed, finished, leftTable, wins, losses, epoletLevel, -1);
        }
    }
}
