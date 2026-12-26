package com.durakmod.core.client.ui;

import com.durakmod.core.client.audio.TableMusicManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/**
 * Compact tabletop-styled volume slider for synchronized table music.
 */
public class TableVolumeSlider extends AbstractSliderButton {

    public TableVolumeSlider(int x, int y, int width, int height) {
        super(x, y, width, height, Component.empty(), TableMusicManager.getVolume());
        updateMessage();
    }

    @Override
    protected void updateMessage() {
        int pct = Math.round((float) this.value * 100.0F);
        if (pct <= 0) {
            setMessage(Component.translatable("gui.durakmod.music_off"));
        } else {
            setMessage(Component.translatable("gui.durakmod.music_volume", pct));
        }
    }

    @Override
    protected void applyValue() {
        TableMusicManager.setVolume((float) this.value);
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
