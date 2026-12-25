package com.durakmod.network;

import com.durakmod.DurakMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DurakActionPayload(
        BlockPos tablePos,
        ActionType action,
        int cardId,
        int targetSlotIndex
) implements CustomPacketPayload {

    public static final Type<DurakActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DurakActionPayload> STREAM_CODEC =
            StreamCodec.of(DurakActionPayload::encode, DurakActionPayload::decode);

    public enum ActionType {
        START_GAME,
        TOGGLE_MODE,
        ADD_BOT,
        REMOVE_BOT,
        ATTACK,
        DEFEND,
        TRANSFER,
        TAKE,
        PASS_OR_BITO,
        DRAW_CARD,
        CONTINUE_SESSION,
        NEW_GAME,
        RETURN_TO_LOBBY,
        VOTE_REPLACE_BOT,
        ABORT_PAUSED,
        INSPECT_BLUFF,
        SEND_EMOTE,
        REQUEST_SYNC;

        public static ActionType fromOrdinal(int ordinal) {
            ActionType[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return REQUEST_SYNC;
            }
            return values[ordinal];
        }
    }

    public static DurakActionPayload simple(BlockPos tablePos, ActionType action) {
        return new DurakActionPayload(tablePos, action, -1, -1);
    }

    public static DurakActionPayload cardAction(BlockPos tablePos, ActionType action, int cardId) {
        return new DurakActionPayload(tablePos, action, cardId, -1);
    }

    private static void encode(RegistryFriendlyByteBuf buf, DurakActionPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        buf.writeVarInt(payload.action.ordinal());
        buf.writeVarInt(payload.cardId);
        buf.writeVarInt(payload.targetSlotIndex);
    }

    private static DurakActionPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        ActionType action = ActionType.fromOrdinal(buf.readVarInt());
        int cardId = buf.readVarInt();
        int targetSlot = buf.readVarInt();
        return new DurakActionPayload(pos, action, cardId, targetSlot);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
