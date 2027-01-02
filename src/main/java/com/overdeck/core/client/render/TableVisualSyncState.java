package com.overdeck.core.client.render;

import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.lobby.SeatRing;
import com.overdeck.core.network.payload.TableHandHoverC2SPayload;
import com.overdeck.core.registry.ModSounds;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side visual synchronization state for remote hand hover highlights,
 * opponent hand-shuffle animations, and 3D deck riffle-shuffle animations.
 * Strictly visual — never stores or reveals opponent card identities.
 */
public final class TableVisualSyncState {
    public static final long DECK_SHUFFLE_DURATION_NS = 1_400_000_000L;
    public static final long HAND_SHUFFLE_DURATION_NS = 750_000_000L;
    private static final long HOVER_THROTTLE_NS = 70_000_000L;
    private static final int MAX_ANIM_CARDS = 52;
    private static final int MAX_TRACKED_TABLES = 32;

    private static final class PerTable {
        long deckShuffleStartNs = -1L;
        final long[] handShuffleStartNs = new long[SeatRing.SEAT_COUNT];
        final int[] remoteHoveredIndex = new int[SeatRing.SEAT_COUNT];
        final float[][] smoothHoverLift = new float[SeatRing.SEAT_COUNT][MAX_ANIM_CARDS];
        final float[][] smoothHoverSpread = new float[SeatRing.SEAT_COUNT][MAX_ANIM_CARDS];
        final long[] lastAnimNs = new long[SeatRing.SEAT_COUNT];
        long lastTouchedNs = System.nanoTime();

        PerTable() {
            Arrays.fill(handShuffleStartNs, -1L);
            Arrays.fill(remoteHoveredIndex, -1);
        }
    }

    private static final Map<BlockPos, PerTable> STATES = new ConcurrentHashMap<>();

    @Nullable
    private static BlockPos lastHoverTablePos;
    private static int lastSentHoverIndex = -1;
    private static int pendingHoverIndex = -1;
    private static long lastHoverSendNs = 0L;

    private TableVisualSyncState() {
    }

    private static PerTable getOrCreate(BlockPos tablePos) {
        PerTable existing = STATES.get(tablePos);
        if (existing != null) {
            existing.lastTouchedNs = System.nanoTime();
            return existing;
        }
        if (STATES.size() >= MAX_TRACKED_TABLES) {
            BlockPos oldestKey = null;
            long oldestNs = Long.MAX_VALUE;
            for (Map.Entry<BlockPos, PerTable> entry : STATES.entrySet()) {
                if (entry.getValue().lastTouchedNs < oldestNs) {
                    oldestNs = entry.getValue().lastTouchedNs;
                    oldestKey = entry.getKey();
                }
            }
            if (oldestKey != null) {
                STATES.remove(oldestKey);
            }
        }
        return STATES.computeIfAbsent(tablePos.immutable(), k -> new PerTable());
    }

    public static void clearAll() {
        STATES.clear();
        lastHoverTablePos = null;
        lastSentHoverIndex = -1;
        pendingHoverIndex = -1;
        lastHoverSendNs = 0L;
    }

    public static void onRemoteHover(BlockPos tablePos, int seatIndex, int cardIndex) {
        if (tablePos == null) {
            return;
        }
        if (seatIndex < 0) {
            PerTable st = STATES.get(tablePos);
            if (st != null) {
                Arrays.fill(st.remoteHoveredIndex, -1);
            }
            return;
        }
        if (seatIndex >= SeatRing.SEAT_COUNT) {
            return;
        }
        getOrCreate(tablePos).remoteHoveredIndex[seatIndex] = cardIndex;
    }

    public static void onRemoteHandShuffle(BlockPos tablePos, int seatIndex) {
        if (tablePos == null || seatIndex < 0 || seatIndex >= SeatRing.SEAT_COUNT) {
            return;
        }
        PerTable st = getOrCreate(tablePos);
        st.handShuffleStartNs[seatIndex] = System.nanoTime();
        st.remoteHoveredIndex[seatIndex] = -1;
    }

