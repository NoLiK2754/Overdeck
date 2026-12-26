package com.durakmod.core.network.payload;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * S2C notification sent when a player attempts to start a radio while the global limit is reached.
 */
public record RadioLimitRejectedPayload(BlockPos pos) implements CustomPacketPayload {

    public static final Type<RadioLimitRejectedPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "radio_limit_rejected"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioLimitRejectedPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, payload) -> buf.writeBlockPos(payload.pos),
                    buf -> new RadioLimitRejectedPayload(buf.readBlockPos())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
