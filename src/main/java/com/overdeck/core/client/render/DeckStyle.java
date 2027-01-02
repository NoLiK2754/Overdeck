package com.overdeck.core.client.render;

import com.overdeck.OverdeckMod;
import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Immutable visual deck style descriptor for local client-side card rendering.
 * Uses a single packed 8x7 (1024x1344) sprite atlas per deck style (plus optional *_emissive atlas)
 * so all 2D and 3D cards of the active deck share one OpenGL texture bind.
 */
public final class DeckStyle {
    public static final int ATLAS_COLS = 8;
    public static final int ATLAS_ROWS = 7;
    public static final int CELL_W = 128;
    public static final int CELL_H = 192;
    public static final int ATLAS_W = ATLAS_COLS * CELL_W; // 1024
    public static final int ATLAS_H = ATLAS_ROWS * CELL_H; // 1344
    public static final int CARD_BACK_INDEX = 52;
    public static final int ATLAS_SLOTS = ATLAS_COLS * ATLAS_ROWS;

    private static final float[] U0 = new float[ATLAS_SLOTS];
    private static final float[] V0 = new float[ATLAS_SLOTS];
    private static final float[] U1 = new float[ATLAS_SLOTS];
    private static final float[] V1 = new float[ATLAS_SLOTS];
    private static final int[] PIXEL_U = new int[ATLAS_SLOTS];
    private static final int[] PIXEL_V = new int[ATLAS_SLOTS];

    static {
        // Half-texel inset prevents linear filtering / mipmap bleed across adjacent atlas cells.
        float insetU = 0.5F / ATLAS_W;
        float insetV = 0.5F / ATLAS_H;
        for (int i = 0; i < ATLAS_SLOTS; i++) {
            int col = i % ATLAS_COLS;
            int row = i / ATLAS_COLS;
            int px = col * CELL_W;
            int py = row * CELL_H;
            PIXEL_U[i] = px;
            PIXEL_V[i] = py;
            U0[i] = (px / (float) ATLAS_W) + insetU;
            V0[i] = (py / (float) ATLAS_H) + insetV;
            U1[i] = ((px + CELL_W) / (float) ATLAS_W) - insetU;
            V1[i] = ((py + CELL_H) / (float) ATLAS_H) - insetV;
        }
    }

    private static final Card DEFAULT_PREVIEW_CARD = Card.of(Suit.HEARTS, Rank.ACE);

    private final String id;
    private final String translationKey;
    private final ResourceLocation atlasTexture;
    @Nullable
    private final ResourceLocation atlasEmissiveTexture;
    private final int previewSpriteIndex;
    private final boolean hasEmissive;
    private final int tintR;
    private final int tintG;
    private final int tintB;
    private final boolean tintedSuitIcons;
    private final int[] suitIconColorsRgb;
    private final int[] suitTextColorsRgb;

    public static final int[] CLASSIC_SUIT_TEXT_RGB = {
            0xFF5555, // HEARTS
            0xFF5555, // DIAMONDS
            0xF2F2F2, // CLUBS
            0xF2F2F2  // SPADES
    };

    public static final int[] CLASSIC_SUIT_ICON_RGB = {
            0xFFFFFF, // HEARTS
            0xFFFFFF, // DIAMONDS
            0xFFFFFF, // CLUBS
            0xFFFFFF  // SPADES
    };

    public DeckStyle(String id,
                     String translationKey,
                     ResourceLocation atlasTexture,
                     @Nullable ResourceLocation atlasEmissiveTexture,
                     int previewSpriteIndex,
                     int tintR,
                     int tintG,
                     int tintB,
                     boolean tintedSuitIcons,
                     int[] suitIconColorsRgb,
                     int[] suitTextColorsRgb) {
        this.id = Objects.requireNonNull(id, "id");
        this.translationKey = Objects.requireNonNull(translationKey, "translationKey");
        this.atlasTexture = Objects.requireNonNull(atlasTexture, "atlasTexture");
        this.atlasEmissiveTexture = atlasEmissiveTexture;
        this.previewSpriteIndex = Math.max(0, Math.min(ATLAS_SLOTS - 1, previewSpriteIndex));
        this.hasEmissive = atlasEmissiveTexture != null;
        this.tintR = Math.max(0, Math.min(255, tintR));
        this.tintG = Math.max(0, Math.min(255, tintG));
        this.tintB = Math.max(0, Math.min(255, tintB));
        this.tintedSuitIcons = tintedSuitIcons;
        this.suitIconColorsRgb = copySuitPalette(suitIconColorsRgb, CLASSIC_SUIT_ICON_RGB);
        this.suitTextColorsRgb = copySuitPalette(suitTextColorsRgb, CLASSIC_SUIT_TEXT_RGB);
    }

