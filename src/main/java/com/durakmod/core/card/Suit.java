package com.durakmod.core.card;

public enum Suit {
    HEARTS(0, "hearts", "♥", true),
    DIAMONDS(1, "diamonds", "♦", true),
    CLUBS(2, "clubs", "♣", false),
    SPADES(3, "spades", "♠", false);

    private final int id;
    private final String textureKey;
    private final String symbol;
    private final boolean red;

    Suit(int id, String textureKey, String symbol, boolean red) {
        this.id = id;
        this.textureKey = textureKey;
        this.symbol = symbol;
        this.red = red;
    }

    public int getId() {
        return id;
    }

    public String getTextureKey() {
        return textureKey;
    }

    public String getSymbol() {
        return symbol;
    }

    public boolean isRed() {
        return red;
    }

    public static Suit fromId(int id) {
        Suit[] values = values();
        if (id < 0 || id >= values.length) {
            throw new IllegalArgumentException("Invalid suit id: " + id);
        }
        return values[id];
    }
}
