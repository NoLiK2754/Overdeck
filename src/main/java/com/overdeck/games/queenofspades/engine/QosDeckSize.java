package com.overdeck.games.queenofspades.engine;

/**
 * Deck size variants supported by Queen of Spades (Old Maid).
 */
public enum QosDeckSize {
    DECK_36(36, 0, "gui.overdeck.setting.deck_36"),
    DECK_52(52, 1, "gui.overdeck.setting.deck_52"),
    DECK_24(24, 2, "gui.overdeck.setting.deck_24");

    private final int cardCount;
    private final int id;
    private final String labelKey;

    QosDeckSize(int cardCount, int id, String labelKey) {
        this.cardCount = cardCount;
        this.id = id;
        this.labelKey = labelKey;
    }

    public int getCardCount() {
        return cardCount;
    }

    public int getId() {
        return id;
    }

    public String getLabelKey() {
        return labelKey;
    }

    public QosDeckSize next() {
        QosDeckSize[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static QosDeckSize fromId(int id) {
        for (QosDeckSize d : values()) {
            if (d.id == id) {
                return d;
            }
        }
        return DECK_36;
    }
}
