package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableSetMusicPayload(
        BlockPos tablePos,
        String youtubeUrl
) implements CustomPacketPayload {

    public static final int MAX_URL_LENGTH = 256;

    public static final Type<TableSetMusicPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_set_music"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableSetMusicPayload> STREAM_CODEC =
            StreamCodec.of(TableSetMusicPayload::encode, TableSetMusicPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, TableSetMusicPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeUtf(payload.youtubeUrl == null ? "" : payload.youtubeUrl, MAX_URL_LENGTH);
    }

    private static TableSetMusicPayload decode(RegistryFriendlyByteBuf buf) {
        return new TableSetMusicPayload(buf.readBlockPos(), buf.readUtf(MAX_URL_LENGTH));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
