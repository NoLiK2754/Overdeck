package com.overdeck.core.client.ui;

import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.network.payload.TableMusicControlPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Compact tabletop-styled volume slider for synchronized table music.
 */
public class TableVolumeSlider extends AbstractSliderButton {
    private final BlockPos tablePos;
    private long lastSentMs = 0L;
    private boolean dragging = false;

    public TableVolumeSlider(BlockPos tablePos, int x, int y, int width, int height) {
        super(x, y, width, height, Component.empty(), TableMusicManager.getVolume());
        this.tablePos = tablePos.immutable();
        updateMessage();
    }

    public void syncFromManager() {
        if (!dragging) {
            float synced = TableMusicManager.getVolume();
            if (Math.abs(synced - (float) this.value) > 0.005F) {
                this.value = synced;
                updateMessage();
            }
        }
    }

    @Override
    protected void updateMessage() {
        int pct = Math.round((float) this.value * 100.0F);
        if (pct <= 0) {
            setMessage(Component.translatable("gui.overdeck.music_off"));
        } else {
            setMessage(Component.translatable("gui.overdeck.music_volume", pct));
        }
    }

    @Override
    protected void applyValue() {
        float vol = (float) this.value;
        TableMusicManager.setVolume(vol);
        long now = System.currentTimeMillis();
        if (now - lastSentMs >= 50L) {
            PacketDistributor.sendToServer(new TableMusicControlPayload(
                    tablePos, TableMusicControlPayload.ControlAction.SET_VOLUME, Math.round(vol * 1000.0F)));
            lastSentMs = now;
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY, int button) {
        this.dragging = true;
        super.onClick(mouseX, mouseY, button);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        this.dragging = false;
        float vol = (float) this.value;
        PacketDistributor.sendToServer(new TableMusicControlPayload(
                tablePos, TableMusicControlPayload.ControlAction.SET_VOLUME, Math.round(vol * 1000.0F)));
        this.lastSentMs = System.currentTimeMillis();
        super.onRelease(mouseX, mouseY);
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        int border = isHoveredOrFocused() ? 0xFFF2D27A : 0xFFCFA24A;
        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF102918);

        int innerW = w - 2;
        int fillW = Math.round((float) this.value * innerW);
        if (fillW > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, 0xFF286E40);
            graphics.fill(x + 1, y + 1, x + 1 + fillW, y + 2, 0x44FFFFFF);
        }

        int thumbW = 4;
        int thumbX = x + 1 + Math.round((float) this.value * (innerW - thumbW));
        graphics.fill(thumbX, y + 1, thumbX + thumbW, y + h - 1, isHoveredOrFocused() ? 0xFFFFE599 : 0xFFCFA24A);

        Font font = Minecraft.getInstance().font;
        graphics.drawCenteredString(font, getMessage(), x + w / 2, y + (h - 8) / 2, 0xFFFFF4D2);
    }
}
