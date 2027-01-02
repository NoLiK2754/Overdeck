package com.overdeck.games.durak.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.core.client.ui.TableCardPreviewOverlay;
import com.overdeck.core.util.ApproximateCardCount;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakEpoletRank;
import com.overdeck.games.durak.engine.DurakGameEngine;
import com.overdeck.games.durak.engine.DurakGameMode;
import com.overdeck.games.durak.engine.DurakGamePhase;
import net.minecraft.ChatFormatting;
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
 * Renders Durak-specific HUD: top header & turn bar, lobby panel, circular opponent badges,
 * viewer session plaque, role banner, paused/finished overlays, and epaulet tooltips.
 */
final class DurakHudRenderer {
    private DurakHudRenderer() {
    }

    static void drawTopHeaderAndTurnBar(GuiGraphics graphics, Font font, DurakTableLayout layout,
                                        DurakClientSnapshot snap, long nowNs) {
        int barY = 6;
        if (snap.finalBluffCheckActive() || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
            drawFinalBluffCheckBanner(graphics, font, layout, snap, barY, nowNs);
        } else if (snap.phase() == DurakGamePhase.TAKING_THROW_IN) {
            drawTakingBanner(graphics, font, layout, snap, barY, nowNs);
        } else if (snap.phase().isInMatch() && snap.phase() != DurakGamePhase.DRAWING && snap.phase() != DurakGamePhase.PAUSED) {
            drawAttackDefendTurnBar(graphics, font, layout, snap, barY);
        } else {
            drawGenericStatusBar(graphics, font, layout, snap, barY);
        }
    }

    private static String modePrefix(DurakClientSnapshot snap) {
        return Component.translatable(
                snap.mode() == DurakGameMode.PEREVODNOY ? "gui.overdeck.mode.perevodnoy" : "gui.overdeck.mode.podkidnoy")
                .getString();
    }

    private static void drawFinalBluffCheckBanner(GuiGraphics graphics, Font font, DurakTableLayout layout,
                                                  DurakClientSnapshot snap, int barY, long nowNs) {
        TableGeometry geo = layout.geo;
        int remTicks = Math.max(0, snap.finalBluffCheckRemainingTicks());
        int secs = Math.max(0, (remTicks + 19) / 20);
        boolean paused = snap.finalBluffCheckPaused();
        String checkText = Component.translatable(
                paused ? "gui.overdeck.banner.final_bluff_check_paused" : "gui.overdeck.banner.final_bluff_check",
                secs).getString();
        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 180_000_000.0);
        int statusW = Math.max(150, font.width(checkText) + 22);
        int statusH = 19;
        int sx = geo.centerX - statusW / 2;
        int bg = paused ? TableGeometry.pulseColor(0xFF4A330B, 0xFF6E4B10, pulse) : 0xFF102B1A;
        int brd = paused
                ? TableGeometry.pulseColor(0xFFFFB830, 0xFFFFEA8A, pulse)
                : TableGeometry.pulseColor(0xFF4FD682, 0xFFE8C868, pulse);
        graphics.fill(sx, barY, sx + statusW, barY + statusH, (0xE8 << 24) | (bg & 0x00FFFFFF));
        CardRenderer.drawBorder(graphics, sx, barY, statusW, statusH, paused ? 2 : 1, brd);
        graphics.drawCenteredString(font, checkText, geo.centerX, barY + 4, paused ? 0xFFFFF2B8 : 0xFFE8FFF0);

