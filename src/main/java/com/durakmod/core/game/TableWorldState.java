package com.durakmod.core.game;

/**
 * Marker interface for public, anti-cheat-safe 3D in-world render snapshots of a table game.
 */
public interface TableWorldState {
    default boolean isMatchActive() {
        return false;
    }
}
