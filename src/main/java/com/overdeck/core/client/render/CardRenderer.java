package com.overdeck.core.client.render;

import com.overdeck.OverdeckMod;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Suit;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Neutral playing-card, card-back, suit-icon, emote-sticker, and border renderer shared across games.
 * Resolves card face, card back, and optional emissive textures dynamically from {@link DeckStyleRegistry}.
 */
public final class CardRenderer {
    public static final int GAME_ICON_TEX_SIZE = 128;
    public static final int EMOTE_COUNT = 16;
    public static final int EMOTE_TEX_SIZE = 128;

    public static final ResourceLocation TRUMP_BADGE =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/trump_crown.png");

    private static final Map<Suit, ResourceLocation> SUIT_TEXTURES = new EnumMap<>(Suit.class);
    private static final Map<Suit, ResourceLocation> SUIT_TINT_TEXTURES = new EnumMap<>(Suit.class);
    private static final ResourceLocation[] EMOTE_TEXTURES = new ResourceLocation[EMOTE_COUNT];

    static {
        for (Suit suit : Suit.values()) {
            SUIT_TEXTURES.put(suit, ResourceLocation.fromNamespaceAndPath(
                    OverdeckMod.MOD_ID, "textures/gui/suits/" + suit.getTextureKey() + ".png"));
            SUIT_TINT_TEXTURES.put(suit, ResourceLocation.fromNamespaceAndPath(
                    OverdeckMod.MOD_ID, "textures/gui/suits/" + suit.getTextureKey() + "_tint.png"));
        }
        for (int i = 0; i < EMOTE_COUNT; i++) {
            EMOTE_TEXTURES[i] = ResourceLocation.fromNamespaceAndPath(
                    OverdeckMod.MOD_ID, "textures/gui/emotes/emote_" + i + ".png");
        }
    }

    private CardRenderer() {
    }

    public static ResourceLocation getActiveAtlasTexture() {
        return DeckStyleRegistry.getActive().atlasTexture();
    }

    @Nullable
    public static ResourceLocation getActiveAtlasEmissiveTexture() {
        return DeckStyleRegistry.getActive().atlasEmissiveTexture();
    }

    public static ResourceLocation getSuitTexture(Suit suit) {
        return SUIT_TEXTURES.get(suit);
    }

    /**
     * Returns the suit emblem texture appropriate for the currently selected deck style:
     * classic pre-colored icon for Classic deck, or monochrome tintable icon for themed decks.
     */
    public static ResourceLocation getActiveSuitTexture(Suit suit) {
        return DeckStyleRegistry.getActive().usesTintedSuitIcons()
                ? SUIT_TINT_TEXTURES.get(suit)
                : SUIT_TEXTURES.get(suit);
    }

    /**
     * Returns the 24-bit RGB tint to apply when rendering {@link #getActiveSuitTexture(Suit)}.
     */
    public static int getActiveSuitIconColorRgb(Suit suit) {
        return DeckStyleRegistry.getActive().getSuitIconColorRgb(suit);
    }

    /**
     * Returns the 24-bit RGB text color matching the active deck style for a given suit
     * (used in tooltips, status pills, and tabletop accents).
     */
    public static int getActiveSuitTextColorRgb(Suit suit) {
        return DeckStyleRegistry.getActive().getSuitTextColorRgb(suit);
    }

    /**
     * Returns a {@link Style} tinted with the active deck style's color for {@code suit}.
     */
    public static Style getActiveSuitTextStyle(Suit suit) {
        return Style.EMPTY.withColor(TextColor.fromRgb(getActiveSuitTextColorRgb(suit)));
    }

