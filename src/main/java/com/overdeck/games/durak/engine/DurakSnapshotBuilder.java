package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.overdeck.core.lobby.SeatPlayerInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Builds anti-cheat, per-viewer client snapshots with zero gameplay move hints.
 */
final class DurakSnapshotBuilder {

    private DurakSnapshotBuilder() {
    }

    static DurakClientSnapshot build(UUID viewerUuid,
                                      DurakGamePhase phase,
                                      DurakGameMode mode,
                                      UUID hostUuid,
                                      List<SeatPlayerInfo> humanSeated,
                                      List<SeatPlayerInfo> currentlySeated,
                                      int botCount,
                                      List<DurakPlayerSeatState> matchPlayers,
                                      Suit trumpSuit,
                                      Card bottomTrumpCard,
                                      int deckSize,
                                      int discardCount,
                                      boolean firstBitoHappened,
                                      int maxBoutCards,
                                      List<DurakTableSlot> tableSlots,
                                      int mainAttackerIndex,
                                      int defenderIndex,
                                      Set<UUID> passedPlayers,
                                      UUID currentDrawerUuid,
                                      UUID mainAttackerUuid,
                                      UUID defenderUuid,
                                      UUID loserUuid,
                                      boolean draw,
                                      int roundsPlayed,
                                      Map<UUID, DurakPlayerSessionStats> sessionStats,
                                      DurakPauseController pauseController,
                                      DurakBluffManager bluffManager,
                                      DurakMagnifierManager magnifierManager,
                                      boolean lastMatchEpoletsAwarded,
                                      int lastMatchEpoletsLevel,
                                      boolean bluffEnabled,
                                      boolean epoletsEnabled,
                                      int selectedCatalogIndex,
                                      String statusKey,
                                      String statusArg1,
                                      String statusArg2,
                                      int autoContinueTicks,
                                      boolean finalBluffCheckActive,
                                      int finalBluffCheckRemainingTicks,
                                      boolean finalBluffCheckPaused,
                                      boolean canAcceptFinalBluffCheck,
                                      boolean hasAcceptedFinalBluffCheck,
                                      boolean teamMode2v2,
                                      int winningTeamIndex,
                                      String team0Name,
                                      String team1Name) {
        int viewerMatchIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, viewerUuid);
        boolean seatedNow = false;
        for (SeatPlayerInfo seat : humanSeated) {
            if (seat.uuid().equals(viewerUuid)) {
                seatedNow = true;
                break;
            }
        }
        boolean spectator = phase.isInMatch()
                ? (viewerMatchIdx == -1 || matchPlayers.get(viewerMatchIdx).isLeftTable())
                : !seatedNow;

        List<Card> myHand = new ArrayList<>();
        if (viewerMatchIdx != -1 && phase.isInMatch()) {
            DurakPlayerSeatState viewer = matchPlayers.get(viewerMatchIdx);
            if (!viewer.isLeftTable()) {
                myHand.addAll(viewer.getHand());
            }
        }

        List<DurakClientSnapshot.TableSlotView> slotViews = new ArrayList<>(tableSlots.size());
        for (DurakTableSlot slot : tableSlots) {
            slotViews.add(new DurakClientSnapshot.TableSlotView(
                    slot.getAttackCard(), slot.getDefenseCard(), slot.getAttackerUuid()));
        }

        boolean showTurnRoles = phase.isInMatch() && phase != DurakGamePhase.DRAWING && phase != DurakGamePhase.PAUSED;
        List<DurakClientSnapshot.PlayerPublicInfo> publicPlayers = new ArrayList<>(matchPlayers.size());
        for (int i = 0; i < matchPlayers.size(); i++) {
            DurakPlayerSeatState ps = matchPlayers.get(i);
            boolean isBot = DurakBotRegistry.isBotUuid(ps.getUuid());
            boolean isMainAttacker = showTurnRoles && i == mainAttackerIndex;
            boolean isDefender = showTurnRoles && i == defenderIndex;
            boolean passed = phase.isInMatch() && passedPlayers.contains(ps.getUuid());
            DurakPlayerSessionStats st = sessionStats.get(ps.getUuid());
            publicPlayers.add(new DurakClientSnapshot.PlayerPublicInfo(
                    ps.getUuid(),
                    ps.getName(),
                    ps.getHand().size(),
                    ps.getChairSlotIndex(),
                    false,
                    isBot,
                    isMainAttacker,
                    isDefender,
                    passed,
                    ps.isFinished(),
                    ps.isLeftTable(),
                    st != null ? st.getWins() : 0,
                    st != null ? st.getLosses() : 0,
                    st != null ? st.getEpoletLevel() : 0,
                    ps.getTeamIndex()
            ));
        }

