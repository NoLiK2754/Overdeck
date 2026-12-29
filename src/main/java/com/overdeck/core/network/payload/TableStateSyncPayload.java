package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.core.table.TableGameRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableStateSyncPayload(
        BlockPos tablePos,
        ResourceLocation gameId,
        TableGameSnapshot snapshot
) implements CustomPacketPayload {

    public static final Type<TableStateSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_state_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableStateSyncPayload> STREAM_CODEC =
            StreamCodec.of(TableStateSyncPayload::encode, TableStateSyncPayload::decode);

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void encode(RegistryFriendlyByteBuf buf, TableStateSyncPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeResourceLocation(payload.gameId);
        TableGameDefinition def = TableGameRegistry.getOrThrow(payload.gameId);
        def.encodeSnapshot(buf, payload.snapshot);
    }

    @SuppressWarnings("rawtypes")
    private static TableStateSyncPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        ResourceLocation gameId = buf.readResourceLocation();
        TableGameDefinition def = TableGameRegistry.getOrThrow(gameId);
        TableGameSnapshot snapshot = def.decodeSnapshot(buf);
        return new TableStateSyncPayload(pos, gameId, snapshot);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
