package com.overdeck.core.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.audio.RadioBackendState;
import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.camera.TableChipsInteraction;
import com.overdeck.core.client.camera.TableRadioInteraction;
import com.overdeck.core.client.radio.StandaloneRadioManager;
import com.overdeck.core.client.render.CardRenderTypes;
import com.overdeck.core.client.render.DeckStyleRegistry;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableDealAnimator;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.client.ui.RadioMusicScreen;
import com.overdeck.core.network.ClientPacketRouter;
import com.overdeck.core.network.payload.TableReopenPayload;
import com.overdeck.core.registry.ModBlockEntities;
import com.overdeck.core.registry.ModEntities;
import com.overdeck.core.registry.ModMenus;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.entity.SeatEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Core client-only setup. Strictly free of {@code games.*} imports.
 */
@EventBusSubscriber(modid = OverdeckMod.MOD_ID, value = Dist.CLIENT)
public final class CoreClientSetup {
    @Nullable
    private static Player hiddenHandPlayer;
    private static int hiddenHandSlot = -1;
    private static ItemStack savedMainHand = ItemStack.EMPTY;
    private static ItemStack savedOffHand = ItemStack.EMPTY;

    private CoreClientSetup() {
    }

    public static boolean isPlayerSeatedAtTable(@Nullable Player player) {
        if (player == null || player.level() == null) {
            return false;
        }
        if (player.getVehicle() instanceof SeatEntity seat) {
            return TableChairSlots.findTablePosForChair(player.level(), seat.getChairPos()) != null;
        }
        return false;
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        DeckStyleRegistry.registerDefaults();
        OverdeckClientConfig.load();
        ClientPacketRouter.registerHandler(new ClientPacketHandler());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            clearClientSessionState(true);
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel().isClientSide()) {
                clearClientSessionState(false);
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
            if (Minecraft.getInstance().screen instanceof TableScreen || TableCameraManager.isTableCameraActive()) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof TableScreen || TableCameraManager.isTableCameraActive() || isPlayerSeatedAtTable(mc.player)) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (RenderPlayerEvent.Pre e) -> {
            if (e.getEntity() == Minecraft.getInstance().player && TableCameraManager.isSeatedPovActive()) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (RenderPlayerEvent.Pre e) -> {
            if (e.isCanceled()) {
                return;
            }
            Player target = e.getEntity();
            if (!isPlayerSeatedAtTable(target)) {
                return;
            }
            Inventory inv = target.getInventory();
            int slot = inv.selected;
            if (slot >= 0 && slot < inv.items.size()) {
                hiddenHandPlayer = target;
                hiddenHandSlot = slot;
                savedMainHand = inv.items.get(slot);
                savedOffHand = inv.offhand.get(0);
                inv.items.set(slot, ItemStack.EMPTY);
                inv.offhand.set(0, ItemStack.EMPTY);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (RenderPlayerEvent.Post e) -> {
            Player target = e.getEntity();
            if (hiddenHandPlayer == target) {
                Inventory inv = target.getInventory();
                if (hiddenHandSlot >= 0 && hiddenHandSlot < inv.items.size()) {
                    inv.items.set(hiddenHandSlot, savedMainHand);
                }
                inv.offhand.set(0, savedOffHand);
                hiddenHandPlayer = null;
                hiddenHandSlot = -1;
                savedMainHand = ItemStack.EMPTY;
                savedOffHand = ItemStack.EMPTY;
            }
        });
        if (ModList.get().isLoaded("ftblibrary")) {
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ScreenEvent.Init.Post e) -> {
                if (e.getScreen() instanceof TableScreen || isPlayerSeatedAtTable(Minecraft.getInstance().player)) {
                    for (GuiEventListener listener : List.copyOf(e.getListenersList())) {
                        if (listener.getClass().getName().startsWith("dev.ftb.mods.")) {
                            e.removeListener(listener);
                        }
                    }
                }
            });
        }
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> {
            TableCameraManager.onRenderFrame();
        });
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> {
            if (TableCameraManager.isTopDownActive()) {
                e.setFOV(TableCameraManager.getTopDownFov());
            } else if (TableCameraManager.isSeatedPovActive()) {
                e.setFOV(TableCameraManager.SEATED_POV_FOV);
            }
        });
        NeoForge.EVENT_BUS.addListener((InputEvent.MouseScrollingEvent e) -> {
            if (TableCameraManager.isTopDownActive()) {
                e.setCanceled(true);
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

    private static void clearClientSessionState(boolean loggingOut) {
        TableMusicManager.releaseAll();
        StandaloneRadioManager.releaseAll();
        if (loggingOut) {
            RadioBackendState.reset();
            TableCameraManager.onLoggingOut();
        }
        TableCameraRaycaster.reset();
        TableRadioInteraction.clearAll();
        TableChipsInteraction.clear();
        TableVisualSyncState.clearAll();
        TableDealAnimator.clearAll();
        TableParticipantRenderer.clearAll();
        LocalHand3DController.resetManualHandTucked();
        hiddenHandPlayer = null;
        hiddenHandSlot = -1;
        savedMainHand = ItemStack.EMPTY;
        savedOffHand = ItemStack.EMPTY;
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
        event.register(ModKeyMappings.SORT_HAND.get());
        event.register(ModKeyMappings.MANUAL_SORT_HAND.get());
        event.register(ModKeyMappings.TOGGLE_FOCUS_HUD.get());
        event.register(ModKeyMappings.TOGGLE_HIDE_HAND.get());
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.CARD_TABLE.get(), TableScreen::new);
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SEAT.get(), NoopRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CARD_TABLE.get(), TableBlockEntityRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                manager -> CardRenderTypes.clearMipmapCache());
    }
}
