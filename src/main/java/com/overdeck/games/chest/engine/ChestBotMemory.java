package com.overdeck.games.chest.engine;

import com.overdeck.core.card.Rank;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Fair public table memory for Sunduchok (Chest) bots.
 * Tracks ONLY publicly announced events (questions asked, confirmations, misses, transfers,
 * deck draws, and collected chests) — NEVER inspects any player's private hand.
 */
public final class ChestBotMemory {

    public static final class RankKnowledge {
        private boolean knownHasRank;
        private int knownExactCount = -1; // -1 = unknown, 1..3 = confirmed
        private boolean knownAbsent;
        private int drawsSinceAbsent;
        private final Set<Integer> rejectedSuitMasks = new HashSet<>();

        public boolean isKnownHasRank() {
            return knownHasRank;
        }

        public int getKnownExactCount() {
            return knownExactCount;
        }

        public boolean isKnownAbsent() {
            return knownAbsent;
        }

        public Set<Integer> getRejectedSuitMasks() {
            return Collections.unmodifiableSet(rejectedSuitMasks);
        }
    }

    private final Map<UUID, Map<Rank, RankKnowledge>> byPlayer = new HashMap<>();

    public void clear() {
        byPlayer.clear();
    }

    private RankKnowledge getOrCreate(UUID playerUuid, Rank rank) {
        return byPlayer
                .computeIfAbsent(playerUuid, k -> new EnumMap<>(Rank.class))
                .computeIfAbsent(rank, k -> new RankKnowledge());
    }

    public RankKnowledge get(UUID playerUuid, Rank rank) {
        if (playerUuid == null || rank == null) return null;
        Map<Rank, RankKnowledge> map = byPlayer.get(playerUuid);
        return map != null ? map.get(rank) : null;
    }

    /**
     * Public fact: {@code asker} asked for {@code rank}, so {@code asker} must hold at least 1 card of {@code rank}.
     */
    public void onRankAsked(UUID askerUuid, Rank rank) {
        if (askerUuid == null || rank == null) return;
        RankKnowledge rk = getOrCreate(askerUuid, rank);
        rk.knownHasRank = true;
        rk.knownAbsent = false;
        rk.drawsSinceAbsent = 0;
    }

    /**
     * Public fact: {@code target} confirmed they hold at least 1 card of {@code rank}.
     */
    public void onTargetConfirmedHasRank(UUID targetUuid, Rank rank) {
        if (targetUuid == null || rank == null) return;
        RankKnowledge rk = getOrCreate(targetUuid, rank);
        rk.knownHasRank = true;
        rk.knownAbsent = false;
        rk.drawsSinceAbsent = 0;
    }

    /**
     * Public fact: {@code target} answered "No" to {@code rank}.
     */
    public void onTargetDeniedRank(UUID targetUuid, Rank rank) {
        if (targetUuid == null || rank == null) return;
        RankKnowledge rk = getOrCreate(targetUuid, rank);
        rk.knownHasRank = false;
        rk.knownExactCount = -1;
        rk.knownAbsent = true;
        rk.drawsSinceAbsent = 0;
        rk.rejectedSuitMasks.clear();
    }

    /**
     * Public fact (Classic): {@code target} confirmed holding exactly {@code count} cards of {@code rank}.
     */
    public void onTargetConfirmedCount(UUID targetUuid, Rank rank, int count) {
        if (targetUuid == null || rank == null || count < 1 || count > 3) return;
        RankKnowledge rk = getOrCreate(targetUuid, rank);
        rk.knownHasRank = true;
        rk.knownExactCount = count;
        rk.knownAbsent = false;
        rk.drawsSinceAbsent = 0;
    }

    /**
     * Public fact (Classic): {@code target} rejected {@code suitMask} for {@code rank}.
     */
    public void onTargetRejectedSuits(UUID targetUuid, Rank rank, int suitMask) {
        if (targetUuid == null || rank == null || suitMask <= 0) return;
        RankKnowledge rk = getOrCreate(targetUuid, rank);
        rk.rejectedSuitMasks.add(suitMask);
    }

    /**
     * Public fact: {@code target} transferred all cards of {@code rank} to {@code asker}.
     */
    public void onCardsTransferred(UUID askerUuid, UUID targetUuid, Rank rank) {
        if (rank == null) return;
        if (targetUuid != null) {
            RankKnowledge targetRk = getOrCreate(targetUuid, rank);
            targetRk.knownHasRank = false;
            targetRk.knownExactCount = -1;
            targetRk.knownAbsent = true;
            targetRk.drawsSinceAbsent = 0;
            targetRk.rejectedSuitMasks.clear();
        }
        if (askerUuid != null) {
            RankKnowledge askerRk = getOrCreate(askerUuid, rank);
            askerRk.knownHasRank = true;
            askerRk.knownExactCount = -1; // exact count changed, no longer certain
            askerRk.knownAbsent = false;
            askerRk.drawsSinceAbsent = 0;
            askerRk.rejectedSuitMasks.clear();
        }
    }

    /**
     * Public fact: {@code drawer} drew a hidden card from the deck.
     * Any previous "known absent" facts for {@code drawer} decay, and exact counts may increase.
     */
    public void onPlayerDrewFromDeck(UUID drawerUuid) {
        if (drawerUuid == null) return;
        Map<Rank, RankKnowledge> map = byPlayer.get(drawerUuid);
        if (map == null) return;
        for (RankKnowledge rk : map.values()) {
            if (rk.knownAbsent) {
                rk.drawsSinceAbsent++;
                if (rk.drawsSinceAbsent >= 2) {
                    rk.knownAbsent = false;
                    rk.drawsSinceAbsent = 0;
                }
            }
            if (rk.knownExactCount > 0) {
                // Player could have drawn another card of the same rank, so exact count & rejected masks are stale
                rk.knownExactCount = -1;
                rk.rejectedSuitMasks.clear();
            }
        }
    }

    /**
     * Public fact: {@code rank} was completed as a 4-card chest and left play.
     */
    public void onChestCollected(Rank rank) {
        if (rank == null) return;
        for (Map<Rank, RankKnowledge> map : byPlayer.values()) {
            map.remove(rank);
        }
    }

    /**
     * Public fact: player identity changed (e.g. human replaced by bot or vice versa) at the same seat.
     */
    public void remapPlayer(UUID oldUuid, UUID newUuid) {
        if (oldUuid == null || newUuid == null || oldUuid.equals(newUuid)) return;
        Map<Rank, RankKnowledge> existing = byPlayer.remove(oldUuid);
        if (existing != null) {
            byPlayer.put(newUuid, existing);
        }
    }
}
