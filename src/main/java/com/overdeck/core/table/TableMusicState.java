package com.overdeck.core.table;

import com.overdeck.core.network.payload.TableMusicControlPayload;
import com.overdeck.core.network.payload.TableMusicSyncPayload;
import net.minecraft.core.BlockPos;

/**
 * Server-side synchronized table music state shared by all games hosted on a table.
 */
public final class TableMusicState {
    private int trackId = 0;
    private int controlRev = 0;
    private String url = "";
    private boolean paused = true;
    private long positionMs = 0L;
    private long anchorMs = 0L;
    private String setBy = "";

    public boolean isPlaying() {
        return !paused;
    }

    public boolean isIdleEmpty() {
        return paused && url.isEmpty() && trackId == 0 && controlRev == 0;
    }

    public long getSyncStamp() {
        return (((long) trackId) << 32) ^ (controlRev & 0xFFFFFFFFL);
    }

    public long getCurrentPositionMs() {
        if (paused) {
            return Math.max(0L, positionMs);
        }
        return Math.max(0L, positionMs + Math.max(0L, System.currentTimeMillis() - anchorMs));
    }

    public boolean pause() {
        if (paused) {
            return false;
        }
        positionMs = getCurrentPositionMs();
        anchorMs = System.currentTimeMillis();
        paused = true;
        controlRev++;
        return true;
    }

    public void applySetMusic(String normalizedUrl, String playerName) {
        trackId++;
        controlRev = 0;
        url = normalizedUrl;
        paused = false;
        positionMs = 0L;
        anchorMs = System.currentTimeMillis();
        setBy = normalizedUrl.isEmpty() ? "" : playerName;
    }

    public void stop() {
        url = "";
        setBy = "";
        paused = true;
        positionMs = 0L;
        anchorMs = 0L;
        trackId++;
        controlRev = 0;
    }

    public void applyControl(TableMusicControlPayload.ControlAction action, long valueMs) {
        if (action == TableMusicControlPayload.ControlAction.SET_VOLUME) {
            // Volume is strictly client-local and ignored by the server.
            return;
        }
        if (action == TableMusicControlPayload.ControlAction.STOP) {
            stop();
            return;
        }
        long now = System.currentTimeMillis();
        long currentPos = getCurrentPositionMs();
        long reportedPos = valueMs > 0L ? valueMs : currentPos;
        switch (action) {
            case TOGGLE_PAUSE -> {
                positionMs = reportedPos;
                paused = !paused;
            }
            case PAUSE -> {
                positionMs = reportedPos;
                paused = true;
            }
            case RESUME -> {
                positionMs = reportedPos;
                paused = false;
            }
            case SEEK -> positionMs = Math.max(0L, valueMs);
            case SEEK_DELTA -> positionMs = Math.max(0L, currentPos + valueMs);
            case SET_VOLUME, STOP -> {
            }
        }
        anchorMs = now;
        controlRev++;
    }

    public TableMusicSyncPayload toSyncPayload(BlockPos tablePos) {
        return new TableMusicSyncPayload(
                tablePos,
                trackId,
                controlRev,
                url,
                paused,
                getCurrentPositionMs(),
                setBy
        );
    }
}
