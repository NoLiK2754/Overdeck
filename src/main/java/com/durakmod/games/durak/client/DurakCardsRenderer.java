package com.durakmod.games.durak.client;

import com.durakmod.core.card.Card;
import com.durakmod.core.client.render.CardRenderer;
import com.durakmod.core.client.render.TableGeometry;
import com.durakmod.games.durak.engine.DurakClientSnapshot;
import com.durakmod.games.durak.engine.DurakGamePhase;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Renders Durak's deck/trump/discard piles, center playfield slots, and arched player hand.
 */
final class DurakCardsRenderer {
    private final float[] handHoverLift = new float[Card.TOTAL_CARDS];
    private float deckHoverLift = 0.0F;

    @Nullable
    TableGeometry.RectHitBox drawDeckAndDiscard(GuiGraphics graphics,
                                                Font font,
                                                DurakTableLayout layout,
                                                DurakClientSnapshot snap,
                                                int mouseX,
                                                int mouseY,
                                                long nowNs) {
        TableGeometry geo = layout.geo;
        int cardW = geo.compactLayout ? 32 : 36;
        int cardH = geo.compactLayout ? 46 : 52;
        int deckX = layout.deckCenterX - cardW / 2;
        int deckY = layout.deckCenterY - cardH / 2;

        TableGeometry.RectHitBox deckHitBox = null;
        if (snap.deckCount() > 0 && snap.bottomTrumpCard() != null) {
            TableGeometry.RectHitBox hit = new TableGeometry.RectHitBox(deckX - 6, deckY - 6, cardW + 42, cardH + 12);
            deckHitBox = hit;

            boolean hoveringDeck = snap.canDrawFromDeck() && hit.contains(mouseX, mouseY);
            deckHoverLift = Mth.lerp(0.3F, deckHoverLift, hoveringDeck ? 4.0F : 0.0F);
            int lift = Math.round(deckHoverLift);

            CardRenderer.drawCardRotated90(graphics, snap.bottomTrumpCard(),
                    deckX + cardW / 2 + 15, deckY + cardH / 2 - (snap.deckCount() == 1 ? lift : 0), cardW, cardH);

            if (snap.deckCount() > 1) {
                int layers = Math.min(5, (snap.deckCount() + 3) / 4);
                for (int i = layers; i >= 2; i--) {
                    CardRenderer.drawCardBack(graphics, deckX - i, deckY - i, cardW, cardH);
                }
                CardRenderer.drawCardBack(graphics, deckX - 1, deckY - 1 - lift, cardW, cardH);
                if (snap.canDrawFromDeck()) {
                    float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 200_000_000.0);
                    int glow = TableGeometry.pulseColor(DurakTableLayout.COL_DRAW_BRIGHT, 0xFFFFFFFF, p);
                    CardRenderer.drawBorder(graphics, deckX - 1, deckY - 1 - lift, cardW, cardH, hoveringDeck ? 2 : 1, glow);
                }
            } else if (snap.canDrawFromDeck()) {
                float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 200_000_000.0);
                int glow = TableGeometry.pulseColor(DurakTableLayout.COL_DRAW_BRIGHT, 0xFFFFFFFF, p);
                CardRenderer.drawBorder(graphics, deckX + 15 - cardH / 2, deckY + cardH / 2 - cardW / 2 - lift,
                        cardH, cardW, hoveringDeck ? 2 : 1, glow);
            }
        } else {
            deckHoverLift = 0.0F;
            if (snap.trumpSuit() != null) {
                int boxX = layout.deckCenterX - 16;
                int boxY = layout.deckCenterY - 16;
                graphics.fill(boxX, boxY, boxX + 32, boxY + 32, 0xAA0C2415);
                CardRenderer.drawBorder(graphics, boxX, boxY, 32, 32, 1, TableGeometry.GOLD_TRIM);
                CardRenderer.drawSuitIcon(graphics, snap.trumpSuit(), boxX + 4, boxY + 4, 24);
            }
        }

        int infoY = deckY + cardH + 6;
        graphics.drawCenteredString(font, Component.translatable(getApproxDeckKey(snap.deckCount())).getString(),
                layout.deckCenterX, infoY, 0xFFE8E4CC);

        int discW = layout.discardCardW;
        int discH = layout.discardCardH;
        int dx = layout.discardCenterX - discW / 2;
        int dy = layout.discardTopY;

        graphics.fill(dx - 2, dy - 2, dx + discW + 2, dy + discH + 2, 0x44081B0F);
        CardRenderer.drawBorder(graphics, dx - 2, dy - 2, discW + 4, discH + 4, 1, 0x55CFA24A);

        if (snap.discardCount() > 0) {
            int layers = Math.min(5, (snap.discardCount() + 3) / 4);
            for (int i = layers; i >= 1; i--) {
                CardRenderer.drawCardBack(graphics, dx + i - 1, dy + i - 1, discW, discH);
            }
        }

        graphics.drawCenteredString(font, Component.translatable(getApproxDiscardKey(snap.discardCount())).getString(),
                layout.discardCenterX, dy + discH + 5, 0xFFD9E6C8);

        return deckHitBox;
    }

    private static String getApproxDeckKey(int count) {
        if (count <= 0) return "gui.durakmod.deck_empty";
        if (count == 1) return "gui.durakmod.deck_last";
        if (count <= 5) return "gui.durakmod.deck_very_low";
        if (count <= 12) return "gui.durakmod.deck_low";
        if (count <= 18) return "gui.durakmod.deck_half";
        return "gui.durakmod.deck_full";
    }

    private static String getApproxDiscardKey(int count) {
        if (count <= 0) return "gui.durakmod.discard_empty";
        if (count <= 6) return "gui.durakmod.discard_few";
        if (count <= 14) return "gui.durakmod.discard_medium";
        return "gui.durakmod.discard_many";
    }

    void drawCenterPlayfield(GuiGraphics graphics,
                             DurakTableLayout layout,
                             DurakAnimationController anim,
                             DurakClientSnapshot snap,
                             int selectedCardId,
                             int mouseX,
                             int mouseY,
                             long nowNs,
                             List<DurakTableLayout.SlotHitBox> outSlotHitBoxes,
                             List<float[]> outLastSlotPos) {
        outSlotHitBoxes.clear();
        outLastSlotPos.clear();
        List<DurakClientSnapshot.TableSlotView> slots = snap.tableSlots();
        if (slots.isEmpty()) {
            return;
        }

        int cardW = layout.geo.compactLayout ? 36 : 40;
        int cardH = layout.geo.compactLayout ? 52 : 58;
        int offsetDefX = 9;
        int offsetDefY = 11;

        List<float[]> centers = layout.computeSlotCoords(slots.size());
        outLastSlotPos.addAll(centers);

        boolean holdingCardToDefend = selectedCardId >= 0
                && snap.phase() == DurakGamePhase.DEFENDING
                && Objects.equals(snap.viewerUuid(), snap.defenderUuid());

        boolean bluffFlashActive = anim.isBluffFlashActive(nowNs);
        int bluffSlot = anim.getBluffCaughtSlot();

        for (int i = 0; i < slots.size(); i++) {
            float[] c = centers.get(i);
            int sx = Math.round(c[0] - cardW * 0.5F);
            int sy = Math.round(c[1] - cardH * 0.5F);
            DurakClientSnapshot.TableSlotView slot = slots.get(i);

            if (holdingCardToDefend && !slot.isDefended()) {
                boolean hovered = mouseX >= sx - 2 && mouseX < sx + cardW + 2 && mouseY >= sy - 2 && mouseY < sy + cardH + 2;
                if (hovered) {
                    CardRenderer.drawBorder(graphics, sx, sy, cardW, cardH, 1, 0xBBF2E6C8);
                }
            }

            if (!anim.isSlotAttackInFlight(i)) {
                CardRenderer.drawCard(graphics, slot.attackCard(), sx, sy, cardW, cardH);
            }

            if (slot.defenseCard() != null && !anim.isSlotDefenseInFlight(i)) {
                CardRenderer.drawCard(graphics, slot.defenseCard(), sx + offsetDefX, sy + offsetDefY, cardW, cardH);
            }

            if (bluffFlashActive && i == bluffSlot) {
                float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 90_000_000.0);
                int fillAlpha = Math.round(70 + 60 * p);
                graphics.fill(sx - 2, sy - 2, sx + cardW + 2, sy + cardH + 2, (fillAlpha << 24) | 0xFF2222);
                int borderCol = TableGeometry.pulseColor(0xFFFF2222, 0xFFFF9999, p);
                CardRenderer.drawBorder(graphics, sx - 1, sy - 1, cardW + 2, cardH + 2, 3, borderCol);
            }

            int hitW = slot.isDefended() ? (cardW + offsetDefX + 4) : (cardW + 4);
            int hitH = slot.isDefended() ? (cardH + offsetDefY + 4) : (cardH + 4);
            outSlotHitBoxes.add(new DurakTableLayout.SlotHitBox(sx - 2, sy - 2, hitW, hitH, i, slot.isDefended()));
        }
    }

    void drawPlayerHand(GuiGraphics graphics,
                        Font font,
                        DurakTableLayout layout,
                        DurakAnimationController anim,
                        DurakClientSnapshot snap,
                        int selectedCardId,
                        int mouseX,
                        int mouseY,
                        long nowNs,
                        List<DurakTableLayout.CardHitBox> outHandHitBoxes,
                        Map<Integer, float[]> outLastHandCardPos) {
        outHandHitBoxes.clear();
        TableGeometry geo = layout.geo;

        if (snap.phase().isInMatch() && !snap.spectator()) {
            DurakHudRenderer.drawMyRoleBanner(graphics, font, layout, snap, nowNs);
        }

        List<Card> hand = snap.myHand();
        if (hand.isEmpty()) {
            return;
        }

        int cardW = geo.compactLayout ? 40 : 44;
        int cardH = geo.compactLayout ? 58 : 64;
        int count = hand.size();
        int maxFanWidth = Math.max(120, Math.min(Math.round(geo.radiusX * 1.55F), 340));
        int spacing = count <= 1 ? 0 : Math.min(cardW + 4, Math.max(13, (maxFanWidth - cardW) / (count - 1)));

        int totalW = cardW + (count - 1) * spacing;
        int startX = geo.centerX - totalW / 2;
        int baseY = geo.centerY + geo.radiusY - cardH - 6;

        int hoveredIdx = -1;
        for (int i = count - 1; i >= 0; i--) {
            int cx = startX + i * spacing;
            float archOffset = layout.computeArchY(i, count);
            int cardId = hand.get(i).getId();
            int lift = Math.round(handHoverLift[cardId]);
            int cy = baseY + Math.round(archOffset) - lift;
            if (mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH) {
                hoveredIdx = i;
                break;
            }
        }

        for (int i = 0; i < count; i++) {
            Card card = hand.get(i);
            int cardId = card.getId();
            boolean isSelected = (cardId == selectedCardId);
            boolean isHovered = (i == hoveredIdx);

            float targetLift = isSelected ? 16.0F : (isHovered ? 10.0F : 0.0F);
            handHoverLift[cardId] = Mth.lerp(0.28F, handHoverLift[cardId], targetLift);

            int cx = startX + i * spacing;
            int cy = baseY + Math.round(layout.computeArchY(i, count)) - Math.round(handHoverLift[cardId]);

            outLastHandCardPos.put(cardId, new float[]{cx + cardW * 0.5F, cy + cardH * 0.5F});

            if (!anim.isHandCardInFlight(cardId)) {
                CardRenderer.drawCard(graphics, card, cx, cy, cardW, cardH, 1.0F);
                if (isSelected) {
                    CardRenderer.drawBorder(graphics, cx, cy, cardW, cardH, 2, 0xFFF2E6C8);
                }
            }

            outHandHitBoxes.add(new DurakTableLayout.CardHitBox(cx, cy, cardW, cardH, card));
        }
    }
}
