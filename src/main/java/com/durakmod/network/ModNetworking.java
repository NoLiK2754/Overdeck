package com.durakmod.network;

import com.durakmod.block.entity.DurakTableBlockEntity;
import com.durakmod.client.ClientPacketHandler;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(
                DurakActionPayload.TYPE,
                DurakActionPayload.STREAM_CODEC,
                ModNetworking::handleActionOnServer
        );

        registrar.playToClient(
                DurakStateSyncPayload.TYPE,
                DurakStateSyncPayload.STREAM_CODEC,
                ModNetworking::handleStateSyncOnClient
        );

        registrar.playToClient(
                DurakEmotePayload.TYPE,
                DurakEmotePayload.STREAM_CODEC,
                ModNetworking::handleEmoteOnClient
        );

        registrar.playToClient(
                DurakBluffCaughtPayload.TYPE,
                DurakBluffCaughtPayload.STREAM_CODEC,
                ModNetworking::handleBluffCaughtOnClient
        );
    }

    private static void handleActionOnServer(DurakActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                if (serverPlayer.level().getBlockEntity(payload.tablePos()) instanceof DurakTableBlockEntity tableBe) {
                    tableBe.handleAction(serverPlayer, payload);
                }
            }
        });
    }

    private static void handleStateSyncOnClient(DurakStateSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandler.handleStateSync(payload));
    }

    private static void handleEmoteOnClient(DurakEmotePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandler.handleEmote(payload));
    }

    private static void handleBluffCaughtOnClient(DurakBluffCaughtPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketHandler.handleBluffCaught(payload));
    }
}
