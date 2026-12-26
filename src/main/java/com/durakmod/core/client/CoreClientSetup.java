package com.durakmod.core.client;

import com.durakmod.DurakMod;
import com.durakmod.core.client.audio.TableMusicManager;
import com.durakmod.core.client.camera.TableCameraManager;
import com.durakmod.core.client.camera.TableCameraRaycaster;
import com.durakmod.core.network.ClientPacketRouter;
import com.durakmod.core.network.payload.TableReopenPayload;
import com.durakmod.core.registry.ModBlockEntities;
import com.durakmod.core.registry.ModEntities;
import com.durakmod.core.registry.ModMenus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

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
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            TableMusicManager.releaseAll();
            TableCameraManager.onLoggingOut();
            TableCameraRaycaster.reset();
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> TableCameraManager.onClientTickPost());
        NeoForge.EVENT_BUS.addListener(TableCameraRaycaster::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Pre e) -> {
            if (Minecraft.getInstance().screen instanceof TableScreen || TableCameraManager.isTopDownActive()) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> {
            if (Minecraft.getInstance().screen instanceof TableScreen || TableCameraManager.isTopDownActive()) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Pre e) -> {
            if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                    && e.getAction() == GLFW.GLFW_PRESS
                    && TableCameraManager.isFreeLookActive()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen == null && mc.player != null && TableCameraManager.canUseTopDown(mc.player)) {
                    e.setCanceled(true);
                    BlockPos pos = TableCameraManager.exitFreeLookAndAimAtTable();
                    if (pos != null) {
                        PacketDistributor.sendToServer(new TableReopenPayload(pos));
                    }
                }
            }
        });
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
