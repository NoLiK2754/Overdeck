package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.core.table.TableGameRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TableActionPayload(
        BlockPos tablePos,
        ResourceLocation gameId,
        TableGameAction action
) implements CustomPacketPayload {

    public static final Type<TableActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableActionPayload> STREAM_CODEC =
            StreamCodec.of(TableActionPayload::encode, TableActionPayload::decode);

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void encode(RegistryFriendlyByteBuf buf, TableActionPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeResourceLocation(payload.gameId);
        TableGameDefinition def = TableGameRegistry.getOrThrow(payload.gameId);
        def.encodeAction(buf, payload.action);
    }

    @SuppressWarnings("rawtypes")
    private static TableActionPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        ResourceLocation gameId = buf.readResourceLocation();
        TableGameDefinition def = TableGameRegistry.getOrThrow(gameId);
        TableGameAction action = def.decodeAction(buf);
        return new TableActionPayload(pos, gameId, action);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