        boolean inMatchSeat = viewerMatchIdx != -1 && !matchPlayers.get(viewerMatchIdx).isLeftTable();
        boolean canControl = !DurakBotRegistry.isBotUuid(viewerUuid) && (seatedNow || inMatchSeat);
        int maxPlayersNow = teamMode2v2 ? DurakGameEngine.TEAM_2V2_PLAYERS : DurakGameEngine.MAX_PLAYERS;
        boolean validPlayerCount = !humanSeated.isEmpty()
                && (teamMode2v2
                        ? currentlySeated.size() == DurakGameEngine.TEAM_2V2_PLAYERS
                        : (currentlySeated.size() >= DurakGameEngine.MIN_PLAYERS && currentlySeated.size() <= DurakGameEngine.MAX_PLAYERS));
        boolean canStartGame = phase == DurakGamePhase.LOBBY && canControl && validPlayerCount && selectedCatalogIndex == 0;
        boolean canToggleMode = phase == DurakGamePhase.LOBBY && canControl;
        int maxBotsAllowed = Math.min(DurakGameEngine.MAX_BOTS, Math.max(0, maxPlayersNow - humanSeated.size()));
        boolean canAddBot = (phase == DurakGamePhase.LOBBY || phase == DurakGamePhase.FINISHED) && canControl && botCount < maxBotsAllowed;
        boolean canRemoveBot = (phase == DurakGamePhase.LOBBY || phase == DurakGamePhase.FINISHED) && canControl && botCount > 0;
        boolean canContinueSession = phase == DurakGamePhase.FINISHED && canControl && validPlayerCount;
        boolean canNewGame = canContinueSession;
        boolean canReturnToLobby = phase == DurakGamePhase.FINISHED && canControl;

        boolean canVoteReplaceBot = pauseController.canVoteReplace(phase, viewerUuid, matchPlayers, viewerMatchIdx);
        boolean canAbortPausedMatch = phase == DurakGamePhase.PAUSED && canControl;
        String pausedLeaverName = pauseController.getPausedLeaverNames(matchPlayers);

        boolean canBitoOrPass = false;
        boolean canTake = false;
        boolean canDrawFromDeck = false;
        if (phase.isInMatch() && phase != DurakGamePhase.PAUSED && viewerMatchIdx != -1) {
            DurakPlayerSeatState viewer = matchPlayers.get(viewerMatchIdx);
            if (viewer.isActive()) {
                if ((phase == DurakGamePhase.ATTACKING || phase == DurakGamePhase.TAKING_THROW_IN)
                        && !tableSlots.isEmpty()
                        && DurakMoveValidator.isThrowInEligible(matchPlayers, defenderIndex, viewerMatchIdx, teamMode2v2)
                        && !passedPlayers.contains(viewerUuid)) {
                    canBitoOrPass = true;
                }
                if (phase == DurakGamePhase.DEFENDING
                        && viewerMatchIdx == defenderIndex
                        && DurakMoveValidator.countUndefended(tableSlots) > 0) {
                    canTake = true;
                }
                if (phase == DurakGamePhase.DRAWING && deckSize > 0 && Objects.equals(currentDrawerUuid, viewerUuid)) {
                    canDrawFromDeck = true;
                }
            }
        }

        boolean viewerCanBluff = bluffEnabled && bluffManager.canPlayerBluff(viewerUuid, sessionStats.get(viewerUuid));
        int viewerMagnifierMisses = 0;
        boolean viewerHoldingMagnifier = false;
        if (!spectator && viewerMatchIdx != -1) {
            DurakPlayerSessionStats viewerStats = sessionStats.get(viewerUuid);
            int statMisses = viewerStats != null ? viewerStats.getMagnifierMissesThisGame() : 0;
            int viewerChair = matchPlayers.get(viewerMatchIdx).getChairSlotIndex();
            int viewerSeat = viewerChair >= 0 ? viewerChair : viewerMatchIdx;
            int seatMisses = magnifierManager != null ? magnifierManager.getMissesForSeat(viewerSeat) : 0;
            viewerMagnifierMisses = Math.max(statMisses, seatMisses);
            viewerHoldingMagnifier = magnifierManager != null && magnifierManager.isHolding(viewerUuid);
        }

        return new DurakClientSnapshot(
                phase,
                mode,
                null,
                viewerUuid,
                spectator,
                trumpSuit,
                deckSize == 0 ? null : bottomTrumpCard,
                deckSize,
                discardCount,
                firstBitoHappened,
                maxBoutCards,
                myHand,
                slotViews,
                publicPlayers,
                currentlySeated.size(),
                botCount,
                showTurnRoles ? mainAttackerUuid : null,
                showTurnRoles ? defenderUuid : null,
                currentDrawerUuid,
                loserUuid,
                draw,
                canStartGame,
                canToggleMode,
                canAddBot,
                canRemoveBot,
                canBitoOrPass,
                canTake,
                canDrawFromDeck,
                canContinueSession,
                canNewGame,
                canReturnToLobby,
                roundsPlayed,
                canVoteReplaceBot,
                canAbortPausedMatch,
                pausedLeaverName,
                pauseController.getReplaceVotesHave(),
                pauseController.getReplaceVotesNeeded(matchPlayers),
                lastMatchEpoletsAwarded,
                lastMatchEpoletsLevel,
                viewerCanBluff,
                bluffEnabled,
                epoletsEnabled,
                selectedCatalogIndex,
                statusKey,
                statusArg1,
                statusArg2,
                autoContinueTicks,
                viewerMagnifierMisses,
                DurakGameEngine.MAX_MAGNIFIER_MISSES_PER_GAME,
                viewerHoldingMagnifier,
                finalBluffCheckActive,
                finalBluffCheckRemainingTicks,
                finalBluffCheckPaused,
                canAcceptFinalBluffCheck,
                hasAcceptedFinalBluffCheck,
                teamMode2v2,
                winningTeamIndex,
                team0Name != null ? team0Name : "",
                team1Name != null ? team1Name : ""
        );
    }
}
