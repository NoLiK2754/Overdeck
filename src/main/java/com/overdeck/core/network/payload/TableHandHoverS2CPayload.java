package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableHandHoverS2CPayload(BlockPos tablePos, int seatIndex, int cardIndex) implements CustomPacketPayload {
    public static final Type<TableHandHoverS2CPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_hand_hover_s2c"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableHandHoverS2CPayload> STREAM_CODEC =
            StreamCodec.of(TableHandHoverS2CPayload::encode, TableHandHoverS2CPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, TableHandHoverS2CPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.seatIndex);
        buf.writeVarInt(payload.cardIndex);
    }

    private static TableHandHoverS2CPayload decode(RegistryFriendlyByteBuf buf) {
        return new TableHandHoverS2CPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
