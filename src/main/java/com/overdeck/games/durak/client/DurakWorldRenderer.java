package com.overdeck.games.durak.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableGameWorldRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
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
    public void render(BlockPos tablePos, DurakWorldRenderState state, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        float viewerAngle = TableClientTransform.getViewerAngleDegrees(tablePos);
        if (state.phase() == DurakGamePhase.LOBBY) {
            DurakCardFlightAnimator.clear(tablePos);
            DurakMagnifierRenderer.clear();
            renderLobbyRimNameplates(tablePos, state, viewerAngle, poseStack, bufferSource);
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
            DurakTable3DInteraction.clearState();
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
                                          MultiBufferSource bufferSource) {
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
                    isLocal, false, slot, viewerAngle);
        }
    }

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
        double tableCenterX = tablePos.getX() + 0.5D;
        double tableTopY = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;
        double tableCenterZ = tablePos.getZ() + 0.5D;
        List<QueuedNametag> nametags = new ArrayList<>();
        List<TableChairSlots.Slot> allSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        java.util.Set<UUID> magnifierHolderUuids = new java.util.HashSet<>();
        if (state.bluffEnabled() && DurakTable3DInteraction.isActiveBoutPhase(state.phase())
                && state.magnifierHolders() != null) {
            for (DurakWorldRenderState.MagnifierHolderVisual hv : state.magnifierHolders()) {
                magnifierHolderUuids.add(hv.playerUuid());
            }
        }
        java.util.Set<Integer> humanOccupiedSlots = new java.util.HashSet<>();
        for (DurakWorldRenderState.SeatVisual sv : state.seats()) {
            if (!BotIdentityRegistry.isBotUuid(sv.playerUuid()) && !sv.leftTable()
                    && sv.chairSlotIndex() >= 0 && sv.chairSlotIndex() < allSlots.size()) {
                humanOccupiedSlots.add(sv.chairSlotIndex());
            }
        }

        for (DurakWorldRenderState.SeatVisual seat : state.seats()) {
            boolean isBot = BotIdentityRegistry.isBotUuid(seat.playerUuid());
            boolean isLocal = localPlayer != null && localPlayer.getUUID().equals(seat.playerUuid());
            String name = seat.playerName() != null ? seat.playerName() : "";
            String topLine = name;
            int topColor;
            String bottomLine;
            int bottomColor;
            if (seat.finished()) {
                topColor = 0xFF55CC88;
                bottomLine = "✔ Вышел";
                bottomColor = 0xFF55CC88;
            } else if (seat.defender() && state.phase() == DurakGamePhase.TAKING_THROW_IN) {
                topColor = 0xFFFF5555;
                bottomLine = "↓ БЕРЁТ";
                bottomColor = 0xFFFF5555;
            } else if (seat.defender()) {
                topColor = 0xFF55FFFF;
                bottomLine = "⛨ ЗАЩИТА";
                bottomColor = 0xFF55FFFF;
            } else if (seat.mainAttacker()) {
                topColor = 0xFFFFAA00;
                bottomLine = "⚔ ХОДИТ";
                bottomColor = 0xFFFFAA00;
            } else if (seat.canThrowIn()) {
                topColor = 0xFF55FF55;
                bottomLine = "✦ ПОДКИДЫВАНИЕ";
                bottomColor = 0xFF55FF55;
            } else {
                topColor = 0xFFDDDDDD;
                bottomLine = "✕ Пас";
                bottomColor = 0xFFAAAAAA;
            }

            List<TableChairSlots.Slot> tableSlots = TableChairSlots.getSlotsForTable(level, tablePos);
            int slotIdx = seat.chairSlotIndex();
            TableChairSlots.Slot slot = (slotIdx >= 0 && slotIdx < tableSlots.size())
                    ? tableSlots.get(slotIdx)
                    : TableChairSlots.findClosestSlotToAngle(tableSlots, seat.angleRad());
            if (isBot && humanOccupiedSlots.contains(slot.index())) {
                // Hard safeguard: a bot model/fan/nametag is never drawn on a real player's chair.
                continue;
            }
            String rimStatus;
            int rimStatusColor;
            boolean isActiveTurn = false;
            if (seat.finished()) {
                rimStatus = I18n.get("gui.overdeck.rim.finished");
                rimStatusColor = 0x55CC88;
            } else if (state.phase() == DurakGamePhase.DRAWING) {
                rimStatus = I18n.get("gui.overdeck.rim.drawing");
                rimStatusColor = 0x9EFFB8;
            } else if (seat.defender() && state.phase() == DurakGamePhase.TAKING_THROW_IN) {
                rimStatus = I18n.get("gui.overdeck.rim.taking");
                rimStatusColor = 0xFF6666;
                isActiveTurn = true;
            } else if (seat.defender()) {
                rimStatus = I18n.get("gui.overdeck.rim.defend");
                rimStatusColor = 0x55FFFF;
                isActiveTurn = true;
            } else if (seat.mainAttacker()) {
                rimStatus = I18n.get("gui.overdeck.rim.attack");
                rimStatusColor = 0xFFBB33;
                isActiveTurn = true;
            } else if (seat.canThrowIn()) {
                rimStatus = I18n.get("gui.overdeck.rim.throw_in");
                rimStatusColor = 0x66FF77;
                isActiveTurn = true;
            } else {
                rimStatus = I18n.get("gui.overdeck.rim.pass");
                rimStatusColor = 0xB8B8B8;
            }
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, name, rimStatus, rimStatusColor,
                    isLocal, isActiveTurn, slot, viewerAngle);
            Direction chairFacing = slot.facing();
            BlockState chairState = level.getBlockState(TableChairSlots.slotPos(tablePos, slot));
            if (chairState.getBlock() instanceof ChairBlock) {
                chairFacing = chairState.getValue(ChairBlock.FACING);
            }
            float chairYawRad = TableChairSlots.yawRadForFacing(chairFacing);

            if (isBot) {
                TableParticipantRenderer.renderGhostBotAndChair(
                        level, tablePos, slot, poseStack, bufferSource, packedLight, packedOverlay);
                float bx = slot.dx();
                float bz = slot.dz();

                if (seat.cardCount() > 0) {
                    poseStack.pushPose();
                    poseStack.translate(bx, 1.08F - TableBlockEntityRenderer.TABLE_TOP_Y, bz);
                    poseStack.mulPose(Axis.YP.rotation(chairYawRad));
                    poseStack.translate(0.0F, 0.0F, -0.40F);
                    TableParticipantRenderer.renderHandFanInHands(
                            tablePos, slot.index(), poseStack, bufferSource, packedLight, seat.cardCount(), System.nanoTime());
                    poseStack.popPose();
                }

                float headTopY = 2.52F - TableBlockEntityRenderer.TABLE_TOP_Y;
                TableParticipantRenderer.renderFloatingEmoteIfActive(
                        tablePos, seat.playerUuid(), poseStack, bufferSource, bx, headTopY + 0.42F, bz);
                boolean holdingMag = magnifierHolderUuids.contains(seat.playerUuid());
                nametags.add(new QueuedNametag(topLine, topColor, bottomLine, bottomColor,
                        bx, headTopY, bz, holdingMag, slot.index(), true));
            } else {
                Player remote = level.getPlayerByUUID(seat.playerUuid());
                float px;
                float pz;
                float handY;
                float headY;
                if (remote != null && !seat.leftTable()) {
                    double wx = Mth.lerp(partialTick, remote.xo, remote.getX());
                    double wy = Mth.lerp(partialTick, remote.yo, remote.getY());
                    double wz = Mth.lerp(partialTick, remote.zo, remote.getZ());
                    px = (float) (wx - tableCenterX);
                    pz = (float) (wz - tableCenterZ);
                    handY = Math.max(0.06F, (float) ((wy + 0.92D) - tableTopY));
                    headY = (float) ((wy + remote.getBbHeight() + 0.55D) - tableTopY);
                } else {
                    px = slot.dx();
                    pz = slot.dz();
                    handY = 1.08F - TableBlockEntityRenderer.TABLE_TOP_Y;
                    headY = 2.52F - TableBlockEntityRenderer.TABLE_TOP_Y;
                }

                boolean cardsOnArmrest = seat.leftTable() || (isLocal && (TableCameraManager.isFreeLookActive() || !isActiveOpenTable));
                if (seat.cardCount() > 0) {
                    if (cardsOnArmrest) {
                        poseStack.pushPose();
                        poseStack.translate(slot.dx(), 0.926F - TableBlockEntityRenderer.TABLE_TOP_Y, slot.dz());
                        poseStack.mulPose(Axis.YP.rotation(chairYawRad));
                        TableParticipantRenderer.renderArmrestCards(poseStack, bufferSource, packedLight, seat.cardCount());
                        poseStack.popPose();
                    } else if (!(hideOwnFan && viewerUuid != null && viewerUuid.equals(seat.playerUuid()))) {
                        poseStack.pushPose();
                        poseStack.translate(px, handY, pz);
                        poseStack.mulPose(Axis.YP.rotation(chairYawRad));
                        poseStack.translate(0.0F, 0.0F, -0.38F);
                        TableParticipantRenderer.renderHandFanInHands(
                                tablePos, slot.index(), poseStack, bufferSource, packedLight, seat.cardCount(), System.nanoTime());
                        poseStack.popPose();
                    }
                }

                TableParticipantRenderer.renderFloatingEmoteIfActive(
                        tablePos, seat.playerUuid(), poseStack, bufferSource, px, headY + 0.42F, pz);
                boolean holdingMag = magnifierHolderUuids.contains(seat.playerUuid());
                if (!(isLocal && !TableCameraManager.isTopDownActive())) {
                    nametags.add(new QueuedNametag(topLine, topColor, bottomLine, bottomColor,
                            px, headY, pz, holdingMag, slot.index(), false));
                }
            }
        }

        if (!nametags.isEmpty()) {
            if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
                bs.endBatch();
            }
            for (QueuedNametag tag : nametags) {
                TableParticipantRenderer.renderTwoLineBillboardNametag(
                        poseStack, bufferSource,
                        tag.topLine(), tag.topColor(),
                        tag.bottomLine(), tag.bottomColor(),
                        tag.x(), tag.y(), tag.z());
                if (tag.holdingMagnifier()) {
                    int[] seatRgb = DurakMagnifierRenderer.getSeatColor(tag.seatIndex());
                    DurakIcons.renderMagnifierIcon3D(
                            poseStack, bufferSource,
                            tag.x(), tag.y() + 0.34F, tag.z(),
                            0.20F, seatRgb[0], seatRgb[1], seatRgb[2], tag.isBot());
                }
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
        float deckShuffleP = TableVisualSyncState.getDeckShuffleProgress(tablePos, nowNs);
        if (deckShuffleP >= 0.0F && state.deckCount() > 0) {
            TableVisualSyncState.renderDeckShuffleAnimation(poseStack, bufferSource, packedLight, deckX, 0.004F, deckZ, deckShuffleP);
            return;
        }
        boolean canDraw = isActiveOpenTable && snap != null && snap.canDrawFromDeck();
        float deckLift = canDraw ? DurakTable3DInteraction.getDeckHoverLift() : 0.0F;

        if (canDraw) {
            float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 190_000_000.0);
            int alpha = Math.round(95 + 110 * pulse);
            poseStack.pushPose();
            poseStack.translate(deckX + 0.05F, 0.001F, deckZ);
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
                    deckX + 0.14F, 0.002F + trumpLift, deckZ,
                    DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H, 90.0F, packedLight);
            if (state.deckCount() > 1) {
                int layers = Math.min(10, Math.max(1, (state.deckCount() - 1) / 3 + 1));
                for (int i = 0; i < layers; i++) {
                    float topBoost = (i == layers - 1) ? deckLift : 0.0F;
                    float jitterRot = ((i % 3) - 1) * 1.8F;
                    float jx = deckX + ((i % 2 == 0) ? -0.004F : 0.004F);
                    float jz = deckZ + ((i % 3 == 0) ? 0.003F : -0.003F);
                    TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                            CardRenderer.getCardBackTexture(), CardRenderer.getCardBackEmissiveTexture(),
                            jx, 0.006F + i * 0.004F + topBoost, jz,
                            DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                            jitterRot, packedLight);
                }
            }
        } else if (state.trumpSuit() != null) {
            TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource,
                    CardRenderer.getSuitTexture(state.trumpSuit()),
                    deckX + 0.05F, 0.003F, deckZ, 0.28F, 0.28F, 0.0F, packedLight);
        }

        if (state.discardCount() > 0) {
            int discLayers = Math.min(9, Math.max(1, state.discardCount() / 3 + 1));
            for (int i = 0; i < discLayers; i++) {
                float jitterRot = -18.0F + ((i % 3) - 1) * 2.4F;
                float jx = DurakTable3DInteraction.DISCARD_X + ((i % 2 == 0) ? -0.004F : 0.004F);
                float jz = DurakTable3DInteraction.DISCARD_Z + ((i % 3 == 0) ? 0.003F : -0.003F);
                TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                        CardRenderer.getCardBackTexture(), CardRenderer.getCardBackEmissiveTexture(),
                        jx, 0.002F + i * 0.004F, jz,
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

        boolean epoletFormation = isEpoletFinishFormation(state.phase(), slots);

        for (int i = 0; i < count; i++) {
            DurakTable3DInteraction.SlotPose sp = epoletFormation
                    ? computeEpoletSlotPose(i, count)
                    : DurakTable3DInteraction.computeSlotPose(i, count);
            DurakClientSnapshot.TableSlotView slot = slots.get(i);
            boolean slotAccessible = magHighlight > 0.01F
                    && DurakTable3DInteraction.isSlotAccessibleForMagnifier(snap, i);
            int cardTint = (magHighlight > 0.01F && !slotAccessible)
                    ? Math.round(Mth.lerp(magHighlight, 255.0F, 191.0F)) // ~0.75 brightness for inaccessible/foreign cards
                    : 255;

            if (epoletFormation) {
                poseStack.pushPose();
                poseStack.translate(sp.x(), sp.y() - 0.0018F, sp.z());
                poseStack.mulPose(Axis.YP.rotationDegrees(sp.rotYDeg()));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        DurakTable3DInteraction.PLAY_CARD_W * 1.12F,
                        DurakTable3DInteraction.PLAY_CARD_H * 1.10F,
                        LightTexture.FULL_BRIGHT, 224, 180, 74, 145);
                poseStack.popPose();
            }

            if (holdingToDefend && !slot.isDefended() && hoveredSlot == i) {
                poseStack.pushPose();
                poseStack.translate(sp.x(), sp.y() - 0.0015F, sp.z());
                poseStack.mulPose(Axis.YP.rotationDegrees(sp.rotYDeg()));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        DurakTable3DInteraction.PLAY_CARD_W * 1.14F,
                        DurakTable3DInteraction.PLAY_CARD_H * 1.12F,
                        LightTexture.FULL_BRIGHT, 255, 224, 130, 185);
                poseStack.popPose();
            }

            if (slotAccessible) {
                float pulse = 0.62F + 0.38F * (float) Math.sin(nowNs / 210_000_000.0);
                boolean focused = hoveredSlot == i && (isViewerDefender ? !hoveredDef : hoveredDef);
                int hlAlpha = Math.round(magHighlight * (focused ? 225.0F : (105.0F + 65.0F * pulse)));
                int hlR = focused ? 255 : 135;
                int hlG = focused ? 236 : 230;
                int hlB = focused ? 132 : 255;
                poseStack.pushPose();
                if (isViewerDefender) {
                    poseStack.translate(sp.x(), sp.y() - 0.0014F, sp.z());
                    poseStack.mulPose(Axis.YP.rotationDegrees(sp.rotYDeg()));
                } else {
                    poseStack.translate(sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                            sp.y() + 0.0066F,
                            sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                    poseStack.mulPose(Axis.YP.rotationDegrees(sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG));
                }
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        DurakTable3DInteraction.PLAY_CARD_W * (focused ? 1.16F : 1.12F),
                        DurakTable3DInteraction.PLAY_CARD_H * (focused ? 1.14F : 1.10F),
                        LightTexture.FULL_BRIGHT, hlR, hlG, hlB, hlAlpha);
                poseStack.popPose();
            }

            if (!DurakCardFlightAnimator.isCardInFlight(tablePos, i, false, nowNs)) {
                int atkTint = (magHighlight > 0.01F && (!slotAccessible || !isViewerDefender))
                        ? Math.round(Mth.lerp(magHighlight, 255.0F, 191.0F))
                        : 255;
                if (atkTint == 255) {
                    TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                            CardRenderer.getCardTexture(slot.attackCard()),
                            CardRenderer.getCardEmissiveTexture(slot.attackCard()),
                            sp.x(), sp.y(), sp.z(),
                            DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                            sp.rotYDeg(), packedLight);
                } else {
                    poseStack.pushPose();
                    poseStack.translate(sp.x(), sp.y(), sp.z());
                    poseStack.mulPose(Axis.YP.rotationDegrees(sp.rotYDeg()));
                    TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                            CardRenderer.getCardTexture(slot.attackCard()),
                            CardRenderer.getCardEmissiveTexture(slot.attackCard()),
                            DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                            packedLight, atkTint, atkTint, atkTint, 255);
                    poseStack.popPose();
                }
            }

            if (slot.defenseCard() != null && !DurakCardFlightAnimator.isCardInFlight(tablePos, i, true, nowNs)) {
                int defTint = (magHighlight > 0.01F && (!slotAccessible || isViewerDefender))
                        ? Math.round(Mth.lerp(magHighlight, 255.0F, 191.0F))
                        : cardTint;
                if (defTint == 255) {
                    TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                            CardRenderer.getCardTexture(slot.defenseCard()),
                            CardRenderer.getCardEmissiveTexture(slot.defenseCard()),
                            sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                            sp.y() + 0.008F,
                            sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z,
                            DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                            sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG, packedLight);
                } else {
                    poseStack.pushPose();
                    poseStack.translate(sp.x() + DurakTable3DInteraction.DEFENSE_OFFSET_X,
                            sp.y() + 0.008F,
                            sp.z() + DurakTable3DInteraction.DEFENSE_OFFSET_Z);
                    poseStack.mulPose(Axis.YP.rotationDegrees(sp.rotYDeg() + DurakTable3DInteraction.DEFENSE_ROT_DEG));
                    TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                            CardRenderer.getCardTexture(slot.defenseCard()),
                            CardRenderer.getCardEmissiveTexture(slot.defenseCard()),
                            DurakTable3DInteraction.PLAY_CARD_W, DurakTable3DInteraction.PLAY_CARD_H,
                            packedLight, defTint, defTint, defTint, 255);
                    poseStack.popPose();
                }
            }

            if (bluffFlash && i == bluffSlot) {
                float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 90_000_000.0);
                int alpha = Math.round(90 + 90 * p);
                poseStack.pushPose();
                poseStack.translate(sp.x(), sp.y() + 0.015F, sp.z());
                poseStack.mulPose(Axis.YP.rotationDegrees(sp.rotYDeg()));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        DurakTable3DInteraction.PLAY_CARD_W * 1.12F,
                        DurakTable3DInteraction.PLAY_CARD_H * 1.10F,
                        LightTexture.FULL_BRIGHT, 255, 48, 48, alpha);
                poseStack.popPose();
            }
        }
    }

    private static boolean isEpoletFinishFormation(DurakGamePhase phase, List<DurakClientSnapshot.TableSlotView> slots) {
        if (phase != DurakGamePhase.FINISHED || slots.size() < 2 || slots.size() > 4) {
            return false;
        }
        var rank = slots.get(0).attackCard().rank();
        for (DurakClientSnapshot.TableSlotView s : slots) {
            if (s.isDefended() || s.attackCard().rank() != rank) {
                return false;
            }
        }
        return true;
    }

    private static DurakTable3DInteraction.SlotPose computeEpoletSlotPose(int index, int count) {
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
        List<Card> hand = snap.myHand();
        int count = hand.size();
        if (count == 0) {
            return;
        }
        int selectedId = DurakTable3DInteraction.getSelectedCardId();
        int hoveredId = DurakTable3DInteraction.getHoveredHandCardId();
        var trumpSuit = snap.trumpSuit();

        int hoveredIdx = -1;
        for (int i = 0; i < count; i++) {
            Card card = hand.get(i);
            if (card.getId() == hoveredId) {
                hoveredIdx = i;
                continue;
            }
            renderSingleHandCard(card, i, count, selectedId, hoveredId, trumpSuit, poseStack, bufferSource, packedLight);
        }
        if (hoveredIdx >= 0) {
            renderSingleHandCard(hand.get(hoveredIdx), hoveredIdx, count, selectedId, hoveredId, trumpSuit, poseStack, bufferSource, packedLight);
        }
    }

    private void renderSingleHandCard(Card card,
                                      int index,
                                      int count,
                                      int selectedId,
                                      int hoveredId,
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
        boolean isTrump = trumpSuit != null && card.suit() == trumpSuit;
        int light = (isSelected || isHovered) ? LightTexture.FULL_BRIGHT : packedLight;

        poseStack.pushPose();
        poseStack.translate(pose.x(), pose.y(), pose.z());
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.fanYawDeg()));
        poseStack.mulPose(Axis.XP.rotationDegrees(pose.tiltXDeg()));

        if (isSelected) {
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
        } else if (isTrump) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0016F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + 0.026F, h + 0.026F, LightTexture.FULL_BRIGHT, 58, 32, 4, 240);
            poseStack.popPose();
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0010F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + 0.018F, h + 0.018F, LightTexture.FULL_BRIGHT, 248, 192, 34, 245);
            poseStack.popPose();
        }

        if (isTrump) {
            TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                    CardRenderer.getCardTexture(card), CardRenderer.getCardEmissiveTexture(card),
                    w, h, light, 255, 242, 188, 255);

            // Contrast gold header bar along the card's own top margin (above rank/suit)
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0008F, -h * 0.478F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w * 0.94F, h * 0.038F, LightTexture.FULL_BRIGHT, 248, 190, 28, 240);
            poseStack.popPose();

            // Compact royal crown badge on the always-visible top-left edge of the fan
            float badgeW = w * 0.34F;
            float badgeH = badgeW * (64.0F / 96.0F);
            poseStack.pushPose();
            poseStack.translate(-w * 0.31F, 0.0014F, -h * 0.535F);
            TableBlockEntityRenderer.renderQuad3D(poseStack, bufferSource,
                    CardRenderer.TRUMP_BADGE, badgeW, badgeH, LightTexture.FULL_BRIGHT, 255, 255, 255, 255);
            poseStack.popPose();
        } else {
            TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                    CardRenderer.getCardTexture(card), CardRenderer.getCardEmissiveTexture(card),
                    w, h, light, 255, 255, 255, 255);
        }
        poseStack.popPose();
    }
}
