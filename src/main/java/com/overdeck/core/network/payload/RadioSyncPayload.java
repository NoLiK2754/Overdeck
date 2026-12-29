package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RadioSyncPayload(
        BlockPos radioPos,
        int trackId,
        int controlRev,
        String url,
        boolean paused,
        long positionMs,
        String setByName,
        float volume,
        int radius,
        boolean removed
) implements CustomPacketPayload {

    public static final int MAX_URL_LENGTH = 256;
    public static final int MAX_NAME_LENGTH = 64;

    public static final Type<RadioSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "radio_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioSyncPayload> STREAM_CODEC =
            StreamCodec.of(RadioSyncPayload::encode, RadioSyncPayload::decode);

    private static float clampVolume(float v) {
        return Float.isFinite(v) ? Math.max(0.0F, Math.min(1.0F, v)) : 0.10F;
    }

    private static int clampRadius(int r) {
        return Math.max(1, Math.min(32, r));
    }

    private static void encode(RegistryFriendlyByteBuf buf, RadioSyncPayload payload) {
        buf.writeBlockPos(payload.radioPos);
        buf.writeVarInt(payload.trackId);
        buf.writeVarInt(payload.controlRev);
        buf.writeUtf(payload.url == null ? "" : payload.url, MAX_URL_LENGTH);
        buf.writeBoolean(payload.paused);
        buf.writeVarLong(Math.max(0L, payload.positionMs));
        buf.writeUtf(payload.setByName == null ? "" : payload.setByName, MAX_NAME_LENGTH);
        buf.writeFloat(clampVolume(payload.volume));
        buf.writeVarInt(clampRadius(payload.radius));
        buf.writeBoolean(payload.removed);
    }

    private static RadioSyncPayload decode(RegistryFriendlyByteBuf buf) {
        return new RadioSyncPayload(
                buf.readBlockPos(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUtf(MAX_URL_LENGTH),
                buf.readBoolean(),
                Math.max(0L, buf.readVarLong()),
                buf.readUtf(MAX_NAME_LENGTH),
                clampVolume(buf.readFloat()),
                clampRadius(buf.readVarInt()),
                buf.readBoolean()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
