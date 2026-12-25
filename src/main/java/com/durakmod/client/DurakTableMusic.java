package com.durakmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Client-side manager for Durak table background music (seekable built-in OGG theme or synced WATERMeDIA stream).
 * Starts silent/paused by default and preserves loaded tracks across screen close/reopen.
 */
public final class DurakTableMusic {
    private static float musicVolume = 0.45F;

    @Nullable
    private static BlockPos activeTablePos;
    private static int syncedTrackId = -1;
    private static int syncedControlRev = -1;
    private static String syncedUrl = "";
    private static boolean syncedPaused = true;
    private static boolean locallyPaused = false;
    private static long syncedPositionMs = 0L;
    private static long pendingSeekTargetMs = -1L;
    private static long pendingSeekUntilMs = 0L;
    private static String syncedSetBy = "";

    private DurakTableMusic() {
    }

    public static float getVolume() {
        return musicVolume;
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

    public static boolean isSyncedPaused() {
        if (isBuiltInTrackActive()) {
            return syncedPaused || LocalOggMusicPlayer.isPaused();
        }
        return syncedPaused || YoutubeMusicPlayer.getStatus() == YoutubeMusicPlayer.Status.PAUSED;
    }

    public static YoutubeMusicPlayer.Status getYoutubeStatus() {
        return YoutubeMusicPlayer.getStatus();
    }

    public static String getYoutubeTitle() {
        return YoutubeMusicPlayer.getCurrentTitle();
    }

    public static boolean isLoadingCurrentTrack() {
        if (isBuiltInTrackActive()) {
            return false;
        }
        if (!isCustomTrackActive()) {
            return false;
        }
        YoutubeMusicPlayer.Status st = YoutubeMusicPlayer.getStatus();
        if (st == YoutubeMusicPlayer.Status.ERROR) {
            return false;
        }
        if (st == YoutubeMusicPlayer.Status.LOADING || st == YoutubeMusicPlayer.Status.IDLE) {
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

    public static long getDisplayTimeMs() {
        if (isBuiltInTrackActive()) {
            long duration = getDisplayDurationMs();
            long realTime = LocalOggMusicPlayer.getTimeMs();
            if (pendingSeekTargetMs >= 0L && System.currentTimeMillis() < pendingSeekUntilMs) {
                if (Math.abs(realTime - pendingSeekTargetMs) < 1000L) {
                    pendingSeekTargetMs = -1L;
                } else {
                    return duration > 0L ? Math.min(pendingSeekTargetMs, duration) : pendingSeekTargetMs;
                }
            }
            return duration > 0L ? Math.max(0L, Math.min(realTime, duration)) : Math.max(0L, realTime);
        }
        if (!isTrackReady()) {
            // Never tick playback progress while the video is still loading
            return 0L;
        }
        long duration = getDisplayDurationMs();
        long realTime = YoutubeMusicPlayer.getTimeMs();
        if (pendingSeekTargetMs >= 0L && System.currentTimeMillis() < pendingSeekUntilMs) {
            if (Math.abs(realTime - pendingSeekTargetMs) < 1500L) {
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
        musicVolume = Mth.clamp(volume, 0.0F, 1.0F);
        YoutubeMusicPlayer.setVolume(musicVolume);
        LocalOggMusicPlayer.setVolume(musicVolume);
    }

    public static void ensurePlaying() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DurakTableScreen screen) {
            BlockPos pos = screen.getMenu().getTablePos();
            if (!Objects.equals(activeTablePos, pos)) {
                activeTablePos = pos;
            }
        }
        LocalOggMusicPlayer.preloadAsync();
        LocalOggMusicPlayer.setVolume(musicVolume);
        YoutubeMusicPlayer.setVolume(musicVolume);
        // Never auto-start playback on screen open; await explicit Play or server sync packet.
    }

    public static void applySyncedTrack(BlockPos tablePos,
                                        int trackId,
                                        int controlRev,
                                        String youtubeUrl,
                                        boolean paused,
                                        long positionMs,
                                        String setByName) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof DurakTableScreen screen)) {
            return;
        }
        if (!screen.getMenu().getTablePos().equals(tablePos)) {
            return;
        }

        boolean sameTable = Objects.equals(activeTablePos, tablePos);
        String nextUrl = youtubeUrl == null ? "" : youtubeUrl.trim();
        String nextSetBy = setByName == null ? "" : setByName;
        boolean trackChanged = !sameTable || trackId != syncedTrackId || !Objects.equals(nextUrl, syncedUrl);
        boolean revChanged = controlRev != syncedControlRev;
        boolean pauseChanged = paused != syncedPaused;
        boolean isSeek = !trackChanged && revChanged && !pauseChanged;

        boolean wasLocallyPaused = locallyPaused;
        locallyPaused = false;

        activeTablePos = tablePos;
        syncedTrackId = trackId;
        syncedControlRev = controlRev;
        syncedUrl = nextUrl;
        syncedPaused = paused;
        syncedPositionMs = Math.max(0L, positionMs);
        syncedSetBy = nextSetBy;

        if (trackChanged) {
            pendingSeekTargetMs = -1L;
            pendingSeekUntilMs = 0L;
        }

        if (nextUrl.isEmpty()) {
            YoutubeMusicPlayer.stop();
            LocalOggMusicPlayer.setVolume(musicVolume);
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

        YoutubeMusicPlayer.setVolume(musicVolume);

        if (!trackChanged && YoutubeMusicPlayer.isPlayerAlive()) {
            if (isSeek) {
                pendingSeekTargetMs = syncedPositionMs;
                pendingSeekUntilMs = System.currentTimeMillis() + 700L;
                YoutubeMusicPlayer.applyControl(paused, syncedPositionMs, true);
            } else if (pauseChanged || revChanged || wasLocallyPaused) {
                YoutubeMusicPlayer.applyControl(paused, syncedPositionMs, false);
            }
            return;
        }

        // Only reload when track changed, player is idle, or user issued an explicit control after an error
        if (trackChanged || revChanged || pauseChanged || YoutubeMusicPlayer.isIdle()) {
            YoutubeMusicPlayer.load(trackId, nextUrl, paused, syncedPositionMs, musicVolume, null);
        }
    }

    /**
     * Called when closing DurakTableScreen: pauses playback locally WITHOUT releasing players
     * or clearing track progress so reopening resumes cleanly where left off.
     */
    public static void onScreenClosed() {
        locallyPaused = true;
        LocalOggMusicPlayer.pauseLocally();
        YoutubeMusicPlayer.pauseLocally();
    }

    /**
     * Called on server/world disconnect to release native audio resources cleanly.
     */
    public static void releaseAll() {
        LocalOggMusicPlayer.release();
        YoutubeMusicPlayer.stop();
        activeTablePos = null;
        syncedTrackId = -1;
        syncedControlRev = -1;
        syncedUrl = "";
        syncedPaused = true;
        locallyPaused = false;
        syncedPositionMs = 0L;
        pendingSeekTargetMs = -1L;
        pendingSeekUntilMs = 0L;
        syncedSetBy = "";
    }

    public static void stop() {
        onScreenClosed();
    }
}
