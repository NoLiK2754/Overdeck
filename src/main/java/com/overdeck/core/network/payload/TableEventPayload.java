package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.core.table.TableGameRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableEventPayload(
        BlockPos tablePos,
        ResourceLocation gameId,
        TableGameEvent event
) implements CustomPacketPayload {

    public static final Type<TableEventPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_event"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableEventPayload> STREAM_CODEC =
            StreamCodec.of(TableEventPayload::encode, TableEventPayload::decode);

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void encode(RegistryFriendlyByteBuf buf, TableEventPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeResourceLocation(payload.gameId);
        TableGameDefinition def = TableGameRegistry.getOrThrow(payload.gameId);
        def.encodeEvent(buf, payload.event);
    }

    @SuppressWarnings("rawtypes")
    private static TableEventPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        ResourceLocation gameId = buf.readResourceLocation();
        TableGameDefinition def = TableGameRegistry.getOrThrow(gameId);
        TableGameEvent event = def.decodeEvent(buf);
        return new TableEventPayload(pos, gameId, event);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
