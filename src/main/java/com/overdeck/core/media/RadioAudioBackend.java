package com.overdeck.core.media;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Pure Java enum representing the server-synchronized audio playback backend for Overdeck radios.
 */
public enum RadioAudioBackend {
    /** LavaPlayer + youtube-source streaming directly into OpenAL (provided by optional overdeck_lavaplayer addon). */
    LAVAPLAYER("lavaplayer", "gui.overdeck.radio.backend.lavaplayer"),
    /** Automatic mode: starts with LavaPlayer (OpenAL) and falls back to WATERMeDIA if available. */
    AUTO("auto", "gui.overdeck.radio.backend.auto"),
    /** Classic WATERMeDIA multimedia backend (requires WATERMeDIA mod on client). */
    WATERMEDIA("watermedia", "gui.overdeck.radio.backend.watermedia");

    public static final RadioAudioBackend DEFAULT = LAVAPLAYER;

    private final String id;
    private final String translationKey;

    RadioAudioBackend(String id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public RadioAudioBackend next() {
        RadioAudioBackend[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static RadioAudioBackend fromId(@Nullable String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return DEFAULT;
        }
        String normalized = rawId.trim().toLowerCase(Locale.ROOT);
        for (RadioAudioBackend value : values()) {
            if (value.id.equals(normalized)) {
                return value;
            }
        }
        return DEFAULT;
    }

    public static RadioAudioBackend fromOrdinal(int ordinal) {
        RadioAudioBackend[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return DEFAULT;
        }
        return values[ordinal];
    }
}
