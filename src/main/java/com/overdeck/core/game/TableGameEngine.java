package com.overdeck.core.game;

import com.overdeck.core.lobby.SeatPlayerInfo;

import java.util.List;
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
}
