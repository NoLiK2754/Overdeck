package com.durakmod.client;

import com.durakmod.DurakMod;
import com.durakmod.game.Card;
import com.durakmod.game.EpoletRank;
import com.durakmod.game.Suit;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.Map;

/**
 * Renders playing cards, rotated cards (bottom trump & flight animations), card backs, suit emblems, and borders.
 */
public final class CardRenderer {
    public static final int TEX_WIDTH = 44;
    public static final int TEX_HEIGHT = 64;
    public static final int EMOTE_COUNT = 16;
    public static final int EMOTE_TEX_SIZE = 128;

    public static final ResourceLocation CARD_BACK =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/gui/card_back.png");

    private static final ResourceLocation[] CARD_TEXTURES = new ResourceLocation[Card.TOTAL_CARDS];
    private static final Map<Suit, ResourceLocation> SUIT_TEXTURES = new EnumMap<>(Suit.class);
    private static final ResourceLocation[] EMOTE_TEXTURES = new ResourceLocation[EMOTE_COUNT];
    private static final ResourceLocation[] EPOLET_TEXTURES = new ResourceLocation[EpoletRank.MAX_LEVEL];

    static {
        for (int id = 0; id < Card.TOTAL_CARDS; id++) {
            Card c = Card.fromId(id);
            CARD_TEXTURES[id] = ResourceLocation.fromNamespaceAndPath(
                    DurakMod.MOD_ID, "textures/gui/cards/" + c.getTextureName() + ".png");
        }
        for (Suit suit : Suit.values()) {
            SUIT_TEXTURES.put(suit, ResourceLocation.fromNamespaceAndPath(
                    DurakMod.MOD_ID, "textures/gui/suits/" + suit.getTextureKey() + ".png"));
        }
        for (int i = 0; i < EMOTE_COUNT; i++) {
            EMOTE_TEXTURES[i] = ResourceLocation.fromNamespaceAndPath(
                    DurakMod.MOD_ID, "textures/gui/emotes/emote_" + i + ".png");
        }
        for (int i = 0; i < EpoletRank.MAX_LEVEL; i++) {
            EPOLET_TEXTURES[i] = ResourceLocation.fromNamespaceAndPath(
                    DurakMod.MOD_ID, "textures/gui/epolets/epolet_" + (i + 1) + ".png");
        }
    }

    private CardRenderer() {
    }

    public static ResourceLocation getCardTexture(Card card) {
        return CARD_TEXTURES[card.getId()];
    }

    public static ResourceLocation getSuitTexture(Suit suit) {
        return SUIT_TEXTURES.get(suit);
    }

    public static void drawCard(GuiGraphics graphics, Card card, int x, int y, int width, int height) {
        drawCard(graphics, card, x, y, width, height, 1.0F);
    }

    public static void drawCard(GuiGraphics graphics, Card card, int x, int y, int width, int height, float brightness) {
        graphics.fill(x + 2, y + 2, x + width + 2, y + height + 2, 0x55000000);
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(brightness, brightness, brightness, 1.0F);
        graphics.blit(getCardTexture(card), x, y, width, height, 0.0F, 0.0F, TEX_WIDTH, TEX_HEIGHT, TEX_WIDTH, TEX_HEIGHT);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    public static void drawCardBack(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x + 1, y + 2, x + width + 1, y + height + 2, 0x44000000);
        RenderSystem.enableBlend();
        graphics.blit(CARD_BACK, x, y, width, height, 0.0F, 0.0F, TEX_WIDTH, TEX_HEIGHT, TEX_WIDTH, TEX_HEIGHT);
    }

    public static void drawCardRotated(GuiGraphics graphics, Card card, float centerX, float centerY,
                                       int cardW, int cardH, float angleDeg, float scale) {
        drawTextureRotated(graphics, getCardTexture(card), centerX, centerY, cardW, cardH, angleDeg, scale);
    }

    public static void drawCardBackRotated(GuiGraphics graphics, float centerX, float centerY,
                                           int cardW, int cardH, float angleDeg, float scale) {
        drawTextureRotated(graphics, CARD_BACK, centerX, centerY, cardW, cardH, angleDeg, scale);
    }

    public static void drawCardRotated90(GuiGraphics graphics, Card card, int centerX, int centerY, int cardW, int cardH) {
        drawTextureRotated(graphics, getCardTexture(card), centerX, centerY, cardW, cardH, 90.0F, 1.0F);
    }

