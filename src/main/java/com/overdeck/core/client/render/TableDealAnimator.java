package com.overdeck.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.util.TableTransformMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Shared client-side 3D card dealing animator for tabletop games hosted inside {@code TableBlockEntityRenderer}.
 * Runs in client-rotated local tabletop space: plays a snappy center deck riffle followed by
 * staggered round-robin face-down cards arcing from the deck to every seated player's hand.
 */
public final class TableDealAnimator {
    private static final long RIFFLE_DURATION_NS = 210_000_000L;
    private static final long FLIGHT_START_OFFSET_NS = 160_000_000L;
    private static final long MAX_WAVE_SPAN_NS = 420_000_000L;
    private static final long BASE_STAGGER_NS = 32_000_000L;
    private static final long FLIGHT_DURATION_NS = 240_000_000L;
    private static final long SOUND_INTERVAL_NS = 95_000_000L;
    private static final float ARC_HEIGHT = 0.17F;
    private static final float OPPONENT_HAND_RADIUS = 1.46F;
    private static final float OPPONENT_HAND_Y = 0.14F;
    private static final int MAX_VISUAL_ROUNDS = 6;

    public record DealSeatTarget(float seatAngleRad, int cardCount, boolean isLocal) {
    }

    private static final class FlyingDealCard {
        final float startX;
        final float startY;
        final float startZ;
        final float endX;
        final float endY;
        final float endZ;
        final float startYawDeg;
        final float endYawDeg;
        final float endTiltDeg;
        final boolean isLocal;
        final long launchNs;
        final long durationNs;
        boolean soundPlayed;

        FlyingDealCard(float startX, float startY, float startZ,
                       float endX, float endY, float endZ,
                       float startYawDeg, float endYawDeg, float endTiltDeg,
                       boolean isLocal, long launchNs, long durationNs) {
            this.startX = startX;
            this.startY = startY;
            this.startZ = startZ;
            this.endX = endX;
            this.endY = endY;
            this.endZ = endZ;
            this.startYawDeg = startYawDeg;
            this.endYawDeg = endYawDeg;
            this.endTiltDeg = endTiltDeg;
            this.isLocal = isLocal;
            this.launchNs = launchNs;
            this.durationNs = durationNs;
        }
    }

    private static final class TableDealState {
        boolean wasDealing = false;
        long dealStartNs = 0L;
        int localTotalCards = 0;
        int localArrivedCards = 0;
        long lastSoundNs = 0L;
        final List<FlyingDealCard> flights = new ArrayList<>();
    }

    private static final Map<BlockPos, TableDealState> STATES = new HashMap<>();

    private TableDealAnimator() {
    }

    public static void clearAll() {
        STATES.clear();
    }

    public static void clear(BlockPos tablePos) {
        if (tablePos != null) {
            STATES.remove(tablePos);
        }
    }

    /**
     * Observes phase transitions and renders the active dealing choreography inside the
     * client-rotated local tabletop {@code poseStack}.
     */
    public static boolean needsTick(@Nullable BlockPos tablePos, boolean inDealingPhase) {
        if (inDealingPhase) {
            return true;
        }
        if (tablePos == null) {
            return false;
        }
        TableDealState st = STATES.get(tablePos);
        return st != null && (st.wasDealing || !st.flights.isEmpty());
    }

