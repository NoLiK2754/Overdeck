package com.overdeck.core.table;

import com.overdeck.OverdeckMod;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative registry of all table games available to {@code TableBlockEntity} and {@code CoreNetworking}.
 */
public final class TableGameRegistry {
    public static final ResourceLocation DEFAULT_GAME_ID =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "durak");

    private static final Map<ResourceLocation, TableGameDefinition<?, ?, ?, ?, ?>> DEFINITIONS =
            new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, TableGameDefinition<?, ?, ?, ?, ?>> ORDERED =
            new LinkedHashMap<>();
    private static volatile Collection<TableGameDefinition<?, ?, ?, ?, ?>> orderedView = Collections.emptyList();

    private TableGameRegistry() {
    }

    public static synchronized void register(TableGameDefinition<?, ?, ?, ?, ?> definition) {
        Objects.requireNonNull(definition, "definition");
        ResourceLocation id = Objects.requireNonNull(definition.id(), "definition.id()");
        DEFINITIONS.put(id, definition);
        ORDERED.put(id, definition);
        orderedView = Collections.unmodifiableList(new ArrayList<>(ORDERED.values()));
    }

    @Nullable
    public static TableGameDefinition<?, ?, ?, ?, ?> get(ResourceLocation id) {
        return id != null ? DEFINITIONS.get(id) : null;
    }

    public static TableGameDefinition<?, ?, ?, ?, ?> getOrDefault(ResourceLocation id) {
        TableGameDefinition<?, ?, ?, ?, ?> def = id != null ? DEFINITIONS.get(id) : null;
        if (def != null) {
            return def;
        }
        return getOrThrow(DEFAULT_GAME_ID);
    }

    public static TableGameDefinition<?, ?, ?, ?, ?> getOrThrow(ResourceLocation id) {
        TableGameDefinition<?, ?, ?, ?, ?> def = id != null ? DEFINITIONS.get(id) : null;
        if (def == null) {
            throw new IllegalStateException("Unregistered table game: " + id);
        }
        return def;
    }

    public static Collection<TableGameDefinition<?, ?, ?, ?, ?>> all() {
        return orderedView;
    }
}
