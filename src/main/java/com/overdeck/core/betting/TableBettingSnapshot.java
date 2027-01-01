package com.overdeck.core.betting;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable snapshot of a table's betting state synchronized from server to clients
 * for both 2D lobby/HUD UI and 3D tabletop chip rendering.
 */
public record TableBettingSnapshot(
        TableBettingConfig config,
        boolean matchActive,
        int currentPot,
        int requiredMinimum,
        int activeMultiplier,
        String activeMultiplierReasonKey,
        boolean canStartMatch,
        boolean hasBankruptParticipant,
        Map<UUID, Integer> balancesByPlayer,
        Set<UUID> readyHumans,
        Map<UUID, Integer> roundContributions,
        TableBettingSettlement lastSettlement
) {
    public static final TableBettingSnapshot EMPTY = new TableBettingSnapshot(
            TableBettingConfig.DEFAULT,
            false,
            0,
            0,
            1,
            "",
            true,
            false,
            Map.of(),
            Set.of(),
            Map.of(),
            null
    );

    public TableBettingSnapshot {
        config = config == null ? TableBettingConfig.DEFAULT : config;
        currentPot = Math.max(0, currentPot);
        requiredMinimum = Math.max(0, requiredMinimum);
        activeMultiplier = Math.max(1, activeMultiplier);
        activeMultiplierReasonKey = activeMultiplierReasonKey == null ? "" : activeMultiplierReasonKey;
        balancesByPlayer = balancesByPlayer == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(balancesByPlayer));
        readyHumans = readyHumans == null
                ? Set.of()
                : Collections.unmodifiableSet(new LinkedHashSet<>(readyHumans));
        roundContributions = roundContributions == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(roundContributions));
    }

    public int balanceFor(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        return balancesByPlayer.getOrDefault(uuid, config.startingBank());
    }

    public boolean isHumanReady(UUID uuid) {
        return uuid != null && readyHumans.contains(uuid);
    }

    public int contributionFor(UUID uuid) {
        return uuid == null ? 0 : roundContributions.getOrDefault(uuid, 0);
    }
}
