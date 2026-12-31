package com.overdeck.games.kozel.client;

import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelRoundRecord;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Immersive tabletop paper notepad for 24-card Kozel:
 * renders a clickable notepad icon in the top-left HUD corner with live penalty score,
 * and expands into a large ruled notebook sheet with wrapped player names, round-by-round history,
 * points, tricks, and carried "eggs".
 */
final class KozelNotepadModal {
    static final int ICON_X = 10;
    static final int ICON_Y = 10;
    static final int ICON_W = 58;
    static final int ICON_H = 44;

    private static final int MAX_MODAL_W = 372;
    private static final int MAX_MODAL_H = 264;

    private boolean open = false;

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    private int modalWidth(TableGeometry geo) {
        return Math.max(260, Math.min(MAX_MODAL_W, geo.screenW - 24));
    }

    private int modalHeight(TableGeometry geo) {
        return Math.max(200, Math.min(MAX_MODAL_H, geo.screenH - 24));
    }

    boolean isHoveringIcon(double mouseX, double mouseY) {
        return mouseX >= ICON_X && mouseX <= ICON_X + ICON_W
                && mouseY >= ICON_Y && mouseY <= ICON_Y + ICON_H;
    }

    void renderIconButton(GuiGraphics graphics, Font font, KozelClientSnapshot snap, int mouseX, int mouseY) {
        boolean hovered = !open && isHoveringIcon(mouseX, mouseY);
        int x = ICON_X;
        int y = ICON_Y;
        int w = ICON_W;
        int h = ICON_H;

        graphics.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x77000000);
        graphics.fill(x, y + 3, x + w, y + h, hovered ? 0xFF8C5D30 : 0xFF5C3A1E);
        graphics.fill(x + 3, y + 5, x + w - 3, y + h - 3, 0xFFF4EAD2);
        graphics.fill(x + 5, y + 15, x + w - 5, y + 16, 0x447095B8);
        graphics.fill(x + 5, y + 25, x + w - 5, y + 26, 0x447095B8);
        graphics.fill(x + 5, y + 35, x + w - 5, y + 36, 0x447095B8);
        graphics.fill(x + 10, y + 6, x + 11, y + h - 4, 0x55C85A5A);

        for (int i = 0; i < 5; i++) {
            int rx = x + 7 + i * 10;
            graphics.fill(rx, y, rx + 3, y + 7, 0xFF2B2B30);
            graphics.fill(rx + 1, y + 1, rx + 2, y + 5, 0xFFB0B6BE);
        }

        if (hovered || open) {
            graphics.renderOutline(x - 1, y + 2, w + 2, h - 1, 0xFFF2D27A);
        }

        String scoreText = snap.team0Penalty() + " : " + snap.team1Penalty();
        graphics.drawCenteredString(font, Component.literal(scoreText), x + w / 2 + 2, y + 13, 0xFF2B2118);

