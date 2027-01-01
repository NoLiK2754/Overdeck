package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S payload for lobby betting actions (any seated human player may configure the table).
 */
public record TableBettingActionC2SPayload(BlockPos tablePos, ActionType action) implements CustomPacketPayload {
    public enum ActionType {
        TOGGLE_ENABLED,
        CYCLE_STARTING_BANK,
        CYCLE_ANTE,
        TOGGLE_CHEST_MISS_PENALTY,
        TOGGLE_READY,
        RESET_ALL_BANKS,
        REFILL_BANKRUPT
    }

    public static final Type<TableBettingActionC2SPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_betting_action"));

    public static final StreamCodec<FriendlyByteBuf, TableBettingActionC2SPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TableBettingActionC2SPayload decode(FriendlyByteBuf buf) {
                    BlockPos pos = buf.readBlockPos();
                    int ord = buf.readVarInt();
                    ActionType[] values = ActionType.values();
                    ActionType act = (ord >= 0 && ord < values.length) ? values[ord] : ActionType.TOGGLE_READY;
                    return new TableBettingActionC2SPayload(pos, act);
                }

                @Override
                public void encode(FriendlyByteBuf buf, TableBettingActionC2SPayload payload) {
                    buf.writeBlockPos(payload.tablePos());
                    buf.writeVarInt(payload.action().ordinal());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
