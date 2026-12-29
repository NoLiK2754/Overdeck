package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RadioControlPayload(
        BlockPos radioPos,
        Action action,
        long value
) implements CustomPacketPayload {

    public static final Type<RadioControlPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "radio_control"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioControlPayload> STREAM_CODEC =
            StreamCodec.of(RadioControlPayload::encode, RadioControlPayload::decode);

    public enum Action {
        TOGGLE_PAUSE,
        PAUSE,
        RESUME,
        STOP,
        SEEK,
        SEEK_DELTA,
        /** Kept for wire ordinal compatibility; volume is strictly client-local and ignored by the server. */
        SET_VOLUME,
        SET_RADIUS;

        public static Action fromOrdinal(int ordinal) {
            Action[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return TOGGLE_PAUSE;
            }
            return values[ordinal];
        }
    }

    private static void encode(RegistryFriendlyByteBuf buf, RadioControlPayload payload) {
        buf.writeBlockPos(payload.radioPos);
        buf.writeVarInt(payload.action.ordinal());
        buf.writeVarLong(payload.value);
    }

    private static RadioControlPayload decode(RegistryFriendlyByteBuf buf) {
        return new RadioControlPayload(
                buf.readBlockPos(),
                Action.fromOrdinal(buf.readVarInt()),
                buf.readVarLong()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
