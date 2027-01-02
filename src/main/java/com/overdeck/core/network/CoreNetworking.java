package com.overdeck.core.network;

import com.overdeck.core.network.payload.RadioBackendSyncPayload;
import com.overdeck.core.network.payload.RadioControlPayload;
import com.overdeck.core.network.payload.RadioLimitRejectedPayload;
import com.overdeck.core.network.payload.RadioOpenScreenPayload;
import com.overdeck.core.network.payload.RadioRequestSyncPayload;
import com.overdeck.core.network.payload.RadioSetBackendPayload;
import com.overdeck.core.network.payload.RadioSetMusicPayload;
import com.overdeck.core.network.payload.RadioSyncPayload;
import com.overdeck.core.network.payload.TableActionPayload;
import com.overdeck.core.network.payload.TableBettingActionC2SPayload;
import com.overdeck.core.network.payload.TableBettingSyncS2CPayload;
import com.overdeck.core.network.payload.TableDeckShuffleS2CPayload;
import com.overdeck.core.network.payload.TableEmotePayload;
import com.overdeck.core.network.payload.TableEventPayload;
import com.overdeck.core.network.payload.TableHandHoverC2SPayload;
import com.overdeck.core.network.payload.TableHandHoverS2CPayload;
import com.overdeck.core.network.payload.TableHandShuffleS2CPayload;
import com.overdeck.core.network.payload.TableMusicControlPayload;
import com.overdeck.core.network.payload.TableMusicSyncPayload;
import com.overdeck.core.network.payload.TableReopenPayload;
import com.overdeck.core.network.payload.TableRequestSyncPayload;
import com.overdeck.core.network.payload.TableReturnToSeatPayload;
import com.overdeck.core.network.payload.TableSelectGamePayload;
import com.overdeck.core.network.payload.TableSendEmotePayload;
import com.overdeck.core.network.payload.TableSetMusicPayload;
import com.overdeck.core.network.payload.TableStateSyncPayload;
import com.overdeck.core.network.payload.TableTakeBotSeatPayload;
import com.overdeck.core.network.payload.TableTeamActionC2SPayload;
import com.overdeck.core.network.payload.TableTeamSyncS2CPayload;
import com.overdeck.core.radio.RadioBackendSavedData;
import com.overdeck.core.radio.RadioBlockEntity;
import com.overdeck.core.registry.ModBlocks;
import com.overdeck.core.table.block.TableBlock;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Shared NeoForge payload registration and server/client routing.
 * Strictly free of client-only imports and game-specific imports.
 */
public final class CoreNetworking {
    private CoreNetworking() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(
                TableActionPayload.TYPE,
                TableActionPayload.STREAM_CODEC,
                CoreNetworking::handleActionOnServer
        );
        registrar.playToServer(
                TableRequestSyncPayload.TYPE,
                TableRequestSyncPayload.STREAM_CODEC,
                CoreNetworking::handleRequestSyncOnServer
        );
        registrar.playToServer(
                TableSelectGamePayload.TYPE,
                TableSelectGamePayload.STREAM_CODEC,
                CoreNetworking::handleSelectGameOnServer
        );
        registrar.playToServer(
                TableReopenPayload.TYPE,
                TableReopenPayload.STREAM_CODEC,
                CoreNetworking::handleReopenOnServer
        );
        registrar.playToServer(
                TableSendEmotePayload.TYPE,
                TableSendEmotePayload.STREAM_CODEC,
                CoreNetworking::handleSendEmoteOnServer
        );
        registrar.playToServer(
                TableSetMusicPayload.TYPE,
                TableSetMusicPayload.STREAM_CODEC,
                CoreNetworking::handleSetMusicOnServer
        );
        registrar.playToServer(
                TableMusicControlPayload.TYPE,
                TableMusicControlPayload.STREAM_CODEC,
                CoreNetworking::handleMusicControlOnServer
        );
        registrar.playToServer(
                RadioSetMusicPayload.TYPE,
                RadioSetMusicPayload.STREAM_CODEC,
                CoreNetworking::handleRadioSetMusicOnServer
        );
        registrar.playToServer(
                RadioControlPayload.TYPE,
                RadioControlPayload.STREAM_CODEC,
                CoreNetworking::handleRadioControlOnServer
        );
        registrar.playToServer(
                RadioRequestSyncPayload.TYPE,
                RadioRequestSyncPayload.STREAM_CODEC,
                CoreNetworking::handleRadioRequestSyncOnServer
        );
        registrar.playToServer(
                RadioSetBackendPayload.TYPE,
                RadioSetBackendPayload.STREAM_CODEC,
                CoreNetworking::handleRadioSetBackendOnServer
        );
        registrar.playToServer(
                TableHandHoverC2SPayload.TYPE,
                TableHandHoverC2SPayload.STREAM_CODEC,
                CoreNetworking::handleHandHoverOnServer
        );
        registrar.playToServer(
                TableTakeBotSeatPayload.TYPE,
                TableTakeBotSeatPayload.STREAM_CODEC,
                CoreNetworking::handleTakeBotSeatOnServer
        );
        registrar.playToServer(
                TableReturnToSeatPayload.TYPE,
                TableReturnToSeatPayload.STREAM_CODEC,
                CoreNetworking::handleReturnToSeatOnServer
        );
        registrar.playToServer(
                TableBettingActionC2SPayload.TYPE,
                TableBettingActionC2SPayload.STREAM_CODEC,
                CoreNetworking::handleBettingActionOnServer
        );
        registrar.playToServer(
                TableTeamActionC2SPayload.TYPE,
                TableTeamActionC2SPayload.STREAM_CODEC,
                CoreNetworking::handleTeamActionOnServer
        );

