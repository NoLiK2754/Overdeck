package com.durakmod.core.client;

import com.durakmod.DurakMod;
import com.durakmod.core.client.audio.TableMusicManager;
import com.durakmod.core.client.camera.TableCameraManager;
import com.durakmod.core.client.camera.TableCameraRaycaster;
import com.durakmod.core.client.camera.TableRadioInteraction;
import com.durakmod.core.client.radio.StandaloneRadioManager;
import com.durakmod.core.client.ui.RadioMusicScreen;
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
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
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
            StandaloneRadioManager.releaseAll();
            TableCameraManager.onLoggingOut();
            TableCameraRaycaster.reset();
            TableRadioInteraction.clear();
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel().isClientSide()) {
                TableMusicManager.releaseAll();
                StandaloneRadioManager.releaseAll();
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            TableCameraManager.onClientTickPost();
            TableMusicManager.onClientTickPost();
            StandaloneRadioManager.onClientTickPost();
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null && !(mc.screen instanceof TableScreen)) {
                TableRadioInteraction.clear();
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            TableCameraRaycaster.onRenderLevelStage(e);
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                TableMusicManager.onRenderFrame();
                if (Minecraft.getInstance().screen == null) {
                    TableRadioInteraction.updateFromPlayerCrosshair();
                }
            }
        });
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
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof TableScreen || TableCameraManager.isTopDownActive()) {
                e.setFOV(110.0D);
            }
        });
        NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Pre e) -> {
            if (e.getAction() == GLFW.GLFW_PRESS
                    && ModKeyMappings.matchesMouse(ModKeyMappings.TABLE_INTERACT.get(), e.getButton())
                    && handleWorldTableInteract()) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((InputEvent.Key e) -> {
            if (e.getAction() == GLFW.GLFW_PRESS
                    && ModKeyMappings.matchesKey(ModKeyMappings.TABLE_INTERACT.get(), e.getKey(), e.getScanCode())) {
                handleWorldTableInteract();
            }
        });
    }

    private static boolean handleWorldTableInteract() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) {
            return false;
        }
        TableRadioInteraction.updateFromPlayerCrosshair();
        BlockPos radioTable = TableRadioInteraction.getHoveredRadioTablePos();
        if (radioTable != null) {
            mc.setScreen(new RadioMusicScreen(radioTable));
            return true;
        }
        if (TableCameraManager.isFreeLookActive() && TableCameraManager.canUseTopDown(mc.player)) {
            BlockPos pos = TableCameraManager.exitFreeLookAndAimAtTable();
            if (pos != null) {
                PacketDistributor.sendToServer(new TableReopenPayload(pos));
            }
            return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(ModKeyMappings.TABLE_INTERACT.get());
        event.register(ModKeyMappings.TOGGLE_POV.get());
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
