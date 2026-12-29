package com.overdeck.core.registry;

import com.overdeck.OverdeckMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, OverdeckMod.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> VILLAGE_THEME = register("music.village_theme");
    public static final DeferredHolder<SoundEvent, SoundEvent> CARD_PLAY = register("sfx.card_play");
    public static final DeferredHolder<SoundEvent, SoundEvent> CARD_DRAW = register("sfx.card_draw");
    public static final DeferredHolder<SoundEvent, SoundEvent> CARD_SHUFFLE = register("sfx.card_shuffle");
    public static final DeferredHolder<SoundEvent, SoundEvent> CARD_SWEEP = register("sfx.card_sweep");
    public static final DeferredHolder<SoundEvent, SoundEvent> CARD_SELECT = register("sfx.card_select");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLUFF_CAUGHT = register("sfx.bluff_caught");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, name)));
    }

    private ModSounds() {
    }
}
