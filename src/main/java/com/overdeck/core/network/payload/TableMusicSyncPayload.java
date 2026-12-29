package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableMusicSyncPayload(
        BlockPos tablePos,
        int trackId,
        int controlRev,
        String youtubeUrl,
        boolean paused,
        long positionMs,
        String setByName,
        float volume
) implements CustomPacketPayload {

    public static final int MAX_URL_LENGTH = 256;
    public static final int MAX_NAME_LENGTH = 64;

    public static final Type<TableMusicSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_music_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableMusicSyncPayload> STREAM_CODEC =
            StreamCodec.of(TableMusicSyncPayload::encode, TableMusicSyncPayload::decode);

    private static float clampVolume(float v) {
        return Float.isFinite(v) ? Math.max(0.0F, Math.min(1.0F, v)) : 0.10F;
    }

    private static void encode(RegistryFriendlyByteBuf buf, TableMusicSyncPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.trackId);
        buf.writeVarInt(payload.controlRev);
        buf.writeUtf(payload.youtubeUrl == null ? "" : payload.youtubeUrl, MAX_URL_LENGTH);
        buf.writeBoolean(payload.paused);
        buf.writeVarLong(Math.max(0L, payload.positionMs));
        buf.writeUtf(payload.setByName == null ? "" : payload.setByName, MAX_NAME_LENGTH);
        buf.writeFloat(clampVolume(payload.volume));
    }

    private static TableMusicSyncPayload decode(RegistryFriendlyByteBuf buf) {
        return new TableMusicSyncPayload(
                buf.readBlockPos(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUtf(MAX_URL_LENGTH),
                buf.readBoolean(),
                Math.max(0L, buf.readVarLong()),
                buf.readUtf(MAX_NAME_LENGTH),
                clampVolume(buf.readFloat())
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
