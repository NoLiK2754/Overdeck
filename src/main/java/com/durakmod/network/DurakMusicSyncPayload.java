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
        int controlRev,
        String youtubeUrl,
        boolean paused,
        long positionMs,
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
        buf.writeVarInt(payload.controlRev);
        buf.writeUtf(payload.youtubeUrl == null ? "" : payload.youtubeUrl, MAX_URL_LENGTH);
        buf.writeBoolean(payload.paused);
        buf.writeVarLong(Math.max(0L, payload.positionMs));
        buf.writeUtf(payload.setByName == null ? "" : payload.setByName, MAX_NAME_LENGTH);
    }

    private static DurakMusicSyncPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int trackId = buf.readVarInt();
        int controlRev = buf.readVarInt();
        String url = buf.readUtf(MAX_URL_LENGTH);
        boolean paused = buf.readBoolean();
        long positionMs = Math.max(0L, buf.readVarLong());
        String setBy = buf.readUtf(MAX_NAME_LENGTH);
        return new DurakMusicSyncPayload(pos, trackId, controlRev, url, paused, positionMs, setBy);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
