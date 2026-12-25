package com.durakmod.network;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record DurakEmotePayload(
        BlockPos tablePos,
        UUID senderUuid,
        int emoteId
) implements CustomPacketPayload {

    public static final Type<DurakEmotePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak_emote"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DurakEmotePayload> STREAM_CODEC =
            StreamCodec.of(DurakEmotePayload::encode, DurakEmotePayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, DurakEmotePayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeUUID(payload.senderUuid);
        buf.writeVarInt(payload.emoteId);
    }

    private static DurakEmotePayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        UUID sender = buf.readUUID();
        int emoteId = buf.readVarInt();
        return new DurakEmotePayload(pos, sender, emoteId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
