package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableHandHoverC2SPayload(BlockPos tablePos, int cardIndex) implements CustomPacketPayload {
    public static final Type<TableHandHoverC2SPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_hand_hover_c2s"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableHandHoverC2SPayload> STREAM_CODEC =
            StreamCodec.of(TableHandHoverC2SPayload::encode, TableHandHoverC2SPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, TableHandHoverC2SPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.cardIndex);
    }

    private static TableHandHoverC2SPayload decode(RegistryFriendlyByteBuf buf) {
        return new TableHandHoverC2SPayload(buf.readBlockPos(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
