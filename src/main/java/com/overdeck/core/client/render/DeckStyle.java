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
 * Supports arbitrary HD resolutions (2:3 aspect ratio) and optional {@code *_emissive.png} masks.
 */
public final class DeckStyle {
    private static final Card DEFAULT_PREVIEW_CARD = new Card(Suit.HEARTS, Rank.ACE);

    private final String id;
    private final String translationKey;
    private final ResourceLocation cardBackTexture;
    @Nullable
    private final ResourceLocation cardBackEmissiveTexture;
    private final ResourceLocation[] cardTextures;
    private final @Nullable ResourceLocation[] cardEmissiveTextures;
    private final ResourceLocation previewFaceTexture;
    @Nullable
    private final ResourceLocation previewFaceEmissiveTexture;
    private final boolean hasEmissive;
    private final int tintR;
    private final int tintG;
    private final int tintB;

    public DeckStyle(String id,
                     String translationKey,
                     ResourceLocation cardBackTexture,
                     @Nullable ResourceLocation cardBackEmissiveTexture,
                     ResourceLocation[] cardTextures,
                     @Nullable ResourceLocation @Nullable [] cardEmissiveTextures,
                     ResourceLocation previewFaceTexture,
                     @Nullable ResourceLocation previewFaceEmissiveTexture,
                     int tintR,
                     int tintG,
                     int tintB) {
        this.id = Objects.requireNonNull(id, "id");
        this.translationKey = Objects.requireNonNull(translationKey, "translationKey");
        this.cardBackTexture = Objects.requireNonNull(cardBackTexture, "cardBackTexture");
        this.cardBackEmissiveTexture = cardBackEmissiveTexture;
        if (cardTextures == null || cardTextures.length != Card.TOTAL_CARDS) {
            throw new IllegalArgumentException("cardTextures must contain exactly " + Card.TOTAL_CARDS + " entries");
        }
        this.cardTextures = cardTextures.clone();
        this.cardEmissiveTextures = new ResourceLocation[Card.TOTAL_CARDS];
        boolean anyEmissive = cardBackEmissiveTexture != null || previewFaceEmissiveTexture != null;
        if (cardEmissiveTextures != null) {
            int len = Math.min(cardEmissiveTextures.length, Card.TOTAL_CARDS);
            for (int i = 0; i < len; i++) {
                this.cardEmissiveTextures[i] = cardEmissiveTextures[i];
                if (cardEmissiveTextures[i] != null) {
                    anyEmissive = true;
                }
            }
        }
        this.previewFaceTexture = Objects.requireNonNull(previewFaceTexture, "previewFaceTexture");
        this.previewFaceEmissiveTexture = previewFaceEmissiveTexture;
        this.hasEmissive = anyEmissive;
        this.tintR = Math.max(0, Math.min(255, tintR));
        this.tintG = Math.max(0, Math.min(255, tintG));
        this.tintB = Math.max(0, Math.min(255, tintB));
    }

    /**
     * Creates a standard deck style pointing to {@code textures/gui/decks/<id>/}.
     * Expects {@code card_back.png} and all 52 {@code <suit>_<rank>.png} files, plus
     * {@code card_back_emissive.png} and {@code <suit>_<rank>_emissive.png} when {@code hasEmissive} is true.
     */
    public static DeckStyle standard(String id, boolean hasEmissive) {
        return standard(id, "gui.overdeck.deck." + id, hasEmissive, DEFAULT_PREVIEW_CARD, 255, 255, 255);
    }

    public static DeckStyle standard(String id, boolean hasEmissive, int tintR, int tintG, int tintB) {
        return standard(id, "gui.overdeck.deck." + id, hasEmissive, DEFAULT_PREVIEW_CARD, tintR, tintG, tintB);
    }

    public static DeckStyle standard(String id,
                                     String translationKey,
                                     boolean hasEmissive,
                                     Card previewCard,
                                     int tintR,
                                     int tintG,
                                     int tintB) {
        String basePath = "textures/gui/decks/" + id + "/";
        ResourceLocation back = ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, basePath + "card_back.png");
        ResourceLocation backEmissive = hasEmissive
                ? ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, basePath + "card_back_emissive.png")
                : null;

        ResourceLocation[] faces = new ResourceLocation[Card.TOTAL_CARDS];
        ResourceLocation[] faceEmissives = hasEmissive ? new ResourceLocation[Card.TOTAL_CARDS] : null;
        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            Card c = Card.fromId(i);
            String name = c.getTextureName();
            faces[i] = ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, basePath + name + ".png");
            if (faceEmissives != null) {
                faceEmissives[i] = ResourceLocation.fromNamespaceAndPath(
                        OverdeckMod.MOD_ID, basePath + name + "_emissive.png");
            }
        }

        int previewIdx = previewCard != null ? previewCard.getId() : DEFAULT_PREVIEW_CARD.getId();
        ResourceLocation previewFace = faces[previewIdx];
        ResourceLocation previewEmissive = faceEmissives != null ? faceEmissives[previewIdx] : null;

        return new DeckStyle(
                id,
                translationKey,
                back,
                backEmissive,
                faces,
                faceEmissives,
                previewFace,
                previewEmissive,
                tintR,
                tintG,
                tintB
        );
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public ResourceLocation cardBackTexture() {
        return cardBackTexture;
    }

    @Nullable
    public ResourceLocation cardBackEmissiveTexture() {
        return cardBackEmissiveTexture;
    }

    public ResourceLocation getCardTexture(Card card) {
        return cardTextures[card.getId()];
    }

    @Nullable
    public ResourceLocation getCardEmissiveTexture(Card card) {
        return cardEmissiveTextures[card.getId()];
    }

    public ResourceLocation previewFaceTexture() {
        return previewFaceTexture;
    }

    @Nullable
    public ResourceLocation previewFaceEmissiveTexture() {
        return previewFaceEmissiveTexture;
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
}
