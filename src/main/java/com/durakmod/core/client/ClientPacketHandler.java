package com.durakmod.core.client;

import com.durakmod.core.client.audio.TableMusicManager;
import com.durakmod.core.network.ClientPacketRouter;
import com.durakmod.core.network.payload.TableEmotePayload;
import com.durakmod.core.network.payload.TableEventPayload;
import com.durakmod.core.network.payload.TableMusicSyncPayload;
import com.durakmod.core.network.payload.TableStateSyncPayload;
import com.durakmod.core.table.menu.TableMenu;
import net.minecraft.client.Minecraft;

/**
 * Core client-side implementation of {@link ClientPacketRouter.Handler}.
 */
public final class ClientPacketHandler implements ClientPacketRouter.Handler {
    @Override
    public void onStateSync(TableStateSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu instanceof TableMenu menu) {
            if (menu.getTablePos().equals(payload.tablePos())) {
                menu.setLatestSnapshot(payload.snapshot());
            }
        }
        if (mc.screen instanceof TableScreen screen
                && screen.getMenu().getTablePos().equals(payload.tablePos())) {
            screen.onSnapshotUpdated(payload.snapshot());
        }
    }

    @Override
    public void onGameEvent(TableEventPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TableScreen screen
                && screen.getMenu().getTablePos().equals(payload.tablePos())) {
            screen.onGameEvent(payload.event());
        }
    }

    @Override
    public void onEmote(TableEmotePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TableScreen screen
                && screen.getMenu().getTablePos().equals(payload.tablePos())) {
            screen.onEmoteReceived(payload.senderUuid(), payload.emoteId());
        }
    }

    @Override
    public void onMusicSync(TableMusicSyncPayload payload) {
        TableMusicManager.applySyncedTrack(
                payload.tablePos(),
                payload.trackId(),
                payload.controlRev(),
                payload.youtubeUrl(),
                payload.paused(),
                payload.positionMs(),
                payload.setByName());
    }
}
