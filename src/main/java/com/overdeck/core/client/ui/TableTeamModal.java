package com.overdeck.core.client.ui;

import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.network.payload.TableTeamActionC2SPayload;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamColorPalette;
import com.overdeck.core.team.TeamDefinition;
import com.overdeck.core.team.TeamRuleProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Shared, game-agnostic lobby Team Setup Modal supporting 2-3 teams, custom team names,
 * full 8-color swatch palette, Drag & Drop player sorting, 1-click left/right arrows,
 * random shuffle, and auto-balance.
 */
public final class TableTeamModal {
    private static final int MAX_TEAMS = 3;

    private final BlockPos tablePos;
    private final Consumer<TableTeamActionC2SPayload> actionSender;
    private final Runnable onOpeningModal;

    private boolean open = false;
    private final EditBox[] nameInputs = new EditBox[MAX_TEAMS];
    private final String[] lastSyncedNames = new String[]{"", "", ""};

    // Trigger pill in lobby (placed cleanly below the top-left betting pill)
    private int pillX = 10;
    private int pillY = 32;
    private int pillW = 148;
    private int pillH = 20;
    private boolean pillVisible = false;

    // Modal bounds
    private int mx, my, mw, mh;
    private int closeX, closeY, closeSize = 14;
    private int shuffleX, shuffleY, shuffleW, shuffleH = 18;
    private int balanceX, balanceY, balanceW, balanceH = 18;
    private int doneX, doneY, doneW, doneH = 18;

    private final List<ColumnRect> columnRects = new ArrayList<>();
    private final List<SwatchRect> swatchRects = new ArrayList<>();
    private final List<CardRect> cardRects = new ArrayList<>();
    private final List<ArrowRect> arrowRects = new ArrayList<>();

    // Drag & Drop state
    @Nullable
    private UUID draggingPlayerUuid;
    private String draggingPlayerLabel = "";
    private double dragMouseX, dragMouseY;

