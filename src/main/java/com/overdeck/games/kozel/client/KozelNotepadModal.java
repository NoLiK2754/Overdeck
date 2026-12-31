package com.overdeck.games.kozel.client;

import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelPhase;
import com.overdeck.games.kozel.engine.KozelRoundRecord;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Immersive tabletop paper notepad for 24-card Kozel:
 * renders a clickable notepad icon in the top-left HUD corner with live penalty score,
 * and expands into a ruled notebook sheet showing teams, round-by-round history, points, tricks, and "eggs".
 */
final class KozelNotepadModal {
    static final int ICON_X = 10;
    static final int ICON_Y = 10;
    static final int ICON_W = 58;
    static final int ICON_H = 44;

    private static final int MODAL_W = 274;
    private static final int MODAL_H = 224;

    private boolean open = false;

    boolean isOpen() {
        return open;
    }

    void toggle() {
        open = !open;
    }

    void close() {
        open = false;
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

        // Soft drop shadow
        graphics.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x77000000);
        // Leather notebook cover edge
        graphics.fill(x, y + 3, x + w, y + h, hovered ? 0xFF8C5D30 : 0xFF5C3A1E);
        // Cream paper page
        graphics.fill(x + 3, y + 5, x + w - 3, y + h - 3, 0xFFF4EAD2);
        // Ruled notebook lines
        graphics.fill(x + 5, y + 15, x + w - 5, y + 16, 0x447095B8);
        graphics.fill(x + 5, y + 25, x + w - 5, y + 26, 0x447095B8);
        graphics.fill(x + 5, y + 35, x + w - 5, y + 36, 0x447095B8);
        // Red margin line
        graphics.fill(x + 10, y + 6, x + 11, y + h - 4, 0x55C85A5A);

        // Spiral rings along the top
        for (int i = 0; i < 5; i++) {
            int rx = x + 7 + i * 10;
            graphics.fill(rx, y, rx + 3, y + 7, 0xFF2B2B30);
            graphics.fill(rx + 1, y + 1, rx + 2, y + 5, 0xFFB0B6BE);
        }

        // Hover / open golden outline
        if (hovered || open) {
            graphics.renderOutline(x - 1, y + 2, w + 2, h - 1, 0xFFF2D27A);
        }

        // Live penalty score right on the paper ("0 : 4")
        String scoreText = snap.team0Penalty() + " : " + snap.team1Penalty();
        graphics.drawCenteredString(font, Component.literal(scoreText), x + w / 2 + 2, y + 13, 0xFF2B2118);

        // Mini sub-line: either eggs bank or round number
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

