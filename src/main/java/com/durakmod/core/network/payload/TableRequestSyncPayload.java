package com.durakmod.core.network.payload;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableRequestSyncPayload(BlockPos tablePos) implements CustomPacketPayload {
    public static final Type<TableRequestSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "table_request_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableRequestSyncPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> buf.writeBlockPos(p.tablePos),
                    buf -> new TableRequestSyncPayload(buf.readBlockPos())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
