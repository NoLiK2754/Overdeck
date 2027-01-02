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

    private static volatile boolean showOverheadNametags = false;
    private static volatile boolean showMatchMusicBar = false;
    private static volatile boolean allowLocalNetworkRadioStreams = false;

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

    public static void load() {
        DeckStyleRegistry.registerDefaults();
        showOverheadNametags = false;
        showMatchMusicBar = false;
        allowLocalNetworkRadioStreams = false;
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
        } catch (IOException | IllegalArgumentException ex) {
            OverdeckMod.LOGGER.warn("Failed to read {}; using default client preferences",
                    path.getFileName(), ex);
            DeckStyleRegistry.setActive(DeckStyleRegistry.DEFAULT_STYLE_ID, false);
            showOverheadNametags = false;
            showMatchMusicBar = false;
            allowLocalNetworkRadioStreams = false;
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
