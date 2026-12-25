package com.durakmod.client;

import com.durakmod.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Client-side manager for Durak table background music (default looping track or synced WATERMeDIA stream).
 * Preserves the loaded YouTube player across screen close/reopen so leaving the table pauses instead of resetting.
 */
public final class DurakTableMusic {
    private static float musicVolume = 0.45F;
    @Nullable
    private static TableMusicInstance activeInstance;

    @Nullable
    private static BlockPos activeTablePos;
    private static int syncedTrackId = -1;
    private static int syncedControlRev = -1;
    private static String syncedUrl = "";
    private static boolean syncedPaused = false;
    private static long syncedPositionMs = 0L;
    private static long syncedReceivedAtMs = 0L;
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

    public static boolean isCustomTrackActive() {
        return !syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable();
    }

    public static boolean isSyncedPaused() {
        return syncedPaused || YoutubeMusicPlayer.getStatus() == YoutubeMusicPlayer.Status.PAUSED;
    }

    public static YoutubeMusicPlayer.Status getYoutubeStatus() {
        return YoutubeMusicPlayer.getStatus();
    }

    public static String getYoutubeTitle() {
        return YoutubeMusicPlayer.getCurrentTitle();
    }

    public static long getDisplayTimeMs() {
        long duration = getDisplayDurationMs();
        if (YoutubeMusicPlayer.isPlayerAlive()) {
            long t = YoutubeMusicPlayer.getTimeMs();
            if (t > 0L || syncedPositionMs == 0L) {
                return duration > 0L ? Math.min(t, duration) : t;
            }
        }
        long est = syncedPositionMs;
        if (!syncedPaused && syncedReceivedAtMs > 0L) {
            est += Math.max(0L, System.currentTimeMillis() - syncedReceivedAtMs);
        }
        return duration > 0L ? Math.min(est, duration) : Math.max(0L, est);
    }

    public static long getDisplayDurationMs() {
        return YoutubeMusicPlayer.getDurationMs();
    }

    public static boolean canSeekCurrentTrack() {
        return YoutubeMusicPlayer.isPlayerAlive() && YoutubeMusicPlayer.canSeek() && YoutubeMusicPlayer.getDurationMs() > 0L;
    }

    public static boolean isLiveCurrentTrack() {
        return YoutubeMusicPlayer.isPlayerAlive() && YoutubeMusicPlayer.isLive();
    }

    public static void setVolume(float volume) {
        musicVolume = Mth.clamp(volume, 0.0F, 1.0F);
        YoutubeMusicPlayer.setVolume(musicVolume);

        Minecraft mc = Minecraft.getInstance();
        if (musicVolume <= 0.001F) {
            stopDefaultInstance();
        } else if (mc.screen instanceof DurakTableScreen) {
            if (syncedUrl.isEmpty() || YoutubeMusicPlayer.getStatus() == YoutubeMusicPlayer.Status.ERROR) {
                ensureDefaultPlaying();
            }
            if (activeInstance != null) {
                activeInstance.syncVolume(musicVolume);
            }
        }
    }

    public static void ensurePlaying() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DurakTableScreen screen) {
            BlockPos pos = screen.getMenu().getTablePos();
            if (!Objects.equals(activeTablePos, pos)) {
                activeTablePos = pos;
            }
        }
        if (isCustomTrackActive() && YoutubeMusicPlayer.getStatus() != YoutubeMusicPlayer.Status.ERROR) {
            stopDefaultInstance();
            YoutubeMusicPlayer.setVolume(musicVolume);
            if (YoutubeMusicPlayer.isPlayerAlive()) {
                YoutubeMusicPlayer.applyControl(syncedPaused, syncedPositionMs, false);
            }
            return;
        }
        ensureDefaultPlaying();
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
        boolean controlChanged = controlRev != syncedControlRev || paused != syncedPaused;

        activeTablePos = tablePos;
        syncedTrackId = trackId;
        syncedControlRev = controlRev;
        syncedUrl = nextUrl;
        syncedPaused = paused;
        syncedPositionMs = Math.max(0L, positionMs);
        syncedReceivedAtMs = System.currentTimeMillis();
        syncedSetBy = nextSetBy;

        if (nextUrl.isEmpty()) {
            YoutubeMusicPlayer.stop();
            ensureDefaultPlaying();
            return;
        }

        if (!YoutubeMusicPlayer.isBackendAvailable()) {
            ensureDefaultPlaying();
            return;
        }

        stopDefaultInstance();
        YoutubeMusicPlayer.setVolume(musicVolume);

        if (!trackChanged && YoutubeMusicPlayer.isPlayerAlive()) {
            // Instant pause / resume / seek with ZERO reload!
            YoutubeMusicPlayer.applyControl(paused, syncedPositionMs, controlChanged);
            return;
        }

        // Only reload when track changed, player is idle, or user issued an explicit control after an error
        if (trackChanged || controlChanged || YoutubeMusicPlayer.isIdle()) {
            YoutubeMusicPlayer.load(trackId, nextUrl, paused, syncedPositionMs, musicVolume, () ->
                    mc.execute(() -> {
                        if (mc.screen instanceof DurakTableScreen && !syncedUrl.isEmpty()) {
                            ensureDefaultPlaying();
                        }
                    }));
        }
    }

    private static void ensureDefaultPlaying() {
        if (musicVolume <= 0.001F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (activeInstance != null && !activeInstance.isStopped() && mc.getSoundManager().isActive(activeInstance)) {
            activeInstance.syncVolume(musicVolume);
            return;
        }
        stopDefaultInstance();
        TableMusicInstance instance = new TableMusicInstance(musicVolume);
        activeInstance = instance;
        mc.getSoundManager().play(instance);
    }

    private static void stopDefaultInstance() {
        Minecraft mc = Minecraft.getInstance();
        if (activeInstance != null) {
            activeInstance.requestStop();
            mc.getSoundManager().stop(activeInstance);
            activeInstance = null;
        }
    }

    /**
     * Called when closing DurakTableScreen: pauses playback locally WITHOUT releasing the player
     * or clearing the current track progress so reopening resumes instantaneously.
     */
    public static void onScreenClosed() {
        stopDefaultInstance();
        YoutubeMusicPlayer.pauseLocally();
    }

    /**
     * Called on server/world disconnect to release native WATERMeDIA resources cleanly.
     */
    public static void releaseAll() {
        stopDefaultInstance();
        YoutubeMusicPlayer.stop();
        activeTablePos = null;
        syncedTrackId = -1;
        syncedControlRev = -1;
        syncedUrl = "";
        syncedPaused = false;
        syncedPositionMs = 0L;
        syncedReceivedAtMs = 0L;
        syncedSetBy = "";
    }

    public static void stop() {
        onScreenClosed();
    }

    private static final class TableMusicInstance extends AbstractTickableSoundInstance {
        TableMusicInstance(float initialVolume) {
            super(ModSounds.VILLAGE_THEME.get(), SoundSource.RECORDS, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.volume = Math.max(0.001F, initialVolume);
            this.pitch = 1.0F;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
        }

        void syncVolume(float vol) {
            this.volume = Math.max(0.001F, vol);
        }

        void requestStop() {
            this.stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            if (!(mc.screen instanceof DurakTableScreen) || musicVolume <= 0.001F) {
                this.stop();
                if (activeInstance == this) {
                    activeInstance = null;
                }
                return;
            }
            this.volume = Math.max(0.001F, musicVolume);
        }
    }
}
