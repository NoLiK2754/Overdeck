package com.overdeck.core.client;

import com.overdeck.core.game.TableWorldState;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Client-only registry mapping each {@code gameId} to its 2D {@link TableGameView} factory
 * and 3D {@link TableGameWorldRenderer}.
 */
public final class ClientGameRegistry {
    private static final Map<ResourceLocation, Supplier<TableGameView<?>>> VIEW_FACTORIES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, TableGameWorldRenderer<?>> WORLD_RENDERERS = new LinkedHashMap<>();

    private ClientGameRegistry() {
    }

    public static synchronized void register(ResourceLocation gameId,
                                             Supplier<TableGameView<?>> viewFactory,
                                             TableGameWorldRenderer<?> worldRenderer) {
        Objects.requireNonNull(gameId, "gameId");
        Objects.requireNonNull(viewFactory, "viewFactory");
        Objects.requireNonNull(worldRenderer, "worldRenderer");
        VIEW_FACTORIES.put(gameId, viewFactory);
        WORLD_RENDERERS.put(gameId, worldRenderer);
    }

    @Nullable
    public static synchronized TableGameView<?> createView(ResourceLocation gameId) {
        Supplier<TableGameView<?>> factory = VIEW_FACTORIES.get(gameId);
        return factory != null ? factory.get() : null;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public static synchronized TableGameWorldRenderer<TableWorldState> getWorldRenderer(ResourceLocation gameId) {
        return (TableGameWorldRenderer<TableWorldState>) WORLD_RENDERERS.get(gameId);
    }
}
