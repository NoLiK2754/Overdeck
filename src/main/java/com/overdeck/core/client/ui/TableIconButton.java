package com.overdeck.core.client.ui;

import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.render.TableGeometry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Compact dark-emerald and gold-framed square icon button used in the top-right table dock
 * and bottom-left emote trigger. Draws crisp procedural pixel-art icons with zero external texture dependency.
 */
public final class TableIconButton extends AbstractButton {
    public enum Icon {
        CAMERA_TOP,
        CAMERA_SEAT,
        MUSIC,
        DECK_STYLE,
        MENU,
        EMOTES
    }

    private final Consumer<TableIconButton> onPress;
    private Icon icon;
    private boolean highlighted = false;
    @Nullable
    private Supplier<Component> tooltipSupplier;

    public TableIconButton(int x, int y, int size, Icon icon,
                           Consumer<TableIconButton> onPress,
                           @Nullable Supplier<Component> tooltipSupplier) {
        super(x, y, size, size, Component.empty());
        this.icon = icon;
        this.onPress = onPress;
        this.tooltipSupplier = tooltipSupplier;
    }

    public void setIcon(Icon icon) {
        this.icon = icon;
    }

    public void setHighlighted(boolean highlighted) {
        this.highlighted = highlighted;
    }

    @Nullable
    public Component getTooltipText() {
        return tooltipSupplier != null ? tooltipSupplier.get() : null;
    }

    @Override
    public void onPress() {
        this.onPress.accept(this);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        boolean hovered = this.active && this.isHoveredOrFocused();
        boolean lit = hovered || highlighted;

        // Soft drop shadow
        g.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x55000000);

        // Deep emerald-wood salon body
        int bgTop = !active ? 0xBB161F1A : (lit ? 0xF01C5232 : 0xE20E2E1B);
        int bgBot = !active ? 0xBB0D1410 : (lit ? 0xF0113620 : 0xE6081D11);
        g.fillGradient(x, y, x + w, y + h, bgTop, bgBot);

        // Double gold-bronze frame
        int outerBorder = !active ? 0xFF555E58 : (lit ? 0xFFF2D27A : TableGeometry.GOLD_TRIM);
        int innerBorder = !active ? 0xFF333B36 : (lit ? TableGeometry.GOLD_TRIM : 0xFF6B5322);
        g.renderOutline(x, y, w, h, outerBorder);
        g.renderOutline(x + 1, y + 1, w - 2, h - 2, innerBorder);

        int fg = !active ? 0xFF8A948D : (lit ? 0xFFFFF2B8 : 0xFFE8D8A6);
        int accent = lit ? 0xFFFFE078 : 0xFFCFA24A;
        int cx = x + w / 2;
        int cy = y + h / 2;

