package com.overdeck.core.network;

import com.overdeck.core.network.payload.RadioBackendSyncPayload;
import com.overdeck.core.network.payload.RadioLimitRejectedPayload;
import com.overdeck.core.network.payload.RadioOpenScreenPayload;
import com.overdeck.core.network.payload.RadioSyncPayload;
import com.overdeck.core.network.payload.TableBettingSyncS2CPayload;
import com.overdeck.core.network.payload.TableDeckShuffleS2CPayload;
import com.overdeck.core.network.payload.TableEmotePayload;
import com.overdeck.core.network.payload.TableEventPayload;
import com.overdeck.core.network.payload.TableHandHoverS2CPayload;
import com.overdeck.core.network.payload.TableHandShuffleS2CPayload;
import com.overdeck.core.network.payload.TableMusicSyncPayload;
import com.overdeck.core.network.payload.TableStateSyncPayload;
import com.overdeck.core.network.payload.TableTeamSyncS2CPayload;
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

        default void onRadioBackendSync(RadioBackendSyncPayload payload) {
        }

        default void onHandHover(TableHandHoverS2CPayload payload) {
        }

        default void onHandShuffle(TableHandShuffleS2CPayload payload) {
        }

        default void onDeckShuffle(TableDeckShuffleS2CPayload payload) {
        }

        default void onBettingSync(TableBettingSyncS2CPayload payload) {
        }

        default void onTeamSync(TableTeamSyncS2CPayload payload) {
        }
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

    static void dispatchRadioBackendSync(RadioBackendSyncPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onRadioBackendSync(payload);
        }
    }

    static void dispatchHandHover(TableHandHoverS2CPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onHandHover(payload);
        }
    }

    static void dispatchHandShuffle(TableHandShuffleS2CPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onHandShuffle(payload);
        }
    }

    static void dispatchDeckShuffle(TableDeckShuffleS2CPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onDeckShuffle(payload);
        }
    }

    static void dispatchBettingSync(TableBettingSyncS2CPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onBettingSync(payload);
        }
    }

    static void dispatchTeamSync(TableTeamSyncS2CPayload payload) {
        Handler h = handler;
        if (h != null) {
            h.onTeamSync(payload);
        }
    }
}
