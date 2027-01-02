package com.overdeck.games.kozel.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.ClientGameRegistry;
import com.overdeck.games.kozel.KozelGameModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Client-only registration for 24-card Kozel 2D HUD view and 3D tabletop renderer.
 */
@EventBusSubscriber(modid = OverdeckMod.MOD_ID, value = Dist.CLIENT)
public final class KozelClientModule {
    private KozelClientModule() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        KozelWorldRenderer worldRenderer = new KozelWorldRenderer();
        event.enqueueWork(() -> ClientGameRegistry.register(
                KozelGameModule.GAME_ID,
                KozelTableView::new,
                worldRenderer
        ));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            KozelTable3DInteraction.clearState();
            worldRenderer.clearAll();
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel().isClientSide()) {
                KozelTable3DInteraction.clearState();
                worldRenderer.clearAll();
            }
        });
    }
}
