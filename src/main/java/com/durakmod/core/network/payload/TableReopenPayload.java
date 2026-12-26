package com.durakmod.core.network.payload;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S request to reopen the table screen when exiting RMB free-look mode.
 */
public record TableReopenPayload(BlockPos tablePos) implements CustomPacketPayload {
    public static final Type<TableReopenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "table_reopen"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableReopenPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> buf.writeBlockPos(p.tablePos),
                    buf -> new TableReopenPayload(buf.readBlockPos())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