    private static int[] copySuitPalette(@Nullable int[] src, int[] fallback) {
        int[] out = new int[Suit.values().length];
        for (int i = 0; i < out.length; i++) {
            out[i] = (src != null && i < src.length) ? (src[i] & 0x00FFFFFF) : fallback[i];
        }
        return out;
    }

    public static int spriteIndex(@Nullable Card card) {
        return card == null ? CARD_BACK_INDEX : card.getId();
    }

    public static float atlasU0(int spriteIndex) {
        return U0[spriteIndex];
    }

    public static float atlasV0(int spriteIndex) {
        return V0[spriteIndex];
    }

    public static float atlasU1(int spriteIndex) {
        return U1[spriteIndex];
    }

    public static float atlasV1(int spriteIndex) {
        return V1[spriteIndex];
    }

    public static int atlasPixelU(int spriteIndex) {
        return PIXEL_U[spriteIndex];
    }

    public static int atlasPixelV(int spriteIndex) {
        return PIXEL_V[spriteIndex];
    }

    public static DeckStyle standard(String id, boolean hasEmissive) {
        return standard(id, "gui.overdeck.deck." + id, hasEmissive, DEFAULT_PREVIEW_CARD, 255, 255, 255,
                false, CLASSIC_SUIT_ICON_RGB, CLASSIC_SUIT_TEXT_RGB);
    }

    public static DeckStyle standard(String id, boolean hasEmissive, int tintR, int tintG, int tintB) {
        return standard(id, "gui.overdeck.deck." + id, hasEmissive, DEFAULT_PREVIEW_CARD, tintR, tintG, tintB,
                false, CLASSIC_SUIT_ICON_RGB, CLASSIC_SUIT_TEXT_RGB);
    }

    public static DeckStyle standard(String id, boolean hasEmissive, int[] suitColorsRgb) {
        return standard(id, "gui.overdeck.deck." + id, hasEmissive, DEFAULT_PREVIEW_CARD, 255, 255, 255,
                true, suitColorsRgb, suitColorsRgb);
    }

    public static DeckStyle classicDefault(String id, int tintR, int tintG, int tintB) {
        return standard(id, "gui.overdeck.deck." + id, false, DEFAULT_PREVIEW_CARD, tintR, tintG, tintB,
                false, CLASSIC_SUIT_ICON_RGB, CLASSIC_SUIT_TEXT_RGB);
    }

    public static DeckStyle standard(String id,
                                     String translationKey,
                                     boolean hasEmissive,
                                     Card previewCard,
                                     int tintR,
                                     int tintG,
                                     int tintB,
                                     boolean tintedSuitIcons,
                                     int[] suitIconColorsRgb,
                                     int[] suitTextColorsRgb) {
        ResourceLocation atlas = ResourceLocation.fromNamespaceAndPath(
                OverdeckMod.MOD_ID, "textures/gui/atlases/" + id + ".png");
        ResourceLocation atlasEmissive = hasEmissive
                ? ResourceLocation.fromNamespaceAndPath(
                OverdeckMod.MOD_ID, "textures/gui/atlases/" + id + "_emissive.png")
                : null;
        int previewIdx = previewCard != null ? previewCard.getId() : DEFAULT_PREVIEW_CARD.getId();
        return new DeckStyle(
                id,
                translationKey,
                atlas,
                atlasEmissive,
                previewIdx,
                tintR,
                tintG,
                tintB,
                tintedSuitIcons,
                suitIconColorsRgb,
                suitTextColorsRgb
        );
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public ResourceLocation atlasTexture() {
        return atlasTexture;
    }

    @Nullable
    public ResourceLocation atlasEmissiveTexture() {
        return atlasEmissiveTexture;
    }

    public int previewSpriteIndex() {
        return previewSpriteIndex;
    }

    public boolean hasEmissive() {
        return hasEmissive;
    }

    public int tintR() {
        return tintR;
    }

    public int tintG() {
        return tintG;
    }

    public int tintB() {
        return tintB;
    }

    public boolean usesTintedSuitIcons() {
        return tintedSuitIcons;
    }

    public int getSuitIconColorRgb(Suit suit) {
        return suit == null ? 0xFFFFFF : suitIconColorsRgb[suit.ordinal()];
    }

    public int getSuitTextColorRgb(Suit suit) {
        return suit == null ? 0xF2F2F2 : suitTextColorsRgb[suit.ordinal()];
    }
}
