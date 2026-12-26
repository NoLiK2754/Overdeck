package com.durakmod.games.durak;

import com.durakmod.DurakMod;
import com.durakmod.core.table.TableGameRegistry;
import com.durakmod.games.durak.common.DurakGameDefinition;
import net.minecraft.resources.ResourceLocation;

/**
 * Common entrypoint for the Durak card game module.
 */
public final class DurakGameModule {
    public static final ResourceLocation GAME_ID =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak");

    private DurakGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new DurakGameDefinition());
    }
}
