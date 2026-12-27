package com.durakmod.core.client.ui;

import com.durakmod.core.catalog.CardGameDescriptor;
import com.durakmod.core.catalog.GameCatalogRegistry;
import com.durakmod.core.client.render.TableGeometry;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Modular dark-emerald & gold-framed "Game Showcase" lobby panel.
 * Renders up to 3 game cards (with horizontal scroll arrows for >3 games), per-card {@code i}
 * rules buttons, short description strip, scrollable settings column, 2x3 numbered seat grid
 * with bot buttons, and full-width Start Game footer.
 */
public final class LobbyGameShowcasePanel {
    public static final int GOLD = 0xFFCFA24A;
    public static final int GOLD_BRIGHT = 0xFFF2D27A;
    public static final int GOLD_DIM = 0xFF7D622A;
    public static final int BG_PANEL = 0xE60C2A19;
    public static final int BG_CARD = 0xCC113621;
    public static final int BG_CARD_SELECTED = 0xDD1A4A2E;
    public static final int BG_CARD_HOVER = 0xDD174229;
    public static final int BG_SLOT = 0xBB091F13;

    private static final int VISIBLE_CARDS = 3;
    private static final int SETTING_ROW_H = 18;
    private static final int SETTING_ROW_GAP = 3;

    public record SeatDisplayEntry(int slotNumber, @Nullable UUID uuid, String name, boolean bot, boolean isViewer) {
    }

    public record SettingDisplayItem(String id, Component label, boolean active) {
    }

    public interface Callbacks {
        void onSelectGame(int catalogIndex);

        void onOpenInfo(CardGameDescriptor game);

        void onSettingClicked(String settingId);

        void onRemoveBot();

        void onAddBot();

        void onStartGame();
    }

    private int carouselOffset = 0;
    private int settingsScrollY = 0;
    private int settingsMaxScrollY = 0;

    private int px, py, pw, ph;
    private int showcaseY, cardW, cardH, cardGap, cardsStartX;
    private int leftArrowX, rightArrowX, arrowY, arrowW = 14, arrowH = 26;
    private int descY, descH;
    private int colsY, colsH;
    private int settingsX, settingsW, settingsListY, settingsListH;
    private int seatsX, seatsW, seatsGridY, slotW, slotH, slotGap = 3;
    private int botBtnY, botBtnW, botBtnH = 16;
    private int startX, startY, startW, startH = 19;

    private boolean canRemoveBot, canAddBot, canStartGame;
    @Nullable
    private Component startDisabledReason;

    private void computeLayout(TableGeometry geo) {
        int safeTop = 42;
        int safeBottom = Math.max(safeTop + 140, geo.bottomMusicY - 6);
        int availH = safeBottom - safeTop;

        pw = Mth.clamp(geo.screenW - 54, 260, 356);
        ph = Mth.clamp(availH, 162, 232);
        px = geo.centerX - pw / 2;
        py = safeTop + Math.max(0, (availH - ph) / 2);

        int pad = 8;
        int innerW = pw - pad * 2;
        boolean compact = ph < 192;

        // Top section: 3 vertical game cards
        showcaseY = py + 7;
        cardGap = 6;
        int arrowReserve = GameCatalogRegistry.all().size() > VISIBLE_CARDS ? 16 : 0;
        cardW = (innerW - arrowReserve * 2 - cardGap * (VISIBLE_CARDS - 1)) / VISIBLE_CARDS;
        cardH = compact ? 64 : 80;
        cardsStartX = px + pad + arrowReserve;

        arrowW = 13;
        arrowH = 24;
        arrowY = showcaseY + (cardH - arrowH) / 2;
        leftArrowX = px + pad;
        rightArrowX = px + pw - pad - arrowW;

        // Middle section: short description strip
        descY = showcaseY + cardH + 4;
        descH = compact ? 16 : 20;

        // Footer: full-width Start Game button
        startH = compact ? 17 : 19;
        startW = innerW;
        startX = px + pad;
        startY = py + ph - startH - 6;

        // Bottom section: 2 columns (Settings left ~38%, Seats right ~62%)
        colsY = descY + descH + 4;
        colsH = Math.max(54, startY - colsY - 5);

        settingsX = px + pad;
        settingsW = Math.round(innerW * 0.37F);
        settingsListY = colsY + 13;
        settingsListH = Math.max(24, colsH - 16);

        seatsX = settingsX + settingsW + 7;
        seatsW = innerW - settingsW - 7;
        seatsGridY = colsY + 13;
        botBtnH = compact ? 14 : 16;
        botBtnY = colsY + colsH - botBtnH - 2;
        botBtnW = (seatsW - 4) / 2;

        slotGap = 3;
        slotW = (seatsW - slotGap) / 2;
        int availGridH = Math.max(36, botBtnY - seatsGridY - 4);
        slotH = Math.max(12, (availGridH - slotGap * 2) / 3);
    }

