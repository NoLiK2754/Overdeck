package com.overdeck.games.kozel.client;

import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelRoundRecord;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Immersive tabletop paper notepad for 24-card Kozel:
 * renders a clickable notepad icon in the top-left HUD corner with live penalty score,
 * and expands into a ruled notebook sheet with clear column headers, aligned points/tricks/penalty
 * badges, per-round breakdown tooltips, penalty progress bars, and carried "eggs".
 */
final class KozelNotepadModal {
    static final int ICON_X = 10;
    static final int ICON_Y = 10;
    static final int ICON_W = 58;
    static final int ICON_H = 44;

    private static final int MAX_MODAL_W = 396;
    private static final int MAX_MODAL_H = 278;

    private boolean open = false;

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    private int modalWidth(TableGeometry geo) {
        return Math.max(276, Math.min(MAX_MODAL_W, geo.screenW - 24));
    }

    private int modalHeight(TableGeometry geo) {
        return Math.max(210, Math.min(MAX_MODAL_H, geo.screenH - 24));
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

        int footY = py + ph - 38;
        int marginX = px + 28;
        int dividerX = marginX + (pw - 28) / 2;

        // Horizontal ruled notebook lines
        for (int ly = py + 24; ly < footY - 2; ly += 15) {
            graphics.fill(px + 2, ly, px + pw - 2, ly + 1, 0x2E7095B8);
        }
        // Red left margin line + center team divider
        graphics.fill(marginX, py + 2, marginX + 1, py + ph - 2, 0x55C85A5A);
        graphics.fill(dividerX, py + 24, dividerX + 1, footY - 1, 0x386A5A46);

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

        // Title
        Component title = Component.translatable("gui.overdeck.kozel.notepad.title", snap.scoreLimit().getPoints());
        graphics.drawString(font, title, marginX + 6, py + 6, 0xFF2B2118, false);

        // Team headers & wrapped player names
        int col1X = marginX + 6;
        int col1Right = dividerX - 5;
        int col2X = dividerX + 6;
        int col2Right = px + pw - 6;
        int col1W = col1Right - col1X;
        int col2W = col2Right - col2X;

        int t0Ink = darkenForPaper(KozelTableView.teamBgColor(snap.team0ColorIndex()));
        int t1Ink = darkenForPaper(KozelTableView.teamBgColor(snap.team1ColorIndex()));
        String t1Label = (snap.viewerTeamIndex() == 0 ? "★ " : "") + KozelTableView.resolveTeamDisplayName(snap, 0);
        String t2Label = (snap.viewerTeamIndex() == 1 ? "★ " : "") + KozelTableView.resolveTeamDisplayName(snap, 1);
        graphics.drawString(font, t1Label, col1X, py + 26, t0Ink, false);
        graphics.drawString(font, t2Label, col2X, py + 26, t1Ink, false);

        int namesStartY = py + 37;
        int team0EndY = drawWrappedTeamNames(graphics, font, snap, 0, col1X, namesStartY, col1W, t0Ink);
        int team1EndY = drawWrappedTeamNames(graphics, font, snap, 1, col2X, namesStartY, col2W, t1Ink);
        int subHeaderY = Math.max(team0EndY, team1EndY) + 4;

        // Column sub-header strip ("Rnd | Pts · Tr.   Penalty | Pts · Tr.   Penalty")
        graphics.fill(px + 2, subHeaderY - 1, px + pw - 2, subHeaderY + 11, 0x225A4832);
        graphics.fill(px + 2, subHeaderY + 11, px + pw - 2, subHeaderY + 12, 0x556A5A46);
        Component colRnd = Component.translatable("gui.overdeck.kozel.notepad.col_round");
        Component colPts = Component.translatable("gui.overdeck.kozel.notepad.col_pts_tricks");
        Component colPen = Component.translatable("gui.overdeck.kozel.notepad.col_penalty");
        int penW = font.width(colPen);
        graphics.drawString(font, colRnd, px + 4, subHeaderY + 1, 0xFF6B5E50, false);
        graphics.drawString(font, colPts, col1X, subHeaderY + 1, 0xFF5A4E40, false);
        graphics.drawString(font, colPen, col1Right - penW, subHeaderY + 1, 0xFF7A4038, false);
        graphics.drawString(font, colPts, col2X, subHeaderY + 1, 0xFF5A4E40, false);
        graphics.drawString(font, colPen, col2Right - penW, subHeaderY + 1, 0xFF7A4038, false);

        int historyStartY = subHeaderY + 15;
        int rowStep = 15;
        int availableRows = Math.max(1, (footY - historyStartY - 2) / rowStep);
        boolean showCurrentRow = snap.phase().isActivePlay();
        int maxCompletedRows = Math.max(0, availableRows - (showCurrentRow ? 1 : 0));

        List<KozelRoundRecord> hist = snap.roundHistory();
        int startIdx = Math.max(0, hist.size() - maxCompletedRows);
        int ry = historyStartY;
        @Nullable KozelRoundRecord hoveredRecord = null;
        for (int i = startIdx; i < hist.size(); i++) {
            KozelRoundRecord rec = hist.get(i);
            boolean rowHover = mouseX >= px + 2 && mouseX <= px + pw - 2
                    && mouseY >= ry - 2 && mouseY < ry + rowStep - 2;
            if (rowHover) {
                hoveredRecord = rec;
                graphics.fill(px + 2, ry - 2, px + pw - 2, ry + rowStep - 3, 0x26C49A45);
            }

            graphics.drawString(font, "#" + rec.roundNumber(), px + 5, ry + 1, 0xFF6B5E50, false);

            drawTeamRoundCell(graphics, font, col1X, col1Right, ry,
                    rec.team0Points(), rec.team0Tricks(),
                    rec.draw(), rec.winningTeam() == 0, rec.queenClubsCaptured(), rec.penaltyApplied(),
                    t0Ink);
            drawTeamRoundCell(graphics, font, col2X, col2Right, ry,
                    rec.team1Points(), rec.team1Tricks(),
                    rec.draw(), rec.winningTeam() == 1, rec.queenClubsCaptured(), rec.penaltyApplied(),
                    t1Ink);

            ry += rowStep;
        }

        if (showCurrentRow && ry + 10 <= footY) {
            graphics.fill(px + 2, ry - 2, px + pw - 2, ry + rowStep - 3, 0x18B07A20);
            graphics.drawString(font, "▶" + snap.roundNumber(), px + 4, ry + 1, 0xFFB06D10, false);
            Component cur0 = Component.translatable("gui.overdeck.kozel.notepad.row_pts",
                    snap.team0RoundPoints(), snap.team0RoundTricks());
            Component cur1 = Component.translatable("gui.overdeck.kozel.notepad.row_pts",
                    snap.team1RoundPoints(), snap.team1RoundTricks());
            Component live = Component.translatable("gui.overdeck.kozel.notepad.live_badge");
            int liveW = font.width(live);
            graphics.drawString(font, cur0, col1X, ry + 1, 0xFF3E352B, false);
            graphics.drawString(font, cur1, col2X, ry + 1, 0xFF3E352B, false);
            if (col1Right - col1X - font.width(cur0) > liveW + 6) {
                graphics.drawString(font, live, col1Right - liveW, ry + 1, 0xFF9E7020, false);
            }
            if (col2Right - col2X - font.width(cur1) > liveW + 6) {
                graphics.drawString(font, live, col2Right - liveW, ry + 1, 0xFF9E7020, false);
            }
        }

        // Bottom totals divider (double ink line)
        graphics.fill(px + 4, footY, px + pw - 4, footY + 1, 0xAA3A2818);
        graphics.fill(px + 4, footY + 2, px + pw - 4, footY + 3, 0x663A2818);

        int limit = snap.scoreLimit().getPoints();
        drawPenaltyTotal(graphics, font, col1X, col1W, footY + 6, snap.team0Penalty(), limit, t0Ink);
        drawPenaltyTotal(graphics, font, col2X, col2W, footY + 6, snap.team1Penalty(), limit, t1Ink);

        if (snap.eggsPenalty() > 0) {
            Component eggsLine = Component.translatable("gui.overdeck.kozel.notepad.eggs_bank", snap.eggsPenalty());
            graphics.drawCenteredString(font, eggsLine, px + pw / 2 + 10, footY + 25, 0xFFB06000);
        } else {
            Component hint = Component.translatable("gui.overdeck.kozel.notepad.hover_hint");
            graphics.drawCenteredString(font, hint, px + pw / 2 + 10, footY + 25, 0xFF7A6E60);
        }

        if (hoveredRecord != null) {
            renderRoundTooltip(graphics, font, snap, hoveredRecord, mouseX, mouseY);
        }
    }

