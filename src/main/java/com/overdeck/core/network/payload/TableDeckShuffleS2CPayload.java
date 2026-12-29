package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableDeckShuffleS2CPayload(BlockPos tablePos) implements CustomPacketPayload {
    public static final Type<TableDeckShuffleS2CPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_deck_shuffle_s2c"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableDeckShuffleS2CPayload> STREAM_CODEC =
            StreamCodec.of(TableDeckShuffleS2CPayload::encode, TableDeckShuffleS2CPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, TableDeckShuffleS2CPayload payload) {
        buf.writeBlockPos(payload.tablePos);
    }

    private static TableDeckShuffleS2CPayload decode(RegistryFriendlyByteBuf buf) {
        return new TableDeckShuffleS2CPayload(buf.readBlockPos());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
