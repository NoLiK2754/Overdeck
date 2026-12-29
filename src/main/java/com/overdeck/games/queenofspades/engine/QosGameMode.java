package com.overdeck.games.queenofspades.engine;

/**
 * End-of-round outcome mode for the final holder of the Queen of Spades (♠Q).
 */
public enum QosGameMode {
    /** Classic: the final holder of ♠Q loses. */
    CLASSIC(0, "gui.overdeck.setting.qos_classic"),
    /** Reverse: the final holder of ♠Q wins. */
    REVERSE(1, "gui.overdeck.setting.qos_reverse");

    private final int id;
    private final String labelKey;

    QosGameMode(int id, String labelKey) {
        this.id = id;
        this.labelKey = labelKey;
    }

    public int getId() {
        return id;
    }

    public String getLabelKey() {
        return labelKey;
    }

    public QosGameMode toggle() {
        return this == CLASSIC ? REVERSE : CLASSIC;
    }

    public static QosGameMode fromId(int id) {
        return id == REVERSE.id ? REVERSE : CLASSIC;
    }
}
