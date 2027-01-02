package com.overdeck.core.client;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.render.DeckStyleRegistry;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Local client-only configuration persisted in {@code config/overdeck-client.properties}.
 * Missing, corrupted, or unknown values safely fall back to defaults without crashing.
 */
public final class OverdeckClientConfig {
    private static final String FILE_NAME = "overdeck-client.properties";
    private static final String KEY_DECK_STYLE = "deck_style";
    private static final String KEY_SHOW_OVERHEAD_NAMETAGS = "show_overhead_nametags";
    private static final String KEY_SHOW_MATCH_MUSIC_BAR = "show_match_music_bar";
    private static final String KEY_ALLOW_LOCAL_NETWORK_RADIO_STREAMS = "allow_local_network_radio_streams";
    private static final String KEY_TABLE_UI_SCALE = "table_ui_scale";

    public static final int UI_SCALE_AUTO = 0;
    public static final int UI_SCALE_MIN = 1;
    public static final int UI_SCALE_MAX = 4;

    private static volatile boolean showOverheadNametags = false;
    private static volatile boolean showMatchMusicBar = false;
    private static volatile boolean allowLocalNetworkRadioStreams = false;
    private static volatile int tableUiScale = UI_SCALE_AUTO;

    private OverdeckClientConfig() {
    }

    private static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    public static boolean isShowOverheadNametags() {
        return showOverheadNametags;
    }

    public static void setShowOverheadNametags(boolean enabled) {
        showOverheadNametags = enabled;
        saveAll(DeckStyleRegistry.getActiveId());
    }

    public static boolean isShowMatchMusicBar() {
        return showMatchMusicBar;
    }

    public static void setShowMatchMusicBar(boolean enabled) {
        showMatchMusicBar = enabled;
        saveAll(DeckStyleRegistry.getActiveId());
    }

    public static boolean isAllowLocalNetworkRadioStreams() {
        return allowLocalNetworkRadioStreams;
    }

    public static void setAllowLocalNetworkRadioStreams(boolean enabled) {
        allowLocalNetworkRadioStreams = enabled;
        saveAll(DeckStyleRegistry.getActiveId());
    }

    /**
     * Returns the user's configured independent table UI scale: {@code 0} = Auto (computed from
     * framebuffer resolution, independent of Minecraft's GUI scale), or {@code 1..4}.
     */
    public static int getTableUiScale() {
        return tableUiScale;
    }

    public static void setTableUiScale(int scale) {
        int clamped = (scale <= UI_SCALE_AUTO || scale > UI_SCALE_MAX) ? UI_SCALE_AUTO : scale;
        tableUiScale = clamped;
        saveAll(DeckStyleRegistry.getActiveId());
    }

    public static void cycleTableUiScale() {
        int next = tableUiScale + 1;
        if (next > UI_SCALE_MAX) {
            next = UI_SCALE_AUTO;
        }
        setTableUiScale(next);
    }

    /**
     * Computes the effective integer UI scale for {@link TableScreen} solely from physical
     * framebuffer dimensions, completely decoupled from Minecraft's global GUI scale.
     */
    public static int computeEffectiveTableScale(int framebufferWidth, int framebufferHeight) {
        int fbW = Math.max(1, framebufferWidth);
        int fbH = Math.max(1, framebufferHeight);
        int maxSafe = Math.max(1, Math.min(fbW / 420, fbH / 240));
        int desired;
        if (tableUiScale <= UI_SCALE_AUTO) {
            desired = Math.max(1, Math.min(UI_SCALE_MAX, Math.min(fbW / 640, fbH / 360)));
        } else {
            desired = Math.max(UI_SCALE_MIN, Math.min(UI_SCALE_MAX, tableUiScale));
        }
        return Math.max(1, Math.min(desired, maxSafe));
    }

    public static void load() {
        DeckStyleRegistry.registerDefaults();
        showOverheadNametags = false;
        showMatchMusicBar = false;
        allowLocalNetworkRadioStreams = false;
        tableUiScale = UI_SCALE_AUTO;
        Path path = getConfigPath();
        if (!Files.isRegularFile(path)) {
            DeckStyleRegistry.setActive(DeckStyleRegistry.DEFAULT_STYLE_ID, false);
            return;
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            props.load(reader);
            String raw = props.getProperty(KEY_DECK_STYLE, DeckStyleRegistry.DEFAULT_STYLE_ID);
            if (!DeckStyleRegistry.isRegistered(raw)) {
                OverdeckMod.LOGGER.warn("Unknown Overdeck client deck_style '{}'; falling back to '{}'",
                        raw, DeckStyleRegistry.DEFAULT_STYLE_ID);
                DeckStyleRegistry.setActive(DeckStyleRegistry.DEFAULT_STYLE_ID, false);
            } else {
                DeckStyleRegistry.setActive(raw, false);
            }
            showOverheadNametags = Boolean.parseBoolean(props.getProperty(KEY_SHOW_OVERHEAD_NAMETAGS, "false"));
            showMatchMusicBar = Boolean.parseBoolean(props.getProperty(KEY_SHOW_MATCH_MUSIC_BAR, "false"));
            allowLocalNetworkRadioStreams = Boolean.parseBoolean(
                    props.getProperty(KEY_ALLOW_LOCAL_NETWORK_RADIO_STREAMS, "false"));
            try {
                int parsedScale = Integer.parseInt(props.getProperty(KEY_TABLE_UI_SCALE, "0").trim());
                tableUiScale = (parsedScale >= UI_SCALE_MIN && parsedScale <= UI_SCALE_MAX)
                        ? parsedScale : UI_SCALE_AUTO;
            } catch (NumberFormatException ignored) {
                tableUiScale = UI_SCALE_AUTO;
            }
        } catch (IOException | IllegalArgumentException ex) {
            OverdeckMod.LOGGER.warn("Failed to read {}; using default client preferences",
                    path.getFileName(), ex);
            DeckStyleRegistry.setActive(DeckStyleRegistry.DEFAULT_STYLE_ID, false);
            showOverheadNametags = false;
            showMatchMusicBar = false;
            allowLocalNetworkRadioStreams = false;
            tableUiScale = UI_SCALE_AUTO;
        }
    }

    public static void saveDeckStyle(String styleId) {
        saveAll(styleId);
    }

    private static void saveAll(String styleId) {
        String safeId = DeckStyleRegistry.get(styleId).id();
        Path path = getConfigPath();
        Properties props = new Properties();
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (IOException | IllegalArgumentException ignored) {
                // Overwrite corrupted config cleanly
            }
        }
        props.setProperty(KEY_DECK_STYLE, safeId);
        props.setProperty(KEY_SHOW_OVERHEAD_NAMETAGS, Boolean.toString(showOverheadNametags));
        props.setProperty(KEY_SHOW_MATCH_MUSIC_BAR, Boolean.toString(showMatchMusicBar));
        props.setProperty(KEY_ALLOW_LOCAL_NETWORK_RADIO_STREAMS, Boolean.toString(allowLocalNetworkRadioStreams));
        props.setProperty(KEY_TABLE_UI_SCALE, Integer.toString(tableUiScale));
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                props.store(writer, "Overdeck client-side visual preferences");
            }
        } catch (IOException ex) {
            OverdeckMod.LOGGER.warn("Failed to save Overdeck client config to {}", path, ex);
        }
    }
}
