package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * C2S payload for lobby team configuration actions (move player, rename team, set color, shuffle, auto-balance).
 */
public record TableTeamActionC2SPayload(
        BlockPos tablePos,
        ActionType action,
        int teamIndex,
        int intValue,
        @Nullable UUID targetUuid,
        String text
) implements CustomPacketPayload {

    public enum ActionType {
        MOVE_PLAYER,
        SET_NAME,
        SET_COLOR,
        SHUFFLE,
        AUTO_BALANCE
    }

    public static final Type<TableTeamActionC2SPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_team_action"));

    public static TableTeamActionC2SPayload movePlayer(BlockPos pos, UUID playerUuid, int targetTeamIndex) {
        return new TableTeamActionC2SPayload(pos, ActionType.MOVE_PLAYER, targetTeamIndex, 0, playerUuid, "");
    }

    public static TableTeamActionC2SPayload setName(BlockPos pos, int teamIndex, String name) {
        return new TableTeamActionC2SPayload(pos, ActionType.SET_NAME, teamIndex, 0, null, name == null ? "" : name);
    }

    public static TableTeamActionC2SPayload setColor(BlockPos pos, int teamIndex, int colorIndex) {
        return new TableTeamActionC2SPayload(pos, ActionType.SET_COLOR, teamIndex, colorIndex, null, "");
    }

    public static TableTeamActionC2SPayload shuffle(BlockPos pos) {
        return new TableTeamActionC2SPayload(pos, ActionType.SHUFFLE, 0, 0, null, "");
    }

    public static TableTeamActionC2SPayload autoBalance(BlockPos pos) {
        return new TableTeamActionC2SPayload(pos, ActionType.AUTO_BALANCE, 0, 0, null, "");
    }

    public static final StreamCodec<FriendlyByteBuf, TableTeamActionC2SPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TableTeamActionC2SPayload decode(FriendlyByteBuf buf) {
                    BlockPos pos = buf.readBlockPos();
                    int ord = buf.readVarInt();
                    ActionType[] vals = ActionType.values();
                    ActionType act = (ord >= 0 && ord < vals.length) ? vals[ord] : ActionType.AUTO_BALANCE;
                    int teamIdx = buf.readVarInt();
                    int intVal = buf.readVarInt();
                    UUID target = buf.readBoolean() ? buf.readUUID() : null;
                    String txt = buf.readUtf(32);
                    return new TableTeamActionC2SPayload(pos, act, teamIdx, intVal, target, txt);
                }

                @Override
                public void encode(FriendlyByteBuf buf, TableTeamActionC2SPayload p) {
                    buf.writeBlockPos(p.tablePos());
                    buf.writeVarInt(p.action().ordinal());
                    buf.writeVarInt(p.teamIndex());
                    buf.writeVarInt(p.intValue());
                    buf.writeBoolean(p.targetUuid() != null);
                    if (p.targetUuid() != null) {
                        buf.writeUUID(p.targetUuid());
                    }
                    buf.writeUtf(p.text() != null ? p.text() : "", 32);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
