package com.durakmod.core.game;

/**
 * Pure Java server-side countdown controller for automatic round continuation (5 seconds = 100 ticks).
 * Starts when a game enters its finished state, cancels immediately if a player returns to lobby,
 * starts a new round, or when all real humans leave the table.
 */
public final class TableAutoContinueController {
    public enum TickOutcome {
        IDLE,
        STARTED,
        TICK_SYNC,
        TICK_QUIET,
        TRIGGERED,
        CANCELLED,
        ALL_HUMANS_LEFT
    }

    private boolean active = false;
    private int remainingTicks = 0;

    public boolean isActive() {
        return active;
    }

    public int getRemainingTicks() {
        return remainingTicks;
    }

    public void cancel(TableGameEngine engine) {
        active = false;
        remainingTicks = 0;
        if (engine != null) {
            engine.setAutoContinueTicks(0);
        }
    }

    public TickOutcome onStateChanged(TableGameEngine engine, boolean hasSeatedHumans) {
        if (engine == null || !engine.isFinished()) {
            if (active) {
                cancel(engine);
                return TickOutcome.CANCELLED;
            }
            return TickOutcome.IDLE;
        }
        if (!hasSeatedHumans) {
            cancel(engine);
            engine.forceReturnToLobby();
            return TickOutcome.ALL_HUMANS_LEFT;
        }
        if (!active) {
            active = true;
            remainingTicks = TableGameEngine.AUTO_CONTINUE_TICKS;
            engine.setAutoContinueTicks(remainingTicks);
            return TickOutcome.STARTED;
        }
        return TickOutcome.IDLE;
    }

    public TickOutcome tick(TableGameEngine engine, boolean hasSeatedHumans) {
        if (engine == null || !engine.isFinished()) {
            if (active) {
                cancel(engine);
                return TickOutcome.CANCELLED;
            }
            return TickOutcome.IDLE;
        }
        if (!hasSeatedHumans) {
            cancel(engine);
            engine.forceReturnToLobby();
            return TickOutcome.ALL_HUMANS_LEFT;
        }
        if (!active) {
            active = true;
            remainingTicks = TableGameEngine.AUTO_CONTINUE_TICKS;
            engine.setAutoContinueTicks(remainingTicks);
            return TickOutcome.STARTED;
        }
        remainingTicks--;
        engine.setAutoContinueTicks(Math.max(0, remainingTicks));
        if (remainingTicks <= 0) {
            active = false;
            remainingTicks = 0;
            engine.setAutoContinueTicks(0);
            boolean started = engine.autoContinueNextRound();
            if (!started) {
                engine.forceReturnToLobby();
                return TickOutcome.ALL_HUMANS_LEFT;
            }
            return TickOutcome.TRIGGERED;
        }
        return (remainingTicks % 5 == 0) ? TickOutcome.TICK_SYNC : TickOutcome.TICK_QUIET;
    }
}
