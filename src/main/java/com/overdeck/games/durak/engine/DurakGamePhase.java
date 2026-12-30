package com.overdeck.games.durak.engine;

public enum DurakGamePhase {
    LOBBY(0),
    ATTACKING(1),
    DEFENDING(2),
    TAKING_THROW_IN(3),
    DRAWING(4),
    FINISHED(5),
    PAUSED(6),
    FINAL_BLUFF_CHECK(7);

    private final int id;

    DurakGamePhase(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    public boolean isInMatch() {
        return this == ATTACKING || this == DEFENDING || this == TAKING_THROW_IN
                || this == DRAWING || this == PAUSED || this == FINAL_BLUFF_CHECK;
    }

    public static DurakGamePhase fromId(int id) {
        DurakGamePhase[] values = values();
        if (id < 0 || id >= values.length) {
            return LOBBY;
        }
        return values[id];
    }
}
