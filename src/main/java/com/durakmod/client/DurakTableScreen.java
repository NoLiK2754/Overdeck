package com.durakmod.client;

import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.menu.DurakTableMenu;
import com.durakmod.network.DurakActionPayload;
import com.durakmod.network.DurakMusicControlPayload;
import com.durakmod.network.DurakSetMusicPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

public class DurakTableScreen extends AbstractContainerScreen<DurakTableMenu> {

    private final DurakTableView view;

    public DurakTableScreen(DurakTableMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.view = new DurakTableView(new DurakTableView.ActionDispatcher() {
            @Override
            public void onSimpleAction(DurakActionPayload.ActionType type) {
                PacketDistributor.sendToServer(DurakActionPayload.simple(menu.getTablePos(), type));
            }

            @Override
            public void onCardAction(DurakActionPayload.ActionType type, int cardId) {
                PacketDistributor.sendToServer(DurakActionPayload.cardAction(menu.getTablePos(), type, cardId));
            }

            @Override
            public void onDefendAction(int cardId, int slotIndex) {
                PacketDistributor.sendToServer(new DurakActionPayload(
                        menu.getTablePos(), DurakActionPayload.ActionType.DEFEND, cardId, slotIndex));
            }

            @Override
            public void onInspectBluff(int slotIndex) {
                PacketDistributor.sendToServer(new DurakActionPayload(
                        menu.getTablePos(), DurakActionPayload.ActionType.INSPECT_BLUFF, -1, slotIndex));
            }

            @Override
            public void onSetMusic(String youtubeUrl) {
                PacketDistributor.sendToServer(new DurakSetMusicPayload(menu.getTablePos(), youtubeUrl));
            }

            @Override
            public void onMusicControl(DurakMusicControlPayload.ControlAction action, long valueMs) {
                PacketDistributor.sendToServer(new DurakMusicControlPayload(menu.getTablePos(), action, valueMs));
            }
        });
    }

    @Override
    protected void init() {
        super.init();
        this.view.init(this.width, this.height, this.font, this::addRenderableWidget, this::addWidget);
        this.imageWidth = this.width;
        this.imageHeight = this.height;
        this.leftPos = 0;
        this.topPos = 0;

        this.view.updateButtonStates(menu.getLatestSnapshot());
        PacketDistributor.sendToServer(DurakActionPayload.simple(menu.getTablePos(), DurakActionPayload.ActionType.REQUEST_SYNC));
        DurakTableMusic.ensurePlaying();
    }

    @Override
    public void removed() {
        DurakTableMusic.onScreenClosed();
        super.removed();
    }

    public void onSnapshotUpdated(ClientGameSnapshot snapshot) {
        this.view.onSnapshotUpdated(snapshot);
    }

    public void onEmoteReceived(UUID senderUuid, int emoteId) {
        this.view.onEmoteReceived(senderUuid, emoteId);
    }

    public void onBluffCaught(int slotIndex, UUID blufferUuid) {
        this.view.onBluffCaught(slotIndex, blufferUuid);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // Rendered inside DurakTableView
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        this.view.render(graphics, this.font, menu.getLatestSnapshot(), partialTick, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.view.mouseClickedModal(menu.getLatestSnapshot(), mouseX, mouseY, button, this::setFocused)) {
            return true;
        }
        for (GuiEventListener child : this.children()) {
            if (child.mouseClicked(mouseX, mouseY, button)) {
                this.setFocused(child);
                if (button == 0) {
                    this.setDragging(true);
                }
                return true;
            }
        }
        if (this.view.mouseClicked(menu.getLatestSnapshot(), mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.view.mouseDragged(mouseX, mouseY, button)) {
            return true;
        }
        if (this.getFocused() != null && this.isDragging() && button == 0) {
            if (this.getFocused().mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.setDragging(false);
        // Handle view release FIRST so focused buttons/EditBox cannot swallow progress-bar scrub release
        if (this.view.mouseReleased(menu.getLatestSnapshot(), mouseX, mouseY, button)) {
            return true;
        }
        if (this.getFocused() != null && this.getFocused().mouseReleased(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        this.view.renderTopOverlays(graphics, this.font, menu.getLatestSnapshot(), mouseX, mouseY, partialTick);
        this.view.renderTooltips(graphics, this.font, menu.getLatestSnapshot(), mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.view.handleKeyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.view.handleCharTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
