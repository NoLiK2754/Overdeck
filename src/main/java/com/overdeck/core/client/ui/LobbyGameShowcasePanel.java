package com.overdeck.core.client.ui;

import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.team.TableTeamSnapshot;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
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
    private static final int SETTING_ROW_H = 17;
    private static final int SETTING_ROW_GAP = 3;

    public record SeatDisplayEntry(int slotNumber, @Nullable UUID uuid, String name, boolean bot, boolean isViewer) {
    }

    public record SettingDisplayItem(String id, Component label, boolean active) {
    }

    public record LobbyReadiness(
            boolean canStart,
            boolean tableReady,
            Component statusBanner,
            @Nullable Component startDisabledReason
    ) {
    }

    public static LobbyReadiness evaluateReadiness(
            @Nullable CardGameDescriptor selectedGame,
            int occupiedCount,
            int minPlayers,
            boolean exactPlayers,
            boolean gameAllowsStart,
            boolean spectatorMode,
            @Nullable TableBettingSnapshot bettingSnapshot,
            @Nullable TableTeamSnapshot teamSnapshot) {
        UUID localUuid = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getUUID() : null;

        Component statusBanner;
        Component tableBlockReason = null;
        boolean tableReady = false;

        if (selectedGame != null && !selectedGame.playable()) {
            statusBanner = Component.translatable("gui.overdeck.lobby.start_disabled_soon");
            tableBlockReason = statusBanner;
        } else if (exactPlayers ? (occupiedCount != minPlayers) : (occupiedCount < minPlayers)) {
            if (exactPlayers) {
                statusBanner = Component.translatable("gui.overdeck.status.lobby_need_exact_players", occupiedCount, minPlayers);
                tableBlockReason = Component.translatable("gui.overdeck.lobby.start_disabled_exact_players", minPlayers);
            } else {
                statusBanner = Component.translatable("gui.overdeck.status.lobby_need_players", occupiedCount, minPlayers);
                tableBlockReason = Component.translatable("gui.overdeck.lobby.start_disabled_players");
            }
        } else if (teamSnapshot != null && teamSnapshot.isEnabled() && !teamSnapshot.balanced()) {
            statusBanner = Component.translatable("gui.overdeck.status.lobby_balance_teams");
            tableBlockReason = statusBanner;
        } else if (bettingSnapshot != null && bettingSnapshot.config().enabled() && !bettingSnapshot.canStartMatch()) {
            if (bettingSnapshot.hasBankruptParticipant()) {
                statusBanner = Component.translatable("gui.overdeck.status.lobby_bet_bankrupt");
                tableBlockReason = Component.translatable("gui.overdeck.lobby.start_disabled_bet_bankrupt");
            } else if (!spectatorMode && localUuid != null && !bettingSnapshot.isHumanReady(localUuid)) {
                statusBanner = Component.translatable("gui.overdeck.status.lobby_bet_accept");
                tableBlockReason = statusBanner;
            } else {
                statusBanner = Component.translatable("gui.overdeck.status.lobby_bet_waiting");
                tableBlockReason = statusBanner;
            }
        } else {
            statusBanner = Component.translatable("gui.overdeck.status.lobby_ready");
            tableReady = true;
        }

        boolean canStart = !spectatorMode && gameAllowsStart && tableReady;
        Component disabledReason = null;
        if (spectatorMode) {
            disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_spectator");
        } else if (!canStart) {
            disabledReason = tableBlockReason != null
                    ? tableBlockReason
                    : Component.translatable("gui.overdeck.lobby.start_disabled_players");
        }
        return new LobbyReadiness(canStart, tableReady, statusBanner, disabledReason);
    }

    public interface Callbacks {
        void onSelectGame(int catalogIndex);

        void onOpenInfo(CardGameDescriptor game);

        void onSettingClicked(String settingId);

        void onRemoveBot();

        void onAddBot();

        void onStartGame();
    }

    private static int carouselOffset = 0;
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

    private boolean canRemoveBot, canAddBot, canStartGame, spectatorMode;
    private List<SettingDisplayItem> lastSettings = List.of();
    @Nullable
    private Component startDisabledReason;

    public static TableGeometry.RectHitBox computePanelBounds(TableGeometry geo) {
        int safeTop = 36;
        int safeBottom = Math.max(safeTop + 170, geo.bottomMusicY - 4);
        int availH = safeBottom - safeTop;

        int panelW = Mth.clamp(geo.screenW - 32, 300, 440);
        int panelH = Mth.clamp(availH, 196, 286);
        int panelX = geo.centerX - panelW / 2;
        int panelY = safeTop + Math.max(0, (availH - panelH) / 2);
        return new TableGeometry.RectHitBox(panelX, panelY, panelW, panelH);
    }

    private void computeLayout(TableGeometry geo) {
        TableGeometry.RectHitBox bounds = computePanelBounds(geo);
        pw = bounds.w();
        ph = bounds.h();
        px = bounds.x();
        py = bounds.y();

        int pad = 9;
        int innerW = pw - pad * 2;
        boolean compact = ph < 224;

        // Top section: 3 vertical game cards
        showcaseY = py + 8;
        cardGap = 7;
        int arrowReserve = GameCatalogRegistry.all().size() > VISIBLE_CARDS ? 16 : 0;
        cardW = (innerW - arrowReserve * 2 - cardGap * (VISIBLE_CARDS - 1)) / VISIBLE_CARDS;

        // Footer: full-width Start Game button
        startH = compact ? 18 : 20;
        startW = innerW;
        startX = px + pad;
        startY = py + ph - startH - 6;

        // Middle section: short description strip
        descH = compact ? 17 : 20;

        // Reserve enough height in bottom section so ALL 4 settings fit with ZERO clipping
        int minColsH = 4 * SETTING_ROW_H + 3 * SETTING_ROW_GAP + 18;
        int maxCardH = ph - (8 + 5 + descH + 5 + minColsH + 6 + startH + 6);
        cardH = Mth.clamp(maxCardH, 68, compact ? 92 : 114);
        cardsStartX = px + pad + arrowReserve;

        arrowW = 13;
        arrowH = 26;
        arrowY = showcaseY + (cardH - arrowH) / 2;
        leftArrowX = px + pad;
        rightArrowX = px + pw - pad - arrowW;

        descY = showcaseY + cardH + 5;

        // Bottom section: 2 columns (Settings left ~38%, Seats right ~62%)
        colsY = descY + descH + 5;
        colsH = Math.max(minColsH, startY - colsY - 6);

        settingsX = px + pad;
        settingsW = Math.round(innerW * 0.37F);
        settingsListY = colsY + 14;
        settingsListH = Math.max(4 * SETTING_ROW_H + 3 * SETTING_ROW_GAP, colsH - 17);

        seatsX = settingsX + settingsW + 8;
        seatsW = innerW - settingsW - 8;
        seatsGridY = colsY + 14;
        botBtnH = compact ? 16 : 17;
        botBtnY = colsY + colsH - botBtnH - 3;
        botBtnW = (seatsW - 5) / 2;

        slotGap = 3;
        slotW = (seatsW - slotGap) / 2;
        int availGridH = Math.max(42, botBtnY - seatsGridY - 5);
        slotH = Math.max(13, (availGridH - slotGap * 2) / 3);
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
                       LobbyReadiness readiness,
                       boolean spectatorMode,
                       int mouseX,
                       int mouseY,
                       boolean blockHover) {
        this.canRemoveBot = !spectatorMode && canRemoveBot;
        this.canAddBot = !spectatorMode && canAddBot;
        this.canStartGame = !spectatorMode && readiness != null && readiness.canStart();
        this.spectatorMode = spectatorMode;
        this.lastSettings = settings != null ? settings : List.of();
        this.startDisabledReason = readiness != null ? readiness.startDisabledReason() : null;

        computeLayout(geo);
        if (readiness != null && readiness.statusBanner() != null) {
            renderTopStatusBanner(graphics, font, geo, readiness.statusBanner(), readiness.tableReady());
        }
        List<CardGameDescriptor> games = GameCatalogRegistry.all();
        if (games.isEmpty()) {
            return;
        }
        int selIdx = Mth.clamp(selectedCatalogIndex, 0, games.size() - 1);
        int gameCount = games.size();
        boolean canCycle = gameCount > VISIBLE_CARDS;
        carouselOffset = canCycle ? Math.floorMod(carouselOffset, gameCount) : 0;

        if (spectatorMode) {
            Component banner = Component.translatable("gui.overdeck.lobby.spectator_banner");
            int bh = 14;
            int by = Math.max(4, py - bh - 3);
            graphics.fill(px + 2, by + 1, px + pw + 2, by + bh + 1, 0x77000000);
            graphics.fillGradient(px, by, px + pw, by + bh, 0xEE3B2B10, 0xEE221707);
            drawThinBorder(graphics, px, by, pw, bh, GOLD_BRIGHT);
            graphics.drawCenteredString(font, clip(font, banner.getString(), pw - 12), geo.centerX, by + 3, 0xFFFFEBA0);
        }

        // Panel backdrop with vertical deep-emerald gradient & ornate double gold frame
        graphics.fill(px + 3, py + 4, px + pw + 3, py + ph + 4, 0x88000000);
        graphics.fillGradient(px, py, px + pw, py + ph, 0xEE103621, 0xF4081B10);
        graphics.fill(px + 3, py + 3, px + pw - 3, py + 12, 0x1AFFFFFF);
        drawOrnateFrame(graphics, px, py, pw, ph, GOLD, 0xFF7D5D24);

        // 1. Top Game Showcase Cards
        if (canCycle) {
            boolean hoverL = !blockHover && isIn(mouseX, mouseY, leftArrowX, arrowY, arrowW, arrowH);
            boolean hoverR = !blockHover && isIn(mouseX, mouseY, rightArrowX, arrowY, arrowW, arrowH);
            drawArrowButton(graphics, font, leftArrowX, arrowY, arrowW, arrowH, "<", true, hoverL);
            drawArrowButton(graphics, font, rightArrowX, arrowY, arrowW, arrowH, ">", true, hoverR);
        }

        int visibleCount = Math.min(VISIBLE_CARDS, gameCount);
        for (int i = 0; i < visibleCount; i++) {
            int gameIdx = canCycle ? Math.floorMod(carouselOffset + i, gameCount) : i;
            CardGameDescriptor game = games.get(gameIdx);
            int cx = cardsStartX + i * (cardW + cardGap);
            boolean selected = (gameIdx == selIdx);
            int infoX = cx + cardW - 15;
            int infoY = showcaseY + 3;
            boolean hoverInfo = !blockHover && isIn(mouseX, mouseY, infoX, infoY, 12, 12);
            boolean hoverCard = !blockHover && !hoverInfo && isIn(mouseX, mouseY, cx, showcaseY, cardW, cardH);

            int bgTop = selected ? 0xEE1F5A38 : (hoverCard ? 0xEE1B4D30 : 0xDD133A24);
            int bgBot = selected ? 0xEE0F2E1C : (hoverCard ? 0xEE0D2818 : 0xDD0A2013);
            graphics.fill(cx + 1, showcaseY + 2, cx + cardW + 1, showcaseY + cardH + 2, 0x55000000);
            graphics.fillGradient(cx, showcaseY, cx + cardW, showcaseY + cardH, bgTop, bgBot);
            if (selected) {
                graphics.fillGradient(cx + 4, showcaseY + 16, cx + cardW - 4, showcaseY + cardH - 16, 0x22F2D27A, 0x05F2D27A);
                drawOrnateFrame(graphics, cx, showcaseY, cardW, cardH, GOLD_BRIGHT, GOLD);
            } else {
                drawThinBorder(graphics, cx, showcaseY, cardW, cardH, hoverCard ? GOLD_BRIGHT : GOLD_DIM);
                if (hoverCard) {
                    graphics.fill(cx + 1, showcaseY + 1, cx + cardW - 1, showcaseY + 2, 0x66F2D27A);
                }
            }

            // Title at top
            String titleStr = clip(font, Component.translatable(game.titleKey()).getString(), cardW - (game.playable() ? 22 : 42));
            int titleCol = selected ? 0xFFFFEC9E : (game.playable() ? 0xFFEFEBD6 : 0xFFC5D0C3);
            graphics.drawCenteredString(font, titleStr, cx + cardW / 2 - (game.playable() ? 4 : 0), showcaseY + 5, titleCol);

            // Crisp native 64x64 pixel-art icon (snaps to 1:1 64px when space allows to prevent compression)
            int maxIconH = Math.max(36, cardH - 32);
            int maxIconW = Math.max(36, cardW - 10);
            int maxFit = Math.min(maxIconH, maxIconW);
            int iconSize = maxFit >= 64 ? 64 : Mth.clamp(maxFit, 36, 64);
            int iconX = cx + (cardW - iconSize) / 2;
            int iconY = showcaseY + 16 + Math.max(0, (cardH - 32 - iconSize) / 2);
            RenderSystem.enableBlend();
            if (!game.playable()) {
                RenderSystem.setShaderColor(0.90F, 0.92F, 0.90F, 0.92F);
            }
            graphics.blit(game.iconTexture(), iconX, iconY, iconSize, iconSize, 0, 0, 64, 64, 64, 64);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();

            // Bottom players range badge (cleanly separated from top-left 'Soon' pill)
            Component rangeComp = Component.translatable(game.playersRangeKey());
            int bw = Math.min(cardW - 10, font.width(rangeComp) + 12);
            int bx = cx + (cardW - bw) / 2;
            int by = showcaseY + cardH - 15;
            graphics.fill(bx, by, bx + bw, by + 11, 0xDD06160D);
            drawThinBorder(graphics, bx, by, bw, 11, selected ? GOLD : GOLD_DIM);
            graphics.drawCenteredString(font, rangeComp, cx + cardW / 2, by + 2, 0xFFDCEAD8);

            if (!game.playable()) {
                Component soon = Component.translatable("gui.overdeck.lobby.soon");
                int sw = font.width(soon) + 8;
                int sx = cx + 3;
                int sy = showcaseY + 3;
                graphics.fillGradient(sx, sy, sx + sw, sy + 11, 0xEE73431C, 0xEE4A280E);
                drawThinBorder(graphics, sx, sy, sw, 11, GOLD_BRIGHT);
                graphics.drawCenteredString(font, soon, sx + sw / 2, sy + 2, 0xFFFFEBAA);
            }

            // Top-right beveled 'i' info button (12x12)
            graphics.fillGradient(infoX, infoY, infoX + 12, infoY + 12,
                    hoverInfo ? 0xFFA6782B : 0xEE5E431B, hoverInfo ? 0xFF6B4A16 : 0xEE35240D);
            drawThinBorder(graphics, infoX, infoY, 12, 12, hoverInfo ? GOLD_BRIGHT : GOLD);
            graphics.drawCenteredString(font, "i", infoX + 6, infoY + 2, hoverInfo ? 0xFFFFFFFF : 0xFFFFECB0);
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
        graphics.drawCenteredString(font, Component.translatable("gui.overdeck.lobby.settings"),
                settingsX + settingsW / 2, colsY + 2, 0xFFFFEC9E);
        int contentH = settings.size() * (SETTING_ROW_H + SETTING_ROW_GAP) - SETTING_ROW_GAP;
        settingsMaxScrollY = Math.max(0, contentH - settingsListH);
        settingsScrollY = Mth.clamp(settingsScrollY, 0, settingsMaxScrollY);

        int btnW = settingsMaxScrollY > 0 ? settingsW - 5 : settingsW;
        TableScreen.enableScaledScissor(graphics, settingsX, settingsListY, settingsX + settingsW, settingsListY + settingsListH);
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
        Component seatsHeader = Component.translatable("gui.overdeck.lobby.seats_header", occupiedCount, 6);
        graphics.drawCenteredString(font, seatsHeader, seatsX + seatsW / 2, colsY + 2, 0xFFFFEC9E);

        List<SeatDisplayEntry> packedSeats = packSeatsVisually(seats);
        for (int i = 0; i < 6; i++) {
            int col = i % 2;
            int row = i / 2;
            int sx = seatsX + col * (slotW + slotGap);
            int sy = seatsGridY + row * (slotH + slotGap);
            SeatDisplayEntry entry = packedSeats.get(i);

            graphics.fill(sx, sy, sx + slotW, sy + slotH, BG_SLOT);
            drawThinBorder(graphics, sx, sy, slotW, slotH, entry.isViewer() ? 0xFF66E088 : (entry.uuid() != null ? 0x88CFA24A : 0x446A8573));

            String label;
            int color;
            if (entry.uuid() == null) {
                label = (i + 1) + ". " + Component.translatable("gui.overdeck.lobby.empty_slot").getString();
                color = 0xFF7B8E82;
            } else if (entry.bot()) {
                String localizedName = BotNameLocalizer.localize(entry.uuid(), entry.name());
                label = (i + 1) + ". " + localizedName + " [" + Component.translatable("gui.overdeck.role.bot").getString() + "]";
                color = 0xFFBCE6FF;
            } else {
                label = (i + 1) + ". " + entry.name();
                color = entry.isViewer() ? 0xFF98FB98 : 0xFFFFFFFF;
            }
            int textOffset = 4;
            if (entry.uuid() != null) {
                drawMiniAvatarIcon(graphics, sx + 4, sy + (slotH - 8) / 2, entry.bot());
                textOffset = 14;
            }
            label = clip(font, label, slotW - textOffset - 3);
            graphics.drawString(font, label, sx + textOffset, sy + (slotH - 8) / 2, color, false);
        }

        boolean hoverRem = !blockHover && canRemoveBot && isIn(mouseX, mouseY, seatsX, botBtnY, botBtnW, botBtnH);
        boolean hoverAdd = !blockHover && canAddBot && isIn(mouseX, mouseY, seatsX + botBtnW + 4, botBtnY, botBtnW, botBtnH);
        drawOakButton(graphics, font, seatsX, botBtnY, botBtnW, botBtnH,
                Component.translatable("gui.overdeck.button.remove_bot"), canRemoveBot, hoverRem);
        drawOakButton(graphics, font, seatsX + botBtnW + 4, botBtnY, botBtnW, botBtnH,
                Component.translatable("gui.overdeck.button.add_bot"), canAddBot, hoverAdd);

        // 5. Footer: Full-width Emerald Start Game button
        boolean hoverStart = !blockHover && this.canStartGame && isIn(mouseX, mouseY, startX, startY, startW, startH);
        drawEmeraldButton(graphics, font, startX, startY, startW, startH,
                Component.translatable("gui.overdeck.button.start_game"), this.canStartGame, hoverStart);
    }

    private static void renderTopStatusBanner(GuiGraphics graphics, Font font, TableGeometry geo,
                                              Component statusComp, boolean ready) {
        int barW = Math.min(geo.screenW - 24, Math.max(190, font.width(statusComp) + 28));
        int barX = geo.centerX - barW / 2;
        int barY = 8;
        int barH = 18;
        int bgColor = ready ? 0xCC0C2A19 : 0xCC2A1F0C;
        int borderColor = ready ? GOLD : GOLD_BRIGHT;
        int textColor = ready ? 0xFFFFEBA0 : 0xFFFFDF8E;
        graphics.fill(barX, barY, barX + barW, barY + barH, bgColor);
        graphics.renderOutline(barX, barY, barW, barH, borderColor);
        graphics.drawCenteredString(font, statusComp, geo.centerX, barY + 5, textColor);
    }

    /**
     * Purely visual compaction for the 2x3 lobby seat grid: packs occupied seats sequentially
     * into slots 1..6 (humans first, then bots in stable identity order) without affecting
     * real 3D chair assignments around the table.
     */
    private static List<SeatDisplayEntry> packSeatsVisually(List<SeatDisplayEntry> seats) {
        List<SeatDisplayEntry> humans = new ArrayList<>(6);
        List<SeatDisplayEntry> bots = new ArrayList<>(6);
        if (seats != null) {
            for (SeatDisplayEntry e : seats) {
                if (e == null || e.uuid() == null) {
                    continue;
                }
                if (e.bot()) {
                    bots.add(e);
                } else {
                    humans.add(e);
                }
            }
        }
        bots.sort(Comparator.comparingInt(e -> {
            int idx = BotIdentityRegistry.getLobbyBotIndex(e.uuid());
            return idx >= 0 ? idx : Integer.MAX_VALUE;
        }));
        List<SeatDisplayEntry> packed = new ArrayList<>(6);
        int slotNum = 1;
        for (SeatDisplayEntry h : humans) {
            if (slotNum > 6) break;
            packed.add(new SeatDisplayEntry(slotNum++, h.uuid(), h.name(), false, h.isViewer()));
        }
        for (SeatDisplayEntry b : bots) {
            if (slotNum > 6) break;
            packed.add(new SeatDisplayEntry(slotNum++, b.uuid(), b.name(), true, b.isViewer()));
        }
        while (packed.size() < 6) {
            packed.add(new SeatDisplayEntry(slotNum++, null, "", false, false));
        }
        return packed;
    }

    public void renderTooltips(GuiGraphics graphics, Font font, TableGeometry geo, int mouseX, int mouseY) {
        computeLayout(geo);
        List<CardGameDescriptor> games = GameCatalogRegistry.all();
        int gameCount = games.size();
        boolean canCycle = gameCount > VISIBLE_CARDS;
        int visibleCount = Math.min(VISIBLE_CARDS, gameCount);
        for (int i = 0; i < visibleCount; i++) {
            int gameIdx = canCycle ? Math.floorMod(carouselOffset + i, gameCount) : i;
            int cx = cardsStartX + i * (cardW + cardGap);
            int infoX = cx + cardW - 15;
            int infoY = showcaseY + 3;
            if (isIn(mouseX, mouseY, infoX, infoY, 12, 12)) {
                graphics.renderTooltip(font, Component.translatable("gui.overdeck.lobby.rules_tooltip"), mouseX, mouseY);
                return;
            }
        }
        if (spectatorMode) {
            Component specTip = Component.translatable("gui.overdeck.lobby.spectator_only_tooltip");
            if (isIn(mouseX, mouseY, settingsX, settingsListY, settingsW, settingsListH)) {
                int btnW = settingsMaxScrollY > 0 ? settingsW - 5 : settingsW;
                int ry = settingsListY - settingsScrollY;
                for (int i = 0; i < lastSettings.size(); i++) {
                    if (isIn(mouseX, mouseY, settingsX, ry, btnW, SETTING_ROW_H)) {
                        graphics.renderTooltip(font, specTip, mouseX, mouseY);
                        return;
                    }
                    ry += SETTING_ROW_H + SETTING_ROW_GAP;
                }
            }
            if (isIn(mouseX, mouseY, seatsX, botBtnY, botBtnW, botBtnH)
                    || isIn(mouseX, mouseY, seatsX + botBtnW + 4, botBtnY, botBtnW, botBtnH)) {
                graphics.renderTooltip(font, specTip, mouseX, mouseY);
                return;
            }
            if (isIn(mouseX, mouseY, startX, startY, startW, startH)) {
                graphics.renderTooltip(font, startDisabledReason != null ? startDisabledReason : specTip, mouseX, mouseY);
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
        int gameCount = games.size();
        boolean canCycle = gameCount > VISIBLE_CARDS;
        carouselOffset = canCycle ? Math.floorMod(carouselOffset, gameCount) : 0;

        // Cyclic ("Pac-Man") carousel arrows
        if (canCycle) {
            if (isIn(mouseX, mouseY, leftArrowX, arrowY, arrowW, arrowH)) {
                carouselOffset = Math.floorMod(carouselOffset - 1, gameCount);
                return true;
            }
            if (isIn(mouseX, mouseY, rightArrowX, arrowY, arrowW, arrowH)) {
                carouselOffset = Math.floorMod(carouselOffset + 1, gameCount);
                return true;
            }
        }

        // Game cards: check 'i' info button BEFORE card body!
        int visibleCount = Math.min(VISIBLE_CARDS, gameCount);
        for (int i = 0; i < visibleCount; i++) {
            int gameIdx = canCycle ? Math.floorMod(carouselOffset + i, gameCount) : i;
            int cx = cardsStartX + i * (cardW + cardGap);
            int infoX = cx + cardW - 15;
            int infoY = showcaseY + 3;
            if (isIn(mouseX, mouseY, infoX, infoY, 12, 12)) {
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
        List<CardGameDescriptor> games = GameCatalogRegistry.all();
        if (games.size() > VISIBLE_CARDS && scrollY != 0.0
                && isIn(mouseX, mouseY, leftArrowX, showcaseY, (rightArrowX + arrowW) - leftArrowX, cardH)) {
            int step = scrollY > 0.0 ? -1 : 1;
            carouselOffset = Math.floorMod(carouselOffset + step, games.size());
            return true;
        }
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

    private static void drawMiniAvatarIcon(GuiGraphics g, int x, int y, boolean bot) {
        g.fill(x, y, x + 8, y + 8, 0xFF141816);
        if (bot) {
            g.fill(x + 1, y + 1, x + 7, y + 7, 0xFF4A7F91);
            g.fill(x + 2, y + 3, x + 4, y + 4, 0xFF9DF2FF);
            g.fill(x + 5, y + 3, x + 6, y + 4, 0xFF9DF2FF);
            g.fill(x + 2, y + 5, x + 6, y + 6, 0xFF284752);
        } else {
            g.fill(x + 1, y + 1, x + 7, y + 3, 0xFF4E3422);
            g.fill(x + 1, y + 3, x + 7, y + 7, 0xFFE3B892);
            g.fill(x + 2, y + 4, x + 3, y + 5, 0xFF2B3A6B);
            g.fill(x + 5, y + 4, x + 6, y + 5, 0xFF2B3A6B);
            g.fill(x + 3, y + 6, x + 5, y + 6, 0xFF9A6648);
        }
    }

    static void drawOakButton(GuiGraphics g, Font font, int x, int y, int w, int h, Component label, boolean active, boolean hover) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x55000000);
        int bgTop = !active ? 0xFF332317 : (hover ? 0xFF8A592E : 0xFF6B4221);
        int bgBot = !active ? 0xFF22160E : (hover ? 0xFF5D391B : 0xFF462A14);
        int brd = !active ? 0xFF4D3E2F : (hover ? GOLD_BRIGHT : GOLD);
        g.fill(x, y, x + w, y + h, brd);
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, bgTop, bgBot);
        if (active) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x3AFFFFFF);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x44000000);
        }
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, active ? 0xFFFFF4D6 : 0xFF8C7E69);
    }

    private static void drawEmeraldButton(GuiGraphics g, Font font, int x, int y, int w, int h, Component label, boolean active, boolean hover) {
        g.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x66000000);
        int bgTop = !active ? 0xFF1A3A26 : (hover ? 0xFF2E8E52 : 0xFF216D3C);
        int bgBot = !active ? 0xFF102418 : (hover ? 0xFF1B5B33 : 0xFF134324);
        int brd = !active ? 0xFF3E5947 : (hover ? GOLD_BRIGHT : GOLD);
        g.fill(x, y, x + w, y + h, brd);
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, bgTop, bgBot);
        if (active) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x40FFFFFF);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x50000000);
        }
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, active ? 0xFFF2FFF5 : 0xFF728C7A);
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
