package com.overdeck.core.betting;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable summary of a completed betting round settlement.
 */
public record TableBettingSettlement(
        int totalPot,
        int appliedMultiplier,
        String multiplierReasonKey,
        boolean draw,
        Map<UUID, Integer> payoutByPlayer,
        Map<UUID, Integer> netDeltaByPlayer
) {
    public TableBettingSettlement {
        totalPot = Math.max(0, totalPot);
        appliedMultiplier = Math.max(1, appliedMultiplier);
        multiplierReasonKey = multiplierReasonKey == null ? "" : multiplierReasonKey;
        payoutByPlayer = payoutByPlayer == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(payoutByPlayer));
        netDeltaByPlayer = netDeltaByPlayer == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(netDeltaByPlayer));
    }

    public int payoutFor(UUID playerUuid) {
        return payoutByPlayer.getOrDefault(playerUuid, 0);
    }

    public int netDeltaFor(UUID playerUuid) {
        return netDeltaByPlayer.getOrDefault(playerUuid, 0);
    }
}
