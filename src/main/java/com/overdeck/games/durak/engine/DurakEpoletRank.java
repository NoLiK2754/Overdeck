package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Rank;

/**
 * 9-step military epaulet progression awarded when losing a final bout with matching
 * undefended attack cards of the defender's next target rank (6 -> 7 -> ... -> Ace).
 */
public enum DurakEpoletRank {
    NONE(0, "none", null, "—"),
    PRIVATE(1, "private", Rank.SIX, "Рядовой"),
    CORPORAL(2, "corporal", Rank.SEVEN, "Ефрейтор"),
    SERGEANT(3, "sergeant", Rank.EIGHT, "Сержант"),
    WARRANT(4, "warrant", Rank.NINE, "Прапорщик"),
    LIEUTENANT(5, "lieutenant", Rank.TEN, "Лейтенант"),
    CAPTAIN(6, "captain", Rank.JACK, "Капитан"),
    MAJOR(7, "major", Rank.QUEEN, "Майор"),
    GENERAL(8, "general", Rank.KING, "Генерал"),
    GENERALISSIMO(9, "generalissimo", Rank.ACE, "Генералиссимус");

    public static final int MAX_LEVEL = 9;

    private final int level;
    private final String key;
    private final Rank rank;
    private final String displayName;

    DurakEpoletRank(int level, String key, Rank rank, String displayName) {
        this.level = level;
        this.key = key;
        this.rank = rank;
        this.displayName = displayName;
    }

    public int getLevel() {
        return level;
    }

    public String getKey() {
        return key;
    }

    public String getTranslationKey() {
        return "gui.overdeck.rank." + key;
    }

    public Rank getRank() {
        return rank;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Next card rank that must be hung on this player to earn the next epaulet level.
     * Returns null if already Generalissimo (max rank).
     */
    public Rank getNextTargetRank() {
        return level >= 0 && level < MAX_LEVEL ? values()[level + 1].rank : null;
    }

    public static DurakEpoletRank fromLevel(int level) {
        if (level < 0) {
            return NONE;
        }
        DurakEpoletRank[] values = values();
        if (level >= values.length) {
            return GENERALISSIMO;
        }
        return values[level];
    }
}
