package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RadioSetMusicPayload(BlockPos radioPos, String url) implements CustomPacketPayload {
    public static final int MAX_URL_LENGTH = 256;

    public static final Type<RadioSetMusicPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "radio_set_music"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioSetMusicPayload> STREAM_CODEC =
            StreamCodec.of(RadioSetMusicPayload::encode, RadioSetMusicPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, RadioSetMusicPayload payload) {
        buf.writeBlockPos(payload.radioPos);
        buf.writeUtf(payload.url == null ? "" : payload.url, MAX_URL_LENGTH);
    }

    private static RadioSetMusicPayload decode(RegistryFriendlyByteBuf buf) {
        return new RadioSetMusicPayload(buf.readBlockPos(), buf.readUtf(MAX_URL_LENGTH));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
