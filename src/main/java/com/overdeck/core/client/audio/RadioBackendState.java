package com.overdeck.core.client.audio;

import com.overdeck.compat.watermedia.WaterMediaBridge;
import com.overdeck.core.client.radio.StandaloneRadioManager;
import com.overdeck.core.media.RadioAudioBackend;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Client-side holder for the server-synchronized {@link RadioAudioBackend} selection
 * and factory routing between LavaPlayer (OpenAL) and optional WATERMeDIA.
 * Contains ZERO direct {@code org.watermedia.*} imports.
 */
public final class RadioBackendState {
    private static final String WATERMEDIA_MOD_ID = "watermedia";

    private static volatile RadioAudioBackend activeBackend = RadioAudioBackend.DEFAULT;
    private static volatile String changedBy = "";

    @Nullable
    private static volatile Supplier<RadioStreamChannel> lavaPlayerChannelFactory;

    private RadioBackendState() {
    }

    public static void registerLavaPlayerFactory(@Nullable Supplier<RadioStreamChannel> factory) {
        lavaPlayerChannelFactory = factory;
    }

    public static RadioAudioBackend getActiveBackend() {
        return activeBackend;
    }

    public static String getChangedBy() {
        return changedBy;
    }

    public static boolean isWaterMediaAvailable() {
        try {
            return ModList.get().isLoaded(WATERMEDIA_MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isLavaPlayerAvailable() {
        return lavaPlayerChannelFactory != null;
    }

    public static boolean isBackendAvailable(RadioAudioBackend backend) {
        return switch (backend) {
            case LAVAPLAYER -> isLavaPlayerAvailable();
            case WATERMEDIA -> isWaterMediaAvailable();
            case AUTO -> isLavaPlayerAvailable() || isWaterMediaAvailable();
        };
    }

    public static boolean isActiveBackendAvailable() {
        return isBackendAvailable(activeBackend);
    }

    @Nullable
    public static RadioStreamChannel createChannelForActiveBackend() {
        RadioAudioBackend mode = activeBackend;
        return switch (mode) {
            case WATERMEDIA -> isWaterMediaAvailable() ? createWaterMediaChannel() : null;
            case LAVAPLAYER -> isLavaPlayerAvailable() ? createLavaPlayerChannel() : null;
            case AUTO -> {
                boolean hasLava = isLavaPlayerAvailable();
                boolean hasWm = isWaterMediaAvailable();
                if (hasLava && hasWm) {
                    yield new AutoFallbackChannel(
                            RadioBackendState::createLavaPlayerChannel,
                            RadioBackendState::createWaterMediaChannel);
                }
                if (hasLava) {
                    yield createLavaPlayerChannel();
                }
                if (hasWm) {
                    yield createWaterMediaChannel();
                }
                yield null;
            }
        };
    }

    @Nullable
    private static RadioStreamChannel createWaterMediaChannel() {
        try {
            return WaterMediaBridge.createChannel();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static RadioStreamChannel createLavaPlayerChannel() {
        Supplier<RadioStreamChannel> factory = lavaPlayerChannelFactory;
        if (factory == null) {
            return null;
        }
        try {
            return factory.get();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void applyServerSync(RadioAudioBackend nextBackend, String who) {
        RadioAudioBackend safeNext = nextBackend != null ? nextBackend : RadioAudioBackend.DEFAULT;
        boolean changed = (activeBackend != safeNext);
        activeBackend = safeNext;
        changedBy = who != null ? who : "";
        if (changed) {
            TableMusicManager.onBackendChanged();
            StandaloneRadioManager.onBackendChanged();
        }
    }

    public static void reset() {
        activeBackend = RadioAudioBackend.DEFAULT;
        changedBy = "";
    }
}