    private static void drawTeamRoundCell(GuiGraphics graphics, Font font,
                                          int colLeft, int colRight, int ry,
                                          int pts, int tricks,
                                          boolean draw, boolean won, boolean qClubsCaptured, int penaltyApplied,
                                          int winInkColor) {
        Component badge = draw
                ? Component.translatable("gui.overdeck.kozel.notepad.draw_badge")
                : (won
                        ? Component.literal("✓")
                        : (qClubsCaptured
                                ? Component.translatable("gui.overdeck.kozel.notepad.qclubs_badge", penaltyApplied)
                                : Component.translatable("gui.overdeck.kozel.notepad.pen_badge", penaltyApplied)));
        Component ptsText = Component.translatable("gui.overdeck.kozel.notepad.row_pts", pts, tricks);
        int availForPts = (colRight - colLeft) - (font.width(badge) + 8);
        if (font.width(ptsText) > availForPts) {
            ptsText = Component.literal(pts + " (" + tricks + ")");
        }
        int textColor = draw ? 0xFF8C5500 : (won ? winInkColor : 0xFF5A403A);
        graphics.drawString(font, ptsText, colLeft, ry + 1, textColor, false);

        if (draw) {
            drawRightBadge(graphics, font, badge, colRight, ry, 0x26C08010, 0xFF9C5E00);
        } else if (won) {
            int bw = font.width(badge);
            graphics.drawString(font, badge, colRight - bw - 2, ry + 1, winInkColor, false);
        } else {
            drawRightBadge(graphics, font, badge, colRight, ry, 0x28B82820, 0xFFA81E1A);
        }
    }

