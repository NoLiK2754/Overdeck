package com.overdeck.games.durak.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.ClientGameRegistry;
import com.overdeck.games.durak.DurakGameModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Client-only registration entrypoint for the Durak game module.
 */
@EventBusSubscriber(modid = OverdeckMod.MOD_ID, value = Dist.CLIENT)
public final class DurakClientModule {
    private DurakClientModule() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ClientGameRegistry.register(
                DurakGameModule.GAME_ID, DurakTableView::new, new DurakWorldRenderer()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> clearAllClientState());
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel().isClientSide()) {
                clearAllClientState();
            }
        });
    }

    private static void clearAllClientState() {
        DurakCardFlightAnimator.clearAll();
        DurakMagnifierRenderer.clear();
        DurakTable3DInteraction.clearState();
    }
}
