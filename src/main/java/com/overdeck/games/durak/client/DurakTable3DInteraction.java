package com.overdeck.games.durak.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.camera.TableCameraRaycaster;
import com.overdeck.core.client.render.HandFanLayout;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGameMode;
import com.overdeck.games.durak.engine.DurakGamePhase;
import com.overdeck.games.durak.engine.DurakWorldRenderState;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Shared client-side bridge between {@link DurakTableView} and {@link DurakWorldRenderer}.
 * Holds exact 3D tabletop layout constants, smooth hover/selection animations, and performs
 * 3D raycast picking directly against the oriented card quads used for rendering.
 */
final class DurakTable3DInteraction {
    static final float PLAY_CARD_W = 0.27F;
    static final float PLAY_CARD_H = 0.39F;
    static final float HAND_CARD_W = 0.25F;
    static final float HAND_CARD_H = 0.36F;

    static final float DECK_X = -0.58F;
    static final float DECK_Z = -0.80F;
    static final float DISCARD_X = 0.78F;
    static final float DISCARD_Z = 0.56F;

    static final float PLAYFIELD_Z_OFFSET = 0.0F;
    static final float SLOT_SPACING_X = 0.48F;
    static final float SLOT_SPACING_Z = 0.56F;
    static final float DEFENSE_OFFSET_X = 0.065F;
    static final float DEFENSE_OFFSET_Z = 0.070F;
    static final float DEFENSE_ROT_DEG = 12.0F;

    static final float HAND_TOPDOWN_Y = 0.88F;
    static final float HAND_TOPDOWN_Z = 0.74F;
    static final float HAND_TOPDOWN_TILT_DEG = 12.0F;
    static final float HAND_TOPDOWN_SCALE = 1.12F;

    static final float HAND_SEATED_Y = 0.14F;
    static final float HAND_SEATED_Z = 1.32F;
    static final float HAND_SEATED_TILT_DEG = 48.0F;
    static final float HAND_SEATED_SCALE = 0.80F;
    static final float HAND_HIDE_OFFSET_Y = -0.58F;

    record HandCardPose(float x, float y, float z, float fanYawDeg, float tiltXDeg, float scale) {
    }

    record SlotPose(float x, float y, float z, float rotYDeg) {
    }

    @Nullable
    private static BlockPos activeTablePos;
    @Nullable
    private static DurakClientSnapshot latestSnapshot;
    @Nullable
    private static DurakWorldRenderState lastWorldState;
    private static int selectedCardId = -1;
    private static int hoveredHandCardId = -1;
    private static int hoveredSlotIndex = -1;
    private static boolean hoveredSlotDefense = false;
    private static boolean hoveredDeck = false;
    private static boolean hoveredDiscard = false;
    private static boolean interactionBlocked = false;

    private static final float[] handHoverLift = new float[Card.TOTAL_CARDS];
    private static final float[] handHoverScale = new float[Card.TOTAL_CARDS];
    private static final float[] handSpreadX = new float[Card.TOTAL_CARDS];
    private static final float[] handFrontPop = new float[Card.TOTAL_CARDS];
    private static float deckHoverLift = 0.0F;
    private static float currentHandBaseX = 0.0F;
    private static float currentHandBaseY = HAND_SEATED_Y;
    private static float currentHandBaseZ = HAND_SEATED_Z;
    private static float currentHandBaseYawDeg = 0.0F;
    private static float currentHandTiltDeg = HAND_SEATED_TILT_DEG;
    private static float currentHandScale = HAND_SEATED_SCALE;
    private static float currentHandHideOffsetY = 0.0F;
    private static long lastAnimTimeNs = 0L;

    private static int bluffCaughtSlot = -1;
    private static long bluffCaughtUntilNs = 0L;

    private DurakTable3DInteraction() {
    }

    static void setActiveTable(@Nullable BlockPos tablePos) {
        activeTablePos = tablePos != null ? tablePos.immutable() : null;
        if (activeTablePos == null) {
            clearState();
        } else {
            currentHandHideOffsetY = 0.0F;
        }
    }

