package com.overdeck.core.radio;

import com.overdeck.core.media.RadioAudioBackend;
import com.overdeck.core.network.payload.RadioBackendSyncPayload;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * World-level server settings for Overdeck radio playback, persisted in Overworld SavedData
 * and synchronized across all connected players.
 */
public final class RadioBackendSavedData extends SavedData {
    private static final String DATA_NAME = "overdeck_radio_settings";
    private static final String TAG_BACKEND = "AudioBackend";
    private static final String TAG_CHANGED_BY = "ChangedBy";

    private static final Factory<RadioBackendSavedData> FACTORY =
            new Factory<>(RadioBackendSavedData::new, RadioBackendSavedData::load);

    private RadioAudioBackend backend = RadioAudioBackend.DEFAULT;
    private String changedBy = "";

    public RadioBackendSavedData() {
    }

    private RadioBackendSavedData(RadioAudioBackend backend, String changedBy) {
        this.backend = backend != null ? backend : RadioAudioBackend.DEFAULT;
        this.changedBy = changedBy != null ? changedBy : "";
    }

    public RadioAudioBackend getBackend() {
        return backend;
    }

    public String getChangedBy() {
        return changedBy;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putString(TAG_BACKEND, backend.id());
        if (!changedBy.isEmpty()) {
            tag.putString(TAG_CHANGED_BY, changedBy);
        }
        return tag;
    }

    private static RadioBackendSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        RadioAudioBackend loadedBackend = tag.contains(TAG_BACKEND, Tag.TAG_STRING)
                ? RadioAudioBackend.fromId(tag.getString(TAG_BACKEND))
                : RadioAudioBackend.DEFAULT;
        String loadedChangedBy = tag.contains(TAG_CHANGED_BY, Tag.TAG_STRING)
                ? tag.getString(TAG_CHANGED_BY)
                : "";
        return new RadioBackendSavedData(loadedBackend, loadedChangedBy);
    }

    public static RadioBackendSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public static RadioAudioBackend getActiveBackend(@Nullable MinecraftServer server) {
        if (server == null) {
            return RadioAudioBackend.DEFAULT;
        }
        return get(server).getBackend();
    }

    public static void setBackend(@Nullable MinecraftServer server,
                                  @Nullable RadioAudioBackend nextBackend,
                                  @Nullable String playerName) {
        if (server == null || nextBackend == null) {
            return;
        }
        RadioBackendSavedData data = get(server);
        if (data.backend == nextBackend) {
            return;
        }
        data.backend = nextBackend;
        data.changedBy = playerName != null ? playerName : "";
        data.setDirty();
        PacketDistributor.sendToAllPlayers(new RadioBackendSyncPayload(data.backend, data.changedBy));
    }

    public static void syncToPlayer(@Nullable ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return;
        }
        RadioBackendSavedData data = get(player.getServer());
        PacketDistributor.sendToPlayer(player, new RadioBackendSyncPayload(data.backend, data.changedBy));
    }
}
