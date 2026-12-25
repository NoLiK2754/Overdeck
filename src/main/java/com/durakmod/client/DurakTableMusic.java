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
 * Client-side manager for Durak table background music (default looping track or synced YouTube stream)
 * with live volume control and automatic start/stop when opening/closing DurakTableScreen.
 */
public final class DurakTableMusic {
    private static float musicVolume = 0.45F;
    @Nullable
    private static TableMusicInstance activeInstance;

    @Nullable
    private static BlockPos activeTablePos;
    private static int syncedTrackId = -1;
    private static String syncedUrl = "";
    private static long syncedStartedAtMs = 0L;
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

    public static YoutubeMusicPlayer.Status getYoutubeStatus() {
        return YoutubeMusicPlayer.getStatus();
    }

    public static String getYoutubeTitle() {
        return YoutubeMusicPlayer.getCurrentTitle();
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
            activeTablePos = screen.getMenu().getTablePos();
        }
        if (!syncedUrl.isEmpty()
                && YoutubeMusicPlayer.isBackendAvailable()
                && YoutubeMusicPlayer.getStatus() != YoutubeMusicPlayer.Status.ERROR) {
            stopDefaultInstance();
            YoutubeMusicPlayer.setVolume(musicVolume);
            if (YoutubeMusicPlayer.isIdle()) {
                startYoutubeSynced(syncedTrackId, syncedUrl, syncedStartedAtMs);
            }
            return;
        }
        ensureDefaultPlaying();
    }

    public static void applySyncedTrack(BlockPos tablePos,
                                        int trackId,
                                        String youtubeUrl,
                                        long startedAtMs,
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

        activeTablePos = tablePos;
        boolean changed = !sameTable || trackId != syncedTrackId || !Objects.equals(nextUrl, syncedUrl);
        syncedTrackId = trackId;
        syncedUrl = nextUrl;
        syncedStartedAtMs = startedAtMs;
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

        if (changed || YoutubeMusicPlayer.isIdle()) {
            stopDefaultInstance();
            startYoutubeSynced(trackId, nextUrl, startedAtMs);
        }
    }

    private static void startYoutubeSynced(int trackId, String url, long startedAtMs) {
        Minecraft mc = Minecraft.getInstance();
        YoutubeMusicPlayer.play(trackId, url, startedAtMs, musicVolume, () ->
                mc.execute(() -> {
                    if (mc.screen instanceof DurakTableScreen && !syncedUrl.isEmpty()) {
                        ensureDefaultPlaying();
                    }
                }));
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

    public static void stop() {
        stopDefaultInstance();
        YoutubeMusicPlayer.stop();
        activeTablePos = null;
        syncedTrackId = -1;
        syncedUrl = "";
        syncedStartedAtMs = 0L;
        syncedSetBy = "";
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
