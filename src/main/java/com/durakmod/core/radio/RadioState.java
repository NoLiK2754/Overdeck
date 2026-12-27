package com.durakmod.core.radio;

import com.durakmod.core.network.payload.RadioControlPayload;
import com.durakmod.core.network.payload.RadioSyncPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Server-side synchronized state for a standalone {@link RadioBlockEntity}.
 */
public final class RadioState {
    public static final float DEFAULT_VOLUME = 0.10F;
    public static final int DEFAULT_RADIUS = 16;
    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = 32;

    private int trackId = 0;
    private int controlRev = 0;
    private int volumeRev = 0;
    private int radiusRev = 0;
    private String url = "";
    private boolean paused = true;
    private long positionMs = 0L;
    private long anchorMs = 0L;
    private String setBy = "";
    private float volume = DEFAULT_VOLUME;
    private int radius = DEFAULT_RADIUS;

    public boolean isPlaying() {
        return !paused && !url.isEmpty();
    }

    public String getUrl() {
        return url;
    }

    public float getVolume() {
        return volume;
    }

    public int getRadius() {
        return radius;
    }

    public long getCurrentPositionMs() {
        if (paused) {
            return Math.max(0L, positionMs);
        }
        return Math.max(0L, positionMs + Math.max(0L, System.currentTimeMillis() - anchorMs));
    }

    public long getSyncStamp() {
        return (((long) trackId) << 44)
                ^ (((long) (controlRev & 0xFFFF)) << 28)
                ^ (((long) (volumeRev & 0x3FFF)) << 14)
                ^ (radiusRev & 0x3FFFL);
    }

    public void applySetMusic(String normalizedUrl, String playerName) {
        if (normalizedUrl == null || normalizedUrl.isEmpty()) {
            stop();
            return;
        }
        trackId++;
        controlRev = 0;
        url = normalizedUrl;
        paused = false;
        positionMs = 0L;
        anchorMs = System.currentTimeMillis();
        setBy = playerName == null ? "" : playerName;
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

    public void applyControl(RadioControlPayload.Action action, long value) {
        if (action == RadioControlPayload.Action.SET_VOLUME) {
            float v = value / 1000.0F;
            volume = Float.isFinite(v) ? Math.max(0.0F, Math.min(1.0F, v)) : DEFAULT_VOLUME;
            volumeRev++;
            return;
        }
        if (action == RadioControlPayload.Action.SET_RADIUS) {
            radius = (int) Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, value));
            radiusRev++;
            return;
        }
        if (action == RadioControlPayload.Action.STOP) {
            stop();
            return;
        }

        long now = System.currentTimeMillis();
        long currentPos = getCurrentPositionMs();
        long reportedPos = value > 0L ? value : currentPos;
        switch (action) {
            case TOGGLE_PAUSE -> {
                if (url.isEmpty()) {
                    return;
                }
                positionMs = reportedPos;
                paused = !paused;
            }
            case PAUSE -> {
                positionMs = reportedPos;
                paused = true;
            }
            case RESUME -> {
                if (url.isEmpty()) {
                    return;
                }
                positionMs = reportedPos;
                paused = false;
            }
            case SEEK -> positionMs = Math.max(0L, value);
            case SEEK_DELTA -> positionMs = Math.max(0L, currentPos + value);
            default -> {
            }
        }
        anchorMs = now;
        controlRev++;
    }

    public void saveToTag(CompoundTag tag) {
        tag.putString("Url", url);
        tag.putFloat("Volume", volume);
        tag.putInt("Radius", radius);
    }

    public void loadFromTag(CompoundTag tag) {
        url = tag.contains("Url", Tag.TAG_STRING) ? tag.getString("Url") : "";
        if (tag.contains("Volume", Tag.TAG_FLOAT)) {
            float v = tag.getFloat("Volume");
            volume = Float.isFinite(v) ? Math.max(0.0F, Math.min(1.0F, v)) : DEFAULT_VOLUME;
        } else {
            volume = DEFAULT_VOLUME;
        }
        if (tag.contains("Radius", Tag.TAG_INT)) {
            radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, tag.getInt("Radius")));
        } else {
            radius = DEFAULT_RADIUS;
        }
        // Always load paused on world load so radios never auto-consume slots unexpectedly
        paused = true;
        positionMs = 0L;
        anchorMs = 0L;
    }

    public RadioSyncPayload toSyncPayload(BlockPos pos, boolean removed) {
        return new RadioSyncPayload(
                pos,
                trackId,
                controlRev,
                url,
                paused,
                getCurrentPositionMs(),
                setBy,
                volume,
                radius,
                removed
        );
    }
}
