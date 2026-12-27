package com.durakmod.core.client;

import com.durakmod.core.client.audio.TableMusicManager;
import com.durakmod.core.client.radio.StandaloneRadioManager;
import com.durakmod.core.client.radio.StandaloneRadioScreen;
import com.durakmod.core.client.render.TableParticipantRenderer;
import com.durakmod.core.client.render.TableVisualSyncState;
import com.durakmod.core.network.ClientPacketRouter;
import com.durakmod.core.network.payload.RadioLimitRejectedPayload;
import com.durakmod.core.network.payload.RadioOpenScreenPayload;
import com.durakmod.core.network.payload.RadioSyncPayload;
import com.durakmod.core.network.payload.TableDeckShuffleS2CPayload;
import com.durakmod.core.network.payload.TableEmotePayload;
import com.durakmod.core.network.payload.TableEventPayload;
import com.durakmod.core.network.payload.TableHandHoverS2CPayload;
import com.durakmod.core.network.payload.TableHandShuffleS2CPayload;
import com.durakmod.core.network.payload.TableMusicSyncPayload;
import com.durakmod.core.network.payload.TableStateSyncPayload;
import com.durakmod.core.registry.ModBlocks;
import com.durakmod.core.registry.ModSounds;
import com.durakmod.core.table.menu.TableMenu;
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
                payload.setByName(),
                payload.volume());
    }

    @Override
    public void onRadioLimitRejected(RadioLimitRejectedPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (mc.level.getBlockState(payload.pos()).is(ModBlocks.RADIO.get())) {
            StandaloneRadioManager.notifyLimitRejected(payload.pos());
        } else if (mc.level.getBlockState(payload.pos()).is(ModBlocks.DURAK_TABLE.get())) {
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
}
