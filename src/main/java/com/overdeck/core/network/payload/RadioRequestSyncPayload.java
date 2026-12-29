package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RadioRequestSyncPayload(BlockPos radioPos) implements CustomPacketPayload {

    public static final Type<RadioRequestSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "radio_request_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioRequestSyncPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, payload) -> buf.writeBlockPos(payload.radioPos),
                    buf -> new RadioRequestSyncPayload(buf.readBlockPos())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
