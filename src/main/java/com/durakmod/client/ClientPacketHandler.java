package com.durakmod.client;

import com.durakmod.menu.DurakTableMenu;
import com.durakmod.network.DurakBluffCaughtPayload;
import com.durakmod.network.DurakEmotePayload;
import com.durakmod.network.DurakMusicSyncPayload;
import com.durakmod.network.DurakStateSyncPayload;
import net.minecraft.client.Minecraft;

public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void handleStateSync(DurakStateSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu instanceof DurakTableMenu menu) {
            if (menu.getTablePos().equals(payload.tablePos())) {
                menu.setLatestSnapshot(payload.snapshot());
            }
        }
        if (mc.screen instanceof DurakTableScreen screen) {
            screen.onSnapshotUpdated(payload.snapshot());
        }
    }

    public static void handleEmote(DurakEmotePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DurakTableScreen screen
                && screen.getMenu().getTablePos().equals(payload.tablePos())) {
            screen.onEmoteReceived(payload.senderUuid(), payload.emoteId());
        }
    }

    public static void handleBluffCaught(DurakBluffCaughtPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DurakTableScreen screen
                && screen.getMenu().getTablePos().equals(payload.tablePos())) {
            screen.onBluffCaught(payload.slotIndex(), payload.blufferUuid());
        }
    }

    public static void handleMusicSync(DurakMusicSyncPayload payload) {
        DurakTableMusic.applySyncedTrack(
                payload.tablePos(),
                payload.trackId(),
                payload.controlRev(),
                payload.youtubeUrl(),
                payload.paused(),
                payload.positionMs(),
                payload.setByName());
    }
}
