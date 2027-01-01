package com.overdeck.core.betting;

/**
 * Immutable betting configuration for a table lobby.
 * Any seated human player may adjust these settings in the lobby (all players are equal).
 */
public record TableBettingConfig(
        boolean enabled,
        int startingBank,
        int ante,
        boolean chestMissPenaltyEnabled
) {
    public static final int[] STARTING_BANK_PRESETS = {500, 1000, 2500};
    public static final int DEFAULT_STARTING_BANK = 1000;

    public static final int[] ANTE_PRESETS = {10, 25, 50, 100, 250};
    public static final int DEFAULT_ANTE = 25;

    public static final TableBettingConfig DEFAULT = new TableBettingConfig(
            false,
            DEFAULT_STARTING_BANK,
            DEFAULT_ANTE,
            false
    );

    public TableBettingConfig {
        startingBank = sanitizePreset(startingBank, STARTING_BANK_PRESETS, DEFAULT_STARTING_BANK);
        ante = sanitizePreset(ante, ANTE_PRESETS, DEFAULT_ANTE);
    }

    /**
     * Per-pass (Devyatka) or per-miss (Chest) dynamic penalty: 20% of ante, minimum 1 chip.
     */
    public int dynamicPenaltyAmount() {
        return Math.max(1, ante / 5);
    }

    public TableBettingConfig withEnabled(boolean value) {
        return new TableBettingConfig(value, startingBank, ante, chestMissPenaltyEnabled);
    }

    public TableBettingConfig withStartingBank(int value) {
        return new TableBettingConfig(enabled, value, ante, chestMissPenaltyEnabled);
    }

    public TableBettingConfig withAnte(int value) {
        return new TableBettingConfig(enabled, startingBank, value, chestMissPenaltyEnabled);
    }

    public TableBettingConfig withChestMissPenaltyEnabled(boolean value) {
        return new TableBettingConfig(enabled, startingBank, ante, value);
    }

    public TableBettingConfig cycleStartingBank() {
        return withStartingBank(nextIn(startingBank, STARTING_BANK_PRESETS));
    }

    public TableBettingConfig cycleAnte() {
        return withAnte(nextIn(ante, ANTE_PRESETS));
    }

    private static int sanitizePreset(int candidate, int[] presets, int fallback) {
        for (int p : presets) {
            if (p == candidate) {
                return candidate;
            }
        }
        return fallback;
    }

    private static int nextIn(int current, int[] presets) {
        for (int i = 0; i < presets.length; i++) {
            if (presets[i] == current) {
                return presets[(i + 1) % presets.length];
            }
        }
        return presets[0];
    }
}
