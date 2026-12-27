package com.durakmod.games.queenofspades.common;

import com.durakmod.core.table.TableGameDefinition;
import com.durakmod.games.queenofspades.QueenOfSpadesGameModule;
import com.durakmod.games.queenofspades.engine.QosAction;
import com.durakmod.games.queenofspades.engine.QosClientSnapshot;
import com.durakmod.games.queenofspades.engine.QosEvent;
import com.durakmod.games.queenofspades.engine.QosGameEngine;
import com.durakmod.games.queenofspades.engine.QosPlayerSeatState;
import com.durakmod.games.queenofspades.engine.QosWorldRenderState;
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
 * Common Minecraft definition connecting {@link QosGameEngine} to {@code TableBlockEntity} and {@code CoreNetworking}.
 */
public final class QosGameDefinition implements TableGameDefinition<
        QosGameEngine,
        QosClientSnapshot,
        QosAction,
        QosEvent,
        QosWorldRenderState> {

    @Override
    public ResourceLocation id() {
        return QueenOfSpadesGameModule.GAME_ID;
    }

    @Override
    public String displayNameKey() {
        return "gui.durakmod.game.queen_of_spades.title";
    }

    @Override
    public QosGameEngine createEngine() {
        return new QosGameEngine();
    }

    @Override
    public QosWorldRenderState emptyWorldState() {
        return QosWorldRenderState.EMPTY;
    }

    @Override
    public void saveNbt(QosGameEngine engine, CompoundTag tag) {
        QosCodecs.saveNbt(engine, tag);
    }

    @Override
    public void loadNbt(QosGameEngine engine, CompoundTag tag) {
        QosCodecs.loadNbt(engine, tag);
    }

    @Override
    public CompoundTag writeWorldState(QosGameEngine engine, Map<UUID, Float> humanSeatAngles, Direction tableFacing) {
        return QosCodecs.writeWorldState(engine, humanSeatAngles, tableFacing);
    }

    @Override
    public QosWorldRenderState readWorldState(CompoundTag tag) {
        return QosCodecs.readWorldState(tag);
    }

    @Override
    public List<Float> getActiveBotSeatAngles(QosGameEngine engine, Map<UUID, Float> humanSeatAngles) {
        return QosCodecs.getActiveBotSeatAngles(engine, humanSeatAngles);
    }

    @Override
    public List<UUID> getParticipantOrder(QosGameEngine engine) {
        List<UUID> ids = new ArrayList<>();
        for (QosPlayerSeatState ps : engine.getMatchPlayersView()) {
            ids.add(ps.getUuid());
        }
        return ids;
    }

    @Override
    public Map<UUID, Integer> getParticipantSlots(QosGameEngine engine) {
        Map<UUID, Integer> map = new HashMap<>();
        for (QosPlayerSeatState ps : engine.getMatchPlayersView()) {
            if (ps.getChairSlotIndex() >= 0) {
                map.put(ps.getUuid(), ps.getChairSlotIndex());
            }
        }
        return map;
    }

    @Override
    public void encodeAction(RegistryFriendlyByteBuf buf, QosAction action) {
        QosCodecs.encodeAction(buf, action);
    }

    @Override
    public QosAction decodeAction(RegistryFriendlyByteBuf buf) {
        return QosCodecs.decodeAction(buf);
    }

    @Override
    public void encodeSnapshot(RegistryFriendlyByteBuf buf, QosClientSnapshot snapshot) {
        QosCodecs.encodeSnapshot(buf, snapshot);
    }

    @Override
    public QosClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        return QosCodecs.decodeSnapshot(buf);
    }

    @Override
    public void encodeEvent(RegistryFriendlyByteBuf buf, QosEvent event) {
        QosCodecs.encodeEvent(buf, event);
    }

    @Override
    public QosEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return QosCodecs.decodeEvent(buf);
    }
}
