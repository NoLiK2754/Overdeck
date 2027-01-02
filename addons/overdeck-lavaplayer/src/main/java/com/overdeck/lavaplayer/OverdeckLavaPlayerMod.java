package com.overdeck.lavaplayer;

import com.overdeck.core.client.audio.RadioBackendState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Optional client-side addon mod providing the LavaPlayer + {@code youtube-source} OpenAL
 * streaming audio backend for Overdeck radios.
 * Initializes LavaPlayer lazily on first radio playback so clients that never use radios
 * spawn zero background threads or HTTP pools.
 */
@Mod(value = OverdeckLavaPlayerMod.MOD_ID, dist = Dist.CLIENT)
public final class OverdeckLavaPlayerMod {
    public static final String MOD_ID = "overdeck_lavaplayer";

    public OverdeckLavaPlayerMod(IEventBus modBus) {
        modBus.addListener(this::onClientSetup);
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        if (LavaPlayerEngine.checkClassesPresent()) {
            RadioBackendState.registerLavaPlayerFactory(LavaPlayerChannel::new);
            LavaPlayerEngine.registerShutdownHookOnce();
        }
    }
}
