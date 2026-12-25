package com.durakmod.network;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DurakMusicSyncPayload(
        BlockPos tablePos,
        int trackId,
        String youtubeUrl,
        long startedAtEpochMs,
        String setByName
) implements CustomPacketPayload {

    public static final int MAX_URL_LENGTH = 256;
    public static final int MAX_NAME_LENGTH = 64;

    public static final Type<DurakMusicSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak_music_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DurakMusicSyncPayload> STREAM_CODEC =
            StreamCodec.of(DurakMusicSyncPayload::encode, DurakMusicSyncPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, DurakMusicSyncPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.trackId);
        buf.writeUtf(payload.youtubeUrl == null ? "" : payload.youtubeUrl, MAX_URL_LENGTH);
        buf.writeLong(payload.startedAtEpochMs);
        buf.writeUtf(payload.setByName == null ? "" : payload.setByName, MAX_NAME_LENGTH);
    }

    private static DurakMusicSyncPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int trackId = buf.readVarInt();
        String url = buf.readUtf(MAX_URL_LENGTH);
        long startedAt = buf.readLong();
        String setBy = buf.readUtf(MAX_NAME_LENGTH);
        return new DurakMusicSyncPayload(pos, trackId, url, startedAt, setBy);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
