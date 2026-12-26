package com.durakmod;

import com.durakmod.core.network.CoreNetworking;
import com.durakmod.core.registry.ModBlockEntities;
import com.durakmod.core.registry.ModBlocks;
import com.durakmod.core.registry.ModCreativeTabs;
import com.durakmod.core.registry.ModEntities;
import com.durakmod.core.registry.ModItems;
import com.durakmod.core.registry.ModMenus;
import com.durakmod.core.registry.ModSounds;
import com.durakmod.games.durak.DurakGameModule;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(DurakMod.MOD_ID)
public class DurakMod {
    public static final String MOD_ID = "durakmod";
    public static final Logger LOGGER = LogUtils.getLogger();

    public DurakMod(IEventBus modEventBus) {
        // Register game modules before blocks/networking reference them
        DurakGameModule.register();

        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModSounds.SOUNDS.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(CoreNetworking::registerPayloads);
    }
}