    public void render(GuiGraphics graphics,
                       Font font,
                       TableGeometry geo,
                       int selectedCatalogIndex,
                       List<SettingDisplayItem> settings,
                       List<SeatDisplayEntry> seats,
                       int occupiedCount,
                       boolean canRemoveBot,
                       boolean canAddBot,
                       boolean canStartGame,
                       @Nullable Component startDisabledReason,
                       int mouseX,
                       int mouseY,
                       boolean blockHover) {
        this.canRemoveBot = canRemoveBot;
        this.canAddBot = canAddBot;
        this.canStartGame = canStartGame;
        this.startDisabledReason = startDisabledReason;

        computeLayout(geo);
        List<CardGameDescriptor> games = GameCatalogRegistry.all();
        if (games.isEmpty()) {
            return;
        }
        int selIdx = Mth.clamp(selectedCatalogIndex, 0, games.size() - 1);
        int maxOffset = Math.max(0, games.size() - VISIBLE_CARDS);
        carouselOffset = Mth.clamp(carouselOffset, 0, maxOffset);

        // Panel backdrop & double ornate gold frame
        graphics.fill(px + 3, py + 4, px + pw + 3, py + ph + 4, 0x77000000);
        graphics.fill(px, py, px + pw, py + ph, BG_PANEL);
        // Subtle recessed inner sheen along top of panel
        graphics.fill(px + 3, py + 3, px + pw - 3, py + 12, 0x1AFFFFFF);
        drawOrnateFrame(graphics, px, py, pw, ph, GOLD, 0xFF7D5D24);

        // 1. Top Game Showcase Cards
        if (games.size() > VISIBLE_CARDS) {
            boolean hoverL = !blockHover && carouselOffset > 0 && isIn(mouseX, mouseY, leftArrowX, arrowY, arrowW, arrowH);
            boolean hoverR = !blockHover && carouselOffset < maxOffset && isIn(mouseX, mouseY, rightArrowX, arrowY, arrowW, arrowH);
            drawArrowButton(graphics, font, leftArrowX, arrowY, arrowW, arrowH, "<", carouselOffset > 0, hoverL);
            drawArrowButton(graphics, font, rightArrowX, arrowY, arrowW, arrowH, ">", carouselOffset < maxOffset, hoverR);
        }

        for (int i = 0; i < VISIBLE_CARDS; i++) {
            int gameIdx = carouselOffset + i;
            if (gameIdx >= games.size()) {
                break;
            }
            CardGameDescriptor game = games.get(gameIdx);
            int cx = cardsStartX + i * (cardW + cardGap);
            boolean selected = (gameIdx == selIdx);
            int infoX = cx + cardW - 13;
            int infoY = showcaseY + 3;
            boolean hoverInfo = !blockHover && isIn(mouseX, mouseY, infoX, infoY, 10, 10);
            boolean hoverCard = !blockHover && !hoverInfo && isIn(mouseX, mouseY, cx, showcaseY, cardW, cardH);

            int bg = selected ? BG_CARD_SELECTED : (hoverCard ? BG_CARD_HOVER : BG_CARD);
            graphics.fill(cx + 1, showcaseY + 2, cx + cardW + 1, showcaseY + cardH + 2, 0x44000000);
            graphics.fill(cx, showcaseY, cx + cardW, showcaseY + cardH, bg);
            if (selected) {
                graphics.fill(cx + 3, showcaseY + 3, cx + cardW - 3, showcaseY + 14, 0x26F2D27A);
                drawOrnateFrame(graphics, cx, showcaseY, cardW, cardH, GOLD_BRIGHT, GOLD);
            } else {
                drawThinBorder(graphics, cx, showcaseY, cardW, cardH, hoverCard ? GOLD_BRIGHT : GOLD_DIM);
                if (hoverCard) {
                    graphics.fill(cx + 1, showcaseY + 1, cx + cardW - 1, showcaseY + 2, 0x55F2D27A);
                }
            }

            // Title at top
            String titleStr = clip(font, Component.translatable(game.titleKey()).getString(), cardW - 22);
            int titleCol = selected ? 0xFFFFEC9E : (game.playable() ? 0xFFEFEBD6 : 0xFFC5D0C3);
            graphics.drawCenteredString(font, titleStr, cx + cardW / 2 - 4, showcaseY + 5, titleCol);

            // Pixel-art icon centered
            int iconSize = cardH >= 74 ? 32 : 24;
            int iconX = cx + (cardW - iconSize) / 2;
            int iconY = showcaseY + 15 + Math.max(0, (cardH - 34 - iconSize) / 2);
            RenderSystem.enableBlend();
            if (!game.playable()) {
                RenderSystem.setShaderColor(0.88F, 0.90F, 0.88F, 0.90F);
            }
            graphics.blit(game.iconTexture(), iconX, iconY, iconSize, iconSize, 0, 0, 32, 32, 32, 32);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();

            // Bottom players range badge (or "Soon" pill above/beside)
            Component rangeComp = Component.translatable(game.playersRangeKey());
            int bw = Math.min(cardW - 8, font.width(rangeComp) + 10);
            int bx = cx + (cardW - bw) / 2;
            int by = showcaseY + cardH - 14;
            graphics.fill(bx, by, bx + bw, by + 10, 0xCC071A0F);
            drawThinBorder(graphics, bx, by, bw, 10, selected ? GOLD : GOLD_DIM);
            graphics.drawCenteredString(font, rangeComp, cx + cardW / 2, by + 1, 0xFFDCEAD8);

            if (!game.playable()) {
                Component soon = Component.translatable("gui.durakmod.lobby.soon");
                int sw = font.width(soon) + 6;
                int sx = cx + (cardW - sw) / 2;
                int sy = by - 11;
                graphics.fill(sx, sy, sx + sw, sy + 9, 0xDD4E2E14);
                drawThinBorder(graphics, sx, sy, sw, 9, GOLD);
                graphics.drawCenteredString(font, soon, cx + cardW / 2, sy + 1, 0xFFFFE599);
            }

            // Top-right 'i' info button
            graphics.fill(infoX, infoY, infoX + 10, infoY + 10, hoverInfo ? 0xFF8C6622 : 0xCC123320);
            drawThinBorder(graphics, infoX, infoY, 10, 10, hoverInfo ? GOLD_BRIGHT : GOLD);
            graphics.drawCenteredString(font, "i", infoX + 5, infoY + 1, hoverInfo ? 0xFFFFFFFF : 0xFFFFE8A0);
        }

        // 2. Middle Short Description Strip (recessed backplate)
        graphics.fill(px + 6, descY, px + pw - 6, descY + descH, 0x7706180E);
        drawThinBorder(graphics, px + 6, descY, pw - 12, descH, 0x55CFA24A);
        CardGameDescriptor selectedGame = games.get(selIdx);
        Component shortDesc = Component.translatable(selectedGame.shortDescriptionKey());
        List<FormattedCharSequence> descLines = font.split(shortDesc, pw - 22);
        int maxLines = Math.min(2, descLines.size());
        int descTextY = descY + (descH - maxLines * 9) / 2 + 1;
        for (int i = 0; i < maxLines; i++) {
            graphics.drawCenteredString(font, descLines.get(i), geo.centerX, descTextY + i * 9, 0xFFF0F4E8);
        }

        // 3. Bottom-Left: Settings column (recessed backplate + scrollable)
        graphics.fill(settingsX - 2, colsY - 1, settingsX + settingsW + 2, colsY + colsH + 1, 0x5506180E);
        drawThinBorder(graphics, settingsX - 2, colsY - 1, settingsW + 4, colsH + 2, 0x44CFA24A);
        graphics.fill(settingsX - 1, colsY, settingsX + settingsW + 1, colsY + 11, 0x660B2A19);
        graphics.drawCenteredString(font, Component.translatable("gui.durakmod.lobby.settings"),
                settingsX + settingsW / 2, colsY + 2, 0xFFFFEC9E);
        int contentH = settings.size() * (SETTING_ROW_H + SETTING_ROW_GAP) - SETTING_ROW_GAP;
        settingsMaxScrollY = Math.max(0, contentH - settingsListH);
        settingsScrollY = Mth.clamp(settingsScrollY, 0, settingsMaxScrollY);

        int btnW = settingsMaxScrollY > 0 ? settingsW - 5 : settingsW;
        graphics.enableScissor(settingsX, settingsListY, settingsX + settingsW, settingsListY + settingsListH);
        int ry = settingsListY - settingsScrollY;
        for (SettingDisplayItem item : settings) {
            boolean hovered = !blockHover && item.active()
                    && isIn(mouseX, mouseY, settingsX, ry, btnW, SETTING_ROW_H)
                    && isIn(mouseX, mouseY, settingsX, settingsListY, settingsW, settingsListH);
            Component clipped = Component.literal(clip(font, item.label().getString(), btnW - 8));
            drawOakButton(graphics, font, settingsX, ry, btnW, SETTING_ROW_H, clipped, item.active(), hovered);
            ry += SETTING_ROW_H + SETTING_ROW_GAP;
        }
        graphics.disableScissor();

        if (settingsMaxScrollY > 0) {
            int trackX = settingsX + settingsW - 3;
            graphics.fill(trackX, settingsListY, trackX + 2, settingsListY + settingsListH, 0x55000000);
            int thumbH = Math.max(12, Math.round(settingsListH * (settingsListH / (float) Math.max(1, contentH))));
            int thumbY = settingsListY + Math.round((settingsListH - thumbH) * (settingsScrollY / (float) settingsMaxScrollY));
            graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, GOLD);
        }

