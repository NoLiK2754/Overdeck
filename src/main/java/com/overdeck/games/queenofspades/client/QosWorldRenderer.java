package com.overdeck.games.queenofspades.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableGameWorldRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.queenofspades.engine.QosClientSnapshot;
import com.overdeck.games.queenofspades.engine.QosPairFinder;
import com.overdeck.games.queenofspades.engine.QosPhase;
import com.overdeck.games.queenofspades.engine.QosWorldRenderState;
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
import java.util.Set;
import java.util.UUID;

/**
 * 3D tabletop renderer for Queen of Spades hosted inside {@link TableBlockEntityRenderer}.
 */
public final class QosWorldRenderer implements TableGameWorldRenderer<QosWorldRenderState> {

    @Override
    public void render(BlockPos tablePos, QosWorldRenderState state, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        float viewerAngle = TableClientTransform.getViewerAngleDegrees(tablePos);
        if (state.phase() == QosPhase.LOBBY) {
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

        boolean isActiveOpen = QosTable3DInteraction.isActiveTable(tablePos);
        if (isActiveOpen && !TableCameraManager.isFreeLookActive()
                && !(Minecraft.getInstance().screen instanceof TableScreen)) {
            QosTable3DInteraction.clearState();
            isActiveOpen = false;
        }
        if (isActiveOpen) {
            QosTable3DInteraction.advanceAnimations();
        }
        QosClientSnapshot snap = isActiveOpen ? QosTable3DInteraction.getLatestSnapshot() : null;
        UUID viewerUuid = snap != null ? snap.viewerUuid() : null;
        boolean hideOwnFan = isActiveOpen && snap != null && !snap.spectator()
                && snap.phase().isInMatch() && snap.phase() != QosPhase.ROUND_END;

        // 1. Unrotated world-space participants, chair ghost bots, card fans, and 3D role nametags
        if (state.phase().isInMatch()) {
            renderParticipants(tablePos, state, viewerUuid, viewerAngle, isActiveOpen, hideOwnFan, partialTick,
                    poseStack, bufferSource, packedLight, packedOverlay);
        }

        // 2. Client-rotated tabletop surface
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));

        long nowNs = System.nanoTime();
        renderDiscardPile(state, poseStack, bufferSource, packedLight);

        if (state.phase() == QosPhase.DRAWING && state.donorCardCount() > 0 && (snap != null && snap.canDrawFromDonor() || state.botHoverDonorIndex() >= 0)) {
            int donorSlot = -1;
            for (QosWorldRenderState.SeatVisual sv : state.seats()) {
                if (sv.donor()) {
                    donorSlot = sv.chairSlotIndex();
                    break;
                }
            }
            renderDonorFan(tablePos, donorSlot, state, snap, isActiveOpen, poseStack, bufferSource, packedLight, nowNs);
        }

        if (state.phase() == QosPhase.ROUND_END && state.revealedQueenCard() != null) {
            renderRevealedQueen(state.revealedQueenCard(), poseStack, bufferSource, nowNs);
        }

        if (hideOwnFan) {
            renderLocalHand(snap, poseStack, bufferSource, packedLight);
        }

