package com.durakmod.games.durak.engine;

public enum DurakGameMode {
    PODKIDNOY(0),
    PEREVODNOY(1);

    private final int id;

    DurakGameMode(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    public DurakGameMode toggled() {
        return this == PODKIDNOY ? PEREVODNOY : PODKIDNOY;
    }

    public static DurakGameMode fromId(int id) {
        return id == 1 ? PEREVODNOY : PODKIDNOY;
    }
}
