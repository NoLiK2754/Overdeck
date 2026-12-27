package com.durakmod.games.queenofspades.client;

import com.durakmod.DurakMod;
import com.durakmod.core.client.ClientGameRegistry;
import com.durakmod.games.queenofspades.QueenOfSpadesGameModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client-only registration for Queen of Spades 2D HUD view and 3D tabletop renderer.
 */
@EventBusSubscriber(modid = DurakMod.MOD_ID, value = Dist.CLIENT)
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
    }
}
