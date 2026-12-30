package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import com.overdeck.core.media.RadioAudioBackend;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client-to-server request to switch the server-wide radio audio playback backend.
 */
public record RadioSetBackendPayload(
        RadioAudioBackend backend
) implements CustomPacketPayload {

    public static final Type<RadioSetBackendPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "radio_set_backend"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioSetBackendPayload> STREAM_CODEC =
            StreamCodec.of(RadioSetBackendPayload::encode, RadioSetBackendPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, RadioSetBackendPayload payload) {
        buf.writeVarInt(payload.backend != null ? payload.backend.ordinal() : RadioAudioBackend.DEFAULT.ordinal());
    }

    private static RadioSetBackendPayload decode(RegistryFriendlyByteBuf buf) {
        return new RadioSetBackendPayload(RadioAudioBackend.fromOrdinal(buf.readVarInt()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
