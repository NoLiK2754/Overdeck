package com.overdeck.core.client;

import com.overdeck.core.client.audio.RadioBackendState;
import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.radio.StandaloneRadioManager;
import com.overdeck.core.client.radio.StandaloneRadioScreen;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.network.ClientPacketRouter;
import com.overdeck.core.network.payload.RadioBackendSyncPayload;
import com.overdeck.core.network.payload.RadioLimitRejectedPayload;
import com.overdeck.core.network.payload.RadioOpenScreenPayload;
import com.overdeck.core.network.payload.RadioSyncPayload;
import com.overdeck.core.network.payload.TableBettingSyncS2CPayload;
import com.overdeck.core.network.payload.TableDeckShuffleS2CPayload;
import com.overdeck.core.network.payload.TableEmotePayload;
import com.overdeck.core.network.payload.TableEventPayload;
import com.overdeck.core.network.payload.TableHandHoverS2CPayload;
import com.overdeck.core.network.payload.TableHandShuffleS2CPayload;
import com.overdeck.core.network.payload.TableMusicSyncPayload;
import com.overdeck.core.network.payload.TableStateSyncPayload;
import com.overdeck.core.network.payload.TableTeamSyncS2CPayload;
import com.overdeck.core.registry.ModBlocks;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.table.menu.TableMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;

/**
 * Core client-side implementation of {@link ClientPacketRouter.Handler}.
 */
public final class ClientPacketHandler implements ClientPacketRouter.Handler {
    @Override
    public void onStateSync(TableStateSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu instanceof TableMenu menu) {
            if (menu.getTablePos().equals(payload.tablePos())) {
                menu.setLatestSnapshot(payload.gameId(), payload.snapshot());
            }
        }
        if (mc.screen instanceof TableScreen screen
                && screen.getMenu().getTablePos().equals(payload.tablePos())) {
            screen.onGameSync(payload.gameId(), payload.snapshot());
        }
    }

    @Override
    public void onGameEvent(TableEventPayload payload) {
        TableGameWorldRenderer<?> worldRenderer = ClientGameRegistry.getWorldRenderer(payload.gameId());
        if (worldRenderer != null) {
            worldRenderer.onGameEvent(payload.tablePos(), payload.event());
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TableScreen screen
                && screen.getMenu().getTablePos().equals(payload.tablePos())) {
            screen.onGameEvent(payload.event());
        }
    }

    @Override
    public void onEmote(TableEmotePayload payload) {
        TableParticipantRenderer.onEmoteReceived(payload.tablePos(), payload.senderUuid(), payload.emoteId());
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.25F, 0.50F));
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

    @Override
    public void onRadioLimitRejected(RadioLimitRejectedPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (mc.level.getBlockState(payload.pos()).is(ModBlocks.RADIO.get())) {
            StandaloneRadioManager.notifyLimitRejected(payload.pos());
        } else if (mc.level.getBlockState(payload.pos()).is(ModBlocks.CARD_TABLE.get())) {
            TableMusicManager.notifyLimitRejected(payload.pos());
        }
    }

    @Override
    public void onRadioSync(RadioSyncPayload payload) {
        StandaloneRadioManager.applySync(payload);
    }

    @Override
    public void onRadioOpenScreen(RadioOpenScreenPayload payload) {
        Minecraft.getInstance().setScreen(new StandaloneRadioScreen(payload.radioPos()));
    }

    @Override
    public void onRadioBackendSync(RadioBackendSyncPayload payload) {
        RadioBackendState.applyServerSync(payload.backend(), payload.changedBy());
    }

    @Override
    public void onHandHover(TableHandHoverS2CPayload payload) {
        TableVisualSyncState.onRemoteHover(payload.tablePos(), payload.seatIndex(), payload.cardIndex());
    }

    @Override
    public void onHandShuffle(TableHandShuffleS2CPayload payload) {
        TableVisualSyncState.onRemoteHandShuffle(payload.tablePos(), payload.seatIndex());
    }

    @Override
    public void onDeckShuffle(TableDeckShuffleS2CPayload payload) {
        TableVisualSyncState.onDeckShuffle(payload.tablePos());
    }

    @Override
    public void onBettingSync(TableBettingSyncS2CPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(payload.tablePos()) instanceof TableBlockEntity tableBe) {
            tableBe.setClientBettingSnapshot(payload.snapshot());
        }
    }

    @Override
    public void onTeamSync(TableTeamSyncS2CPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(payload.tablePos()) instanceof TableBlockEntity tableBe) {
            tableBe.setClientTeamSnapshot(payload.snapshot());
        }
    }
}