        // Subtle backdrop dim
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x66000000);

        int x = geo.centerX - MODAL_W / 2;
        int y = geo.centerY - MODAL_H / 2;

        // Shadow & leather cover
        graphics.fill(x + 4, y + 6, x + MODAL_W + 4, y + MODAL_H + 6, 0x99000000);
        graphics.fill(x, y + 6, x + MODAL_W, y + MODAL_H, 0xFF5A381D);
        graphics.renderOutline(x, y + 6, MODAL_W, MODAL_H - 6, 0xFF8C5D30);

        // Cream paper page
        int px = x + 6;
        int py = y + 10;
        int pw = MODAL_W - 12;
        int ph = MODAL_H - 16;
        graphics.fill(px, py, px + pw, py + ph, 0xFFF5ECD6);

        // Horizontal ruled notebook lines
        for (int ly = py + 24; ly < py + ph - 6; ly += 14) {
            graphics.fill(px + 2, ly, px + pw - 2, ly + 1, 0x337095B8);
        }
        // Red left margin line + center team divider
        graphics.fill(px + 26, py + 2, px + 27, py + ph - 2, 0x55C85A5A);
        graphics.fill(px + pw / 2, py + 26, px + pw / 2 + 1, py + ph - 32, 0x336A5A46);

        // Spiral rings across top
        for (int i = 0; i < 12; i++) {
            int rx = x + 16 + i * 22;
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
        graphics.drawString(font, title, px + 32, py + 6, 0xFF2B2118, false);

        // Team headers & player names
        String team0Names = buildTeamNames(snap, 0);
        String team1Names = buildTeamNames(snap, 1);
        int col1X = px + 32;
        int col2X = px + pw / 2 + 6;
        int colW = pw / 2 - 36;

        String t1Label = (snap.viewerTeamIndex() == 0 ? "★ " : "")
                + Component.translatable("gui.overdeck.kozel.hud.team", 1).getString();
        String t2Label = (snap.viewerTeamIndex() == 1 ? "★ " : "")
                + Component.translatable("gui.overdeck.kozel.hud.team", 2).getString();
        graphics.drawString(font, clip(font, t1Label, colW), col1X, py + 28, 0xFF1A6B38, false);
        graphics.drawString(font, clip(font, t2Label, colW + 20), col2X, py + 28, 0xFF1A4B84, false);

        graphics.drawString(font, clip(font, team0Names, colW), col1X, py + 40, 0xFF4A4238, false);
        graphics.drawString(font, clip(font, team1Names, colW + 20), col2X, py + 40, 0xFF4A4238, false);

        // Round history rows (last 6 completed rounds)
        List<KozelRoundRecord> hist = snap.roundHistory();
        int maxRows = 6;
        int startIdx = Math.max(0, hist.size() - maxRows);
        int ry = py + 56;
        for (int i = startIdx; i < hist.size(); i++) {
            KozelRoundRecord rec = hist.get(i);
            graphics.drawString(font, "#" + rec.roundNumber(), px + 5, ry, 0xFF6B5E50, false);

            String t0Str = rec.team0Points() + " (" + rec.team0Tricks() + ")";
            String t1Str = rec.team1Points() + " (" + rec.team1Tricks() + ")";
            if (!rec.draw()) {
                if (rec.winningTeam() == 1) {
                    t0Str += "  +" + rec.penaltyApplied();
                } else {
                    t1Str += "  +" + rec.penaltyApplied();
                }
            }
            int c0 = rec.draw() ? 0xFF9C5E00 : (rec.winningTeam() == 0 ? 0xFF1A6B38 : 0xFF9E2B25);
            int c1 = rec.draw() ? 0xFF9C5E00 : (rec.winningTeam() == 1 ? 0xFF1A4B84 : 0xFF9E2B25);
            graphics.drawString(font, t0Str, col1X, ry, c0, false);
            graphics.drawString(font, t1Str, col2X, ry, c1, false);
            ry += 14;
        }

        // Current in-progress round row
        if (snap.phase().isActivePlay()) {
            graphics.drawString(font, "#" + snap.roundNumber() + "·", px + 5, ry, 0xFFB06D10, false);
            Component cur0 = Component.translatable("gui.overdeck.kozel.notepad.cur_round",
                    snap.team0RoundPoints(), snap.team0RoundTricks());
            Component cur1 = Component.translatable("gui.overdeck.kozel.notepad.cur_round",
                    snap.team1RoundPoints(), snap.team1RoundTricks());
            graphics.drawString(font, cur0, col1X, ry, 0xFF3E352B, false);
            graphics.drawString(font, cur1, col2X, ry, 0xFF3E352B, false);
        }

        // Bottom totals divider (double ink line)
        int footY = py + ph - 30;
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
            graphics.drawCenteredString(font, eggsLine, px + pw / 2 + 10, footY + 18, 0xFFB06000);
        } else {
            Component hint = Component.translatable("gui.overdeck.kozel.notepad.pts_legend");
            graphics.drawCenteredString(font, hint, px + pw / 2 + 10, footY + 18, 0xFF7A6E60);
        }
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
        int x = geo.centerX - MODAL_W / 2;
        int y = geo.centerY - MODAL_H / 2;
        int px = x + 6;
        int py = y + 10;
        int pw = MODAL_W - 12;
        int closeX = px + pw - 16;
        int closeY = py + 4;
        if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
            open = false;
            return true;
        }
        // Clicking outside modal or on the top-left icon closes it
        if (mouseX < x || mouseX > x + MODAL_W || mouseY < y || mouseY > y + MODAL_H) {
            open = false;
            return true;
        }
        return true; // Consume clicks inside open notepad
    }

    boolean keyPressed(int keyCode) {
        if (open && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            open = false;
            return true;
        }
        return false;
    }

    private static String buildTeamNames(KozelClientSnapshot snap, int teamIdx) {
        StringBuilder sb = new StringBuilder();
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            if (pv.teamIndex() == teamIdx) {
                if (!sb.isEmpty()) sb.append(" + ");
                sb.append(BotNameLocalizer.localize(pv.uuid(), pv.name()));
            }
        }
        return sb.toString();
    }

    private static String clip(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        String ellipsis = "…";
        int ellW = font.width(ellipsis);
        String trimmed = text;
        while (!trimmed.isEmpty() && font.width(trimmed) + ellW > maxWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + ellipsis;
    }
}
