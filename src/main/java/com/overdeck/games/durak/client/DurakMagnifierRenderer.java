package com.overdeck.games.durak.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TablePropsRenderer;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGamePhase;
import com.overdeck.games.durak.engine.DurakWorldRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Procedural 3D tabletop renderer for the Durak bluff-inspection magnifier:
 * - Fixed side-table dispenser base with 6 progressive damage stages (0..5, private to owner)
 * - Flying player copies with smooth lerp, inertial handle tilt, idle bob, seat color rim,
 *   mini hand icon, billboard owner badge, and anti-z-fighting height offset
 * - Private focus light spot, foreign-pair lock icon + shake, bluff-caught stamp + ring + '!'
 * - Private miss crack flash, glass shard bursts, and rising outlined floating text
 */
final class DurakMagnifierRenderer {
    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    private static final int[][] SEAT_COLORS = {
            {245, 178, 62},   // Seat 0: Gold
            {82, 206, 255},   // Seat 1: Cyan
            {112, 232, 134},  // Seat 2: Emerald
            {255, 118, 128},  // Seat 3: Coral
            {196, 138, 255},  // Seat 4: Violet
            {255, 224, 116}   // Seat 5: Warm Yellow
    };

    static int[] getSeatColor(int seatIndex) {
        return SEAT_COLORS[Math.floorMod(seatIndex, SEAT_COLORS.length)];
    }

    private static final class HolderAnim {
        UUID uuid;
        String name;
        int seatIndex;
        boolean isBot;
        float x;
        float z;
        float targetX;
        float targetZ;
        float vx;
        float vz;
        long pickupStartNs;
        long dropStartNs; // 0 if active
        boolean dropping;
        long stampStartNs;
        long greenGlintStartNs;
    }

    private record RingEffect(float x, float z, long startNs) {
    }

    private record CaughtFlashEffect(float x, float z, float rotYDeg, long startNs) {
    }

    private record ShardParticle(float x, float y, float z, float vx, float vy, float vz,
                                 float size, float rot, long startNs, long durationNs) {
    }

    private record FloatingTextEffect(float x, float z, String text, int color, long startNs, long durationNs) {
    }

    private static final Map<UUID, HolderAnim> holderAnims = new HashMap<>();
    private static final Map<UUID, float[]> liveCursorTargets = new HashMap<>();
    private static final Set<UUID> seenHoldersScratch = new HashSet<>();
    private static final List<RingEffect> ringEffects = new ArrayList<>();
    private static final List<CaughtFlashEffect> caughtFlashes = new ArrayList<>();
    private static final List<ShardParticle> shards = new ArrayList<>();
    private static final List<FloatingTextEffect> floatingTexts = new ArrayList<>();

    private static float baseAlpha = 1.0F;
    private static float holdHighlightAlpha = 0.0F;
    private static float lockFadeAlpha = 0.0F;
    private static long lockShakeStartNs = 0L;
    private static long missShakeStartNs = 0L;
    private static long missShakeDurationNs = 140_000_000L;
    private static long crackFlashStartNs = 0L;
    private static long lockedBaseGlintStartNs = 0L;
    private static long restoreGlintStartNs = 0L;
    private static long lastFrameNs = 0L;

    private static final Map<BlockPos, Long> lastFrameNsByTable = new HashMap<>();
    @Nullable
    private static BlockPos lastActiveMagnifierTablePos;

    private DurakMagnifierRenderer() {
    }

    static void clear() {
        holderAnims.clear();
        liveCursorTargets.clear();
        seenHoldersScratch.clear();
        ringEffects.clear();
        caughtFlashes.clear();
        shards.clear();
        floatingTexts.clear();
        lastFrameNsByTable.clear();
        lastActiveMagnifierTablePos = null;
        baseAlpha = 1.0F;
        holdHighlightAlpha = 0.0F;
        lockFadeAlpha = 0.0F;
        lockShakeStartNs = 0L;
        missShakeStartNs = 0L;
        crackFlashStartNs = 0L;
        lockedBaseGlintStartNs = 0L;
        restoreGlintStartNs = 0L;
        lastFrameNs = 0L;
    }

    static void clear(@Nullable BlockPos tablePos) {
        if (tablePos == null) {
            clear();
            return;
        }
        lastFrameNsByTable.remove(tablePos);
        if (lastActiveMagnifierTablePos != null && lastActiveMagnifierTablePos.equals(tablePos)) {
            clear();
        }
    }

    static void onRemoteCursorMove(@Nullable BlockPos tablePos, @Nullable UUID holderUuid, float tableX, float tableZ) {
        if (holderUuid == null) {
            return;
        }
        float[] pos = liveCursorTargets.computeIfAbsent(holderUuid, k -> new float[2]);
        pos[0] = tableX;
        pos[1] = tableZ;
    }

    static float getHoldHighlightAlpha() {
        return holdHighlightAlpha;
    }

    static void triggerForeignLockShake() {
        lockShakeStartNs = System.nanoTime();
    }

    static void triggerLockedBaseGlint() {
        lockedBaseGlintStartNs = System.nanoTime();
    }

    static void triggerRestoreGlint() {
        restoreGlintStartNs = System.nanoTime();
    }

    static void triggerBluffCaughtVfx(@Nullable DurakClientSnapshot snap,
                                      int slotIndex,
                                      boolean isDefenseCard,
                                      @Nullable UUID inspectorUuid,
                                      boolean isLocalInspector) {
        long now = System.nanoTime();
        float[] pos = resolveSlotCardPos(snap, slotIndex, isDefenseCard);
        ringEffects.add(new RingEffect(pos[0], pos[1], now));
        caughtFlashes.add(new CaughtFlashEffect(pos[0], pos[1], pos[2], now));
        if (inspectorUuid != null) {
            HolderAnim ha = holderAnims.get(inspectorUuid);
            if (ha != null) {
                ha.stampStartNs = now;
                if (isLocalInspector) {
                    ha.greenGlintStartNs = now;
                }
            }
        }
    }

    static void triggerPrivateMissVfx(@Nullable DurakClientSnapshot snap,
                                      @Nullable UUID localUuid,
                                      int slotIndex,
                                      boolean isDefenseCard,
                                      int missesNow,
                                      int maxMisses,
                                      boolean locked) {
        long now = System.nanoTime();
        missShakeStartNs = now;
        missShakeDurationNs = locked ? 180_000_000L : 140_000_000L;
        crackFlashStartNs = now;

        float[] cardPos = resolveSlotCardPos(snap, slotIndex, isDefenseCard);
        float lensX = cardPos[0];
        float lensZ = cardPos[1];
        if (localUuid != null && holderAnims.containsKey(localUuid)) {
            HolderAnim ha = holderAnims.get(localUuid);
            lensX = ha.x;
            lensZ = ha.z;
        }

        int count = locked ? 9 : 4;
        long shardDur = locked ? 300_000_000L : 220_000_000L;
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count + (Math.random() - 0.5) * 0.45;
            float speed = (locked ? 0.55F : 0.36F) + (float) Math.random() * 0.25F;
            float vy = 0.28F + (float) Math.random() * 0.24F;
            float sz = (locked ? 0.022F : 0.016F) + (float) Math.random() * 0.010F;
            shards.add(new ShardParticle(
                    lensX, 0.14F, lensZ,
                    (float) Math.cos(ang) * speed, vy, (float) Math.sin(ang) * speed,
                    sz, (float) (Math.random() * 360.0), now, shardDur));
        }

