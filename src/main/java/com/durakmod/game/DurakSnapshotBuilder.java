package com.durakmod.game;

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

    static ClientGameSnapshot build(UUID viewerUuid,
                                      GamePhase phase,
                                      GameMode mode,
                                      UUID hostUuid,
                                      List<SeatPlayerInfo> humanSeated,
                                      List<SeatPlayerInfo> currentlySeated,
                                      int botCount,
                                      List<PlayerSeatState> matchPlayers,
                                      Suit trumpSuit,
                                      Card bottomTrumpCard,
                                      int deckSize,
                                      int discardCount,
                                      boolean firstBitoHappened,
                                      int maxBoutCards,
                                      List<TableSlot> tableSlots,
                                      int mainAttackerIndex,
                                      int defenderIndex,
                                      Set<UUID> passedPlayers,
                                      UUID currentDrawerUuid,
                                      UUID mainAttackerUuid,
                                      UUID defenderUuid,
                                      UUID loserUuid,
                                      boolean draw,
                                      int roundsPlayed,
                                      Map<UUID, PlayerSessionStats> sessionStats,
                                      DurakPauseController pauseController,
                                      DurakBluffManager bluffManager,
                                      boolean lastMatchEpoletsAwarded,
                                      int lastMatchEpoletsLevel,
                                      String statusKey,
                                      String statusArg1,
                                      String statusArg2) {
        int viewerMatchIdx = DurakMoveValidator.findPlayerIndex(matchPlayers, viewerUuid);
        boolean seatedNow = humanSeated.stream().anyMatch(p -> p.uuid().equals(viewerUuid));
        boolean spectator = phase.isInMatch()
                ? (viewerMatchIdx == -1 || matchPlayers.get(viewerMatchIdx).isLeftTable())
                : !seatedNow;

        List<Card> mySortedHand = new ArrayList<>();
        if (viewerMatchIdx != -1 && phase.isInMatch()) {
            PlayerSeatState viewer = matchPlayers.get(viewerMatchIdx);
            if (!viewer.isLeftTable()) {
                mySortedHand.addAll(viewer.getHand());
                mySortedHand.sort(Card.handDisplayComparator(trumpSuit));
            }
        }

        List<ClientGameSnapshot.TableSlotView> slotViews = new ArrayList<>(tableSlots.size());
        for (TableSlot slot : tableSlots) {
            slotViews.add(new ClientGameSnapshot.TableSlotView(slot.getAttackCard(), slot.getDefenseCard()));
        }

        boolean showTurnRoles = phase.isInMatch() && phase != GamePhase.DRAWING && phase != GamePhase.PAUSED;
        List<ClientGameSnapshot.PlayerPublicInfo> publicPlayers = new ArrayList<>(matchPlayers.size());
        for (int i = 0; i < matchPlayers.size(); i++) {
            PlayerSeatState ps = matchPlayers.get(i);
            boolean isBot = DurakBotRegistry.isBotUuid(ps.getUuid());
            boolean isMainAttacker = showTurnRoles && i == mainAttackerIndex;
            boolean isDefender = showTurnRoles && i == defenderIndex;
            boolean passed = phase.isInMatch() && passedPlayers.contains(ps.getUuid());
            PlayerSessionStats st = sessionStats.get(ps.getUuid());
            publicPlayers.add(new ClientGameSnapshot.PlayerPublicInfo(
                    ps.getUuid(),
                    ps.getName(),
                    ps.getHand().size(),
                    false,
                    isBot,
                    isMainAttacker,
                    isDefender,
                    passed,
                    ps.isFinished(),
                    ps.isLeftTable(),
                    st != null ? st.getWins() : 0,
                    st != null ? st.getLosses() : 0,
                    st != null ? st.getEpoletLevel() : 0
            ));
        }

        boolean inMatchSeat = viewerMatchIdx != -1 && !matchPlayers.get(viewerMatchIdx).isLeftTable();
        boolean canControl = !DurakBotRegistry.isBotUuid(viewerUuid) && (seatedNow || inMatchSeat);
        boolean validPlayerCount = currentlySeated.size() >= DurakGameEngine.MIN_PLAYERS
                && currentlySeated.size() <= DurakGameEngine.MAX_PLAYERS;
        boolean canStartGame = phase == GamePhase.LOBBY && canControl && validPlayerCount;
        boolean canToggleMode = phase == GamePhase.LOBBY && canControl;
        int maxBotsAllowed = Math.min(DurakGameEngine.MAX_BOTS, Math.max(0, DurakGameEngine.MAX_PLAYERS - humanSeated.size()));
        boolean canAddBot = (phase == GamePhase.LOBBY || phase == GamePhase.FINISHED) && canControl && botCount < maxBotsAllowed;
        boolean canRemoveBot = (phase == GamePhase.LOBBY || phase == GamePhase.FINISHED) && canControl && botCount > 0;
        boolean canContinueSession = phase == GamePhase.FINISHED && canControl && validPlayerCount;
        boolean canNewGame = canContinueSession;
        boolean canReturnToLobby = phase == GamePhase.FINISHED && (canControl || humanSeated.isEmpty());

        boolean canVoteReplaceBot = pauseController.canVoteReplace(phase, viewerUuid, matchPlayers, viewerMatchIdx);
        boolean canAbortPausedMatch = phase == GamePhase.PAUSED && (canControl || humanSeated.isEmpty());
        String pausedLeaverName = pauseController.getPausedLeaverNames(matchPlayers);

        boolean canBitoOrPass = false;
        boolean canTake = false;
        boolean canDrawFromDeck = false;
        if (phase.isInMatch() && phase != GamePhase.PAUSED && viewerMatchIdx != -1) {
            PlayerSeatState viewer = matchPlayers.get(viewerMatchIdx);
            if (viewer.isActive()) {
                if ((phase == GamePhase.ATTACKING || phase == GamePhase.TAKING_THROW_IN)
                        && !tableSlots.isEmpty()
                        && viewerMatchIdx != defenderIndex
                        && !passedPlayers.contains(viewerUuid)) {
                    canBitoOrPass = true;
                }
                if (phase == GamePhase.DEFENDING
                        && viewerMatchIdx == defenderIndex
                        && DurakMoveValidator.countUndefended(tableSlots) > 0) {
                    canTake = true;
                }
                if (phase == GamePhase.DRAWING && deckSize > 0 && Objects.equals(currentDrawerUuid, viewerUuid)) {
                    canDrawFromDeck = true;
                }
            }
        }

        boolean viewerCanBluff = bluffManager.canDefenderBluff(viewerUuid, sessionStats.get(viewerUuid));

        return new ClientGameSnapshot(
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
                mySortedHand,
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
                statusKey,
                statusArg1,
                statusArg2
        );
    }
}