        switch (icon) {
            case CAMERA_TOP -> drawCameraTopIcon(g, cx, cy, fg, accent);
            case CAMERA_SEAT -> drawCameraSeatIcon(g, cx, cy, fg, accent);
            case MUSIC -> drawMusicIcon(g, x, y, w, h, cx, cy, fg);
            case DECK_STYLE -> drawDeckIcon(g, cx, cy, fg, accent);
            case MENU -> drawMenuIcon(g, cx, cy, fg);
            case EMOTES -> drawEmotesIcon(g, cx, cy, fg, accent);
        }
    }

    private static void drawCameraTopIcon(GuiGraphics g, int cx, int cy, int fg, int accent) {
        // Stylized eye silhouette (looking down at table)
        g.fill(cx - 4, cy - 3, cx + 4, cy - 2, fg);
        g.fill(cx - 5, cy - 2, cx - 3, cy - 1, fg);
        g.fill(cx + 3, cy - 2, cx + 5, cy - 1, fg);
        g.fill(cx - 6, cy - 1, cx - 4, cy + 1, fg);
        g.fill(cx + 4, cy - 1, cx + 6, cy + 1, fg);
        g.fill(cx - 5, cy + 1, cx - 3, cy + 2, fg);
        g.fill(cx + 3, cy + 1, cx + 5, cy + 2, fg);
        g.fill(cx - 4, cy + 2, cx + 4, cy + 3, fg);
        // Iris & pupil
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, accent);
        g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFF0E2B19);
        g.fill(cx - 1, cy - 1, cx, cy, 0xFFFFFFFF);
    }

    private static void drawCameraSeatIcon(GuiGraphics g, int cx, int cy, int fg, int accent) {
        // Stylized chair / first-person seat icon
        g.fill(cx - 4, cy - 5, cx - 2, cy + 4, fg);      // Backrest & back leg
        g.fill(cx - 4, cy, cx + 4, cy + 2, accent);     // Seat cushion
        g.fill(cx + 2, cy + 1, cx + 4, cy + 5, fg);     // Front leg
        g.fill(cx - 4, cy + 2, cx - 2, cy + 5, fg);     // Back lower leg
        g.fill(cx - 2, cy - 4, cx + 2, cy - 3, fg);     // Top rail highlight
    }

    private static void drawMusicIcon(GuiGraphics g, int x, int y, int w, int h, int cx, int cy, int fg) {
        // Double eighth note
        g.fill(cx - 2, cy - 4, cx + 4, cy - 2, fg);     // Top beam
        g.fill(cx - 2, cy - 3, cx - 1, cy + 3, fg);     // Left stem
        g.fill(cx + 3, cy - 3, cx + 4, cy + 2, fg);     // Right stem
        g.fill(cx - 4, cy + 2, cx - 1, cy + 4, fg);     // Left note head
        g.fill(cx + 1, cy + 1, cx + 4, cy + 3, fg);     // Right note head

        // Status dot: green if playing with volume > 0, crimson slash/dot if muted
        boolean muted = TableMusicManager.getVolume() <= 0.005F;
        boolean playing = !muted && !TableMusicManager.isSyncedPaused() && TableMusicManager.hasMusicBarTrack();
        if (muted) {
            // Small diagonal mute indicator in corner
            g.fill(x + w - 6, y + h - 6, x + w - 3, y + h - 3, 0xFFFF6B6B);
        } else if (playing) {
            g.fill(x + w - 6, y + 3, x + w - 3, y + 6, 0xFF5CE68A);
        }
    }

    private static void drawDeckIcon(GuiGraphics g, int cx, int cy, int fg, int accent) {
        // Back card (shifted top-right)
        g.fill(cx - 1, cy - 5, cx + 5, cy + 3, 0xFF143C24);
        g.renderOutline(cx - 1, cy - 5, 6, 8, accent);
        // Front card (shifted bottom-left)
        g.fill(cx - 5, cy - 3, cx + 2, cy + 5, 0xFF1B4F30);
        g.renderOutline(cx - 5, cy - 3, 7, 8, fg);
        // Tiny gold pip in center of front card
        g.fill(cx - 2, cy, cx - 1, cy + 2, accent);
    }

    private static void drawMenuIcon(GuiGraphics g, int cx, int cy, int fg) {
        // Crisp 3-bar hamburger icon
        g.fill(cx - 5, cy - 4, cx + 5, cy - 2, fg);
        g.fill(cx - 5, cy - 1, cx + 5, cy + 1, fg);
        g.fill(cx - 5, cy + 2, cx + 5, cy + 4, fg);
    }

    private static void drawEmotesIcon(GuiGraphics g, int cx, int cy, int fg, int accent) {
        // Warm pixel smiley face
        g.fill(cx - 4, cy - 5, cx + 4, cy - 4, accent);
        g.fill(cx - 4, cy + 4, cx + 4, cy + 5, accent);
        g.fill(cx - 5, cy - 4, cx - 4, cy + 4, accent);
        g.fill(cx + 4, cy - 4, cx + 5, cy + 4, accent);
        g.fill(cx - 4, cy - 4, cx + 4, cy + 4, 0x44CFA24A);
        // Eyes
        g.fill(cx - 3, cy - 2, cx - 1, cy, fg);
        g.fill(cx + 1, cy - 2, cx + 3, cy, fg);
        // Smile arc
        g.fill(cx - 3, cy + 1, cx - 2, cy + 2, fg);
        g.fill(cx - 2, cy + 2, cx + 2, cy + 3, fg);
        g.fill(cx + 2, cy + 1, cx + 3, cy + 2, fg);
    }
}
