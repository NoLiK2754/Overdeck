package com.overdeck.core.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Stylized wooden / felt tabletop plaque button shared across all table games.
 */
public class TableButton extends Button {

    public enum Style {
        WOOD_GOLD(0xFF5A391E, 0xFF754B28, 0xFF332012, 0xFFCFA24A, 0xFFFFF3D1, 0xFF8A7D68),
        EMERALD(0xFF1A522E, 0xFF236E3E, 0xFF12301D, 0xFFCFA24A, 0xFFEFFFF2, 0xFF6B8573),
        CRIMSON(0xFF6E2027, 0xFF8C2932, 0xFF38161A, 0xFFC9954B, 0xFFFFECEC, 0xFF8C6B6E),
        ROYAL_BLUE(0xFF1F426E, 0xFF2B5994, 0xFF16263A, 0xFFCFA24A, 0xFFEBF4FF, 0xFF6D7E94),
        RADIO_DARK(0xFF153D26, 0xFF1F5737, 0xFF0E291A, 0xFF427354, 0xFFE8F5E9, 0xFF5A7563),
        RADIO_PRIMARY(0xFF287D3E, 0xFF34994E, 0xFF163D23, 0xFF68C97C, 0xFFFFFFFF, 0xFF6D8F76),
        RADIO_STOP(0xFF4F1D22, 0xFF6B262D, 0xFF2B1416, 0xFF8C464B, 0xFFFFE5E5, 0xFF7D5A5D);

        final int bgNormal;
        final int bgHover;
        final int bgDisabled;
        final int borderActive;
        final int textActive;
        final int textDisabled;

        Style(int bgNormal, int bgHover, int bgDisabled, int borderActive, int textActive, int textDisabled) {
            this.bgNormal = bgNormal;
            this.bgHover = bgHover;
            this.bgDisabled = bgDisabled;
            this.borderActive = borderActive;
            this.textActive = textActive;
            this.textDisabled = textDisabled;
        }
    }

    private final Style style;

    public TableButton(int x, int y, int width, int height, Component message, OnPress onPress, Style style) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.style = style;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        graphics.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x55000000);

        int bg = !this.active ? style.bgDisabled : (this.isHoveredOrFocused() ? style.bgHover : style.bgNormal);
        int border = !this.active ? 0xFF3B4D40 : (this.isHoveredOrFocused() ? 0xFFF2D27A : style.borderActive);

        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);

        if (this.active) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + 2, 0x33FFFFFF);
            graphics.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x44000000);
        }

        Font font = Minecraft.getInstance().font;
        int textColor = this.active ? style.textActive : style.textDisabled;
        int textY = y + (h - 8) / 2;
        graphics.drawCenteredString(font, getMessage(), x + w / 2, textY, textColor);
    }
}
