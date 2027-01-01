package com.overdeck.core.team;

/**
 * Curated 8-color palette for customizable tabletop teams across any team-based Overdeck game.
 */
public enum TeamColorPalette {
    EMERALD(0, 0xFF34B866, 0xFF77E6A0),
    SAPPHIRE(1, 0xFF4488DD, 0xFF88C8FF),
    CRIMSON(2, 0xFFD64545, 0xFFFF9A9A),
    GOLD(3, 0xFFD9A32A, 0xFFFFE285),
    AMETHYST(4, 0xFF9B5CE6, 0xFFD8B0FF),
    AMBER(5, 0xFFE67E22, 0xFFFFBE82),
    TEAL(6, 0xFF1ABC9C, 0xFF82F2DC),
    ROSE(7, 0xFFE84A8A, 0xFFFFA8CC);

    private static final TeamColorPalette[] VALUES = values();

    private final int index;
    private final int accentArgb;
    private final int textArgb;

    TeamColorPalette(int index, int accentArgb, int textArgb) {
        this.index = index;
        this.accentArgb = accentArgb;
        this.textArgb = textArgb;
    }

    public int index() {
        return index;
    }

    public int accentArgb() {
        return accentArgb;
    }

    public int textArgb() {
        return textArgb;
    }

    public int tintArgb(int alpha) {
        return ((alpha & 0xFF) << 24) | (accentArgb & 0x00FFFFFF);
    }

    public static int count() {
        return VALUES.length;
    }

    public static TeamColorPalette byIndex(int index) {
        return VALUES[Math.floorMod(index, VALUES.length)];
    }
}