    private record ColumnRect(int teamIndex, int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private record SwatchRect(int teamIndex, int colorIndex, int x, int y, int size) {
        boolean contains(double px, double py) {
            return px >= x && px < x + size && py >= y && py < y + size;
        }
    }

    private record CardRect(UUID playerUuid, String label, int teamIndex, int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private record ArrowRect(UUID playerUuid, int targetTeamIndex, int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    public TableTeamModal(BlockPos tablePos,
                          Consumer<TableTeamActionC2SPayload> actionSender,
                          Runnable onOpeningModal) {
        this.tablePos = tablePos;
        this.actionSender = actionSender;
        this.onOpeningModal = onOpeningModal;
    }

    public void init(Font font) {
        for (int i = 0; i < MAX_TEAMS; i++) {
            EditBox box = new EditBox(font, 0, 0, 120, 14, Component.empty());
            box.setMaxLength(TeamDefinition.MAX_NAME_LENGTH);
            box.setVisible(false);
            box.setFocused(false);
            nameInputs[i] = box;
        }
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        if (!open) return;
        commitAllEditedNames();
        open = false;
        draggingPlayerUuid = null;
        for (EditBox box : nameInputs) {
            if (box != null) {
                box.setVisible(false);
                box.setFocused(false);
            }
        }
    }

    public boolean isMouseOverTrigger(double mouseX, double mouseY) {
        return pillVisible && mouseX >= pillX && mouseX < pillX + pillW && mouseY >= pillY && mouseY < pillY + pillH;
    }

    public void renderLobbyTrigger(GuiGraphics graphics,
                                   Font font,
                                   @Nullable TableGameSnapshot gameSnap,
                                   TableTeamSnapshot teamSnap,
                                   int mouseX,
                                   int mouseY) {
        if (gameSnap == null || !gameSnap.isLobby() || teamSnap == null || !teamSnap.isEnabled()) {
            pillVisible = false;
            if (open) close();
            return;
        }
        pillVisible = true;
        TeamRuleProfile prof = teamSnap.profile();
        Component label = teamSnap.balanced()
                ? Component.translatable("gui.overdeck.team.pill_ok", prof.teamCount(), prof.playersPerTeam())
                : Component.translatable("gui.overdeck.team.pill_unbalanced");
        pillW = Math.max(124, font.width(label) + 32);

        boolean hover = isMouseOverTrigger(mouseX, mouseY);
        int bg = teamSnap.balanced()
                ? (hover ? 0xEE1E4A30 : 0xDD153823)
                : (hover ? 0xEE6E341B : 0xDD522412);
        int border = teamSnap.balanced() ? TableGeometry.GOLD_TRIM : 0xFFFF8855;

        graphics.fill(pillX, pillY, pillX + pillW, pillY + pillH, bg);
        graphics.renderOutline(pillX, pillY, pillW, pillH, border);

        // Two/three tiny colored team dots on the left
        int dotX = pillX + 6;
        for (int i = 0; i < Math.min(3, teamSnap.teams().size()); i++) {
            int col = TeamColorPalette.byIndex(teamSnap.teams().get(i).colorIndex()).accentArgb();
            graphics.fill(dotX + i * 6, pillY + 7, dotX + i * 6 + 5, pillY + 13, col);
        }
        graphics.drawString(font, label, pillX + 26, pillY + 6,
                teamSnap.balanced() ? 0xFFF7E29C : 0xFFFFC099, false);
    }

    public void renderModal(GuiGraphics graphics,
                            Font font,
                            TableGeometry geo,
                            TableTeamSnapshot teamSnap,
                            int mouseX,
                            int mouseY,
                            float partialTick) {
        if (!open || teamSnap == null || !teamSnap.isEnabled()) {
            return;
        }
        dragMouseX = mouseX;
        dragMouseY = mouseY;

        TeamRuleProfile prof = teamSnap.profile();
        int teamCount = prof.teamCount();

        mw = Math.min(teamCount == 3 ? 450 : 396, geo.screenW - 24);
        mh = Math.min(242, geo.screenH - 28);
        mx = geo.centerX - mw / 2;
        my = geo.centerY - mh / 2;

        // Dim backdrop
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x88000000);
        // Main modal frame
        graphics.fill(mx + 3, my + 4, mx + mw + 3, my + mh + 4, 0x88000000);
        graphics.fillGradient(mx, my, mx + mw, my + mh, 0xF2103621, 0xF6081B10);
        graphics.renderOutline(mx, my, mw, mh, TableGeometry.GOLD_TRIM);

        // Header
        graphics.fill(mx + 1, my + 1, mx + mw - 1, my + 22, 0x66061A0E);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.team.modal_title", prof.playersPerTeam()),
                geo.centerX, my + 7, 0xFFFFEC9E);

        // Close button [×]
        closeX = mx + mw - closeSize - 5;
        closeY = my + 4;
        boolean hoverClose = mouseX >= closeX && mouseX < closeX + closeSize
                && mouseY >= closeY && mouseY < closeY + closeSize;
        graphics.fill(closeX, closeY, closeX + closeSize, closeY + closeSize,
                hoverClose ? 0xDD8C2424 : 0xAA3A1A1A);
        graphics.renderOutline(closeX, closeY, closeSize, closeSize, TableGeometry.GOLD_TRIM);
        graphics.drawCenteredString(font, Component.literal("×"), closeX + closeSize / 2, closeY + 3, 0xFFFFFFFF);

        // Columns area
        columnRects.clear();
        swatchRects.clear();
        cardRects.clear();
        arrowRects.clear();

        int pad = 10;
        int colGap = 8;
        int colsY = my + 28;
        int footerH = 40;
        int colsH = mh - 28 - footerH - 6;
        int colW = (mw - pad * 2 - colGap * (teamCount - 1)) / teamCount;

        UUID localUuid = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getUUID() : null;

        for (int t = 0; t < teamCount; t++) {
            int cx = mx + pad + t * (colW + colGap);
            ColumnRect colRect = new ColumnRect(t, cx, colsY, colW, colsH);
            columnRects.add(colRect);

            TeamDefinition def = teamSnap.teamDef(t);
            TeamColorPalette pal = TeamColorPalette.byIndex(def.colorIndex());

            // Collect members in this team
            List<UUID> members = new ArrayList<>();
            for (Map.Entry<UUID, Integer> e : teamSnap.teamByPlayer().entrySet()) {
                if (e.getValue() == t) {
                    members.add(e.getKey());
                }
            }
            boolean exactCount = members.size() == prof.playersPerTeam();
            boolean dropHighlight = draggingPlayerUuid != null && colRect.contains(mouseX, mouseY);

            graphics.fill(cx, colsY, cx + colW, colsY + colsH,
                    dropHighlight ? pal.tintArgb(0x55) : pal.tintArgb(0x28));
            graphics.renderOutline(cx, colsY, colW, colsH,
                    dropHighlight ? 0xFFFFEA8A : pal.accentArgb());

            // Team name EditBox
            EditBox box = nameInputs[t];
            if (box != null) {
                if (!box.isFocused() && !def.customName().equals(lastSyncedNames[t])) {
                    box.setValue(def.customName());
                    lastSyncedNames[t] = def.customName();
                }
                box.setVisible(true);
                box.setX(cx + 6);
                box.setY(colsY + 6);
                box.setWidth(colW - 40);
                box.setHeight(14);
                box.setHint(Component.translatable("gui.overdeck.team.default_name", t + 1));
                box.render(graphics, mouseX, mouseY, partialTick);
            }

            // Member count badge (e.g. "2/2")
            String countStr = members.size() + "/" + prof.playersPerTeam();
            int countCol = exactCount ? 0xFF66EE99 : 0xFFFF7A6B;
            graphics.drawString(font, countStr, cx + colW - font.width(countStr) - 6, colsY + 9, countCol, false);

            // Full 8-color swatch row
            int swY = colsY + 24;
            int swSize = 11;
            int swGap = Math.max(2, (colW - 12 - TeamColorPalette.count() * swSize) / (TeamColorPalette.count() - 1));
            for (int cIdx = 0; cIdx < TeamColorPalette.count(); cIdx++) {
                int sx = cx + 6 + cIdx * (swSize + swGap);
                swatchRects.add(new SwatchRect(t, cIdx, sx, swY, swSize));
                int swCol = TeamColorPalette.byIndex(cIdx).accentArgb();
                boolean selected = (cIdx == def.colorIndex());
                boolean hoverSw = mouseX >= sx && mouseX < sx + swSize && mouseY >= swY && mouseY < swY + swSize;
                graphics.fill(sx, swY, sx + swSize, swY + swSize, swCol);
                graphics.renderOutline(sx, swY, swSize, swSize,
                        selected ? 0xFFFFFFFF : (hoverSw ? 0xFFFFEA8A : 0xFF161616));
            }

            // Player cards inside this column
            int cardY = colsY + 41;
            int cardH = 22;
            int cardGap = 4;
            for (UUID uid : members) {
                if (cardY + cardH > colsY + colsH - 4) break;
                String displayName = resolvePlayerName(uid, localUuid);
                int cardX = cx + 6;
                int cardW = colW - 12;
                boolean isDragged = uid.equals(draggingPlayerUuid);
                boolean hoverCard = !isDragged && draggingPlayerUuid == null
                        && mouseX >= cardX && mouseX < cardX + cardW
                        && mouseY >= cardY && mouseY < cardY + cardH;

                cardRects.add(new CardRect(uid, displayName, t, cardX, cardY, cardW, cardH));

                int cardBg = isDragged ? 0x5512261B : (hoverCard ? 0xEE1E4D33 : 0xDD0E2218);
                graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, cardBg);
                graphics.renderOutline(cardX, cardY, cardW, cardH,
                        hoverCard ? 0xFFFFEA8A : pal.tintArgb(0xBB));

                // Drag handle grip "::" + player name
                graphics.drawString(font, "⋮⋮", cardX + 4, cardY + 7, 0xFF8AA896, false);
                int arrowReserve = teamCount == 2 ? 20 : 38;
                String clipped = clip(font, displayName, cardW - 18 - arrowReserve);
                graphics.drawString(font, clipped, cardX + 14, cardY + 7,
                        uid.equals(localUuid) ? 0xFF98FB98 : 0xFFEFF8F2, false);

                // 1-click arrow buttons on the right side of the card
                int btnH = 14;
                int btnY = cardY + 4;
                int btnW = 14;
                if (t < teamCount - 1) {
                    int rx = cardX + cardW - btnW - 4;
                    arrowRects.add(new ArrowRect(uid, t + 1, rx, btnY, btnW, btnH));
                    boolean hArr = mouseX >= rx && mouseX < rx + btnW && mouseY >= btnY && mouseY < btnY + btnH;
                    graphics.fill(rx, btnY, rx + btnW, btnY + btnH, hArr ? 0xEE2C6B46 : 0xBB163324);
                    graphics.renderOutline(rx, btnY, btnW, btnH, hArr ? 0xFFFFEA8A : TableGeometry.GOLD_TRIM);
                    graphics.drawCenteredString(font, Component.literal("→"), rx + btnW / 2, btnY + 3, 0xFFFFFFFF);
                }
                if (t > 0) {
                    int lx = cardX + cardW - (t < teamCount - 1 ? btnW * 2 + 7 : btnW + 4);
                    arrowRects.add(new ArrowRect(uid, t - 1, lx, btnY, btnW, btnH));
                    boolean hArr = mouseX >= lx && mouseX < lx + btnW && mouseY >= btnY && mouseY < btnY + btnH;
                    graphics.fill(lx, btnY, lx + btnW, btnY + btnH, hArr ? 0xEE2C6B46 : 0xBB163324);
                    graphics.renderOutline(lx, btnY, btnW, btnH, hArr ? 0xFFFFEA8A : TableGeometry.GOLD_TRIM);
                    graphics.drawCenteredString(font, Component.literal("←"), lx + btnW / 2, btnY + 3, 0xFFFFFFFF);
                }

                cardY += cardH + cardGap;
            }
        }

        // Hide unused EditBoxes for 2-team games
        for (int t = teamCount; t < MAX_TEAMS; t++) {
            if (nameInputs[t] != null) {
                nameInputs[t].setVisible(false);
                nameInputs[t].setFocused(false);
            }
        }

        // Footer: status hint + Shuffle / Auto-Balance / Done buttons
        int statusY = my + mh - 36;
        Component statusComp = teamSnap.balanced()
                ? Component.translatable("gui.overdeck.team.status_balanced")
                : Component.translatable("gui.overdeck.team.status_unbalanced", prof.playersPerTeam());
        graphics.drawCenteredString(font, statusComp, geo.centerX, statusY,
                teamSnap.balanced() ? 0xFF77E6A0 : 0xFFFF9070);

        int btnY = my + mh - 23;
        shuffleW = 92;
        balanceW = 96;
        doneW = 76;
        int totalBtnW = shuffleW + balanceW + doneW + 12;
        shuffleX = geo.centerX - totalBtnW / 2;
        shuffleY = btnY;
        balanceX = shuffleX + shuffleW + 6;
        balanceY = btnY;
        doneX = balanceX + balanceW + 6;
        doneY = btnY;

        drawFooterButton(graphics, font, shuffleX, shuffleY, shuffleW, shuffleH,
                Component.translatable("gui.overdeck.team.shuffle"), true, 0xFF1F3E4F, mouseX, mouseY);
        drawFooterButton(graphics, font, balanceX, balanceY, balanceW, balanceH,
                Component.translatable("gui.overdeck.team.auto_balance"), !teamSnap.balanced(),
                teamSnap.balanced() ? 0xFF28342E : 0xFF1F6B3E, mouseX, mouseY);
        drawFooterButton(graphics, font, doneX, doneY, doneW, doneH,
                Component.translatable("gui.overdeck.team.done"), true, 0xFF5A451E, mouseX, mouseY);

        // Floating dragged card preview under cursor
        if (draggingPlayerUuid != null) {
            int gw = 118;
            int gh = 20;
            int gx = (int) dragMouseX - gw / 2;
            int gy = (int) dragMouseY - gh / 2;
            graphics.fill(gx + 2, gy + 2, gx + gw + 2, gy + gh + 2, 0x88000000);
            graphics.fill(gx, gy, gx + gw, gy + gh, 0xEE1E5236);
            graphics.renderOutline(gx, gy, gw, gh, 0xFFFFEA8A);
            graphics.drawCenteredString(font, clip(font, draggingPlayerLabel, gw - 10),
                    gx + gw / 2, gy + 6, 0xFFFFFFFF);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button,
                                @Nullable TableGameSnapshot gameSnap, TableTeamSnapshot teamSnap) {
        if (button != 0 || gameSnap == null || !gameSnap.isLobby() || teamSnap == null || !teamSnap.isEnabled()) {
            return false;
        }
        // Trigger pill click
        if (!open && isMouseOverTrigger(mouseX, mouseY)) {
            onOpeningModal.run();
            open = true;
            for (int i = 0; i < Math.min(MAX_TEAMS, teamSnap.teams().size()); i++) {
                String n = teamSnap.teams().get(i).customName();
                lastSyncedNames[i] = n;
                if (nameInputs[i] != null) {
                    nameInputs[i].setValue(n);
                }
            }
            playClick();
            return true;
        }
        if (!open) {
            return false;
        }

        // Click outside modal closes it
        if (mouseX < mx || mouseX >= mx + mw || mouseY < my || mouseY >= my + mh) {
            close();
            playClick();
            return true;
        }

        // Close [×] or Done
        if ((mouseX >= closeX && mouseX < closeX + closeSize && mouseY >= closeY && mouseY < closeY + closeSize)
                || (mouseX >= doneX && mouseX < doneX + doneW && mouseY >= doneY && mouseY < doneY + doneH)) {
            close();
            playClick();
            return true;
        }

        // EditBoxes
        boolean clickedAnyBox = false;
        for (int i = 0; i < Math.min(MAX_TEAMS, teamSnap.profile().teamCount()); i++) {
            EditBox box = nameInputs[i];
            if (box != null && box.isVisible() && box.mouseClicked(mouseX, mouseY, button)) {
                commitAllEditedNamesExcept(i);
                box.setFocused(true);
                clickedAnyBox = true;
            } else if (box != null && box.isFocused()) {
                commitNameFor(i);
                box.setFocused(false);
            }
        }
        if (clickedAnyBox) {
            return true;
        }

        // Color swatches
        for (SwatchRect sw : swatchRects) {
            if (sw.contains(mouseX, mouseY)) {
                actionSender.accept(TableTeamActionC2SPayload.setColor(tablePos, sw.teamIndex(), sw.colorIndex()));
                playClick();
                return true;
            }
        }

        // 1-click arrow buttons
        for (ArrowRect ar : arrowRects) {
            if (ar.contains(mouseX, mouseY)) {
                actionSender.accept(TableTeamActionC2SPayload.movePlayer(tablePos, ar.playerUuid(), ar.targetTeamIndex()));
                playClick();
                return true;
            }
        }

        // Footer buttons
        if (mouseX >= shuffleX && mouseX < shuffleX + shuffleW && mouseY >= shuffleY && mouseY < shuffleY + shuffleH) {
            actionSender.accept(TableTeamActionC2SPayload.shuffle(tablePos));
            playClick();
            return true;
        }
        if (!teamSnap.balanced()
                && mouseX >= balanceX && mouseX < balanceX + balanceW && mouseY >= balanceY && mouseY < balanceY + balanceH) {
            actionSender.accept(TableTeamActionC2SPayload.autoBalance(tablePos));
            playClick();
            return true;
        }

        // Begin Drag & Drop on a player card
        for (CardRect card : cardRects) {
            if (card.contains(mouseX, mouseY)) {
                draggingPlayerUuid = card.playerUuid();
                draggingPlayerLabel = card.label();
                dragMouseX = mouseX;
                dragMouseY = mouseY;
                playClick();
                return true;
            }
        }

        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (!open) return false;
        if (button == 0 && draggingPlayerUuid != null) {
            dragMouseX = mouseX;
            dragMouseY = mouseY;
            return true;
        }
        return true;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!open) return false;
        if (button == 0 && draggingPlayerUuid != null) {
            UUID dropped = draggingPlayerUuid;
            draggingPlayerUuid = null;
            for (ColumnRect col : columnRects) {
                if (col.contains(mouseX, mouseY)) {
                    actionSender.accept(TableTeamActionC2SPayload.movePlayer(tablePos, dropped, col.teamIndex()));
                    playClick();
                    break;
                }
            }
            return true;
        }
        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!open) return false;
        for (int i = 0; i < MAX_TEAMS; i++) {
            EditBox box = nameInputs[i];
            if (box != null && box.isVisible() && box.isFocused()) {
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    commitNameFor(i);
                    box.setFocused(false);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                    box.setValue(lastSyncedNames[i]);
                    box.setFocused(false);
                    return true;
                }
                box.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!open) return false;
        for (EditBox box : nameInputs) {
            if (box != null && box.isVisible() && box.isFocused()) {
                return box.charTyped(codePoint, modifiers);
            }
        }
        return false;
    }

    private void commitNameFor(int teamIdx) {
        if (teamIdx < 0 || teamIdx >= MAX_TEAMS || nameInputs[teamIdx] == null) return;
        String val = TeamDefinition.sanitizeName(nameInputs[teamIdx].getValue());
        if (!val.equals(lastSyncedNames[teamIdx])) {
            lastSyncedNames[teamIdx] = val;
            actionSender.accept(TableTeamActionC2SPayload.setName(tablePos, teamIdx, val));
        }
    }

    private void commitAllEditedNames() {
        for (int i = 0; i < MAX_TEAMS; i++) {
            commitNameFor(i);
        }
    }

    private void commitAllEditedNamesExcept(int skipIdx) {
        for (int i = 0; i < MAX_TEAMS; i++) {
            if (i != skipIdx) {
                commitNameFor(i);
            }
        }
    }

    private static void drawFooterButton(GuiGraphics graphics, Font font, int x, int y, int w, int h,
                                         Component text, boolean enabled, int baseColor, int mouseX, int mouseY) {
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

    private static String resolvePlayerName(UUID uid, @Nullable UUID localUuid) {
        if (uid.equals(localUuid)) {
            return Component.translatable("gui.overdeck.bet.you").getString();
        }
        if (BotIdentityRegistry.isBotUuid(uid)) {
            return BotNameLocalizer.localize(uid, "Bot");
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            var info = mc.getConnection().getPlayerInfo(uid);
            if (info != null && info.getProfile() != null) {
                return info.getProfile().getName();
            }
        }
        return uid.toString().substring(0, 8);
    }

    private static String clip(Font font, String text, int maxW) {
        if (font.width(text) <= maxW) return text;
        String ell = "…";
        int ew = font.width(ell);
        String s = text;
        while (!s.isEmpty() && font.width(s) + ew > maxW) {
            s = s.substring(0, s.length() - 1);
        }
        return s + ell;
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.15F, 0.55F));
    }
}
