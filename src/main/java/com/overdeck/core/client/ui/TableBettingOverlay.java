package com.overdeck.core.client.ui;

import com.overdeck.core.betting.ChipDenomination;
import com.overdeck.core.betting.TableBettingConfig;
import com.overdeck.core.betting.TableBettingSettlement;
import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.client.render.TableChipsRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.network.payload.TableBettingActionC2SPayload;
import com.overdeck.core.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Shared 2D betting overlay hosted by {@link com.overdeck.core.client.TableScreen} for all games:
 * - Lobby trigger pill + collapsible betting configuration card (equal control for all seated humans)
 * - In-match compact pot / balance / live multiplier HUD pill
 * - Post-match settlement summary badge (+N / -N chips)
 */
public final class TableBettingOverlay {
    private static final ResourceLocation CHEST_GAME_ID =
            ResourceLocation.fromNamespaceAndPath("overdeck", "chest");
    private static final ResourceLocation KOZEL_GAME_ID =
            ResourceLocation.fromNamespaceAndPath("overdeck", "kozel");

    private final Consumer<TableBettingActionC2SPayload.ActionType> actionSender;
    private final Runnable onOpeningPanel;

    private boolean panelOpen = false;
    private final List<ClickZone> clickZones = new ArrayList<>();

    // Top-left trigger / HUD pill bounds
    private int pillX = 10;
    private int pillY = 8;
    private int pillW = 148;
    private int pillH = 20;

    // Quick-ready button next to pill when betting is ON in lobby
    private int quickReadyX = 162;
    private int quickReadyY = 8;
    private int quickReadyW = 112;
    private int quickReadyH = 20;
    private boolean quickReadyVisible = false;

    // Panel bounds when open
    private int panelX = 10;
    private int panelY = 32;
    private int panelW = 192;
    private int panelH = 160;

    private record ClickZone(int x, int y, int w, int h, TableBettingActionC2SPayload.ActionType action, boolean enabled) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public TableBettingOverlay(Consumer<TableBettingActionC2SPayload.ActionType> actionSender,
                               Runnable onOpeningPanel) {
        this.actionSender = actionSender;
        this.onOpeningPanel = onOpeningPanel;
    }

    public boolean isPanelOpen() {
        return panelOpen;
    }

    public void closePanel() {
        panelOpen = false;
    }

    public boolean isMouseOver(double mouseX, double mouseY, @Nullable TableGameSnapshot gameSnap, TableBettingSnapshot betSnap) {
        if (gameSnap == null) {
            return false;
        }
        boolean visiblePill = gameSnap.isLobby() || (betSnap != null && betSnap.config().enabled());
        if (visiblePill && mouseX >= pillX && mouseX < pillX + pillW && mouseY >= pillY && mouseY < pillY + pillH) {
            return true;
        }
        if (quickReadyVisible && mouseX >= quickReadyX && mouseX < quickReadyX + quickReadyW
                && mouseY >= quickReadyY && mouseY < quickReadyY + quickReadyH) {
            return true;
        }
        if (panelOpen && gameSnap.isLobby()
                && mouseX >= panelX && mouseX < panelX + panelW && mouseY >= panelY && mouseY < panelY + panelH) {
            return true;
        }
        return false;
    }

    public boolean isInMatchHudVisible(@Nullable TableGameSnapshot gameSnap, TableBettingSnapshot betSnap, boolean hideInMatchHud) {
        return gameSnap != null && !gameSnap.isLobby() && !hideInMatchHud && betSnap != null && betSnap.config().enabled();
    }

    public int computeInMatchPillY(ResourceLocation activeGameId, int extraTopOffset) {
        // In Kozel, top-left (y=10..82) is occupied by Score Notepad (10..56), [?] hint (10..30), and Last Trick (60..82)
        int baseY = KOZEL_GAME_ID.equals(activeGameId) ? 88 : 8;
        return baseY + Math.max(0, extraTopOffset);
    }

    public int getPillHeight() {
        return pillH;
    }