    public static void observeAndRender(BlockPos tablePos,
                                        boolean inMatch,
                                        boolean inDealingPhase,
                                        float deckX,
                                        float deckZ,
                                        boolean renderCenterDeck,
                                        List<DealSeatTarget> seats,
                                        float clientAngleDeg,
                                        boolean isActiveOpenTable,
                                        float localHandX,
                                        float localHandY,
                                        float localHandZ,
                                        long nowNs,
                                        PoseStack poseStack,
                                        MultiBufferSource bufferSource,
                                        int packedLight) {
        if (tablePos == null) {
            return;
        }
        if (!inMatch) {
            STATES.remove(tablePos);
            return;
        }

        if (STATES.size() > 16) {
            STATES.clear();
        }
        TableDealState st = STATES.computeIfAbsent(tablePos.immutable(), k -> new TableDealState());

        if (inDealingPhase && !st.wasDealing) {
            spawnDealWave(tablePos, st, deckX, deckZ, seats, clientAngleDeg, isActiveOpenTable,
                    localHandX, localHandY, localHandZ, nowNs);
        }
        st.wasDealing = inDealingPhase;

        if (st.flights.isEmpty() && !inDealingPhase) {
            return;
        }

        // 1. Optional center dealing deck (riffle followed by shrinking stack while cards depart)
        if (renderCenterDeck) {
            long elapsed = nowNs - st.dealStartNs;
            if (elapsed >= 0L && elapsed < RIFFLE_DURATION_NS) {
                float riffleP = elapsed / (float) RIFFLE_DURATION_NS;
                TableVisualSyncState.renderDeckShuffleAnimation(
                        poseStack, bufferSource, packedLight, deckX, 0.004F, deckZ, riffleP);
            } else {
                int unlaunched = 0;
                for (FlyingDealCard fc : st.flights) {
                    if (nowNs < fc.launchNs) {
                        unlaunched++;
                    }
                }
                if (unlaunched > 0 || inDealingPhase) {
                    int layers = Math.max(1, Math.min(9, unlaunched > 0 ? (unlaunched + 2) / 3 : 2));
                    TableBlockEntityRenderer.renderCardStack(
                            poseStack, bufferSource, packedLight, deckX, 0.004F, deckZ, layers, 10.0F);
                }
            }
        }

        // 2. Render in-flight face-down cards and track arrivals
        if (st.flights.isEmpty()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean nearTable = mc.player != null && mc.player.distanceToSqr(
                tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) <= 256.0;

        Iterator<FlyingDealCard> it = st.flights.iterator();
        while (it.hasNext()) {
            FlyingDealCard fc = it.next();
            if (nowNs < fc.launchNs) {
                continue;
            }
            if (!fc.soundPlayed) {
                fc.soundPlayed = true;
                if (nearTable && (nowNs - st.lastSoundNs) >= SOUND_INTERVAL_NS) {
                    st.lastSoundNs = nowNs;
                    float pitch = 1.06F + ((st.localArrivedCards + st.flights.size()) % 4) * 0.04F;
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), pitch, 0.22F));
                }
            }

            float rawT = (nowNs - fc.launchNs) / (float) fc.durationNs;
            if (rawT >= 1.0F) {
                if (fc.isLocal) {
                    st.localArrivedCards++;
                }
                it.remove();
                continue;
            }

