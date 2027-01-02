package com.overdeck.core.client.audio;

import com.overdeck.core.client.OverdeckClientConfig;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.ui.RadioMusicScreen;
import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.overdeck.core.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Client-side manager for synchronized table music (built-in seekable OGG theme or WATERMeDIA stream).
 */
public final class TableMusicManager {
    public static final double RADIO_HEAR_RADIUS = 8.0;

    private static float radioVolume = 0.10F;
    private static float lastAppliedEffectiveVolume = -1.0F;
    private static float smoothedEffectiveVolume = -1.0F;
    private static long lastVolumeUpdateNanos = 0L;

    @Nullable
    private static BlockPos limitRejectedTablePos;
    private static boolean limitRejectedActive = false;

    @Nullable
    private static BlockPos activeTablePos;
    private static int syncedTrackId = -1;
    private static int syncedControlRev = -1;
    private static String syncedUrl = "";
    private static boolean syncedPaused = true;
    private static boolean locallyPaused = false;
    private static long syncedPositionMs = 0L;
    private static long syncedAtWallMs = 0L;
    private static boolean deferredCustomLoad = false;
    private static int silentCustomTicks = 0;
    private static final int OUT_OF_RANGE_IDLE_TICKS = 160; // 8 seconds out of hearing range
    private static long pendingSeekTargetMs = -1L;
    private static long pendingSeekSetAtMs = 0L;
    private static long pendingSeekUntilMs = 0L;
    private static int inFlightSeekBaselineRev = -1;
    private static long inFlightSeekUntilMs = 0L;
    private static String syncedSetBy = "";

    private TableMusicManager() {
    }

    public static float getVolume() {
        return radioVolume;
    }

    public static String getSyncedUrl() {
        return syncedUrl;
    }

    public static String getSyncedSetBy() {
        return syncedSetBy;
    }

    public static boolean isBuiltInTrackActive() {
        return syncedUrl.isEmpty();
    }

    public static boolean isCustomTrackActive() {
        return !syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable();
    }

    public static boolean hasMusicBarTrack() {
        return isBuiltInTrackActive() || isCustomTrackActive();
    }

    public static boolean isPlayingForTable(BlockPos pos) {
        if (!Objects.equals(activeTablePos, pos) || syncedPaused) {
            return false;
        }
        if (!isBuiltInTrackActive() && YoutubeMusicPlayer.getStatus() == YoutubeMusicPlayer.Status.ERROR) {
            return false;
        }
        return true;
    }

    public static boolean isSyncedPaused() {
        if (isBuiltInTrackActive()) {
            return syncedPaused || LocalOggMusicPlayer.isPaused();
        }
        YoutubeMusicPlayer.Status st = YoutubeMusicPlayer.getStatus();
        if (st == YoutubeMusicPlayer.Status.ERROR) {
            return true;
        }
        return syncedPaused || st == YoutubeMusicPlayer.Status.PAUSED;
    }

    public static YoutubeMusicPlayer.Status getYoutubeStatus() {
        return YoutubeMusicPlayer.getStatus();
    }

    public static String getYoutubeTitle() {
        return YoutubeMusicPlayer.getCurrentTitle();
    }

    public static String getActiveEngineId() {
        return isBuiltInTrackActive() ? "builtin" : YoutubeMusicPlayer.getActiveEngineId();
    }

    public static int getPlaybackAttempt() {
        return YoutubeMusicPlayer.getAttemptNumber();
    }

    public static AudioErrorClassifier.ErrorKind getPlaybackErrorKind() {
        return YoutubeMusicPlayer.getErrorKind();
    }

    public static String getPlaybackErrorDetail() {
        return YoutubeMusicPlayer.getErrorDetail();
    }

    public static boolean isPlaybackErrorVisible() {
        return YoutubeMusicPlayer.isErrorVisible();
    }

    public static void notifyLimitRejected(BlockPos pos) {
        limitRejectedTablePos = pos;
        limitRejectedActive = true;
    }

    public static boolean isLimitRejected() {
        return limitRejectedActive && (activeTablePos == null || Objects.equals(activeTablePos, limitRejectedTablePos));
    }

    public static void clearLimitRejected() {
        limitRejectedActive = false;
        limitRejectedTablePos = null;
    }

    public static void clearPlaybackError() {
        YoutubeMusicPlayer.clearError();
        clearLimitRejected();
    }

