package com.overdeck.games.poker.common;

import com.overdeck.core.table.TableGameDefinition;
import com.overdeck.games.poker.PokerGameModule;
import com.overdeck.games.poker.engine.PokerAction;
import com.overdeck.games.poker.engine.PokerClientSnapshot;
import com.overdeck.games.poker.engine.PokerEvent;
import com.overdeck.games.poker.engine.PokerGameEngine;
import com.overdeck.games.poker.engine.PokerPlayerSeatState;
import com.overdeck.games.poker.engine.PokerWorldRenderState;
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
 * Common Minecraft definition connecting {@link PokerGameEngine} to {@code TableBlockEntity} and {@code CoreNetworking}.
 */
public final class PokerGameDefinition implements TableGameDefinition<
        PokerGameEngine,
        PokerClientSnapshot,
        PokerAction,
        PokerEvent,
        PokerWorldRenderState> {

    @Override
    public ResourceLocation id() {
        return PokerGameModule.GAME_ID;
    }

    @Override
    public String displayNameKey() {
        return "gui.overdeck.game.poker.title";
    }

    @Override
    public PokerGameEngine createEngine() {
        return new PokerGameEngine();
    }

    @Override
    public PokerWorldRenderState emptyWorldState() {
        return PokerWorldRenderState.EMPTY;
    }

    @Override
    public CompoundTag writeWorldState(PokerGameEngine engine, Map<UUID, Float> humanSeatAngles, Direction tableFacing) {
        return PokerCodecs.writeWorldState(engine, humanSeatAngles, tableFacing);
    }

    @Override
    public PokerWorldRenderState readWorldState(CompoundTag tag) {
        return PokerCodecs.readWorldState(tag);
    }

    @Override
    public List<UUID> getParticipantOrder(PokerGameEngine engine) {
        List<UUID> ids = new ArrayList<>();
        for (PokerPlayerSeatState ps : engine.getMatchPlayersView()) {
            ids.add(ps.getUuid());
        }
        return ids;
    }

    @Override
    public Map<UUID, Integer> getParticipantSlots(PokerGameEngine engine) {
        Map<UUID, Integer> map = new HashMap<>();
        for (PokerPlayerSeatState ps : engine.getMatchPlayersView()) {
            if (ps.getChairSlotIndex() >= 0) {
                map.put(ps.getUuid(), ps.getChairSlotIndex());
            }
        }
        return map;
    }

    @Override
    public void encodeAction(RegistryFriendlyByteBuf buf, PokerAction action) {
        PokerCodecs.encodeAction(buf, action);
    }

    @Override
    public PokerAction decodeAction(RegistryFriendlyByteBuf buf) {
        return PokerCodecs.decodeAction(buf);
    }

    @Override
    public void encodeSnapshot(RegistryFriendlyByteBuf buf, PokerClientSnapshot snapshot) {
        PokerCodecs.encodeSnapshot(buf, snapshot);
    }

    @Override
    public PokerClientSnapshot decodeSnapshot(RegistryFriendlyByteBuf buf) {
        return PokerCodecs.decodeSnapshot(buf);
    }

    @Override
    public void encodeEvent(RegistryFriendlyByteBuf buf, PokerEvent event) {
        PokerCodecs.encodeEvent(buf, event);
    }

    @Override
    public PokerEvent decodeEvent(RegistryFriendlyByteBuf buf) {
        return PokerCodecs.decodeEvent(buf);
    }
}
