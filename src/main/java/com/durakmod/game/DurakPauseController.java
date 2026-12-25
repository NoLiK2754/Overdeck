package com.durakmod.game;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Manages mid-match player departures, pause state, leaver return, and majority bot-substitution voting.
 */
final class DurakPauseController {
    enum LeaveOutcome {
        IGNORED,
        PAUSED,
        ALL_HUMANS_LEFT
    }

    record SubstitutionResult(GamePhase resumedPhase, UUID updatedLastLoserUuid) {
    }

    private GamePhase phaseBeforePause = null;
    private final Set<UUID> pausedLeaverUuids = new LinkedHashSet<>();
    private final Set<UUID> replaceVotes = new HashSet<>();
    private int subBotCounter = 0;

    void resetMatchPauseState() {
        phaseBeforePause = null;
        pausedLeaverUuids.clear();
        replaceVotes.clear();
    }

    boolean handlePlayerReturned(UUID uuid, PlayerSeatState ps) {
        if (ps.isLeftTable() && pausedLeaverUuids.remove(uuid)) {
            ps.setLeftTable(false);
            return true;
        }
        return false;
    }

    GamePhase tryResumeIfAllReturned(GamePhase currentPhase) {
        if (currentPhase == GamePhase.PAUSED && pausedLeaverUuids.isEmpty() && phaseBeforePause != null) {
            GamePhase resumed = phaseBeforePause;
            phaseBeforePause = null;
            replaceVotes.clear();
            return resumed;
        }
        return null;
    }

    LeaveOutcome onPlayerLeft(UUID leftUuid, List<PlayerSeatState> players, GamePhase currentPhase) {
        int leftIdx = DurakMoveValidator.findPlayerIndex(players, leftUuid);
        if (leftIdx == -1) {
            return LeaveOutcome.IGNORED;
        }
        PlayerSeatState leaver = players.get(leftIdx);
        if (leaver.isLeftTable()) {
            return LeaveOutcome.IGNORED;
        }

        leaver.setLeftTable(true);
        pausedLeaverUuids.add(leftUuid);

        if (countPresentHumans(players) == 0) {
            resetMatchPauseState();
            return LeaveOutcome.ALL_HUMANS_LEFT;
        }

        if (currentPhase != GamePhase.PAUSED) {
            phaseBeforePause = currentPhase;
            replaceVotes.clear();
        }
        return LeaveOutcome.PAUSED;
    }

    int countPresentHumans(List<PlayerSeatState> players) {
        int count = 0;
        for (PlayerSeatState ps : players) {
            if (!DurakBotRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                count++;
            }
        }
        return count;
    }

    int getReplaceVotesNeeded(List<PlayerSeatState> players) {
        int humans = countPresentHumans(players);
        return humans <= 0 ? 1 : (humans / 2) + 1;
    }

    int getReplaceVotesHave() {
        return replaceVotes.size();
    }

    boolean hasVoted(UUID uuid) {
        return replaceVotes.contains(uuid);
    }

    boolean hasPausedLeavers() {
        return !pausedLeaverUuids.isEmpty();
    }

    String getPausedLeaverNames(List<PlayerSeatState> players) {
        if (pausedLeaverUuids.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (UUID lid : pausedLeaverUuids) {
            PlayerSeatState lp = DurakMoveValidator.findPlayer(players, lid);
            if (lp != null) {
                names.add(lp.getName());
            }
        }
        return String.join(", ", names);
    }

    boolean canVoteReplace(GamePhase phase, UUID voterUuid, List<PlayerSeatState> players, int voterIdx) {
        return phase == GamePhase.PAUSED
                && !DurakBotRegistry.isBotUuid(voterUuid)
                && voterIdx != -1
                && !players.get(voterIdx).isLeftTable()
                && !replaceVotes.contains(voterUuid);
    }

    boolean recordVoteAndCheckReady(UUID voterUuid, List<PlayerSeatState> players) {
        replaceVotes.add(voterUuid);
        return replaceVotes.size() >= getReplaceVotesNeeded(players);
    }

    SubstitutionResult substituteLeaversWithBots(List<PlayerSeatState> matchPlayers,
                                                 LinkedHashSet<UUID> boutAttackerOrder,
                                                 Set<UUID> passedPlayers,
                                                 DurakDrawManager drawManager,
                                                 UUID lastLoserUuid) {
        UUID updatedLastLoser = lastLoserUuid;
        for (UUID leaverId : new ArrayList<>(pausedLeaverUuids)) {
            int idx = DurakMoveValidator.findPlayerIndex(matchPlayers, leaverId);
            if (idx == -1) {
                continue;
            }
            PlayerSeatState oldPlayer = matchPlayers.get(idx);
            UUID botId = DurakBotRegistry.getSubBotUuid(subBotCounter);
            subBotCounter++;
            String botName = DurakBotRegistry.formatSubBotName(oldPlayer.getName());
            PlayerSeatState botReplacement = new PlayerSeatState(botId, botName);
            botReplacement.getHand().addAll(oldPlayer.getHand());
            botReplacement.setFinished(oldPlayer.isFinished());
            botReplacement.setLeftTable(false);
            matchPlayers.set(idx, botReplacement);

            if (boutAttackerOrder.contains(leaverId)) {
                List<UUID> remapped = new ArrayList<>();
                for (UUID u : boutAttackerOrder) {
                    remapped.add(u.equals(leaverId) ? botId : u);
                }
                boutAttackerOrder.clear();
                boutAttackerOrder.addAll(remapped);
            }
            if (passedPlayers.remove(leaverId)) {
                passedPlayers.add(botId);
            }
            drawManager.remapUuid(leaverId, botId);
            if (Objects.equals(updatedLastLoser, leaverId)) {
                updatedLastLoser = botId;
            }
        }
        pausedLeaverUuids.clear();
        replaceVotes.clear();
        GamePhase resumed = phaseBeforePause != null ? phaseBeforePause : GamePhase.ATTACKING;
        phaseBeforePause = null;
        return new SubstitutionResult(resumed, updatedLastLoser);
    }
}
