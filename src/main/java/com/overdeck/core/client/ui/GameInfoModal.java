package com.overdeck.core.client.ui;

import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Scrollable, sectioned full-rules modal overlay opened by clicking the {@code i} info button
 * on any card in the lobby game showcase. Includes quick-jump section tabs, highlighted key terms,
 * colored suit symbols, and full chip/betting documentation.
 */
public final class GameInfoModal {
    private static final int GOLD = 0xFFCFA24A;
    private static final int GOLD_BRIGHT = 0xFFF2D27A;
    private static final int BG_EMERALD = 0xF50B2416;
    private static final int BG_HEADER = 0xFF0E2E1C;

    private static final int[] SECTION_ACCENTS = {
            0xFFF2D27A, // Goal
            0xFF56C97D, // Setup
            0xFF6CD4FF, // Turn steps
            0xFFFFA95C, // Mechanics
            0xFFC89EFF, // Settings
            0xFFFFD452  // Chips & Betting
    };

    private record TabRect(int x, int y, int w, int h, int sectionIndex, int targetScrollY, String label) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    @Nullable
    private CardGameDescriptor openGame;
    private int scrollY = 0;
    private int maxScrollY = 0;
    private int lastContentHeight = 0;

    private int modalX, modalY, modalW, modalH;
    private int closeCornerX, closeCornerY, closeCornerSize = 14;
    private int closeBtnX, closeBtnY, closeBtnW = 96, closeBtnH = 18;
    private int tabsY, tabsH;
    private int bodyX, bodyY, bodyW, bodyH;
    private int scrollTrackX, scrollTrackY, scrollTrackH;

