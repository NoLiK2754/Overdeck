package com.durakmod.network;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DurakSetMusicPayload(
        BlockPos tablePos,
        String youtubeUrl
) implements CustomPacketPayload {

    public static final int MAX_URL_LENGTH = 256;

    public static final Type<DurakSetMusicPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak_set_music"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DurakSetMusicPayload> STREAM_CODEC =
            StreamCodec.of(DurakSetMusicPayload::encode, DurakSetMusicPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, DurakSetMusicPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeUtf(payload.youtubeUrl == null ? "" : payload.youtubeUrl, MAX_URL_LENGTH);
    }

    private static DurakSetMusicPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        String url = buf.readUtf(MAX_URL_LENGTH);
        return new DurakSetMusicPayload(pos, url);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
