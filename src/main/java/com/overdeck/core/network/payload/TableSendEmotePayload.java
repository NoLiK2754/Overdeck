package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableSendEmotePayload(BlockPos tablePos, int emoteId) implements CustomPacketPayload {
    public static final Type<TableSendEmotePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_send_emote"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableSendEmotePayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> {
                        buf.writeBlockPos(p.tablePos);
                        buf.writeVarInt(p.emoteId);
                    },
                    buf -> new TableSendEmotePayload(buf.readBlockPos(), buf.readVarInt())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
