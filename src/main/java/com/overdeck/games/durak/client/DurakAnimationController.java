package com.overdeck.games.durak.client;

import com.overdeck.core.registry.ModSounds;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGamePhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;

/**
 * Triggers Durak gameplay SFX on snapshot transitions and manages the 3D bluff-caught flash state.
 * All card rendering is now handled strictly in 3D on the tabletop.
 */
final class DurakAnimationController {
    private int bluffCaughtSlot = -1;
    private long bluffCaughtUntilNs = 0L;

    void triggerBluffCaught(int slotIndex) {
        this.bluffCaughtSlot = slotIndex;
        this.bluffCaughtUntilNs = System.nanoTime() + 1_800_000_000L;
        playSfx(ModSounds.BLUFF_CAUGHT.get(), 1.0F, 0.38F);
    }

    boolean isBluffFlashActive(long nowNs) {
        return nowNs < bluffCaughtUntilNs;
    }

    int getBluffCaughtSlot() {
        return bluffCaughtSlot;
    }

    void onSnapshotUpdated(DurakClientSnapshot prev, DurakClientSnapshot next) {
        if (!prev.phase().isInMatch() && next.phase() == DurakGamePhase.ATTACKING) {
            playSfx(ModSounds.CARD_SHUFFLE.get(), 1.0F, 0.9F);
            return;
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
