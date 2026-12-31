package com.overdeck.games.chest.common;

import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.games.chest.ChestGameModule;
import com.overdeck.games.chest.engine.ChestAction;
import com.overdeck.games.chest.engine.ChestClientSnapshot;
import com.overdeck.games.chest.engine.ChestEvent;
import com.overdeck.games.chest.engine.ChestGameEngine;
import com.overdeck.games.chest.engine.ChestPlayerSeatState;
import com.overdeck.games.chest.engine.ChestWorldRenderState;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Common Minecraft definition connecting {@link ChestGameEngine} to {@code TableBlockEntity} and {@code CoreNetworking}.
 */
public final class ChestGameDefinition implements TableGameDefinition<
        ChestGameEngine,
        ChestClientSnapshot,
        ChestAction,
        ChestEvent,
        ChestWorldRenderState> {

    @Override
    public ResourceLocation id() {
        return ChestGameModule.GAME_ID;
    }

    @Override
    public String displayNameKey() {
        return "gui.overdeck.game.chest.title";
    }

    @Override
    public ChestGameEngine createEngine() {
        return new ChestGameEngine();
    }

    @Override
    public ChestWorldRenderState emptyWorldState() {
        return ChestWorldRenderState.EMPTY;
    }

    @Override
    public void saveNbt(ChestGameEngine engine, CompoundTag tag) {
        ChestCodecs.saveNbt(engine, tag);
    }

    @Override
    public void loadNbt(ChestGameEngine engine, CompoundTag tag) {
        ChestCodecs.loadNbt(engine, tag);
    }

    @Override
    public CompoundTag writeWorldState(ChestGameEngine engine, Map<UUID, Float> humanSeatAngles, Direction tableFacing) {
        return ChestCodecs.writeWorldState(engine, humanSeatAngles, tableFacing);
    }

    @Override
    public ChestWorldRenderState readWorldState(CompoundTag tag) {
        return ChestCodecs.readWorldState(tag);
    }

    @Override
    public List<Float> getActiveBotSeatAngles(ChestGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        return ChestCodecs.getActiveBotSeatAngles(engine, humanSeatAngles);
    }

    @Override
    public List<UUID> getParticipantOrder(ChestGameEngine engine) {
        List<UUID> ids = new ArrayList<>();
        for (ChestPlayerSeatState ps : engine.getMatchPlayersView()) {
            ids.add(ps.getUuid());
        }
        return ids;
    }

    @Override
    public Map<UUID, Integer> getParticipantSlots(ChestGameEngine engine) {
        Map<UUID, Integer> map = new HashMap<>();
        for (ChestPlayerSeatState ps : engine.getMatchPlayersView()) {
            if (ps.getChairSlotIndex() >= 0) {
                map.put(ps.getUuid(), ps.getChairSlotIndex());
            }
        }
        return map;
    }

    @Override
    public void encodeAction(RegistryFriendlyByteBuf buf, ChestAction action) {
        ChestCodecs.encodeAction(buf, action);
    }

    @Override
    public ChestAction decodeAction(RegistryFriendlyByteBuf buf) {
        return ChestCodecs.decodeAction(buf);
    }

    @Override
    public void encodeSnapshot(RegistryFriendlyByteBuf buf, ChestClientSnapshot snapshot) {
        ChestCodecs.encodeSnapshot(buf, snapshot);
    }

    @Override
    public ChestClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        return ChestCodecs.decodeSnapshot(buf);
    }

    @Override
    public void encodeEvent(RegistryFriendlyByteBuf buf, ChestEvent event) {
        ChestCodecs.encodeEvent(buf, event);
    }

    @Override
    public ChestEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return ChestCodecs.decodeEvent(buf);
    }
}
