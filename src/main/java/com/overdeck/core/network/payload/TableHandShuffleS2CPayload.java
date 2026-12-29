package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableHandShuffleS2CPayload(BlockPos tablePos, int seatIndex) implements CustomPacketPayload {
    public static final Type<TableHandShuffleS2CPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_hand_shuffle_s2c"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableHandShuffleS2CPayload> STREAM_CODEC =
            StreamCodec.of(TableHandShuffleS2CPayload::encode, TableHandShuffleS2CPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, TableHandShuffleS2CPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.seatIndex);
    }

    private static TableHandShuffleS2CPayload decode(RegistryFriendlyByteBuf buf) {
        return new TableHandShuffleS2CPayload(buf.readBlockPos(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
