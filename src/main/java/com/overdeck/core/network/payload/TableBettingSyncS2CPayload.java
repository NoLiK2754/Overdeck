package com.overdeck.core.network.payload;

import com.overdeck.OverdeckMod;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableBettingSettlement;
import com.overdeck.core.betting.TableBettingSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * S2C payload synchronizing full table betting state (config, bankrolls, pot, ready flags, last settlement).
 */
public record TableBettingSyncS2CPayload(BlockPos tablePos, TableBettingSnapshot snapshot) implements CustomPacketPayload {
    public static final Type<TableBettingSyncS2CPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "table_betting_sync"));

    public static final StreamCodec<FriendlyByteBuf, TableBettingSyncS2CPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TableBettingSyncS2CPayload decode(FriendlyByteBuf buf) {
                    BlockPos pos = buf.readBlockPos();
                    boolean enabled = buf.readBoolean();
                    int startingBank = buf.readVarInt();
                    int ante = buf.readVarInt();
                    boolean chestMissPenalty = buf.readBoolean();
                    TableBettingConfig config = new TableBettingConfig(enabled, startingBank, ante, chestMissPenalty);

                    boolean matchActive = buf.readBoolean();
                    int currentPot = buf.readVarInt();
                    int requiredMin = buf.readVarInt();
                    int activeMult = buf.readVarInt();
                    String multReason = buf.readUtf(128);
                    boolean canStart = buf.readBoolean();
                    boolean hasBankrupt = buf.readBoolean();

                    Map<UUID, Integer> balances = readUuidIntMap(buf);
                    Set<UUID> readyHumans = readUuidSet(buf);
                    Map<UUID, Integer> contributions = readUuidIntMap(buf);

                    TableBettingSettlement settlement = null;
                    if (buf.readBoolean()) {
                        int totalPot = buf.readVarInt();
                        int appliedMult = buf.readVarInt();
                        String reason = buf.readUtf(128);
                        boolean draw = buf.readBoolean();
                        Map<UUID, Integer> payouts = readUuidIntMap(buf);
                        Map<UUID, Integer> deltas = readUuidSignedIntMap(buf);
                        settlement = new TableBettingSettlement(totalPot, appliedMult, reason, draw, payouts, deltas);
                    }

                    return new TableBettingSyncS2CPayload(pos, new TableBettingSnapshot(
                            config,
                            matchActive,
                            currentPot,
                            requiredMin,
                            activeMult,
                            multReason,
                            canStart,
                            hasBankrupt,
                            balances,
                            readyHumans,
                            contributions,
                            settlement
                    ));
                }

                @Override
                public void encode(FriendlyByteBuf buf, TableBettingSyncS2CPayload payload) {
                    buf.writeBlockPos(payload.tablePos());
                    TableBettingSnapshot s = payload.snapshot();
                    TableBettingConfig c = s.config();
                    buf.writeBoolean(c.enabled());
                    buf.writeVarInt(c.startingBank());
                    buf.writeVarInt(c.ante());
                    buf.writeBoolean(c.chestMissPenaltyEnabled());

                    buf.writeBoolean(s.matchActive());
                    buf.writeVarInt(s.currentPot());
                    buf.writeVarInt(s.requiredMinimum());
                    buf.writeVarInt(s.activeMultiplier());
                    buf.writeUtf(s.activeMultiplierReasonKey(), 128);
                    buf.writeBoolean(s.canStartMatch());
                    buf.writeBoolean(s.hasBankruptParticipant());

                    writeUuidIntMap(buf, s.balancesByPlayer());
                    writeUuidSet(buf, s.readyHumans());
                    writeUuidIntMap(buf, s.roundContributions());

                    TableBettingSettlement st = s.lastSettlement();
                    buf.writeBoolean(st != null);
                    if (st != null) {
                        buf.writeVarInt(st.totalPot());
                        buf.writeVarInt(st.appliedMultiplier());
                        buf.writeUtf(st.multiplierReasonKey(), 128);
                        buf.writeBoolean(st.draw());
                        writeUuidIntMap(buf, st.payoutByPlayer());
                        writeUuidSignedIntMap(buf, st.netDeltaByPlayer());
                    }
                }
            };

    private static final int MAX_MAP_ENTRIES = 32;

    private static void writeUuidIntMap(FriendlyByteBuf buf, Map<UUID, Integer> map) {
        int count = Math.min(MAX_MAP_ENTRIES, map.size());
        buf.writeVarInt(count);
        int written = 0;
        for (Map.Entry<UUID, Integer> e : map.entrySet()) {
            if (written >= count) {
                break;
            }
            buf.writeUUID(e.getKey());
            buf.writeVarInt(Math.max(0, e.getValue()));
            written++;
        }
    }

    private static Map<UUID, Integer> readUuidIntMap(FriendlyByteBuf buf) {
        int size = Math.min(MAX_MAP_ENTRIES, Math.max(0, buf.readVarInt()));
        Map<UUID, Integer> map = new LinkedHashMap<>(size);
        for (int i = 0; i < size; i++) {
            map.put(buf.readUUID(), buf.readVarInt());
        }
        return map;
    }

    private static void writeUuidSignedIntMap(FriendlyByteBuf buf, Map<UUID, Integer> map) {
        int count = Math.min(MAX_MAP_ENTRIES, map.size());
        buf.writeVarInt(count);
        int written = 0;
        for (Map.Entry<UUID, Integer> e : map.entrySet()) {
            if (written >= count) {
                break;
            }
            buf.writeUUID(e.getKey());
            buf.writeInt(e.getValue());
            written++;
        }
    }

    private static Map<UUID, Integer> readUuidSignedIntMap(FriendlyByteBuf buf) {
        int size = Math.min(MAX_MAP_ENTRIES, Math.max(0, buf.readVarInt()));
        Map<UUID, Integer> map = new LinkedHashMap<>(size);
        for (int i = 0; i < size; i++) {
            map.put(buf.readUUID(), buf.readInt());
        }
        return map;
    }

    private static void writeUuidSet(FriendlyByteBuf buf, Set<UUID> set) {
        int count = Math.min(MAX_MAP_ENTRIES, set.size());
        buf.writeVarInt(count);
        int written = 0;
        for (UUID uuid : set) {
            if (written >= count) {
                break;
            }
            buf.writeUUID(uuid);
            written++;
        }
    }

    private static Set<UUID> readUuidSet(FriendlyByteBuf buf) {
        int size = Math.min(MAX_MAP_ENTRIES, Math.max(0, buf.readVarInt()));
        Set<UUID> set = new LinkedHashSet<>(size);
        for (int i = 0; i < size; i++) {
            set.add(buf.readUUID());
        }
        return set;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
