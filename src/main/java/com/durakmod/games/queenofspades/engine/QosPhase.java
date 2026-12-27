package com.durakmod.games.queenofspades.engine;

/**
 * Server-authoritative state machine phases for Queen of Spades.
 */
public enum QosPhase {
    LOBBY(0),
    DEALING(1),
    INITIAL_DISCARD(2),
    DRAWING(3),
    RESOLVE_PAIR(4),
    PAUSED(5),
    ROUND_END(6);

    private final int id;

    QosPhase(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    public boolean isInMatch() {
        return this == DEALING
                || this == INITIAL_DISCARD
                || this == DRAWING
                || this == RESOLVE_PAIR
                || this == PAUSED
                || this == ROUND_END;
    }

    public boolean isActivePlay() {
        return this == DEALING
                || this == INITIAL_DISCARD
                || this == DRAWING
                || this == RESOLVE_PAIR;
    }

    public static QosPhase fromId(int id) {
        for (QosPhase p : values()) {
            if (p.id == id) {
                return p;
            }
        }
        return LOBBY;
    }
}
