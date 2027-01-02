package com.overdeck.games.poker.engine;

import java.util.Random;

/**
 * Subtle playstyle leans randomly assigned to poker bots each match.
 * Values stay close to balanced poker play so every bot can still adapt, bluff,
 * slow-play, or fold under pressure while leaning toward its temperament.
 */
public enum PokerBotPersonality {
    /** Leans slightly more selective and patient, but still bluffs and raises good spots. */
    TIGHT(0.56, 0.36, 0.09),
    /** Leans more active with raises and bluffs, while still folding weak hands under pressure. */
    AGGRESSIVE(0.46, 0.58, 0.18),
    /** Balanced pot-odds and hand-strength baseline. */
    CALCULATED(0.50, 0.45, 0.12),
    /** Leans toward seeing more flops and chasing draws, without blindly calling huge overbets. */
    LOOSE(0.42, 0.42, 0.15);

    private final double tightness;
    private final double aggression;
    private final double bluffRate;

    PokerBotPersonality(double tightness, double aggression, double bluffRate) {
        this.tightness = tightness;
        this.aggression = aggression;
        this.bluffRate = bluffRate;
    }

    public double tightness() {
        return tightness;
    }

    public double aggression() {
        return aggression;
    }

    public double bluffRate() {
        return bluffRate;
    }

    public static PokerBotPersonality random(Random random) {
        PokerBotPersonality[] values = values();
        if (random == null) {
            return CALCULATED;
        }
        return values[random.nextInt(values.length)];
    }

    public static PokerBotPersonality fromOrdinal(int ordinal) {
        PokerBotPersonality[] values = values();
        return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : CALCULATED;
    }
}
