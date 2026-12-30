package com.overdeck.games.devyatka.engine;

/**
 * Round ending condition for Devyatka (Nines).
 */
public enum DevyatkaEndMode {
    FIRST_WINNER("gui.overdeck.setting.devyatka_first_winner"),
    UNTIL_LAST("gui.overdeck.setting.devyatka_until_last");

    private final String translationKey;

    DevyatkaEndMode(String translationKey) {
        this.translationKey = translationKey;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public DevyatkaEndMode toggle() {
        return this == FIRST_WINNER ? UNTIL_LAST : FIRST_WINNER;
    }

    public static DevyatkaEndMode fromOrdinal(int ordinal) {
        DevyatkaEndMode[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return FIRST_WINNER;
        }
        return values[ordinal];
    }
}
