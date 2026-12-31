package com.overdeck.games.kozel.common;

import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.games.kozel.KozelGameModule;
import com.overdeck.games.kozel.engine.KozelAction;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelEvent;
import com.overdeck.games.kozel.engine.KozelGameEngine;
import com.overdeck.games.kozel.engine.KozelPlayerSeatState;
import com.overdeck.games.kozel.engine.KozelWorldRenderState;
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
 * Common Minecraft definition connecting {@link KozelGameEngine} to {@code TableBlockEntity} and {@code CoreNetworking}.
 */
public final class KozelGameDefinition implements TableGameDefinition<
        KozelGameEngine,
        KozelClientSnapshot,
        KozelAction,
        KozelEvent,
        KozelWorldRenderState> {

    @Override
    public ResourceLocation id() {
        return KozelGameModule.GAME_ID;
    }

    @Override
    public String displayNameKey() {
        return "gui.overdeck.game.kozel.title";
    }

    @Override
    public KozelGameEngine createEngine() {
        return new KozelGameEngine();
    }

    @Override
    public KozelWorldRenderState emptyWorldState() {
        return KozelWorldRenderState.EMPTY;
    }

    @Override
    public void saveNbt(KozelGameEngine engine, CompoundTag tag) {
        KozelCodecs.saveNbt(engine, tag);
    }

    @Override
    public void loadNbt(KozelGameEngine engine, CompoundTag tag) {
        KozelCodecs.loadNbt(engine, tag);
    }

    @Override
    public CompoundTag writeWorldState(KozelGameEngine engine, Map<UUID, Float> humanSeatAngles, Direction tableFacing) {
        return KozelCodecs.writeWorldState(engine, humanSeatAngles, tableFacing);
    }

    @Override
    public KozelWorldRenderState readWorldState(CompoundTag tag) {
        return KozelCodecs.readWorldState(tag);
    }

    @Override
    public List<Float> getActiveBotSeatAngles(KozelGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        return KozelCodecs.getActiveBotSeatAngles(engine, humanSeatAngles);
    }

    @Override
    public List<UUID> getParticipantOrder(KozelGameEngine engine) {
        List<UUID> ids = new ArrayList<>();
        for (KozelPlayerSeatState ps : engine.getMatchPlayersView()) {
            ids.add(ps.getUuid());
        }
        return ids;
    }

    @Override
    public Map<UUID, Integer> getParticipantSlots(KozelGameEngine engine) {
        Map<UUID, Integer> map = new HashMap<>();
        for (KozelPlayerSeatState ps : engine.getMatchPlayersView()) {
            if (ps.getChairSlotIndex() >= 0) {
                map.put(ps.getUuid(), ps.getChairSlotIndex());
            }
        }
        return map;
    }

    @Override
    public void encodeAction(RegistryFriendlyByteBuf buf, KozelAction action) {
        KozelCodecs.encodeAction(buf, action);
    }

    @Override
    public KozelAction decodeAction(RegistryFriendlyByteBuf buf) {
        return KozelCodecs.decodeAction(buf);
    }

    @Override
    public void encodeSnapshot(RegistryFriendlyByteBuf buf, KozelClientSnapshot snapshot) {
        KozelCodecs.encodeSnapshot(buf, snapshot);
    }

    @Override
    public KozelClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        return KozelCodecs.decodeSnapshot(buf);
    }

    @Override
    public void encodeEvent(RegistryFriendlyByteBuf buf, KozelEvent event) {
        KozelCodecs.encodeEvent(buf, event);
    }

    @Override
    public KozelEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return KozelCodecs.decodeEvent(buf);
    }
}