    /**
     * Colorizes suit symbols (and immediately preceding card ranks such as {@code 9♦}, {@code 10♣},
     * {@code Q♠}) within plain text using the active deck style's suit colors.
     */
    public static MutableComponent colorizeSuitSymbols(String text) {
        MutableComponent out = Component.empty();
        if (text == null || text.isEmpty()) {
            return out;
        }
        int len = text.length();
        int segStart = 0;
        for (int i = 0; i < len; i++) {
            Suit matched = suitForChar(text.charAt(i));
            if (matched == null) {
                continue;
            }
            int tokenStart = i;
            if (tokenStart > segStart && isRankSuffixChar(text.charAt(tokenStart - 1))) {
                tokenStart--;
                if (tokenStart > segStart && text.charAt(tokenStart) == '0' && text.charAt(tokenStart - 1) == '1') {
                    tokenStart--;
                }
                if (tokenStart > segStart && Character.isLetterOrDigit(text.charAt(tokenStart - 1))) {
                    tokenStart = i; // Part of a larger word/username, only tint the suit symbol itself
                }
            }
            if (tokenStart > segStart) {
                out.append(Component.literal(text.substring(segStart, tokenStart)));
            }
            out.append(Component.literal(text.substring(tokenStart, i + 1))
                    .withStyle(getActiveSuitTextStyle(matched)));
            segStart = i + 1;
        }
        if (segStart < len) {
            out.append(Component.literal(text.substring(segStart)));
        }
        return out;
    }

    @Nullable
    private static Suit suitForChar(char ch) {
        return switch (ch) {
            case '♥' -> Suit.HEARTS;
            case '♦' -> Suit.DIAMONDS;
            case '♣' -> Suit.CLUBS;
            case '♠' -> Suit.SPADES;
            default -> null;
        };
    }

    private static boolean isRankSuffixChar(char ch) {
        return (ch >= '2' && ch <= '9') || ch == '0'
                || ch == 'J' || ch == 'Q' || ch == 'K' || ch == 'A'
                || ch == 'В' || ch == 'Д' || ch == 'К' || ch == 'Т';
    }

    public static ResourceLocation getEmoteTexture(int emoteId) {
        int clamped = Math.max(0, Math.min(EMOTE_COUNT - 1, emoteId));
        return EMOTE_TEXTURES[clamped];
    }

