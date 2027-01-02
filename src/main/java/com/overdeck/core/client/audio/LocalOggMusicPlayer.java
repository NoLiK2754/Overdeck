package com.overdeck.core.client.audio;

import com.overdeck.core.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Streaming OpenAL player for the built-in table theme ({@code village_theme.ogg}) backed directly
 * by Minecraft's {@link SoundManager} ({@code "stream": true} in {@code sounds.json}).
 *
 * Keeps 0 MB of permanent decoded PCM in Java heap, spawns zero background audio threads,
 * and respects Minecraft's audio device selection, mixer sliders, and resource-pack reloads.
 */
public final class LocalOggMusicPlayer {
    private static final long DURATION_MS = 45_100L;

    private static volatile boolean paused = true;
    private static volatile float volume = 0.10F;
    private static volatile long positionMs = 0L;
    private static volatile long playAnchorMs = 0L;

    @Nullable
    private static StreamingThemeSound activeSound;

    private LocalOggMusicPlayer() {
    }

    /**
     * No-op under streaming OpenAL: Minecraft streams {@code village_theme.ogg} on demand without
     * retaining a full decoded PCM buffer in RAM.
     */
    public static void preloadAsync() {
    }

    public static void setVolume(float vol) {
        float clamped = Mth.clamp(vol, 0.0F, 1.0F);
        volume = clamped;
        StreamingThemeSound s = activeSound;
        if (s != null) {
            s.setTargetVolume(clamped);
        }
        if (!paused && clamped > 0.001F) {
            ensureSoundPlayingOnClient();
        }
    }

    public static void applyControl(boolean targetPaused, long targetPosMs, boolean forceSeek) {
        long now = System.currentTimeMillis();
        boolean wasPaused = paused;
        if (!wasPaused) {
            positionMs = getTimeMs();
        }
        paused = targetPaused;
        if (targetPosMs >= 0L) {
            long currentMs = positionMs;
            boolean shouldSeek = forceSeek
                    || (wasPaused != targetPaused && Math.abs(currentMs - targetPosMs) > 1500L);
            if (shouldSeek) {
                positionMs = Math.max(0L, targetPosMs) % DURATION_MS;
            }
        }
        if (paused) {
            stopSoundOnClient();
        } else {
            playAnchorMs = now;
            if (volume > 0.001F) {
                ensureSoundPlayingOnClient();
            }
        }
    }

    public static void pauseLocally() {
        if (!paused) {
            positionMs = getTimeMs();
        }
        paused = true;
        stopSoundOnClient();
    }

    public static void stop() {
        paused = true;
        positionMs = 0L;
        playAnchorMs = 0L;
        stopSoundOnClient();
    }

    public static void release() {
        stop();
    }

    public static boolean isPaused() {
        return paused;
    }

    public static long getDurationMs() {
        return DURATION_MS;
    }

    public static long getTimeMs() {
        if (paused) {
            return Math.max(0L, positionMs % DURATION_MS);
        }
        long elapsed = Math.max(0L, System.currentTimeMillis() - playAnchorMs);
        return (positionMs + elapsed) % DURATION_MS;
    }

    private static void ensureSoundPlayingOnClient() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        if (!mc.isSameThread()) {
            mc.execute(LocalOggMusicPlayer::ensureSoundPlayingOnClient);
            return;
        }
        if (paused || volume <= 0.001F) {
            return;
        }
        SoundManager sm = mc.getSoundManager();
        if (activeSound != null && !activeSound.isStopped() && sm.isActive(activeSound)) {
            activeSound.setTargetVolume(volume);
            return;
        }
        if (activeSound != null) {
            activeSound.stopNow();
            sm.stop(activeSound);
        }
        StreamingThemeSound next = new StreamingThemeSound(volume);
        activeSound = next;
        sm.play(next);
    }

    private static void stopSoundOnClient() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            activeSound = null;
            return;
        }
        if (!mc.isSameThread()) {
            mc.execute(LocalOggMusicPlayer::stopSoundOnClient);
            return;
        }
        StreamingThemeSound s = activeSound;
        activeSound = null;
        if (s != null) {
            s.stopNow();
            mc.getSoundManager().stop(s);
        }
    }

    private static final class StreamingThemeSound extends AbstractTickableSoundInstance {
        private int silentTicks = 0;

        StreamingThemeSound(float initialVolume) {
            super(ModSounds.VILLAGE_THEME.get(), SoundSource.RECORDS, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
            this.x = 0.0D;
            this.y = 0.0D;
            this.z = 0.0D;
            this.volume = Math.max(0.001F, initialVolume);
            this.pitch = 1.0F;
        }

        void setTargetVolume(float v) {
            this.volume = Math.max(0.0F, v);
        }

        void stopNow() {
            this.stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public boolean canPlaySound() {
            return !paused;
        }

        @Override
        public void tick() {
            if (paused || activeSound != this) {
                this.stop();
                return;
            }
            float target = LocalOggMusicPlayer.volume;
            this.volume = target;
            if (target <= 0.001F) {
                silentTicks++;
                if (silentTicks >= 100) {
                    // Release OpenAL channel after 5 seconds out of earshot; resumes automatically on re-entry.
                    this.stop();
                    if (activeSound == this) {
                        activeSound = null;
                    }
                }
            } else {
                silentTicks = 0;
            }
        }
    }
}
