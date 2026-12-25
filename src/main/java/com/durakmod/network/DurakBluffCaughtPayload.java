package com.durakmod.network;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record DurakBluffCaughtPayload(
        BlockPos tablePos,
        int slotIndex,
        UUID blufferUuid
) implements CustomPacketPayload {

    public static final Type<DurakBluffCaughtPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak_bluff_caught"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DurakBluffCaughtPayload> STREAM_CODEC =
            StreamCodec.of(DurakBluffCaughtPayload::encode, DurakBluffCaughtPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, DurakBluffCaughtPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.slotIndex);
        buf.writeUUID(payload.blufferUuid);
    }

    private static DurakBluffCaughtPayload decode(RegistryFriendlyByteBuf buf) {
        return new DurakBluffCaughtPayload(
                buf.readBlockPos(),
                buf.readVarInt(),
                buf.readUUID()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
