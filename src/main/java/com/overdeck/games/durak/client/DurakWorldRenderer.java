package com.overdeck.games.durak.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.OverdeckClientConfig;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableGameWorldRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TablePropsRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakGamePhase;
import com.overdeck.games.durak.engine.DurakWorldRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Full 3D in-world tabletop renderer for Durak hosted inside {@link TableBlockEntityRenderer}.
 * Renders opponent fans strictly at their physical/bot seat angles, viewer-aligned deck/discard/playfield,
 * and the local player's interactive 3D face-up hand.
 */
public final class DurakWorldRenderer implements TableGameWorldRenderer<DurakWorldRenderState> {

    @Override
    public SnowGlobePlacement getSnowGlobePlacement(DurakWorldRenderState state) {
        if (state == null || state.phase() == DurakGamePhase.LOBBY) {
            return null;
        }
        // In Durak the top-left corner holds the deck/trump; place snow globe in the free
        // bottom-left corner when bluff is off, or neatly tucked along the far top edge when on.
        if (!state.bluffEnabled()) {
            return new SnowGlobePlacement(-0.94F, 0.76F, 0.94F);
        }
        return new SnowGlobePlacement(0.42F, -0.86F, 0.74F);
    }

    @Override
    public void onGameEvent(BlockPos tablePos, TableGameEvent event) {
        if (event instanceof com.overdeck.games.durak.engine.DurakEvent.MagnifierCursor cursor) {
            DurakMagnifierRenderer.onRemoteCursorMove(tablePos, cursor.holderUuid(), cursor.tableX(), cursor.tableZ());
        }
    }

