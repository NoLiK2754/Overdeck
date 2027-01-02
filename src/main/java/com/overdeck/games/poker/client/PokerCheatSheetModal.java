package com.overdeck.games.poker.client;

import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.games.poker.engine.PokerHandRank;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Compact 1-click Texas Hold'em Hand Rankings cheat sheet modal.
 * Highlights the viewer's current made hand in gold so beginners can learn on the fly.
 */
final class PokerCheatSheetModal {
    private static final int BG_DIM = 0x99000000;
    private static final int BG_PANEL = 0xF00B2617;
    private static final int BORDER_GOLD = 0xFFCFA24A;
    private static final int ROW_ACTIVE_BG = 0x55E8C050;
    private static final int ROW_ALT_BG = 0x26000000;

    private static final String[] EXAMPLES = {
            "A♠ K♠ Q♠ J♠ 10♠", // ROYAL_FLUSH
            "9♥ 8♥ 7♥ 6♥ 5♥",  // STRAIGHT_FLUSH
            "K♠ K♥ K♦ K♣ 9♠",  // FOUR_OF_A_KIND
            "Q♠ Q♥ Q♦ 7♣ 7♠",  // FULL_HOUSE
            "A♦ J♦ 9♦ 6♦ 3♦",  // FLUSH
            "10♠ 9♦ 8♣ 7♥ 6♠", // STRAIGHT
            "8♠ 8♥ 8♦ K♣ 4♠",  // THREE_OF_A_KIND
            "J♠ J♦ 5♥ 5♣ A♠",  // TWO_PAIR
            "10♥ 10♣ A♠ 9♦ 4♣",// ONE_PAIR
            "A♠ Q♦ 9♣ 6♥ 2♠"   // HIGH_CARD
    };

    private boolean open = false;
    private int closeBtnX, closeBtnY, closeBtnW, closeBtnH;
    private int panelX, panelY, panelW, panelH;

    boolean isOpen() {
        return open;
    }

    void toggle() {
        open = !open;
    }

    void close() {
        open = false;
    }

    void render(GuiGraphics graphics, Font font, TableGeometry geo,
                @Nullable PokerHandRank currentRank, int mouseX, int mouseY) {
        if (!open) {
            return;
        }
        graphics.fill(0, 0, geo.screenW, geo.screenH, BG_DIM);

        panelW = Math.min(geo.screenW - 24, 308);
        panelH = Math.min(geo.screenH - 24, 206);
        panelX = geo.centerX - panelW / 2;
        panelY = geo.centerY - panelH / 2;

        graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, BG_PANEL);
        graphics.renderOutline(panelX, panelY, panelW, panelH, BORDER_GOLD);

        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.poker.cheatsheet.title"),
                geo.centerX, panelY + 8, 0xFFFFE599);

        // Close [X] button top-right
        closeBtnW = 16;
        closeBtnH = 14;
        closeBtnX = panelX + panelW - closeBtnW - 6;
        closeBtnY = panelY + 5;
        boolean closeHover = mouseX >= closeBtnX && mouseX <= closeBtnX + closeBtnW
                && mouseY >= closeBtnY && mouseY <= closeBtnY + closeBtnH;
        graphics.fill(closeBtnX, closeBtnY, closeBtnX + closeBtnW, closeBtnY + closeBtnH,
                closeHover ? 0xCC9A2E2E : 0xAA5A1E1E);
        graphics.renderOutline(closeBtnX, closeBtnY, closeBtnW, closeBtnH, BORDER_GOLD);
        graphics.drawCenteredString(font, Component.literal("x"), closeBtnX + closeBtnW / 2, closeBtnY + 3, 0xFFFFE599);

        PokerHandRank[] all = PokerHandRank.values();
        int rowY = panelY + 26;
        int rowH = 17;
        for (int i = 0; i < all.length; i++) {
            // Render strongest (ROYAL_FLUSH) at top down to HIGH_CARD at bottom
            PokerHandRank rank = all[all.length - 1 - i];
            boolean isCurrent = (rank == currentRank);
            if (isCurrent) {
                graphics.fill(panelX + 6, rowY, panelX + panelW - 6, rowY + rowH - 1, ROW_ACTIVE_BG);
                graphics.renderOutline(panelX + 6, rowY, panelW - 12, rowH - 1, 0xFFF2D27A);
            } else if ((i & 1) == 1) {
                graphics.fill(panelX + 6, rowY, panelX + panelW - 6, rowY + rowH - 1, ROW_ALT_BG);
            }

            String num = (i + 1) + ". ";
            Component nameComp = Component.literal(num)
                    .append(Component.translatable(rank.translationKey()));
            int nameColor = isCurrent ? 0xFFFFE875 : 0xFFE8EFE4;
            graphics.drawString(font, nameComp, panelX + 12, rowY + 4, nameColor, false);

            Component exComp = CardRenderer.colorizeSuitSymbols(EXAMPLES[i]);
            int exW = font.width(exComp);
            graphics.drawString(font, exComp, panelX + panelW - 12 - exW, rowY + 4, 0xFFFFFFFF, false);
            rowY += rowH;
        }
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!open || button != 0) {
            return false;
        }
        boolean insidePanel = mouseX >= panelX && mouseX <= panelX + panelW
                && mouseY >= panelY && mouseY <= panelY + panelH;
        boolean onClose = mouseX >= closeBtnX && mouseX <= closeBtnX + closeBtnW
                && mouseY >= closeBtnY && mouseY <= closeBtnY + closeBtnH;
        if (onClose || !insidePanel) {
            open = false;
            return true;
        }
        return true;
    }

    boolean keyPressed(int keyCode) {
        if (open && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            open = false;
            return true;
        }
        return false;
    }
}
