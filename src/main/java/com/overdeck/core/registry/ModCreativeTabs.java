package com.overdeck.core.registry;

import com.overdeck.OverdeckMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, OverdeckMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> OVERDECK_TAB = CREATIVE_TABS.register("overdeck_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.overdeck"))
                    .icon(() -> new ItemStack(ModItems.CARD_TABLE.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.CARD_TABLE.get());
                        output.accept(ModItems.CARD_CHAIR.get());
                        output.accept(ModItems.RADIO.get());
                    })
                    .build());

    private ModCreativeTabs() {
    }
}
