package com.overdeck.core.client.radio;

import com.overdeck.core.client.OverdeckClientConfig;
import com.overdeck.core.client.audio.YoutubeMusicPlayer;
import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.overdeck.core.network.payload.RadioSyncPayload;
import com.overdeck.core.radio.RadioState;
import com.overdeck.core.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * Client-side manager for independent standalone {@code overdeck:radio} blocks.
 * Each radio block gets its own {@link YoutubeMusicPlayer.Instance} with constant volume inside its configured radius.
 */
public final class StandaloneRadioManager {
    private static final Map<BlockPos, Entry> ENTRIES = new HashMap<>();
    private static final Map<BlockPos, Float> LOCAL_VOLUMES = new HashMap<>();

    private StandaloneRadioManager() {
    }

    public static final class Entry {
        final YoutubeMusicPlayer.Instance player = new YoutubeMusicPlayer.Instance();
        int trackId = -1;
        int controlRev = -1;
        String url = "";
        boolean paused = true;
        long positionMs = 0L;
        long syncedAtWallMs = 0L;
        boolean deferredLoad = false;
        int silentTicks = 0;
        String setByName = "";
        int radius = RadioState.DEFAULT_RADIUS;
        long pendingSeekTargetMs = -1L;
        long pendingSeekSetAtMs = 0L;
        long pendingSeekUntilMs = 0L;
        int inFlightSeekBaselineRev = -1;
        long inFlightSeekUntilMs = 0L;
        float lastAppliedVolume = -1.0F;
        boolean limitRejected = false;
    }

    @Nullable
    private static Entry getEntry(BlockPos pos) {
        return pos == null ? null : ENTRIES.get(pos);
    }

    private static Entry getOrCreateEntry(BlockPos pos) {
        return ENTRIES.computeIfAbsent(pos.immutable(), p -> new Entry());
    }

    public static String getUrl(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.url : "";
    }

    public static String getSetBy(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.setByName : "";
    }

    public static float getVolume(BlockPos pos) {
        if (pos == null) {
            return RadioState.DEFAULT_VOLUME;
        }
        return LOCAL_VOLUMES.getOrDefault(pos, RadioState.DEFAULT_VOLUME);
    }

    public static int getRadius(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.radius : RadioState.DEFAULT_RADIUS;
    }

    public static void setLocalVolume(BlockPos pos, float volume) {
        if (pos == null) {
            return;
        }
        float clamped = Mth.clamp(volume, 0.0F, 1.0F);
        LOCAL_VOLUMES.put(pos.immutable(), clamped);
        Entry e = getEntry(pos);
        if (e != null) {
            updateVolume(pos, e, true);
        }
    }

    public static void setLocalRadius(BlockPos pos, int radius) {
        Entry e = getOrCreateEntry(pos);
        e.radius = Mth.clamp(radius, RadioState.MIN_RADIUS, RadioState.MAX_RADIUS);
        updateVolume(pos, e, true);
    }

    public static boolean hasTrack(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null && !e.url.isEmpty();
    }

