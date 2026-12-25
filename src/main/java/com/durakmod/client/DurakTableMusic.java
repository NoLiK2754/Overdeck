package com.durakmod.client;

import com.durakmod.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Client-side manager for the looping Durak table background music ("Деревня дураков" style)
 * with live volume control and automatic start/stop when opening/closing DurakTableScreen.
 */
public final class DurakTableMusic {
    private static float musicVolume = 0.45F;
    @Nullable
    private static TableMusicInstance activeInstance;

    private DurakTableMusic() {
    }

    public static float getVolume() {
        return musicVolume;
    }

    public static void setVolume(float volume) {
        musicVolume = Mth.clamp(volume, 0.0F, 1.0F);
        Minecraft mc = Minecraft.getInstance();
        if (musicVolume <= 0.001F) {
            stop();
        } else if (mc.screen instanceof DurakTableScreen) {
            ensurePlaying();
            if (activeInstance != null) {
                activeInstance.syncVolume(musicVolume);
            }
        }
    }

    public static void ensurePlaying() {
        if (musicVolume <= 0.001F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (activeInstance != null && !activeInstance.isStopped() && mc.getSoundManager().isActive(activeInstance)) {
            activeInstance.syncVolume(musicVolume);
            return;
        }
        stop();
        TableMusicInstance instance = new TableMusicInstance(musicVolume);
        activeInstance = instance;
        mc.getSoundManager().play(instance);
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (activeInstance != null) {
            activeInstance.requestStop();
            mc.getSoundManager().stop(activeInstance);
            activeInstance = null;
        }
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