        if (snap.eggsPenalty() > 0) {
            String eggs = "+" + snap.eggsPenalty();
            graphics.drawCenteredString(font, Component.literal(eggs), x + w / 2 + 2, y + 27, 0xFFB86B00);
        } else {
            String rnd = "#" + Math.max(1, snap.roundNumber());
            graphics.drawCenteredString(font, Component.literal(rnd), x + w / 2 + 2, y + 27, 0xFF5A5248);
        }
    }

    void renderIconTooltip(GuiGraphics graphics, Font font, KozelClientSnapshot snap, int mouseX, int mouseY) {
        if (!open && isHoveringIcon(mouseX, mouseY)) {
            int limit = snap.scoreLimit().getPoints();
            List<Component> lines = List.of(
                    Component.translatable("gui.overdeck.kozel.notepad.tooltip_title"),
                    Component.translatable("gui.overdeck.kozel.notepad.tooltip_score",
                            snap.team0Penalty(), snap.team1Penalty(), limit)
            );
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    void renderModal(GuiGraphics graphics, Font font, TableGeometry geo, KozelClientSnapshot snap, int mouseX, int mouseY) {
        if (!open) return;

        int modalW = modalWidth(geo);
        int modalH = modalHeight(geo);

        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x66000000);

        int x = geo.centerX - modalW / 2;
        int y = geo.centerY - modalH / 2;

        // Shadow & leather cover
        graphics.fill(x + 4, y + 6, x + modalW + 4, y + modalH + 6, 0x99000000);
        graphics.fill(x, y + 6, x + modalW, y + modalH, 0xFF5A381D);
        graphics.renderOutline(x, y + 6, modalW, modalH - 6, 0xFF8C5D30);

        // Cream paper page
        int px = x + 6;
        int py = y + 10;
        int pw = modalW - 12;
        int ph = modalH - 16;
        graphics.fill(px, py, px + pw, py + ph, 0xFFF5ECD6);

        // Horizontal ruled notebook lines
        for (int ly = py + 24; ly < py + ph - 6; ly += 14) {
            graphics.fill(px + 2, ly, px + pw - 2, ly + 1, 0x337095B8);
        }
        // Red left margin line + center team divider
        int marginX = px + 28;
        int dividerX = marginX + (pw - 28) / 2;
        graphics.fill(marginX, py + 2, marginX + 1, py + ph - 2, 0x55C85A5A);
        graphics.fill(dividerX, py + 24, dividerX + 1, py + ph - 34, 0x336A5A46);

        // Spiral rings across top
        int ringCount = Math.max(8, (modalW - 24) / 24);
        int ringSpacing = (modalW - 32) / Math.max(1, ringCount - 1);
        for (int i = 0; i < ringCount; i++) {
            int rx = x + 14 + i * ringSpacing;
            graphics.fill(rx, y, rx + 5, y + 14, 0xFF28282E);
            graphics.fill(rx + 1, y + 2, rx + 3, y + 11, 0xFFB8BFC7);
        }

        // Close button [×]
        int closeX = px + pw - 16;
        int closeY = py + 4;
        boolean hoverClose = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
        graphics.fill(closeX, closeY, closeX + 12, closeY + 12, hoverClose ? 0xFFAA3B32 : 0x335A381D);
        graphics.drawCenteredString(font, Component.literal("×"), closeX + 6, closeY + 2,
                hoverClose ? 0xFFFFFFFF : 0xFF3A2818);

        // Header
        Component title = Component.translatable("gui.overdeck.kozel.notepad.title", snap.scoreLimit().getPoints());
        graphics.drawString(font, title, marginX + 6, py + 6, 0xFF2B2118, false);

        // Team headers & wrapped player name lines
        int col1X = marginX + 6;
        int col2X = dividerX + 6;
        int col1W = dividerX - col1X - 4;
        int col2W = (px + pw - 6) - col2X;

        String t1Label = (snap.viewerTeamIndex() == 0 ? "★ " : "")
                + Component.translatable("gui.overdeck.kozel.hud.team", 1).getString();
        String t2Label = (snap.viewerTeamIndex() == 1 ? "★ " : "")
                + Component.translatable("gui.overdeck.kozel.hud.team", 2).getString();
        graphics.drawString(font, t1Label, col1X, py + 27, 0xFF1A6B38, false);
        graphics.drawString(font, t2Label, col2X, py + 27, 0xFF1A4B84, false);

        int namesStartY = py + 39;
        int team0EndY = drawWrappedTeamNames(graphics, font, snap, 0, col1X, namesStartY, col1W, 0xFF3E352B);
        int team1EndY = drawWrappedTeamNames(graphics, font, snap, 1, col2X, namesStartY, col2W, 0xFF3E352B);
        int historyStartY = Math.max(team0EndY, team1EndY) + 6;

        // Subtle separator under team names
        graphics.fill(px + 4, historyStartY - 3, px + pw - 4, historyStartY - 2, 0x446A5A46);

        // Round history rows fitted cleanly above the footer
        int footY = py + ph - 32;
        int rowStep = 14;
        int availableRows = Math.max(1, (footY - historyStartY - 4) / rowStep);
        boolean showCurrentRow = snap.phase().isActivePlay();
        int maxCompletedRows = Math.max(0, availableRows - (showCurrentRow ? 1 : 0));

        List<KozelRoundRecord> hist = snap.roundHistory();
        int startIdx = Math.max(0, hist.size() - maxCompletedRows);
        int ry = historyStartY;
        for (int i = startIdx; i < hist.size(); i++) {
            KozelRoundRecord rec = hist.get(i);
            graphics.drawString(font, "#" + rec.roundNumber(), px + 5, ry, 0xFF6B5E50, false);

            String t0Str = rec.team0Points() + " (" + rec.team0Tricks() + ")";
            String t1Str = rec.team1Points() + " (" + rec.team1Tricks() + ")";
            if (!rec.draw()) {
                String penSuffix = (rec.queenClubsCaptured() ? "  6♣→Д♣ +" : "  +") + rec.penaltyApplied();
                if (rec.winningTeam() == 1) {
                    t0Str += penSuffix;
                } else {
                    t1Str += penSuffix;
                }
            }
            int c0 = rec.draw() ? 0xFF9C5E00 : (rec.winningTeam() == 0 ? 0xFF1A6B38 : 0xFF9E2B25);
            int c1 = rec.draw() ? 0xFF9C5E00 : (rec.winningTeam() == 1 ? 0xFF1A4B84 : 0xFF9E2B25);
            graphics.drawString(font, t0Str, col1X, ry, c0, false);
            graphics.drawString(font, t1Str, col2X, ry, c1, false);
            ry += rowStep;
        }

        if (showCurrentRow && ry + 10 <= footY) {
            graphics.drawString(font, "#" + snap.roundNumber() + "·", px + 5, ry, 0xFFB06D10, false);
            Component cur0 = Component.translatable("gui.overdeck.kozel.notepad.cur_round",
                    snap.team0RoundPoints(), snap.team0RoundTricks());
            Component cur1 = Component.translatable("gui.overdeck.kozel.notepad.cur_round",
                    snap.team1RoundPoints(), snap.team1RoundTricks());
            graphics.drawString(font, cur0, col1X, ry, 0xFF3E352B, false);
            graphics.drawString(font, cur1, col2X, ry, 0xFF3E352B, false);
        }

        // Bottom totals divider (double ink line)
        graphics.fill(px + 4, footY, px + pw - 4, footY + 1, 0xAA3A2818);
        graphics.fill(px + 4, footY + 2, px + pw - 4, footY + 3, 0x663A2818);

        int limit = snap.scoreLimit().getPoints();
        Component pen0 = Component.translatable("gui.overdeck.kozel.hud.penalty", snap.team0Penalty(), limit);
        Component pen1 = Component.translatable("gui.overdeck.kozel.hud.penalty", snap.team1Penalty(), limit);
        graphics.drawString(font, pen0, col1X, footY + 6,
                snap.team0Penalty() >= limit ? 0xFFB02020 : 0xFF1A6B38, false);
        graphics.drawString(font, pen1, col2X, footY + 6,
                snap.team1Penalty() >= limit ? 0xFFB02020 : 0xFF1A4B84, false);

        if (snap.eggsPenalty() > 0) {
            Component eggsLine = Component.translatable("gui.overdeck.kozel.notepad.eggs_bank", snap.eggsPenalty());
            graphics.drawCenteredString(font, eggsLine, px + pw / 2 + 12, footY + 19, 0xFFB06000);
        } else {
            Component hint = Component.translatable("gui.overdeck.kozel.notepad.pts_legend");
            graphics.drawCenteredString(font, hint, px + pw / 2 + 12, footY + 19, 0xFF7A6E60);
        }
    }

    private static int drawWrappedTeamNames(GuiGraphics graphics, Font font, KozelClientSnapshot snap,
                                            int teamIdx, int x, int startY, int maxWidth, int color) {
        List<String> members = new ArrayList<>(2);
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            if (pv.teamIndex() == teamIdx) {
                members.add("• " + BotNameLocalizer.localize(pv.uuid(), pv.name()));
            }
        }
        int y = startY;
        int lineHeight = 10;
        for (String member : members) {
            List<FormattedCharSequence> wrapped = font.split(Component.literal(member), Math.max(40, maxWidth));
            for (FormattedCharSequence line : wrapped) {
                graphics.drawString(font, line, x, y, color, false);
                y += lineHeight;
            }
        }
        return y;
    }

    boolean mouseClicked(TableGeometry geo, double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (!open) {
            if (isHoveringIcon(mouseX, mouseY)) {
                open = true;
                return true;
            }
            return false;
        }
        int modalW = modalWidth(geo);
        int modalH = modalHeight(geo);
        int x = geo.centerX - modalW / 2;
        int y = geo.centerY - modalH / 2;
        int px = x + 6;
        int py = y + 10;
        int pw = modalW - 12;
        int closeX = px + pw - 16;
        int closeY = py + 4;
        if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
            open = false;
            return true;
        }
        if (mouseX < x || mouseX > x + modalW || mouseY < y || mouseY > y + modalH) {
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
