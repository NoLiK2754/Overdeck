package com.overdeck.games.queenofspades.engine;

/**
 * Pair matching rule for Queen of Spades.
 */
public enum QosPairRule {
    /** Classic Russian variant: same rank AND same suit color; only ♣Q is removed. */
    BY_COLOR(0, "gui.overdeck.setting.pairs_color"),
    /** Free Pagat-style variant: same rank of any suit; ♣Q, ♥Q, and ♦Q are removed. */
    ANY_SUIT(1, "gui.overdeck.setting.pairs_any");

    private final int id;
    private final String labelKey;

    QosPairRule(int id, String labelKey) {
        this.id = id;
        this.labelKey = labelKey;
    }

    public int getId() {
        return id;
    }

    public String getLabelKey() {
        return labelKey;
    }

    public QosPairRule toggle() {
        return this == BY_COLOR ? ANY_SUIT : BY_COLOR;
    }

    public static QosPairRule fromId(int id) {
        return id == ANY_SUIT.id ? ANY_SUIT : BY_COLOR;
    }
}
