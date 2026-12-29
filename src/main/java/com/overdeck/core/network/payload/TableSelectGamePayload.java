package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S payload sent when a seated player selects a card game from the lobby showcase.
 */
public record TableSelectGamePayload(BlockPos tablePos, ResourceLocation gameId) implements CustomPacketPayload {
    public static final Type<TableSelectGamePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_select_game"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableSelectGamePayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, TableSelectGamePayload::tablePos,
                    ResourceLocation.STREAM_CODEC, TableSelectGamePayload::gameId,
                    TableSelectGamePayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
