package com.overdeck.games.kozel.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.overdeck.core.card.Card;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Clickable "Last Trick" button + overlay modal allowing players to inspect all 4 cards
 * from the most recently completed trick, who played each card, turn order, and who won it.
 */
final class KozelLastTrickModal {
    static final int BTN_X = 10;
    static final int BTN_Y = 60;
    static final int BTN_W = 58;
    static final int BTN_H = 22;

    private static final int MODAL_W = 316;
    private static final int MODAL_H = 158;

    private boolean open = false;

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    boolean isHoveringButton(double mouseX, double mouseY) {
        return mouseX >= BTN_X && mouseX <= BTN_X + BTN_W
                && mouseY >= BTN_Y && mouseY <= BTN_Y + BTN_H;
    }

    void renderButton(GuiGraphics graphics, Font font, KozelClientSnapshot snap, int mouseX, int mouseY) {
        if (snap.lastCompletedTrick().isEmpty()) {
            open = false;
            return;
        }
        boolean hovered = !open && isHoveringButton(mouseX, mouseY);
        graphics.fill(BTN_X + 1, BTN_Y + 2, BTN_X + BTN_W + 1, BTN_Y + BTN_H + 2, 0x66000000);
        graphics.fillGradient(BTN_X, BTN_Y, BTN_X + BTN_W, BTN_Y + BTN_H,
                hovered ? 0xEE245638 : 0xDD133322,
                hovered ? 0xEE143824 : 0xDD0B1E14);
        graphics.renderOutline(BTN_X, BTN_Y, BTN_W, BTN_H,
                (hovered || open) ? 0xFFF2D27A : 0xAA8C6D32);
        Component label = Component.translatable("gui.overdeck.kozel.last_trick.button");
        graphics.drawCenteredString(font, label, BTN_X + BTN_W / 2, BTN_Y + 7,
                hovered ? 0xFFFFF2B8 : 0xFFE6DEC6);
    }

    void renderButtonTooltip(GuiGraphics graphics, Font font, KozelClientSnapshot snap, int mouseX, int mouseY) {
        if (!open && !snap.lastCompletedTrick().isEmpty() && isHoveringButton(mouseX, mouseY)) {
            graphics.renderTooltip(font,
                    Component.translatable("gui.overdeck.kozel.last_trick.tooltip"),
                    mouseX, mouseY);
        }
    }

    void renderModal(GuiGraphics graphics, Font font, TableGeometry geo, KozelClientSnapshot snap, int mouseX, int mouseY) {
        if (!open || snap.lastCompletedTrick().isEmpty()) return;

        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x66000000);

        int modalW = Math.min(MODAL_W, geo.screenW - 20);
        int modalH = MODAL_H;
        int x = geo.centerX - modalW / 2;
        int y = geo.centerY - modalH / 2;

        graphics.fill(x + 3, y + 4, x + modalW + 3, y + modalH + 4, 0x88000000);
        graphics.fillGradient(x, y, x + modalW, y + modalH, 0xF0113420, 0xF5081B10);
        graphics.renderOutline(x, y, modalW, modalH, 0xFFCFA24A);

        // Close button
        int closeX = x + modalW - 18;
        int closeY = y + 6;
        boolean hoverClose = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
        graphics.fill(closeX, closeY, closeX + 12, closeY + 12, hoverClose ? 0xFFAA3B32 : 0x44000000);
        graphics.drawCenteredString(font, Component.literal("×"), closeX + 6, closeY + 2, 0xFFFFFFFF);

        // Title + winner summary (winner name styled in their team color)
        String winnerName = resolvePlayerName(snap, snap.lastTrickWinnerUuid());
        int winnerTeamCol = KozelTableView.resolvePlayerTeamTextColor(snap, snap.lastTrickWinnerUuid()) & 0x00FFFFFF;
        Component styledWinner = Component.literal(winnerName).withStyle(s -> s.withColor(winnerTeamCol));
        Component title = Component.translatable("gui.overdeck.kozel.last_trick.title", styledWinner, snap.lastTrickPoints());
        graphics.drawString(font, title, x + 10, y + 8, 0xFFFFEC9E, false);

        List<KozelClientSnapshot.TrickCardView> cards = snap.lastCompletedTrick();
        int count = cards.size();
        int cardW = 48;
        int cardH = 72;
        int slotW = (modalW - 20) / Math.max(1, count);
        int startX = x + 10;
        int cardY = y + 36;

        for (int i = 0; i < count; i++) {
            KozelClientSnapshot.TrickCardView tc = cards.get(i);
            int slotCx = startX + i * slotW + slotW / 2;
            int cx = slotCx - cardW / 2;
            boolean isWinner = Objects.equals(tc.playerUuid(), snap.lastTrickWinnerUuid());

            // Order header (#1 Lead / #2 / #3 / #4)
            Component orderComp = (i == 0)
                    ? Component.translatable("gui.overdeck.kozel.last_trick.lead")
                    : Component.literal("#" + (i + 1));
            graphics.drawCenteredString(font, orderComp, slotCx, y + 24,
                    i == 0 ? 0xFFF2D27A : 0xFFB8C6BE);

            // Winner golden glow frame
            if (isWinner) {
                graphics.fill(cx - 2, cardY - 2, cx + cardW + 2, cardY + cardH + 2, 0xCCF2C94C);
            }

            // Render actual card texture from active deck
            Card card = tc.card();
            RenderSystem.enableBlend();
            graphics.blit(CardRenderer.getCardTexture(card), cx, cardY, cardW, cardH, 0, 0, 128, 192, 128, 192);
            RenderSystem.disableBlend();

            // Owner name (wrapped up to 2 lines) in their custom team color
            String ownerName = resolvePlayerName(snap, tc.playerUuid());
            int nameColor = KozelTableView.resolvePlayerTeamTextColor(snap, tc.playerUuid());
            List<FormattedCharSequence> lines = font.split(Component.literal(ownerName), Math.max(40, slotW - 4));
            int ny = cardY + cardH + 5;
            for (int li = 0; li < Math.min(2, lines.size()); li++) {
                graphics.drawCenteredString(font, lines.get(li), slotCx, ny + li * 10, nameColor);
            }
            if (isWinner) {
                graphics.drawCenteredString(font,
                        Component.translatable("gui.overdeck.kozel.last_trick.winner_tag"),
                        slotCx, cardY + cardH + 27, 0xFFFFD866);
            }
        }
    }

    boolean mouseClicked(TableGeometry geo, KozelClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button != 0 || snap.lastCompletedTrick().isEmpty()) return false;
        if (!open) {
            if (isHoveringButton(mouseX, mouseY)) {
                open = true;
                return true;
            }
            return false;
        }
        int modalW = Math.min(MODAL_W, geo.screenW - 20);
        int x = geo.centerX - modalW / 2;
        int y = geo.centerY - MODAL_H / 2;
        int closeX = x + modalW - 18;
        int closeY = y + 6;
        if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
            open = false;
            return true;
        }
        if (mouseX < x || mouseX > x + modalW || mouseY < y || mouseY > y + MODAL_H) {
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

    private static String resolvePlayerName(KozelClientSnapshot snap, UUID uuid) {
        if (uuid == null) return "";
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            if (pv.uuid().equals(uuid)) {
                return BotNameLocalizer.localize(pv.uuid(), pv.name());
            }
        }
        return "";
    }

    private static int resolvePlayerTeam(KozelClientSnapshot snap, UUID uuid) {
        if (uuid == null) return 0;
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            if (pv.uuid().equals(uuid)) {
                return pv.teamIndex();
            }
        }
        return 0;
    }
}