    public void renderHudAndTrigger(GuiGraphics graphics,
                                    Font font,
                                    @Nullable TableGameSnapshot gameSnap,
                                    TableBettingSnapshot betSnap,
                                    ResourceLocation activeGameId,
                                    boolean focusMode,
                                    int inMatchExtraTopOffset,
                                    boolean hideInMatchHud,
                                    int mouseX,
                                    int mouseY) {
        quickReadyVisible = false;
        if (gameSnap == null || betSnap == null) {
            panelOpen = false;
            return;
        }
        if (!gameSnap.isLobby()) {
            panelOpen = false;
        }
        if ((focusMode || hideInMatchHud) && !gameSnap.isLobby()) {
            return;
        }

        UUID localUuid = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getUUID() : null;
        TableBettingConfig cfg = betSnap.config();

        if (gameSnap.isLobby()) {
            pillX = 10;
            pillY = 8;
            renderLobbyTrigger(graphics, font, betSnap, localUuid, mouseX, mouseY);
        } else if (cfg.enabled()) {
            pillX = 8;
            pillY = computeInMatchPillY(activeGameId, inMatchExtraTopOffset);
            renderInMatchHud(graphics, font, gameSnap, betSnap, localUuid);
        }
    }

    public void renderPanelOverlay(GuiGraphics graphics,
                                   Font font,
                                   @Nullable TableGameSnapshot gameSnap,
                                   TableBettingSnapshot betSnap,
                                   ResourceLocation activeGameId,
                                   int mouseX,
                                   int mouseY) {
        clickZones.clear();
        if (!panelOpen || gameSnap == null || !gameSnap.isLobby() || betSnap == null) {
            return;
        }

        UUID localUuid = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getUUID() : null;
        TableBettingConfig cfg = betSnap.config();
        boolean isChest = CHEST_GAME_ID.equals(activeGameId);

        int y = panelY + 8;
        int rowH = 18;
        int gap = 4;

        // Calculate dynamic height
        int buttonRows = cfg.enabled() ? (isChest ? 4 : 3) : 1;
        int extraRows = cfg.enabled() ? 2 : 0; // reserve info + utility buttons row
        int playerRows = cfg.enabled() ? Math.min(6, betSnap.balancesByPlayer().size()) : 0;
        panelH = 16 + buttonRows * (rowH + gap)
                + (cfg.enabled() ? 14 + rowH + gap : 0)
                + (playerRows > 0 ? 12 + playerRows * 12 : 0)
                + (cfg.enabled() ? rowH + 6 : 0);

        // Panel background
        graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xEE0F2318);
        graphics.renderOutline(panelX, panelY, panelW, panelH, TableGeometry.GOLD_TRIM);

        int bx = panelX + 8;
        int bw = panelW - 16;

        // 1. Enable / Disable toggle
        Component toggleText = Component.translatable(
                cfg.enabled() ? "gui.overdeck.bet.enabled_on" : "gui.overdeck.bet.enabled_off");
        drawActionButton(graphics, font, bx, y, bw, rowH, toggleText,
                TableBettingActionC2SPayload.ActionType.TOGGLE_ENABLED,
                true, cfg.enabled() ? 0xFF1F6B3E : 0xFF2B3430, mouseX, mouseY);
        y += rowH + gap;

        if (!cfg.enabled()) {
            return;
        }

        // 2. Starting bank preset
        drawActionButton(graphics, font, bx, y, bw, rowH,
                Component.translatable("gui.overdeck.bet.starting_bank", cfg.startingBank()),
                TableBettingActionC2SPayload.ActionType.CYCLE_STARTING_BANK,
                true, 0xFF1F384A, mouseX, mouseY);
        y += rowH + gap;

        // 3. Ante preset
        drawActionButton(graphics, font, bx, y, bw, rowH,
                Component.translatable("gui.overdeck.bet.ante", cfg.ante()),
                TableBettingActionC2SPayload.ActionType.CYCLE_ANTE,
                true, 0xFF1F384A, mouseX, mouseY);
        y += rowH + gap;

        // 4. Separate Chest miss penalty option
        if (isChest) {
            Component missLabel = Component.translatable(
                    cfg.chestMissPenaltyEnabled()
                            ? "gui.overdeck.bet.chest_miss_on"
                            : "gui.overdeck.bet.chest_miss_off",
                    cfg.dynamicPenaltyAmount());
            drawActionButton(graphics, font, bx, y, bw, rowH, missLabel,
                    TableBettingActionC2SPayload.ActionType.TOGGLE_CHEST_MISS_PENALTY,
                    true, cfg.chestMissPenaltyEnabled() ? 0xFF5A3E1B : 0xFF2B3430, mouseX, mouseY);
            y += rowH + gap;
        }