    static void clearState() {
        if (activeTablePos != null) {
            TableVisualSyncState.reportLocalHover(activeTablePos, -1);
        }
        activeTablePos = null;
        latestSnapshot = null;
        lastWorldState = null;
        selectedCardId = -1;
        hoveredHandCardId = -1;
        hoveredSlotIndex = -1;
        hoveredSlotDefense = false;
        hoveredDeck = false;
        hoveredDiscard = false;
        interactionBlocked = false;
        bluffCaughtSlot = -1;
        bluffCaughtUntilNs = 0L;
        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            handHoverLift[i] = 0.0F;
            handHoverScale[i] = 1.0F;
            handSpreadX[i] = 0.0F;
            handFrontPop[i] = 0.0F;
        }
        deckHoverLift = 0.0F;
        currentHandBaseX = 0.0F;
        currentHandBaseYawDeg = 0.0F;
        currentHandHideOffsetY = 0.0F;
    }

    static boolean isActiveTable(BlockPos tablePos) {
        return activeTablePos != null && activeTablePos.equals(tablePos);
    }

    static void setLatestSnapshot(@Nullable DurakClientSnapshot snapshot) {
        latestSnapshot = snapshot;
    }

    @Nullable
    static DurakClientSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    static void setLastWorldState(@Nullable DurakWorldRenderState state) {
        lastWorldState = state;
    }

    static void setSelectedCardId(int cardId) {
        selectedCardId = cardId;
    }

    static int getSelectedCardId() {
        return selectedCardId;
    }

    static int getHoveredHandCardId() {
        return hoveredHandCardId;
    }

    static int getHoveredSlotIndex() {
        return hoveredSlotIndex;
    }

    static boolean isHoveredSlotDefense() {
        return hoveredSlotDefense;
    }

    static boolean canClientInspectSlot(@Nullable DurakClientSnapshot snap, int slotIndex, boolean hitDefense) {
        if (snap == null || !snap.bluffEnabled() || snap.spectator()) {
            return false;
        }
        DurakGamePhase phase = snap.phase();
        if (phase != DurakGamePhase.ATTACKING && phase != DurakGamePhase.DEFENDING && phase != DurakGamePhase.TAKING_THROW_IN) {
            return false;
        }
        if (slotIndex < 0 || slotIndex >= snap.tableSlots().size()) {
            return false;
        }
        List<DurakClientSnapshot.PlayerPublicInfo> players = snap.players();
        int viewerIdx = -1;
        int defenderIdx = -1;
        for (int i = 0; i < players.size(); i++) {
            DurakClientSnapshot.PlayerPublicInfo p = players.get(i);
            if (Objects.equals(p.uuid(), snap.viewerUuid())) {
                viewerIdx = i;
            }
            if (Objects.equals(p.uuid(), snap.defenderUuid())) {
                defenderIdx = i;
            }
        }
        if (viewerIdx == -1 || defenderIdx == -1) {
            return false;
        }
        DurakClientSnapshot.PlayerPublicInfo viewer = players.get(viewerIdx);
        if (viewer.finished() || viewer.leftTable()) {
            return false;
        }
        // Defender inspects attack/throw-in cards, never their own defense card.
        if (viewerIdx == defenderIdx) {
            return !hitDefense;
        }
        // Attackers/throwers-in can only inspect a defense card covering an attack card.
        if (!snap.tableSlots().get(slotIndex).isDefended()) {
            return false;
        }
        if (snap.mode() == DurakGameMode.PEREVODNOY) {
            // In Perevodnoy, an earlier attacker may no longer be an immediate neighbor; server verifies ownership.
            return true;
        }
        int n = players.size();
        int prevActive = -1;
        int nextActive = -1;
        for (int step = 1; step <= n; step++) {
            int idx = (defenderIdx - step + n) % n;
            if (!players.get(idx).finished() && !players.get(idx).leftTable()) {
                prevActive = idx;
                break;
            }
        }
        for (int step = 1; step <= n; step++) {
            int idx = (defenderIdx + step) % n;
            if (!players.get(idx).finished() && !players.get(idx).leftTable()) {
                nextActive = idx;
                break;
            }
        }
        return viewerIdx == prevActive || viewerIdx == nextActive;
    }

    static boolean isHoveredDeck() {
        return hoveredDeck;
    }

    static boolean isHoveredDiscard() {
        return hoveredDiscard;
    }

    static void setBluffCaught(int slotIndex, long untilNs) {
        bluffCaughtSlot = slotIndex;
        bluffCaughtUntilNs = untilNs;
    }

    static boolean isBluffFlashActive(long nowNs) {
        return nowNs < bluffCaughtUntilNs;
    }

    static int getBluffCaughtSlot() {
        return bluffCaughtSlot;
    }

    static float getHandHoverScale(int cardId) {
        if (cardId < 0 || cardId >= Card.TOTAL_CARDS) {
            return 1.0F;
        }
        return handHoverScale[cardId];
    }

    static float getDeckHoverLift() {
        return deckHoverLift;
    }

    static float getCurrentHandHideOffsetY() {
        return currentHandHideOffsetY;
    }

    static float getCurrentHandBaseX() {
        return currentHandBaseX;
    }

    static float getCurrentHandBaseY() {
        return currentHandBaseY;
    }

    static float getCurrentHandBaseZ() {
        return currentHandBaseZ;
    }

    static float getCurrentHandBaseYawDeg() {
        return currentHandBaseYawDeg;
    }

    static SlotPose computeSlotPose(int index, int count) {
        int cols = count <= 3 ? count : (count == 4 ? 2 : 3);
        int rows = (count + cols - 1) / cols;
        int row = index / cols;
        int col = index % cols;
        int rowCount = (row == rows - 1) ? (count - row * cols) : cols;

        float sx = (col - (rowCount - 1) * 0.5F) * SLOT_SPACING_X;
        float sz = PLAYFIELD_Z_OFFSET + (row - (rows - 1) * 0.5F) * SLOT_SPACING_Z;
        float organicTilt = (index % 2 == 0) ? -3.5F : 3.5F;
        return new SlotPose(sx, 0.004F + index * 0.0005F, sz, organicTilt);
    }

    static HandCardPose computeHandCardPose(int index, int count, int cardId) {
        boolean valid = cardId >= 0 && cardId < Card.TOTAL_CARDS;
        float lift = valid ? handHoverLift[cardId] : 0.0F;
        float frontPop = valid ? handFrontPop[cardId] : 0.0F;
        float spreadX = valid ? handSpreadX[cardId] : 0.0F;
        float hoverScale = valid ? handHoverScale[cardId] : 1.0F;
        HandFanLayout.CardPose p = HandFanLayout.computeCardPose(
                index, count, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                currentHandHideOffsetY, lift, frontPop, spreadX, hoverScale);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static HandCardPose computeBaseHandCardPose(int index, int count) {
        HandFanLayout.CardPose p = HandFanLayout.computeCardPose(
                index, count, HAND_CARD_H,
                currentHandBaseX, currentHandBaseY, currentHandBaseZ,
                currentHandBaseYawDeg, currentHandTiltDeg, currentHandScale,
                currentHandHideOffsetY, 0.0F, 0.0F, 0.0F, 1.0F);
        return new HandCardPose(p.x(), p.y(), p.z(), p.yawDeg(), p.tiltXDeg(), p.scale());
    }

    static void advanceAnimations() {
        long now = System.nanoTime();
        float dt = lastAnimTimeNs == 0L ? 0.016F : Mth.clamp((now - lastAnimTimeNs) / 1_000_000_000.0F, 0.001F, 0.1F);
        lastAnimTimeNs = now;
        float alpha = Mth.clamp(dt * 14.0F, 0.05F, 0.6F);

        boolean topDown = TableCameraManager.isTopDownActive();
        float targetX = 0.0F;
        float targetY = topDown ? HAND_TOPDOWN_Y : HAND_SEATED_Y;
        float targetZ = topDown ? HAND_TOPDOWN_Z : HAND_SEATED_Z;
        float targetBaseYawDeg = 0.0F;
        if (!topDown && activeTablePos != null) {
            float clientAngle = TableClientTransform.getClientAngleDegrees(activeTablePos);
            Vec3 chairLocal = TableClientTransform.getSeatedChairLocalOffset(activeTablePos, clientAngle);
            if (chairLocal != null) {
                double dist = Math.hypot(chairLocal.x, chairLocal.z);
                if (dist > 0.75) {
                    double t = Math.max(0.0, (dist - (2.0 - HAND_SEATED_Z)) / dist);
                    targetX = (float) (chairLocal.x * t);
                    targetZ = (float) (chairLocal.z * t);
                    targetBaseYawDeg = (float) Math.toDegrees(Math.atan2(chairLocal.x, chairLocal.z));
                }
            }
        }
        float targetTilt = topDown ? HAND_TOPDOWN_TILT_DEG : HAND_SEATED_TILT_DEG;
        float targetHandScale = topDown ? HAND_TOPDOWN_SCALE : HAND_SEATED_SCALE;
        currentHandBaseX = Mth.lerp(alpha, currentHandBaseX, targetX);
        currentHandBaseY = Mth.lerp(alpha, currentHandBaseY, targetY);
        currentHandBaseZ = Mth.lerp(alpha, currentHandBaseZ, targetZ);
        currentHandBaseYawDeg += Mth.wrapDegrees(targetBaseYawDeg - currentHandBaseYawDeg) * alpha;
        currentHandTiltDeg = Mth.lerp(alpha, currentHandTiltDeg, targetTilt);
        currentHandScale = Mth.lerp(alpha, currentHandScale, targetHandScale);
        float targetHideY = TableCameraManager.isFreeLookActive() ? HAND_HIDE_OFFSET_Y : 0.0F;
        currentHandHideOffsetY = Mth.lerp(alpha, currentHandHideOffsetY, targetHideY);

        DurakClientSnapshot snap = latestSnapshot;
        boolean allowDeckGlow = snap != null && snap.canDrawFromDeck() && !interactionBlocked;
        float targetDeckLift = (allowDeckGlow && hoveredDeck) ? 0.032F : 0.0F;
        deckHoverLift = Mth.lerp(alpha, deckHoverLift, targetDeckLift);

        int hoveredIndex = -1;
        if (!interactionBlocked && snap != null && hoveredHandCardId >= 0) {
            List<Card> hand = snap.myHand();
            for (int i = 0; i < hand.size(); i++) {
                if (hand.get(i).getId() == hoveredHandCardId) {
                    hoveredIndex = i;
                    break;
                }
            }
        }
        int[] handIndexByCardId = new int[Card.TOTAL_CARDS];
        java.util.Arrays.fill(handIndexByCardId, -1);
        int handSize = 0;
        if (snap != null) {
            List<Card> hand = snap.myHand();
            handSize = hand.size();
            for (int i = 0; i < handSize; i++) {
                int cid = hand.get(i).getId();
                if (cid >= 0 && cid < Card.TOTAL_CARDS) {
                    handIndexByCardId[cid] = i;
                }
            }
        }

        TableVisualSyncState.reportLocalHover(activeTablePos, hoveredIndex);

        for (int i = 0; i < Card.TOTAL_CARDS; i++) {
            boolean isSelected = (i == selectedCardId);
            boolean isHovered = (!interactionBlocked && i == hoveredHandCardId);
            float targetLift = isSelected ? 0.115F : (isHovered ? 0.085F : 0.0F);
            float targetFrontPop = isSelected ? 0.055F : (isHovered ? 0.050F : 0.0F);
            float targetScale = isSelected ? 1.15F : (isHovered ? 1.12F : 1.0F);
            float targetSpread = (handIndexByCardId[i] >= 0)
                    ? HandFanLayout.computeTargetSpread(handIndexByCardId[i], hoveredIndex, handSize, currentHandScale)
                    : 0.0F;
            handHoverLift[i] = Mth.lerp(alpha, handHoverLift[i], targetLift);
            handFrontPop[i] = Mth.lerp(alpha, handFrontPop[i], targetFrontPop);
            handHoverScale[i] = Mth.lerp(alpha, handHoverScale[i], targetScale);
            handSpreadX[i] = Mth.lerp(alpha, handSpreadX[i], targetSpread);
        }
    }

    static void updateHover(double mouseX, double mouseY, boolean blocked) {
        interactionBlocked = blocked;
        hoveredHandCardId = -1;
        hoveredSlotIndex = -1;
        hoveredSlotDefense = false;
        hoveredDeck = false;
        hoveredDiscard = false;

        DurakClientSnapshot snap = latestSnapshot;
        BlockPos tablePos = activeTablePos;
        if (blocked || snap == null || tablePos == null
                || !snap.phase().isInMatch() || snap.phase() == DurakGamePhase.PAUSED) {
            return;
        }

        TableCameraRaycaster.Ray ray = TableCameraRaycaster.screenToWorldRay(mouseX, mouseY);
        if (ray == null) {
            return;
        }

        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        Vec3 localOrigin = TableClientTransform.worldToLocal(tablePos, ray.origin(), clientAngle);
        Vec3 localDir = TableClientTransform.worldDirToLocal(ray.dir(), clientAngle);
        TableCameraRaycaster.Ray localRay = new TableCameraRaycaster.Ray(localOrigin, localDir);

        // 1. Test 3D hand cards in strict reverse draw order (front-to-back) against base un-lifted bounds
        if (!snap.spectator()) {
            List<Card> hand = snap.myHand();
            for (int i = hand.size() - 1; i >= 0; i--) {
                Card card = hand.get(i);
                int cardId = card.getId();
                HandCardPose pose = computeBaseHandCardPose(i, hand.size());
                Matrix4f cardMat = new Matrix4f()
                        .translate(pose.x, pose.y, pose.z)
                        .rotateY((float) Math.toRadians(pose.fanYawDeg))
                        .rotateX((float) Math.toRadians(pose.tiltXDeg));

                double t = hitTestQuad(localRay, cardMat, HAND_CARD_W * pose.scale * 0.5, HAND_CARD_H * pose.scale * 0.5);
                if (t > 0.0) {
                    hoveredHandCardId = cardId;
                    return;
                }
            }
        }

        // 2. Test 3D deck pile (for drawing and approximate count tooltip)
        Matrix4f deckMat = new Matrix4f()
                .translate(DECK_X + 0.05F, 0.018F, DECK_Z);
        double deckT = hitTestQuad(localRay, deckMat, PLAY_CARD_W * 0.85, PLAY_CARD_H * 0.65);
        if (deckT > 0.0) {
            hoveredDeck = true;
            return;
        }

        // 3. Test 3D discard pile (for approximate count tooltip)
        Matrix4f discardMat = new Matrix4f()
                .translate(DISCARD_X, 0.018F, DISCARD_Z);
        double discardT = hitTestQuad(localRay, discardMat, PLAY_CARD_W * 0.68, PLAY_CARD_H * 0.68);
        if (discardT > 0.0) {
            hoveredDiscard = true;
            return;
        }

        if (snap.spectator()) {
            return;
        }

        // 3. Test 3D table slots (attack + offset defense bounds) in local tabletop coordinates
        List<DurakClientSnapshot.TableSlotView> slots = snap.tableSlots();
        double bestSlotT = Double.MAX_VALUE;
        int bestSlotIdx = -1;
        boolean bestSlotDefense = false;
        for (int i = 0; i < slots.size(); i++) {
            DurakClientSnapshot.TableSlotView slot = slots.get(i);
            SlotPose pose = computeSlotPose(i, slots.size());
            Matrix4f atkMat = new Matrix4f()
                    .translate(pose.x, pose.y, pose.z)
                    .rotateY((float) Math.toRadians(pose.rotYDeg));
            double t = hitTestQuad(localRay, atkMat, PLAY_CARD_W * 0.52, PLAY_CARD_H * 0.52);
            boolean hitDefense = false;
            if (slot.defenseCard() != null) {
                Matrix4f defMat = new Matrix4f()
                        .translate(pose.x + DEFENSE_OFFSET_X, pose.y + 0.008F, pose.z + DEFENSE_OFFSET_Z)
                        .rotateY((float) Math.toRadians(pose.rotYDeg + DEFENSE_ROT_DEG));
                double td = hitTestQuad(localRay, defMat, PLAY_CARD_W * 0.52, PLAY_CARD_H * 0.52);
                if (td > 0.0 && (t < 0.0 || td < t)) {
                    t = td;
                    hitDefense = true;
                }
            }
            if (t > 0.0 && t < bestSlotT) {
                bestSlotT = t;
                bestSlotIdx = i;
                bestSlotDefense = hitDefense;
            }
        }
        hoveredSlotIndex = bestSlotIdx;
        hoveredSlotDefense = bestSlotDefense;
    }

    private static double hitTestQuad(TableCameraRaycaster.Ray ray, Matrix4f mat, double halfW, double halfH) {
        Vector3f c = mat.transformPosition(new Vector3f(0.0F, 0.0F, 0.0F));
        Vector3f u = mat.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).normalize();
        Vector3f v = mat.transformDirection(new Vector3f(0.0F, 0.0F, 1.0F)).normalize();
        Vector3f n = mat.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
        return TableCameraRaycaster.intersectOrientedQuad(
                ray,
                new Vec3(c.x, c.y, c.z),
                new Vec3(u.x, u.y, u.z),
                new Vec3(v.x, v.y, v.z),
                new Vec3(n.x, n.y, n.z),
                halfW,
                halfH
        );
    }
}
