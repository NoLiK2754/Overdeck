package com.durakmod.core.client;

import com.durakmod.DurakMod;
import com.durakmod.core.client.audio.TableMusicManager;
import com.durakmod.core.network.ClientPacketRouter;
import com.durakmod.core.registry.ModBlockEntities;
import com.durakmod.core.registry.ModEntities;
import com.durakmod.core.registry.ModMenus;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Core client-only setup. Strictly free of {@code games.*} imports.
 */
@EventBusSubscriber(modid = DurakMod.MOD_ID, value = Dist.CLIENT)
public final class CoreClientSetup {
    private CoreClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ClientPacketRouter.registerHandler(new ClientPacketHandler());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> TableMusicManager.releaseAll());
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.DURAK_TABLE.get(), TableScreen::new);
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SEAT.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.DURAK_TABLE.get(), TableBlockEntityRenderer::new);
    }
}
