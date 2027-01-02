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
    private static volatile DeckStyle activeStyle;
    private static boolean defaultsRegistered = false;

    private DeckStyleRegistry() {
    }

    public static synchronized void registerDefaults() {
        if (defaultsRegistered) {
            return;
        }
        defaultsRegistered = true;
        register(DeckStyle.classicDefault(DEFAULT_STYLE_ID, 218, 214, 206));
        // Suit color order: {HEARTS, DIAMONDS, CLUBS, SPADES}
        register(DeckStyle.standard("obsidian", true, new int[]{0xFF3E63, 0xF7CC52, 0x46E0FF, 0xB46BFF}));
        register(DeckStyle.standard("gemstone", true, new int[]{0xF03552, 0x4BE6FF, 0x2ED668, 0x9F4CFF}));
        register(DeckStyle.standard("error", true, new int[]{0xFF3B4D, 0xFFD942, 0x2FE06B, 0x38AEFF}));
        activeStyle = get(activeStyleId);
    }

    public static synchronized void register(DeckStyle style) {
        if (style == null || style.id().isBlank()) {
            return;
        }
        String key = normalizeId(style.id());
        STYLES.put(key, style);
        if (key.equals(activeStyleId)) {
            activeStyle = style;
        }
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

    public static DeckStyle getActive() {
        DeckStyle cached = activeStyle;
        if (cached != null) {
            return cached;
        }
        synchronized (DeckStyleRegistry.class) {
            ensureDefaults();
            if (activeStyle == null) {
                activeStyle = get(activeStyleId);
            }
            return activeStyle;
        }
    }

    public static String getActiveId() {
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
        activeStyle = resolved;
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