    public static boolean isLoadingCurrentTrack() {
        if (isBuiltInTrackActive() || !isCustomTrackActive()) {
            return false;
        }
        YoutubeMusicPlayer.Status st = YoutubeMusicPlayer.getStatus();
        if (st == YoutubeMusicPlayer.Status.ERROR) {
            return false;
        }
        if (st == YoutubeMusicPlayer.Status.LOADING
                || st == YoutubeMusicPlayer.Status.RETRYING
                || st == YoutubeMusicPlayer.Status.IDLE) {
            return true;
        }
        return YoutubeMusicPlayer.getDurationMs() <= 0L && !YoutubeMusicPlayer.isLive();
    }

    public static boolean isTrackReady() {
        if (isBuiltInTrackActive()) {
            return true;
        }
        if (!isCustomTrackActive()) {
            return false;
        }
        YoutubeMusicPlayer.Status st = YoutubeMusicPlayer.getStatus();
        return (st == YoutubeMusicPlayer.Status.PLAYING || st == YoutubeMusicPlayer.Status.PAUSED)
                && (YoutubeMusicPlayer.getDurationMs() > 0L || YoutubeMusicPlayer.isLive());
    }

    public static void notifyOptimisticSeek(long targetMs) {
        long now = System.currentTimeMillis();
        pendingSeekTargetMs = Math.max(0L, targetMs);
        pendingSeekSetAtMs = now;
        pendingSeekUntilMs = now + (isBuiltInTrackActive() ? 700L : 4000L);
        inFlightSeekBaselineRev = syncedControlRev;
        inFlightSeekUntilMs = now + 1500L;
    }

    public static long getDisplayTimeMs() {
        long now = System.currentTimeMillis();
        if (isBuiltInTrackActive()) {
            long duration = getDisplayDurationMs();
            long realTime = LocalOggMusicPlayer.getTimeMs();
            if (pendingSeekTargetMs >= 0L && now < pendingSeekUntilMs) {
                if ((now - pendingSeekSetAtMs) >= 200L && Math.abs(realTime - pendingSeekTargetMs) < 800L) {
                    pendingSeekTargetMs = -1L;
                } else {
                    return duration > 0L ? Math.min(pendingSeekTargetMs, duration) : pendingSeekTargetMs;
                }
            }
            return duration > 0L ? Math.max(0L, Math.min(realTime, duration)) : Math.max(0L, realTime);
        }
        if (!isTrackReady()) {
            if (pendingSeekTargetMs >= 0L && now < pendingSeekUntilMs) {
                return pendingSeekTargetMs;
            }
            return 0L;
        }
        long duration = getDisplayDurationMs();
        long realTime = YoutubeMusicPlayer.getTimeMs();
        if (pendingSeekTargetMs >= 0L && now < pendingSeekUntilMs) {
            if ((now - pendingSeekSetAtMs) >= 250L && Math.abs(realTime - pendingSeekTargetMs) < 1200L) {
                pendingSeekTargetMs = -1L;
            } else {
                return duration > 0L ? Math.min(pendingSeekTargetMs, duration) : pendingSeekTargetMs;
            }
        }
        return duration > 0L ? Math.max(0L, Math.min(realTime, duration)) : Math.max(0L, realTime);
    }

    public static long getDisplayDurationMs() {
        if (isBuiltInTrackActive()) {
            return LocalOggMusicPlayer.getDurationMs();
        }
        if (YoutubeMusicPlayer.getStatus() == YoutubeMusicPlayer.Status.ERROR) {
            return 0L;
        }
        return YoutubeMusicPlayer.getDurationMs();
    }

    public static boolean canSeekCurrentTrack() {
        if (isBuiltInTrackActive()) {
            return LocalOggMusicPlayer.getDurationMs() > 0L;
        }
        return isTrackReady() && YoutubeMusicPlayer.canSeek() && YoutubeMusicPlayer.getDurationMs() > 0L;
    }

    public static boolean isLiveCurrentTrack() {
        return !isBuiltInTrackActive() && YoutubeMusicPlayer.isPlayerAlive() && YoutubeMusicPlayer.isLive();
    }

    public static void setVolume(float volume) {
        radioVolume = Mth.clamp(volume, 0.0F, 1.0F);
        updateSpatialVolume(true);
    }

