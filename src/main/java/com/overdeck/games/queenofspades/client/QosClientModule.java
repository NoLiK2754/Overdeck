package com.overdeck.games.queenofspades.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.ClientGameRegistry;
import com.overdeck.games.queenofspades.QueenOfSpadesGameModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Client-only registration for Queen of Spades 2D HUD view and 3D tabletop renderer.
 */
@EventBusSubscriber(modid = OverdeckMod.MOD_ID, value = Dist.CLIENT)
public final class QosClientModule {
    private QosClientModule() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ClientGameRegistry.register(
                QueenOfSpadesGameModule.GAME_ID,
                QosTableView::new,
                new QosWorldRenderer()
        ));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> QosTable3DInteraction.clearState());
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel().isClientSide()) {
                QosTable3DInteraction.clearState();
            }
        });
    }
}
