package com.durakmod.games.durak.client;

import com.durakmod.DurakMod;
import com.durakmod.core.client.ClientGameRegistry;
import com.durakmod.games.durak.DurakGameModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client-only registration entrypoint for the Durak game module.
 */
@EventBusSubscriber(modid = DurakMod.MOD_ID, value = Dist.CLIENT)
public final class DurakClientModule {
    private DurakClientModule() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ClientGameRegistry.register(DurakGameModule.GAME_ID, DurakTableView::new, new DurakWorldRenderer());
    }
}