    public static void onDeckShuffle(BlockPos tablePos) {
        if (tablePos == null) {
            return;
        }
        PerTable st = getOrCreate(tablePos);
        st.deckShuffleStartNs = System.nanoTime();
        Arrays.fill(st.remoteHoveredIndex, -1);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null
                && mc.player.distanceToSqr(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) <= 256.0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.2F, 0.55F));
        }
    }

    public static int getRemoteHoveredIndex(@Nullable BlockPos tablePos, int seatIndex) {
        if (tablePos == null || seatIndex < 0 || seatIndex >= SeatRing.SEAT_COUNT) {
            return -1;
        }
        PerTable st = STATES.get(tablePos);
        return st != null ? st.remoteHoveredIndex[seatIndex] : -1;
    }

    public static float getHandShuffleProgress(@Nullable BlockPos tablePos, int seatIndex, long nowNs) {
        if (tablePos == null || seatIndex < 0 || seatIndex >= SeatRing.SEAT_COUNT) {
            return -1.0F;
        }
        PerTable st = STATES.get(tablePos);
        if (st == null || st.handShuffleStartNs[seatIndex] < 0L) {
            return -1.0F;
        }
        long elapsed = nowNs - st.handShuffleStartNs[seatIndex];
        if (elapsed < 0L || elapsed >= HAND_SHUFFLE_DURATION_NS) {
            st.handShuffleStartNs[seatIndex] = -1L;
            return -1.0F;
        }
        return elapsed / (float) HAND_SHUFFLE_DURATION_NS;
    }

    public static float getDeckShuffleProgress(@Nullable BlockPos tablePos, long nowNs) {
        if (tablePos == null) {
            return -1.0F;
        }
        PerTable st = STATES.get(tablePos);
        if (st == null || st.deckShuffleStartNs < 0L) {
            return -1.0F;
        }
        long elapsed = nowNs - st.deckShuffleStartNs;
        if (elapsed < 0L || elapsed >= DECK_SHUFFLE_DURATION_NS) {
            st.deckShuffleStartNs = -1L;
            return -1.0F;
        }
        return elapsed / (float) DECK_SHUFFLE_DURATION_NS;
    }

    public static float getSmoothHoverLift(@Nullable BlockPos tablePos, int seatIndex, int cardIdx, int cardCount, long nowNs) {
        if (tablePos == null || seatIndex < 0 || seatIndex >= SeatRing.SEAT_COUNT || cardIdx < 0 || cardIdx >= MAX_ANIM_CARDS) {
            return 0.0F;
        }
        PerTable st = getOrCreate(tablePos);
        advanceSmooth(st, seatIndex, cardCount, nowNs);
        return st.smoothHoverLift[seatIndex][cardIdx];
    }

    public static float getSmoothHoverSpread(@Nullable BlockPos tablePos, int seatIndex, int cardIdx) {
        if (tablePos == null || seatIndex < 0 || seatIndex >= SeatRing.SEAT_COUNT || cardIdx < 0 || cardIdx >= MAX_ANIM_CARDS) {
            return 0.0F;
        }
        PerTable st = STATES.get(tablePos);
        return st != null ? st.smoothHoverSpread[seatIndex][cardIdx] : 0.0F;
    }

    private static void advanceSmooth(PerTable st, int seatIndex, int cardCount, long nowNs) {
        long prevNs = st.lastAnimNs[seatIndex];
        if (prevNs == nowNs) {
            return;
        }
        float dt = prevNs == 0L ? 0.016F : Mth.clamp((nowNs - prevNs) / 1_000_000_000.0F, 0.001F, 0.08F);
        st.lastAnimNs[seatIndex] = nowNs;
        float alpha = Mth.clamp(dt * 14.0F, 0.06F, 0.6F);
        int hovered = st.remoteHoveredIndex[seatIndex];
        int limit = Math.min(MAX_ANIM_CARDS, Math.max(0, cardCount));
        for (int i = 0; i < limit; i++) {
            float tLift = (i == hovered) ? 0.065F : 0.0F;
            float tSpread = HandFanLayout.computeTargetSpread(i, hovered, limit, 0.62F);
            st.smoothHoverLift[seatIndex][i] = Mth.lerp(alpha, st.smoothHoverLift[seatIndex][i], tLift);
            st.smoothHoverSpread[seatIndex][i] = Mth.lerp(alpha, st.smoothHoverSpread[seatIndex][i], tSpread);
        }
    }

    public static void reportLocalHover(@Nullable BlockPos tablePos, int cardIndex) {
        if (tablePos == null) {
            return;
        }
        if (!tablePos.equals(lastHoverTablePos)) {
            lastHoverTablePos = tablePos.immutable();
            lastSentHoverIndex = -1;
            pendingHoverIndex = -1;
            lastHoverSendNs = 0L;
        }
        pendingHoverIndex = cardIndex;
        if (cardIndex == -1 && lastSentHoverIndex != -1) {
            sendHoverNow(tablePos, -1);
            return;
        }
        flushPendingHover(tablePos);
    }

    public static void flushPendingHover(@Nullable BlockPos tablePos) {
        if (tablePos == null || pendingHoverIndex == lastSentHoverIndex) {
            return;
        }
        long now = System.nanoTime();
        if (now - lastHoverSendNs >= HOVER_THROTTLE_NS) {
            sendHoverNow(tablePos, pendingHoverIndex);
        }
    }

    private static void sendHoverNow(BlockPos tablePos, int cardIndex) {
        lastSentHoverIndex = cardIndex;
        lastHoverSendNs = System.nanoTime();
        PacketDistributor.sendToServer(new TableHandHoverC2SPayload(tablePos, cardIndex));
    }

    private static final TableBlockEntityRenderer.FlatCardBatch SHUFFLE_BATCH =
            new TableBlockEntityRenderer.FlatCardBatch();

    /**
     * Renders a lively 3D riffle-shuffle animation for the deck pile (2 halves lifting,
     * splitting apart, interleaving 3 times with tilt, and squaring back into a stack).
     */
    public static void renderDeckShuffleAnimation(PoseStack poseStack,
                                                  MultiBufferSource bufferSource,
                                                  int packedLight,
                                                  float x,
                                                  float baseY,
                                                  float z,
                                                  float progress) {
        float lift = (float) Math.sin(progress * Math.PI) * 0.14F;
        float splitEnv = (float) Math.sin(Math.min(1.0F, progress * 1.15F) * Math.PI);
        float riffle = (float) Math.sin(progress * Math.PI * 6.0F);
        float halfOffset = 0.17F * splitEnv * (0.65F + 0.35F * Math.abs(riffle));

        SHUFFLE_BATCH.clear();
        int layersPerHalf = 5;
        for (int i = 0; i < layersPerHalf; i++) {
            float yLeft = baseY + lift + i * 0.005F + Math.max(0.0F, riffle) * 0.035F * splitEnv;
            float xLeft = x - halfOffset + ((i % 2 == 0) ? -0.004F : 0.004F);
            float rotLeft = -10.0F * splitEnv + riffle * 6.0F * splitEnv;
            SHUFFLE_BATCH.add(null, xLeft, yLeft, z,
                    TableBlockEntityRenderer.CARD_W, TableBlockEntityRenderer.CARD_H, rotLeft, packedLight);

            float yRight = baseY + lift + i * 0.005F + Math.max(0.0F, -riffle) * 0.035F * splitEnv;
            float xRight = x + halfOffset + ((i % 2 == 0) ? 0.004F : -0.004F);
            float rotRight = 10.0F * splitEnv - riffle * 6.0F * splitEnv;
            SHUFFLE_BATCH.add(null, xRight, yRight, z,
                    TableBlockEntityRenderer.CARD_W, TableBlockEntityRenderer.CARD_H, rotRight, packedLight);
        }
        SHUFFLE_BATCH.flush(poseStack, bufferSource);
    }
}