            float t = Mth.clamp(rawT, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            float x = Mth.lerp(ease, fc.startX, fc.endX);
            float z = Mth.lerp(ease, fc.startZ, fc.endZ);
            float y = Mth.lerp(ease, fc.startY, fc.endY) + (float) Math.sin(t * Math.PI) * ARC_HEIGHT;
            float yaw = fc.startYawDeg + Mth.wrapDegrees(fc.endYawDeg - fc.startYawDeg) * ease;
            float tiltX = Mth.lerp(ease, 0.0F, fc.endTiltDeg);

            poseStack.pushPose();
            poseStack.translate(x, y, z);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            if (Math.abs(tiltX) > 0.1F) {
                poseStack.mulPose(Axis.XP.rotationDegrees(tiltX));
            }
            TableBlockEntityRenderer.renderCardQuad3D(
                    poseStack, bufferSource, null,
                    TableBlockEntityRenderer.CARD_W, TableBlockEntityRenderer.CARD_H,
                    LightTexture.FULL_BRIGHT, 255, 255, 255, 255);
            poseStack.popPose();
        }
    }

    /**
     * Returns how many cards of the local player's 3D hand should be displayed right now,
     * revealing cards progressively as each dealt card arrives during the dealing animation.
     */
    public static int getLocalVisibleHandCount(BlockPos tablePos, int totalHandSize, long nowNs) {
        if (tablePos == null || totalHandSize <= 0) {
            return Math.max(0, totalHandSize);
        }
        TableDealState st = STATES.get(tablePos);
        if (st == null || st.localTotalCards <= 0 || st.flights.isEmpty()) {
            return totalHandSize;
        }
        int arrived = st.localArrivedCards;
        for (FlyingDealCard fc : st.flights) {
            if (fc.isLocal && nowNs >= fc.launchNs) {
                float rawT = (nowNs - fc.launchNs) / (float) fc.durationNs;
                if (rawT >= 0.88F) {
                    arrived++;
                }
            }
        }
        float frac = Mth.clamp(arrived / (float) st.localTotalCards, 0.0F, 1.0F);
        return Mth.clamp(Math.round(totalHandSize * frac), 0, totalHandSize);
    }

    private static void spawnDealWave(BlockPos tablePos,
                                      TableDealState st,
                                      float deckX,
                                      float deckZ,
                                      List<DealSeatTarget> seats,
                                      float clientAngleDeg,
                                      boolean isActiveOpenTable,
                                      float localHandX,
                                      float localHandY,
                                      float localHandZ,
                                      long nowNs) {
        st.flights.clear();
        st.dealStartNs = nowNs;
        st.localTotalCards = 0;
        st.localArrivedCards = 0;
        st.lastSoundNs = 0L;

        if (seats == null || seats.isEmpty()) {
            return;
        }

        int maxCards = 0;
        for (DealSeatTarget seat : seats) {
            maxCards = Math.max(maxCards, seat.cardCount());
        }
        int visualRounds = Math.min(Math.max(1, maxCards), MAX_VISUAL_ROUNDS);

        int totalCards = 0;
        for (int r = 0; r < visualRounds; r++) {
            for (DealSeatTarget seat : seats) {
                if (seat.cardCount() <= 0 || r < seat.cardCount()) {
                    totalCards++;
                }
            }
        }
        if (totalCards <= 0) {
            return;
        }

        float oppRadiusX = TableClientTransform.getLocalOuterHalfWidth(tablePos, clientAngleDeg) + 0.14F;
        float oppRadiusZ = TableClientTransform.getLocalOuterHalfDepth(tablePos, clientAngleDeg) + 0.14F;

        long staggerNs = Math.min(BASE_STAGGER_NS, MAX_WAVE_SPAN_NS / Math.max(1, totalCards));
        int idx = 0;
        for (int r = 0; r < visualRounds; r++) {
            for (DealSeatTarget seat : seats) {
                if (seat.cardCount() > 0 && r >= seat.cardCount()) {
                    continue;
                }
                TableTransformMath.Vec3d dir =
                        TableTransformMath.seatAzimuthToLocalDir(seat.seatAngleRad(), clientAngleDeg);
                float ux = (float) dir.x();
                float uz = (float) dir.z();

                float endX;
                float endY;
                float endZ;
                float endYaw;
                float endTilt;
                boolean toLocalHand = seat.isLocal() && isActiveOpenTable;
                if (toLocalHand) {
                    float spread = ((r / (float) Math.max(1, visualRounds - 1)) - 0.5F) * 0.45F;
                    endX = localHandX + spread;
                    endY = localHandY;
                    endZ = localHandZ;
                    endYaw = -spread * 16.0F;
                    endTilt = 26.0F;
                    st.localTotalCards++;
                } else {
                    endX = ux * oppRadiusX;
                    endY = OPPONENT_HAND_Y;
                    endZ = uz * oppRadiusZ;
                    endYaw = (float) Math.toDegrees(Math.atan2(ux, uz));
                    endTilt = 12.0F;
                }

                float startYaw = 10.0F + ((idx % 3) - 1) * 5.0F;
                long launchNs = nowNs + FLIGHT_START_OFFSET_NS + idx * staggerNs;
                st.flights.add(new FlyingDealCard(
                        deckX, 0.040F, deckZ,
                        endX, endY, endZ,
                        startYaw, endYaw, endTilt,
                        toLocalHand, launchNs, FLIGHT_DURATION_NS));
                idx++;
            }
        }
    }
}