    private final List<TabRect> tabRects = new ArrayList<>(8);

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
        this.tabRects.clear();
    }

    private void computeBounds(TableGeometry geo) {
        modalW = Mth.clamp(geo.screenW - 28, 260, 448);
        modalH = Mth.clamp(geo.screenH - 22, 180, 296);
        modalX = geo.centerX - modalW / 2;
        modalY = geo.centerY - modalH / 2;

        closeCornerSize = 14;
        closeCornerX = modalX + modalW - closeCornerSize - 7;
        closeCornerY = modalY + 7;

        closeBtnW = 96;
        closeBtnH = 18;
        closeBtnX = geo.centerX - closeBtnW / 2;
        closeBtnY = modalY + modalH - closeBtnH - 7;

        tabsY = modalY + 46;
        tabsH = 15;

        bodyX = modalX + 10;
        bodyY = tabsY + tabsH + 5;
        bodyW = modalW - 20;
        bodyH = Math.max(48, closeBtnY - bodyY - 6);

        scrollTrackX = bodyX + bodyW - 6;
        scrollTrackY = bodyY + 3;
        scrollTrackH = bodyH - 6;
    }

    public void render(GuiGraphics graphics, Font font, TableGeometry geo, int mouseX, int mouseY) {
        CardGameDescriptor game = this.openGame;
        if (game == null) {
            return;
        }
        computeBounds(geo);

        // Full-screen dim backdrop blocking visual focus underneath
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0xA8000000);

        // Shadow + dark emerald modal panel + double gold ornate frame
        graphics.fill(modalX + 2, modalY + 3, modalX + modalW + 2, modalY + modalH + 3, 0x88000000);
        graphics.fill(modalX, modalY, modalX + modalW, modalY + modalH, BG_EMERALD);
        LobbyGameShowcasePanel.drawOrnateFrame(graphics, modalX, modalY, modalW, modalH, GOLD, 0xFF8C6B28);

        // Header strip
        graphics.fill(modalX + 4, modalY + 4, modalX + modalW - 4, tabsY - 2, BG_HEADER);
        graphics.fill(modalX + 6, tabsY - 2, modalX + modalW - 6, tabsY - 1, 0x88CFA24A);

        // Crisp 28x28 game icon from 256x256 classic-deck sprite
        RenderSystem.enableBlend();
        graphics.blit(game.iconTexture(), modalX + 10, modalY + 9, 28, 28, 0, 0, 256, 256, 256, 256);
        RenderSystem.disableBlend();

        // Title + badges row + short description subtitle
        int titleX = modalX + 44;
        Component title = Component.translatable(game.titleKey());
        graphics.drawString(font, title, titleX, modalY + 8, 0xFFFFE599, true);

        int badgeX = titleX + font.width(title) + 8;
        int badgeY = modalY + 7;
        Component players = Component.translatable(game.playersRangeKey());
        int playersW = font.width(players) + 8;
        if (badgeX + playersW < closeCornerX - 6) {
            graphics.fill(badgeX, badgeY, badgeX + playersW, badgeY + 11, 0xCC071A0F);
            LobbyGameShowcasePanel.drawThinBorder(graphics, badgeX, badgeY, playersW, 11, 0x99CFA24A);
            graphics.drawString(font, players, badgeX + 4, badgeY + 2, 0xFFD9EBD9, false);
            badgeX += playersW + 5;
        }

        Component chipsBadge = Component.translatable("gui.overdeck.rules.badge.chips");
        int chipsW = font.width(chipsBadge) + 8;
        if (badgeX + chipsW < closeCornerX - 6) {
            graphics.fill(badgeX, badgeY, badgeX + chipsW, badgeY + 11, 0xCC2C2108);
            LobbyGameShowcasePanel.drawThinBorder(graphics, badgeX, badgeY, chipsW, 11, 0xBBF2D27A);
            graphics.drawString(font, chipsBadge, badgeX + 4, badgeY + 2, 0xFFFFE599, false);
        }

        // Subtitle (short description)
        String shortDesc = Component.translatable(game.shortDescriptionKey()).getString();
        int maxDescW = Math.max(80, closeCornerX - titleX - 8);
        String trimmedDesc = font.plainSubstrByWidth(shortDesc, maxDescW);
        graphics.drawString(font, trimmedDesc, titleX, modalY + 22, 0xFFB8D4BE, false);

        // Subtle controls hint under subtitle
        Component navHint = Component.translatable("gui.overdeck.rules.nav_hint");
        String trimmedHint = font.plainSubstrByWidth(navHint.getString(), maxDescW);
        graphics.drawString(font, trimmedHint, titleX, modalY + 33, 0xFF7FA68C, false);

        // Top-right close X button
        boolean hoverX = isIn(mouseX, mouseY, closeCornerX, closeCornerY, closeCornerSize, closeCornerSize);
        graphics.fill(closeCornerX, closeCornerY, closeCornerX + closeCornerSize, closeCornerY + closeCornerSize,
                hoverX ? 0xFF8C2932 : 0xFF4A1E22);
        LobbyGameShowcasePanel.drawThinBorder(graphics, closeCornerX, closeCornerY, closeCornerSize, closeCornerSize,
                hoverX ? GOLD_BRIGHT : GOLD);
        graphics.drawCenteredString(font, "✕", closeCornerX + closeCornerSize / 2, closeCornerY + 3, 0xFFFFECEC);

        // Measure all sections and compute scroll offsets for quick-jump tabs
        List<CardGameDescriptor.RuleSection> sections = game.fullRulesSections();
        int[] sectionOffsets = new int[sections.size()];
        int[] sectionHeights = new int[sections.size()];
        int yAccum = 5;
        for (int i = 0; i < sections.size(); i++) {
            sectionOffsets[i] = Math.max(0, yAccum - 5);
            sectionHeights[i] = measureSectionHeight(font, sections.get(i));
            yAccum += sectionHeights[i] + 6;
        }
        lastContentHeight = yAccum + 4;
        maxScrollY = Math.max(0, lastContentHeight - bodyH);
        scrollY = Mth.clamp(scrollY, 0, maxScrollY);

        // Determine currently active section for tab highlight
        int activeSection = 0;
        for (int i = 0; i < sectionOffsets.length; i++) {
            if (scrollY + 14 >= sectionOffsets[i]) {
                activeSection = i;
            }
        }
        if (maxScrollY > 0 && scrollY >= maxScrollY - 2) {
            activeSection = Math.max(0, sections.size() - 1);
        }

        // Render clickable quick-jump section tabs
        renderSectionTabs(graphics, font, sections, sectionOffsets, activeSection, mouseX, mouseY);

        // Scrollable rules body
        graphics.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, 0x6606150C);
        LobbyGameShowcasePanel.drawThinBorder(graphics, bodyX, bodyY, bodyW, bodyH, 0x55CFA24A);

        TableScreen.enableScaledScissor(graphics, bodyX + 2, bodyY + 2, bodyX + bodyW - 2, bodyY + bodyH - 2);
        int curY = bodyY + 5 - scrollY;
        int secX = bodyX + 4;
        int secW = bodyW - 14;
        for (int sectionIdx = 0; sectionIdx < sections.size(); sectionIdx++) {
            CardGameDescriptor.RuleSection section = sections.get(sectionIdx);
            int secH = sectionHeights[sectionIdx];
            if (curY + secH >= bodyY && curY <= bodyY + bodyH) {
                int accent = SECTION_ACCENTS[sectionIdx % SECTION_ACCENTS.length];
                graphics.fill(secX, curY, secX + secW, curY + secH, 0x80081C11);
                graphics.fill(secX, curY, secX + secW, curY + 15, 0x6610301E);
                graphics.fill(secX, curY, secX + 3, curY + secH, accent);
                LobbyGameShowcasePanel.drawThinBorder(graphics, secX, curY, secW, secH, 0x38CFA24A);

                Component heading = Component.translatable(section.headingKey());
                graphics.drawString(font, heading, secX + 8, curY + 4, accent, true);

                int lineY = curY + 18;
                String rawBody = Component.translatable(section.bodyKey()).getString();
                for (String para : rawBody.split("\\n")) {
                    if (para.isBlank()) {
                        lineY += 4;
                        continue;
                    }
                    boolean isBullet = para.startsWith("• ") || para.startsWith("- ");
                    if (isBullet) {
                        String bulletText = para.substring(2);
                        graphics.drawString(font, "•", secX + 8, lineY, accent, false);
                        Component styled = formatRichRuleLine(bulletText);
                        List<FormattedCharSequence> lines = font.split(styled, Math.max(40, secW - 24));
                        for (FormattedCharSequence line : lines) {
                            graphics.drawString(font, line, secX + 16, lineY, 0xFFEDF4EA, false);
                            lineY += 10;
                        }
                    } else {
                        Component styled = formatRichRuleLine(para);
                        List<FormattedCharSequence> lines = font.split(styled, Math.max(40, secW - 16));
                        for (FormattedCharSequence line : lines) {
                            graphics.drawString(font, line, secX + 8, lineY, 0xFFEDF4EA, false);
                            lineY += 10;
                        }
                    }
                    lineY += 2;
                }
            }
            curY += secH + 6;
        }
        graphics.disableScissor();

        // Scrollbar when content overflows
        if (maxScrollY > 0) {
            graphics.fill(scrollTrackX, scrollTrackY, scrollTrackX + 4, scrollTrackY + scrollTrackH, 0x66000000);
            int thumbH = Math.max(16, Math.round(scrollTrackH * (bodyH / (float) lastContentHeight)));
            int thumbY = scrollTrackY + Math.round((scrollTrackH - thumbH) * (scrollY / (float) maxScrollY));
            graphics.fill(scrollTrackX, thumbY, scrollTrackX + 4, thumbY + thumbH, GOLD_BRIGHT);

            // Subtle bottom fade + scroll-down indicator when more content lies below
            if (scrollY < maxScrollY - 4) {
                graphics.fill(bodyX + 2, bodyY + bodyH - 12, bodyX + bodyW - 8, bodyY + bodyH - 2, 0xAA07190E);
                graphics.drawCenteredString(font, "▼", bodyX + bodyW / 2, bodyY + bodyH - 11, 0xCCD8B665);
            }
        }

        // Bottom Close button
        boolean hoverClose = isIn(mouseX, mouseY, closeBtnX, closeBtnY, closeBtnW, closeBtnH);
        LobbyGameShowcasePanel.drawOakButton(graphics, font, closeBtnX, closeBtnY, closeBtnW, closeBtnH,
                Component.translatable("gui.overdeck.music.close"), true, hoverClose);
    }

    private void renderSectionTabs(GuiGraphics graphics,
                                   Font font,
                                   List<CardGameDescriptor.RuleSection> sections,
                                   int[] sectionOffsets,
                                   int activeSection,
                                   int mouseX,
                                   int mouseY) {
        tabRects.clear();
        if (sections.isEmpty()) {
            return;
        }
        int availW = modalW - 20;
        int gap = 3;
        int count = sections.size();
        int tabW = Math.max(30, (availW - gap * (count - 1)) / count);
        int x = modalX + 10;

        for (int i = 0; i < count; i++) {
            String shortLabel = shortTabLabel(sections.get(i).headingKey(), i);
            int w = (i == count - 1) ? (modalX + modalW - 10 - x) : tabW;
            int target = Math.min(maxScrollY, sectionOffsets[i]);
            TabRect rect = new TabRect(x, tabsY, w, tabsH, i, target, shortLabel);
            tabRects.add(rect);

            boolean active = (i == activeSection);
            boolean hovered = rect.contains(mouseX, mouseY);
            int accent = SECTION_ACCENTS[i % SECTION_ACCENTS.length];
            int bg = active ? 0xFF1A462C : (hovered ? 0xFF143823 : 0xCC091D12);
            int border = active ? accent : (hovered ? GOLD_BRIGHT : 0x668A7342);
            graphics.fill(x, tabsY, x + w, tabsY + tabsH, bg);
            LobbyGameShowcasePanel.drawThinBorder(graphics, x, tabsY, w, tabsH, border);
            if (active) {
                graphics.fill(x + 1, tabsY + tabsH - 2, x + w - 1, tabsY + tabsH - 1, accent);
            }
            String trimmed = font.plainSubstrByWidth(shortLabel, Math.max(12, w - 4));
            graphics.drawCenteredString(font, trimmed, x + w / 2, tabsY + 4,
                    active ? 0xFFFFF2C2 : (hovered ? 0xFFEAF5EC : 0xFFB8CEBE));
            x += w + gap;
        }
    }

    private static String shortTabLabel(String headingKey, int index) {
        String tabKey = headingKey.replace(".section.", ".tab.");
        Component tabComp = Component.translatable(tabKey);
        String resolved = tabComp.getString();
        if (!resolved.equals(tabKey)) {
            return resolved;
        }
        String full = Component.translatable(headingKey).getString();
        return full.length() > 12 ? full.substring(0, 11) + "…" : full;
    }

    /**
     * Highlights lead-in terms before {@code " — "} or {@code ": "} in warm gold
     * and colorizes card suit symbols (♠ ♥ ♦ ♣) for quick visual scanning.
     */
    private static Component formatRichRuleLine(String text) {
        int dashIdx = text.indexOf(" — ");
        int colonIdx = text.indexOf(": ");
        int splitIdx = -1;
        int sepLen = 0;
        if (dashIdx > 0 && dashIdx <= 34) {
            splitIdx = dashIdx;
            sepLen = 3;
        } else if (colonIdx > 0 && colonIdx <= 34) {
            splitIdx = colonIdx;
            sepLen = 2;
        }
        if (splitIdx > 0) {
            String lead = text.substring(0, splitIdx);
            String sep = text.substring(splitIdx, splitIdx + sepLen);
            String rest = text.substring(splitIdx + sepLen);
            MutableComponent out = Component.empty();
            out.append(Component.literal(lead).withStyle(Style.EMPTY.withColor(0xFFFFE599)));
            out.append(Component.literal(sep).withStyle(Style.EMPTY.withColor(0xFFCFA24A)));
            out.append(CardRenderer.colorizeSuitSymbols(rest));
            return out;
        }
        return CardRenderer.colorizeSuitSymbols(text);
    }

    private int measureSectionHeight(Font font, CardGameDescriptor.RuleSection section) {
        int secW = bodyW - 14;
        int h = 18;
        String rawBody = Component.translatable(section.bodyKey()).getString();
        for (String para : rawBody.split("\\n")) {
            if (para.isBlank()) {
                h += 4;
                continue;
            }
            boolean isBullet = para.startsWith("• ") || para.startsWith("- ");
            int wrapW = isBullet ? Math.max(40, secW - 24) : Math.max(40, secW - 16);
            String txt = isBullet ? para.substring(2) : para;
            List<FormattedCharSequence> lines = font.split(Component.literal(txt), wrapW);
            h += lines.size() * 10 + 2;
        }
        return h + 5;
    }

    public boolean mouseClicked(TableGeometry geo, double mouseX, double mouseY, int button) {
        if (!isOpen()) {
            return false;
        }
        computeBounds(geo);
        if (button != 0) {
            return true;
        }
        for (TabRect tab : tabRects) {
            if (tab.contains(mouseX, mouseY)) {
                this.scrollY = Mth.clamp(tab.targetScrollY(), 0, maxScrollY);
                return true;
            }
        }
        if (maxScrollY > 0 && isIn(mouseX, mouseY, scrollTrackX - 3, scrollTrackY, 10, scrollTrackH)) {
            float frac = Mth.clamp((float) ((mouseY - scrollTrackY) / Math.max(1.0, scrollTrackH)), 0.0F, 1.0F);
            this.scrollY = Math.round(frac * maxScrollY);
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

    public boolean mouseScrolled(TableGeometry geo, double mouseX, double mouseY, double scrollDelta) {
        if (!isOpen()) {
            return false;
        }
        computeBounds(geo);
        if (maxScrollY > 0) {
            this.scrollY = Mth.clamp(this.scrollY - (int) Math.round(scrollDelta * 16.0), 0, maxScrollY);
        }
        return true;
    }

    public boolean keyPressed(int keyCode) {
        if (!isOpen()) {
            return false;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> {
                close();
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                scrollY = Mth.clamp(scrollY + 18, 0, maxScrollY);
                return true;
            }
            case GLFW.GLFW_KEY_UP -> {
                scrollY = Mth.clamp(scrollY - 18, 0, maxScrollY);
                return true;
            }
            case GLFW.GLFW_KEY_PAGE_DOWN -> {
                scrollY = Mth.clamp(scrollY + Math.max(60, bodyH - 24), 0, maxScrollY);
                return true;
            }
            case GLFW.GLFW_KEY_PAGE_UP -> {
                scrollY = Mth.clamp(scrollY - Math.max(60, bodyH - 24), 0, maxScrollY);
                return true;
            }
            case GLFW.GLFW_KEY_HOME -> {
                scrollY = 0;
                return true;
            }
            case GLFW.GLFW_KEY_END -> {
                scrollY = maxScrollY;
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private static boolean isIn(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
