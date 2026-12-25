package com.durakmod.network;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DurakMusicControlPayload(
        BlockPos tablePos,
        ControlAction action,
        long valueMs
) implements CustomPacketPayload {

    public static final Type<DurakMusicControlPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak_music_control"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DurakMusicControlPayload> STREAM_CODEC =
            StreamCodec.of(DurakMusicControlPayload::encode, DurakMusicControlPayload::decode);

    public enum ControlAction {
        TOGGLE_PAUSE,
        PAUSE,
        RESUME,
        SEEK,
        SEEK_DELTA;

        public static ControlAction fromOrdinal(int ordinal) {
            ControlAction[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return TOGGLE_PAUSE;
            }
            return values[ordinal];
        }
    }

    private static void encode(RegistryFriendlyByteBuf buf, DurakMusicControlPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.action.ordinal());
        buf.writeVarLong(payload.valueMs);
    }

    private static DurakMusicControlPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        ControlAction action = ControlAction.fromOrdinal(buf.readVarInt());
        long valueMs = buf.readVarLong();
        return new DurakMusicControlPayload(pos, action, valueMs);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
