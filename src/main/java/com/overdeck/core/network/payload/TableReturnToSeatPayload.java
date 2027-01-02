package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S request from a match participant who stood up from the table to sit back down in their reserved seat.
 */
public record TableReturnToSeatPayload(BlockPos tablePos) implements CustomPacketPayload {
    public static final Type<TableReturnToSeatPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_return_to_seat"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableReturnToSeatPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, TableReturnToSeatPayload::tablePos,
                    TableReturnToSeatPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