        registrar.playToClient(
                TableStateSyncPayload.TYPE,
                TableStateSyncPayload.STREAM_CODEC,
                CoreNetworking::handleStateSyncOnClient
        );
        registrar.playToClient(
                TableBettingSyncS2CPayload.TYPE,
                TableBettingSyncS2CPayload.STREAM_CODEC,
                CoreNetworking::handleBettingSyncOnClient
        );
        registrar.playToClient(
                TableTeamSyncS2CPayload.TYPE,
                TableTeamSyncS2CPayload.STREAM_CODEC,
                CoreNetworking::handleTeamSyncOnClient
        );
        registrar.playToClient(
                TableEventPayload.TYPE,
                TableEventPayload.STREAM_CODEC,
                CoreNetworking::handleGameEventOnClient
        );
        registrar.playToClient(
                TableEmotePayload.TYPE,
                TableEmotePayload.STREAM_CODEC,
                CoreNetworking::handleEmoteOnClient
        );
        registrar.playToClient(
                TableHandHoverS2CPayload.TYPE,
                TableHandHoverS2CPayload.STREAM_CODEC,
                CoreNetworking::handleHandHoverOnClient
        );
        registrar.playToClient(
                TableHandShuffleS2CPayload.TYPE,
                TableHandShuffleS2CPayload.STREAM_CODEC,
                CoreNetworking::handleHandShuffleOnClient
        );
        registrar.playToClient(
                TableDeckShuffleS2CPayload.TYPE,
                TableDeckShuffleS2CPayload.STREAM_CODEC,
                CoreNetworking::handleDeckShuffleOnClient
        );
        registrar.playToClient(
                TableMusicSyncPayload.TYPE,
                TableMusicSyncPayload.STREAM_CODEC,
                CoreNetworking::handleMusicSyncOnClient
        );
        registrar.playToClient(
                RadioLimitRejectedPayload.TYPE,
                RadioLimitRejectedPayload.STREAM_CODEC,
                CoreNetworking::handleRadioLimitRejectedOnClient
        );
        registrar.playToClient(
                RadioSyncPayload.TYPE,
                RadioSyncPayload.STREAM_CODEC,
                CoreNetworking::handleRadioSyncOnClient
        );
        registrar.playToClient(
                RadioOpenScreenPayload.TYPE,
                RadioOpenScreenPayload.STREAM_CODEC,
                CoreNetworking::handleRadioOpenScreenOnClient
        );
        registrar.playToClient(
                RadioBackendSyncPayload.TYPE,
                RadioBackendSyncPayload.STREAM_CODEC,
                CoreNetworking::handleRadioBackendSyncOnClient
        );
    }

    @org.jetbrains.annotations.Nullable
    private static TableBlockEntity getLoadedTable(ServerPlayer sp, net.minecraft.core.BlockPos pos) {
        if (pos == null || !sp.level().isLoaded(pos)) {
            return null;
        }
        return sp.level().getBlockEntity(pos) instanceof TableBlockEntity tableBe ? tableBe : null;
    }

    @org.jetbrains.annotations.Nullable
    private static RadioBlockEntity getLoadedRadio(ServerPlayer sp, net.minecraft.core.BlockPos pos) {
        if (pos == null || !sp.level().isLoaded(pos)) {
            return null;
        }
        return sp.level().getBlockEntity(pos) instanceof RadioBlockEntity radioBe ? radioBe : null;
    }

    private static void handleActionOnServer(TableActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleGameAction(sp, payload);
                }
            }
        });
    }

    private static void handleRequestSyncOnServer(TableRequestSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleRequestSync(sp);
                }
            }
        });
    }

    private static void handleSelectGameOnServer(TableSelectGamePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleSelectGame(sp, payload.gameId());
                }
            }
        });
    }

    private static void handleReopenOnServer(TableReopenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                var pos = payload.tablePos();
                if (pos != null && sp.level().isLoaded(pos)) {
                    double distSq = sp.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                    if (distSq <= 36.0 && sp.level().getBlockState(pos).is(ModBlocks.CARD_TABLE.get())) {
                        TableBlock.openTableForPlayer(sp.level(), pos, sp);
                    }
                }
            }
        });
    }

    private static void handleSendEmoteOnServer(TableSendEmotePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleSendEmote(sp, payload.emoteId());
                }
            }
        });
    }

    private static void handleSetMusicOnServer(TableSetMusicPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleSetMusic(sp, payload);
                }
            }
        });
    }

    private static void handleMusicControlOnServer(TableMusicControlPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleMusicControl(sp, payload);
                }
            }
        });
    }

    private static void handleStateSyncOnClient(TableStateSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchStateSync(payload));
    }

    private static void handleGameEventOnClient(TableEventPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchGameEvent(payload));
    }

    private static void handleEmoteOnClient(TableEmotePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchEmote(payload));
    }

    private static void handleMusicSyncOnClient(TableMusicSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchMusicSync(payload));
    }

    private static void handleRadioLimitRejectedOnClient(RadioLimitRejectedPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchRadioLimitRejected(payload));
    }

    private static void handleRadioSetMusicOnServer(RadioSetMusicPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                RadioBlockEntity radioBe = getLoadedRadio(sp, payload.radioPos());
                if (radioBe != null) {
                    radioBe.handleSetMusic(sp, payload);
                }
            }
        });
    }

    private static void handleRadioControlOnServer(RadioControlPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                RadioBlockEntity radioBe = getLoadedRadio(sp, payload.radioPos());
                if (radioBe != null) {
                    radioBe.handleControl(sp, payload);
                }
            }
        });
    }

    private static void handleRadioRequestSyncOnServer(RadioRequestSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                RadioBlockEntity radioBe = getLoadedRadio(sp, payload.radioPos());
                if (radioBe != null) {
                    radioBe.handleRequestSync(sp);
                }
            }
        });
    }

    private static void handleRadioSyncOnClient(RadioSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchRadioSync(payload));
    }

    private static void handleRadioOpenScreenOnClient(RadioOpenScreenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchRadioOpenScreen(payload));
    }

    private static void handleRadioSetBackendOnServer(RadioSetBackendPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp && sp.getServer() != null && payload.backend() != null) {
                boolean allowed = sp.hasPermissions(2) || sp.getServer().isSingleplayerOwner(sp.getGameProfile());
                if (!allowed) {
                    return;
                }
                RadioBackendSavedData.setBackend(sp.getServer(), payload.backend(), sp.getName().getString());
            }
        });
    }

    private static void handleRadioBackendSyncOnClient(RadioBackendSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchRadioBackendSync(payload));
    }

    private static void handleHandHoverOnServer(TableHandHoverC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleHandHover(sp, payload.cardIndex());
                }
            }
        });
    }

    private static void handleTakeBotSeatOnServer(TableTakeBotSeatPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleTakeBotSeat(sp, payload.seatIndex());
                }
            }
        });
    }

    private static void handleReturnToSeatOnServer(TableReturnToSeatPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleReturnToSeat(sp);
                }
            }
        });
    }

    private static void handleBettingActionOnServer(TableBettingActionC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleBettingAction(sp, payload.action());
                }
            }
        });
    }

    private static void handleBettingSyncOnClient(TableBettingSyncS2CPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchBettingSync(payload));
    }

    private static void handleTeamActionOnServer(TableTeamActionC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                TableBlockEntity tableBe = getLoadedTable(sp, payload.tablePos());
                if (tableBe != null) {
                    tableBe.handleTeamAction(sp, payload);
                }
            }
        });
    }

    private static void handleTeamSyncOnClient(TableTeamSyncS2CPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchTeamSync(payload));
    }

    private static void handleHandHoverOnClient(TableHandHoverS2CPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchHandHover(payload));
    }

    private static void handleHandShuffleOnClient(TableHandShuffleS2CPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchHandShuffle(payload));
    }

    private static void handleDeckShuffleOnClient(TableDeckShuffleS2CPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketRouter.dispatchDeckShuffle(payload));
    }
}
