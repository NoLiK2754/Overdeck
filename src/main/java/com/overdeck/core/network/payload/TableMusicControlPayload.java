package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableMusicControlPayload(
        BlockPos tablePos,
        ControlAction action,
        long valueMs
) implements CustomPacketPayload {

    public static final Type<TableMusicControlPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_music_control"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableMusicControlPayload> STREAM_CODEC =
            StreamCodec.of(TableMusicControlPayload::encode, TableMusicControlPayload::decode);

    public enum ControlAction {
        TOGGLE_PAUSE,
        PAUSE,
        RESUME,
        SEEK,
        SEEK_DELTA,
        /** Kept for wire ordinal compatibility; volume is strictly client-local and ignored by the server. */
        SET_VOLUME,
        /** Stops playback, disconnects all engines, and resets table music to its initial state. */
        STOP;

        public static ControlAction fromOrdinal(int ordinal) {
            ControlAction[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return TOGGLE_PAUSE;
            }
            return values[ordinal];
        }
    }

    private static void encode(RegistryFriendlyByteBuf buf, TableMusicControlPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.action.ordinal());
        buf.writeVarLong(payload.valueMs);
    }

    private static TableMusicControlPayload decode(RegistryFriendlyByteBuf buf) {
        return new TableMusicControlPayload(
                buf.readBlockPos(),
                ControlAction.fromOrdinal(buf.readVarInt()),
                buf.readVarLong()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