    public static void ensurePlaying() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TableScreen screen) {
            BlockPos pos = screen.getMenu().getTablePos();
            if (!Objects.equals(activeTablePos, pos)) {
                activeTablePos = pos;
            }
        }
        LocalOggMusicPlayer.preloadAsync();
        updateSpatialVolume(true);
    }

    public static void onClientTickPost() {
        if (activeTablePos == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        if (!mc.level.isLoaded(activeTablePos)
                || !mc.level.getBlockState(activeTablePos).is(ModBlocks.CARD_TABLE.get())) {
            LocalOggMusicPlayer.stop();
            YoutubeMusicPlayer.stop();
            activeTablePos = null;
            syncedPaused = true;
            deferredCustomLoad = false;
            silentCustomTicks = 0;
            lastAppliedEffectiveVolume = -1.0F;
            smoothedEffectiveVolume = -1.0F;
            lastVolumeUpdateNanos = 0L;
            return;
        }

        // Lazy out-of-range management for custom remote streams (prevents silent streaming at vol=0)
        if (!syncedUrl.isEmpty() && !syncedPaused && !locallyPaused) {
            float target = computeSpatialVolume(activeTablePos, radioVolume);
            if (target > 0.001F) {
                silentCustomTicks = 0;
                if (deferredCustomLoad && YoutubeMusicPlayer.isBackendAvailable()) {
                    deferredCustomLoad = false;
                    long livePos = computeLiveSyncedPositionMs();
                    smoothedEffectiveVolume = target;
                    lastAppliedEffectiveVolume = target;
                    YoutubeMusicPlayer.load(syncedTrackId, syncedUrl, false, livePos, target, null);
                }
            } else if (!deferredCustomLoad && YoutubeMusicPlayer.isPlayerAlive()) {
                silentCustomTicks++;
                if (silentCustomTicks >= OUT_OF_RANGE_IDLE_TICKS) {
                    silentCustomTicks = 0;
                    deferredCustomLoad = true;
                    YoutubeMusicPlayer.stop();
                }
            }
        } else {
            silentCustomTicks = 0;
        }
    }

    private static long computeLiveSyncedPositionMs() {
        if (syncedPaused || syncedAtWallMs <= 0L) {
            return syncedPositionMs;
        }
        return syncedPositionMs + Math.max(0L, System.currentTimeMillis() - syncedAtWallMs);
    }

    public static void onRenderFrame() {
        if (activeTablePos == null) {
            return;
        }
        long now = System.nanoTime();
        double dt = lastVolumeUpdateNanos == 0L
                ? 0.016
                : (now - lastVolumeUpdateNanos) / 1_000_000_000.0;
        lastVolumeUpdateNanos = now;
        dt = Mth.clamp(dt, 0.001, 0.1);

        float target = computeSpatialVolume(activeTablePos, radioVolume);
        if (smoothedEffectiveVolume < 0.0F) {
            smoothedEffectiveVolume = target;
        } else {
            float alpha = 1.0F - (float) Math.exp(-12.0 * dt);
            smoothedEffectiveVolume += (target - smoothedEffectiveVolume) * alpha;
            if (Math.abs(target - smoothedEffectiveVolume) < 0.0005F) {
                smoothedEffectiveVolume = target;
            }
        }
        applyEffectiveVolume(smoothedEffectiveVolume, false);
    }

    private static float computeSpatialVolume(BlockPos tablePos, float baseVolume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0.0F;
        }
        Vec3 radioPos = TableClientTransform.getTableCenterWorldPos(tablePos);
        Vec3 listenerPos = mc.gameRenderer.getMainCamera().isInitialized()
                ? mc.gameRenderer.getMainCamera().getPosition()
                : mc.player.getEyePosition();
        double dist = listenerPos.distanceTo(radioPos);
        double t = Mth.clamp(dist / RADIO_HEAR_RADIUS, 0.0, 1.0);
        float attenuation = (float) (0.5 * (1.0 + Math.cos(Math.PI * t)));
        return Mth.clamp(baseVolume * attenuation, 0.0F, 1.0F);
    }

    private static void updateSpatialVolume(boolean force) {
        if (activeTablePos == null) {
            return;
        }
        float target = computeSpatialVolume(activeTablePos, radioVolume);
        if (force || smoothedEffectiveVolume < 0.0F) {
            smoothedEffectiveVolume = target;
            lastVolumeUpdateNanos = System.nanoTime();
        } else {
            smoothedEffectiveVolume += (target - smoothedEffectiveVolume) * 0.45F;
            if (Math.abs(target - smoothedEffectiveVolume) < 0.0005F) {
                smoothedEffectiveVolume = target;
            }
        }
        applyEffectiveVolume(smoothedEffectiveVolume, force);
    }

    private static void applyEffectiveVolume(float effective, boolean force) {
        if (force || Math.abs(effective - lastAppliedEffectiveVolume) > 0.0015F
                || (effective == 0.0F && lastAppliedEffectiveVolume != 0.0F)) {
            lastAppliedEffectiveVolume = effective;
            if (isBuiltInTrackActive()) {
                LocalOggMusicPlayer.setVolume(effective);
            } else {
                YoutubeMusicPlayer.setVolume(effective);
            }
        }
    }

    public static void applySyncedTrack(BlockPos tablePos,
                                        int trackId,
                                        int controlRev,
                                        String youtubeUrl,
                                        boolean paused,
                                        long positionMs,
                                        String setByName) {
        Minecraft mc = Minecraft.getInstance();
        if (activeTablePos != null && !activeTablePos.equals(tablePos)) {
            boolean viewingActiveTable = (mc.screen instanceof TableScreen screen
                    && screen.getMenu().getTablePos().equals(activeTablePos))
                    || (mc.screen instanceof RadioMusicScreen radioScreen
                    && radioScreen.getTablePos().equals(activeTablePos));
            if (viewingActiveTable) {
                return;
            }
            if (paused) {
                return;
            }
            if (!syncedPaused) {
                if (mc.player == null) {
                    return;
                }
                Vec3 listenerPos = mc.gameRenderer.getMainCamera().isInitialized()
                        ? mc.gameRenderer.getMainCamera().getPosition()
                        : mc.player.getEyePosition();
                double distNew = listenerPos.distanceToSqr(TableClientTransform.getTableCenterWorldPos(tablePos));
                double distActive = listenerPos.distanceToSqr(TableClientTransform.getTableCenterWorldPos(activeTablePos));
                if (distNew >= distActive) {
                    return;
                }
            }
        }

        boolean sameTable = Objects.equals(activeTablePos, tablePos);
        String nextUrl = youtubeUrl == null ? "" : youtubeUrl.trim();
        String nextSetBy = setByName == null ? "" : setByName;
        if (!paused) {
            clearLimitRejected();
        }
        boolean trackChanged = !sameTable || trackId != syncedTrackId || !Objects.equals(nextUrl, syncedUrl);
        if (!trackChanged && controlRev < syncedControlRev) {
            return;
        }
        if (!trackChanged
                && System.currentTimeMillis() < inFlightSeekUntilMs
                && controlRev <= inFlightSeekBaselineRev) {
            updateSpatialVolume(true);
            return;
        }
        boolean revChanged = controlRev != syncedControlRev;
        boolean pauseChanged = paused != syncedPaused;

        YoutubeMusicPlayer.Status ytStatus = YoutubeMusicPlayer.getStatus();
        boolean ytBusyOrPlaying = ytStatus == YoutubeMusicPlayer.Status.LOADING
                || ytStatus == YoutubeMusicPlayer.Status.RETRYING
                || ytStatus == YoutubeMusicPlayer.Status.PLAYING
                || ytStatus == YoutubeMusicPlayer.Status.PAUSED
                || YoutubeMusicPlayer.isPlayerAlive();
        boolean playerAlreadySynced = !locallyPaused
                && (nextUrl.isEmpty() || !YoutubeMusicPlayer.isBackendAvailable() || ytBusyOrPlaying);
        if (sameTable && !trackChanged && !revChanged && !pauseChanged && playerAlreadySynced) {
            updateSpatialVolume(true);
            return;
        }

        boolean isSeek = !trackChanged && revChanged && !pauseChanged;
        if (isSeek && controlRev > inFlightSeekBaselineRev) {
            inFlightSeekUntilMs = 0L;
        }

        boolean wasLocallyPaused = locallyPaused;
        locallyPaused = false;

        activeTablePos = tablePos;
        syncedTrackId = trackId;
        syncedControlRev = controlRev;
        syncedUrl = nextUrl;
        syncedPaused = paused;
        syncedPositionMs = Math.max(0L, positionMs);
        syncedAtWallMs = System.currentTimeMillis();
        syncedSetBy = nextSetBy;
        deferredCustomLoad = false;
        silentCustomTicks = 0;

        if (trackChanged) {
            pendingSeekTargetMs = -1L;
            pendingSeekSetAtMs = 0L;
            pendingSeekUntilMs = 0L;
            inFlightSeekBaselineRev = -1;
            inFlightSeekUntilMs = 0L;
        }

        float effective = computeSpatialVolume(tablePos, radioVolume);
        smoothedEffectiveVolume = effective;
        lastVolumeUpdateNanos = System.nanoTime();
        lastAppliedEffectiveVolume = effective;

        if (nextUrl.isEmpty()) {
            YoutubeMusicPlayer.resetChannel();
            LocalOggMusicPlayer.setVolume(effective);
            if (paused && (trackChanged || syncedPositionMs == 0L)) {
                LocalOggMusicPlayer.stop();
                pendingSeekTargetMs = -1L;
                pendingSeekUntilMs = 0L;
                clearLimitRejected();
                return;
            }
            if (isSeek) {
                pendingSeekTargetMs = syncedPositionMs;
                pendingSeekUntilMs = System.currentTimeMillis() + 450L;
            }
            LocalOggMusicPlayer.applyControl(paused, syncedPositionMs, isSeek || trackChanged);
            return;
        }

        LocalOggMusicPlayer.stop();
        if (!YoutubeMusicPlayer.isBackendAvailable()) {
            return;
        }
        if (YoutubeUrlValidator.isBlockedByLocalNetworkPolicy(nextUrl,
                OverdeckClientConfig.isAllowLocalNetworkRadioStreams())) {
            YoutubeMusicPlayer.stop();
            return;
        }

        YoutubeMusicPlayer.setVolume(effective);
        if (!trackChanged && ytBusyOrPlaying) {
            if (isSeek) {
                long now = System.currentTimeMillis();
                pendingSeekTargetMs = syncedPositionMs;
                pendingSeekSetAtMs = now;
                pendingSeekUntilMs = now + 4000L;
                YoutubeMusicPlayer.applyControl(paused, syncedPositionMs, true);
            } else if (pauseChanged || revChanged || wasLocallyPaused) {
                YoutubeMusicPlayer.applyControl(paused, syncedPositionMs, false);
            }
            return;
        }

        if (!paused && effective <= 0.001F) {
            deferredCustomLoad = true;
            YoutubeMusicPlayer.stop();
            return;
        }

        if (trackChanged || revChanged || pauseChanged || YoutubeMusicPlayer.isIdle()) {
            YoutubeMusicPlayer.load(trackId, nextUrl, paused, syncedPositionMs, effective, null);
        }
    }

    public static void onBackendChanged() {
        if (syncedUrl.isEmpty() || activeTablePos == null) {
            YoutubeMusicPlayer.resetChannel();
            return;
        }
        long resumePos = isTrackReady() ? getDisplayTimeMs() : syncedPositionMs;
        YoutubeMusicPlayer.resetChannel();
        if (!syncedPaused && !locallyPaused && YoutubeMusicPlayer.isBackendAvailable()) {
            float effective = computeSpatialVolume(activeTablePos, radioVolume);
            smoothedEffectiveVolume = effective;
            lastAppliedEffectiveVolume = effective;
            lastVolumeUpdateNanos = System.nanoTime();
            YoutubeMusicPlayer.load(syncedTrackId, syncedUrl, false, resumePos, effective, null);
        }
    }

    public static void stopAllEnginesLocally() {
        LocalOggMusicPlayer.stop();
        YoutubeMusicPlayer.resetChannel();
        syncedUrl = "";
        syncedSetBy = "";
        syncedPaused = true;
        locallyPaused = false;
        syncedPositionMs = 0L;
        pendingSeekTargetMs = -1L;
        pendingSeekSetAtMs = 0L;
        pendingSeekUntilMs = 0L;
        inFlightSeekBaselineRev = -1;
        inFlightSeekUntilMs = 0L;
        clearLimitRejected();
    }

    public static void onScreenClosed() {
        locallyPaused = true;
        LocalOggMusicPlayer.pauseLocally();
        YoutubeMusicPlayer.pauseLocally();
    }

    public static void releaseAll() {
        LocalOggMusicPlayer.release();
        YoutubeMusicPlayer.resetChannel();
        activeTablePos = null;
        syncedTrackId = -1;
        syncedControlRev = -1;
        syncedUrl = "";
        syncedPaused = true;
        locallyPaused = false;
        syncedPositionMs = 0L;
        syncedAtWallMs = 0L;
        deferredCustomLoad = false;
        silentCustomTicks = 0;
        pendingSeekTargetMs = -1L;
        pendingSeekSetAtMs = 0L;
        pendingSeekUntilMs = 0L;
        inFlightSeekBaselineRev = -1;
        inFlightSeekUntilMs = 0L;
        syncedSetBy = "";
        lastAppliedEffectiveVolume = -1.0F;
        smoothedEffectiveVolume = -1.0F;
        lastVolumeUpdateNanos = 0L;
        clearLimitRejected();
    }
}
