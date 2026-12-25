package com.durakmod.game;

public enum GameMode {
    PODKIDNOY(0),
    PEREVODNOY(1);

    private final int id;

    GameMode(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    public GameMode toggled() {
        return this == PODKIDNOY ? PEREVODNOY : PODKIDNOY;
    }

    public static GameMode fromId(int id) {
        return id == 1 ? PEREVODNOY : PODKIDNOY;
    }
}
