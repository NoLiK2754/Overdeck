package com.overdeck.core.game;

import com.overdeck.core.betting.BettingRuleProfile;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableMatchOutcome;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamRuleProfile;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure Java, server-authoritative game engine contract hosted by a table BlockEntity.
 * Implementations MUST NOT import any Minecraft or NeoForge classes.
 */
public interface TableGameEngine {
    int AUTO_CONTINUE_TICKS = 100;

    int getMinPlayers();

    int getMaxPlayers();

    boolean isInMatch();

    default boolean isFinished() {
        return false;
    }

    default boolean isLobby() {
        return !isInMatch() && !isFinished();
    }

    default int getAutoContinueTicks() {
        return 0;
    }

    default void setAutoContinueTicks(int ticks) {
    }

    default boolean autoContinueNextRound() {
        return false;
    }

    default boolean forceReturnToLobby() {
        return false;
    }

    boolean syncSeatedPlayers(List<SeatPlayerInfo> seatedClockwise);

    boolean notifyPlayerLeft(UUID playerUuid);

    boolean canControlTable(UUID actorUuid);

    boolean hasPendingBotMove();

    boolean tickBotStep();

    default boolean tickEngine() {
        return false;
    }

    /**
     * Returns {@code true} when only open 2D HUD viewers need a snapshot refresh (e.g. countdown tick)
     * without triggering a chunk-wide 3D {@code sendBlockUpdated} NBT broadcast.
     */
    default boolean consumeViewerOnlySyncNeeded() {
        return false;
    }

    /**
     * Drains high-frequency transient 3D visual events (such as remote cursor positions) to be
     * broadcast to nearby players without triggering full block-entity NBT syncs.
     */
    default List<TableGameEvent> drainPendingVisualEvents() {
        return List.of();
    }

    int getBotActionDelayTicks();

    boolean handleAction(UUID actorUuid, TableGameAction action);

    List<TableGameEvent> drainPendingEvents();

    boolean consumePersistenceDirty();

    TableGameSnapshot buildSnapshotFor(UUID viewerUuid);

    default int getLobbyBotCount() {
        return 0;
    }

    default void setLobbyBotCount(int count) {
    }

    default boolean selectPreviewCatalogIndex(UUID actorUuid, int index) {
        return false;
    }

    default int getSeatIndexForPlayer(UUID playerUuid) {
        return -1;
    }

    default int getHandSizeForPlayer(UUID playerUuid) {
        return 0;
    }

    default int consumeLastShuffledSeatIndex() {
        return -1;
    }

    default boolean consumeDeckShuffleTrigger() {
        return false;
    }

    default boolean replaceBotWithPlayer(int seatIndex, UUID playerUuid, String playerName) {
        return false;
    }

    default boolean relocatePlayerSeat(UUID playerUuid, int newChairSlotIndex) {
        return false;
    }

    // ---- Optional betting integration hooks (implemented by each game engine) ----

    default BettingRuleProfile getBettingProfile(TableBettingConfig config) {
        return BettingRuleProfile.DEFAULT;
    }

    default Optional<TableMatchOutcome> getMatchOutcome() {
        return Optional.empty();
    }

    /**
     * Drains UUIDs of participants who triggered an in-match dynamic penalty since the last tick
     * (e.g., passing in Devyatka, missing a query in Chest).
     */
    default List<UUID> drainPendingBettingPenaltyActors() {
        return List.of();
    }

    /**
     * Returns the current live match multiplier (>= 1) for HUD display (e.g., 2 when Kozel eggs occur).
     */
    default int getLiveBettingMultiplier() {
        return 1;
    }

    default String getLiveBettingMultiplierReasonKey() {
        return "";
    }

    /**
     * Returns true if the given action attempts to start a new match from the lobby.
     */
    default boolean isStartMatchAction(TableGameAction action) {
        return false;
    }

    /**
     * Returns ordered UUIDs of all participants (humans + bots) who will play if a match starts now,
     * or who are currently in the active match.
     */
    default List<UUID> getBettingParticipantUuids() {
        return List.of();
    }

    // ---- Optional shared team integration hooks (implemented by team-based games) ----

    default TeamRuleProfile getTeamRuleProfile() {
        return TeamRuleProfile.NONE;
    }

    default void applyLobbyTeams(TableTeamSnapshot teamSnapshot) {
    }

    /**
     * Returns the current lobby participant roster (humans + bots) with their planned chair slots,
     * used by the table to keep registry bot seats and team-start reseating in sync.
     */
    default List<SeatPlayerInfo> getLobbyParticipants() {
        return List.of();
    }
}
