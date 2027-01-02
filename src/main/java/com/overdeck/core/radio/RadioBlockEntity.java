package com.overdeck.core.radio;

import com.overdeck.core.media.YoutubeUrlValidator;
import com.overdeck.core.network.payload.RadioControlPayload;
import com.overdeck.core.network.payload.RadioLimitRejectedPayload;
import com.overdeck.core.network.payload.RadioSetMusicPayload;
import com.overdeck.core.network.payload.RadioSyncPayload;
import com.overdeck.core.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side BlockEntity for the standalone {@link RadioBlock}.
 * Participates in the global {@link ActiveRadioManager} slot limit and syncs to nearby players.
 */
public class RadioBlockEntity extends BlockEntity implements RadioSource {
    private static final double INTERACT_RANGE_SQ = 81.0;
    private static final double FORGET_RANGE_SQ = 80.0 * 80.0;

    private final RadioState radioState = new RadioState();
    private final Map<UUID, Long> syncedStampByPlayer = new HashMap<>();
    private int tickCounter = 0;

    public RadioBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RADIO.get(), pos, state);
    }

    @Override
    public boolean isRadioPlaying() {
        return radioState.isPlaying();
    }

    @Nullable
    private GlobalPos globalPos() {
        return level != null ? GlobalPos.of(level.dimension(), worldPosition) : null;
    }

    private void releaseRadioSlot() {
        if (level != null && !level.isClientSide) {
            ActiveRadioManager.release(globalPos());
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RadioBlockEntity be) {
        be.tickCounter++;
        if (be.tickCounter == 1) {
            be.updatePlayingBlockState();
        }
        if (be.tickCounter % 20 == 0 && level instanceof ServerLevel sl) {
            if (be.radioState.isIdleEmpty() && be.syncedStampByPlayer.isEmpty()) {
                return;
            }
            long stamp = be.radioState.getSyncStamp();
            double syncRange = Math.max(be.radioState.getRadius() + 16, 48);
            double syncRangeSq = syncRange * syncRange;
            for (ServerPlayer sp : sl.players()) {
                double dSq = sp.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (dSq <= syncRangeSq) {
                    if (!Long.valueOf(stamp).equals(be.syncedStampByPlayer.get(sp.getUUID()))) {
                        be.sendSyncToPlayer(sp);
                    }
                } else if (dSq > FORGET_RANGE_SQ) {
                    be.syncedStampByPlayer.remove(sp.getUUID());
                }
            }
            if (!be.syncedStampByPlayer.isEmpty() && sl.getServer() != null) {
                var playerList = sl.getServer().getPlayerList();
                be.syncedStampByPlayer.keySet().removeIf(uuid -> {
                    ServerPlayer p = playerList.getPlayer(uuid);
                    return p == null || p.level() != sl;
                });
            }
        }
    }

    public void handleSetMusic(ServerPlayer player, RadioSetMusicPayload payload) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        String normalized = YoutubeUrlValidator.normalizeOrNull(payload.url());
        if (normalized == null) {
            return;
        }
        if (normalized.isEmpty()) {
            radioState.stop();
            releaseRadioSlot();
            updatePlayingBlockState();
            setChanged();
            broadcastSync(false);
            return;
        }
        if (level instanceof ServerLevel sl) {
            if (!ActiveRadioManager.tryAcquire(sl.getServer(), globalPos())) {
                PacketDistributor.sendToPlayer(player, new RadioLimitRejectedPayload(worldPosition));
                return;
            }
        }
        radioState.applySetMusic(normalized, player.getGameProfile().getName());
        updatePlayingBlockState();
        setChanged();
        broadcastSync(false);
    }

    public void handleControl(ServerPlayer player, RadioControlPayload payload) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        RadioControlPayload.Action action = payload.action();
        if (action == RadioControlPayload.Action.STOP) {
            radioState.stop();
            releaseRadioSlot();
            updatePlayingBlockState();
            setChanged();
            broadcastSync(false);
            return;
        }
        if (action == RadioControlPayload.Action.SET_VOLUME) {
            // Volume is strictly client-local and not synchronized through the server.
            return;
        }
        if (action == RadioControlPayload.Action.SET_RADIUS) {
            radioState.applyControl(action, payload.value());
            setChanged();
            broadcastSync(false);
            return;
        }
        boolean willPlay = action == RadioControlPayload.Action.RESUME
                || (action == RadioControlPayload.Action.TOGGLE_PAUSE && !radioState.isPlaying());
        if (willPlay) {
            if (radioState.getUrl().isEmpty()) {
                return;
            }
            if (level instanceof ServerLevel sl) {
                if (!ActiveRadioManager.tryAcquire(sl.getServer(), globalPos())) {
                    PacketDistributor.sendToPlayer(player, new RadioLimitRejectedPayload(worldPosition));
                    return;
                }
            }
        }
        radioState.applyControl(action, payload.value());
        if (!radioState.isPlaying()) {
            releaseRadioSlot();
        }
        updatePlayingBlockState();
        setChanged();
        broadcastSync(false);
    }

    public void handleRequestSync(ServerPlayer player) {
        if (level == null || level.isClientSide || !isPlayerInInteractRange(player)) {
            return;
        }
        sendSyncToPlayer(player);
    }

    public void sendSyncToPlayer(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, radioState.toSyncPayload(worldPosition, false));
        syncedStampByPlayer.put(player.getUUID(), radioState.getSyncStamp());
    }

    public void broadcastSync(boolean removed) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        RadioSyncPayload payload = radioState.toSyncPayload(worldPosition, removed);
        long stamp = radioState.getSyncStamp();
        double range = removed ? 80.0 : Math.max(radioState.getRadius() + 16, 48);
        double rangeSq = range * range;
        for (ServerPlayer sp : sl.players()) {
            double dSq = sp.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
            if (dSq <= rangeSq) {
                PacketDistributor.sendToPlayer(sp, payload);
                if (!removed) {
                    syncedStampByPlayer.put(sp.getUUID(), stamp);
                }
            }
        }
        if (removed) {
            syncedStampByPlayer.clear();
        }
    }

    public void stopAndBroadcastRemoved() {
        radioState.stop();
        releaseRadioSlot();
        broadcastSync(true);
    }

    private void updatePlayingBlockState() {
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            if (state.hasProperty(RadioBlock.PLAYING)) {
                boolean playing = radioState.isPlaying();
                if (state.getValue(RadioBlock.PLAYING) != playing) {
                    level.setBlock(worldPosition, state.setValue(RadioBlock.PLAYING, playing), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private boolean isPlayerInInteractRange(ServerPlayer player) {
        return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= INTERACT_RANGE_SQ;
    }

    @Override
    public void setRemoved() {
        releaseRadioSlot();
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        radioState.saveToTag(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        radioState.loadFromTag(tag);
    }
}
