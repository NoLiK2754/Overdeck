package com.durakmod.core.registry;

import com.durakmod.DurakMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, DurakMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> DURAK_TAB = CREATIVE_TABS.register("durak_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.durakmod"))
                    .icon(() -> new ItemStack(ModItems.DURAK_TABLE.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.DURAK_TABLE.get());
                        output.accept(ModItems.DURAK_CHAIR.get());
                        output.accept(ModItems.RADIO.get());
                    })
                    .build());

    private ModCreativeTabs() {
    }
}