    private static void drawRightBadge(GuiGraphics graphics, Font font, Component text,
                                       int rightX, int ry, int bgColor, int fgColor) {
        int tw = font.width(text);
        int bx = rightX - tw - 4;
        graphics.fill(bx, ry - 1, rightX, ry + 10, bgColor);
        graphics.drawString(font, text, bx + 2, ry + 1, fgColor, false);
    }

    private static void drawPenaltyTotal(GuiGraphics graphics, Font font,
                                         int x, int width, int y,
                                         int penalty, int limit, int teamInkColor) {
        Component penText = Component.translatable("gui.overdeck.kozel.hud.penalty", penalty, limit);
        int color = penalty >= limit ? 0xFFB02020 : teamInkColor;
        graphics.drawString(font, penText, x, y, color, false);

        int barY = y + 11;
        int barW = Math.max(40, width - 4);
        graphics.fill(x, barY, x + barW, barY + 4, 0x333A2818);
        float frac = limit > 0 ? Math.min(1.0F, (float) penalty / (float) limit) : 0.0F;
        int fillW = Math.round(barW * frac);
        if (fillW > 0) {
            int barColor = frac >= 0.75F ? 0xFFC83228 : (frac >= 0.45F ? 0xFFD08A18 : 0xFF2E8B52);
            graphics.fill(x, barY, x + fillW, barY + 4, barColor);
        }
        graphics.renderOutline(x, barY, barW, 4, 0x443A2818);
    }

    private static int darkenForPaper(int argb) {
        int r = Math.round(((argb >> 16) & 0xFF) * 0.58F);
        int g = Math.round(((argb >> 8) & 0xFF) * 0.58F);
        int b = Math.round((argb & 0xFF) * 0.58F);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static void renderRoundTooltip(GuiGraphics graphics, Font font,
                                           KozelClientSnapshot snap,
                                           KozelRoundRecord rec, int mouseX, int mouseY) {
        String t0Name = KozelTableView.resolveTeamDisplayName(snap, 0);
        String t1Name = KozelTableView.resolveTeamDisplayName(snap, 1);
        int t0Col = KozelTableView.teamTextColor(snap.team0ColorIndex()) & 0x00FFFFFF;
        int t1Col = KozelTableView.teamTextColor(snap.team1ColorIndex()) & 0x00FFFFFF;

        List<Component> lines = new ArrayList<>(4);
        if (rec.draw()) {
            lines.add(Component.translatable("gui.overdeck.kozel.notepad.tip.round_draw", rec.roundNumber())
                    .withStyle(s -> s.withColor(0xFFD866)));
        } else {
            int winCol = rec.winningTeam() == 0 ? t0Col : t1Col;
            String winName = rec.winningTeam() == 0 ? t0Name : t1Name;
            lines.add(Component.translatable("gui.overdeck.kozel.notepad.tip.round_win_named",
                            rec.roundNumber(), winName)
                    .withStyle(s -> s.withColor(winCol)));
        }
        lines.add(Component.translatable("gui.overdeck.kozel.notepad.tip.team_line_named",
                        t0Name, rec.team0Points(), rec.team0Tricks())
                .withStyle(s -> s.withColor(t0Col)));
        lines.add(Component.translatable("gui.overdeck.kozel.notepad.tip.team_line_named",
                        t1Name, rec.team1Points(), rec.team1Tricks())
                .withStyle(s -> s.withColor(t1Col)));
        if (rec.draw()) {
            lines.add(Component.translatable("gui.overdeck.kozel.notepad.tip.reason_eggs", rec.eggsAfter())
                    .withStyle(s -> s.withColor(0xFFD866)));
        } else {
            String loserName = rec.winningTeam() == 0 ? t1Name : t0Name;
            if (rec.queenClubsCaptured()) {
                lines.add(Component.translatable("gui.overdeck.kozel.notepad.tip.reason_qclubs_named",
                                loserName, rec.penaltyApplied())
                        .withStyle(s -> s.withColor(0xFF8877)));
            } else {
                lines.add(Component.translatable("gui.overdeck.kozel.notepad.tip.reason_pen_named",
                                loserName, rec.penaltyApplied())
                        .withStyle(s -> s.withColor(0xFF9E80)));
            }
        }
        graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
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
