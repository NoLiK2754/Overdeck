package com.overdeck.core.client.ui;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shared 2D hover-zoom preview overlay for tabletop cards and pairs (Variant 4A).
 * Renders crisp enlarged card sprites using the active {@code DeckStyle} alongside
 * structured tooltip lines, positioned cleanly beside the cursor without clipping off-screen.
 */
public final class TableCardPreviewOverlay {
    private static final int PAD_X = 7;
    private static final int PAD_Y = 6;
    private static final int LINE_H = 10;
    private static final int CARD_GAP = 6;
    private static final int CURSOR_OFFSET = 18;
    private static final int MARGIN = 6;
    private static final int BG_COLOR = 0xE80C2216;
    private static final int SHADOW_COLOR = 0x66000000;
    private static final int SUB_LABEL_COLOR = 0xFFD2DDD4;

    private TableCardPreviewOverlay() {
    }

    public static void renderSingleCard(GuiGraphics graphics,
                                        Font font,
                                        Card card,
                                        List<Component> headerLines,
                                        List<Component> footerLines,
                                        int mouseX,
                                        int mouseY,
                                        int screenW,
                                        int screenH) {
        renderInternal(graphics, font, card, null, null, null, headerLines, footerLines,
                mouseX, mouseY, screenW, screenH, CURSOR_OFFSET);
    }

    public static void renderCardPair(GuiGraphics graphics,
                                      Font font,
                                      Card primaryCard,
                                      @Nullable Component primaryLabel,
                                      @Nullable Card secondaryCard,
                                      @Nullable Component secondaryLabel,
                                      List<Component> headerLines,
                                      List<Component> footerLines,
                                      int mouseX,
                                      int mouseY,
                                      int screenW,
                                      int screenH,
                                      int cursorOffset) {
        renderInternal(graphics, font, primaryCard, primaryLabel, secondaryCard, secondaryLabel,
                headerLines, footerLines, mouseX, mouseY, screenW, screenH, Math.max(CURSOR_OFFSET, cursorOffset));
    }

    private static void renderInternal(GuiGraphics graphics,
                                       Font font,
                                       Card primaryCard,
                                       @Nullable Component primaryLabel,
                                       @Nullable Card secondaryCard,
                                       @Nullable Component secondaryLabel,
                                       List<Component> headerLines,
                                       List<Component> footerLines,
                                       int mouseX,
                                       int mouseY,
                                       int screenW,
                                       int screenH,
                                       int cursorOffset) {
        boolean compact = screenH < 300;
        int cardW = compact ? 42 : 50;
        int cardH = compact ? 60 : 72;
        boolean hasSecond = secondaryCard != null;
        boolean hasSubLabels = primaryLabel != null || (hasSecond && secondaryLabel != null);

        int cardsRowW = hasSecond ? (cardW * 2 + CARD_GAP) : cardW;
        int textMaxW = 0;
        for (Component line : headerLines) {
            textMaxW = Math.max(textMaxW, font.width(line));
        }
        for (Component line : footerLines) {
            textMaxW = Math.max(textMaxW, font.width(line));
        }
        if (primaryLabel != null) {
            textMaxW = Math.max(textMaxW, hasSecond ? font.width(primaryLabel) * 2 + CARD_GAP : font.width(primaryLabel));
        }
        if (hasSecond && secondaryLabel != null) {
            textMaxW = Math.max(textMaxW, font.width(secondaryLabel) * 2 + CARD_GAP);
        }

        int contentW = Math.max(cardsRowW, textMaxW);
        int panelW = contentW + PAD_X * 2;

        int headerH = headerLines.isEmpty() ? 0 : (headerLines.size() * LINE_H + 4);
        int subLabelH = hasSubLabels ? (LINE_H + 2) : 0;
        int footerH = footerLines.isEmpty() ? 0 : (footerLines.size() * LINE_H + 4);
        int panelH = PAD_Y * 2 + headerH + cardH + subLabelH + footerH;

        int x = mouseX + cursorOffset;
        if (x + panelW > screenW - MARGIN) {
            x = mouseX - panelW - cursorOffset;
        }
        x = Math.max(MARGIN, Math.min(screenW - panelW - MARGIN, x));

        int y = mouseY - panelH / 2;
        y = Math.max(MARGIN, Math.min(screenH - panelH - MARGIN, y));

        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 480.0F);

        graphics.fill(x + 2, y + 3, x + panelW + 2, y + panelH + 3, SHADOW_COLOR);
        graphics.fill(x, y, x + panelW, y + panelH, BG_COLOR);
        graphics.renderOutline(x, y, panelW, panelH, TableGeometry.GOLD_TRIM);

        int curY = y + PAD_Y;
        int centerX = x + panelW / 2;
        for (Component line : headerLines) {
            graphics.drawCenteredString(font, line, centerX, curY, 0xFFEFE6D0);
            curY += LINE_H;
        }
        if (!headerLines.isEmpty()) {
            curY += 4;
        }

        int cardsLeft = centerX - cardsRowW / 2;
        CardRenderer.drawCard(graphics, primaryCard, cardsLeft, curY, cardW, cardH);
        if (hasSecond) {
            CardRenderer.drawCard(graphics, secondaryCard, cardsLeft + cardW + CARD_GAP, curY, cardW, cardH);
        }
        curY += cardH;

        if (hasSubLabels) {
            curY += 2;
            if (primaryLabel != null) {
                graphics.drawCenteredString(font, primaryLabel, cardsLeft + cardW / 2, curY, SUB_LABEL_COLOR);
            }
            if (hasSecond && secondaryLabel != null) {
                graphics.drawCenteredString(font, secondaryLabel, cardsLeft + cardW + CARD_GAP + cardW / 2, curY, SUB_LABEL_COLOR);
            }
            curY += LINE_H;
        }

        if (!footerLines.isEmpty()) {
            curY += 4;
            for (Component line : footerLines) {
                graphics.drawCenteredString(font, line, centerX, curY, 0xFFE0E8E2);
                curY += LINE_H;
            }
        }

        graphics.flush();
        graphics.pose().popPose();
    }
}