        // Strict reserve info line
        graphics.drawString(font,
                Component.translatable("gui.overdeck.bet.strict_min", betSnap.requiredMinimum()),
                bx + 2, y + 2, 0xFFD9C78A, false);
        y += 14;

        // Player balances & ready states
        if (!betSnap.balancesByPlayer().isEmpty()) {
            graphics.drawString(font, Component.translatable("gui.overdeck.bet.stacks_header"),
                    bx + 2, y, 0xFF9AC4AA, false);
            y += 11;
            int shown = 0;
            for (Map.Entry<UUID, Integer> entry : betSnap.balancesByPlayer().entrySet()) {
                if (shown >= 6) break;
                UUID uid = entry.getKey();
                int bal = entry.getValue();
                boolean isBot = BotIdentityRegistry.isBotUuid(uid);
                boolean bankrupt = bal < betSnap.requiredMinimum();
                boolean ready = !bankrupt && (isBot || betSnap.isHumanReady(uid));

                String name = resolveShortName(uid, localUuid);
                String statusIcon = bankrupt ? "!" : (ready ? "✓" : "•");
                int statusColor = bankrupt ? 0xFFE85A5A : (ready ? 0xFF55E084 : 0xFFD9C78A);

                graphics.drawString(font, statusIcon, bx + 2, y, statusColor, false);
                graphics.drawString(font, name, bx + 12, y, uid.equals(localUuid) ? 0xFFFFFFFF : 0xFFCDE0D4, false);
                String balText = String.valueOf(bal);
                graphics.drawString(font, balText, bx + bw - font.width(balText) - 2, y,
                        bankrupt ? 0xFFE85A5A : 0xFFF3D578, false);
                y += 12;
                shown++;
            }
            y += 2;
        }

        // Ready / Accept Bet button for local human
        boolean localReady = betSnap.isHumanReady(localUuid);
        boolean localBankrupt = localUuid != null && betSnap.balanceFor(localUuid) < betSnap.requiredMinimum();
        Component readyText = Component.translatable(
                localBankrupt ? "gui.overdeck.bet.bankrupt"
                        : (localReady ? "gui.overdeck.bet.ready_yes" : "gui.overdeck.bet.ready_no"));
        drawActionButton(graphics, font, bx, y, bw, rowH, readyText,
                TableBettingActionC2SPayload.ActionType.TOGGLE_READY,
                !localBankrupt, localReady ? 0xFF1F6B3E : 0xFF7D5A1C, mouseX, mouseY);
        y += rowH + gap;

