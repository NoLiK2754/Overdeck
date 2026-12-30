package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S request from a spectator player to take over a bot's seat mid-match.
 */
public record TableTakeBotSeatPayload(BlockPos tablePos, int seatIndex) implements CustomPacketPayload {
    public static final Type<TableTakeBotSeatPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_take_bot_seat"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TableTakeBotSeatPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, TableTakeBotSeatPayload::tablePos,
                    ByteBufCodecs.VAR_INT, TableTakeBotSeatPayload::seatIndex,
                    TableTakeBotSeatPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
