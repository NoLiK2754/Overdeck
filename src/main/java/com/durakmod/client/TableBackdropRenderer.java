package com.durakmod.client;

import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.GameMode;
import com.durakmod.game.GamePhase;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Renders the festive snowfall backdrop, circular wooden/emerald tabletop, and top HUD/turn bar.
 */
final class TableBackdropRenderer {

    private TableBackdropRenderer() {
    }

    static void drawFestiveSnowflakes(GuiGraphics graphics, TableLayout layout, long nowNs) {
        double timeSec = nowNs / 1_000_000_000.0;
        int flakeCount = 34;
        for (int i = 0; i < flakeCount; i++) {
            float seedX = ((i * 197 + 43) % 1000) / 1000.0F;
            float seedY = ((i * 353 + 17) % 1000) / 1000.0F;
            float speed = 14.0F + (i % 5) * 6.0F;
            float y = (float) ((seedY * layout.screenH + timeSec * speed) % (layout.screenH + 12)) - 6.0F;
            float x = (float) (seedX * layout.screenW + Math.sin(timeSec * 0.9 + i * 1.7) * 14.0);
            int px = Math.round(x);
            int py = Math.round(y);
            int alpha = 100 + (i % 4) * 35;
            int col = (alpha << 24) | 0xFFFFFF;
            if (i % 3 == 0) {
                graphics.fill(px - 1, py, px + 2, py + 1, col);
                graphics.fill(px, py - 1, px + 1, py + 2, col);
            } else {
                graphics.fill(px, py, px + 2, py + 2, col);
            }
        }
    }

    static void drawRoundTableFrame(GuiGraphics graphics, TableLayout layout, boolean festive, long nowNs) {
        int cx = layout.centerX;
        int cy = layout.centerY;
        int rx = layout.radiusX;
        int ry = layout.radiusY;

        // Outer drop shadow
        fillEllipse(graphics, cx + 4, cy + 5, rx + 2, ry + 2, 0x77000000);

        // Dark carved oak outer border
        fillEllipse(graphics, cx, cy, rx, ry, TableLayout.WOOD_DARK);
        // Warm oak main rim
        fillEllipse(graphics, cx, cy, rx - 2, ry - 2, TableLayout.WOOD_MID);
        // Subtle top-rim oak bevel highlight
        drawEllipseOutline(graphics, cx, cy - 1, rx - 3, ry - 3, TableLayout.WOOD_HIGHLIGHT);

        // Brass studs every 45° around the circular wooden rim
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI * 0.25;
            int sx = cx + (int) Math.round(Math.cos(ang) * (rx - 6));
            int sy = cy + (int) Math.round(Math.sin(ang) * (ry - 6));
            graphics.fill(sx - 2, sy - 1, sx + 2, sy + 2, TableLayout.GOLD_TRIM);
            graphics.fill(sx - 1, sy - 1, sx + 1, sy, 0xFFF3D578);
        }

        // Gilded inlaid brass ring
        fillEllipse(graphics, cx, cy, rx - 10, ry - 10, TableLayout.GOLD_TRIM);
        // Deep felt inner shadow edge
        fillEllipse(graphics, cx, cy, rx - 12, ry - 12, TableLayout.FELT_DARK);
        // Main lush emerald felt
        fillEllipse(graphics, cx, cy, rx - 15, ry - 15, TableLayout.FELT_MID);
        // Subtle inner illuminated casino mat circle
        fillEllipse(graphics, cx, cy, Math.round(rx * 0.62F), Math.round(ry * 0.58F), TableLayout.FELT_INNER);
        drawEllipseOutline(graphics, cx, cy, Math.round(rx * 0.62F), Math.round(ry * 0.58F), 0x44CFA24A);

