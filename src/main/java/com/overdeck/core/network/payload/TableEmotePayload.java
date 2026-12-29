package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record TableEmotePayload(
        BlockPos tablePos,
        UUID senderUuid,
        int emoteId
) implements CustomPacketPayload {

    public static final Type<TableEmotePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_emote"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableEmotePayload> STREAM_CODEC =
            StreamCodec.of(TableEmotePayload::encode, TableEmotePayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, TableEmotePayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeUUID(payload.senderUuid);
        buf.writeVarInt(payload.emoteId);
    }

    private static TableEmotePayload decode(RegistryFriendlyByteBuf buf) {
        return new TableEmotePayload(buf.readBlockPos(), buf.readUUID(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