        // 4. Bottom-Right: 2x3 numbered seat grid + bot buttons (recessed backplate)
        graphics.fill(seatsX - 2, colsY - 1, seatsX + seatsW + 2, colsY + colsH + 1, 0x5506180E);
        drawThinBorder(graphics, seatsX - 2, colsY - 1, seatsW + 4, colsH + 2, 0x44CFA24A);
        graphics.fill(seatsX - 1, colsY, seatsX + seatsW + 1, colsY + 11, 0x660B2A19);
        Component seatsHeader = Component.translatable("gui.durakmod.lobby.seats_header", occupiedCount, 6);
        graphics.drawCenteredString(font, seatsHeader, seatsX + seatsW / 2, colsY + 2, 0xFFFFEC9E);

        for (int i = 0; i < 6; i++) {
            int col = i % 2;
            int row = i / 2;
            int sx = seatsX + col * (slotW + slotGap);
            int sy = seatsGridY + row * (slotH + slotGap);
            SeatDisplayEntry entry = i < seats.size() ? seats.get(i) : new SeatDisplayEntry(i + 1, null, "", false, false);

            graphics.fill(sx, sy, sx + slotW, sy + slotH, BG_SLOT);
            drawThinBorder(graphics, sx, sy, slotW, slotH, entry.isViewer() ? 0xFF66E088 : (entry.uuid() != null ? 0x88CFA24A : 0x446A8573));

            String label;
            int color;
            if (entry.uuid() == null) {
                label = (i + 1) + ". " + Component.translatable("gui.durakmod.lobby.empty_slot").getString();
                color = 0xFF7B8E82;
            } else if (entry.bot()) {
                label = (i + 1) + ". " + entry.name() + " [" + Component.translatable("gui.durakmod.role.bot").getString() + "]";
                color = 0xFFBCE6FF;
            } else {
                label = (i + 1) + ". " + entry.name();
                color = entry.isViewer() ? 0xFF98FB98 : 0xFFFFFFFF;
            }
            label = clip(font, label, slotW - 6);
            graphics.drawString(font, label, sx + 4, sy + (slotH - 8) / 2, color, false);
        }

