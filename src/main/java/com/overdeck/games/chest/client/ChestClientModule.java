package com.overdeck.games.chest.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.ClientGameRegistry;
import com.overdeck.games.chest.ChestGameModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Client-only registration for Sunduchok (Chest) 2D HUD view and 3D tabletop renderer.
 */
@EventBusSubscriber(modid = OverdeckMod.MOD_ID, value = Dist.CLIENT)
public final class ChestClientModule {
    private ChestClientModule() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ClientGameRegistry.register(
                ChestGameModule.GAME_ID,
                ChestTableView::new,
                new ChestWorldRenderer()
        ));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ChestTable3DInteraction.clearState());
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel().isClientSide()) {
                ChestTable3DInteraction.clearState();
            }
        });
    }
}
