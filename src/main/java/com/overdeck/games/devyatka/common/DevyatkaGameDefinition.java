package com.overdeck.games.devyatka.common;

import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.games.devyatka.DevyatkaGameModule;
import com.overdeck.games.devyatka.engine.DevyatkaAction;
import com.overdeck.games.devyatka.engine.DevyatkaClientSnapshot;
import com.overdeck.games.devyatka.engine.DevyatkaEvent;
import com.overdeck.games.devyatka.engine.DevyatkaGameEngine;
import com.overdeck.games.devyatka.engine.DevyatkaPlayerSeatState;
import com.overdeck.games.devyatka.engine.DevyatkaWorldRenderState;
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
 * Common Minecraft definition connecting {@link DevyatkaGameEngine} to {@code TableBlockEntity} and {@code CoreNetworking}.
 */
public final class DevyatkaGameDefinition implements TableGameDefinition<
        DevyatkaGameEngine,
        DevyatkaClientSnapshot,
        DevyatkaAction,
        DevyatkaEvent,
        DevyatkaWorldRenderState> {

    @Override
    public ResourceLocation id() {
        return DevyatkaGameModule.GAME_ID;
    }

    @Override
    public String displayNameKey() {
        return "gui.overdeck.game.devyatka.title";
    }

    @Override
    public DevyatkaGameEngine createEngine() {
        return new DevyatkaGameEngine();
    }

    @Override
    public DevyatkaWorldRenderState emptyWorldState() {
        return DevyatkaWorldRenderState.EMPTY;
    }

    @Override
    public void saveNbt(DevyatkaGameEngine engine, CompoundTag tag) {
        DevyatkaCodecs.saveNbt(engine, tag);
    }

    @Override
    public void loadNbt(DevyatkaGameEngine engine, CompoundTag tag) {
        DevyatkaCodecs.loadNbt(engine, tag);
    }

    @Override
    public CompoundTag writeWorldState(DevyatkaGameEngine engine, Map<UUID, Float> humanSeatAngles, Direction tableFacing) {
        return DevyatkaCodecs.writeWorldState(engine, humanSeatAngles, tableFacing);
    }

    @Override
    public DevyatkaWorldRenderState readWorldState(CompoundTag tag) {
        return DevyatkaCodecs.readWorldState(tag);
    }

    @Override
    public List<Float> getActiveBotSeatAngles(DevyatkaGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        return DevyatkaCodecs.getActiveBotSeatAngles(engine, humanSeatAngles);
    }

    @Override
    public List<UUID> getParticipantOrder(DevyatkaGameEngine engine) {
        List<UUID> ids = new ArrayList<>();
        for (DevyatkaPlayerSeatState ps : engine.getMatchPlayersView()) {
            ids.add(ps.getUuid());
        }
        return ids;
    }

    @Override
    public Map<UUID, Integer> getParticipantSlots(DevyatkaGameEngine engine) {
        Map<UUID, Integer> map = new HashMap<>();
        for (DevyatkaPlayerSeatState ps : engine.getMatchPlayersView()) {
            if (ps.getChairSlotIndex() >= 0) {
                map.put(ps.getUuid(), ps.getChairSlotIndex());
            }
        }
        return map;
    }

    @Override
    public void encodeAction(RegistryFriendlyByteBuf buf, DevyatkaAction action) {
        DevyatkaCodecs.encodeAction(buf, action);
    }

    @Override
    public DevyatkaAction decodeAction(RegistryFriendlyByteBuf buf) {
        return DevyatkaCodecs.decodeAction(buf);
    }

    @Override
    public void encodeSnapshot(RegistryFriendlyByteBuf buf, DevyatkaClientSnapshot snapshot) {
        DevyatkaCodecs.encodeSnapshot(buf, snapshot);
    }

    @Override
    public DevyatkaClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        return DevyatkaCodecs.decodeSnapshot(buf);
    }

    @Override
    public void encodeEvent(RegistryFriendlyByteBuf buf, DevyatkaEvent event) {
        DevyatkaCodecs.encodeEvent(buf, event);
    }

    @Override
    public DevyatkaEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return DevyatkaCodecs.decodeEvent(buf);
    }
}
