package com.overdeck.games.chest.engine;

/**
 * Interrogation mode for Sunduchok (Chest).
 * <ul>
 *   <li>{@link #CLASSIC}: Russian Sunduchok chain — rank → exact count → exact suits.</li>
 *   <li>{@link #SIMPLE}: Go Fish style — ask rank only; target immediately gives all matching cards.</li>
 * </ul>
 */
public enum ChestMode {
    CLASSIC,
    SIMPLE;

    public ChestMode toggle() {
        return this == CLASSIC ? SIMPLE : CLASSIC;
    }

    public static ChestMode fromOrdinal(int ordinal) {
        ChestMode[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return CLASSIC;
        }
        return vals[ordinal];
    }
}