        String text = locked
                ? I18n.get("gui.overdeck.magnifier.honest_broken", missesNow, maxMisses)
                : I18n.get("gui.overdeck.magnifier.honest_miss", missesNow, maxMisses);
        int color = switch (missesNow) {
            case 1, 2 -> 0xFFFFE44D; // yellow
            case 3 -> 0xFFFF9830;    // orange
            case 4 -> 0xFFFF4040;    // bright red
            default -> 0xFFFF2828;   // deep bright red (5/5)
        };
        long textDur = locked ? 1_500_000_000L : 1_300_000_000L;
        floatingTexts.add(new FloatingTextEffect(cardPos[0], cardPos[1], text, color, now, textDur));
    }

    private static float[] resolveSlotCardPos(@Nullable DurakClientSnapshot snap, int slotIndex, boolean isDefenseCard) {
        int count = snap != null ? snap.tableSlots().size() : 0;
        if (count > 0 && slotIndex >= 0 && slotIndex < count) {
            DurakTable3DInteraction.SlotPose sp = DurakTable3DInteraction.computeSlotPose(slotIndex, count);
            float x = sp.x() + (isDefenseCard ? DurakTable3DInteraction.DEFENSE_OFFSET_X : 0.0F);
            float z = sp.z() + (isDefenseCard ? DurakTable3DInteraction.DEFENSE_OFFSET_Z : 0.0F);
            float rot = sp.rotYDeg() + (isDefenseCard ? DurakTable3DInteraction.DEFENSE_ROT_DEG : 0.0F);
            return new float[]{x, z, rot};
        }
        return new float[]{0.0F, 0.0F, 0.0F};
    }

    static void renderAll(BlockPos tablePos,
                          DurakWorldRenderState state,
                          @Nullable DurakClientSnapshot snap,
                          boolean isActiveOpenTable,
                          float clientAngle,
                          PoseStack poseStack,
                          MultiBufferSource bufferSource,
                          int packedLight,
                          long nowNs) {
        boolean showMagnifier = state.bluffEnabled() && DurakTable3DInteraction.isActiveBoutPhase(state.phase());
        BlockPos key = tablePos.immutable();
        Long prevNs = lastFrameNsByTable.put(key, nowNs);
        if (lastFrameNsByTable.size() > 32) {
            lastFrameNsByTable.clear();
            lastFrameNsByTable.put(key, nowNs);
        }
        float dt = prevNs == null ? 0.016F : Mth.clamp((nowNs - prevNs) / 1_000_000_000.0F, 0.001F, 0.1F);
        lastFrameNs = nowNs;
        if (showMagnifier || isActiveOpenTable) {
            lastActiveMagnifierTablePos = key;
        }

        Minecraft mc = Minecraft.getInstance();
        UUID localUuid = snap != null ? snap.viewerUuid() : (mc.player != null ? mc.player.getUUID() : null);
        boolean localHolding = isActiveOpenTable && snap != null && snap.holdingMagnifier() && showMagnifier;
        int localDamageStage = (isActiveOpenTable && snap != null && !snap.spectator())
                ? Mth.clamp(snap.magnifierMissesThisGame(), 0, Math.max(1, snap.maxMagnifierMisses()))
                : 0;
        boolean localLocked = isActiveOpenTable && snap != null && !snap.spectator()
                && snap.magnifierMissesThisGame() >= snap.maxMagnifierMisses();

        // Smooth base alpha (0.35 when holding locally, 1.0 otherwise)
        float targetBaseAlpha = localHolding ? 0.35F : 1.0F;
        baseAlpha = Mth.lerp(Mth.clamp(dt * 12.0F, 0.05F, 0.5F), baseAlpha, targetBaseAlpha);

        // Smooth accessible-cards highlight alpha (120 ms fade)
        float hlStep = dt / 0.12F;
        holdHighlightAlpha = localHolding
                ? Math.min(1.0F, holdHighlightAlpha + hlStep)
                : Math.max(0.0F, holdHighlightAlpha - hlStep);

        // Sync active holder animations with world state (and play pickup sound for remote players)
        float baseX = DurakTable3DInteraction.magnifierBaseX(tablePos, clientAngle);
        float baseZ = DurakTable3DInteraction.magnifierBaseZ(tablePos, clientAngle);
        float maxRemoteX = TableClientTransform.getLocalInnerHalfWidth(tablePos, clientAngle) - 0.12F;
        float maxRemoteZ = TableClientTransform.getLocalInnerHalfDepth(tablePos, clientAngle) - 0.12F;
        syncHolders(state, localUuid, localHolding, showMagnifier, baseX, baseZ, maxRemoteX, maxRemoteZ, nowNs, dt);

        // Determine local hover target status for focus / lock icon
        int hoveredSlot = (localHolding && isActiveOpenTable) ? DurakTable3DInteraction.getHoveredSlotIndex() : -1;
        boolean hoveredDef = DurakTable3DInteraction.isHoveredSlotDefense();
        boolean hoveringAllowedCard = localHolding && hoveredSlot >= 0
                && DurakTable3DInteraction.canClientInspectSlot(snap, hoveredSlot, hoveredDef);
        boolean hoveringForeignCard = localHolding && hoveredSlot >= 0 && !hoveringAllowedCard;

        float lockStep = dt / 0.08F; // 80 ms fade-in
        lockFadeAlpha = hoveringForeignCard
                ? Math.min(1.0F, lockFadeAlpha + lockStep)
                : Math.max(0.0F, lockFadeAlpha - lockStep * 1.5F);

        // 1. Base magnifier dispenser on side of table
        if (showMagnifier) {
            renderBaseMagnifier(baseX, baseZ, localDamageStage, localLocked,
                    isActiveOpenTable && DurakTable3DInteraction.isHoveredMagnifierBase(),
                    poseStack, bufferSource, packedLight, nowNs);
        }

        // 2. Expanding bluff-caught rings & '!' flashes on playfield
        renderCaughtEffects(poseStack, bufferSource, clientAngle, nowNs);

        // 3. Flying magnifier copies for all holders (including dropping animations)
        if (!holderAnims.isEmpty()) {
            renderFlyingHolders(tablePos, state, clientAngle, localUuid, localDamageStage,
                    hoveringAllowedCard, hoveringForeignCard, poseStack, bufferSource, packedLight, nowNs);
        }

        // 4. Private glass shard bursts
        renderShards(poseStack, bufferSource, nowNs);

        // 5. Private rising floating text ("Честная карта · 1/5" .. "5/5 · Лупа разбита")
        renderFloatingTexts(poseStack, bufferSource, clientAngle, nowNs);
    }

    private static void syncHolders(DurakWorldRenderState state,
                                    @Nullable UUID localUuid,
                                    boolean localHolding,
                                    boolean showMagnifier,
                                    float baseX,
                                    float baseZ,
                                    float maxRemoteX,
                                    float maxRemoteZ,
                                    long nowNs,
                                    float dt) {
        Set<UUID> seen = seenHoldersScratch;
        seen.clear();
        if (showMagnifier && state.magnifierHolders() != null) {
            for (DurakWorldRenderState.MagnifierHolderVisual hv : state.magnifierHolders()) {
                seen.add(hv.playerUuid());
                HolderAnim ha = holderAnims.get(hv.playerUuid());
                boolean isLocal = Objects.equals(hv.playerUuid(), localUuid);
                float[] liveCursor = !isLocal ? liveCursorTargets.get(hv.playerUuid()) : null;
                float tx;
                float tz;
                if (isLocal && localHolding && DurakTable3DInteraction.hasCursorOnTable()) {
                    tx = DurakTable3DInteraction.getCursorTableX();
                    tz = DurakTable3DInteraction.getCursorTableZ();
                } else {
                    float rawX = liveCursor != null ? liveCursor[0] : hv.tableX();
                    float rawZ = liveCursor != null ? liveCursor[1] : hv.tableZ();
                    tx = Mth.clamp(rawX, -maxRemoteX, maxRemoteX);
                    tz = Mth.clamp(rawZ, -maxRemoteZ, maxRemoteZ);
                }
                if (ha == null || ha.dropping) {
                    ha = new HolderAnim();
                    ha.uuid = hv.playerUuid();
                    ha.name = hv.displayName();
                    ha.seatIndex = Math.max(0, hv.seatIndex());
                    ha.isBot = hv.isBot();
                    ha.x = baseX;
                    ha.z = baseZ;
                    ha.targetX = tx;
                    ha.targetZ = tz;
                    ha.pickupStartNs = nowNs;
                    ha.dropping = false;
                    holderAnims.put(hv.playerUuid(), ha);
                    if (!isLocal) {
                        // Quieter pickup sound for other players/bots at the table
                        Minecraft.getInstance().getSoundManager().play(
                                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                        SoundEvents.SPYGLASS_USE, 1.15F, 0.32F));
                    }
                } else {
                    ha.name = hv.displayName();
                    ha.seatIndex = Math.max(0, hv.seatIndex());
                    ha.isBot = hv.isBot();
                    ha.targetX = tx;
                    ha.targetZ = tz;
                }
            }
        }

        // Frame-rate normalized ~0.28 lerp per 60fps frame
        float lerpFactor = 1.0F - (float) Math.pow(1.0 - 0.28, dt * 60.0);
        lerpFactor = Mth.clamp(lerpFactor, 0.08F, 0.65F);

        Iterator<Map.Entry<UUID, HolderAnim>> it = holderAnims.entrySet().iterator();
        while (it.hasNext()) {
            HolderAnim ha = it.next().getValue();
            if (!seen.contains(ha.uuid)) {
                liveCursorTargets.remove(ha.uuid);
                if (!ha.dropping) {
                    ha.dropping = true;
                    ha.dropStartNs = nowNs;
                    ha.targetX = baseX;
                    ha.targetZ = baseZ;
                }
                float dropP = (nowNs - ha.dropStartNs) / 150_000_000.0F;
                if (dropP >= 1.0F) {
                    it.remove();
                    continue;
                }
            }
            float prevX = ha.x;
            float prevZ = ha.z;
            ha.x = Mth.lerp(lerpFactor, ha.x, ha.targetX);
            ha.z = Mth.lerp(lerpFactor, ha.z, ha.targetZ);
            ha.vx = (ha.x - prevX) / Math.max(0.004F, dt);
            ha.vz = (ha.z - prevZ) / Math.max(0.004F, dt);
        }
    }

    private static void renderBaseMagnifier(float bx,
                                            float bz,
                                            int damageStage,
                                            boolean locked,
                                            boolean hovered,
                                            PoseStack poseStack,
                                            MultiBufferSource bufferSource,
                                            int packedLight,
                                            long nowNs) {
        float lift = (!locked && hovered) ? 0.008F : 0.0F;

        // Stitched leather resting pad in the bottom-left peripheral corner
        TablePropsRenderer.renderLeatherPad(poseStack, bufferSource, packedLight,
                bx, bz, 0.28F, 0.38F, DurakTable3DInteraction.MAGNIFIER_BASE_YAW_DEG);

        poseStack.pushPose();
        poseStack.translate(bx, 0.014F + lift, bz);
        poseStack.mulPose(Axis.YP.rotationDegrees(DurakTable3DInteraction.MAGNIFIER_BASE_YAW_DEG));

        // Soft hover halo under base (above leather pad surface)
        if (hovered && !locked) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0082F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    0.26F, 0.36F, LightTexture.FULL_BRIGHT, 255, 224, 130, 115);
            poseStack.popPose();
        }

        // Restore green-gold glint (250 ms at start of new round if damaged in previous game)
        float restoreP = (nowNs - restoreGlintStartNs) / 250_000_000.0F;
        if (restoreGlintStartNs > 0L && restoreP >= 0.0F && restoreP < 1.0F) {
            int gAlpha = Math.round(180 * (1.0F - restoreP));
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.025F, -0.04F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    0.22F + 0.12F * restoreP, 0.22F + 0.12F * restoreP,
                    LightTexture.FULL_BRIGHT, 145, 255, 145, gAlpha);
            poseStack.popPose();
        }

        // Locked red glint on hover/click
        boolean redGlint = false;
        if (locked) {
            float glintP = (nowNs - lockedBaseGlintStartNs) / 240_000_000.0F;
            redGlint = hovered || (lockedBaseGlintStartNs > 0L && glintP >= 0.0F && glintP < 1.0F);
        }

        renderMagnifierModel(poseStack, bufferSource, packedLight, damageStage, baseAlpha,
                null, false, false, redGlint, false, 0.0F, 0.0F, nowNs);

        poseStack.popPose();
    }

    private static Vec3 resolveSeatWorldOffset(BlockPos tablePos, DurakWorldRenderState state, int seatIndex) {
        Minecraft mc = Minecraft.getInstance();
        List<TableChairSlots.Slot> slots = TableChairSlots.getSlotsForTable(mc.level, tablePos);
        if (seatIndex >= 0 && seatIndex < slots.size()) {
            TableChairSlots.Slot slot = slots.get(seatIndex);
            return new Vec3(slot.dx(), 0.0, slot.dz());
        }
        if (state.seats() != null) {
            for (DurakWorldRenderState.SeatVisual sv : state.seats()) {
                if (sv.chairSlotIndex() == seatIndex && Float.isFinite(sv.angleRad())) {
                    TableChairSlots.Slot slot = TableChairSlots.findClosestSlotToAngle(slots, sv.angleRad());
                    return new Vec3(slot.dx(), 0.0, slot.dz());
                }
            }
        }
        TableChairSlots.Slot fallback = slots.get(Math.floorMod(seatIndex, slots.size()));
        return new Vec3(fallback.dx(), 0.0, fallback.dz());
    }

    private static void renderFlyingHolders(BlockPos tablePos,
                                            DurakWorldRenderState state,
                                            float clientAngle,
                                            @Nullable UUID localUuid,
                                            int localDamageStage,
                                            boolean hoveringAllowedCard,
                                            boolean hoveringForeignCard,
                                            PoseStack poseStack,
                                            MultiBufferSource bufferSource,
                                            int packedLight,
                                            long nowNs) {
        for (HolderAnim ha : holderAnims.values()) {
            renderSingleFlyingHolder(tablePos, state, clientAngle, localUuid, localDamageStage,
                    hoveringAllowedCard, hoveringForeignCard, ha, poseStack, bufferSource, packedLight, nowNs);
        }
    }

    private static void renderSingleFlyingHolder(BlockPos tablePos,
                                                 DurakWorldRenderState state,
                                                 float clientAngle,
                                                 @Nullable UUID localUuid,
                                                 int localDamageStage,
                                                 boolean hoveringAllowedCard,
                                                 boolean hoveringForeignCard,
                                                 HolderAnim ha,
                                                 PoseStack poseStack,
                                                 MultiBufferSource bufferSource,
                                                 int packedLight,
                                                 long nowNs) {
        boolean isLocal = Objects.equals(ha.uuid, localUuid);
        int damageStage = isLocal ? localDamageStage : 0; // Others ALWAYS see undamaged stage 0

        float pickupP = Mth.clamp((nowNs - ha.pickupStartNs) / 180_000_000.0F, 0.0F, 1.0F);
        float easePickup = easeOutBack(pickupP);
        float dropP = ha.dropping ? Mth.clamp((nowNs - ha.dropStartNs) / 150_000_000.0F, 0.0F, 1.0F) : 0.0F;
        float easeDrop = dropP * dropP;

        float scale = ha.dropping ? Mth.lerp(easeDrop, 1.0F, 0.6F) : Mth.lerp(pickupP, 0.85F, 1.0F);
        float alpha = ha.dropping ? (1.0F - easeDrop) : 1.0F;

        float bob = (float) Math.sin((nowNs / 1_500_000_000.0) * Math.PI * 2.0 + ha.seatIndex) * 0.008F;
        float y = 0.14F + (float) Math.sin(pickupP * Math.PI) * 0.12F + ha.seatIndex * 0.015F + bob;
        if (ha.dropping) {
            y = Mth.lerp(easeDrop, y, 0.02F);
        }
        if (isLocal && !ha.dropping && hoveringAllowedCard) {
            y -= 0.03F;
            scale *= 1.10F;
        }

        float stampAgeMs = (nowNs - ha.stampStartNs) / 1_000_000.0F;
        if (ha.stampStartNs > 0L && stampAgeMs >= 0.0F && stampAgeMs < 240.0F) {
            if (stampAgeMs < 60.0F) {
                y -= 0.04F * (stampAgeMs / 60.0F);
            } else {
                float bounce = (float) Math.sin(((stampAgeMs - 60.0F) / 180.0F) * Math.PI);
                y += 0.045F * bounce;
                scale *= 1.0F + 0.25F * bounce;
            }
        }

        float jitterX = (isLocal && !ha.dropping && damageStage == 4)
                ? (float) Math.sin(nowNs / 22_000_000.0) * 0.0032F : 0.0F;
        float jitterZ = (isLocal && !ha.dropping && damageStage == 4)
                ? (float) Math.cos(nowNs / 19_000_000.0) * 0.0032F : 0.0F;

        float lockShakeX = 0.0F;
        boolean lockOrangeFlash = false;
        if (isLocal && lockShakeStartNs > 0L) {
            float p = (nowNs - lockShakeStartNs) / 180_000_000.0F;
            if (p >= 0.0F && p < 1.0F) {
                lockShakeX = (float) Math.sin(p * Math.PI * 4.0) * 0.02F * (1.0F - p);
                lockOrangeFlash = p < 0.65F;
            }
        }
        float missShakeX = computeMissShakeX(isLocal, nowNs);

        float renderX = ha.x + jitterX + lockShakeX + missShakeX;
        float renderZ = ha.z + jitterZ;
        int[] seatRgb = getSeatColor(ha.seatIndex);

        if (!ha.dropping) {
            renderSeatContourUnderLens(poseStack, bufferSource, renderX, renderZ, ha.seatIndex, seatRgb, ha.isBot, alpha);
        }
        if (isLocal && !ha.dropping && hoveringAllowedCard) {
            renderLightSpot(poseStack, bufferSource, renderX, renderZ,
                    damageStage >= 3 ? 0.145F : 0.175F,
                    damageStage >= 3 ? 0.42F : 0.72F,
                    damageStage >= 3);
        }

        Vec3 seatWorld = resolveSeatWorldOffset(tablePos, state, ha.seatIndex);
        Vec3 seatLocal = TableClientTransform.worldDirToLocal(seatWorld, clientAngle);
        float toSeatX = (float) seatLocal.x - renderX;
        float toSeatZ = (float) seatLocal.z - renderZ;
        float handleYawRad = (toSeatX * toSeatX + toSeatZ * toSeatZ > 1e-4F) ? (float) Math.atan2(toSeatX, toSeatZ) : 0.0F;

        float cosY = (float) Math.cos(-handleYawRad);
        float sinY = (float) Math.sin(-handleYawRad);
        float localVx = ha.vx * cosY + ha.vz * sinY;
        float localVz = -ha.vx * sinY + ha.vz * cosY;
        float tiltZ = Mth.clamp(-localVx * 6.5F, -12.0F, 12.0F);
        float tiltX = 35.0F * easePickup + Mth.clamp(localVz * 6.5F, -12.0F, 12.0F);

        float greenGlint = computePulseDecay(isLocal, ha.greenGlintStartNs, 250_000_000.0F, nowNs);
        float crackFlash = computePulseDecay(isLocal, crackFlashStartNs, 200_000_000.0F, nowNs);

        poseStack.pushPose();
        poseStack.translate(renderX, y, renderZ);
        poseStack.mulPose(Axis.YP.rotation(handleYawRad));
        poseStack.scale(scale, scale, scale);
        poseStack.mulPose(Axis.XP.rotationDegrees(tiltX));
        poseStack.mulPose(Axis.ZP.rotationDegrees(tiltZ));
        renderMagnifierModel(poseStack, bufferSource, packedLight, damageStage, alpha,
                seatRgb, true, ha.isBot, false, isLocal && !ha.dropping && hoveringForeignCard,
                greenGlint, crackFlash, nowNs);
        poseStack.popPose();

        if (isLocal && !ha.dropping && lockFadeAlpha > 0.02F) {
            renderLockBillboard(poseStack, bufferSource, clientAngle,
                    renderX, y + 0.13F, renderZ, lockFadeAlpha, lockOrangeFlash);
        }
        if (!ha.dropping && ha.name != null && !ha.name.isBlank()) {
            renderOwnerBadgeHorizontal(poseStack, bufferSource, ha.name, ha.isBot, seatRgb,
                    renderX, 0.024F + ha.seatIndex * 0.0025F, renderZ + 0.145F);
        }
    }

    private static float computeMissShakeX(boolean isLocal, long nowNs) {
        if (!isLocal || missShakeStartNs <= 0L) {
            return 0.0F;
        }
        float p = (nowNs - missShakeStartNs) / (float) missShakeDurationNs;
        if (p < 0.0F || p >= 1.0F) {
            return 0.0F;
        }
        float amp = (missShakeDurationNs > 150_000_000L) ? 0.032F : 0.022F;
        return (float) Math.sin(p * Math.PI * 5.0) * amp * (1.0F - p);
    }

    private static float computePulseDecay(boolean isLocal, long startNs, float durationNs, long nowNs) {
        if (!isLocal || startNs <= 0L) {
            return 0.0F;
        }
        float p = (nowNs - startNs) / durationNs;
        return (p >= 0.0F && p < 1.0F) ? (1.0F - p) : 0.0F;
    }

    /**
     * Renders the 3D procedural magnifier (brass/wood handle, rim, seat glow ring, hand grip icon,
     * and 6-stage progressive glass lens with cracks/shatter).
     */
    private static void renderMagnifierModel(PoseStack poseStack,
                                             MultiBufferSource bufferSource,
                                             int packedLight,
                                             int damageStage,
                                             float alpha,
                                             @Nullable int[] seatRgb,
                                             boolean showHandIcon,
                                             boolean isBot,
                                             boolean redLockedGlint,
                                             boolean dimLens,
                                             float greenGlint,
                                             float crackFlash,
                                             long nowNs) {
        int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255);
        if (a <= 4) {
            return;
        }
        boolean broken = damageStage >= 5;
        int rimR = broken ? (redLockedGlint ? 190 : 120) : (damageStage == 4 ? 195 : 214);
        int rimG = broken ? (redLockedGlint ? 54 : 114) : (damageStage == 4 ? 118 : 174);
        int rimB = broken ? (redLockedGlint ? 54 : 116) : (damageStage == 4 ? 86 : 78);
        if (isBot && !broken) {
            float ghostPulse = 0.28F + 0.12F * (float) Math.sin(nowNs / 320_000_000.0);
            rimR = Math.round(Mth.lerp(ghostPulse, rimR, TableParticipantRenderer.GHOST_R * 255.0F));
            rimG = Math.round(Mth.lerp(ghostPulse, rimG, TableParticipantRenderer.GHOST_G * 255.0F));
            rimB = Math.round(Mth.lerp(ghostPulse, rimB, TableParticipantRenderer.GHOST_B * 255.0F));
        }

        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        Matrix4f mat = poseStack.last().pose();
        float lensZ = -0.05F;

        renderMagnifierRim(poseStack, vc, lensZ, rimR, rimG, rimB, a, packedLight, damageStage, broken, seatRgb);
        renderMagnifierHandleAndGrip(vc, mat, rimR, rimG, rimB, a, packedLight, broken, showHandIcon, isBot, seatRgb);
        renderMagnifierLens(poseStack, vc, mat, lensZ, a, packedLight, damageStage, broken,
                redLockedGlint, dimLens, greenGlint, crackFlash);
    }

    private static void renderMagnifierRim(PoseStack poseStack, VertexConsumer vc, float lensZ,
                                           int rimR, int rimG, int rimB, int a, int packedLight,
                                           int damageStage, boolean broken, @Nullable int[] seatRgb) {
        float rMid = (0.092F + 0.072F) * 0.5F;
        int segs = 12;
        float segLen = 0.044F;
        float segThick = 0.018F;
        for (int i = 0; i < segs; i++) {
            double aMid = (Math.PI * 2.0 * (i + 0.5)) / segs;
            float cx = (float) Math.cos(aMid) * rMid;
            float cz = lensZ + (float) Math.sin(aMid) * rMid;
            poseStack.pushPose();
            poseStack.translate(cx, 0.0F, cz);
            poseStack.mulPose(Axis.YP.rotation((float) -aMid));
            Matrix4f segMat = poseStack.last().pose();
            drawBox(vc, segMat, -segThick * 0.5F, -0.008F, -segLen * 0.5F,
                    segThick * 0.5F, 0.012F, segLen * 0.5F, rimR, rimG, rimB, a, packedLight);
            if (broken || damageStage == 4) {
                drawBox(vc, segMat, segThick * 0.35F, -0.009F, -segLen * 0.52F,
                        segThick * 0.65F, 0.013F, segLen * 0.52F,
                        broken ? 175 : 220, broken ? 36 : 70, broken ? 36 : 58,
                        Math.round(a * (broken ? 0.90F : 0.65F)), LightTexture.FULL_BRIGHT);
            }
            if (seatRgb != null) {
                drawBox(vc, segMat, segThick * 0.35F, -0.004F, -segLen * 0.52F,
                        segThick * 0.72F, 0.008F, segLen * 0.52F,
                        seatRgb[0], seatRgb[1], seatRgb[2], Math.round(a * 0.88F), LightTexture.FULL_BRIGHT);
            }
            poseStack.popPose();
        }
    }

    private static void renderMagnifierHandleAndGrip(VertexConsumer vc, Matrix4f mat,
                                                     int rimR, int rimG, int rimB, int a, int packedLight,
                                                     boolean broken, boolean showHandIcon, boolean isBot,
                                                     @Nullable int[] seatRgb) {
        int handleR = broken ? 95 : 112;
        int handleG = broken ? 92 : 66;
        int handleB = broken ? 92 : 38;
        drawBox(vc, mat, -0.016F, -0.007F, 0.040F, 0.016F, 0.009F, 0.068F, rimR, rimG, rimB, a, packedLight);
        drawBox(vc, mat, -0.018F, -0.009F, 0.068F, 0.018F, 0.011F, 0.210F, handleR, handleG, handleB, a, packedLight);
        drawBox(vc, mat, -0.020F, -0.010F, 0.205F, 0.020F, 0.012F, 0.222F, rimR, rimG, rimB, a, packedLight);

        if (!showHandIcon || seatRgb == null) {
            return;
        }
        int light = LightTexture.FULL_BRIGHT;
        if (isBot) {
            drawBox(vc, mat, -0.027F, -0.014F, 0.112F, 0.027F, 0.017F, 0.168F,
                    Math.round(TableParticipantRenderer.GHOST_R * 255.0F),
                    Math.round(TableParticipantRenderer.GHOST_G * 255.0F),
                    Math.round(TableParticipantRenderer.GHOST_B * 255.0F),
                    Math.round(a * 0.58F), light);
            drawBox(vc, mat, -0.031F, -0.016F, 0.108F, 0.031F, 0.019F, 0.172F,
                    180, 232, 255, Math.round(a * 0.24F), light);
            drawBox(vc, mat, -0.029F, -0.015F, 0.162F, 0.029F, 0.018F, 0.186F,
                    seatRgb[0], seatRgb[1], seatRgb[2], Math.round(a * 0.78F), light);
        } else {
            drawBox(vc, mat, -0.026F, -0.013F, 0.115F, 0.026F, 0.016F, 0.168F, 236, 204, 174, a, light);
            drawBox(vc, mat, -0.028F, -0.014F, 0.162F, 0.028F, 0.017F, 0.184F,
                    seatRgb[0], seatRgb[1], seatRgb[2], a, light);
        }
    }

    private static void renderMagnifierLens(PoseStack poseStack, VertexConsumer vc, Matrix4f mat, float lensZ,
                                            int a, int packedLight, int damageStage, boolean broken,
                                            boolean redLockedGlint, boolean dimLens, float greenGlint, float crackFlash) {
        int light = LightTexture.FULL_BRIGHT;
        if (broken) {
            int sR = redLockedGlint ? 255 : 210;
            int sG = redLockedGlint ? 115 : 225;
            int sB = redLockedGlint ? 115 : 235;
            int sA = Math.round(a * (redLockedGlint ? 0.92F : 0.72F));
            drawCrackLine(poseStack, vc, 0.064F, lensZ - 0.024F, 0.038F, lensZ - 0.012F, 0.011F, sR, sG, sB, sA, light);
            drawCrackLine(poseStack, vc, -0.062F, lensZ + 0.022F, -0.034F, lensZ + 0.010F, 0.012F, sR, sG, sB, sA, light);
            drawCrackLine(poseStack, vc, -0.018F, lensZ - 0.064F, -0.008F, lensZ - 0.038F, 0.010F, sR, sG, sB, sA, light);
            drawCrackLine(poseStack, vc, 0.020F, lensZ + 0.062F, 0.006F, lensZ + 0.036F, 0.010F, sR, sG, sB, sA, light);
            drawCrackLine(poseStack, vc, -0.050F, lensZ - 0.044F, -0.030F, lensZ - 0.026F, 0.009F, sR, sG, sB, sA, light);
            return;
        }

        int glassR = dimLens ? 120 : (damageStage >= 3 ? 168 : (damageStage == 2 ? 186 : 196));
        int glassG = dimLens ? 132 : (damageStage >= 3 ? 196 : (damageStage == 2 ? 222 : 240));
        int glassB = dimLens ? 148 : (damageStage >= 3 ? 212 : (damageStage == 2 ? 240 : 255));
        int glassA = Math.round(a * (dimLens ? 0.36F : (damageStage >= 3 ? 0.56F : 0.44F)));
        if (greenGlint > 0.01F) {
            glassR = Math.round(Mth.lerp(greenGlint, glassR, 120));
            glassG = Math.round(Mth.lerp(greenGlint, glassG, 255));
            glassB = Math.round(Mth.lerp(greenGlint, glassB, 150));
            glassA = Math.min(255, Math.round(glassA + 95 * greenGlint));
        }
        if (crackFlash > 0.01F) {
            glassR = Math.round(Mth.lerp(crackFlash, glassR, 255));
            glassG = Math.round(Mth.lerp(crackFlash, glassG, 255));
            glassB = Math.round(Mth.lerp(crackFlash, glassB, 255));
            glassA = Math.min(255, Math.round(glassA + 110 * crackFlash));
        }

        // Single non-overlapping 12-gon circular lens disc (top + bottom faces only, matching the 12-segment rim)
        // Eliminates coplanar box overlap / z-fighting that caused the glass to flicker.
        drawLensDisc(vc, mat, lensZ, 0.073F, 0.000F, 0.005F, glassR, glassG, glassB, glassA, light);

        if (damageStage <= 2 && !dimLens) {
            float glintA = (damageStage == 0 ? 0.55F : (damageStage == 1 ? 0.42F : 0.25F));
            drawBox(vc, mat, -0.044F, 0.0066F, lensZ - 0.042F, -0.012F, 0.0074F, lensZ - 0.022F,
                    255, 255, 255, Math.round(a * glintA), light);
        }
        if (damageStage >= 1) {
            renderMagnifierCracks(poseStack, vc, mat, lensZ, a, packedLight, damageStage, crackFlash);
        }
    }

    private static final int LENS_SEGMENTS = 12;
    private static final float[] LENS_COS = new float[LENS_SEGMENTS];
    private static final float[] LENS_SIN = new float[LENS_SEGMENTS];
    static {
        for (int i = 0; i < LENS_SEGMENTS; i++) {
            double ang = (Math.PI * 2.0 * i) / LENS_SEGMENTS;
            LENS_COS[i] = (float) Math.cos(ang);
            LENS_SIN[i] = (float) Math.sin(ang);
        }
    }

    private static void drawLensDisc(VertexConsumer vc, Matrix4f mat, float lensZ, float radius,
                                     float y0, float y1, int r, int g, int b, int a, int light) {
        // Partition the 12-gon into 6 strictly non-overlapping horizontal chord quads (0 overlaps, 0 internal seams)
        for (int k = 0; k < LENS_SEGMENTS / 2; k++) {
            int i0 = k;
            int i1 = k + 1;
            int i2 = (LENS_SEGMENTS - 1 - k) % LENS_SEGMENTS;
            int i3 = (LENS_SEGMENTS - k) % LENS_SEGMENTS;

            float x0 = LENS_COS[i0] * radius;
            float z0 = lensZ + LENS_SIN[i0] * radius;
            float x1 = LENS_COS[i1] * radius;
            float z1 = lensZ + LENS_SIN[i1] * radius;
            float x2 = LENS_COS[i2] * radius;
            float z2 = lensZ + LENS_SIN[i2] * radius;
            float x3 = LENS_COS[i3] * radius;
            float z3 = lensZ + LENS_SIN[i3] * radius;

            // Top face (+Y, CCW when viewed from +Y)
            vc.addVertex(mat, x0, y1, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
            vc.addVertex(mat, x3, y1, z3).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
            vc.addVertex(mat, x2, y1, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
            vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);

            // Bottom face (-Y, reversed winding)
            vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
            vc.addVertex(mat, x1, y0, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
            vc.addVertex(mat, x2, y0, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
            vc.addVertex(mat, x3, y0, z3).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        }
    }

    private static void renderMagnifierCracks(PoseStack poseStack, VertexConsumer vc, Matrix4f mat, float lensZ,
                                              int a, int packedLight, int damageStage, float crackFlash) {
        int light = LightTexture.FULL_BRIGHT;
        int cR = crackFlash > 0.05F ? 255 : 235;
        int cG = crackFlash > 0.05F ? 255 : 244;
        int cB = crackFlash > 0.05F ? 255 : 252;
        int cA = Math.round(a * (0.78F + 0.22F * crackFlash));
        drawCrackLine(poseStack, vc, 0.045F, lensZ - 0.048F, 0.020F, lensZ - 0.024F, 0.004F, cR, cG, cB, cA, light);
        if (damageStage >= 2) {
            drawCrackLine(poseStack, vc, 0.020F, lensZ - 0.024F, -0.008F, lensZ + 0.002F, 0.0042F, cR, cG, cB, cA, light);
            drawCrackLine(poseStack, vc, 0.020F, lensZ - 0.024F, 0.036F, lensZ + 0.008F, 0.0036F, cR, cG, cB, cA, light);
            drawCrackLine(poseStack, vc, -0.048F, lensZ + 0.030F, -0.010F, lensZ + 0.005F, 0.0038F, cR, cG, cB, cA, light);
        }
        if (damageStage >= 3) {
            drawCrackLine(poseStack, vc, -0.008F, lensZ + 0.002F, -0.042F, lensZ - 0.034F, 0.0044F, cR, cG, cB, cA, light);
            drawCrackLine(poseStack, vc, -0.008F, lensZ + 0.002F, 0.018F, lensZ + 0.052F, 0.0040F, cR, cG, cB, cA, light);
            drawCrackLine(poseStack, vc, -0.030F, lensZ - 0.018F, 0.006F, lensZ - 0.054F, 0.0036F, cR, cG, cB, cA, light);
            drawBox(vc, mat, 0.038F, 0.0052F, lensZ - 0.054F, 0.060F, 0.0068F, lensZ - 0.032F,
                    24, 34, 28, Math.round(a * 0.85F), packedLight);
        }
        if (damageStage >= 4) {
            drawCrackLine(poseStack, vc, -0.056F, lensZ - 0.005F, 0.056F, lensZ + 0.016F, 0.0045F, cR, cG, cB, cA, light);
            drawCrackLine(poseStack, vc, -0.022F, lensZ - 0.058F, 0.014F, lensZ + 0.058F, 0.0045F, cR, cG, cB, cA, light);
            drawCrackLine(poseStack, vc, -0.038F, lensZ + 0.044F, 0.044F, lensZ - 0.012F, 0.0040F, cR, cG, cB, cA, light);
            drawCrackLine(poseStack, vc, -0.050F, lensZ - 0.028F, 0.036F, lensZ + 0.042F, 0.0038F, cR, cG, cB, cA, light);
        }
    }

    private static void drawCrackLine(PoseStack poseStack, VertexConsumer vc,
                                      float x1, float z1, float x2, float z2, float width,
                                      int r, int g, int b, int a, int light) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        float len = (float) Math.hypot(dx, dz);
        if (len < 1e-4F) {
            return;
        }
        float mx = (x1 + x2) * 0.5F;
        float mz = (z1 + z2) * 0.5F;
        float yaw = (float) Math.atan2(dx, dz);
        poseStack.pushPose();
        poseStack.translate(mx, 0.0072F, mz);
        poseStack.mulPose(Axis.YP.rotation(yaw));
        drawBox(vc, poseStack.last().pose(),
                -width * 0.5F, -0.0006F, -len * 0.5F,
                width * 0.5F, 0.0008F, len * 0.5F,
                r, g, b, a, light);
        poseStack.popPose();
    }

    private static void renderSeatContourUnderLens(PoseStack poseStack,
                                                   MultiBufferSource bufferSource,
                                                   float x,
                                                   float z,
                                                   int seatIndex,
                                                   int[] seatRgb,
                                                   boolean isBot,
                                                   float alpha) {
        int ringAlpha = Math.round(alpha * (isBot ? 125 : 140));
        if (ringAlpha <= 6) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(x, 0.0135F + seatIndex * 0.0006F, z);
        // Soft colored glow disc under lens
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                0.24F, 0.24F, LightTexture.FULL_BRIGHT,
                seatRgb[0], seatRgb[1], seatRgb[2], Math.round(alpha * 52));
        // Crisp seat-colored circular ring contour on tabletop
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        float rad = 0.115F;
        float thick = 0.012F;
        int segs = 12;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            float cx = (float) Math.cos((a0 + a1) * 0.5) * rad;
            float cz = (float) Math.sin((a0 + a1) * 0.5) * rad;
            float segLen = (float) (2.0 * Math.PI * rad / segs) * 1.15F;
            poseStack.pushPose();
            poseStack.translate(cx, 0.001F, cz);
            poseStack.mulPose(Axis.YP.rotation((float) -((a0 + a1) * 0.5)));
            drawBox(vc, poseStack.last().pose(),
                    -thick * 0.5F, 0.0F, -segLen * 0.5F,
                    thick * 0.5F, 0.002F, segLen * 0.5F,
                    seatRgb[0], seatRgb[1], seatRgb[2], ringAlpha, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void renderOwnerBadgeHorizontal(PoseStack poseStack,
                                                   MultiBufferSource bufferSource,
                                                   String rawName,
                                                   boolean isBot,
                                                   int[] seatRgb,
                                                   float x,
                                                   float y,
                                                   float z) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        String display = rawName.length() > 14 ? rawName.substring(0, 13) + "…" : rawName;
        int textPx = Math.max(1, font.width(display));
        float textScale = Math.min(0.0038F, 0.24F / textPx);
        float textW = textPx * textScale;
        float iconSize = 0.032F;
        float gap = 0.012F;
        float padX = 0.016F;
        float plaqueW = padX + iconSize + gap + textW + padX;
        float plaqueH = Math.max(iconSize, 9.0F * textScale) + 0.016F;
        float border = 0.006F;

        // Pass 1: opaque seat-colored border + dark interior plaque lying horizontally below the magnifier
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                poseStack, bufferSource, plaqueW + border * 2.0F, plaqueH + border * 2.0F,
                LightTexture.FULL_BRIGHT, seatRgb[0], seatRgb[1], seatRgb[2]);
        poseStack.translate(0.0F, 0.0005F, 0.0F);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                poseStack, bufferSource, plaqueW, plaqueH,
                LightTexture.FULL_BRIGHT, isBot ? 14 : 18, isBot ? 26 : 22, isBot ? 36 : 18);
        poseStack.popPose();

        // Pass 2: crisp player/bot icon + horizontal readable text facing +Y (upward)
        poseStack.pushPose();
        poseStack.translate(x, y + 0.0014F, z);
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));

        float leftEdge = -plaqueW * 0.5F + padX;
        VertexConsumer iconVc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        DurakIcons.drawHolderTypeIconHorizontal(
                iconVc, poseStack.last().pose(),
                leftEdge + iconSize * 0.5F, 0.0F, iconSize * 0.45F,
                isBot, seatRgb[0], seatRgb[1], seatRgb[2], 255);

        poseStack.pushPose();
        poseStack.translate(leftEdge + iconSize + gap, 0.0F, -0.0008F);
        poseStack.scale(textScale, textScale, textScale);
        int textCol = isBot
                ? 0xFFC8F2FF
                : (0xFF000000 | (seatRgb[0] << 16) | (seatRgb[1] << 8) | seatRgb[2]);
        font.drawInBatch(display, 0.0F, -4.0F, textCol, true,
                poseStack.last().pose(), bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        poseStack.popPose();

        poseStack.popPose();
    }

    private static void renderLightSpot(PoseStack poseStack, MultiBufferSource bufferSource,
                                        float x, float z, float radius, float alpha, boolean ragged) {
        poseStack.pushPose();
        poseStack.translate(x, 0.016F, z);
        int aOuter = Math.round(alpha * 70);
        int aInner = Math.round(alpha * 115);
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                radius * 1.9F, radius * 1.9F, LightTexture.FULL_BRIGHT, 255, 244, 196, aOuter);
        poseStack.translate(0.0F, 0.0008F, 0.0F);
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                radius * (ragged ? 1.05F : 1.25F), radius * (ragged ? 0.90F : 1.25F),
                LightTexture.FULL_BRIGHT, 255, 252, 224, aInner);
        poseStack.popPose();
    }

    private static void renderCaughtEffects(PoseStack poseStack, MultiBufferSource bufferSource,
                                            float clientAngle, long nowNs) {
        // Expanding red-gold ring (scale 0.2 -> 1.6, alpha 0.9 -> 0.0 over 300 ms)
        Iterator<RingEffect> ringIt = ringEffects.iterator();
        while (ringIt.hasNext()) {
            RingEffect re = ringIt.next();
            float p = (nowNs - re.startNs()) / 300_000_000.0F;
            if (p >= 1.0F) {
                ringIt.remove();
                continue;
            }
            float scale = Mth.lerp(p, 0.2F, 1.6F);
            int a = Math.round(Mth.lerp(p, 0.9F, 0.0F) * 255);
            float rad = 0.24F * scale;
            float thick = 0.026F;
            poseStack.pushPose();
            poseStack.translate(re.x(), 0.020F, re.z());
            VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
            int segs = 16;
            for (int i = 0; i < segs; i++) {
                double a0 = (Math.PI * 2.0 * i) / segs;
                double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
                float cx = (float) Math.cos((a0 + a1) * 0.5) * rad;
                float cz = (float) Math.sin((a0 + a1) * 0.5) * rad;
                float segLen = (float) (2.0 * Math.PI * rad / segs) * 1.15F;
                poseStack.pushPose();
                poseStack.translate(cx, 0.0F, cz);
                poseStack.mulPose(Axis.YP.rotation((float) -((a0 + a1) * 0.5)));
                int g = Math.round(Mth.lerp(p, 200, 72));
                int b = Math.round(Mth.lerp(p, 64, 48));
                drawBox(vc, poseStack.last().pose(),
                        -thick * 0.5F, 0.0F, -segLen * 0.5F,
                        thick * 0.5F, 0.004F, segLen * 0.5F,
                        255, g, b, a, LightTexture.FULL_BRIGHT);
                poseStack.popPose();
            }
            poseStack.popPose();
        }

        // Red contour & '!' icon on bluffed card for 400 ms
        Iterator<CaughtFlashEffect> cfIt = caughtFlashes.iterator();
        while (cfIt.hasNext()) {
            CaughtFlashEffect cf = cfIt.next();
            float p = (nowNs - cf.startNs()) / 400_000_000.0F;
            if (p >= 1.0F) {
                cfIt.remove();
                continue;
            }
            int a = Math.round((1.0F - p * 0.5F) * 220);
            poseStack.pushPose();
            poseStack.translate(cf.x(), 0.018F, cf.z());
            poseStack.mulPose(Axis.YP.rotationDegrees(cf.rotYDeg()));
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    DurakTable3DInteraction.PLAY_CARD_W * 1.14F,
                    DurakTable3DInteraction.PLAY_CARD_H * 1.12F,
                    LightTexture.FULL_BRIGHT, 255, 42, 42, Math.round(a * 0.65F));
            poseStack.popPose();

            renderBillboardLabel(poseStack, bufferSource, clientAngle, "!", 0xFFFF3838,
                    cf.x(), 0.16F + p * 0.05F, cf.z(), 0.014F, 0xCC2A0808);
        }
    }

    private static void renderShards(PoseStack poseStack, MultiBufferSource bufferSource, long nowNs) {
        if (shards.isEmpty()) {
            return;
        }
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        Iterator<ShardParticle> it = shards.iterator();
        while (it.hasNext()) {
            ShardParticle sp = it.next();
            float p = (nowNs - sp.startNs()) / (float) sp.durationNs();
            if (p >= 1.0F) {
                it.remove();
                continue;
            }
            float tSec = (nowNs - sp.startNs()) / 1_000_000_000.0F;
            float x = sp.x() + sp.vx() * tSec;
            float y = Math.max(0.008F, sp.y() + sp.vy() * tSec - 1.4F * tSec * tSec);
            float z = sp.z() + sp.vz() * tSec;
            int a = Math.round((1.0F - p) * 215);
            poseStack.pushPose();
            poseStack.translate(x, y, z);
            poseStack.mulPose(Axis.YP.rotationDegrees(sp.rot() + p * 220.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(p * 180.0F));
            float hs = sp.size() * 0.5F;
            drawBox(vc, poseStack.last().pose(), -hs, -0.002F, -hs * 1.4F, hs, 0.002F, hs * 1.4F,
                    220, 242, 255, a, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
    }

    private static void renderFloatingTexts(PoseStack poseStack, MultiBufferSource bufferSource,
                                            float clientAngle, long nowNs) {
        Iterator<FloatingTextEffect> it = floatingTexts.iterator();
        while (it.hasNext()) {
            FloatingTextEffect ft = it.next();
            float p = (nowNs - ft.startNs()) / (float) ft.durationNs();
            if (p >= 1.0F) {
                it.remove();
                continue;
            }
            float ease = 1.0F - (float) Math.pow(1.0F - p, 3.0); // easeOutCubic
            float y = 0.14F + 0.16F * ease;
            float alpha = p > 0.72F ? Mth.clamp(1.0F - (p - 0.72F) / 0.28F, 0.0F, 1.0F) : 1.0F;
            int aByte = Math.round(alpha * 255);
            if (aByte < 8) {
                continue;
            }
            int col = (aByte << 24) | (ft.color() & 0x00FFFFFF);
            int bg = (Math.round(alpha * 185) << 24) | 0x00101010;
            renderBillboardLabel(poseStack, bufferSource, clientAngle, ft.text(), col, ft.x(), y, ft.z(), 0.0072F, bg);
        }
    }

    private static void renderLockBillboard(PoseStack poseStack, MultiBufferSource bufferSource,
                                            float clientAngle, float x, float y, float z,
                                            float alpha, boolean orangeFlash) {
        Minecraft mc = Minecraft.getInstance();
        var cam = mc.gameRenderer.getMainCamera();
        int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 235);
        int r = orangeFlash ? 235 : 172;
        int g = orangeFlash ? 142 : 176;
        int b = orangeFlash ? 66 : 184;

        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(-clientAngle));
        poseStack.mulPose(cam.rotation());
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        Matrix4f m = poseStack.last().pose();
        // Padlock body
        drawBox(vc, m, -0.026F, -0.024F, -0.003F, 0.026F, 0.012F, 0.003F, r, g, b, a, LightTexture.FULL_BRIGHT);
        // Shackle arch
        drawBox(vc, m, -0.018F, 0.012F, -0.002F, -0.011F, 0.030F, 0.002F, r, g, b, a, LightTexture.FULL_BRIGHT);
        drawBox(vc, m, 0.011F, 0.012F, -0.002F, 0.018F, 0.030F, 0.002F, r, g, b, a, LightTexture.FULL_BRIGHT);
        drawBox(vc, m, -0.018F, 0.024F, -0.002F, 0.018F, 0.031F, 0.002F, r, g, b, a, LightTexture.FULL_BRIGHT);
        // Dark keyhole
        drawBox(vc, m, -0.004F, -0.014F, 0.0035F, 0.004F, -0.002F, 0.0045F, 28, 28, 32, a, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    private static void renderBillboardLabel(PoseStack poseStack, MultiBufferSource bufferSource,
                                             float clientAngle, String text, int color, float x, float y, float z,
                                             float scale, int bgColor) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        var cam = mc.gameRenderer.getMainCamera();

        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(-clientAngle));
        poseStack.mulPose(cam.rotation());
        poseStack.scale(-scale, -scale, scale);

        Matrix4f mat = poseStack.last().pose();
        float halfW = font.width(text) * 0.5F;
        font.drawInBatch(text, -halfW, -4.0F, color, true, mat, bufferSource,
                Font.DisplayMode.NORMAL, bgColor, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158F;
        float c3 = c1 + 1.0F;
        float u = t - 1.0F;
        return 1.0F + c3 * u * u * u + c1 * u * u;
    }

    private static void drawBox(VertexConsumer vc, Matrix4f mat,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                int r, int g, int b, int a, int light) {
        // Top (+Y)
        vc.addVertex(mat, x0, y1, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(mat, x0, y1, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        vc.addVertex(mat, x1, y1, z0).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
        // Bottom (-Y)
        vc.addVertex(mat, x0, y0, z1).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(mat, x1, y0, z0).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        vc.addVertex(mat, x1, y0, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, -1, 0);
        // Front (+Z)
        vc.addVertex(mat, x0, y1, z1).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(mat, x0, y0, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(mat, x1, y0, z1).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, 1);
        // Back (-Z)
        vc.addVertex(mat, x1, y1, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(mat, x1, y0, z0).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        vc.addVertex(mat, x0, y1, z0).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 0, -1);
        // Left (-X)
        vc.addVertex(mat, x0, y1, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(mat, x0, y0, z1).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        vc.addVertex(mat, x0, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(-1, 0, 0);
        // Right (+X)
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(mat, x1, y0, z1).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(mat, x1, y0, z0).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
        vc.addVertex(mat, x1, y1, z0).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(1, 0, 0);
    }
}
