package com.overdeck.core.client.ui;

import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.DeckStyle;
import com.overdeck.core.client.render.DeckStyleRegistry;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared client-side graphical deck-style button and modal picker overlay for {@link com.overdeck.core.client.TableScreen}.
 * Renders a stylized preview of the active deck attached to the lobby window (in lobby) or
 * above the bottom-left status plaque (during gameplay), and opens an emerald/gold selection overlay.
 */
public final class TableDeckStyleOverlay {
    private static final int BG_PANEL = 0xF00C2A19;
    private static final int BG_BTN = 0xE60C2A19;
    private static final int BG_BTN_HOVER = 0xF2154227;
    private static final int BG_CARD = 0xCC113621;
    private static final int BG_CARD_HOVER = 0xDD174229;
    private static final int BG_CARD_SELECTED = 0xEE1A4A2E;
    private static final int GOLD = 0xFFCFA24A;
    private static final int GOLD_BRIGHT = 0xFFF2D27A;
    private static final int GOLD_DIM = 0xFF7D622A;
    private static final int BORDER_MUTED = 0xFF3E634B;

    private final Runnable onOpeningOverlay;

    private boolean open = false;
    private int scrollY = 0;
    private int maxScrollY = 0;

    private TableGeometry.RectHitBox buttonBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
    private TableGeometry.RectHitBox modalBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
    private TableGeometry.RectHitBox closeBtnBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
    private TableGeometry.RectHitBox gridBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
    private boolean buttonVisible = false;

    public TableDeckStyleOverlay(Runnable onOpeningOverlay) {
        this.onOpeningOverlay = onOpeningOverlay;
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        if (open) {
            return;
        }
        onOpeningOverlay.run();
        open = true;
        scrollY = 0;
    }

    public void close() {
        open = false;
    }

    public void toggle() {
        if (open) {
            close();
        } else {
            open();
        }
    }

    public boolean isMouseOverButton(double mouseX, double mouseY) {
        return buttonVisible && buttonBounds.contains(mouseX, mouseY);
    }

    public void updateLayout(TableGeometry geo, boolean inLobby, boolean showButton) {
        // Attached graphical card-stack tab is shown beside the lobby panel; during matches
        // the compact top-right dock icon triggers this overlay instead.
        this.buttonVisible = inLobby && showButton;

        int btnW = geo.compactLayout ? 34 : 38;
        int btnH = geo.compactLayout ? 44 : 50;
        if (inLobby) {
            TableGeometry.RectHitBox lobby = LobbyGameShowcasePanel.computePanelBounds(geo);
            int bx = Math.max(2, lobby.x() - btnW);
            int by = lobby.y() + Math.min(38, Math.max(10, (lobby.h() - btnH) / 5));
            this.buttonBounds = new TableGeometry.RectHitBox(bx, by, btnW, btnH);
        } else {
            this.buttonBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
        }

        int mw = Mth.clamp(geo.screenW - 40, 248, 344);
        int mh = Mth.clamp(geo.screenH - 56, 170, 238);
        int mx = geo.centerX - mw / 2;
        int my = geo.centerY - mh / 2;
        this.modalBounds = new TableGeometry.RectHitBox(mx, my, mw, mh);

        int closeSize = 14;
        this.closeBtnBounds = new TableGeometry.RectHitBox(mx + mw - closeSize - 6, my + 6, closeSize, closeSize);
        this.gridBounds = new TableGeometry.RectHitBox(mx + 10, my + 26, mw - 20, mh - 36);
    }

    public List<Rect2i> getExtraAreas() {
        List<Rect2i> areas = new ArrayList<>(2);
        if (buttonVisible && buttonBounds.w() > 0 && buttonBounds.h() > 0) {
            areas.add(new Rect2i(buttonBounds.x(), buttonBounds.y(), buttonBounds.w(), buttonBounds.h()));
        }
        if (open && modalBounds.w() > 0 && modalBounds.h() > 0) {
            areas.add(new Rect2i(modalBounds.x(), modalBounds.y(), modalBounds.w(), modalBounds.h()));
        }
        return areas;
    }

    public void renderButton(GuiGraphics graphics, int mouseX, int mouseY, boolean allowHover) {
        if (!buttonVisible) {
            return;
        }
        int x = buttonBounds.x();
        int y = buttonBounds.y();
        int w = buttonBounds.w();
        int h = buttonBounds.h();
        boolean hovered = allowHover && !open && buttonBounds.contains(mouseX, mouseY);
        boolean activeFrame = hovered || open;

        // Drop shadow
        graphics.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x55000000);

        // Dark emerald felt fill
        graphics.fill(x, y, x + w, y + h, hovered ? BG_BTN_HOVER : BG_BTN);

        // Double gold-bronze frame
        int outerBorder = activeFrame ? GOLD_BRIGHT : GOLD;
        int innerBorder = activeFrame ? GOLD : GOLD_DIM;
        graphics.renderOutline(x, y, w, h, outerBorder);
        graphics.renderOutline(x + 2, y + 2, w - 4, h - 4, innerBorder);

