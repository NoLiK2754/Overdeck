package com.durakmod.core.client.ui;

import com.durakmod.core.client.render.TableGeometry;
import com.durakmod.core.network.payload.TableMusicControlPayload;
import com.durakmod.core.network.payload.TableRequestSyncPayload;
import com.durakmod.core.network.payload.TableSetMusicPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Standalone tabletop radio modal screen for nearby standing or free-look players.
 */
public class RadioMusicScreen extends Screen {
    private final BlockPos tablePos;
    private final TableGeometry geometry = new TableGeometry();
    private final TableMusicOverlay musicOverlay;
    private TableVolumeSlider volumeSlider;

    public RadioMusicScreen(BlockPos tablePos) {
        super(Component.translatable("gui.durakmod.music.title"));
        this.tablePos = tablePos.immutable();
        this.musicOverlay = new TableMusicOverlay(
                url -> PacketDistributor.sendToServer(new TableSetMusicPayload(this.tablePos, url)),
                (action, val) -> PacketDistributor.sendToServer(
                        new TableMusicControlPayload(this.tablePos, action, val)),
                () -> {}
        );
    }

    public BlockPos getTablePos() {
        return tablePos;
    }

    @Override
    protected void init() {
        super.init();
        geometry.recompute(this.width, this.height);
        musicOverlay.init(geometry, this.font, w -> {}, this::addWidget);

        int sliderW = 140;
        int sliderH = 16;
        int sliderX = geometry.centerX - sliderW / 2;
        int sliderY = Math.max(8, geometry.musicModalY - sliderH - 6);
        this.volumeSlider = new TableVolumeSlider(this.tablePos, sliderX, sliderY, sliderW, sliderH);
        this.addWidget(this.volumeSlider);

        musicOverlay.openModal();
        musicOverlay.updateState(true);
        PacketDistributor.sendToServer(new TableRequestSyncPayload(tablePos));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Rendered by musicOverlay.renderModal translucent backdrop
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        musicOverlay.updateState(true);
        if (!musicOverlay.isModalOpen()) {
            this.onClose();
            return;
        }
        musicOverlay.renderModal(graphics, this.font, geometry, mouseX, mouseY, partialTick);
        if (volumeSlider != null) {
            volumeSlider.syncFromManager();
            volumeSlider.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (volumeSlider != null && volumeSlider.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(volumeSlider);
            if (button == 0) {
                this.setDragging(true);
            }
            return true;
        }
        if (musicOverlay.mouseClickedModal(geometry, mouseX, mouseY, button, this::setFocused)) {
            if (!musicOverlay.isModalOpen()) {
                this.onClose();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (musicOverlay.mouseDragged(geometry, mouseX, button)) {
            return true;
        }
        if (volumeSlider != null && this.getFocused() == volumeSlider && this.isDragging() && button == 0) {
            if (volumeSlider.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.setDragging(false);
        if (musicOverlay.mouseReleased(geometry, mouseX, button)) {
            return true;
        }
        if (volumeSlider != null && this.getFocused() == volumeSlider) {
            if (volumeSlider.mouseReleased(mouseX, mouseY, button)) {
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (musicOverlay.handleKeyPressed(keyCode, scanCode, modifiers)) {
            if (!musicOverlay.isModalOpen()) {
                this.onClose();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (musicOverlay.handleCharTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
