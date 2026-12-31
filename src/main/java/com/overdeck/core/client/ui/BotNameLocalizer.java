package com.overdeck.core.client.ui;

import com.overdeck.core.lobby.BotIdentityRegistry;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Client-side helper that resolves canonical or legacy bot names into the active Minecraft language.
 */
public final class BotNameLocalizer {
    private BotNameLocalizer() {
    }

    public static String localize(@Nullable UUID uuid, @Nullable String rawName) {
        return BotIdentityRegistry.localizeBotName(
                uuid,
                rawName,
                key -> Component.translatable(key).getString(),
                (key, orig) -> Component.translatable(key, orig).getString()
        );
    }

    public static String localize(@Nullable String rawName) {
        return localize(null, rawName);
    }
}
