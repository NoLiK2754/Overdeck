package com.durakmod.core.table;

import com.durakmod.core.network.payload.TableMusicControlPayload;
import com.durakmod.core.network.payload.TableMusicSyncPayload;
import net.minecraft.core.BlockPos;

/**
 * Server-side synchronized table music state shared by all games hosted on a table.
 */
public final class TableMusicState {
    private int trackId = 0;
    private int controlRev = 0;
    private int volumeRev = 0;
    private String url = "";
    private boolean paused = true;
    private long positionMs = 0L;
    private long anchorMs = 0L;
    private String setBy = "";
    private float volume = 0.45F;

    public float getVolume() {
        return volume;
    }

    public boolean isPlaying() {
        return !paused;
    }

    public long getSyncStamp() {
        return (((long) trackId) << 40) ^ (((long) (controlRev & 0xFFFFF)) << 20) ^ (volumeRev & 0xFFFFFL);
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
        paused = normalizedUrl.isEmpty();
        positionMs = 0L;
        anchorMs = normalizedUrl.isEmpty() ? 0L : System.currentTimeMillis();
        setBy = normalizedUrl.isEmpty() ? "" : playerName;
    }

    public void applyControl(TableMusicControlPayload.ControlAction action, long valueMs) {
        if (action == TableMusicControlPayload.ControlAction.SET_VOLUME) {
            float v = Float.isFinite(valueMs / 1000.0F) ? Math.max(0.0F, Math.min(1.0F, valueMs / 1000.0F)) : 0.45F;
            volume = v;
            volumeRev++;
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
            case SET_VOLUME -> {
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
                setBy,
                volume
        );
    }
}