    public static boolean isPaused(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e == null || e.url.isEmpty()) {
            return true;
        }
        YoutubeMusicPlayer.Status st = e.player.getStatus();
        if (st == YoutubeMusicPlayer.Status.ERROR) {
            return true;
        }
        return e.paused || st == YoutubeMusicPlayer.Status.PAUSED;
    }

    public static YoutubeMusicPlayer.Status getStatus(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.player.getStatus() : YoutubeMusicPlayer.Status.IDLE;
    }

    public static String getTitle(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.player.getCurrentTitle() : "";
    }

    public static String getActiveEngineId(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.player.getActiveEngineId() : "";
    }

    public static int getAttempt(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.player.getAttemptNumber() : 0;
    }

    public static AudioErrorClassifier.ErrorKind getErrorKind(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null ? e.player.getErrorKind() : AudioErrorClassifier.ErrorKind.NONE;
    }

    public static boolean isErrorVisible(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null && e.player.isErrorVisible();
    }

    public static boolean isLoading(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e == null || e.url.isEmpty() || e.paused || !YoutubeMusicPlayer.isBackendAvailable()) {
            return false;
        }
        YoutubeMusicPlayer.Status st = e.player.getStatus();
        if (st == YoutubeMusicPlayer.Status.ERROR) {
            return false;
        }
        if (st == YoutubeMusicPlayer.Status.LOADING
                || st == YoutubeMusicPlayer.Status.RETRYING
                || st == YoutubeMusicPlayer.Status.IDLE) {
            return true;
        }
        return e.player.getDurationMs() <= 0L && !e.player.isLive();
    }

    public static boolean isTrackReady(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e == null || e.url.isEmpty() || !YoutubeMusicPlayer.isBackendAvailable()) {
            return false;
        }
        YoutubeMusicPlayer.Status st = e.player.getStatus();
        return (st == YoutubeMusicPlayer.Status.PLAYING || st == YoutubeMusicPlayer.Status.PAUSED)
                && (e.player.getDurationMs() > 0L || e.player.isLive());
    }

    public static boolean canSeek(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null && isTrackReady(pos) && e.player.canSeek() && e.player.getDurationMs() > 0L;
    }

    public static boolean isLive(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null && !e.url.isEmpty() && e.player.isPlayerAlive() && e.player.isLive();
    }

    public static void notifyOptimisticSeek(BlockPos pos, long targetMs) {
        Entry e = getEntry(pos);
        if (e != null) {
            long now = System.currentTimeMillis();
            e.pendingSeekTargetMs = Math.max(0L, targetMs);
            e.pendingSeekSetAtMs = now;
            e.pendingSeekUntilMs = now + 4000L;
            e.inFlightSeekBaselineRev = e.controlRev;
            e.inFlightSeekUntilMs = now + 1500L;
        }
    }

    public static long getDisplayTimeMs(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e == null) {
            return 0L;
        }
        long now = System.currentTimeMillis();
        if (!isTrackReady(pos)) {
            if (e.pendingSeekTargetMs >= 0L && now < e.pendingSeekUntilMs) {
                return e.pendingSeekTargetMs;
            }
            return Math.max(0L, e.positionMs);
        }
        long duration = getDisplayDurationMs(pos);
        long realTime = e.player.getTimeMs();
        if (e.pendingSeekTargetMs >= 0L && now < e.pendingSeekUntilMs) {
            if ((now - e.pendingSeekSetAtMs) >= 250L && Math.abs(realTime - e.pendingSeekTargetMs) < 1200L) {
                e.pendingSeekTargetMs = -1L;
            } else {
                return duration > 0L ? Math.min(e.pendingSeekTargetMs, duration) : e.pendingSeekTargetMs;
            }
        }
        return duration > 0L ? Math.max(0L, Math.min(realTime, duration)) : Math.max(0L, realTime);
    }

    public static long getDisplayDurationMs(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e == null || e.player.getStatus() == YoutubeMusicPlayer.Status.ERROR) {
            return 0L;
        }
        return e.player.getDurationMs();
    }

    public static void notifyLimitRejected(BlockPos pos) {
        if (pos == null) {
            return;
        }
        Entry e = getOrCreateEntry(pos);
        e.limitRejected = true;
    }

    public static boolean isLimitRejected(BlockPos pos) {
        Entry e = getEntry(pos);
        return e != null && e.limitRejected;
    }

    public static void clearLimitRejected(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e != null) {
            e.limitRejected = false;
        }
    }

    public static void clearPlaybackError(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e != null) {
            e.player.clearError();
            e.limitRejected = false;
        }
    }

    public static void stopLocalEngine(BlockPos pos) {
        Entry e = getEntry(pos);
        if (e != null) {
            e.url = "";
            e.setByName = "";
            e.paused = true;
            e.positionMs = 0L;
            e.pendingSeekTargetMs = -1L;
            e.pendingSeekUntilMs = 0L;
            e.limitRejected = false;
            e.lastAppliedVolume = 0.0F;
            e.player.resetChannel();
        }
    }

    public static void applySync(RadioSyncPayload payload) {
        BlockPos pos = payload.radioPos().immutable();
        Minecraft mc = Minecraft.getInstance();
        if (payload.removed()) {
            LOCAL_VOLUMES.remove(pos);
            Entry removed = ENTRIES.remove(pos);
            if (removed != null) {
                removed.player.stop();
            }
            if (mc.screen instanceof StandaloneRadioScreen screen && screen.getRadioPos().equals(pos)) {
                mc.setScreen(null);
            }
            return;
        }

        Entry entry = getOrCreateEntry(pos);
        String nextUrl = payload.url() == null ? "" : payload.url().trim();
        String nextSetBy = payload.setByName() == null ? "" : payload.setByName();
        int clampedRadius = Mth.clamp(payload.radius(), RadioState.MIN_RADIUS, RadioState.MAX_RADIUS);

        if (!payload.paused()) {
            entry.limitRejected = false;
        }

        boolean trackChanged = payload.trackId() != entry.trackId || !Objects.equals(nextUrl, entry.url);
        if (!trackChanged && payload.controlRev() < entry.controlRev) {
            return;
        }
        if (!trackChanged
                && System.currentTimeMillis() < entry.inFlightSeekUntilMs
                && payload.controlRev() <= entry.inFlightSeekBaselineRev) {
            entry.radius = clampedRadius;
            updateVolume(pos, entry, true);
            return;
        }
        boolean revChanged = payload.controlRev() != entry.controlRev;
        boolean pauseChanged = payload.paused() != entry.paused;
        boolean isSeek = !trackChanged && revChanged && !pauseChanged;
        if (isSeek && payload.controlRev() > entry.inFlightSeekBaselineRev) {
            entry.inFlightSeekUntilMs = 0L;
        }

        entry.trackId = payload.trackId();
        entry.controlRev = payload.controlRev();
        entry.url = nextUrl;
        entry.paused = payload.paused();
        entry.positionMs = Math.max(0L, payload.positionMs());
        entry.setByName = nextSetBy;
        entry.radius = clampedRadius;

        if (trackChanged) {
            entry.pendingSeekTargetMs = -1L;
            entry.pendingSeekSetAtMs = 0L;
            entry.pendingSeekUntilMs = 0L;
            entry.inFlightSeekBaselineRev = -1;
            entry.inFlightSeekUntilMs = 0L;
        }

        float effective = computeEffectiveVolume(pos, entry);
        entry.lastAppliedVolume = effective;

        if (nextUrl.isEmpty()) {
            entry.pendingSeekTargetMs = -1L;
            entry.pendingSeekSetAtMs = 0L;
            entry.pendingSeekUntilMs = 0L;
            entry.inFlightSeekBaselineRev = -1;
            entry.inFlightSeekUntilMs = 0L;
            entry.limitRejected = false;
            entry.lastAppliedVolume = 0.0F;
            entry.player.resetChannel();
            return;
        }
        if (!YoutubeMusicPlayer.isBackendAvailable()) {
            return;
        }
        if (YoutubeUrlValidator.isBlockedByLocalNetworkPolicy(nextUrl,
                OverdeckClientConfig.isAllowLocalNetworkRadioStreams())) {
            entry.deferredLoad = false;
            entry.silentTicks = 0;
            entry.player.stop();
            return;
        }
        entry.syncedAtWallMs = System.currentTimeMillis();
        entry.deferredLoad = false;
        entry.silentTicks = 0;

        entry.player.setVolume(effective);
        YoutubeMusicPlayer.Status st = entry.player.getStatus();
        boolean playerBusyOrActive = st == YoutubeMusicPlayer.Status.LOADING
                || st == YoutubeMusicPlayer.Status.RETRYING
                || st == YoutubeMusicPlayer.Status.PLAYING
                || st == YoutubeMusicPlayer.Status.PAUSED
                || entry.player.isPlayerAlive();
        if (!trackChanged && playerBusyOrActive) {
            if (isSeek) {
                long now = System.currentTimeMillis();
                entry.pendingSeekTargetMs = entry.positionMs;
                entry.pendingSeekSetAtMs = now;
                entry.pendingSeekUntilMs = now + 4000L;
                entry.player.applyControl(entry.paused, entry.positionMs, true);
            } else if (pauseChanged || revChanged) {
                entry.player.applyControl(entry.paused, entry.positionMs, false);
            }
            return;
        }

        if (!entry.paused) {
            if (effective <= 0.001F) {
                entry.deferredLoad = true;
                entry.player.stop();
            } else {
                entry.player.load(entry.trackId, nextUrl, false, entry.positionMs, effective, null);
            }
        } else {
            entry.player.stop();
        }
    }

    private static final int OUT_OF_RANGE_IDLE_TICKS = 160; // 8 seconds

    public static void onClientTickPost() {
        if (ENTRIES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        Iterator<Map.Entry<BlockPos, Entry>> it = ENTRIES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Entry> mapEntry = it.next();
            BlockPos pos = mapEntry.getKey();
            Entry entry = mapEntry.getValue();
            if (!mc.level.isLoaded(pos) || !mc.level.getBlockState(pos).is(ModBlocks.RADIO.get())) {
                entry.player.stop();
                it.remove();
                LOCAL_VOLUMES.remove(pos);
                if (mc.screen instanceof StandaloneRadioScreen screen && screen.getRadioPos().equals(pos)) {
                    mc.setScreen(null);
                }
            } else {
                updateVolume(pos, entry, false);
                if (!entry.paused && !entry.url.isEmpty()
                        && !YoutubeUrlValidator.isBlockedByLocalNetworkPolicy(entry.url,
                                OverdeckClientConfig.isAllowLocalNetworkRadioStreams())) {
                    if (entry.lastAppliedVolume > 0.001F) {
                        entry.silentTicks = 0;
                        if (entry.deferredLoad && YoutubeMusicPlayer.isBackendAvailable()) {
                            entry.deferredLoad = false;
                            long livePos = entry.positionMs + Math.max(0L, System.currentTimeMillis() - entry.syncedAtWallMs);
                            entry.player.load(entry.trackId, entry.url, false, livePos, entry.lastAppliedVolume, null);
                        }
                    } else if (!entry.deferredLoad && entry.player.isPlayerAlive()) {
                        entry.silentTicks++;
                        if (entry.silentTicks >= OUT_OF_RANGE_IDLE_TICKS) {
                            entry.silentTicks = 0;
                            entry.deferredLoad = true;
                            entry.player.stop();
                        }
                    }
                } else {
                    entry.silentTicks = 0;
                }
            }
        }
    }

    private static float computeEffectiveVolume(BlockPos pos, Entry entry) {
        if (entry.paused || entry.url.isEmpty()) {
            return 0.0F;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0.0F;
        }
        Vec3 listenerPos = mc.gameRenderer.getMainCamera().isInitialized()
                ? mc.gameRenderer.getMainCamera().getPosition()
                : mc.player.getEyePosition();
        double dx = listenerPos.x - (pos.getX() + 0.5);
        double dy = listenerPos.y - (pos.getY() + 0.5);
        double dz = listenerPos.z - (pos.getZ() + 0.5);
        double r = entry.radius;
        return (dx * dx + dy * dy + dz * dz) <= (r * r) ? getVolume(pos) : 0.0F;
    }

    private static void updateVolume(BlockPos pos, Entry entry, boolean force) {
        float effective = computeEffectiveVolume(pos, entry);
        if (force || Math.abs(effective - entry.lastAppliedVolume) > 0.0015F
                || (effective == 0.0F && entry.lastAppliedVolume != 0.0F)) {
            entry.lastAppliedVolume = effective;
            entry.player.setVolume(effective);
        }
    }

    public static void onBackendChanged() {
        for (Map.Entry<BlockPos, Entry> mapEntry : ENTRIES.entrySet()) {
            BlockPos pos = mapEntry.getKey();
            Entry entry = mapEntry.getValue();
            if (entry.url.isEmpty()) {
                entry.player.resetChannel();
                continue;
            }
            long resumePos = isTrackReady(pos) ? getDisplayTimeMs(pos) : entry.positionMs;
            entry.player.resetChannel();
            if (!entry.paused && YoutubeMusicPlayer.isBackendAvailable()) {
                float effective = computeEffectiveVolume(pos, entry);
                entry.lastAppliedVolume = effective;
                entry.player.load(entry.trackId, entry.url, false, resumePos, effective, null);
            }
        }
    }

    public static void releaseAll() {
        for (Entry entry : ENTRIES.values()) {
            entry.player.stop();
        }
        ENTRIES.clear();
        LOCAL_VOLUMES.clear();
    }
}
