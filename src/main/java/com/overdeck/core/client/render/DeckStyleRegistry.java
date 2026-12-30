package com.overdeck.core.client.render;

import com.overdeck.core.client.OverdeckClientConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Client-side registry of available playing-card deck styles and the active local selection.
 * Adding a new deck style only requires adding assets under {@code textures/gui/decks/<id>/},
 * registering a {@link DeckStyle} here, and adding matching translation keys.
 */
public final class DeckStyleRegistry {
    public static final String DEFAULT_STYLE_ID = "classic";

    private static final Map<String, DeckStyle> STYLES = new LinkedHashMap<>();
    private static String activeStyleId = DEFAULT_STYLE_ID;
    private static boolean defaultsRegistered = false;

    private DeckStyleRegistry() {
    }

    public static synchronized void registerDefaults() {
        if (defaultsRegistered) {
            return;
        }
        defaultsRegistered = true;
        register(DeckStyle.standard(DEFAULT_STYLE_ID, false, 218, 214, 206));
        register(DeckStyle.standard("obsidian", true));
        register(DeckStyle.standard("gemstone", true));
        register(DeckStyle.standard("error", true));
    }

    public static synchronized void register(DeckStyle style) {
        if (style == null || style.id().isBlank()) {
            return;
        }
        STYLES.put(normalizeId(style.id()), style);
    }

    public static synchronized List<DeckStyle> all() {
        ensureDefaults();
        return Collections.unmodifiableList(new ArrayList<>(STYLES.values()));
    }

    public static synchronized DeckStyle get(@Nullable String id) {
        ensureDefaults();
        if (id != null && !id.isBlank()) {
            DeckStyle found = STYLES.get(normalizeId(id));
            if (found != null) {
                return found;
            }
        }
        DeckStyle def = STYLES.get(DEFAULT_STYLE_ID);
        if (def != null) {
            return def;
        }
        return STYLES.values().iterator().next();
    }

    public static synchronized DeckStyle getActive() {
        ensureDefaults();
        return get(activeStyleId);
    }

    public static synchronized String getActiveId() {
        return getActive().id();
    }

    public static synchronized boolean isRegistered(@Nullable String id) {
        ensureDefaults();
        return id != null && !id.isBlank() && STYLES.containsKey(normalizeId(id));
    }

    /**
     * Switches the active local deck style immediately. Unknown or blank IDs safely fall back to
     * {@link #DEFAULT_STYLE_ID}.
     */
    public static synchronized DeckStyle setActive(@Nullable String id, boolean persist) {
        ensureDefaults();
        DeckStyle resolved = get(id);
        activeStyleId = resolved.id();
        if (persist) {
            OverdeckClientConfig.saveDeckStyle(activeStyleId);
        }
        return resolved;
    }

    private static void ensureDefaults() {
        if (!defaultsRegistered) {
            registerDefaults();
        }
    }

    private static String normalizeId(String id) {
        return id.trim().toLowerCase(Locale.ROOT);
    }
}