        // Corner accent dots
        graphics.fill(x + 1, y + 1, x + 2, y + 2, outerBorder);
        graphics.fill(x + w - 2, y + 1, x + w - 1, y + 2, outerBorder);
        graphics.fill(x + 1, y + h - 2, x + 2, y + h - 1, outerBorder);
        graphics.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, outerBorder);

        // Stylized mini stacked deck preview reflecting the active deck style
        DeckStyle active = DeckStyleRegistry.getActive();
        int cardW = Math.max(16, w - 14);
        int cardH = Math.min(h - 14, Math.round(cardW * 1.5F));
        cardW = Math.max(14, Math.round(cardH / 1.5F));
        int cx = x + (w - cardW) / 2;
        int cy = y + (h - cardH) / 2 - (hovered ? 1 : 0);

        // Underlying stack layers
        CardRenderer.drawFullTexture(graphics, active.cardBackTexture(), active.cardBackEmissiveTexture(),
                cx + 2, cy + 3, cardW, cardH, 0.58F);
        CardRenderer.drawFullTexture(graphics, active.cardBackTexture(), active.cardBackEmissiveTexture(),
                cx + 1, cy + 1, cardW, cardH, 0.78F);
        // Top card
        CardRenderer.drawFullTexture(graphics, active.cardBackTexture(), active.cardBackEmissiveTexture(),
                cx - 1, cy - 1, cardW, cardH, hovered ? 1.0F : 0.94F);
    }

    public void renderButtonTooltip(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (!buttonVisible || open || !buttonBounds.contains(mouseX, mouseY)) {
            return;
        }
        DeckStyle active = DeckStyleRegistry.getActive();
        Component name = Component.translatable(active.translationKey());
        graphics.renderTooltip(font,
                Component.translatable("gui.overdeck.deck.button_tooltip", name),
                mouseX, mouseY);
    }

    public void renderModal(GuiGraphics graphics, Font font, TableGeometry geo, int mouseX, int mouseY) {
        if (!open) {
            return;
        }
        // Dimmed backdrop covering entire screen
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x88000000);

        int mx = modalBounds.x();
        int my = modalBounds.y();
        int mw = modalBounds.w();
        int mh = modalBounds.h();

        // Modal shadow & dark emerald felt body
        graphics.fill(mx + 3, my + 4, mx + mw + 3, my + mh + 4, 0x88000000);
        graphics.fill(mx, my, mx + mw, my + mh, BG_PANEL);

        // Double gold-bronze frame
        graphics.renderOutline(mx, my, mw, mh, GOLD);
        graphics.renderOutline(mx + 2, my + 2, mw - 4, mh - 4, GOLD_DIM);

        // Header bar & title
        graphics.fill(mx + 3, my + 3, mx + mw - 3, my + 22, 0xCC091F13);
        graphics.fill(mx + 3, my + 22, mx + mw - 3, my + 23, GOLD_DIM);
        graphics.drawCenteredString(font, Component.translatable("gui.overdeck.deck.title"),
                mx + mw / 2, my + 8, 0xFFFFE599);

        // Close button (X)
        boolean closeHover = closeBtnBounds.contains(mouseX, mouseY);
        graphics.fill(closeBtnBounds.x(), closeBtnBounds.y(),
                closeBtnBounds.x() + closeBtnBounds.w(), closeBtnBounds.y() + closeBtnBounds.h(),
                closeHover ? 0xFF8C2932 : 0xFF5A1C22);
        graphics.renderOutline(closeBtnBounds.x(), closeBtnBounds.y(),
                closeBtnBounds.w(), closeBtnBounds.h(), closeHover ? GOLD_BRIGHT : GOLD);
        graphics.drawCenteredString(font, Component.literal("x"),
                closeBtnBounds.x() + closeBtnBounds.w() / 2, closeBtnBounds.y() + 3, 0xFFFFECEC);

        // Style grid
        List<DeckStyle> styles = DeckStyleRegistry.all();
        String activeId = DeckStyleRegistry.getActiveId();
        int cols = computeCols(styles.size());
        int gap = 8;
        int scrollbarReserve = 0;
        int cellH = 92;
        int rows = Math.max(1, (styles.size() + cols - 1) / cols);
        int contentH = rows * cellH + Math.max(0, rows - 1) * gap;
        this.maxScrollY = Math.max(0, contentH - gridBounds.h());
        this.scrollY = Mth.clamp(this.scrollY, 0, this.maxScrollY);
        if (this.maxScrollY > 0) {
            scrollbarReserve = 6;
        }

        int usableW = gridBounds.w() - scrollbarReserve;
        int cellW = Math.min(136, (usableW - gap * (cols - 1)) / cols);
        int totalRowW = cols * cellW + gap * (cols - 1);
        int startX = gridBounds.x() + Math.max(0, (usableW - totalRowW) / 2);

        graphics.enableScissor(gridBounds.x(), gridBounds.y(),
                gridBounds.x() + gridBounds.w(), gridBounds.y() + gridBounds.h());

        for (int i = 0; i < styles.size(); i++) {
            DeckStyle style = styles.get(i);
            int col = i % cols;
            int row = i / cols;
            int cx = startX + col * (cellW + gap);
            int cy = gridBounds.y() + row * (cellH + gap) - scrollY;
            if (cy + cellH < gridBounds.y() || cy > gridBounds.y() + gridBounds.h()) {
                continue;
            }
            boolean selected = style.id().equals(activeId);
            boolean hovered = gridBounds.contains(mouseX, mouseY)
                    && mouseX >= cx && mouseX < cx + cellW
                    && mouseY >= cy && mouseY < cy + cellH;

            int bg = selected ? BG_CARD_SELECTED : (hovered ? BG_CARD_HOVER : BG_CARD);
            int border = selected ? GOLD_BRIGHT : (hovered ? GOLD : BORDER_MUTED);
            graphics.fill(cx, cy, cx + cellW, cy + cellH, bg);
            graphics.renderOutline(cx, cy, cellW, cellH, border);
            if (selected) {
                graphics.renderOutline(cx + 1, cy + 1, cellW - 2, cellH - 2, GOLD);
            }

            // Preview pair: card back (left) + sample face card (right)
            int previewH = 54;
            int previewW = Math.round(previewH / 1.5F); // 36
            int pairTotalW = previewW * 2 - 4;
            int pairStartX = cx + (cellW - pairTotalW) / 2;
            int pairY = cy + 10;

            CardRenderer.drawDeckStyleBack(graphics, style, pairStartX, pairY + 2, previewW, previewH);
            CardRenderer.drawDeckStylePreviewFace(graphics, style,
                    pairStartX + previewW - 4, pairY - 1, previewW, previewH);

            // Active check badge
            if (selected) {
                int bx = cx + cellW - 14;
                int by = cy + 4;
                graphics.fill(bx, by, bx + 10, by + 10, 0xFF1F6E3C);
                graphics.renderOutline(bx, by, 10, 10, GOLD_BRIGHT);
                graphics.drawCenteredString(font, Component.literal("✓"), bx + 5, by + 1, 0xFFFFF4C8);
            }

            // Localized deck name
            Component name = Component.translatable(style.translationKey());
            String trimmed = font.plainSubstrByWidth(name.getString(), cellW - 10);
            int nameColor = selected ? 0xFFFFF0B8 : (hovered ? 0xFFFFFFFF : 0xFFD8E6DC);
            graphics.drawCenteredString(font, trimmed, cx + cellW / 2, cy + cellH - 16, nameColor);
        }

        graphics.disableScissor();

        // Scrollbar when needed
        if (this.maxScrollY > 0) {
            int trackX = gridBounds.x() + gridBounds.w() - 4;
            int trackY = gridBounds.y();
            int trackH = gridBounds.h();
            graphics.fill(trackX, trackY, trackX + 3, trackY + trackH, 0x88091F13);
            int thumbH = Math.max(18, Math.round(trackH * (trackH / (float) (trackH + maxScrollY))));
            int thumbY = trackY + Math.round((trackH - thumbH) * (scrollY / (float) maxScrollY));
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, GOLD);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (open) {
            if (button != 0) {
                return true;
            }
            if (closeBtnBounds.contains(mouseX, mouseY) || !modalBounds.contains(mouseX, mouseY)) {
                close();
                return true;
            }
            if (gridBounds.contains(mouseX, mouseY)) {
                List<DeckStyle> styles = DeckStyleRegistry.all();
                int cols = computeCols(styles.size());
                int gap = 8;
                int scrollbarReserve = maxScrollY > 0 ? 6 : 0;
                int cellH = 92;
                int usableW = gridBounds.w() - scrollbarReserve;
                int cellW = Math.min(136, (usableW - gap * (cols - 1)) / cols);
                int totalRowW = cols * cellW + gap * (cols - 1);
                int startX = gridBounds.x() + Math.max(0, (usableW - totalRowW) / 2);

                for (int i = 0; i < styles.size(); i++) {
                    int col = i % cols;
                    int row = i / cols;
                    int cx = startX + col * (cellW + gap);
                    int cy = gridBounds.y() + row * (cellH + gap) - scrollY;
                    if (mouseX >= cx && mouseX < cx + cellW && mouseY >= cy && mouseY < cy + cellH) {
                        DeckStyle chosen = styles.get(i);
                        DeckStyleRegistry.setActive(chosen.id(), true);
                        Minecraft.getInstance().getSoundManager().play(
                                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.15F, 0.70F));
                        return true;
                    }
                }
            }
            return true;
        }

        if (button == 0 && buttonVisible && buttonBounds.contains(mouseX, mouseY)) {
            open();
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.05F, 0.65F));
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollYDelta) {
        if (!open) {
            return false;
        }
        if (maxScrollY > 0 && modalBounds.contains(mouseX, mouseY)) {
            scrollY = Mth.clamp(scrollY - (int) Math.round(scrollYDelta * 22.0), 0, maxScrollY);
        }
        return true;
    }

    private int computeCols(int styleCount) {
        if (styleCount <= 1) {
            return 1;
        }
        if (gridBounds.w() >= 300 && styleCount >= 3) {
            return 3;
        }
        return 2;
    }
}
