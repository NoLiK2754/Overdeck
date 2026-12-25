package com.durakmod;

import com.durakmod.network.ModNetworking;
import com.durakmod.registry.ModBlockEntities;
import com.durakmod.registry.ModBlocks;
import com.durakmod.registry.ModCreativeTabs;
import com.durakmod.registry.ModEntities;
import com.durakmod.registry.ModItems;
import com.durakmod.registry.ModMenus;
import com.durakmod.registry.ModSounds;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(DurakMod.MOD_ID)
public class DurakMod {
    public static final String MOD_ID = "durakmod";
    public static final Logger LOGGER = LogUtils.getLogger();

    public DurakMod(IEventBus modEventBus) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModSounds.SOUNDS.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(ModNetworking::registerPayloads);
    }
}