        // Bottom row: Refill Bankrupt + Reset All Banks
        int halfW = (bw - 4) / 2;
        drawActionButton(graphics, font, bx, y, halfW, rowH,
                Component.translatable("gui.overdeck.bet.refill"),
                TableBettingActionC2SPayload.ActionType.REFILL_BANKRUPT,
                betSnap.hasBankruptParticipant(), 0xFF2E5442, mouseX, mouseY);
        drawActionButton(graphics, font, bx + halfW + 4, y, bw - halfW - 4, rowH,
                Component.translatable("gui.overdeck.bet.reset_banks"),
                TableBettingActionC2SPayload.ActionType.RESET_ALL_BANKS,
                true, 0xFF4A2B2B, mouseX, mouseY);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button,
                                @Nullable TableGameSnapshot gameSnap, TableBettingSnapshot betSnap) {
        if (button != 0 || gameSnap == null || !gameSnap.isLobby() || betSnap == null) {
            return false;
        }
        // Toggle betting panel pill
        if (mouseX >= pillX && mouseX < pillX + pillW && mouseY >= pillY && mouseY < pillY + pillH) {
            if (!panelOpen) {
                onOpeningPanel.run();
                panelOpen = true;
            } else {
                panelOpen = false;
            }
            playClick();
            return true;
        }
        // Quick-ready button next to pill
        if (quickReadyVisible && mouseX >= quickReadyX && mouseX < quickReadyX + quickReadyW
                && mouseY >= quickReadyY && mouseY < quickReadyY + quickReadyH) {
            UUID localUuid = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getUUID() : null;
            if (localUuid != null && betSnap.balanceFor(localUuid) >= betSnap.requiredMinimum()) {
                actionSender.accept(TableBettingActionC2SPayload.ActionType.TOGGLE_READY);
                playClick();
            }
            return true;
        }
        // Panel buttons
        if (panelOpen) {
            for (ClickZone zone : clickZones) {
                if (zone.contains(mouseX, mouseY)) {
                    if (zone.enabled()) {
                        actionSender.accept(zone.action());
                        playClick();
                    }
                    return true;
                }
            }
            if (mouseX >= panelX && mouseX < panelX + panelW && mouseY >= panelY && mouseY < panelY + panelH) {
                return true;
            }
            // Click outside panel closes it cleanly
            panelOpen = false;
        }
        return false;
    }

    private void renderLobbyTrigger(GuiGraphics graphics, Font font, TableBettingSnapshot betSnap,
                                    @Nullable UUID localUuid, int mouseX, int mouseY) {
        TableBettingConfig cfg = betSnap.config();
        Component label = cfg.enabled()
                ? Component.translatable("gui.overdeck.bet.pill_on", cfg.ante(),
                localUuid != null ? betSnap.balanceFor(localUuid) : cfg.startingBank())
                : Component.translatable("gui.overdeck.bet.pill_off");
        pillW = Math.max(118, font.width(label) + 30);

        boolean hover = mouseX >= pillX && mouseX < pillX + pillW && mouseY >= pillY && mouseY < pillY + pillH;
        int bg = cfg.enabled() ? (hover ? 0xEE1E4A30 : 0xDD153823) : (hover ? 0xEE22312A : 0xCC15221B);
        graphics.fill(pillX, pillY, pillX + pillW, pillY + pillH, bg);
        graphics.renderOutline(pillX, pillY, pillW, pillH, cfg.enabled() ? TableGeometry.GOLD_TRIM : 0xFF5D7A68);

        ChipDenomination iconDenom = cfg.enabled() ? ChipDenomination.GOLD_500 : ChipDenomination.WHITE_1;
        graphics.blit(TableChipsRenderer.getChipTexture(iconDenom), pillX + 4, pillY + 3, 0, 0, 14, 14, 14, 14);
        graphics.drawString(font, label, pillX + 22, pillY + 6, cfg.enabled() ? 0xFFF7E29C : 0xFFD0DDD4, false);

        if (cfg.enabled()) {
            quickReadyVisible = true;
            quickReadyX = pillX + pillW + 5;
            quickReadyY = pillY;
            boolean localReady = betSnap.isHumanReady(localUuid);
            boolean localBankrupt = localUuid != null && betSnap.balanceFor(localUuid) < betSnap.requiredMinimum();
            Component readyLabel = Component.translatable(
                    localBankrupt ? "gui.overdeck.bet.bankrupt"
                            : (localReady ? "gui.overdeck.bet.ready_short_yes" : "gui.overdeck.bet.ready_short_no"));
            quickReadyW = Math.max(82, font.width(readyLabel) + 14);
            boolean qHover = mouseX >= quickReadyX && mouseX < quickReadyX + quickReadyW
                    && mouseY >= quickReadyY && mouseY < quickReadyY + quickReadyH;
            int qBg = localBankrupt ? 0xDD5A1F1F : (localReady ? (qHover ? 0xEE247846 : 0xDD1B5E36) : (qHover ? 0xEE966C20 : 0xDD785418));
            graphics.fill(quickReadyX, quickReadyY, quickReadyX + quickReadyW, quickReadyY + quickReadyH, qBg);
            graphics.renderOutline(quickReadyX, quickReadyY, quickReadyW, quickReadyH, TableGeometry.GOLD_TRIM);
            graphics.drawCenteredString(font, readyLabel, quickReadyX + quickReadyW / 2, quickReadyY + 6, 0xFFFFFFFF);
        }
    }

    private void renderInMatchHud(GuiGraphics graphics, Font font, TableGameSnapshot gameSnap,
                                  TableBettingSnapshot betSnap, @Nullable UUID localUuid) {
        int myBal = localUuid != null ? betSnap.balanceFor(localUuid) : 0;
        Component hudText = Component.translatable("gui.overdeck.bet.match_hud", betSnap.currentPot(), myBal);
        pillW = Math.max(132, font.width(hudText) + 28);

        graphics.fill(pillX, pillY, pillX + pillW, pillY + pillH, 0xDD102419);
        graphics.renderOutline(pillX, pillY, pillW, pillH, TableGeometry.GOLD_TRIM);
        graphics.blit(TableChipsRenderer.getChipTexture(ChipDenomination.GOLD_500),
                pillX + 4, pillY + 3, 0, 0, 14, 14, 14, 14);
        graphics.drawString(font, hudText, pillX + 22, pillY + 6, 0xFFF7E29C, false);

        // Live multiplier pill (e.g. "x2 Eggs" in Kozel)
        if (betSnap.activeMultiplier() > 1) {
            Component multLabel = betSnap.activeMultiplierReasonKey().isEmpty()
                    ? Component.literal("×" + betSnap.activeMultiplier())
                    : Component.translatable(betSnap.activeMultiplierReasonKey(), betSnap.activeMultiplier());
            int mx = pillX + pillW + 5;
            int mw = font.width(multLabel) + 12;
            graphics.fill(mx, pillY, mx + mw, pillY + pillH, 0xEE6E1B24);
            graphics.renderOutline(mx, pillY, mw, pillH, 0xFFF3C65F);
            graphics.drawCenteredString(font, multLabel, mx + mw / 2, pillY + 6, 0xFFFFE594);
        }

        // Post-match settlement summary toast right below the HUD pill
        TableBettingSettlement st = betSnap.lastSettlement();
        if (gameSnap.isFinished() && st != null && localUuid != null) {
            int delta = st.netDeltaFor(localUuid);
            Component resultLine;
            int color;
            if (st.draw()) {
                resultLine = Component.translatable("gui.overdeck.bet.result_draw");
                color = 0xFFF3D578;
            } else if (delta > 0) {
                resultLine = Component.translatable("gui.overdeck.bet.result_win", delta);
                color = 0xFF55E084;
            } else if (delta < 0) {
                resultLine = Component.translatable("gui.overdeck.bet.result_lose", Math.abs(delta));
                color = 0xFFFF6B6B;
            } else {
                resultLine = Component.translatable("gui.overdeck.bet.result_even");
                color = 0xFFD9E6DE;
            }
            int sy = pillY + pillH + 4;
            int sw = Math.max(132, font.width(resultLine) + 16);
            int sh = st.appliedMultiplier() > 1 ? 30 : 18;
            graphics.fill(pillX, sy, pillX + sw, sy + sh, 0xEE102419);
            graphics.renderOutline(pillX, sy, sw, sh, color);
            graphics.drawString(font, resultLine, pillX + 8, sy + 5, color, false);
            if (st.appliedMultiplier() > 1 && !st.multiplierReasonKey().isEmpty()) {
                Component multNote = Component.translatable(st.multiplierReasonKey(), st.appliedMultiplier());
                graphics.drawString(font, multNote, pillX + 8, sy + 17, 0xFFFFD875, false);
            }
        }
    }

    private void drawActionButton(GuiGraphics graphics, Font font, int x, int y, int w, int h,
                                  Component text, TableBettingActionC2SPayload.ActionType action,
                                  boolean enabled, int baseColor, int mouseX, int mouseY) {
        clickZones.add(new ClickZone(x, y, w, h, action, enabled));
        boolean hover = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int bg = !enabled ? 0xAA1F2422 : (hover ? brighten(baseColor) : baseColor);
        graphics.fill(x, y, x + w, y + h, bg);
        graphics.renderOutline(x, y, w, h, enabled ? TableGeometry.GOLD_TRIM : 0xFF47524C);
        graphics.drawCenteredString(font, text, x + w / 2, y + (h - 8) / 2, enabled ? 0xFFFFFFFF : 0xFF8A9690);
    }

    private static int brighten(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 22);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + 22);
        int b = Math.min(255, (argb & 0xFF) + 22);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static String resolveShortName(UUID uuid, @Nullable UUID localUuid) {
        if (uuid.equals(localUuid)) {
            return Component.translatable("gui.overdeck.bet.you").getString();
        }
        if (BotIdentityRegistry.isBotUuid(uuid)) {
            return BotNameLocalizer.localize(uuid, "Bot");
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            var info = mc.getConnection().getPlayerInfo(uuid);
            if (info != null && info.getProfile() != null) {
                String n = info.getProfile().getName();
                return n.length() > 12 ? n.substring(0, 12) : n;
            }
        }
        return uuid.toString().substring(0, 8);
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.15F, 0.55F));
    }
}