    private static void drawTextureRotated(GuiGraphics graphics, ResourceLocation tex,
                                           float centerX, float centerY, int cardW, int cardH,
                                           float angleDeg, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(centerX, centerY, 0.0F);
        if (angleDeg != 0.0F) {
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(angleDeg));
        }
        if (scale != 1.0F) {
            graphics.pose().scale(scale, scale, 1.0F);
        }
        RenderSystem.enableBlend();
        graphics.fill(-cardW / 2 + 2, -cardH / 2 + 2, cardW / 2 + 2, cardH / 2 + 2, 0x55000000);
        graphics.blit(tex, -cardW / 2, -cardH / 2, cardW, cardH,
                0.0F, 0.0F, TEX_WIDTH, TEX_HEIGHT, TEX_WIDTH, TEX_HEIGHT);
        graphics.pose().popPose();
    }

    public static void drawSuitIcon(GuiGraphics graphics, Suit suit, int x, int y, int size) {
        RenderSystem.enableBlend();
        graphics.blit(getSuitTexture(suit), x, y, size, size, 0.0F, 0.0F, 24, 24, 24, 24);
    }

    public static void drawEpoletIcon(GuiGraphics graphics, int level, int x, int y, int size) {
        if (level <= 0) {
            return;
        }
        int idx = Math.max(0, Math.min(EpoletRank.MAX_LEVEL - 1, level - 1));
        RenderSystem.enableBlend();
        graphics.blit(EPOLET_TEXTURES[idx], x, y, size, size, 0.0F, 0.0F, 16, 16, 16, 16);
    }

    public static ResourceLocation getEmoteTexture(int emoteId) {
        int clamped = Math.max(0, Math.min(EMOTE_COUNT - 1, emoteId));
        return EMOTE_TEXTURES[clamped];
    }

    public static void drawEmote(GuiGraphics graphics, int emoteId, float centerX, float centerY,
                                 int size, float scale, float angleDeg, float alpha) {
        if (alpha <= 0.01F || scale <= 0.01F) {
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(centerX, centerY, 0.0F);
        if (angleDeg != 0.0F) {
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(angleDeg));
        }
        if (scale != 1.0F) {
            graphics.pose().scale(scale, scale, 1.0F);
        }
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, Math.min(1.0F, Math.max(0.0F, alpha)));
        int half = size / 2;
        graphics.blit(getEmoteTexture(emoteId), -half, -half, size, size,
                0.0F, 0.0F, EMOTE_TEX_SIZE, EMOTE_TEX_SIZE, EMOTE_TEX_SIZE, EMOTE_TEX_SIZE);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        graphics.pose().popPose();
    }

    public static void drawBorder(GuiGraphics graphics, int x, int y, int width, int height, int thickness, int color) {
        graphics.fill(x - thickness, y - thickness, x + width + thickness, y, color);
        graphics.fill(x - thickness, y + height, x + width + thickness, y + height + thickness, color);
        graphics.fill(x - thickness, y, x, y + height, color);
        graphics.fill(x + width, y, x + width + thickness, y + height, color);
    }

    /**
     * Renders a crisp 7x8 pixel-art shield emblem matching Minecraft's font height for defender badges.
     */
    public static void drawShieldIcon(GuiGraphics graphics, int x, int y) {
        int rim = 0xFFB8EEFF;
        int body = 0xFF2E78B8;
        int shine = 0xFFE6FAFF;
        graphics.fill(x, y, x + 7, y + 1, rim);
        graphics.fill(x, y + 1, x + 7, y + 4, rim);
        graphics.fill(x + 1, y + 4, x + 6, y + 6, rim);
        graphics.fill(x + 2, y + 6, x + 5, y + 7, rim);
        graphics.fill(x + 3, y + 7, x + 4, y + 8, rim);

        graphics.fill(x + 1, y + 1, x + 6, y + 4, body);
        graphics.fill(x + 2, y + 4, x + 5, y + 6, body);
        graphics.fill(x + 3, y + 6, x + 4, y + 7, body);

        graphics.fill(x + 1, y + 1, x + 3, y + 3, shine);
        graphics.fill(x + 1, y + 3, x + 2, y + 4, shine);
    }
}
