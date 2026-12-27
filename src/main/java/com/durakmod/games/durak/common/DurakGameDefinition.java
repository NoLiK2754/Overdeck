package com.durakmod.games.durak.common;

import com.durakmod.core.lobby.BotIdentityRegistry;
import com.durakmod.core.table.TableGameDefinition;
import com.durakmod.games.durak.engine.DurakClientSnapshot;
import com.durakmod.games.durak.engine.DurakGameEngine;
import com.durakmod.games.durak.engine.DurakPlayerSeatState;
import com.durakmod.games.durak.engine.DurakWorldRenderState;
import com.durakmod.games.durak.DurakGameModule;
import com.durakmod.games.durak.engine.DurakAction;
import com.durakmod.games.durak.engine.DurakBluffCaughtEvent;
import com.durakmod.core.table.block.TableChairSlots;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Registers Durak's engine, codecs, NBT persistence, and world render state with {@code core}.
 */
public final class DurakGameDefinition implements TableGameDefinition<
        DurakGameEngine,
        DurakClientSnapshot,
        DurakAction,
        DurakBluffCaughtEvent,
        DurakWorldRenderState> {

    @Override
    public ResourceLocation id() {
        return DurakGameModule.GAME_ID;
    }

    @Override
    public String displayNameKey() {
        return "block.durakmod.durak_table";
    }

    @Override
    public DurakGameEngine createEngine() {
        return new DurakGameEngine();
    }

    @Override
    public DurakWorldRenderState emptyWorldState() {
        return DurakWorldRenderState.EMPTY_LOBBY;
    }

    @Override
    public void saveNbt(DurakGameEngine engine, CompoundTag tag) {
        DurakCodecs.saveNbt(engine, tag);
    }

    @Override
    public void loadNbt(DurakGameEngine engine, CompoundTag tag) {
        DurakCodecs.loadNbt(engine, tag);
    }

    @Override
    public CompoundTag writeWorldState(DurakGameEngine engine, Map<UUID, Float> humanSeatAngles, Direction tableFacing) {
        return DurakCodecs.writeWorldViewTag(engine, humanSeatAngles, tableFacing);
    }

    @Override
    public DurakWorldRenderState readWorldState(CompoundTag tag) {
        return DurakCodecs.readWorldViewTag(tag);
    }

    @Override
    public List<Float> getActiveBotSeatAngles(DurakGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        if (engine.isLobby()) {
            return List.of();
        }
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        float[] seatAngles = DurakCodecs.assignSeatAngles(players, humanSeatAngles, TableChairSlots.SLOTS);
        List<Float> botAngles = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            DurakPlayerSeatState ps = players.get(i);
            if (!ps.isLeftTable() && BotIdentityRegistry.isBotUuid(ps.getUuid()) && Float.isFinite(seatAngles[i])) {
                botAngles.add(seatAngles[i]);
            }
        }
        return botAngles;
    }

    @Override
    public List<UUID> getParticipantOrder(DurakGameEngine engine) {
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        List<UUID> order = new ArrayList<>(players.size());
        for (DurakPlayerSeatState ps : players) {
            order.add(ps.getUuid());
        }
        return order;
    }

    @Override
    public Map<UUID, Integer> getParticipantSlots(DurakGameEngine engine) {
        List<DurakPlayerSeatState> players = engine.getMatchPlayersView();
        Map<UUID, Integer> slots = new LinkedHashMap<>();
        for (DurakPlayerSeatState ps : players) {
            if (ps.getChairSlotIndex() >= 0) {
                slots.put(ps.getUuid(), ps.getChairSlotIndex());
            }
        }
        return slots;
    }

    @Override
    public void encodeAction(RegistryFriendlyByteBuf buf, DurakAction action) {
        DurakCodecs.encodeAction(buf, action);
    }

    @Override
    public DurakAction decodeAction(RegistryFriendlyByteBuf buf) {
        return DurakCodecs.decodeAction(buf);
    }

    @Override
    public void encodeSnapshot(RegistryFriendlyByteBuf buf, DurakClientSnapshot snapshot) {
        DurakCodecs.encodeSnapshot(buf, snapshot);
    }

    @Override
    public DurakClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        return DurakCodecs.decodeSnapshot(buf);
    }

    @Override
    public void encodeEvent(RegistryFriendlyByteBuf buf, DurakBluffCaughtEvent event) {
        DurakCodecs.encodeEvent(buf, event);
    }

    @Override
    public DurakBluffCaughtEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return DurakCodecs.decodeEvent(buf);
    }
}