        float frac = Math.max(0.0F, Math.min(1.0F, remTicks / (float) DurakGameEngine.FINAL_BLUFF_CHECK_BASE_TICKS));
        int pBarX = sx + 4;
        int pBarY = barY + statusH - 4;
        int pBarW = statusW - 8;
        graphics.fill(pBarX, pBarY, pBarX + pBarW, pBarY + 2, 0xFF0A1A10);
        int fillW = Math.round(pBarW * frac);
        if (fillW > 0) {
            graphics.fill(pBarX, pBarY, pBarX + fillW, pBarY + 2, paused ? 0xFFFFCC44 : 0xFF66E699);
        }
        layout.topPillBounds = new TableGeometry.RectHitBox(sx, barY, statusW, statusH);
    }

    private static void drawTakingBanner(GuiGraphics graphics, Font font, DurakTableLayout layout,
                                         DurakClientSnapshot snap, int barY, long nowNs) {
        TableGeometry geo = layout.geo;
        String defName = findPlayerName(snap, snap.defenderUuid());
        String takeText = modePrefix(snap) + " • " + Component.translatable("gui.overdeck.banner.taking_alert", defName).getString();
        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 160_000_000.0);
        int statusW = font.width(takeText) + 20;
        int statusH = 18;
        int sx = geo.centerX - statusW / 2;
        int bg = TableGeometry.pulseColor(0xFF5A1111, 0xFF8C1E1E, pulse);
        int brd = TableGeometry.pulseColor(0xFFFF5544, 0xFFFFC266, pulse);
        graphics.fill(sx, barY, sx + statusW, barY + statusH, (0xE8 << 24) | (bg & 0x00FFFFFF));
        CardRenderer.drawBorder(graphics, sx, barY, statusW, statusH, 2, brd);
        graphics.drawCenteredString(font, takeText, geo.centerX, barY + 5, 0xFFFFF0D4);
        layout.topPillBounds = new TableGeometry.RectHitBox(sx, barY, statusW, statusH);
    }

    private static void drawAttackDefendTurnBar(GuiGraphics graphics, Font font, DurakTableLayout layout,
                                                DurakClientSnapshot snap, int barY) {
        TableGeometry geo = layout.geo;
        String modeTag = modePrefix(snap) + " • ";
        String atkName = findPlayerName(snap, snap.mainAttackerUuid());
        String defName = findPlayerName(snap, snap.defenderUuid());
        String atkTag = "⚔ " + atkName;
        String arrow = " → ";

        int wMode = font.width(modeTag);
        int wAtk = font.width(atkTag) + 10;
        int wArr = font.width(arrow);
        int shieldPad = 10;
        int wDef = font.width(defName) + 10 + shieldPad;
        int totalW = wMode + wAtk + wArr + wDef + 14;
        int barH = 18;
        int bx = geo.centerX - totalW / 2;

        boolean isMeDefender = !snap.spectator() && Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean isMeAttacker = !snap.spectator() && Objects.equals(snap.viewerUuid(), snap.mainAttackerUuid());
        int frameColor = isMeDefender ? DurakTableLayout.COL_DEFEND_BRIGHT
                : (isMeAttacker ? DurakTableLayout.COL_ATTACK_BRIGHT : TableGeometry.GOLD_TRIM);

        graphics.fill(bx, barY, bx + totalW, barY + barH, 0xD80A2113);
        CardRenderer.drawBorder(graphics, bx, barY, totalW, barH, 1, frameColor);

        int curX = bx + 6;
        graphics.drawString(font, modeTag, curX, barY + 5, 0xFFE5D8A8, false);
        curX += wMode;

        graphics.fill(curX, barY + 3, curX + wAtk, barY + barH - 3, DurakTableLayout.COL_ATTACK_BG);
        graphics.drawString(font, atkTag, curX + 5, barY + 5, 0xFFFFC978, false);
        curX += wAtk;

        graphics.drawString(font, arrow, curX, barY + 5, 0xFFE8D8A0, false);
        curX += wArr;

        graphics.fill(curX, barY + 3, curX + wDef, barY + barH - 3, DurakTableLayout.COL_DEFEND_BG);
        DurakIcons.drawShieldIcon(graphics, curX + 5, barY + 5);
        graphics.drawString(font, defName, curX + 5 + shieldPad, barY + 5, 0xFF8CE0FF, false);

        layout.topPillBounds = new TableGeometry.RectHitBox(bx, barY, totalW, barH);
    }

    private static void drawGenericStatusBar(GuiGraphics graphics, Font font, DurakTableLayout layout,
                                             DurakClientSnapshot snap, int barY) {
        TableGeometry geo = layout.geo;
        Component statusComp = buildStatusComponent(snap);
        String text = statusComp.getString();
        if (text.isEmpty()) {
            text = modePrefix(snap);
        } else if (snap.phase() != DurakGamePhase.LOBBY) {
            text = modePrefix(snap) + " • " + text;
        }
        int statusW = font.width(text) + 18;
        int barH = 18;
        int sx = geo.centerX - statusW / 2;
        int bg = snap.phase() == DurakGamePhase.DRAWING ? DurakTableLayout.COL_DRAW_BG : 0xD80C2415;
        int brd = snap.phase() == DurakGamePhase.DRAWING ? DurakTableLayout.COL_DRAW_BRIGHT : TableGeometry.GOLD_TRIM;
        graphics.fill(sx, barY, sx + statusW, barY + barH, bg);
        CardRenderer.drawBorder(graphics, sx, barY, statusW, barH, 1, brd);
        graphics.drawCenteredString(font, text, geo.centerX, barY + 5, 0xFFFFF4D2);
        layout.topPillBounds = new TableGeometry.RectHitBox(sx, barY, statusW, barH);
    }

    static String findPlayerName(DurakClientSnapshot snap, @Nullable UUID id) {
        if (id == null) return "?";
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(id)) {
                return BotNameLocalizer.localize(p.uuid(), p.name());
            }
        }
        return "?";
    }

    static Component buildStatusComponent(DurakClientSnapshot snap) {
        if (snap.statusKey() == null || snap.statusKey().isEmpty()) {
            return Component.empty();
        }
        return Component.translatable(snap.statusKey(),
                BotNameLocalizer.localize(snap.statusArg1()),
                BotNameLocalizer.localize(snap.statusArg2()));
    }

    static void drawLobbyPanel(GuiGraphics graphics, Font font, DurakTableLayout layout, DurakClientSnapshot snap) {
        TableGeometry geo = layout.geo;
        int panelW = Math.min(254, geo.radiusX * 2 - 36);
        int panelH = DurakTableLayout.LOBBY_PANEL_H;
        int px = geo.centerX - panelW / 2;
        int py = layout.panelTop;

        graphics.fill(px, py, px + panelW, py + panelH, 0xCC10301C);
        CardRenderer.drawBorder(graphics, px, py, panelW, panelH, 1, TableGeometry.GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.overdeck.lobby.title"),
                geo.centerX, py + 7, 0xFFFFE599);

        Component seatedHeader = Component.translatable("gui.overdeck.lobby.seated_bots",
                snap.players().size(), 6, snap.botCount());
        graphics.drawCenteredString(font, seatedHeader, geo.centerX, py + 19, 0xFFBFDDC6);

        int listY = py + 32;
        for (int i = 0; i < snap.players().size(); i++) {
            DurakClientSnapshot.PlayerPublicInfo p = snap.players().get(i);
            StringBuilder line = new StringBuilder();
            line.append(i + 1).append(". ").append(BotNameLocalizer.localize(p.uuid(), p.name()));
            if (p.bot()) {
                line.append(" [").append(Component.translatable("gui.overdeck.role.bot").getString()).append("]");
            }
            int color = p.uuid().equals(snap.viewerUuid()) ? 0xFF98FB98 : (p.bot() ? 0xFF9ED8FF : 0xFFFFFFFF);
            graphics.drawCenteredString(font, line.toString(), geo.centerX, listY + i * 10, color);
        }

        if (snap.players().isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("gui.overdeck.lobby.empty_hint"),
                    geo.centerX, listY + 14, 0xFFAAAAAA);
        }
    }

    static void drawEdgeOpponents(GuiGraphics graphics,
                                  Font font,
                                  DurakTableLayout layout,
                                  DurakClientSnapshot snap,
                                  long nowNs,
                                  Map<UUID, float[]> outSeatPos,
                                  List<DurakTableLayout.PlayerTooltipZone> outTooltipZones) {
        Map<UUID, float[]> coords = layout.computeEdgeOpponentCoords(snap);
        outSeatPos.clear();
        outSeatPos.putAll(coords);

        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 220_000_000.0);

        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(snap.viewerUuid())) {
                continue;
            }
            float[] pos = coords.get(p.uuid());
            if (pos != null) {
                boolean isDrawer = snap.phase() == DurakGamePhase.DRAWING && Objects.equals(snap.currentDrawerUuid(), p.uuid());
                boolean isTaking = snap.phase() == DurakGamePhase.TAKING_THROW_IN && p.defender();
                drawOpponentBadge(graphics, font, p, isDrawer, isTaking,
                        Math.round(pos[0]), Math.round(pos[1]), pulse, outTooltipZones);
            }
        }
    }

    private static void drawOpponentBadge(GuiGraphics graphics,
                                          Font font,
                                          DurakClientSnapshot.PlayerPublicInfo p,
                                          boolean isDrawer,
                                          boolean isTaking,
                                          int cx,
                                          int cy,
                                          float pulse,
                                          List<DurakTableLayout.PlayerTooltipZone> outTooltipZones) {
        int boxW = p.epoletLevel() > 0 ? 100 : 88;
        int boxH = 30;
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
            borderColor = TableGeometry.pulseColor(DurakTableLayout.COL_DRAW_BRIGHT, 0xFFB8FFD0, pulse);
            fillBg = 0xE610361F;
            rolePill = Component.translatable("gui.overdeck.badge.drawing").getString();
            rolePillBg = DurakTableLayout.COL_DRAW_BG;
            rolePillFg = 0xFF8CFFAE;
        } else if (isTaking) {
            borderColor = TableGeometry.pulseColor(0xFFFF4433, 0xFFFFB266, pulse);
            fillBg = 0xE64A120E;
            rolePill = Component.translatable("gui.overdeck.badge.taking").getString();
            rolePillBg = 0xDD7A1B14;
            rolePillFg = 0xFFFFE0A0;
        } else if (p.defender()) {
            borderColor = TableGeometry.pulseColor(DurakTableLayout.COL_DEFEND_BRIGHT, 0xFFAEEBFF, pulse);
            fillBg = 0xE60B2A42;
            rolePill = Component.translatable("gui.overdeck.badge.defender").getString();
            rolePillBg = DurakTableLayout.COL_DEFEND_BG;
            rolePillFg = 0xFF9EE8FF;
            showDefenderShield = true;
        } else if (p.mainAttacker()) {
            borderColor = TableGeometry.pulseColor(DurakTableLayout.COL_ATTACK_BRIGHT, 0xFFFFE082, pulse);
            fillBg = 0xE63D1C07;
            rolePill = Component.translatable("gui.overdeck.badge.attacker").getString();
            rolePillBg = DurakTableLayout.COL_ATTACK_BG;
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
            DurakIcons.drawEpoletIcon(graphics, p.epoletLevel(), bx + 3, by + 8, 14);
            textOffsetX = 7;
        }
        int textCx = cx + textOffsetX;
        int availW = boxW - (p.epoletLevel() > 0 ? 22 : 8);

        String name = BotNameLocalizer.localize(p.uuid(), p.name());
        if (font.width(name) > availW) {
            name = font.plainSubstrByWidth(name, Math.max(20, availW - 6)) + "...";
        }
        int nameColor = p.leftTable() ? 0xFF999999 : (p.bot() ? 0xFFD4EEFF : 0xFFFFFFFF);
        graphics.drawCenteredString(font, name, textCx, by + 4, nameColor);

        if (!rolePill.isEmpty()) {
            String full = rolePill + " (" + p.cardCount() + ")";
            int shieldPad = showDefenderShield ? 9 : 0;
            int pw = Math.min(availW + 4, font.width(full) + 8 + shieldPad);
            int pillLeft = textCx - pw / 2;
            graphics.fill(pillLeft, by + 15, pillLeft + pw, by + 26, rolePillBg);
            if (showDefenderShield) {
                int contentW = shieldPad + font.width(full);
                int startX = textCx - contentW / 2;
                DurakIcons.drawShieldIcon(graphics, startX, by + 17);
                graphics.drawString(font, full, startX + shieldPad, by + 17, rolePillFg, false);
            } else {
                graphics.drawCenteredString(font, full, textCx, by + 17, rolePillFg);
            }
        } else {
            String roleText = getPassiveRoleLabel(p);
            String sub = roleText.isEmpty()
                    ? Component.translatable("gui.overdeck.cards_count", p.cardCount()).getString()
                    : roleText + " (" + p.cardCount() + ")";
            int subColor = p.passed() ? 0xFFE6DE88 : 0xFFB8D6BF;
            graphics.drawCenteredString(font, sub, textCx, by + 17, subColor);
        }

        outTooltipZones.add(new DurakTableLayout.PlayerTooltipZone(bx, by, boxW, boxH, p));
    }

    static void drawViewerSessionPlaque(GuiGraphics graphics,
                                        Font font,
                                        DurakTableLayout layout,
                                        DurakClientSnapshot snap,
                                        List<DurakTableLayout.PlayerTooltipZone> outTooltipZones) {
        if (snap.spectator()) {
            return;
        }
        DurakClientSnapshot.PlayerPublicInfo me = null;
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(snap.viewerUuid())) {
                me = p;
                break;
            }
        }
        if (me == null) {
            return;
        }

        // Compact single-line session badge right beside the bottom-left Emotes icon
        String scoreText = me.wins() + "/" + me.losses();
        boolean showBluff = snap.bluffEnabled();
        String bluffText = showBluff
                ? Component.translatable(snap.viewerCanBluff()
                        ? "gui.overdeck.bluff_short_ready" : "gui.overdeck.bluff_short_used").getString()
                : "";
        String sep = " • ";

        int iconPad = me.epoletLevel() > 0 ? 18 : 6;
        int textW = font.width(scoreText) + (showBluff ? font.width(sep) + font.width(bluffText) : 0);
        int px = layout.geo.emoteBtnX + layout.geo.emoteBtnW + 5;
        int py = layout.geo.emoteBtnY + 1;
        int ph = 20;
        int pw = iconPad + textW + 7;

        graphics.fill(px, py, px + pw, py + ph, 0xD80C2315);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 1, TableGeometry.GOLD_TRIM);

        int tx = px + iconPad;
        if (me.epoletLevel() > 0) {
            DurakIcons.drawEpoletIcon(graphics, me.epoletLevel(), px + 3, py + 3, 14);
        }
        graphics.drawString(font, scoreText, tx, py + 6, 0xFFFFE599, false);
        if (showBluff) {
            int sepX = tx + font.width(scoreText);
            graphics.drawString(font, sep, sepX, py + 6, 0xFF9EB09E, false);
            graphics.drawString(font, bluffText, sepX + font.width(sep), py + 6,
                    snap.viewerCanBluff() ? 0xFF9EFFB8 : 0xFFFF8888, false);
        }

        outTooltipZones.add(new DurakTableLayout.PlayerTooltipZone(px, py, pw, ph, me));
    }

    static void drawMyRoleBanner(GuiGraphics graphics, Font font, DurakTableLayout layout,
                                 DurakClientSnapshot snap, long nowNs) {
        if (snap.finalBluffCheckActive() || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK) {
            return;
        }
        TableGeometry geo = layout.geo;
        String text = null;
        int bg = 0;
        int border = 0;
        int fg = 0xFFFFFFFF;

        boolean isMeDrawer = snap.phase() == DurakGamePhase.DRAWING && Objects.equals(snap.currentDrawerUuid(), snap.viewerUuid());
        boolean isMeDefender = snap.phase() != DurakGamePhase.DRAWING && Objects.equals(snap.defenderUuid(), snap.viewerUuid());
        boolean isMeMainAttacker = snap.phase() != DurakGamePhase.DRAWING && Objects.equals(snap.mainAttackerUuid(), snap.viewerUuid());
        boolean showShield = false;

        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 220_000_000.0);

        if (isMeDrawer) {
            text = Component.translatable("gui.overdeck.my_role.drawing").getString();
            bg = DurakTableLayout.COL_DRAW_BG;
            border = TableGeometry.pulseColor(DurakTableLayout.COL_DRAW_BRIGHT, 0xFFB8FFD0, pulse);
            fg = 0xFF9EFFB8;
        } else if (snap.phase() == DurakGamePhase.TAKING_THROW_IN) {
            if (isMeDefender) {
                text = Component.translatable("gui.overdeck.my_role.taking_defender").getString();
                bg = 0xDD6E1510;
                border = TableGeometry.pulseColor(0xFFFF4433, 0xFFFFB266, pulse);
                fg = 0xFFFFDFB0;
            } else {
                String defName = findPlayerName(snap, snap.defenderUuid());
                text = Component.translatable("gui.overdeck.my_role.taking_attacker", defName).getString();
                bg = 0xDD5A280A;
                border = TableGeometry.pulseColor(0xFFFF8833, 0xFFFFDC78, pulse);
                fg = 0xFFFFE5A8;
            }
        } else if (isMeDefender) {
            text = Component.translatable("gui.overdeck.my_role.defender").getString();
            bg = DurakTableLayout.COL_DEFEND_BG;
            border = TableGeometry.pulseColor(DurakTableLayout.COL_DEFEND_BRIGHT, 0xFFAEEBFF, pulse);
            fg = 0xFFA0EAFF;
            showShield = true;
        } else if (isMeMainAttacker) {
            text = Component.translatable("gui.overdeck.my_role.attacker").getString();
            bg = DurakTableLayout.COL_ATTACK_BG;
            border = TableGeometry.pulseColor(DurakTableLayout.COL_ATTACK_BRIGHT, 0xFFFFE082, pulse);
            fg = 0xFFFFDA8A;
        }

        if (text != null) {
            int pillY = geo.screenH - 46;
            int shieldPad = showShield ? 10 : 0;
            int pw = font.width(text) + 16 + shieldPad;
            int px = geo.centerX - pw / 2;
            graphics.fill(px, pillY, px + pw, pillY + 14, bg);
            CardRenderer.drawBorder(graphics, px, pillY, pw, 14, 1, border);
            if (showShield) {
                int contentW = shieldPad + font.width(text);
                int startX = geo.centerX - contentW / 2;
                DurakIcons.drawShieldIcon(graphics, startX, pillY + 3);
                graphics.drawString(font, text, startX + shieldPad, pillY + 3, fg, false);
            } else {
                graphics.drawCenteredString(font, text, geo.centerX, pillY + 3, fg);
            }
        }
    }

    static void drawPausedOverlay(GuiGraphics graphics, Font font, DurakTableLayout layout, DurakClientSnapshot snap) {
        TableGeometry geo = layout.geo;
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x77000000);

        int pw = 266;
        int ph = 98;
        int px = geo.centerX - pw / 2;
        int py = geo.centerY - ph / 2;

        graphics.fill(px, py, px + pw, py + ph, 0xF50B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, TableGeometry.GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.overdeck.pause.title"),
                geo.centerX, py + 10, 0xFFFFE599);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.pause.leaver", snap.pausedLeaverName()),
                geo.centerX, py + 26, 0xFFFFFFFF);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.pause.continue_hint"),
                geo.centerX, py + 40, 0xFF9EFFB8);
    }

    static void drawFinishedOverlay(GuiGraphics graphics, Font font, DurakTableLayout layout, DurakClientSnapshot snap) {
        TableGeometry geo = layout.geo;
        int pw = 292;
        boolean hasEpolets = snap.lastMatchEpoletsAwarded();
        int ph = hasEpolets ? 62 : 50;
        int px = geo.centerX - pw / 2;
        int py = Math.max(42, layout.finY - ph - 6);

        graphics.fill(px, py, px + pw, py + ph, 0xDD0B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, TableGeometry.GOLD_TRIM);

        Component resultLine;
        int resultColor;
        if (snap.draw()) {
            resultLine = Component.translatable("gui.overdeck.finished.draw");
            resultColor = 0xFF99EEFF;
        } else if (snap.teamMode2v2() && snap.winningTeamIndex() >= 0) {
            String teamLabel = snap.winningTeamIndex() == 0
                    ? (snap.team0Name() != null && !snap.team0Name().isBlank()
                            ? snap.team0Name()
                            : Component.translatable("gui.overdeck.team.default_name", 1).getString())
                    : (snap.team1Name() != null && !snap.team1Name().isBlank()
                            ? snap.team1Name()
                            : Component.translatable("gui.overdeck.team.default_name", 2).getString());
            resultLine = Component.translatable("gui.overdeck.finished.team_winner", teamLabel);
            resultColor = 0xFF8CFFAE;
        } else {
            resultLine = Component.translatable("gui.overdeck.finished.loser", findPlayerName(snap, snap.loserUuid()));
            resultColor = 0xFFFF8080;
        }
        graphics.drawCenteredString(font, resultLine, geo.centerX, py + 7, resultColor);

        int nextY = py + 20;
        if (hasEpolets) {
            DurakEpoletRank awarded = DurakEpoletRank.fromLevel(snap.lastMatchEpoletsLevel());
            int epoletCardCount = snap.tableSlots().size();
            Component epLine = (epoletCardCount >= 2 && epoletCardCount <= 4)
                    ? Component.translatable("gui.overdeck.finished.epolets_count",
                            Component.translatable(awarded.getTranslationKey()), epoletCardCount)
                    : Component.translatable("gui.overdeck.finished.epolets",
                            Component.translatable(awarded.getTranslationKey()));
            graphics.drawCenteredString(font, epLine, geo.centerX, nextY, 0xFFFFE599);
            nextY += 12;
        }

        StringBuilder statsLine = new StringBuilder();
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (statsLine.length() > 0) statsLine.append("  |  ");
            statsLine.append(BotNameLocalizer.localize(p.uuid(), p.name())).append(": ").append(p.wins()).append("/").append(p.losses());
        }
        if (statsLine.length() > 0) {
            String clipped = font.plainSubstrByWidth(statsLine.toString(), pw - 16);
            graphics.drawCenteredString(font, Component.literal(clipped), geo.centerX, nextY, 0xFFE6EAD8);
        }

        if (snap.autoContinueTicks() > 0) {
            float frac = Math.max(0.0F, Math.min(1.0F, snap.autoContinueTicks() / 100.0F));
            int barX = px + 6;
            int barY = py + ph - 6;
            int barW = pw - 12;
            graphics.fill(barX, barY, barX + barW, barY + 3, 0xFF1A3A26);
            int fillW = Math.round(barW * frac);
            if (fillW > 0) {
                graphics.fill(barX, barY, barX + fillW, barY + 3, 0xFFF2D27A);
            }
        }
    }

    static void renderTooltips(GuiGraphics graphics,
                               Font font,
                               DurakTableLayout layout,
                               @Nullable DurakClientSnapshot snap,
                               List<DurakTableLayout.PlayerTooltipZone> tooltipZones,
                               int mouseX,
                               int mouseY) {
        if (snap == null) {
            return;
        }
        if (layout.topPillBounds.contains(mouseX, mouseY) && snap.phase() != DurakGamePhase.LOBBY) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable(
                    snap.mode() == DurakGameMode.PEREVODNOY ? "gui.overdeck.mode.perevodnoy" : "gui.overdeck.mode.podkidnoy"));
            if (snap.roundsPlayed() > 0) {
                lines.add(Component.translatable("gui.overdeck.round_num", snap.roundsPlayed()));
            }
            if (snap.phase().isInMatch() && snap.phase() != DurakGamePhase.PAUSED) {
                lines.add(Component.translatable("gui.overdeck.bout_limit", snap.maxBoutCards()));
            }
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        for (DurakTableLayout.PlayerTooltipZone zone : tooltipZones) {
            if (zone.contains(mouseX, mouseY)) {
                DurakClientSnapshot.PlayerPublicInfo p = zone.info();
                DurakEpoletRank rank = DurakEpoletRank.fromLevel(p.epoletLevel());
                Rank nextRank = rank.getNextTargetRank();
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(BotNameLocalizer.localize(p.uuid(), p.name())));
                lines.add(Component.translatable("gui.overdeck.tooltip.score", p.wins(), p.losses()));
                lines.add(Component.translatable("gui.overdeck.tooltip.rank",
                        Component.translatable(rank.getTranslationKey())));
                if (nextRank != null) {
                    lines.add(Component.translatable("gui.overdeck.tooltip.next_epolet", nextRank.getShortLabel()));
                } else {
                    lines.add(Component.translatable("gui.overdeck.tooltip.max_rank"));
                }
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
                return;
            }
        }
        if (snap.phase().isInMatch() && snap.phase() != DurakGamePhase.PAUSED) {
            if (DurakTable3DInteraction.isHoveredMagnifierBase()
                    && snap.bluffEnabled()
                    && DurakTable3DInteraction.isActiveBoutPhase(snap.phase())
                    && !snap.spectator()) {
                int max = Math.max(1, snap.maxMagnifierMisses());
                int left = Math.max(0, max - snap.magnifierMissesThisGame());
                if (left <= 0) {
                    graphics.renderTooltip(font,
                            Component.translatable("gui.overdeck.magnifier.tooltip_broken")
                                    .withStyle(ChatFormatting.RED),
                            mouseX, mouseY);
                } else {
                    graphics.renderTooltip(font,
                            Component.translatable("gui.overdeck.magnifier.tooltip_attempts", left, max),
                            mouseX, mouseY);
                }
                return;
            }
            if (DurakTable3DInteraction.isHoveredDeck()) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable("gui.overdeck.pile.deck", formatApprox(snap.deckCount())));
                Card trumpCard = snap.bottomTrumpCard();
                Suit trumpSuit = snap.trumpSuit();
                if (trumpCard != null) {
                    Suit s = trumpCard.suit();
                    Component cardComp = formatCardLabel(trumpCard);
                    Component suitName = Component.translatable("gui.overdeck.suit." + s.getTextureKey())
                            .withStyle(CardRenderer.getActiveSuitTextStyle(s));
                    lines.add(Component.translatable("gui.overdeck.pile.trump_card", cardComp, suitName));
                    TableCardPreviewOverlay.renderSingleCard(
                            graphics, font, trumpCard, lines, List.of(),
                            mouseX, mouseY, layout.geo.screenW, layout.geo.screenH);
                    return;
                } else if (trumpSuit != null) {
                    Component symComp = Component.literal(trumpSuit.getSymbol())
                            .withStyle(CardRenderer.getActiveSuitTextStyle(trumpSuit));
                    Component suitName = Component.translatable("gui.overdeck.suit." + trumpSuit.getTextureKey())
                            .withStyle(CardRenderer.getActiveSuitTextStyle(trumpSuit));
                    lines.add(Component.translatable("gui.overdeck.pile.trump_suit", symComp, suitName));
                }
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
                return;
            }
            if (DurakTable3DInteraction.isHoveredDiscard()) {
                graphics.renderTooltip(font,
                        Component.translatable("gui.overdeck.pile.discard", formatApprox(snap.discardCount())),
                        mouseX, mouseY);
                return;
            }
            int hoveredSlot = DurakTable3DInteraction.getHoveredSlotIndex();
            if (hoveredSlot >= 0 && hoveredSlot < snap.tableSlots().size()) {
                DurakClientSnapshot.TableSlotView slot = snap.tableSlots().get(hoveredSlot);
                Card atk = slot.attackCard();
                Card def = slot.defenseCard();
                int offset = snap.holdingMagnifier() ? 26 : 18;
                if (def != null) {
                    Component header = Component.empty()
                            .append(formatCardLabel(atk))
                            .append(Component.literal("  /  ").withStyle(ChatFormatting.GRAY))
                            .append(formatCardLabel(def));
                    Component atkLabel = Component.translatable("gui.overdeck.rim.attack")
                            .withStyle(s -> s.withColor(0xFFD480));
                    Component defLabel = Component.translatable("gui.overdeck.rim.defend")
                            .withStyle(s -> s.withColor(0x9EE8FF));
                    TableCardPreviewOverlay.renderCardPair(
                            graphics, font, atk, atkLabel, def, defLabel,
                            List.of(header), List.of(),
                            mouseX, mouseY, layout.geo.screenW, layout.geo.screenH, offset);
                } else {
                    Component atkLabel = Component.translatable("gui.overdeck.rim.attack")
                            .withStyle(s -> s.withColor(0xFFD480));
                    TableCardPreviewOverlay.renderCardPair(
                            graphics, font, atk, atkLabel, null, null,
                            List.of(formatCardLabel(atk)), List.of(),
                            mouseX, mouseY, layout.geo.screenW, layout.geo.screenH, offset);
                }
            }
        }
    }

    private static Component formatCardLabel(Card card) {
        Suit s = card.suit();
        return Component.empty()
                .append(Component.translatable("gui.overdeck.rank." + card.rank().getTextureKey()))
                .append(s.getSymbol())
                .withStyle(CardRenderer.getActiveSuitTextStyle(s));
    }

    private static Component formatApprox(int count) {
        ApproximateCardCount.Estimate est = ApproximateCardCount.estimate(count);
        if (est.bucket() == ApproximateCardCount.Bucket.APPROX_STEP_FIVE) {
            return Component.translatable(est.translationKey(), est.approxValue());
        }
        return Component.translatable(est.translationKey());
    }

    private static String getPassiveRoleLabel(DurakClientSnapshot.PlayerPublicInfo p) {
        if (p.leftTable()) return Component.translatable("gui.overdeck.role.left").getString();
        if (p.finished()) return Component.translatable("gui.overdeck.role.finished").getString();
        if (p.passed()) return Component.translatable("gui.overdeck.role.passed").getString();
        if (p.bot()) return Component.translatable("gui.overdeck.role.bot").getString();
        return "";
    }
}