    @Override
    public void render(BlockPos tablePos, DurakWorldRenderState state, float clientAngle, float viewerAngle,
                       float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
                       int packedLight, int packedOverlay) {
        if (state.phase() == DurakGamePhase.LOBBY) {
            DurakCardFlightAnimator.clear(tablePos);
            DurakMagnifierRenderer.clear(tablePos);
            renderLobbyRimNameplates(tablePos, state, viewerAngle, poseStack, bufferSource, packedLight);
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));
            float shuffleP = TableVisualSyncState.getDeckShuffleProgress(tablePos, System.nanoTime());
            if (shuffleP >= 0.0F) {
                TableVisualSyncState.renderDeckShuffleAnimation(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, shuffleP);
            } else {
                TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, 8, 12.0F);
            }
            poseStack.popPose();
            return;
        }

        boolean isActiveOpenTable = DurakTable3DInteraction.isActiveTable(tablePos);
        if (isActiveOpenTable && !TableCameraManager.isFreeLookActive()
                && !(Minecraft.getInstance().screen instanceof TableScreen)) {
            DurakTable3DInteraction.clearViewState();
            isActiveOpenTable = false;
        }
        if (isActiveOpenTable) {
            DurakTable3DInteraction.setLastWorldState(state);
            DurakTable3DInteraction.advanceAnimations();
        }
        DurakClientSnapshot snap = isActiveOpenTable ? DurakTable3DInteraction.getLatestSnapshot() : null;
        UUID viewerUuid = snap != null ? snap.viewerUuid() : null;
        boolean hideOwnFan = isActiveOpenTable && snap != null && !snap.spectator()
                && snap.phase().isInMatch() && snap.phase() != DurakGamePhase.FINISHED;

        // 1. Ghost bots on chairs, in-hand card fans for bots/humans, and 3D billboard nametags (unrotated world space)
        if (state.phase() != DurakGamePhase.LOBBY) {
            renderParticipants(tablePos, state, viewerUuid, viewerAngle, isActiveOpenTable, hideOwnFan, partialTick,
                    poseStack, bufferSource, packedLight, packedOverlay);
        }

        // 2. World-space 3D card flights from real physical seat/hand to client-rotated playfield slots
        long nowNs = System.nanoTime();
        DurakCardFlightAnimator.observe(tablePos, state, clientAngle, partialTick, snap, nowNs);
        DurakCardFlightAnimator.renderFlyingCards(tablePos, clientAngle, nowNs, poseStack, bufferSource, packedLight);

        // 3. Client-rotated tabletop surface (0/90/180/270 deg): deck/trump/discard, playfield, and local 3D hand
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));

        renderDeckAndDiscard(tablePos, state, snap, isActiveOpenTable, poseStack, bufferSource, packedLight, nowNs);
        renderPlayfieldSlots(tablePos, state, snap, isActiveOpenTable, poseStack, bufferSource, packedLight, nowNs);
        DurakMagnifierRenderer.renderAll(tablePos, state, snap, isActiveOpenTable, clientAngle, poseStack, bufferSource, packedLight, nowNs);
        if (hideOwnFan && DurakTable3DInteraction.getCurrentHandHideOffsetY() > -0.52F) {
            renderLocalPlayerHand(snap, poseStack, bufferSource, packedLight);
        }

        poseStack.popPose();
    }

    private record QueuedNametag(String topLine, int topColor, String bottomLine, int bottomColor,
                                 float x, float y, float z, boolean holdingMagnifier, int seatIndex, boolean isBot) {
    }

    private void renderLobbyRimNameplates(BlockPos tablePos,
                                          DurakWorldRenderState state,
                                          float viewerAngle,
                                          PoseStack poseStack,
                                          MultiBufferSource bufferSource,
                                          int packedLight) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || state.seats().isEmpty()) {
            return;
        }
        Player localPlayer = mc.player;
        List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        for (DurakWorldRenderState.SeatVisual seat : state.seats()) {
            if (seat.playerName() == null || seat.playerName().isBlank()) {
                continue;
            }
            int slotIdx = seat.chairSlotIndex();
            TableChairSlots.Slot slot = (slotIdx >= 0 && slotIdx < tableSlots.size())
                    ? tableSlots.get(slotIdx)
                    : TableChairSlots.findClosestSlotToAngle(tableSlots, seat.angleRad());
            boolean isLocal = localPlayer != null && localPlayer.getUUID().equals(seat.playerUuid());
            String seatLabel = "#" + (slot.index() + 1);
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, seat.playerName(), seatLabel, 0xFFD4C294,
                    isLocal, false, slot, viewerAngle, packedLight);
        }
    }

    private record SeatBadgeStyle(int topColor, String bottomLine, int bottomColor,
                                  String rimStatus, int rimStatusColor, boolean activeTurn) {
    }

    private final List<QueuedNametag> nametagScratch = new ArrayList<>(6);
    private final java.util.Set<UUID> magnifierHolderScratch = new java.util.HashSet<>(6);
    private final java.util.Set<Integer> humanOccupiedScratch = new java.util.HashSet<>(6);

    private void renderParticipants(BlockPos tablePos,
                                    DurakWorldRenderState state,
                                    UUID viewerUuid,
                                    float viewerAngle,
                                    boolean isActiveOpenTable,
                                    boolean hideOwnFan,
                                    float partialTick,
                                    PoseStack poseStack,
                                    MultiBufferSource bufferSource,
                                    int packedLight,
                                    int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) {
            return;
        }
        Player localPlayer = mc.player;
        long nowNs = System.nanoTime();
        nametagScratch.clear();
        List<TableChairSlots.Slot> allSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        collectMagnifierHolderUuids(state, magnifierHolderScratch);
        collectHumanOccupiedSlots(state, allSlots.size(), humanOccupiedScratch);

        for (DurakWorldRenderState.SeatVisual seat : state.seats()) {
            boolean isBot = BotIdentityRegistry.isBotUuid(seat.playerUuid());
            boolean isLocal = localPlayer != null && localPlayer.getUUID().equals(seat.playerUuid());
            String name = seat.playerName() != null ? seat.playerName() : "";

            int slotIdx = seat.chairSlotIndex();
            TableChairSlots.Slot slot = (slotIdx >= 0 && slotIdx < allSlots.size())
                    ? allSlots.get(slotIdx)
                    : TableChairSlots.findClosestSlotToAngle(allSlots, seat.angleRad());
            if (isBot && humanOccupiedScratch.contains(slot.index())) {
                continue;
            }

            SeatBadgeStyle style = resolveSeatBadgeStyle(seat, state.phase());
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, name, style.rimStatus(), style.rimStatusColor(),
                    isLocal, style.activeTurn(), slot, viewerAngle, packedLight);
            float chairYawRad = TableParticipantRenderer.resolveChairYawRad(level, tablePos, slot);
            boolean holdingMag = magnifierHolderScratch.contains(seat.playerUuid());

            if (isBot) {
                TableParticipantRenderer.ParticipantAnchor anchor = TableParticipantRenderer.renderBotSeat(
                        level, tablePos, slot, seat.playerUuid(), seat.cardCount(), chairYawRad, nowNs,
                        poseStack, bufferSource, packedLight, packedOverlay);
                nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                        anchor.x(), anchor.headY(), anchor.z(), holdingMag, slot.index(), true));
            } else {
                TableParticipantRenderer.ParticipantAnchor anchor = TableParticipantRenderer.renderHumanSeat(
                        level, tablePos, slot, seat.playerUuid(), viewerUuid, seat.cardCount(),
                        seat.leftTable(), isLocal, hideOwnFan, isActiveOpenTable, chairYawRad, partialTick, nowNs,
                        poseStack, bufferSource, packedLight);
                if (!(isLocal && !TableCameraManager.isTopDownActive())) {
                    nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                            anchor.x(), anchor.headY(), anchor.z(), holdingMag, slot.index(), false));
                }
            }
        }

        boolean showOverheadTags = !isActiveOpenTable || OverdeckClientConfig.isShowOverheadNametags();
        renderQueuedNametags(nametagScratch, showOverheadTags, poseStack, bufferSource);
        nametagScratch.clear();
    }

    private static void collectMagnifierHolderUuids(DurakWorldRenderState state, java.util.Set<UUID> out) {
        out.clear();
        if (state.bluffEnabled() && DurakTable3DInteraction.isActiveBoutPhase(state.phase())
                && state.magnifierHolders() != null) {
            for (DurakWorldRenderState.MagnifierHolderVisual hv : state.magnifierHolders()) {
                out.add(hv.playerUuid());
            }
        }
    }

    private static void collectHumanOccupiedSlots(DurakWorldRenderState state, int slotCount, java.util.Set<Integer> out) {
        out.clear();
        for (DurakWorldRenderState.SeatVisual sv : state.seats()) {
            if (!BotIdentityRegistry.isBotUuid(sv.playerUuid()) && !sv.leftTable()
                    && sv.chairSlotIndex() >= 0 && sv.chairSlotIndex() < slotCount) {
                out.add(sv.chairSlotIndex());
            }
        }
    }

    private static SeatBadgeStyle resolveSeatBadgeStyle(DurakWorldRenderState.SeatVisual seat, DurakGamePhase phase) {
        if (seat.finished()) {
            return new SeatBadgeStyle(0xFF55CC88, I18n.get("gui.overdeck.tag.durak.finished"), 0xFF55CC88,
                    I18n.get("gui.overdeck.rim.finished"), 0x55CC88, false);
        }
        if (phase == DurakGamePhase.DRAWING) {
            if (seat.defender()) {
                return new SeatBadgeStyle(0xFF55FFFF, I18n.get("gui.overdeck.tag.durak.defend"), 0xFF55FFFF,
                        I18n.get("gui.overdeck.rim.drawing"), 0x9EFFB8, false);
            }
            if (seat.mainAttacker()) {
                return new SeatBadgeStyle(0xFFFFAA00, I18n.get("gui.overdeck.tag.durak.attack"), 0xFFFFAA00,
                        I18n.get("gui.overdeck.rim.drawing"), 0x9EFFB8, false);
            }
            if (seat.canThrowIn()) {
                return new SeatBadgeStyle(0xFF55FF55, I18n.get("gui.overdeck.tag.durak.throw_in"), 0xFF55FF55,
                        I18n.get("gui.overdeck.rim.drawing"), 0x9EFFB8, false);
            }
            return new SeatBadgeStyle(0xFFDDDDDD, I18n.get("gui.overdeck.tag.durak.pass"), 0xFFAAAAAA,
                    I18n.get("gui.overdeck.rim.drawing"), 0x9EFFB8, false);
        }
        if (seat.defender() && phase == DurakGamePhase.TAKING_THROW_IN) {
            return new SeatBadgeStyle(0xFFFF5555, I18n.get("gui.overdeck.tag.durak.taking"), 0xFFFF5555,
                    I18n.get("gui.overdeck.rim.taking"), 0xFF6666, true);
        }
        if (seat.defender()) {
            return new SeatBadgeStyle(0xFF55FFFF, I18n.get("gui.overdeck.tag.durak.defend"), 0xFF55FFFF,
                    I18n.get("gui.overdeck.rim.defend"), 0x55FFFF, true);
        }
        if (seat.mainAttacker()) {
            return new SeatBadgeStyle(0xFFFFAA00, I18n.get("gui.overdeck.tag.durak.attack"), 0xFFFFAA00,
                    I18n.get("gui.overdeck.rim.attack"), 0xFFBB33, true);
        }
        if (seat.canThrowIn()) {
            return new SeatBadgeStyle(0xFF55FF55, I18n.get("gui.overdeck.tag.durak.throw_in"), 0xFF55FF55,
                    I18n.get("gui.overdeck.rim.throw_in"), 0x66FF77, true);
        }
        return new SeatBadgeStyle(0xFFDDDDDD, I18n.get("gui.overdeck.tag.durak.pass"), 0xFFAAAAAA,
                I18n.get("gui.overdeck.rim.pass"), 0xB8B8B8, false);
    }

    private static void renderQueuedNametags(List<QueuedNametag> nametags,
                                             boolean showOverheadTags,
                                             PoseStack poseStack,
                                             MultiBufferSource bufferSource) {
        if (nametags.isEmpty()) {
            return;
        }
        if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
            bs.endBatch();
        }
        for (QueuedNametag tag : nametags) {
            if (showOverheadTags) {
                TableParticipantRenderer.renderTwoLineBillboardNametag(
                        poseStack, bufferSource,
                        tag.topLine(), tag.topColor(),
                        tag.bottomLine(), tag.bottomColor(),
                        tag.x(), tag.y(), tag.z());
            }
            if (tag.holdingMagnifier()) {
                int[] seatRgb = DurakMagnifierRenderer.getSeatColor(tag.seatIndex());
                float magY = showOverheadTags ? (tag.y() + 0.34F) : (tag.y() + 0.14F);
                DurakIcons.renderMagnifierIcon3D(
                        poseStack, bufferSource,
                        tag.x(), magY, tag.z(),
                        0.20F, seatRgb[0], seatRgb[1], seatRgb[2], tag.isBot());
            }
        }
    }

    private void renderDeckAndDiscard(BlockPos tablePos,
                                      DurakWorldRenderState state,
                                      DurakClientSnapshot snap,
                                      boolean isActiveOpenTable,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight,
                                      long nowNs) {
        float deckX = DurakTable3DInteraction.DECK_X;
        float deckZ = DurakTable3DInteraction.DECK_Z;
        // Peripheral deck tray (open +X lip for peeking bottom trump) and framed discard mat
        TablePropsRenderer.renderDeckTray(poseStack, bufferSource, packedLight,
                deckX, deckZ, DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                0.0F, true);
        TablePropsRenderer.renderDiscardZoneMat(poseStack, bufferSource, packedLight,
                DurakTable3DInteraction.DISCARD_X, DurakTable3DInteraction.DISCARD_Z,
                DurakTable3DInteraction.PLAY_CARD_W + 0.08F, DurakTable3DInteraction.PLAY_CARD_H + 0.08F,
                DurakTable3DInteraction.DISCARD_ROT_DEG);

        float deckShuffleP = TableVisualSyncState.getDeckShuffleProgress(tablePos, nowNs);
        if (deckShuffleP >= 0.0F && state.deckCount() > 0) {
            TableVisualSyncState.renderDeckShuffleAnimation(poseStack, bufferSource, packedLight, deckX, 0.006F, deckZ, deckShuffleP);
            return;
        }
        boolean canDraw = isActiveOpenTable && snap != null && snap.canDrawFromDeck();
        float deckLift = canDraw ? DurakTable3DInteraction.getDeckHoverLift() : 0.0F;

        if (canDraw) {
            float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 190_000_000.0);
            int alpha = Math.round(95 + 110 * pulse);
            poseStack.pushPose();
            poseStack.translate(deckX + 0.05F, 0.0046F, deckZ);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    DurakTable3DInteraction.PLAY_CARD_W * 1.55F,
                    DurakTable3DInteraction.PLAY_CARD_H * 1.18F,
                    LightTexture.FULL_BRIGHT, 92, 230, 138, alpha);
            poseStack.popPose();
        }

        if (state.deckCount() > 0 && state.bottomTrumpCard() != null) {
            float trumpLift = (state.deckCount() == 1) ? deckLift : 0.0F;
            TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                    CardRenderer.getCardTexture(state.bottomTrumpCard()),
                    CardRenderer.getCardEmissiveTexture(state.bottomTrumpCard()),
                    deckX + 0.14F, 0.0052F + trumpLift, deckZ,
                    DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H, -90.0F, packedLight);
            if (state.deckCount() > 1) {
                int layers = Math.min(10, Math.max(1, (state.deckCount() - 1) / 3 + 1));
                for (int i = 0; i < layers; i++) {
                    float topBoost = (i == layers - 1) ? deckLift : 0.0F;
                    float jitterRot = ((i % 3) - 1) * 1.8F;
                    float jx = deckX + ((i % 2 == 0) ? -0.004F : 0.004F);
                    float jz = deckZ + ((i % 3 == 0) ? 0.003F : -0.003F);
                    TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                            CardRenderer.getCardBackTexture(), CardRenderer.getCardBackEmissiveTexture(),
                            jx, 0.0092F + i * 0.004F + topBoost, jz,
                            DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                            jitterRot, packedLight);
                }
            }
        } else if (state.trumpSuit() != null) {
            TableBlockEntityRenderer.renderActiveSuitEmblem(poseStack, bufferSource,
                    state.trumpSuit(),
                    deckX, 0.0054F, deckZ, 0.24F, 0.0F, packedLight);
        }

        if (state.discardCount() > 0) {
            int discLayers = Math.min(9, Math.max(1, state.discardCount() / 3 + 1));
            for (int i = 0; i < discLayers; i++) {
                float jitterRot = DurakTable3DInteraction.DISCARD_ROT_DEG + ((i % 3) - 1) * 2.4F;
                float jx = DurakTable3DInteraction.DISCARD_X + ((i % 2 == 0) ? -0.004F : 0.004F);
                float jz = DurakTable3DInteraction.DISCARD_Z + ((i % 3 == 0) ? 0.003F : -0.003F);
                TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                        CardRenderer.getCardBackTexture(), CardRenderer.getCardBackEmissiveTexture(),
                        jx, 0.0032F + i * 0.004F, jz,
                        DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                        jitterRot, packedLight);
            }
        }
    }

    private void renderPlayfieldSlots(BlockPos tablePos,
                                      DurakWorldRenderState state,
                                      DurakClientSnapshot snap,
                                      boolean isActiveOpenTable,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight,
                                      long nowNs) {
        List<DurakClientSnapshot.TableSlotView> slots = state.tableSlots();
        int count = slots.size();
        if (count == 0) {
            return;
        }

        boolean holdingToDefend = isActiveOpenTable && snap != null
                && DurakTable3DInteraction.getSelectedCardId() >= 0
                && snap.phase() == DurakGamePhase.DEFENDING
                && Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        int hoveredSlot = isActiveOpenTable ? DurakTable3DInteraction.getHoveredSlotIndex() : -1;
        boolean hoveredDef = isActiveOpenTable && DurakTable3DInteraction.isHoveredSlotDefense();
        boolean bluffFlash = isActiveOpenTable && DurakTable3DInteraction.isBluffFlashActive(nowNs);
        int bluffSlot = DurakTable3DInteraction.getBluffCaughtSlot();
        float magHighlight = isActiveOpenTable ? DurakMagnifierRenderer.getHoldHighlightAlpha() : 0.0F;
        boolean isViewerDefender = snap != null && Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean epoletFormation = isEpoletFinishFormation(state.phase(), state.lastMatchEpoletsAwarded(), slots);

        for (int i = 0; i < count; i++) {
            DurakTable3DInteraction.SlotPose sp = epoletFormation
                    ? computeEpoletSlotPose(i, count)
                    : DurakTable3DInteraction.computeSlotPose(i, count);
            DurakClientSnapshot.TableSlotView slot = slots.get(i);
            boolean slotAccessible = magHighlight > 0.01F
                    && DurakTable3DInteraction.isSlotAccessibleForMagnifier(snap, i);

            renderSlotUnderlays(poseStack, bufferSource, sp, slot, i, epoletFormation, holdingToDefend,
                    hoveredSlot, hoveredDef, slotAccessible, isViewerDefender, magHighlight, nowNs);
            renderSlotCards(tablePos, poseStack, bufferSource, sp, slot, i,
                    slotAccessible, isViewerDefender, magHighlight, packedLight, nowNs);

            if (bluffFlash && i == bluffSlot) {
                float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 90_000_000.0);
                renderSlotHighlightQuad(poseStack, bufferSource, sp.x(), sp.y() + 0.015F, sp.z(), sp.rotYDeg(),
                        1.12F, 1.10F, 255, 48, 48, Math.round(90 + 90 * p));
            }
        }
    }

    private static void renderSlotUnderlays(PoseStack poseStack, MultiBufferSource bufferSource,
                                            DurakTable3DInteraction.SlotPose sp,
                                            DurakClientSnapshot.TableSlotView slot, int slotIdx,
                                            boolean epoletFormation, boolean holdingToDefend,
                                            int hoveredSlot, boolean hoveredDef,
                                            boolean slotAccessible, boolean isViewerDefender,
                                            float magHighlight, long nowNs) {
        if (epoletFormation) {
            renderSlotHighlightQuad(poseStack, bufferSource, sp.x(), sp.y() - 0.0018F, sp.z(), sp.rotYDeg(),
                    1.12F, 1.10F, 224, 180, 74, 145);
        }
        if (holdingToDefend && !slot.isDefended() && hoveredSlot == slotIdx) {
            renderSlotHighlightQuad(poseStack, bufferSource, sp.x(), sp.y() - 0.0015F, sp.z(), sp.rotYDeg(),
                    1.14F, 1.12F, 255, 224, 130, 185);
        }
        if (slotAccessible) {
            float pulse = 0.62F + 0.38F * (float) Math.sin(nowNs / 210_000_000.0);
            boolean focused = hoveredSlot == slotIdx && (isViewerDefender ? !hoveredDef : hoveredDef);
            int hlAlpha = Math.round(magHighlight * (focused ? 225.0F : (105.0F + 65.0F * pulse)));
            int hlR = focused ? 255 : 135;
            int hlG = focused ? 236 : 230;
            int hlB = focused ? 132 : 255;
            float qx = isViewerDefender ? sp.x() : sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X;
            float qy = isViewerDefender ? sp.y() - 0.0014F : sp.y() + 0.0066F;
            float qz = isViewerDefender ? sp.z() : sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z;
            float qRot = isViewerDefender ? sp.rotYDeg() : sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG;
            renderSlotHighlightQuad(poseStack, bufferSource, qx, qy, qz, qRot,
                    focused ? 1.16F : 1.12F, focused ? 1.14F : 1.10F, hlR, hlG, hlB, hlAlpha);
        }
    }

    private static void renderSlotHighlightQuad(PoseStack poseStack, MultiBufferSource bufferSource,
                                                float x, float y, float z, float rotYDeg,
                                                float wScale, float hScale, int r, int g, int b, int a) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                DurakTable3DInteraction.PLAY_CARD_W * wScale,
                DurakTable3DInteraction.PLAY_CARD_H * hScale,
                LightTexture.FULL_BRIGHT, r, g, b, a);
        poseStack.popPose();
    }

    private static void renderSlotCards(BlockPos tablePos, PoseStack poseStack, MultiBufferSource bufferSource,
                                        DurakTable3DInteraction.SlotPose sp, DurakClientSnapshot.TableSlotView slot,
                                        int slotIdx, boolean slotAccessible, boolean isViewerDefender,
                                        float magHighlight, int packedLight, long nowNs) {
        int dimmedTint = Math.round(Mth.lerp(magHighlight, 255.0F, 191.0F));
        if (!DurakCardFlightAnimator.isCardInFlight(tablePos, slotIdx, false, nowNs)) {
            int atkTint = (magHighlight > 0.01F && (!slotAccessible || !isViewerDefender)) ? dimmedTint : 255;
            renderTintedPlayCard(poseStack, bufferSource, slot.attackCard(),
                    sp.x(), sp.y(), sp.z(), sp.rotYDeg(), packedLight, atkTint);
        }
        if (slot.defenseCard() != null && !DurakCardFlightAnimator.isCardInFlight(tablePos, slotIdx, true, nowNs)) {
            int defTint = (magHighlight > 0.01F && (!slotAccessible || isViewerDefender)) ? dimmedTint : 255;
            renderTintedPlayCard(poseStack, bufferSource, slot.defenseCard(),
                    sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                    sp.y() + 0.008F,
                    sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z,
                    sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG,
                    packedLight, defTint);
        }
    }

    private static void renderTintedPlayCard(PoseStack poseStack, MultiBufferSource bufferSource,
                                             Card card, float x, float y, float z, float rotYDeg,
                                             int packedLight, int tint) {
        if (tint == 255) {
            TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                    CardRenderer.getCardTexture(card),
                    CardRenderer.getCardEmissiveTexture(card),
                    x, y, z, DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                    rotYDeg, packedLight);
            return;
        }
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(Axis.YP.rotationDegrees(rotYDeg));
        TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                CardRenderer.getCardTexture(card),
                CardRenderer.getCardEmissiveTexture(card),
                DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                packedLight, tint, tint, tint, 255);
        poseStack.popPose();
    }

    private static boolean isEpoletFinishFormation(DurakGamePhase phase,
                                                   boolean lastMatchEpoletsAwarded,
                                                   List<DurakClientSnapshot.TableSlotView> slots) {
        if (phase != DurakGamePhase.FINISHED || !lastMatchEpoletsAwarded || slots.isEmpty() || slots.size() > 4) {
            return false;
        }
        var rank = slots.get(0).attackCard().rank();
        for (DurakClientSnapshot.TableSlotView s : slots) {
            if (s.attackCard().rank() != rank) {
                return false;
            }
        }
        return true;
    }

    private static DurakTable3DInteraction.SlotPose computeEpoletSlotPose(int index, int count) {
        if (count == 1) {
            return new DurakTable3DInteraction.SlotPose(0.0F, 0.005F, 0.0F, 0.0F);
        }
        if (count == 2) {
            return index == 0
                    ? new DurakTable3DInteraction.SlotPose(-0.34F, 0.005F, 0.0F, -8.0F)
                    : new DurakTable3DInteraction.SlotPose(0.34F, 0.005F, 0.0F, 8.0F);
        }
        if (count == 3) {
            return switch (index) {
                case 0 -> new DurakTable3DInteraction.SlotPose(-0.40F, 0.005F, 0.02F, -13.0F);
                case 1 -> new DurakTable3DInteraction.SlotPose(-0.26F, 0.011F, -0.02F, -4.0F);
                default -> new DurakTable3DInteraction.SlotPose(0.34F, 0.005F, 0.0F, 8.0F);
            };
        }
        return switch (index) {
            case 0 -> new DurakTable3DInteraction.SlotPose(-0.42F, 0.005F, 0.02F, -13.0F);
            case 1 -> new DurakTable3DInteraction.SlotPose(-0.26F, 0.011F, -0.02F, -4.0F);
            case 2 -> new DurakTable3DInteraction.SlotPose(0.26F, 0.005F, -0.02F, 4.0F);
            default -> new DurakTable3DInteraction.SlotPose(0.42F, 0.011F, 0.02F, 13.0F);
        };
    }

    private void renderLocalPlayerHand(DurakClientSnapshot snap,
                                       PoseStack poseStack,
                                       MultiBufferSource bufferSource,
                                       int packedLight) {
        List<Card> hand = DurakTable3DInteraction.getOrderedHand(snap);
        int count = hand.size();
        if (count == 0) {
            return;
        }
        boolean sortMode = DurakTable3DInteraction.isSortModeActive();
        int draggingId = DurakTable3DInteraction.getDraggingHandCardId();
        int selectedId = DurakTable3DInteraction.getSelectedCardId();
        int hoveredId = DurakTable3DInteraction.getHoveredHandCardId();
        var trumpSuit = snap.trumpSuit();

        int topIdx = -1;
        for (int i = 0; i < count; i++) {
            Card card = hand.get(i);
            if (card.getId() == draggingId || (draggingId < 0 && card.getId() == hoveredId)) {
                topIdx = i;
                continue;
            }
            renderSingleHandCard(card, i, count, selectedId, hoveredId, draggingId, sortMode, trumpSuit, poseStack, bufferSource, packedLight);
        }
        if (topIdx >= 0) {
            renderSingleHandCard(hand.get(topIdx), topIdx, count, selectedId, hoveredId, draggingId, sortMode, trumpSuit, poseStack, bufferSource, packedLight);
        }
        if (DurakTable3DInteraction.shouldShowSortButton(count)) {
            HandSortButton3D.render(
                    poseStack, bufferSource,
                    DurakTable3DInteraction.computeSortButtonPose(count),
                    sortMode,
                    DurakTable3DInteraction.isHoveredSortButton3D(),
                    packedLight);
        }
    }

    private void renderSingleHandCard(Card card,
                                      int index,
                                      int count,
                                      int selectedId,
                                      int hoveredId,
                                      int draggingId,
                                      boolean sortMode,
                                      com.overdeck.core.card.Suit trumpSuit,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        int cardId = card.getId();
        DurakTable3DInteraction.HandCardPose pose = DurakTable3DInteraction.computeHandCardPose(index, count, cardId);
        float w = DurakTable3DInteraction.HAND_CARD_W * pose.scale();
        float h = DurakTable3DInteraction.HAND_CARD_H * pose.scale();
        boolean isSelected = (cardId == selectedId);
        boolean isHovered = (cardId == hoveredId);
        boolean isDragged = (cardId == draggingId);
        boolean isTrump = trumpSuit != null && card.suit() == trumpSuit;
        int light = (isSelected || isHovered || isDragged) ? LightTexture.FULL_BRIGHT : packedLight;

        poseStack.pushPose();
        poseStack.translate(pose.x(), pose.y(), pose.z());
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.fanYawDeg()));
        poseStack.mulPose(Axis.XP.rotationDegrees(pose.tiltXDeg()));

        if (sortMode) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.002F, 0.0F);
            int outlineA = isDragged ? 235 : (isHovered ? 205 : 140);
            float pad = isDragged ? 0.028F : (isHovered ? 0.022F : 0.016F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + pad, h + pad, LightTexture.FULL_BRIGHT,
                    isDragged ? 128 : 84, isDragged ? 255 : 226, isDragged ? 156 : 122, outlineA);
            poseStack.popPose();
        } else if (isSelected) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.002F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + 0.028F, h + 0.028F, LightTexture.FULL_BRIGHT, 242, 230, 180, 225);
            poseStack.popPose();
        } else if (isHovered) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0018F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + 0.018F, h + 0.018F, LightTexture.FULL_BRIGHT, 255, 248, 210, 150);
            poseStack.popPose();
        }

        TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                CardRenderer.getCardTexture(card), CardRenderer.getCardEmissiveTexture(card),
                w, h, light, 255, 255, 255, 255);
        if (isTrump) {
            TableBlockEntityRenderer.renderEnchantmentGlint3D(poseStack, bufferSource, w, h);
        }
        poseStack.popPose();
    }
}
