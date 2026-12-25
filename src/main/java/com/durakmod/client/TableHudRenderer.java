package com.durakmod.client;

import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.EpoletRank;
import com.durakmod.game.GamePhase;
import com.durakmod.game.Rank;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Renders the lobby panel, circular opponent badges, viewer session plaque,
 * active-role banner, pause/finished overlays, and epaulet/score tooltips.
 */
final class TableHudRenderer {

    private TableHudRenderer() {
    }

    static void drawLobbyPanel(GuiGraphics graphics, Font font, TableLayout layout, ClientGameSnapshot snap) {
        int panelW = Math.min(254, layout.radiusX * 2 - 36);
        int panelH = TableLayout.LOBBY_PANEL_H;
        int px = layout.centerX - panelW / 2;
        int py = layout.panelTop;

        graphics.fill(px, py, px + panelW, py + panelH, 0xCC10301C);
        CardRenderer.drawBorder(graphics, px, py, panelW, panelH, 1, TableLayout.GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.durakmod.lobby.title"),
                layout.centerX, py + 7, 0xFFFFE599);

        Component seatedHeader = Component.translatable("gui.durakmod.lobby.seated_bots",
                snap.players().size(), 6, snap.botCount());
        graphics.drawCenteredString(font, seatedHeader, layout.centerX, py + 19, 0xFFBFDDC6);

        int listY = py + 32;
        for (int i = 0; i < snap.players().size(); i++) {
            ClientGameSnapshot.PlayerPublicInfo p = snap.players().get(i);
            StringBuilder line = new StringBuilder();
            line.append(i + 1).append(". ").append(p.name());
            if (p.bot()) {
                line.append(" [").append(Component.translatable("gui.durakmod.role.bot").getString()).append("]");
            }
            int color = p.uuid().equals(snap.viewerUuid()) ? 0xFF98FB98 : (p.bot() ? 0xFF9ED8FF : 0xFFFFFFFF);
            graphics.drawCenteredString(font, line.toString(), layout.centerX, listY + i * 10, color);
        }

        if (snap.players().isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("gui.durakmod.lobby.empty_hint"),
                    layout.centerX, listY + 14, 0xFFAAAAAA);
        }
    }

    static void drawCircularOpponents(GuiGraphics graphics,
                                      Font font,
                                      TableLayout layout,
                                      ClientGameSnapshot snap,
                                      long nowNs,
                                      Map<UUID, float[]> outSeatPos,
                                      List<TableLayout.PlayerTooltipZone> outTooltipZones) {
        Map<UUID, float[]> coords = layout.computeAllSeatCoords(snap);
        outSeatPos.clear();
        outSeatPos.putAll(coords);

        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 220_000_000.0);

        for (ClientGameSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(snap.viewerUuid())) {
                continue;
            }
            float[] pos = coords.get(p.uuid());
            if (pos != null) {
                boolean isDrawer = snap.phase() == GamePhase.DRAWING && Objects.equals(snap.currentDrawerUuid(), p.uuid());
                boolean isTaking = snap.phase() == GamePhase.TAKING_THROW_IN && p.defender();
                drawOpponentBadge(graphics, font, p, isDrawer, isTaking, Math.round(pos[0]), Math.round(pos[1]), pulse, outTooltipZones);
            }
        }
    }

    private static void drawOpponentBadge(GuiGraphics graphics,
                                          Font font,
                                          ClientGameSnapshot.PlayerPublicInfo p,
                                          boolean isDrawer,
                                          boolean isTaking,
                                          int cx,
                                          int cy,
                                          float pulse,
                                          List<TableLayout.PlayerTooltipZone> outTooltipZones) {
        int boxW = p.epoletLevel() > 0 ? 104 : 92;
        int boxH = 34;
        int bx = cx - boxW / 2;
        int by = cy - boxH / 2;

        boolean highlightedRole = p.mainAttacker() || p.defender() || isDrawer || isTaking;
        int borderColor = 0xFF4A6B52;
        int fillBg = 0xD80D2315;
        String rolePill = "";
        int rolePillBg = 0;
        int rolePillFg = 0xFFFFFFFF;
        boolean showDefenderShield = false;

        if (p.leftTable()) {
            borderColor = 0xFF666666;
        } else if (isDrawer) {
            borderColor = TableLayout.pulseColor(TableLayout.COL_DRAW_BRIGHT, 0xFFB8FFD0, pulse);
            fillBg = 0xE610361F;
            rolePill = Component.translatable("gui.durakmod.badge.drawing").getString();
            rolePillBg = TableLayout.COL_DRAW_BG;
            rolePillFg = 0xFF8CFFAE;
        } else if (isTaking) {
            borderColor = TableLayout.pulseColor(0xFFFF4433, 0xFFFFB266, pulse);
            fillBg = 0xE64A120E;
            rolePill = Component.translatable("gui.durakmod.badge.taking").getString();
            rolePillBg = 0xDD7A1B14;
            rolePillFg = 0xFFFFE0A0;
        } else if (p.defender()) {
            borderColor = TableLayout.pulseColor(TableLayout.COL_DEFEND_BRIGHT, 0xFFAEEBFF, pulse);
            fillBg = 0xE60B2A42;
            rolePill = Component.translatable("gui.durakmod.badge.defender").getString();
            rolePillBg = TableLayout.COL_DEFEND_BG;
            rolePillFg = 0xFF9EE8FF;
            showDefenderShield = true;
        } else if (p.mainAttacker()) {
            borderColor = TableLayout.pulseColor(TableLayout.COL_ATTACK_BRIGHT, 0xFFFFE082, pulse);
            fillBg = 0xE63D1C07;
            rolePill = Component.translatable("gui.durakmod.badge.attacker").getString();
            rolePillBg = TableLayout.COL_ATTACK_BG;
            rolePillFg = 0xFFFFD480;
        } else if (p.finished()) {
            borderColor = 0xFF55DD77;
        }

        if (highlightedRole) {
            int auraAlpha = (int) (75 + 95 * pulse);
            int auraColor = (auraAlpha << 24) | (borderColor & 0x00FFFFFF);
            CardRenderer.drawBorder(graphics, bx - 1, by - 1, boxW + 2, boxH + 2, 2, auraColor);
        }

        graphics.fill(bx, by, bx + boxW, by + boxH, fillBg);
        CardRenderer.drawBorder(graphics, bx, by, boxW, boxH, highlightedRole ? 2 : 1, borderColor);

        int textOffsetX = 0;
        if (p.epoletLevel() > 0) {
            CardRenderer.drawEpoletIcon(graphics, p.epoletLevel(), bx + 3, by + 10, 14);
            textOffsetX = 7;
        }
        int textCx = cx + textOffsetX;
        int availW = boxW - (p.epoletLevel() > 0 ? 22 : 8);

        int visibleMini = Math.min(p.cardCount(), 7);
        int miniW = 9;
        int miniH = 13;
        if (visibleMini > 0) {
            int step = 6;
            int totalW = miniW + (visibleMini - 1) * step;
            int startX = cx - totalW / 2;
            int miniY = by - 9;
            for (int c = 0; c < visibleMini; c++) {
                CardRenderer.drawCardBack(graphics, startX + c * step, miniY, miniW, miniH);
            }
        }

        String name = p.name();
        if (font.width(name) > availW) {
            name = font.plainSubstrByWidth(name, Math.max(20, availW - 6)) + "...";
        }
        int nameColor = p.leftTable() ? 0xFF999999 : (p.bot() ? 0xFFD4EEFF : 0xFFFFFFFF);
        graphics.drawCenteredString(font, name, textCx, by + 5, nameColor);

        if (!rolePill.isEmpty()) {
            String full = rolePill + " (" + p.cardCount() + ")";
            int shieldPad = showDefenderShield ? 9 : 0;
            int pw = Math.min(availW + 4, font.width(full) + 8 + shieldPad);
            int pillLeft = textCx - pw / 2;
            graphics.fill(pillLeft, by + 17, pillLeft + pw, by + 29, rolePillBg);
            if (showDefenderShield) {
                int contentW = shieldPad + font.width(full);
                int startX = textCx - contentW / 2;
                CardRenderer.drawShieldIcon(graphics, startX, by + 19);
                graphics.drawString(font, full, startX + shieldPad, by + 19, rolePillFg, false);
            } else {
                graphics.drawCenteredString(font, full, textCx, by + 19, rolePillFg);
            }
        } else {
            String roleText = getPassiveRoleLabel(p);
            String sub = roleText.isEmpty()
                    ? Component.translatable("gui.durakmod.cards_count", p.cardCount()).getString()
                    : roleText + " (" + p.cardCount() + ")";
            int subColor = p.passed() ? 0xFFE6DE88 : 0xFFB8D6BF;
            graphics.drawCenteredString(font, sub, textCx, by + 19, subColor);
        }

        outTooltipZones.add(new TableLayout.PlayerTooltipZone(bx, by, boxW, boxH, p));
    }

    static void drawViewerSessionPlaque(GuiGraphics graphics,
                                        Font font,
                                        TableLayout layout,
                                        ClientGameSnapshot snap,
                                        List<TableLayout.PlayerTooltipZone> outTooltipZones) {
        if (snap.spectator()) {
            return;
        }
        ClientGameSnapshot.PlayerPublicInfo me = null;
        for (ClientGameSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(snap.viewerUuid())) {
                me = p;
                break;
            }
        }
        if (me == null) {
            return;
        }

        int px = 10;
        int py = Math.max(8, layout.screenH - 58);
        int pw = 96;
        int ph = 28;
        graphics.fill(px, py, px + pw, py + ph, 0xCC0D2315);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 1, 0x88CFA24A);

        int tx = px + 5;
        if (me.epoletLevel() > 0) {
            CardRenderer.drawEpoletIcon(graphics, me.epoletLevel(), px + 3, py + 7, 14);
            tx = px + 20;
        }
        String scoreLine = Component.translatable("gui.durakmod.score_short", me.wins(), me.losses()).getString();
        graphics.drawString(font, scoreLine, tx, py + 4, 0xFFFFE599, false);

        String bluffLine = Component.translatable(
                snap.viewerCanBluff() ? "gui.durakmod.bluff_ready" : "gui.durakmod.bluff_used").getString();
        graphics.drawString(font, bluffLine, tx, py + 15, snap.viewerCanBluff() ? 0xFF9EFFB8 : 0xFFAAAAAA, false);

        outTooltipZones.add(new TableLayout.PlayerTooltipZone(px, py, pw, ph, me));
    }

    static void drawMyRoleBanner(GuiGraphics graphics, Font font, TableLayout layout, ClientGameSnapshot snap, long nowNs) {
        String text = null;
        int bg = 0;
        int border = 0;
        int fg = 0xFFFFFFFF;

        boolean isMeDrawer = snap.phase() == GamePhase.DRAWING && Objects.equals(snap.currentDrawerUuid(), snap.viewerUuid());
        boolean isMeDefender = snap.phase() != GamePhase.DRAWING && Objects.equals(snap.defenderUuid(), snap.viewerUuid());
        boolean isMeMainAttacker = snap.phase() != GamePhase.DRAWING && Objects.equals(snap.mainAttackerUuid(), snap.viewerUuid());
        boolean showShield = false;

        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 220_000_000.0);

        if (isMeDrawer) {
            text = Component.translatable("gui.durakmod.my_role.drawing").getString();
            bg = TableLayout.COL_DRAW_BG;
            border = TableLayout.pulseColor(TableLayout.COL_DRAW_BRIGHT, 0xFFB8FFD0, pulse);
            fg = 0xFF9EFFB8;
        } else if (snap.phase() == GamePhase.TAKING_THROW_IN) {
            if (isMeDefender) {
                text = Component.translatable("gui.durakmod.my_role.taking_defender").getString();
                bg = 0xDD6E1510;
                border = TableLayout.pulseColor(0xFFFF4433, 0xFFFFB266, pulse);
                fg = 0xFFFFDFB0;
            } else {
                String defName = TableBackdropRenderer.findPlayerName(snap, snap.defenderUuid());
                text = Component.translatable("gui.durakmod.my_role.taking_attacker", defName).getString();
                bg = 0xDD5A280A;
                border = TableLayout.pulseColor(0xFFFF8833, 0xFFFFDC78, pulse);
                fg = 0xFFFFE5A8;
            }
        } else if (isMeDefender) {
            text = Component.translatable("gui.durakmod.my_role.defender").getString();
            bg = TableLayout.COL_DEFEND_BG;
            border = TableLayout.pulseColor(TableLayout.COL_DEFEND_BRIGHT, 0xFFAEEBFF, pulse);
            fg = 0xFFA0EAFF;
            showShield = true;
        } else if (isMeMainAttacker) {
            text = Component.translatable("gui.durakmod.my_role.attacker").getString();
            bg = TableLayout.COL_ATTACK_BG;
            border = TableLayout.pulseColor(TableLayout.COL_ATTACK_BRIGHT, 0xFFFFE082, pulse);
            fg = 0xFFFFDA8A;
        }

        if (text != null) {
            int cardH = layout.compactLayout ? 58 : 64;
            int pillY = layout.centerY + layout.radiusY - cardH - 25;
            int shieldPad = showShield ? 10 : 0;
            int pw = font.width(text) + 16 + shieldPad;
            int px = layout.centerX - pw / 2;
            graphics.fill(px, pillY, px + pw, pillY + 14, bg);
            CardRenderer.drawBorder(graphics, px, pillY, pw, 14, 1, border);
            if (showShield) {
                int contentW = shieldPad + font.width(text);
                int startX = layout.centerX - contentW / 2;
                CardRenderer.drawShieldIcon(graphics, startX, pillY + 3);
                graphics.drawString(font, text, startX + shieldPad, pillY + 3, fg, false);
            } else {
                graphics.drawCenteredString(font, text, layout.centerX, pillY + 3, fg);
            }
        }
    }

    static void drawPausedOverlay(GuiGraphics graphics, Font font, TableLayout layout, ClientGameSnapshot snap) {
        // Full-screen scrim so pause/waiting modal sits cleanly above every card, counter, and badge
        graphics.fill(0, 0, layout.screenW, layout.screenH, 0x77000000);

        int pw = 250;
        int ph = 98;
        int px = layout.centerX - pw / 2;
        int py = layout.centerY - ph / 2;

        graphics.fill(px, py, px + pw, py + ph, 0xF50B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, TableLayout.GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.durakmod.pause.title"),
                layout.centerX, py + 10, 0xFFFFE599);
        graphics.drawCenteredString(font,
                Component.translatable("gui.durakmod.pause.leaver", snap.pausedLeaverName()),
                layout.centerX, py + 26, 0xFFFFFFFF);
        graphics.drawCenteredString(font,
                Component.translatable("gui.durakmod.pause.votes", snap.replaceVotesHave(), snap.replaceVotesNeeded()),
                layout.centerX, py + 40, 0xFF9EFFB8);
    }

    static String formatTime(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0L) {
            return String.format("%d:%02d:%02d", hours, mins, secs);
        }
        return String.format("%02d:%02d", mins, secs);
    }

    private static void drawProgressTrack(GuiGraphics graphics,
                                          Font font,
                                          int barX,
                                          int barY,
                                          int barW,
                                          int barH,
                                          long timeMs,
                                          long durationMs,
                                          boolean loading,
                                          boolean live,
                                          boolean canSeek,
                                          @Nullable Float dragRatio,
                                          int mouseX,
                                          int mouseY,
                                          int timeOffsetY) {
        if (loading) {
            String placeholder = "--:--";
            graphics.drawString(font, placeholder, barX - font.width(placeholder) - 4, barY + timeOffsetY, 0xFF8FA896, false);
            graphics.drawString(font, placeholder, barX + barW + 4, barY + timeOffsetY, 0xFF8FA896, false);

            graphics.fill(barX, barY, barX + barW, barY + barH, 0xEE07180E);
            CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, 0x66CFA24A);

            int pulseW = Math.max(12, barW / 4);
            float t = ((System.nanoTime() / 1_000_000L) % 1400L) / 1400.0F;
            int start = barX + Math.round((barW - pulseW) * (0.5F - 0.5F * (float) Math.cos(t * Math.PI * 2.0)));
            graphics.fill(start, barY, Math.min(barX + barW, start + pulseW), barY + barH, 0xBBFFC857);
            return;
        }

        float ratio;
        long shownTimeMs;
        if (live) {
            ratio = 1.0F;
            shownTimeMs = timeMs;
        } else if (durationMs > 0L) {
            if (dragRatio != null) {
                ratio = Math.max(0.0F, Math.min(1.0F, dragRatio));
                shownTimeMs = Math.round(ratio * durationMs);
            } else {
                shownTimeMs = Math.max(0L, Math.min(timeMs, durationMs));
                ratio = (float) shownTimeMs / (float) durationMs;
            }
        } else {
            ratio = 0.0F;
            shownTimeMs = timeMs;
        }

        String leftTime = formatTime(shownTimeMs);
        graphics.drawString(font, leftTime, barX - font.width(leftTime) - 4, barY + timeOffsetY, 0xFFD9E6C8, false);

        if (live) {
            Component liveTxt = Component.translatable("gui.durakmod.music.live");
            graphics.drawString(font, liveTxt, barX + barW + 4, barY + timeOffsetY, 0xFFFF6666, false);
        } else {
            String rightTime = durationMs > 0L ? formatTime(durationMs) : "--:--";
            graphics.drawString(font, rightTime, barX + barW + 4, barY + timeOffsetY, 0xFFBFDDC6, false);
        }

        boolean hovered = canSeek && mouseX >= barX - 2 && mouseX < barX + barW + 2
                && mouseY >= barY - 3 && mouseY < barY + barH + 3;

        graphics.fill(barX, barY, barX + barW, barY + barH, 0xEE07180E);
        CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, hovered ? 0xFFFFE599 : 0x88CFA24A);

        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            int fillCol = live ? 0xFFE63946 : (DurakTableMusic.isSyncedPaused() ? 0xFFCFA24A : 0xFF4BE880);
            graphics.fill(barX, barY, barX + fillW, barY + barH, fillCol);
        }

        if (canSeek) {
            int knobX = Math.max(barX + 1, Math.min(barX + barW - 2, barX + fillW));
            int knobCol = (hovered || dragRatio != null) ? 0xFFFFFFFF : 0xFFFFE599;
            graphics.fill(knobX - 2, barY - 2, knobX + 2, barY + barH + 2, knobCol);
        }
    }

    static void drawBottomMusicBar(GuiGraphics graphics,
                                   Font font,
                                   TableLayout layout,
                                   @Nullable Float dragRatio,
                                   boolean canControl,
                                   int mouseX,
                                   int mouseY) {
        int px = layout.bottomMusicX;
        int py = layout.bottomMusicY;
        int pw = layout.bottomMusicW;
        int ph = layout.bottomMusicH;

        graphics.fill(px + 1, py + 2, px + pw + 1, py + ph + 2, 0x55000000);
        graphics.fill(px, py, px + pw, py + ph, 0xDC0C2617);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 1, 0xAACFA24A);

        boolean loading = DurakTableMusic.isLoadingCurrentTrack();
        boolean canSeek = canControl && DurakTableMusic.isTrackReady() && DurakTableMusic.canSeekCurrentTrack();
        boolean paused = DurakTableMusic.isSyncedPaused();
        drawMiniTransportBtn(graphics, font, layout.bottomBackBtn, "«", canSeek, mouseX, mouseY, 0xFFE8E4CC);
        drawMiniTransportBtn(graphics, font, layout.bottomPlayBtn, paused ? "▶" : "⏸", canControl && !loading, mouseX, mouseY,
                paused ? 0xFFFFE082 : 0xFF8CFFAE);
        drawMiniTransportBtn(graphics, font, layout.bottomFwdBtn, "»", canSeek, mouseX, mouseY, 0xFFE8E4CC);

        drawProgressTrack(
                graphics, font,
                layout.bottomBarX, layout.bottomBarY, layout.bottomBarW, layout.bottomBarH,
                DurakTableMusic.getDisplayTimeMs(),
                DurakTableMusic.getDisplayDurationMs(),
                loading,
                DurakTableMusic.isLiveCurrentTrack(),
                canSeek,
                dragRatio,
                mouseX, mouseY,
                -1);
    }

    private static void drawMiniTransportBtn(GuiGraphics graphics,
                                             Font font,
                                             TableLayout.RectHitBox box,
                                             String label,
                                             boolean enabled,
                                             int mouseX,
                                             int mouseY,
                                             int textColor) {
        boolean hovered = enabled && box.contains(mouseX, mouseY);
        int bg = !enabled ? 0x881A241E : (hovered ? 0xCC2C5E3E : 0xCC163A24);
        int brd = hovered ? 0xFFFFE599 : 0x88CFA24A;
        graphics.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), bg);
        CardRenderer.drawBorder(graphics, box.x(), box.y(), box.w(), box.h(), 1, brd);
        graphics.drawCenteredString(font, label, box.x() + box.w() / 2, box.y() + 3, enabled ? textColor : 0xFF777777);
    }

    static void drawMusicModal(GuiGraphics graphics,
                               Font font,
                               TableLayout layout,
                               boolean invalidUrlWarning,
                               @Nullable Float dragRatio,
                               int mouseX,
                               int mouseY) {
        graphics.fill(0, 0, layout.screenW, layout.screenH, 0x77000000);

        int px = layout.musicModalX;
        int py = layout.musicModalY;
        int pw = TableLayout.MUSIC_MODAL_W;
        int ph = TableLayout.MUSIC_MODAL_H;

        graphics.fill(px + 2, py + 3, px + pw + 2, py + ph + 3, 0x88000000);
        graphics.fill(px, py, px + pw, py + ph, 0xF60B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, TableLayout.GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.durakmod.music.title"),
                layout.centerX, py + 9, 0xFFFFE599);

        String statusLine;
        int statusColor;
        String syncedUrl = DurakTableMusic.getSyncedUrl();
        if (invalidUrlWarning) {
            statusLine = Component.translatable("gui.durakmod.music.invalid_url").getString();
            statusColor = 0xFFFF7A7A;
        } else if (syncedUrl.isEmpty()) {
            if (DurakTableMusic.isSyncedPaused()) {
                statusLine = Component.translatable("gui.durakmod.music.default_paused").getString();
                statusColor = 0xFFFFE082;
            } else {
                statusLine = Component.translatable("gui.durakmod.music.now_default").getString();
                statusColor = 0xFF8CFFAE;
            }
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            statusLine = Component.translatable("gui.durakmod.music.need_watermedia").getString();
            statusColor = 0xFFFFC266;
        } else {
            YoutubeMusicPlayer.Status ytStatus = DurakTableMusic.getYoutubeStatus();
            if (ytStatus == YoutubeMusicPlayer.Status.LOADING) {
                statusLine = Component.translatable("gui.durakmod.music.now_loading").getString();
                statusColor = 0xFFFFE082;
            } else if (DurakTableMusic.isSyncedPaused()) {
                String title = DurakTableMusic.getYoutubeTitle();
                if (title.isEmpty()) title = syncedUrl;
                statusLine = Component.translatable("gui.durakmod.music.now_paused", title).getString();
                statusColor = 0xFFFFE082;
            } else if (ytStatus == YoutubeMusicPlayer.Status.PLAYING) {
                String title = DurakTableMusic.getYoutubeTitle();
                if (title.isEmpty()) title = syncedUrl;
                statusLine = Component.translatable("gui.durakmod.music.now_playing", title).getString();
                statusColor = 0xFF8CFFAE;
            } else if (ytStatus == YoutubeMusicPlayer.Status.ERROR) {
                statusLine = Component.translatable("gui.durakmod.music.now_error").getString();
                statusColor = 0xFFFF8888;
            } else {
                statusLine = syncedUrl;
                statusColor = 0xFFBFDDC6;
            }
        }
        String clipped = font.width(statusLine) > pw - 20
                ? font.plainSubstrByWidth(statusLine, pw - 28) + "..."
                : statusLine;
        graphics.drawCenteredString(font, clipped, layout.centerX, py + 23, statusColor);

        String setBy = DurakTableMusic.getSyncedSetBy();
        if (!invalidUrlWarning && syncedUrl.isEmpty() && !YoutubeMusicPlayer.isBackendAvailable()) {
            Component hintLine = Component.translatable("gui.durakmod.music.need_watermedia");
            graphics.drawCenteredString(font, hintLine, layout.centerX, py + 34, 0xFFFFC266);
        } else if (!invalidUrlWarning && !syncedUrl.isEmpty() && !setBy.isEmpty()) {
            Component byLine = Component.translatable("gui.durakmod.music.set_by", setBy);
            graphics.drawCenteredString(font, byLine, layout.centerX, py + 34, 0xFF9EBBA6);
        }

        if (DurakTableMusic.hasMusicBarTrack()) {
            drawProgressTrack(
                    graphics, font,
                    layout.modalBarX, layout.modalBarY, layout.modalBarW, layout.modalBarH,
                    DurakTableMusic.getDisplayTimeMs(),
                    DurakTableMusic.getDisplayDurationMs(),
                    DurakTableMusic.isLoadingCurrentTrack(),
                    DurakTableMusic.isLiveCurrentTrack(),
                    DurakTableMusic.canSeekCurrentTrack(),
                    dragRatio,
                    mouseX, mouseY,
                    0);
        }
    }

    static void drawFinishedOverlay(GuiGraphics graphics, Font font, TableLayout layout, ClientGameSnapshot snap) {
        int pw = 286;
        int ph = snap.lastMatchEpoletsAwarded() ? 66 : 56;
        int px = layout.centerX - pw / 2;
        int py = Math.max(layout.centerY + 40 - (ph - 24), layout.screenH - ph - 6);

        graphics.fill(px, py, px + pw, py + ph, 0xEC0B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, TableLayout.GOLD_TRIM);

        Component resultLine;
        if (snap.draw()) {
            resultLine = Component.translatable("gui.durakmod.finished.draw");
        } else {
            resultLine = Component.translatable("gui.durakmod.finished.loser",
                    TableBackdropRenderer.findPlayerName(snap, snap.loserUuid()));
        }
        graphics.drawCenteredString(font, resultLine, layout.centerX, py + 6, snap.draw() ? 0xFF99EEFF : 0xFFFF8080);

        if (snap.lastMatchEpoletsAwarded()) {
            EpoletRank awarded = EpoletRank.fromLevel(snap.lastMatchEpoletsLevel());
            Component epLine = Component.translatable("gui.durakmod.finished.epolets",
                    Component.translatable(awarded.getTranslationKey()));
            graphics.drawCenteredString(font, epLine, layout.centerX, py + 18, 0xFFFFE599);
        }
    }

    static void renderTooltips(GuiGraphics graphics,
                               Font font,
                               @Nullable ClientGameSnapshot snap,
                               List<TableLayout.PlayerTooltipZone> tooltipZones,
                               boolean emotePickerOpen,
                               int mouseX,
                               int mouseY) {
        if (snap == null || emotePickerOpen) {
            return;
        }
        for (TableLayout.PlayerTooltipZone zone : tooltipZones) {
            if (zone.contains(mouseX, mouseY)) {
                ClientGameSnapshot.PlayerPublicInfo p = zone.info();
                EpoletRank rank = EpoletRank.fromLevel(p.epoletLevel());
                Rank nextRank = rank.getNextTargetRank();
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(p.name()));
                lines.add(Component.translatable("gui.durakmod.tooltip.score", p.wins(), p.losses()));
                lines.add(Component.translatable("gui.durakmod.tooltip.rank",
                        Component.translatable(rank.getTranslationKey())));
                if (nextRank != null) {
                    lines.add(Component.translatable("gui.durakmod.tooltip.next_epolet", nextRank.getShortLabel()));
                } else {
                    lines.add(Component.translatable("gui.durakmod.tooltip.max_rank"));
                }
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
                return;
            }
        }
    }

    private static String getPassiveRoleLabel(ClientGameSnapshot.PlayerPublicInfo p) {
        if (p.leftTable()) return Component.translatable("gui.durakmod.role.left").getString();
        if (p.finished()) return Component.translatable("gui.durakmod.role.finished").getString();
        if (p.passed()) return Component.translatable("gui.durakmod.role.passed").getString();
        if (p.bot()) return Component.translatable("gui.durakmod.role.bot").getString();
        return "";
    }
}
