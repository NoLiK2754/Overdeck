package com.durakmod.core.util;

/**
 * Formats card pile counts into approximate ranges so players cannot trivially
 * read the exact remaining deck/discard size on hover.
 */
public final class ApproximateCardCount {
    public enum Bucket {
        EMPTY("gui.durakmod.pile.empty"),
        ONE_TO_TWO("gui.durakmod.pile.one_to_two"),
        THREE_TO_FIVE("gui.durakmod.pile.three_to_five"),
        APPROX_STEP_FIVE("gui.durakmod.pile.approx_cards");

        private final String translationKey;

        Bucket(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return translationKey;
        }
    }

    public record Estimate(Bucket bucket, int approxValue) {
        public String translationKey() {
            return bucket.translationKey();
        }
    }

    private ApproximateCardCount() {
    }

    public static Estimate estimate(int count) {
        if (count <= 0) {
            return new Estimate(Bucket.EMPTY, 0);
        }
        if (count <= 2) {
            return new Estimate(Bucket.ONE_TO_TWO, count);
        }
        if (count <= 5) {
            return new Estimate(Bucket.THREE_TO_FIVE, 5);
        }
        int rounded = Math.max(10, ((count + 2) / 5) * 5);
        return new Estimate(Bucket.APPROX_STEP_FIVE, rounded);
    }
}