        if (festive) {
            int[] garlandPalette = {0xFFFF4D4D, 0xFFFFE066, 0xFF4BE880, 0xFF66D9FF};
            double timeSec = nowNs / 1_000_000_000.0;
            int bulbCount = 24;
            for (int i = 0; i < bulbCount; i++) {
                double ang = (2.0 * Math.PI * i) / bulbCount;
                int bx = cx + (int) Math.round(Math.cos(ang) * (rx - 6));
                int by = cy + (int) Math.round(Math.sin(ang) * (ry - 6));
                float twinkle = 0.55F + 0.45F * (float) Math.sin(timeSec * 3.8 + i * 0.95);
                int base = garlandPalette[i % garlandPalette.length];
                int haloAlpha = Math.round(65 + 75 * twinkle);
                graphics.fill(bx - 3, by - 3, bx + 4, by + 4, (haloAlpha << 24) | (base & 0x00FFFFFF));
                graphics.fill(bx - 1, by - 1, bx + 2, by + 2, 0xFF000000 | (base & 0x00FFFFFF));
                graphics.fill(bx, by, bx + 1, by + 1, 0xFFFFFFFF);
            }

            // Festive pine sprig + holly berries + golden star at the top center of the rim
            int hx = cx;
            int hy = cy - ry + 6;
            graphics.fill(hx - 16, hy - 2, hx - 3, hy + 2, 0xFF1F6E38);
            graphics.fill(hx - 12, hy - 4, hx - 4, hy + 4, 0xFF288846);
            graphics.fill(hx + 3, hy - 2, hx + 16, hy + 2, 0xFF1F6E38);
            graphics.fill(hx + 4, hy - 4, hx + 12, hy + 4, 0xFF288846);
            graphics.fill(hx - 4, hy + 1, hx - 1, hy + 4, 0xFFE62E35);
            graphics.fill(hx + 1, hy + 1, hx + 4, hy + 4, 0xFFE62E35);
            graphics.fill(hx - 1, hy - 4, hx + 2, hy - 1, 0xFFFF4D4D);
            graphics.fill(hx - 1, hy - 2, hx + 2, hy + 2, 0xFFFFE566);
            graphics.fill(hx, hy - 4, hx + 1, hy + 4, 0xFFFFF4B8);
            graphics.fill(hx - 3, hy - 1, hx + 4, hy + 1, 0xFFFFE566);
        }
    }

    static void drawTopHeaderAndTurnBar(GuiGraphics graphics, Font font, TableLayout layout, ClientGameSnapshot snap, long nowNs) {
        int topY = 4;

        Component modeComp = Component.translatable(
                snap.mode() == GameMode.PEREVODNOY ? "gui.durakmod.mode.perevodnoy" : "gui.durakmod.mode.podkidnoy");
        String infoText = modeComp.getString();
        if (snap.roundsPlayed() > 0) {
            infoText += " | " + Component.translatable("gui.durakmod.round_num", snap.roundsPlayed()).getString();
        }
        if (snap.phase().isInMatch() && snap.phase() != GamePhase.PAUSED) {
            infoText += " | " + Component.translatable("gui.durakmod.bout_limit", snap.maxBoutCards()).getString();
        }
        int badgeW = font.width(infoText) + 12;
        int badgeX = (layout.screenW - badgeW) / 2;
        graphics.fill(badgeX, topY, badgeX + badgeW, topY + 14, 0xCC102918);
        CardRenderer.drawBorder(graphics, badgeX, topY, badgeW, 14, 1, 0x88CFA24A);
        graphics.drawString(font, infoText, badgeX + 6, topY + 3, 0xFFE5D8A8, false);

        if (snap.spectator()) {
            Component specText = Component.translatable("gui.durakmod.spectator");
            int sw = font.width(specText) + 10;
            int sx = 8;
            graphics.fill(sx, topY, sx + sw, topY + 14, 0xCC4A3518);
            CardRenderer.drawBorder(graphics, sx, topY, sw, 14, 1, TableLayout.GOLD_TRIM);
            graphics.drawString(font, specText, sx + 5, topY + 3, 0xFFFFD875, false);
        }

        int barY;
        if (snap.phase() == GamePhase.LOBBY) {
            barY = Math.max(22, Math.min(layout.centerY - layout.radiusY + 20, layout.panelTop - 16));
        } else {
            barY = layout.centerY - Math.round(layout.radiusY * 0.54F);
        }

        if (snap.phase() == GamePhase.TAKING_THROW_IN) {
            String defName = findPlayerName(snap, snap.defenderUuid());
            String takeText = Component.translatable("gui.durakmod.banner.taking_alert", defName).getString();
            float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 160_000_000.0);
            int statusW = font.width(takeText) + 20;
            int sx = layout.centerX - statusW / 2;
            int bg = TableLayout.pulseColor(0xFF5A1111, 0xFF8C1E1E, pulse);
            int brd = TableLayout.pulseColor(0xFFFF5544, 0xFFFFC266, pulse);
            graphics.fill(sx, barY, sx + statusW, barY + 15, (0xE8 << 24) | (bg & 0x00FFFFFF));
            CardRenderer.drawBorder(graphics, sx, barY, statusW, 15, 2, brd);
            graphics.drawCenteredString(font, takeText, layout.centerX, barY + 4, 0xFFFFF0D4);
        } else if (snap.phase().isInMatch() && snap.phase() != GamePhase.DRAWING && snap.phase() != GamePhase.PAUSED) {
            String atkName = findPlayerName(snap, snap.mainAttackerUuid());
            String defName = findPlayerName(snap, snap.defenderUuid());
            String atkTag = "⚔ " + atkName;
            String arrow = " → ";
            String defTag = Component.translatable("gui.durakmod.badge.defender_prefix").getString() + " " + defName;

            int wAtk = font.width(atkTag) + 10;
            int wArr = font.width(arrow);
            int shieldPad = 10; // 7px shield + 3px gap
            int wDef = font.width(defTag) + 10 + shieldPad;
            int totalW = wAtk + wArr + wDef + 8;
            int bx = layout.centerX - totalW / 2;

            graphics.fill(bx, barY, bx + totalW, barY + 15, 0xCC0A1F12);
            CardRenderer.drawBorder(graphics, bx, barY, totalW, 15, 1, 0x88CFA24A);

            graphics.fill(bx + 2, barY + 2, bx + 2 + wAtk, barY + 13, TableLayout.COL_ATTACK_BG);
            graphics.drawString(font, atkTag, bx + 7, barY + 4, 0xFFFFC978, false);

            graphics.drawString(font, arrow, bx + 4 + wAtk, barY + 4, 0xFFE8D8A0, false);

            int defX = bx + 4 + wAtk + wArr;
            graphics.fill(defX, barY + 2, defX + wDef, barY + 13, TableLayout.COL_DEFEND_BG);
            CardRenderer.drawShieldIcon(graphics, defX + 5, barY + 4);
            graphics.drawString(font, defTag, defX + 5 + shieldPad, barY + 4, 0xFF8CE0FF, false);
        } else {
            Component statusComp = buildStatusComponent(snap);
            int statusW = font.width(statusComp) + 16;
            int sx = layout.centerX - statusW / 2;
            int bg = snap.phase() == GamePhase.DRAWING ? TableLayout.COL_DRAW_BG : 0xCC0C2415;
            int brd = snap.phase() == GamePhase.DRAWING ? TableLayout.COL_DRAW_BRIGHT : 0x88CFA24A;
            graphics.fill(sx, barY, sx + statusW, barY + 14, bg);
            CardRenderer.drawBorder(graphics, sx, barY, statusW, 14, 1, brd);
            graphics.drawCenteredString(font, statusComp, layout.centerX, barY + 3, 0xFFFFF4D2);
        }
    }

    static String findPlayerName(ClientGameSnapshot snap, @Nullable UUID id) {
        if (id == null) return "?";
        for (ClientGameSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(id)) {
                return p.name();
            }
        }
        return "?";
    }

    static Component buildStatusComponent(ClientGameSnapshot snap) {
        if (snap.statusKey() == null || snap.statusKey().isEmpty()) {
            return Component.empty();
        }
        return Component.translatable(snap.statusKey(), snap.statusArg1(), snap.statusArg2());
    }

    private static void fillEllipse(GuiGraphics graphics, int cx, int cy, int rx, int ry, int color) {
        if (rx <= 0 || ry <= 0) {
            return;
        }
        double invRySq = 1.0 / ((double) ry * ry);
        for (int dy = -ry; dy <= ry; dy++) {
            double term = 1.0 - (dy * dy) * invRySq;
            if (term < 0.0) continue;
            int dx = (int) Math.round(rx * Math.sqrt(term));
            graphics.fill(cx - dx, cy + dy, cx + dx, cy + dy + 1, color);
        }
    }

    private static void drawEllipseOutline(GuiGraphics graphics, int cx, int cy, int rx, int ry, int color) {
        if (rx <= 1 || ry <= 1) {
            return;
        }
        int steps = Math.max(72, (rx + ry) * 2);
        for (int i = 0; i < steps; i++) {
            double a = (2.0 * Math.PI * i) / steps;
            int px = cx + (int) Math.round(Math.cos(a) * rx);
            int py = cy + (int) Math.round(Math.sin(a) * ry);
            graphics.fill(px, py, px + 1, py + 1, color);
        }
    }
}
