package com.overdeck.core.betting;

import java.util.EnumMap;
import java.util.Map;

/**
 * Virtual casino chip denominations used on Overdeck tables (never obtainable as inventory items).
 * Ordered from highest to lowest value for greedy pot decomposition and 3D stack rendering.
 */
public enum ChipDenomination {
    GOLD_500(500, "chip_500", "500", 0xFFD9A32A, 0xFF7B1E3A, 0xFF966914, 0xFFF7E29C),
    BLUE_100(100, "chip_100", "100", 0xFF1F2B44, 0xFFE8C15A, 0xFF101726, 0xFF475B82),
    GREEN_25(25, "chip_25", "25", 0xFF1F7A42, 0xFFF5F0E1, 0xFF124D29, 0xFF3DA664),
    RED_5(5, "chip_5", "5", 0xFFC9282E, 0xFFF5F0E1, 0xFF8C141A, 0xFFEB5258),
    WHITE_1(1, "chip_1", "1", 0xFFF2EFE8, 0xFF2B4C7E, 0xFFBDB5A6, 0xFFFFFFFF);

    private static final ChipDenomination[] BY_DESCENDING_VALUE = values();

    private final int value;
    private final String textureName;
    private final String label;
    private final int primaryArgb;
    private final int stripeArgb;
    private final int darkArgb;
    private final int highlightArgb;

    ChipDenomination(int value,
                     String textureName,
                     String label,
                     int primaryArgb,
                     int stripeArgb,
                     int darkArgb,
                     int highlightArgb) {
        this.value = value;
        this.textureName = textureName;
        this.label = label;
        this.primaryArgb = primaryArgb;
        this.stripeArgb = stripeArgb;
        this.darkArgb = darkArgb;
        this.highlightArgb = highlightArgb;
    }

    public int value() {
        return value;
    }

    public String textureName() {
        return textureName;
    }

    public String label() {
        return label;
    }

    public int primaryArgb() {
        return primaryArgb;
    }

    public int stripeArgb() {
        return stripeArgb;
    }

    public int darkArgb() {
        return darkArgb;
    }

    public int highlightArgb() {
        return highlightArgb;
    }

    /**
     * Greedy largest-denomination-first decomposition (compact, ideal for the shared center pot).
     */
    public static Map<ChipDenomination, Integer> decomposeGreedy(int totalChips) {
        EnumMap<ChipDenomination, Integer> result = new EnumMap<>(ChipDenomination.class);
        if (totalChips <= 0) {
            return result;
        }
        int remaining = totalChips;
        for (ChipDenomination denom : BY_DESCENDING_VALUE) {
            int count = remaining / denom.value;
            if (count > 0) {
                result.put(denom, count);
                remaining %= denom.value;
            }
        }
        return result;
    }

    /**
     * Casino-balanced decomposition for personal player stacks so a starting bank (e.g. 1000)
     * displays multiple colorful stacks rather than only 2 gold chips, while still summing
     * exactly to {@code totalChips}.
     */
    public static Map<ChipDenomination, Integer> decomposeCasinoStack(int totalChips) {
        EnumMap<ChipDenomination, Integer> result = new EnumMap<>(ChipDenomination.class);
        if (totalChips <= 0) {
            return result;
        }
        if (totalChips < 25) {
            return decomposeGreedy(totalChips);
        }

        int remaining = totalChips;

        // Reserve small working change so lower denominations stay visible on the table
        int wantWhite = Math.min(10, remaining / 10);
        if (totalChips >= 100) {
            wantWhite = Math.max(5, Math.min(10, remaining % 5 == 0 ? 10 : 5 + (remaining % 5)));
        }
        // Keep exact remainder mod 5 in white chips first
        int white = remaining % 5;
        if (remaining - white >= 50 && white < 5) {
            white += 5;
        }
        if (remaining - white >= 200 && white < 10) {
            white += 5;
        }
        remaining -= white;

        int red = 0;
        if (remaining >= 40) {
            int targetRed = remaining >= 500 ? 8 : (remaining >= 150 ? 6 : 4);
            red = Math.min(targetRed, remaining / 5);
            // Adjust so remaining is divisible by 25 when possible
            int mod25InFives = (remaining / 5) % 5;
            if (red >= mod25InFives && ((remaining - red * 5) % 25) != 0) {
                int adjusted = red - ((red - mod25InFives) % 5);
                if (adjusted > 0) {
                    red = adjusted;
                }
            }
            remaining -= red * 5;
        }

        int green = 0;
        if (remaining >= 100) {
            int targetGreen = remaining >= 800 ? 6 : (remaining >= 300 ? 4 : 2);
            green = Math.min(targetGreen, remaining / 25);
            remaining -= green * 25;
        }

        int blue = 0;
        if (remaining >= 300) {
            int targetBlue = remaining >= 700 ? 3 : 2;
            blue = Math.min(targetBlue, remaining / 100);
            remaining -= blue * 100;
        }

        // Fill the rest greedily from largest denomination down
        int gold = remaining / 500;
        remaining %= 500;
        blue += remaining / 100;
        remaining %= 100;
        green += remaining / 25;
        remaining %= 25;
        red += remaining / 5;
        remaining %= 5;
        white += remaining;

        if (gold > 0) result.put(GOLD_500, gold);
        if (blue > 0) result.put(BLUE_100, blue);
        if (green > 0) result.put(GREEN_25, green);
        if (red > 0) result.put(RED_5, red);
        if (white > 0) result.put(WHITE_1, white);
        return result;
    }

    public static int sum(Map<ChipDenomination, Integer> stacks) {
        int total = 0;
        for (Map.Entry<ChipDenomination, Integer> entry : stacks.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0) {
                total += entry.getKey().value() * entry.getValue();
            }
        }
        return total;
    }
}