        poseStack.popPose();
    }

    private record QueuedTag(String top, int topColor, String bottom, int bottomColor, float x, float y, float z) {
    }

    private void renderLobbyRimNameplates(BlockPos tablePos,
                                          QosWorldRenderState state,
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
        for (QosWorldRenderState.SeatVisual seat : state.seats()) {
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

    private void renderParticipants(BlockPos tablePos, QosWorldRenderState state, UUID viewerUuid,
                                    float viewerAngle,
                                    boolean isActiveOpen, boolean hideOwnFan, float partialTick,
                                    PoseStack poseStack, MultiBufferSource bufferSource,
                                    int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;
        Player localPlayer = mc.player;
        double cx = tablePos.getX() + 0.5D;
        double topY = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;
        double cz = tablePos.getZ() + 0.5D;
        List<QueuedTag> tags = new ArrayList<>();
        List<TableChairSlots.Slot> allSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        java.util.Set<Integer> humanOccupiedSlots = new java.util.HashSet<>();
        for (QosWorldRenderState.SeatVisual sv : state.seats()) {
            if (!BotIdentityRegistry.isBotUuid(sv.playerUuid()) && !sv.leftTable()
                    && sv.chairSlotIndex() >= 0 && sv.chairSlotIndex() < allSlots.size()) {
                humanOccupiedSlots.add(sv.chairSlotIndex());
            }
        }

        for (QosWorldRenderState.SeatVisual seat : state.seats()) {
            boolean isBot = BotIdentityRegistry.isBotUuid(seat.playerUuid());
            boolean isLocal = localPlayer != null && localPlayer.getUUID().equals(seat.playerUuid());
            String name = seat.playerName() != null ? seat.playerName() : "";

            int topColor;
            String bottom;
            int bottomColor;
            if (seat.safe()) {
                topColor = 0xFF55CC88;
                bottom = "✔ ВЫШЕЛ";
                bottomColor = 0xFF55CC88;
            } else if (seat.drawer() && state.phase() == QosPhase.RESOLVE_PAIR) {
                topColor = 0xFFFFDD55;
                bottom = "✦ СБРОС ПАРЫ";
                bottomColor = 0xFFFFDD55;
            } else if (seat.drawer()) {
                topColor = 0xFF55FF55;
                bottom = "➜ ТЯНЕТ";
                bottomColor = 0xFF55FF55;
            } else if (seat.donor()) {
                topColor = 0xFFFFAA00;
                bottom = "◈ ОТДАЁТ";
                bottomColor = 0xFFFFAA00;
            } else {
                topColor = 0xFFDDDDDD;
                bottom = state.phase() == QosPhase.INITIAL_DISCARD ? "✦ СБРОС ПАР" : "● В ИГРЕ";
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
            if (seat.safe()) {
                rimStatus = I18n.get("gui.overdeck.rim.finished");
                rimStatusColor = 0x55CC88;
            } else if (seat.drawer() && state.phase() == QosPhase.RESOLVE_PAIR) {
                rimStatus = I18n.get("gui.overdeck.rim.qos_discard");
                rimStatusColor = 0xFFDD55;
                isActiveTurn = true;
            } else if (seat.drawer()) {
                rimStatus = I18n.get("gui.overdeck.rim.qos_draws");
                rimStatusColor = 0x66FF77;
                isActiveTurn = true;
            } else if (seat.donor()) {
                rimStatus = I18n.get("gui.overdeck.rim.qos_gives");
                rimStatusColor = 0xFFBB33;
                isActiveTurn = true;
            } else if (state.phase() == QosPhase.INITIAL_DISCARD) {
                rimStatus = I18n.get("gui.overdeck.rim.qos_discard");
                rimStatusColor = 0xFFDD55;
            } else {
                rimStatus = I18n.get("gui.overdeck.rim.waiting");
                rimStatusColor = 0xB8B8B8;
            }
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, name, rimStatus, rimStatusColor,
                    isLocal, isActiveTurn, slot, viewerAngle);
            Direction facing = slot.facing();
            BlockState cs = level.getBlockState(TableChairSlots.slotPos(tablePos, slot));
            if (cs.getBlock() instanceof ChairBlock) {
                facing = cs.getValue(ChairBlock.FACING);
            }
            float yawRad = TableChairSlots.yawRadForFacing(facing);

            if (isBot) {
                TableParticipantRenderer.renderGhostBotAndChair(level, tablePos, slot, poseStack, bufferSource, packedLight, packedOverlay);
                if (seat.cardCount() > 0) {
                    poseStack.pushPose();
                    poseStack.translate(slot.dx(), 1.08F - TableBlockEntityRenderer.TABLE_TOP_Y, slot.dz());
                    poseStack.mulPose(Axis.YP.rotation(yawRad));
                    poseStack.translate(0.0F, 0.0F, -0.40F);
                    TableParticipantRenderer.renderHandFanInHands(
                            tablePos, slot.index(), poseStack, bufferSource, packedLight, seat.cardCount(), System.nanoTime());
                    poseStack.popPose();
                }
                float headY = 2.52F - TableBlockEntityRenderer.TABLE_TOP_Y;
                TableParticipantRenderer.renderFloatingEmoteIfActive(tablePos, seat.playerUuid(), poseStack, bufferSource, slot.dx(), headY + 0.42F, slot.dz());
                tags.add(new QueuedTag(name, topColor, bottom, bottomColor, slot.dx(), headY, slot.dz()));
            } else {
                Player remote = level.getPlayerByUUID(seat.playerUuid());
                float px, pz, handY, headY;
                if (remote != null && !seat.leftTable()) {
                    px = (float) (Mth.lerp(partialTick, remote.xo, remote.getX()) - cx);
                    pz = (float) (Mth.lerp(partialTick, remote.zo, remote.getZ()) - cz);
                    handY = Math.max(0.06F, (float) (Mth.lerp(partialTick, remote.yo, remote.getY()) + 0.92D - topY));
                    headY = (float) (Mth.lerp(partialTick, remote.yo, remote.getY()) + remote.getBbHeight() + 0.55D - topY);
                } else {
                    px = slot.dx();
                    pz = slot.dz();
                    handY = 1.08F - TableBlockEntityRenderer.TABLE_TOP_Y;
                    headY = 2.52F - TableBlockEntityRenderer.TABLE_TOP_Y;
                }
                boolean cardsOnArmrest = seat.leftTable() || (isLocal && (TableCameraManager.isFreeLookActive() || !isActiveOpen));
                if (seat.cardCount() > 0) {
                    if (cardsOnArmrest) {
                        poseStack.pushPose();
                        poseStack.translate(slot.dx(), 0.926F - TableBlockEntityRenderer.TABLE_TOP_Y, slot.dz());
                        poseStack.mulPose(Axis.YP.rotation(yawRad));
                        TableParticipantRenderer.renderArmrestCards(poseStack, bufferSource, packedLight, seat.cardCount());
                        poseStack.popPose();
                    } else if (!(hideOwnFan && viewerUuid != null && viewerUuid.equals(seat.playerUuid()))) {
                        poseStack.pushPose();
                        poseStack.translate(px, handY, pz);
                        poseStack.mulPose(Axis.YP.rotation(yawRad));
                        poseStack.translate(0.0F, 0.0F, -0.38F);
                        TableParticipantRenderer.renderHandFanInHands(
                                tablePos, slot.index(), poseStack, bufferSource, packedLight, seat.cardCount(), System.nanoTime());
                        poseStack.popPose();
                    }
                }
                TableParticipantRenderer.renderFloatingEmoteIfActive(tablePos, seat.playerUuid(), poseStack, bufferSource, px, headY + 0.42F, pz);
                if (!(isLocal && !TableCameraManager.isTopDownActive())) {
                    tags.add(new QueuedTag(name, topColor, bottom, bottomColor, px, headY, pz));
                }
            }
        }

        if (!tags.isEmpty()) {
            if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
                bs.endBatch();
            }
            for (QueuedTag t : tags) {
                TableParticipantRenderer.renderTwoLineBillboardNametag(poseStack, bufferSource,
                        t.top(), t.topColor(), t.bottom(), t.bottomColor(), t.x(), t.y(), t.z());
            }
        }
    }

    private void renderDiscardPile(QosWorldRenderState state, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        if (state.discardPileCount() <= 0) return;
        int layers = Math.min(8, Math.max(1, state.discardPileCount() / 4));
        float topY = 0.004F;
        for (int i = 0; i < layers; i++) {
            float rot = -10.0F + ((i % 3) - 1) * 3.5F;
            TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                    CardRenderer.getCardBackTexture(), CardRenderer.getCardBackEmissiveTexture(),
                    QosTable3DInteraction.DISCARD_X, topY, QosTable3DInteraction.DISCARD_Z,
                    QosTable3DInteraction.PLAY_CARD_W, QosTable3DInteraction.PLAY_CARD_H, rot, packedLight);
            topY += 0.005F;
        }
        List<Card> pair = state.lastDiscardedPair();
        if (pair.size() == 2) {
            TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                    CardRenderer.getCardTexture(pair.get(0)), CardRenderer.getCardEmissiveTexture(pair.get(0)),
                    QosTable3DInteraction.DISCARD_X - 0.14F, topY + 0.005F, QosTable3DInteraction.DISCARD_Z,
                    QosTable3DInteraction.PLAY_CARD_W, QosTable3DInteraction.PLAY_CARD_H, -12.0F, packedLight);
            TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                    CardRenderer.getCardTexture(pair.get(1)), CardRenderer.getCardEmissiveTexture(pair.get(1)),
                    QosTable3DInteraction.DISCARD_X + 0.14F, topY + 0.011F, QosTable3DInteraction.DISCARD_Z + 0.02F,
                    QosTable3DInteraction.PLAY_CARD_W, QosTable3DInteraction.PLAY_CARD_H, 10.0F, packedLight);
        }
    }

    private void renderDonorFan(BlockPos tablePos, int donorSlotIndex, QosWorldRenderState state, QosClientSnapshot snap, boolean isActiveOpen,
                                PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, long nowNs) {
        int count = state.donorCardCount();
        int hoveredIdx = (isActiveOpen && snap != null && snap.canDrawFromDonor())
                ? QosTable3DInteraction.getHoveredDonorIndex() : state.botHoverDonorIndex();
        float shuffleP = TableVisualSyncState.getHandShuffleProgress(tablePos, donorSlotIndex, nowNs);
        for (int i = 0; i < count; i++) {
            QosTable3DInteraction.CardPose pose = QosTable3DInteraction.computeDonorCardPose(i, count, nowNs);
            float shufX = 0.0F;
            float shufY = 0.0F;
            if (shuffleP >= 0.0F) {
                float splitEnv = (float) Math.sin(shuffleP * Math.PI);
                float riffle = (float) Math.sin(shuffleP * Math.PI * 6.0F);
                float side = (i % 2 == 0) ? -1.0F : 1.0F;
                shufX = side * 0.18F * splitEnv * (0.4F + 0.6F * Math.abs(riffle));
                shufY = Math.abs(riffle) * 0.06F * splitEnv;
            }
            poseStack.pushPose();
            poseStack.translate(pose.x() + shufX, pose.y() + shufY, pose.z());
            poseStack.mulPose(Axis.YP.rotationDegrees(pose.yawDeg()));
            poseStack.mulPose(Axis.XP.rotationDegrees(pose.tiltXDeg()));
            if (i == hoveredIdx) {
                poseStack.translate(0.0F, -0.002F, 0.0F);
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        QosTable3DInteraction.DONOR_CARD_W * 1.12F, QosTable3DInteraction.DONOR_CARD_H * 1.10F,
                        LightTexture.FULL_BRIGHT, 255, 220, 105, 220);
                poseStack.translate(0.0F, 0.002F, 0.0F);
            }
            TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                    CardRenderer.getCardBackTexture(), CardRenderer.getCardBackEmissiveTexture(),
                    QosTable3DInteraction.DONOR_CARD_W, QosTable3DInteraction.DONOR_CARD_H, packedLight, 255, 255, 255, 255);
            poseStack.popPose();
        }
    }

    private void renderRevealedQueen(Card queen, PoseStack poseStack, MultiBufferSource bufferSource, long nowNs) {
        float pulse = 0.65F + 0.35F * (float) Math.sin(nowNs / 220_000_000.0);
        poseStack.pushPose();
        poseStack.translate(0.0F, 0.16F + (float) Math.sin(nowNs / 320_000_000.0) * 0.02F, 0.12F);
        poseStack.mulPose(Axis.XP.rotationDegrees(18.0F));
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                QosTable3DInteraction.PLAY_CARD_W * 1.55F, QosTable3DInteraction.PLAY_CARD_H * 1.48F,
                LightTexture.FULL_BRIGHT, 165, 92, 235, Math.round(110 + 90 * pulse));
        poseStack.translate(0.0F, 0.004F, 0.0F);
        TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                CardRenderer.getCardTexture(queen), CardRenderer.getCardEmissiveTexture(queen),
                QosTable3DInteraction.PLAY_CARD_W * 1.38F, QosTable3DInteraction.PLAY_CARD_H * 1.38F,
                LightTexture.FULL_BRIGHT, 255, 255, 255, 255);
        poseStack.popPose();
    }

    private void renderLocalHand(QosClientSnapshot snap, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        List<Card> hand = QosTable3DInteraction.getOrderedHand(snap);
        if (hand.isEmpty()) {
            return;
        }
        boolean sortMode = QosTable3DInteraction.isSortModeActive();
        int draggingId = QosTable3DInteraction.getDraggingHandCardId();
        int selectedId = QosTable3DInteraction.getSelectedCardId();
        int hoveredId = QosTable3DInteraction.getHoveredHandCardId();
        int topIdx = -1;
        for (int i = 0; i < hand.size(); i++) {
            Card c = hand.get(i);
            if (c.getId() == draggingId || (draggingId < 0 && c.getId() == hoveredId)) {
                topIdx = i;
                continue;
            }
            renderSingleHandCard(c, i, hand.size(), selectedId, hoveredId, draggingId, sortMode, poseStack, bufferSource, packedLight);
        }
        if (topIdx >= 0) {
            renderSingleHandCard(hand.get(topIdx), topIdx, hand.size(), selectedId, hoveredId, draggingId, sortMode, poseStack, bufferSource, packedLight);
        }
        if (hand.size() > 1) {
            HandSortButton3D.render(
                    poseStack, bufferSource,
                    QosTable3DInteraction.computeSortButtonPose(hand.size()),
                    sortMode,
                    QosTable3DInteraction.isHoveredSortButton3D(),
                    packedLight);
        }
    }

    private void renderSingleHandCard(Card c, int index, int count, int selectedId, int hoveredId,
                                      int draggingId, boolean sortMode,
                                      PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        QosTable3DInteraction.CardPose pose = QosTable3DInteraction.computeHandPose(index, count, c.getId());
        float w = QosTable3DInteraction.HAND_CARD_W * pose.scale();
        float h = QosTable3DInteraction.HAND_CARD_H * pose.scale();
        boolean isSelected = (c.getId() == selectedId);
        boolean isHovered = (c.getId() == hoveredId);
        boolean isDragged = (c.getId() == draggingId);
        int light = (isSelected || isHovered || isDragged) ? LightTexture.FULL_BRIGHT : packedLight;
        poseStack.pushPose();
        poseStack.translate(pose.x(), pose.y(), pose.z());
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.yawDeg()));
        poseStack.mulPose(Axis.XP.rotationDegrees(pose.tiltXDeg()));
        if (sortMode) {
            poseStack.translate(0.0F, -0.002F, 0.0F);
            int outlineA = isDragged ? 235 : (isHovered ? 205 : 140);
            float pad = isDragged ? 0.028F : (isHovered ? 0.022F : 0.016F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource, w + pad, h + pad,
                    LightTexture.FULL_BRIGHT,
                    isDragged ? 128 : 84, isDragged ? 255 : 226, isDragged ? 156 : 122, outlineA);
            poseStack.translate(0.0F, 0.002F, 0.0F);
        } else if (isSelected) {
            poseStack.translate(0.0F, -0.002F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource, w * 1.11F, h * 1.10F,
                    LightTexture.FULL_BRIGHT, 242, 230, 180, 225);
            poseStack.translate(0.0F, 0.002F, 0.0F);
        } else if (isHovered) {
            poseStack.translate(0.0F, -0.002F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource, w * 1.08F, h * 1.07F,
                    LightTexture.FULL_BRIGHT, 255, 248, 210, 150);
            poseStack.translate(0.0F, 0.002F, 0.0F);
        }
        TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                CardRenderer.getCardTexture(c), CardRenderer.getCardEmissiveTexture(c),
                w, h, light, 255, 255, 255, 255);
        poseStack.popPose();
    }
}
