package com.overdeck.games.durak.engine;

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

    record SeatSubstitution(int seatIndex, UUID oldUuid, UUID newBotUuid) {
    }

    record SubstitutionResult(DurakGamePhase resumedPhase, UUID updatedLastLoserUuid, List<SeatSubstitution> substitutions) {
    }

    private DurakGamePhase phaseBeforePause = null;
    private final Set<UUID> pausedLeaverUuids = new LinkedHashSet<>();
    private final Set<UUID> replaceVotes = new HashSet<>();
    private int subBotCounter = 0;

    void resetMatchPauseState() {
        phaseBeforePause = null;
        pausedLeaverUuids.clear();
        replaceVotes.clear();
    }

    boolean handlePlayerReturned(UUID uuid, DurakPlayerSeatState ps) {
        if (ps.isLeftTable() && pausedLeaverUuids.remove(uuid)) {
            ps.setLeftTable(false);
            return true;
        }
        return false;
    }

    DurakGamePhase tryResumeIfAllReturned(DurakGamePhase currentPhase) {
        if (currentPhase == DurakGamePhase.PAUSED && pausedLeaverUuids.isEmpty() && phaseBeforePause != null) {
            DurakGamePhase resumed = phaseBeforePause;
            phaseBeforePause = null;
            replaceVotes.clear();
            return resumed;
        }
        return null;
    }

    LeaveOutcome onPlayerLeft(UUID leftUuid, List<DurakPlayerSeatState> players, DurakGamePhase currentPhase) {
        int leftIdx = DurakMoveValidator.findPlayerIndex(players, leftUuid);
        if (leftIdx == -1) {
            return LeaveOutcome.IGNORED;
        }
        DurakPlayerSeatState leaver = players.get(leftIdx);
        if (leaver.isLeftTable()) {
            return LeaveOutcome.IGNORED;
        }

        leaver.setLeftTable(true);
        pausedLeaverUuids.add(leftUuid);

        if (countPresentHumans(players) == 0) {
            int totalHumans = 0;
            int totalBots = 0;
            for (DurakPlayerSeatState ps : players) {
                if (DurakBotRegistry.isBotUuid(ps.getUuid())) {
                    totalBots++;
                } else {
                    totalHumans++;
                }
            }
            if (totalHumans == 1 && totalBots > 0) {
                if (currentPhase != DurakGamePhase.PAUSED) {
                    phaseBeforePause = currentPhase;
                    replaceVotes.clear();
                }
                return LeaveOutcome.PAUSED;
            }
            resetMatchPauseState();
            return LeaveOutcome.ALL_HUMANS_LEFT;
        }

        if (currentPhase != DurakGamePhase.PAUSED) {
            phaseBeforePause = currentPhase;
            replaceVotes.clear();
        }
        return LeaveOutcome.PAUSED;
    }

    int countPresentHumans(List<DurakPlayerSeatState> players) {
        int count = 0;
        for (DurakPlayerSeatState ps : players) {
            if (!DurakBotRegistry.isBotUuid(ps.getUuid()) && !ps.isLeftTable()) {
                count++;
            }
        }
        return count;
    }

    int getReplaceVotesNeeded(List<DurakPlayerSeatState> players) {
        return com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(countPresentHumans(players));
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

    String getPausedLeaverNames(List<DurakPlayerSeatState> players) {
        if (pausedLeaverUuids.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (UUID lid : pausedLeaverUuids) {
            DurakPlayerSeatState lp = DurakMoveValidator.findPlayer(players, lid);
            if (lp != null) {
                names.add(lp.getName());
            }
        }
        return String.join(", ", names);
    }

    boolean canVoteReplace(DurakGamePhase phase, UUID voterUuid, List<DurakPlayerSeatState> players, int voterIdx) {
        return phase == DurakGamePhase.PAUSED
                && !DurakBotRegistry.isBotUuid(voterUuid)
                && voterIdx != -1
                && !players.get(voterIdx).isLeftTable()
                && !replaceVotes.contains(voterUuid);
    }

    boolean recordVoteAndCheckReady(UUID voterUuid, List<DurakPlayerSeatState> players) {
        replaceVotes.add(voterUuid);
        return replaceVotes.size() >= getReplaceVotesNeeded(players);
    }

    SubstitutionResult substituteLeaversWithBots(List<DurakPlayerSeatState> matchPlayers,
                                                 List<DurakTableSlot> tableSlots,
                                                 LinkedHashSet<UUID> boutAttackerOrder,
                                                 Set<UUID> passedPlayers,
                                                 DurakDrawManager drawManager,
                                                 UUID lastLoserUuid) {
        UUID updatedLastLoser = lastLoserUuid;
        List<SeatSubstitution> substitutions = new ArrayList<>();
        for (UUID leaverId : new ArrayList<>(pausedLeaverUuids)) {
            int idx = DurakMoveValidator.findPlayerIndex(matchPlayers, leaverId);
            if (idx == -1) {
                continue;
            }
            DurakPlayerSeatState oldPlayer = matchPlayers.get(idx);
            int seatIndex = oldPlayer.getChairSlotIndex() >= 0 ? oldPlayer.getChairSlotIndex() : idx;
            UUID botId = DurakBotRegistry.getSubBotUuid(subBotCounter);
            subBotCounter++;
            String botName = DurakBotRegistry.formatSubBotName(oldPlayer.getName());
            DurakPlayerSeatState botReplacement = new DurakPlayerSeatState(botId, botName, oldPlayer.getChairSlotIndex());
            botReplacement.getHand().addAll(oldPlayer.getHand());
            botReplacement.setFinished(oldPlayer.isFinished());
            botReplacement.setLeftTable(false);
            botReplacement.setTeamIndex(oldPlayer.getTeamIndex());
            matchPlayers.set(idx, botReplacement);
            substitutions.add(new SeatSubstitution(seatIndex, leaverId, botId));

            if (tableSlots != null) {
                for (DurakTableSlot slot : tableSlots) {
                    slot.remapAttackerUuid(leaverId, botId);
                }
            }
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
        DurakGamePhase resumed = phaseBeforePause != null ? phaseBeforePause : DurakGamePhase.ATTACKING;
        phaseBeforePause = null;
        return new SubstitutionResult(resumed, updatedLastLoser, List.copyOf(substitutions));
    }
}
