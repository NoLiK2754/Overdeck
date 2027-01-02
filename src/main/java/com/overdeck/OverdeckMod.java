package com.overdeck;

import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.network.CoreNetworking;
import com.overdeck.core.radio.ActiveRadioManager;
import com.overdeck.core.radio.RadioBackendSavedData;
import com.overdeck.core.registry.ModBlockEntities;
import com.overdeck.core.registry.ModBlocks;
import com.overdeck.core.registry.ModCreativeTabs;
import com.overdeck.core.registry.ModEntities;
import com.overdeck.core.registry.ModItems;
import com.overdeck.core.registry.ModMenus;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.table.entity.SeatEntity;
import com.overdeck.games.chest.ChestGameModule;
import com.overdeck.games.devyatka.DevyatkaGameModule;
import com.overdeck.games.durak.DurakGameModule;
import com.overdeck.games.kozel.KozelGameModule;
import com.overdeck.games.poker.PokerGameModule;
import com.overdeck.games.queenofspades.QueenOfSpadesGameModule;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(OverdeckMod.MOD_ID)
public class OverdeckMod {
    public static final String MOD_ID = "overdeck";
    public static final Logger LOGGER = LogUtils.getLogger();

    public OverdeckMod(IEventBus modEventBus) {
        // Register game modules before blocks/networking reference them
        DurakGameModule.register();
        QueenOfSpadesGameModule.register();
        DevyatkaGameModule.register();
        ChestGameModule.register();
        KozelGameModule.register();
        PokerGameModule.register();
        GameCatalogRegistry.registerUpcomingShowcaseGames();

        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModSounds.SOUNDS.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(CoreNetworking::registerPayloads);

        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> ActiveRadioManager.clear());
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> ActiveRadioManager.clear());
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer sp) {
                RadioBackendSavedData.syncToPlayer(sp);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer sp && sp.getVehicle() instanceof SeatEntity seat) {
                BlockPos chairPos = seat.getChairPos();
                boolean serverStopping = sp.server != null && !sp.server.isRunning();
                sp.stopRiding();
                if (!seat.isVehicle()) {
                    seat.discard();
                }
                if (!serverStopping) {
                    TableBlockEntity.notifyNearbyTables(sp.level(), chairPos, sp.getUUID());
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 40 == 0) {
                ActiveRadioManager.validateAll(e.getServer());
            }
        });
    }
}
