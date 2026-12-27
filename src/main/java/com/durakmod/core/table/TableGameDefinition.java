package com.durakmod.core.table;

import com.durakmod.core.game.TableGameAction;
import com.durakmod.core.game.TableGameEngine;
import com.durakmod.core.game.TableGameEvent;
import com.durakmod.core.game.TableGameSnapshot;
import com.durakmod.core.game.TableWorldState;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Common Minecraft bridge between a pure-Java {@link TableGameEngine} and the shared
 * {@code TableBlockEntity} / {@code CoreNetworking} infrastructure.
 */
public interface TableGameDefinition<
        E extends TableGameEngine,
        S extends TableGameSnapshot,
        A extends TableGameAction,
        EV extends TableGameEvent,
        W extends TableWorldState> {

    ResourceLocation id();

    String displayNameKey();

    E createEngine();

    W emptyWorldState();

    void saveNbt(E engine, CompoundTag tag);

    void loadNbt(E engine, CompoundTag tag);

    /**
     * Writes the public 3D world state. Seat slot indices MUST be resolved against
     * {@code TableChairSlots.getSlotsForFacing(tableFacing)} (same index space as the table's
     * {@code seats[0..5]}), never against the NORTH-only default slot list.
     */
    CompoundTag writeWorldState(E engine, Map<UUID, Float> humanSeatAngles, Direction tableFacing);

    W readWorldState(CompoundTag tag);

    default List<Float> getActiveBotSeatAngles(E engine, Map<UUID, Float> humanSeatAngles) {
        return List.of();
    }

    default List<UUID> getParticipantOrder(E engine) {
        return List.of();
    }

    default Map<UUID, Integer> getParticipantSlots(E engine) {
        return Map.of();
    }

    void encodeAction(RegistryFriendlyByteBuf buf, A action);

    A decodeAction(RegistryFriendlyByteBuf buf);

    void encodeSnapshot(RegistryFriendlyByteBuf buf, S snapshot);

    S decodeSnapshot(RegistryFriendlyByteBuf buf);

    void encodeEvent(RegistryFriendlyByteBuf buf, EV event);

    EV decodeEvent(RegistryFriendlyByteBuf buf);
}