    /**
     * Draws a single 2D card sprite from a {@link DeckStyle} atlas with optional emissive overlay.
     */
    public static void drawAtlasSprite(GuiGraphics graphics,
                                       DeckStyle style,
                                       int spriteIndex,
                                       int x, int y, int width, int height,
                                       float brightness) {
        ResourceLocation atlas = style.atlasTexture();
        ResourceLocation emissive = style.atlasEmissiveTexture();
        int uPx = DeckStyle.atlasPixelU(spriteIndex);
        int vPx = DeckStyle.atlasPixelV(spriteIndex);

        CardRenderTypes.ensureMipmaps(atlas);
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(brightness, brightness, brightness, 1.0F);
        graphics.blit(atlas, x, y, width, height, uPx, vPx,
                DeckStyle.CELL_W, DeckStyle.CELL_H, DeckStyle.ATLAS_W, DeckStyle.ATLAS_H);
        if (emissive != null) {
            CardRenderTypes.ensureMipmaps(emissive);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            graphics.blit(emissive, x, y, width, height, uPx, vPx,
                    DeckStyle.CELL_W, DeckStyle.CELL_H, DeckStyle.ATLAS_W, DeckStyle.ATLAS_H);
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    public static void drawCard(GuiGraphics graphics, Card card, int x, int y, int width, int height) {
        drawCard(graphics, card, x, y, width, height, 1.0F);
    }

    public static void drawCard(GuiGraphics graphics, Card card, int x, int y, int width, int height, float brightness) {
        graphics.fill(x + 2, y + 2, x + width + 2, y + height + 2, 0x55000000);
        drawAtlasSprite(graphics, DeckStyleRegistry.getActive(), DeckStyle.spriteIndex(card), x, y, width, height, brightness);
    }

    public static void drawCardBack(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x + 1, y + 2, x + width + 1, y + height + 2, 0x44000000);
        drawAtlasSprite(graphics, DeckStyleRegistry.getActive(), DeckStyle.CARD_BACK_INDEX, x, y, width, height, 1.0F);
    }

    public static void drawDeckStyleBack(GuiGraphics graphics, DeckStyle style, int x, int y, int width, int height) {
        graphics.fill(x + 1, y + 2, x + width + 1, y + height + 2, 0x44000000);
        drawAtlasSprite(graphics, style, DeckStyle.CARD_BACK_INDEX, x, y, width, height, 1.0F);
    }

    public static void drawDeckStyleBackLayer(GuiGraphics graphics, DeckStyle style, int x, int y, int width, int height, float brightness) {
        drawAtlasSprite(graphics, style, DeckStyle.CARD_BACK_INDEX, x, y, width, height, brightness);
    }

    public static void drawDeckStylePreviewFace(GuiGraphics graphics, DeckStyle style, int x, int y, int width, int height) {
        graphics.fill(x + 1, y + 2, x + width + 1, y + height + 2, 0x44000000);
        drawAtlasSprite(graphics, style, style.previewSpriteIndex(), x, y, width, height, 1.0F);
    }

    public static void drawCardRotated(GuiGraphics graphics, Card card, float centerX, float centerY,
                                       int cardW, int cardH, float angleDeg, float scale) {
        drawAtlasSpriteRotated(graphics, DeckStyleRegistry.getActive(), DeckStyle.spriteIndex(card),
                centerX, centerY, cardW, cardH, angleDeg, scale);
    }

    public static void drawCardBackRotated(GuiGraphics graphics, float centerX, float centerY,
                                           int cardW, int cardH, float angleDeg, float scale) {
        drawAtlasSpriteRotated(graphics, DeckStyleRegistry.getActive(), DeckStyle.CARD_BACK_INDEX,
                centerX, centerY, cardW, cardH, angleDeg, scale);
    }

    public static void drawCardRotated90(GuiGraphics graphics, Card card, int centerX, int centerY, int cardW, int cardH) {
        drawAtlasSpriteRotated(graphics, DeckStyleRegistry.getActive(), DeckStyle.spriteIndex(card),
                centerX, centerY, cardW, cardH, 90.0F, 1.0F);
    }

    private static void drawAtlasSpriteRotated(GuiGraphics graphics,
                                               DeckStyle style,
                                               int spriteIndex,
                                               float centerX, float centerY, int cardW, int cardH,
                                               float angleDeg, float scale) {
        ResourceLocation atlas = style.atlasTexture();
        ResourceLocation emissive = style.atlasEmissiveTexture();
        int uPx = DeckStyle.atlasPixelU(spriteIndex);
        int vPx = DeckStyle.atlasPixelV(spriteIndex);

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
        CardRenderTypes.ensureMipmaps(atlas);
        graphics.blit(atlas, -cardW / 2, -cardH / 2, cardW, cardH, uPx, vPx,
                DeckStyle.CELL_W, DeckStyle.CELL_H, DeckStyle.ATLAS_W, DeckStyle.ATLAS_H);
        if (emissive != null) {
            CardRenderTypes.ensureMipmaps(emissive);
            graphics.blit(emissive, -cardW / 2, -cardH / 2, cardW, cardH, uPx, vPx,
                    DeckStyle.CELL_W, DeckStyle.CELL_H, DeckStyle.ATLAS_W, DeckStyle.ATLAS_H);
        }
        graphics.pose().popPose();
    }

    public static void drawSuitIcon(GuiGraphics graphics, Suit suit, int x, int y, int size) {
        int rgb = getActiveSuitIconColorRgb(suit);
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(r, g, b, 1.0F);
        graphics.blit(getActiveSuitTexture(suit), x, y, size, size, 0.0F, 0.0F, 24, 24, 24, 24);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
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
}
