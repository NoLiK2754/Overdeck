package com.overdeck.games.durak.client;

import com.overdeck.core.registry.ModSounds;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGamePhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Triggers Durak gameplay SFX on snapshot transitions, magnifier interactions,
 * and manages the 3D bluff-caught flash state.
 */
final class DurakAnimationController {
    private int bluffCaughtSlot = -1;
    private long bluffCaughtUntilNs = 0L;

    void triggerBluffCaught(int slotIndex) {
        this.bluffCaughtSlot = slotIndex;
        this.bluffCaughtUntilNs = System.nanoTime() + 1_800_000_000L;
        // CRITICAL: preserve the exact existing bluff-caught SFX
        playSfx(ModSounds.BLUFF_CAUGHT.get(), 1.0F, 0.38F);
    }

    boolean isBluffFlashActive(long nowNs) {
        return nowNs < bluffCaughtUntilNs;
    }

    int getBluffCaughtSlot() {
        return bluffCaughtSlot;
    }

    void playMagnifierPickupSelf() {
        playSfx(SoundEvents.SPYGLASS_USE, 1.15F, 0.7F);
    }

    void playMagnifierDropSelf() {
        playSfx(SoundEvents.SPYGLASS_STOP_USING, 1.0F, 0.5F);
    }

    void playMagnifierFocusChime() {
        playSfx(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6F, 0.15F);
    }

    void playMagnifierForeignLocked() {
        playSfx(SoundEvents.CHEST_LOCKED, 1.4F, 0.35F);
    }

    void playMagnifierMiss(int missesNow, boolean locked) {
        if (locked) {
            playSfx(SoundEvents.GLASS_BREAK, 1.05F, 0.75F);
            playSfx(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6F, 0.8F);
        } else {
            float glassVol = 0.22F + 0.08F * missesNow;
            float glassPitch = 1.65F - 0.12F * missesNow;
            float bassPitch = 0.85F - 0.05F * missesNow;
            playSfx(SoundEvents.GLASS_HIT, glassPitch, glassVol);
            playSfx(SoundEvents.NOTE_BLOCK_BASS.value(), bassPitch, 0.45F);
        }
    }

    void playMagnifierBaseLockedClick() {
        playSfx(SoundEvents.UI_BUTTON_CLICK.value(), 0.6F, 0.3F);
    }

    void playMagnifierRestored() {
        playSfx(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 0.35F);
    }

    void onSnapshotUpdated(DurakClientSnapshot prev, DurakClientSnapshot next) {
        // New game started: restore magnifier glint & chime if damaged in previous game
        if (!prev.phase().isInMatch() && next.phase() == DurakGamePhase.ATTACKING) {
            playSfx(ModSounds.CARD_SHUFFLE.get(), 1.0F, 0.9F);
            if (!next.spectator() && next.bluffEnabled()
                    && prev.magnifierMissesThisGame() > 0 && next.magnifierMissesThisGame() == 0) {
                DurakMagnifierRenderer.triggerRestoreGlint();
                playMagnifierRestored();
            }
            return;
        }

        // Local magnifier pickup / drop SFX transitions
        if (!prev.holdingMagnifier() && next.holdingMagnifier()) {
            playMagnifierPickupSelf();
        } else if (prev.holdingMagnifier() && !next.holdingMagnifier()) {
            boolean brokeJustNow = next.magnifierMissesThisGame() >= next.maxMagnifierMisses()
                    && prev.magnifierMissesThisGame() < prev.maxMagnifierMisses();
            if (!brokeJustNow) {
                playMagnifierDropSelf();
            }
        }

        if (!prev.tableSlots().isEmpty() && next.tableSlots().isEmpty() && next.phase() != DurakGamePhase.FINISHED) {
            playSfx(ModSounds.CARD_SWEEP.get(), 1.0F, 0.85F);
            return;
        }

        if (next.tableSlots().size() > prev.tableSlots().size()) {
            playSfx(ModSounds.CARD_PLAY.get(), 0.96F + (float) Math.random() * 0.08F, 0.88F);
        }

        int shared = Math.min(prev.tableSlots().size(), next.tableSlots().size());
        for (int i = 0; i < shared; i++) {
            if (prev.tableSlots().get(i).defenseCard() == null && next.tableSlots().get(i).defenseCard() != null) {
                playSfx(ModSounds.CARD_PLAY.get(), 1.04F + (float) Math.random() * 0.08F, 0.90F);
                break;
            }
        }

        if (next.deckCount() < prev.deckCount()) {
            playSfx(ModSounds.CARD_DRAW.get(), 0.95F + (float) Math.random() * 0.10F, 0.85F);
        }
    }

    void playSfx(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