        boolean hoverRem = !blockHover && canRemoveBot && isIn(mouseX, mouseY, seatsX, botBtnY, botBtnW, botBtnH);
        boolean hoverAdd = !blockHover && canAddBot && isIn(mouseX, mouseY, seatsX + botBtnW + 4, botBtnY, botBtnW, botBtnH);
        drawOakButton(graphics, font, seatsX, botBtnY, botBtnW, botBtnH,
                Component.translatable("gui.durakmod.button.remove_bot"), canRemoveBot, hoverRem);
        drawOakButton(graphics, font, seatsX + botBtnW + 4, botBtnY, botBtnW, botBtnH,
                Component.translatable("gui.durakmod.button.add_bot"), canAddBot, hoverAdd);

        // 5. Footer: Full-width Emerald Start Game button
        boolean hoverStart = !blockHover && canStartGame && isIn(mouseX, mouseY, startX, startY, startW, startH);
        drawEmeraldButton(graphics, font, startX, startY, startW, startH,
                Component.translatable("gui.durakmod.button.start_game"), canStartGame, hoverStart);
    }

    public void renderTooltips(GuiGraphics graphics, Font font, TableGeometry geo, int mouseX, int mouseY) {
        computeLayout(geo);
        List<CardGameDescriptor> games = GameCatalogRegistry.all();
        for (int i = 0; i < VISIBLE_CARDS; i++) {
            int gameIdx = carouselOffset + i;
            if (gameIdx >= games.size()) break;
            int cx = cardsStartX + i * (cardW + cardGap);
            int infoX = cx + cardW - 13;
            int infoY = showcaseY + 3;
            if (isIn(mouseX, mouseY, infoX, infoY, 10, 10)) {
                graphics.renderTooltip(font, Component.translatable("gui.durakmod.lobby.rules_tooltip"), mouseX, mouseY);
                return;
            }
        }
        if (!canStartGame && startDisabledReason != null && isIn(mouseX, mouseY, startX, startY, startW, startH)) {
            graphics.renderTooltip(font, startDisabledReason, mouseX, mouseY);
        }
    }

    public boolean mouseClicked(TableGeometry geo, double mouseX, double mouseY, int button, Callbacks callbacks) {
        if (button != 0) {
            return false;
        }
        computeLayout(geo);
        List<CardGameDescriptor> games = GameCatalogRegistry.all();
        int maxOffset = Math.max(0, games.size() - VISIBLE_CARDS);

        // Carousel arrows
        if (games.size() > VISIBLE_CARDS) {
            if (carouselOffset > 0 && isIn(mouseX, mouseY, leftArrowX, arrowY, arrowW, arrowH)) {
                carouselOffset--;
                return true;
            }
            if (carouselOffset < maxOffset && isIn(mouseX, mouseY, rightArrowX, arrowY, arrowW, arrowH)) {
                carouselOffset++;
                return true;
            }
        }

        // Game cards: check 'i' info button BEFORE card body!
        for (int i = 0; i < VISIBLE_CARDS; i++) {
            int gameIdx = carouselOffset + i;
            if (gameIdx >= games.size()) break;
            int cx = cardsStartX + i * (cardW + cardGap);
            int infoX = cx + cardW - 13;
            int infoY = showcaseY + 3;
            if (isIn(mouseX, mouseY, infoX, infoY, 10, 10)) {
                callbacks.onOpenInfo(games.get(gameIdx));
                return true;
            }
            if (isIn(mouseX, mouseY, cx, showcaseY, cardW, cardH)) {
                callbacks.onSelectGame(gameIdx);
                settingsScrollY = 0;
                return true;
            }
        }

        // Bot buttons
        if (canRemoveBot && isIn(mouseX, mouseY, seatsX, botBtnY, botBtnW, botBtnH)) {
            callbacks.onRemoveBot();
            return true;
        }
        if (canAddBot && isIn(mouseX, mouseY, seatsX + botBtnW + 4, botBtnY, botBtnW, botBtnH)) {
            callbacks.onAddBot();
            return true;
        }

        // Start Game button
        if (canStartGame && isIn(mouseX, mouseY, startX, startY, startW, startH)) {
            callbacks.onStartGame();
            return true;
        }

        return isIn(mouseX, mouseY, px, py, pw, ph);
    }

    public boolean handleSettingsClick(TableGeometry geo, double mouseX, double mouseY,
                                       List<SettingDisplayItem> settings, Callbacks callbacks) {
        computeLayout(geo);
        if (!isIn(mouseX, mouseY, settingsX, settingsListY, settingsW, settingsListH)) {
            return false;
        }
        int btnW = settingsMaxScrollY > 0 ? settingsW - 5 : settingsW;
        int ry = settingsListY - settingsScrollY;
        for (SettingDisplayItem item : settings) {
            if (item.active() && isIn(mouseX, mouseY, settingsX, ry, btnW, SETTING_ROW_H)) {
                callbacks.onSettingClicked(item.id());
                return true;
            }
            ry += SETTING_ROW_H + SETTING_ROW_GAP;
        }
        return false;
    }

    public boolean mouseScrolled(TableGeometry geo, double mouseX, double mouseY, double scrollY) {
        computeLayout(geo);
        if (settingsMaxScrollY > 0 && isIn(mouseX, mouseY, settingsX, settingsListY, settingsW, settingsListH)) {
            settingsScrollY = Mth.clamp(settingsScrollY - (int) Math.round(scrollY * 12.0), 0, settingsMaxScrollY);
            return true;
        }
        return false;
    }

    // ---- Shared ornate pixel-art drawing helpers ----

    static void drawThinBorder(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    static void drawOrnateFrame(GuiGraphics g, int x, int y, int w, int h, int outerGold, int innerGold) {
        drawThinBorder(g, x, y, w, h, outerGold);
        drawThinBorder(g, x + 2, y + 2, w - 4, h - 4, innerGold);
        // Decorative pixel-art golden corner brackets
        int c = GOLD_BRIGHT;
        // Top-left
        g.fill(x + 1, y + 1, x + 5, y + 2, c);
        g.fill(x + 1, y + 1, x + 2, y + 5, c);
        // Top-right
        g.fill(x + w - 5, y + 1, x + w - 1, y + 2, c);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 5, c);
        // Bottom-left
        g.fill(x + 1, y + h - 2, x + 5, y + h - 1, c);
        g.fill(x + 1, y + h - 5, x + 2, y + h - 1, c);
        // Bottom-right
        g.fill(x + w - 5, y + h - 2, x + w - 1, y + h - 1, c);
        g.fill(x + w - 2, y + h - 5, x + w - 1, y + h - 1, c);
    }

    static void drawOakButton(GuiGraphics g, Font font, int x, int y, int w, int h, Component label, boolean active, boolean hover) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x44000000);
        int bg = !active ? 0xFF2D1E13 : (hover ? 0xFF774B27 : 0xFF5A371C);
        int brd = !active ? 0xFF4D3E2F : (hover ? GOLD_BRIGHT : GOLD);
        g.fill(x, y, x + w, y + h, brd);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        if (active) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x2FFFFFFF);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x33000000);
        }
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, active ? 0xFFFFF2CF : 0xFF8C7E69);
    }

    private static void drawEmeraldButton(GuiGraphics g, Font font, int x, int y, int w, int h, Component label, boolean active, boolean hover) {
        g.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x55000000);
        int bg = !active ? 0xFF153020 : (hover ? 0xFF247542 : 0xFF1A5730);
        int brd = !active ? 0xFF3E5947 : (hover ? GOLD_BRIGHT : GOLD);
        g.fill(x, y, x + w, y + h, brd);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        if (active) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x33FFFFFF);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x44000000);
        }
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, active ? 0xFFEFFFF2 : 0xFF728C7A);
    }

    private static void drawArrowButton(GuiGraphics g, Font font, int x, int y, int w, int h, String txt, boolean active, boolean hover) {
        int bg = !active ? 0x8810261A : (hover ? 0xDD6C4724 : 0xCC3F2916);
        int brd = !active ? 0x556E5E3E : (hover ? GOLD_BRIGHT : GOLD);
        g.fill(x, y, x + w, y + h, brd);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        g.drawCenteredString(font, txt, x + w / 2, y + (h - 8) / 2, active ? 0xFFFFE599 : 0xFF6B6559);
    }

    private static String clip(Font font, String text, int maxW) {
        if (font.width(text) <= maxW) {
            return text;
        }
        int ellW = font.width("...");
        if (maxW <= ellW + 4) {
            return text;
        }
        return font.plainSubstrByWidth(text, maxW - ellW) + "...";
    }

    private static boolean isIn(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
