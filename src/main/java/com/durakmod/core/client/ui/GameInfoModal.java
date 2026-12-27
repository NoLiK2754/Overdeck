package com.durakmod.core.client.ui;

import com.durakmod.core.catalog.CardGameDescriptor;
import com.durakmod.core.client.render.TableGeometry;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Scrollable full-rules modal overlay opened by clicking the {@code i} info button
 * on any card in the lobby game showcase.
 */
public final class GameInfoModal {
    private static final int GOLD = 0xFFCFA24A;
    private static final int GOLD_BRIGHT = 0xFFF2D27A;
    private static final int BG_EMERALD = 0xF40B2416;
    private static final int BG_HEADER = 0xFF0E2E1C;

    @Nullable
    private CardGameDescriptor openGame;
    private int scrollY = 0;
    private int maxScrollY = 0;

    private int modalX, modalY, modalW, modalH;
    private int closeCornerX, closeCornerY, closeCornerSize = 14;
    private int closeBtnX, closeBtnY, closeBtnW = 92, closeBtnH = 18;
    private int bodyX, bodyY, bodyW, bodyH;

    public boolean isOpen() {
        return openGame != null;
    }

    public void open(CardGameDescriptor game) {
        this.openGame = game;
        this.scrollY = 0;
    }

    public void close() {
        this.openGame = null;
        this.scrollY = 0;
    }

    private void computeBounds(TableGeometry geo) {
        modalW = Mth.clamp(geo.screenW - 44, 240, 396);
        modalH = Mth.clamp(geo.screenH - 36, 160, 256);
        modalX = geo.centerX - modalW / 2;
        modalY = geo.centerY - modalH / 2;

        closeCornerSize = 14;
        closeCornerX = modalX + modalW - closeCornerSize - 7;
        closeCornerY = modalY + 7;

        closeBtnW = 96;
        closeBtnH = 18;
        closeBtnX = geo.centerX - closeBtnW / 2;
        closeBtnY = modalY + modalH - closeBtnH - 8;

        bodyX = modalX + 12;
        bodyY = modalY + 38;
        bodyW = modalW - 24;
        bodyH = Math.max(40, closeBtnY - bodyY - 8);
    }

    public void render(GuiGraphics graphics, Font font, TableGeometry geo, int mouseX, int mouseY) {
        CardGameDescriptor game = this.openGame;
        if (game == null) {
            return;
        }
        computeBounds(geo);

        // Full-screen dim backdrop blocking visual focus underneath
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0xA0000000);

        // Shadow + dark emerald modal panel + double gold ornate frame
        graphics.fill(modalX + 2, modalY + 3, modalX + modalW + 2, modalY + modalH + 3, 0x88000000);
        graphics.fill(modalX, modalY, modalX + modalW, modalY + modalH, BG_EMERALD);
        LobbyGameShowcasePanel.drawOrnateFrame(graphics, modalX, modalY, modalW, modalH, GOLD, 0xFF8C6B28);

        // Header strip
        graphics.fill(modalX + 4, modalY + 4, modalX + modalW - 4, bodyY - 3, BG_HEADER);
        graphics.fill(modalX + 6, bodyY - 3, modalX + modalW - 6, bodyY - 2, 0x88CFA24A);

        // Crisp 24x24 game icon from 128x128 HD sprite
        RenderSystem.enableBlend();
        graphics.blit(game.iconTexture(), modalX + 10, modalY + 8, 24, 24, 0, 0, 128, 128, 128, 128);
        RenderSystem.disableBlend();

        // Title + players range badge
        Component title = Component.translatable(game.titleKey());
        int titleX = modalX + 40;
        graphics.drawString(font, title, titleX, modalY + 10, 0xFFFFE599, true);

