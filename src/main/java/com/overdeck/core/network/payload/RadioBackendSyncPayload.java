package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import com.overdeck.core.media.RadioAudioBackend;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server-to-client broadcast synchronizing the active server-wide radio audio playback backend.
 */
public record RadioBackendSyncPayload(
        RadioAudioBackend backend,
        String changedBy
) implements CustomPacketPayload {

    public static final Type<RadioBackendSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "radio_backend_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioBackendSyncPayload> STREAM_CODEC =
            StreamCodec.of(RadioBackendSyncPayload::encode, RadioBackendSyncPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, RadioBackendSyncPayload payload) {
        buf.writeVarInt(payload.backend != null ? payload.backend.ordinal() : RadioAudioBackend.DEFAULT.ordinal());
        buf.writeUtf(payload.changedBy != null ? payload.changedBy : "", 64);
    }

    private static RadioBackendSyncPayload decode(RegistryFriendlyByteBuf buf) {
        return new RadioBackendSyncPayload(
                RadioAudioBackend.fromOrdinal(buf.readVarInt()),
                buf.readUtf(64)
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
