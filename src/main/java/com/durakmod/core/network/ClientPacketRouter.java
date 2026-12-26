package com.durakmod.core.network;

import com.durakmod.core.network.payload.RadioLimitRejectedPayload;
import com.durakmod.core.network.payload.RadioOpenScreenPayload;
import com.durakmod.core.network.payload.RadioSyncPayload;
import com.durakmod.core.network.payload.TableEmotePayload;
import com.durakmod.core.network.payload.TableEventPayload;
import com.durakmod.core.network.payload.TableMusicSyncPayload;
import com.durakmod.core.network.payload.TableStateSyncPayload;
import org.jetbrains.annotations.Nullable;

/**
 * Decouples common networking from client-only packet handling classes.
 * {@code CoreClientSetup} registers the active handler on {@code Dist.CLIENT}.
 */
public final class ClientPacketRouter {
    public interface Handler {
        void onStateSync(TableStateSyncPayload payload);

        void onGameEvent(TableEventPayload payload);

        void onEmote(TableEmotePayload payload);

        void onMusicSync(TableMusicSyncPayload payload);

        void onRadioLimitRejected(RadioLimitRejectedPayload payload);

        void onRadioSync(RadioSyncPayload payload);

        void onRadioOpenScreen(RadioOpenScreenPayload payload);
    }

    @Nullable
    private static volatile Handler handler;

    private ClientPacketRouter() {
    }

    public static void registerHandler(Handler newHandler) {
        handler = newHandler;
    }

    static void dispatchStateSync(TableStateSyncPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onStateSync(payload);
        }
    }

    static void dispatchGameEvent(TableEventPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onGameEvent(payload);
        }
    }

    static void dispatchEmote(TableEmotePayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onEmote(payload);
        }
    }

    static void dispatchMusicSync(TableMusicSyncPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onMusicSync(payload);
        }
    }

    static void dispatchRadioLimitRejected(RadioLimitRejectedPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onRadioLimitRejected(payload);
        }
    }

    static void dispatchRadioSync(RadioSyncPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onRadioSync(payload);
        }
    }

    static void dispatchRadioOpenScreen(RadioOpenScreenPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onRadioOpenScreen(payload);
        }
    }
}