        Component players = Component.translatable(game.playersRangeKey());
        int badgeW = font.width(players) + 8;
        int badgeX = titleX;
        int badgeY = modalY + 21;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, 0xCC071A0F);
        LobbyGameShowcasePanel.drawThinBorder(graphics, badgeX, badgeY, badgeW, 11, 0x99CFA24A);
        graphics.drawString(font, players, badgeX + 4, badgeY + 2, 0xFFD9EBD9, false);

        if (!game.playable()) {
            Component soon = Component.translatable("gui.durakmod.lobby.soon");
            int sw = font.width(soon) + 8;
            int sx = badgeX + badgeW + 6;
            graphics.fill(sx, badgeY, sx + sw, badgeY + 11, 0xCC5A391E);
            LobbyGameShowcasePanel.drawThinBorder(graphics, sx, badgeY, sw, 11, GOLD);
            graphics.drawString(font, soon, sx + 4, badgeY + 2, 0xFFFFE599, false);
        }

        // Top-right close X button
        boolean hoverX = isIn(mouseX, mouseY, closeCornerX, closeCornerY, closeCornerSize, closeCornerSize);
        graphics.fill(closeCornerX, closeCornerY, closeCornerX + closeCornerSize, closeCornerY + closeCornerSize,
                hoverX ? 0xFF8C2932 : 0xFF4A1E22);
        LobbyGameShowcasePanel.drawThinBorder(graphics, closeCornerX, closeCornerY, closeCornerSize, closeCornerSize,
                hoverX ? GOLD_BRIGHT : GOLD);
        graphics.drawCenteredString(font, "✕", closeCornerX + closeCornerSize / 2, closeCornerY + 3, 0xFFFFECEC);

        // Scrollable rules body
        int textW = bodyW - 10;
        int contentHeight = measureContentHeight(font, game, textW);
        maxScrollY = Math.max(0, contentHeight - bodyH);
        scrollY = Mth.clamp(scrollY, 0, maxScrollY);

        graphics.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, 0x6606150C);
        LobbyGameShowcasePanel.drawThinBorder(graphics, bodyX, bodyY, bodyW, bodyH, 0x55CFA24A);

        graphics.enableScissor(bodyX + 2, bodyY + 2, bodyX + bodyW - 2, bodyY + bodyH - 2);
        int curY = bodyY + 5 - scrollY;
        int sectionIdx = 0;
        for (CardGameDescriptor.RuleSection section : game.fullRulesSections()) {
            int secH = measureSectionHeight(font, section, textW);
            int secX = bodyX + 4;
            int secW = bodyW - 12;
            graphics.fill(secX, curY, secX + secW, curY + secH, 0x77081C11);
            int accent = (sectionIdx % 2 == 0) ? GOLD_BRIGHT : 0xFF56C97D;
            graphics.fill(secX, curY, secX + 2, curY + secH, accent);
            LobbyGameShowcasePanel.drawThinBorder(graphics, secX, curY, secW, secH, 0x33CFA24A);

            Component heading = Component.translatable(section.headingKey());
            graphics.drawString(font, heading, secX + 7, curY + 4, 0xFFFFE28A, true);

            int lineY = curY + 17;
            String rawBody = Component.translatable(section.bodyKey()).getString();
            for (String para : rawBody.split("\\n")) {
                if (para.isBlank()) {
                    lineY += 4;
                    continue;
                }
                boolean isBullet = para.startsWith("• ") || para.startsWith("- ");
                if (isBullet) {
                    String bulletText = para.substring(2);
                    graphics.drawString(font, "•", secX + 7, lineY, GOLD_BRIGHT, false);
                    List<FormattedCharSequence> lines = font.split(Component.literal(bulletText), Math.max(40, secW - 22));
                    for (FormattedCharSequence line : lines) {
                        graphics.drawString(font, line, secX + 15, lineY, 0xFFEDF4EA, false);
                        lineY += 10;
                    }
                } else {
                    List<FormattedCharSequence> lines = font.split(Component.literal(para), Math.max(40, secW - 14));
                    for (FormattedCharSequence line : lines) {
                        graphics.drawString(font, line, secX + 7, lineY, 0xFFEDF4EA, false);
                        lineY += 10;
                    }
                }
                lineY += 2;
            }
            curY += secH + 6;
            sectionIdx++;
        }
        graphics.disableScissor();

        // Thin scrollbar when content overflows
        if (maxScrollY > 0) {
            int trackX = bodyX + bodyW - 5;
            int trackY = bodyY + 3;
            int trackH = bodyH - 6;
            graphics.fill(trackX, trackY, trackX + 3, trackY + trackH, 0x55000000);
            int thumbH = Math.max(14, Math.round(trackH * (bodyH / (float) contentHeight)));
            int thumbY = trackY + Math.round((trackH - thumbH) * (scrollY / (float) maxScrollY));
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, GOLD);
        }

        // Bottom Close button
        boolean hoverClose = isIn(mouseX, mouseY, closeBtnX, closeBtnY, closeBtnW, closeBtnH);
        LobbyGameShowcasePanel.drawOakButton(graphics, font, closeBtnX, closeBtnY, closeBtnW, closeBtnH,
                Component.translatable("gui.durakmod.music.close"), true, hoverClose);
    }

    private int measureSectionHeight(Font font, CardGameDescriptor.RuleSection section, int textW) {
        int secW = bodyW - 12;
        int h = 17;
        String rawBody = Component.translatable(section.bodyKey()).getString();
        for (String para : rawBody.split("\\n")) {
            if (para.isBlank()) {
                h += 4;
                continue;
            }
            boolean isBullet = para.startsWith("• ") || para.startsWith("- ");
            int wrapW = isBullet ? Math.max(40, secW - 22) : Math.max(40, secW - 14);
            String txt = isBullet ? para.substring(2) : para;
            List<FormattedCharSequence> lines = font.split(Component.literal(txt), wrapW);
            h += lines.size() * 10 + 2;
        }
        return h + 4;
    }

    private int measureContentHeight(Font font, CardGameDescriptor game, int textW) {
        int h = 5;
        for (CardGameDescriptor.RuleSection section : game.fullRulesSections()) {
            h += measureSectionHeight(font, section, textW) + 6;
        }
        return h + 2;
    }

    public boolean mouseClicked(TableGeometry geo, double mouseX, double mouseY, int button) {
        if (!isOpen()) {
            return false;
        }
        computeBounds(geo);
        if (button != 0) {
            return true;
        }
        if (isIn(mouseX, mouseY, closeCornerX, closeCornerY, closeCornerSize, closeCornerSize)
                || isIn(mouseX, mouseY, closeBtnX, closeBtnY, closeBtnW, closeBtnH)
                || !isIn(mouseX, mouseY, modalX, modalY, modalW, modalH)) {
            close();
        }
        // Always consume click while modal is open so nothing leaks to lobby underneath
        return true;
    }

    public boolean mouseScrolled(TableGeometry geo, double mouseX, double mouseY, double scrollY) {
        if (!isOpen()) {
            return false;
        }
        computeBounds(geo);
        if (maxScrollY > 0) {
            this.scrollY = Mth.clamp(this.scrollY - (int) Math.round(scrollY * 14.0), 0, maxScrollY);
        }
        return true;
    }

    public boolean keyPressed(int keyCode) {
        if (isOpen() && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return false;
    }

    private static boolean isIn(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
