package com.durakmod.game;

public enum Rank {
    SIX(6, "6", "6"),
    SEVEN(7, "7", "7"),
    EIGHT(8, "8", "8"),
    NINE(9, "9", "9"),
    TEN(10, "10", "10"),
    JACK(11, "jack", "В"),
    QUEEN(12, "queen", "Д"),
    KING(13, "king", "К"),
    ACE(14, "ace", "Т");

    private final int value;
    private final String textureKey;
    private final String shortLabel;

    Rank(int value, String textureKey, String shortLabel) {
        this.value = value;
        this.textureKey = textureKey;
        this.shortLabel = shortLabel;
    }

    public int getValue() {
        return value;
    }

    public String getTextureKey() {
        return textureKey;
    }

    public String getShortLabel() {
        return shortLabel;
    }

    /**
     * Rule: if bottom trump is 6..10, highest trump goes first.
     */
    public boolean isSixToTen() {
        return value >= 6 && value <= 10;
    }

    public static Rank fromOrdinal(int ordinal) {
        Rank[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            throw new IllegalArgumentException("Invalid rank ordinal: " + ordinal);
        }
        return values[ordinal];
    }
}
