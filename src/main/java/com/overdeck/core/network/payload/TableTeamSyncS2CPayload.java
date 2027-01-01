package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamDefinition;
import com.overdeck.core.team.TeamRuleProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * S2C payload synchronizing the table's shared team configuration and player-to-team assignments.
 */
public record TableTeamSyncS2CPayload(BlockPos tablePos, TableTeamSnapshot snapshot) implements CustomPacketPayload {
    public static final Type<TableTeamSyncS2CPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_team_sync"));

    public static final StreamCodec<FriendlyByteBuf, TableTeamSyncS2CPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TableTeamSyncS2CPayload decode(FriendlyByteBuf buf) {
                    BlockPos pos = buf.readBlockPos();
                    boolean enabled = buf.readBoolean();
                    int teamCount = buf.readVarInt();
                    int perTeam = buf.readVarInt();
                    TeamRuleProfile profile = new TeamRuleProfile(enabled, teamCount, perTeam);

                    int defCount = Math.min(8, Math.max(0, buf.readVarInt()));
                    List<TeamDefinition> defs = new ArrayList<>(defCount);
                    for (int i = 0; i < defCount; i++) {
                        int idx = buf.readVarInt();
                        String name = buf.readUtf(32);
                        int color = buf.readVarInt();
                        defs.add(new TeamDefinition(idx, name, color));
                    }

                    int mapCount = Math.min(32, Math.max(0, buf.readVarInt()));
                    Map<UUID, Integer> byPlayer = new LinkedHashMap<>(mapCount);
                    for (int i = 0; i < mapCount; i++) {
                        byPlayer.put(buf.readUUID(), buf.readVarInt());
                    }
                    boolean balanced = buf.readBoolean();
                    return new TableTeamSyncS2CPayload(pos, new TableTeamSnapshot(profile, defs, byPlayer, balanced));
                }

                @Override
                public void encode(FriendlyByteBuf buf, TableTeamSyncS2CPayload p) {
                    buf.writeBlockPos(p.tablePos());
                    TableTeamSnapshot s = p.snapshot();
                    TeamRuleProfile prof = s.profile();
                    buf.writeBoolean(prof.enabled());
                    buf.writeVarInt(prof.teamCount());
                    buf.writeVarInt(prof.playersPerTeam());

                    buf.writeVarInt(s.teams().size());
                    for (TeamDefinition d : s.teams()) {
                        buf.writeVarInt(d.index());
                        buf.writeUtf(d.customName(), 32);
                        buf.writeVarInt(d.colorIndex());
                    }

                    buf.writeVarInt(s.teamByPlayer().size());
                    for (Map.Entry<UUID, Integer> e : s.teamByPlayer().entrySet()) {
                        buf.writeUUID(e.getKey());
                        buf.writeVarInt(e.getValue());
                    }
                    buf.writeBoolean(s.balanced());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
