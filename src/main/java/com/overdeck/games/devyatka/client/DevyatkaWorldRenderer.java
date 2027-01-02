package com.overdeck.games.devyatka.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.OverdeckClientConfig;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableGameWorldRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.DeckStyleRegistry;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.TableDealAnimator;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.devyatka.engine.DevyatkaClientSnapshot;
import com.overdeck.games.devyatka.engine.DevyatkaPhase;
import com.overdeck.games.devyatka.engine.DevyatkaWorldRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Full 3D in-world tabletop renderer for Devyatka (Nines) hosted inside {@link TableBlockEntityRenderer}.
 * Renders 4 suit cascades outward from 9s, semi-transparent center markers for unopened suits,
 * pulsing legal drop zones, opponent fans/nametags, and the local player's highlighted 3D hand.
 */
public final class DevyatkaWorldRenderer implements TableGameWorldRenderer<DevyatkaWorldRenderState> {

    private record QueuedNametag(String topLine, int topColor, String bottomLine, int bottomColor,
                                 float x, float y, float z) {
    }

    private record SeatBadgeStyle(int topColor, String bottomLine, int bottomColor,
                                  String rimStatus, int rimStatusColor, boolean activeTurn) {
    }

    private final List<QueuedNametag> nametagScratch = new ArrayList<>(6);
    private final Set<Integer> humanOccupiedScratch = new HashSet<>(6);

    @Override
    public void render(BlockPos tablePos, DevyatkaWorldRenderState state, float clientAngle, float viewerAngle,
                       float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
                       int packedLight, int packedOverlay) {
        if (state == null) {
            return;
        }

        if (state.phase() == DevyatkaPhase.LOBBY) {
            TableDealAnimator.clear(tablePos);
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

        boolean isActiveOpen = DevyatkaTable3DInteraction.isActiveTable(tablePos);
        if (isActiveOpen && !TableCameraManager.isFreeLookActive()
                && !(Minecraft.getInstance().screen instanceof TableScreen)) {
            DevyatkaTable3DInteraction.clearViewState();
            isActiveOpen = false;
        }
        if (isActiveOpen) {
            DevyatkaTable3DInteraction.advanceAnimations();
        }
        DevyatkaClientSnapshot snap = isActiveOpen ? DevyatkaTable3DInteraction.getLatestSnapshot() : null;
        UUID viewerUuid = snap != null ? snap.viewerUuid() : null;
        boolean hideOwnFan = isActiveOpen && snap != null && !snap.spectator()
                && snap.phase().isInMatch() && snap.phase() != DevyatkaPhase.ROUND_END;

        // 1. World-space participants (bots, humans, opponent fans, rim nameplates, 3D nametags)
        renderParticipants(tablePos, state, viewerUuid, viewerAngle, isActiveOpen, hideOwnFan, partialTick,
                poseStack, bufferSource, packedLight, packedOverlay);

        // 2. Client-rotated tabletop surface: 4 suit tracks, target slot highlights, and local 3D hand
        long nowNs = System.nanoTime();
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));

        renderBoardTracks(tablePos, clientAngle, state, snap, isActiveOpen, poseStack, bufferSource, packedLight, nowNs);

        boolean inDealing = state.phase() == DevyatkaPhase.DEALING;
        if (TableDealAnimator.needsTick(tablePos, inDealing)) {
            List<TableDealAnimator.DealSeatTarget> dealTargets = new ArrayList<>(state.seats().size());
            for (DevyatkaWorldRenderState.SeatVisual sv : state.seats()) {
                dealTargets.add(new TableDealAnimator.DealSeatTarget(
                        sv.angleRad(), sv.cardCount(),
                        viewerUuid != null && viewerUuid.equals(sv.playerUuid())));
            }
            TableDealAnimator.observeAndRender(
                    tablePos, state.isMatchActive(), inDealing,
                    0.0F, 0.0F, true, dealTargets, clientAngle, isActiveOpen,
                    DevyatkaTable3DInteraction.getCurrentHandBaseX(),
                    DevyatkaTable3DInteraction.getCurrentHandBaseY(),
                    DevyatkaTable3DInteraction.getCurrentHandBaseZ(),
                    nowNs, poseStack, bufferSource, packedLight);
        }

        if (hideOwnFan && DevyatkaTable3DInteraction.getCurrentHandHideOffsetY() > -0.52F) {
            renderLocalPlayerHand(tablePos, snap, nowNs, poseStack, bufferSource, packedLight);
        }

        poseStack.popPose();
    }

    private final TableBlockEntityRenderer.FlatCardBatch boardCardBatch =
            new TableBlockEntityRenderer.FlatCardBatch();

    private void renderBoardTracks(BlockPos tablePos,
                                   float clientAngle,
                                   DevyatkaWorldRenderState state,
                                   DevyatkaClientSnapshot snap,
                                   boolean isActiveOpen,
                                   PoseStack poseStack,
                                   MultiBufferSource bufferSource,
                                   int packedLight,
                                   long nowNs) {
        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 210_000_000.0);
        boolean themedDeck = DeckStyleRegistry.getActive().usesTintedSuitIcons();
        boardCardBatch.clear();

        for (DevyatkaWorldRenderState.TrackVisual tv : state.tracks()) {
            Suit suit = tv.suit();
            int suitRgb = CardRenderer.getActiveSuitTextColorRgb(suit);
            DevyatkaTable3DInteraction.BoardSlotPose centerPose =
                    DevyatkaTable3DInteraction.computeBoardSlotPose(suit, Rank.NINE, state.deckSize(), tablePos, clientAngle);

            if (!tv.opened()) {
                // Semi-transparent center anchor marker for unopened 9 slot tinted by active deck's suit color
                boolean isOpeningNineD = state.firstTurn() && suit == Suit.DIAMONDS;
                int bgAlpha = isOpeningNineD ? Math.round(92 + 76 * pulse) : 58;
                int sr = (suitRgb >> 16) & 0xFF;
                int sg = (suitRgb >> 8) & 0xFF;
                int sb = suitRgb & 0xFF;
                int r = isOpeningNineD ? sr : (themedDeck ? Math.round(sr * 0.35F + 16) : 22);
                int g = isOpeningNineD ? sg : (themedDeck ? Math.round(sg * 0.35F + 38) : 64);
                int b = isOpeningNineD ? sb : (themedDeck ? Math.round(sb * 0.35F + 24) : 38);

                poseStack.pushPose();
                poseStack.translate(centerPose.x(), 0.002F, centerPose.z());
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        centerPose.w() * 0.96F, centerPose.h() * 0.96F,
                        isOpeningNineD ? LightTexture.FULL_BRIGHT : packedLight, r, g, b, bgAlpha);
                poseStack.popPose();

                float iconSize = centerPose.w() * 0.58F;
                TableBlockEntityRenderer.renderActiveSuitEmblem(poseStack, bufferSource, suit,
                        centerPose.x(), 0.0038F, centerPose.z(),
                        iconSize, 0.0F,
                        isOpeningNineD ? LightTexture.FULL_BRIGHT : packedLight);
            } else if (tv.low() != null && tv.high() != null) {
                // Render outward from 9: first 9, then lower branch 8->low, then upper branch 10->high
                queueTrackCard(tablePos, clientAngle, boardCardBatch, suit, Rank.NINE, state, poseStack, bufferSource, packedLight);
                for (int ord = Rank.NINE.ordinal() - 1; ord >= tv.low().ordinal(); ord--) {
                    queueTrackCard(tablePos, clientAngle, boardCardBatch, suit, Rank.fromOrdinal(ord), state, poseStack, bufferSource, packedLight);
                }
                for (int ord = Rank.NINE.ordinal() + 1; ord <= tv.high().ordinal(); ord++) {
                    queueTrackCard(tablePos, clientAngle, boardCardBatch, suit, Rank.fromOrdinal(ord), state, poseStack, bufferSource, packedLight);
                }
            }
        }
        boardCardBatch.flush(poseStack, bufferSource);

        // Render interactive glowing drop slots when it's the local player's turn
        if (isActiveOpen && snap != null && snap.canPlayCard()
                && !DevyatkaTable3DInteraction.isSortModeActive()
                && !snap.legalCardIds().isEmpty()) {
            int selectedId = DevyatkaTable3DInteraction.getSelectedCardId();
            int hoveredTargetId = DevyatkaTable3DInteraction.getHoveredTargetCardId();
            boolean hasSelected = selectedId >= 0 && snap.legalCardIds().contains(selectedId);

            for (int legalId : snap.legalCardIds()) {
                if (hasSelected && legalId != selectedId) {
                    continue;
                }
                Card c = Card.fromId(legalId);
                DevyatkaTable3DInteraction.BoardSlotPose slotPose =
                        DevyatkaTable3DInteraction.computeBoardSlotPose(c.suit(), c.rank(), snap.deckSize(), tablePos, clientAngle);
                boolean focused = (legalId == hoveredTargetId) || (hasSelected && legalId == selectedId);
                int alpha = focused ? Math.round(145 + 75 * pulse) : Math.round(72 + 46 * pulse);
                int suitRgb = CardRenderer.getActiveSuitTextColorRgb(c.suit());
                int sr = (suitRgb >> 16) & 0xFF;
                int sg = (suitRgb >> 8) & 0xFF;
                int sb = suitRgb & 0xFF;
                int r = themedDeck
                        ? (focused ? Math.min(255, Math.round(sr * 0.78F + 56)) : sr)
                        : (focused ? 255 : 112);
                int g = themedDeck
                        ? (focused ? Math.min(255, Math.round(sg * 0.78F + 56)) : sg)
                        : (focused ? 228 : 238);
                int b = themedDeck
                        ? (focused ? Math.min(255, Math.round(sb * 0.78F + 56)) : sb)
                        : (focused ? 120 : 148);

                poseStack.pushPose();
                poseStack.translate(slotPose.x(), slotPose.y() + 0.0025F, slotPose.z());
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        slotPose.w() * (focused ? 1.06F : 0.98F),
                        slotPose.h() * (focused ? 1.06F : 0.98F),
                        LightTexture.FULL_BRIGHT, r, g, b, alpha);
                poseStack.popPose();
            }
        }
    }

    private static void queueTrackCard(BlockPos tablePos, float clientAngle,
                                       TableBlockEntityRenderer.FlatCardBatch batch,
                                       Suit suit, Rank rank, DevyatkaWorldRenderState state,
                                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        Card card = Card.of(suit, rank);
        DevyatkaTable3DInteraction.BoardSlotPose pose =
                DevyatkaTable3DInteraction.computeBoardSlotPose(suit, rank, state.deckSize(), tablePos, clientAngle);
        boolean isLastPlayed = card.equals(state.lastPlayedCard());
        if (isLastPlayed) {
            poseStack.pushPose();
            poseStack.translate(pose.x(), pose.y() - 0.0012F, pose.z());
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    pose.w() * 1.10F, pose.h() * 1.08F,
                    LightTexture.FULL_BRIGHT, 245, 206, 98, 175);
            poseStack.popPose();
        }
        batch.add(card, pose.x(), pose.y(), pose.z(), pose.w(), pose.h(), 0.0F,
                isLastPlayed ? LightTexture.FULL_BRIGHT : packedLight);
    }

    private void renderLocalPlayerHand(BlockPos tablePos,
                                       DevyatkaClientSnapshot snap,
                                       long nowNs,
                                       PoseStack poseStack,
                                       MultiBufferSource bufferSource,
                                       int packedLight) {
        List<Card> hand = DevyatkaTable3DInteraction.getOrderedHand(snap);
        int fullCount = hand.size();
        int count = TableDealAnimator.getLocalVisibleHandCount(tablePos, fullCount, nowNs);
        if (count == 0) {
            return;
        }
        boolean dealingPartial = count < fullCount;
        boolean sortMode = DevyatkaTable3DInteraction.isSortModeActive();
        int draggingId = DevyatkaTable3DInteraction.getDraggingHandCardId();
        int selectedId = DevyatkaTable3DInteraction.getSelectedCardId();
        int hoveredId = DevyatkaTable3DInteraction.getHoveredHandCardId();
        boolean isMyTurn = snap.canPlayCard() && !sortMode;

        int topIdx = -1;
        for (int i = 0; i < count; i++) {
            Card card = hand.get(i);
            if (card.getId() == draggingId || (draggingId < 0 && card.getId() == hoveredId)) {
                topIdx = i;
                continue;
            }
            renderSingleHandCard(card, i, count, snap, selectedId, hoveredId, draggingId, sortMode, isMyTurn,
                    poseStack, bufferSource, packedLight);
        }
        if (topIdx >= 0) {
            renderSingleHandCard(hand.get(topIdx), topIdx, count, snap, selectedId, hoveredId, draggingId, sortMode, isMyTurn,
                    poseStack, bufferSource, packedLight);
        }
        if (!dealingPartial && DevyatkaTable3DInteraction.shouldShowSortButton(count)) {
            HandSortButton3D.render(
                    poseStack, bufferSource,
                    DevyatkaTable3DInteraction.computeSortButtonPose(count),
                    sortMode,
                    DevyatkaTable3DInteraction.isHoveredSortButton3D(),
                    packedLight);
        }
    }

    private void renderSingleHandCard(Card card,
                                      int index,
                                      int count,
                                      DevyatkaClientSnapshot snap,
                                      int selectedId,
                                      int hoveredId,
                                      int draggingId,
                                      boolean sortMode,
                                      boolean isMyTurn,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        int cardId = card.getId();
        DevyatkaTable3DInteraction.HandCardPose pose = DevyatkaTable3DInteraction.computeHandCardPose(index, count, cardId);
        float w = DevyatkaTable3DInteraction.HAND_CARD_W * pose.scale();
        float h = DevyatkaTable3DInteraction.HAND_CARD_H * pose.scale();
        boolean isSelected = (cardId == selectedId);
        boolean isHovered = (cardId == hoveredId);
        boolean isDragged = (cardId == draggingId);
        boolean isLegal = isMyTurn && snap.legalCardIds().contains(cardId);

        // Gently lift legal cards during player's turn so valid plays stand out immediately
        float legalLiftY = (isLegal && !isSelected && !isHovered) ? 0.026F : 0.0F;
        int tint = (isMyTurn && !isLegal && !isHovered) ? 172 : 255;
        int light = (isSelected || isHovered || isDragged || isLegal) ? LightTexture.FULL_BRIGHT : packedLight;

        poseStack.pushPose();
        poseStack.translate(pose.x(), pose.y() + legalLiftY, pose.z());
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.yawDeg()));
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
                    w + 0.030F, h + 0.030F, LightTexture.FULL_BRIGHT, 255, 226, 128, 235);
            poseStack.popPose();
        } else if (isLegal) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0018F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + (isHovered ? 0.026F : 0.018F), h + (isHovered ? 0.026F : 0.018F),
                    LightTexture.FULL_BRIGHT, 108, 240, 148, isHovered ? 220 : 155);
            poseStack.popPose();
        } else if (isHovered) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0018F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + 0.016F, h + 0.016F, LightTexture.FULL_BRIGHT, 220, 220, 220, 110);
            poseStack.popPose();
        }

        TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                card,
                w, h, light, tint, tint, tint, 255);
        poseStack.popPose();
    }

    private void renderLobbyRimNameplates(BlockPos tablePos,
                                          DevyatkaWorldRenderState state,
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
        for (DevyatkaWorldRenderState.SeatVisual seat : state.seats()) {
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

    private void renderParticipants(BlockPos tablePos,
                                    DevyatkaWorldRenderState state,
                                    UUID viewerUuid,
                                    float viewerAngle,
                                    boolean isActiveOpen,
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
        humanOccupiedScratch.clear();
        List<TableChairSlots.Slot> allSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        for (DevyatkaWorldRenderState.SeatVisual sv : state.seats()) {
            if (!BotIdentityRegistry.isBotUuid(sv.playerUuid()) && !sv.leftTable()
                    && sv.chairSlotIndex() >= 0 && sv.chairSlotIndex() < allSlots.size()) {
                humanOccupiedScratch.add(sv.chairSlotIndex());
            }
        }

        for (DevyatkaWorldRenderState.SeatVisual seat : state.seats()) {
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

            SeatBadgeStyle style = resolveSeatBadgeStyle(seat);
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, name, style.rimStatus(), style.rimStatusColor(),
                    isLocal, style.activeTurn(), slot, viewerAngle, packedLight);
            float chairYawRad = TableParticipantRenderer.resolveChairYawRad(level, tablePos, slot);

            if (isBot) {
                TableParticipantRenderer.ParticipantAnchor anchor = TableParticipantRenderer.renderBotSeat(
                        level, tablePos, slot, seat.playerUuid(), seat.cardCount(), chairYawRad, nowNs,
                        poseStack, bufferSource, packedLight, packedOverlay);
                nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                        anchor.x(), anchor.headY(), anchor.z()));
            } else {
                TableParticipantRenderer.ParticipantAnchor anchor = TableParticipantRenderer.renderHumanSeat(
                        level, tablePos, slot, seat.playerUuid(), viewerUuid, seat.cardCount(),
                        seat.leftTable(), isLocal, hideOwnFan, isActiveOpen, chairYawRad, partialTick, nowNs,
                        poseStack, bufferSource, packedLight);
                if (!(isLocal && !TableCameraManager.isTopDownActive())) {
                    nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                            anchor.x(), anchor.headY(), anchor.z()));
                }
            }
        }

        boolean showOverheadTags = !isActiveOpen || OverdeckClientConfig.isShowOverheadNametags();
        if (showOverheadTags && !nametagScratch.isEmpty()) {
            List<TableParticipantRenderer.BillboardNametag> batch = new ArrayList<>(nametagScratch.size());
            for (QueuedNametag tag : nametagScratch) {
                batch.add(new TableParticipantRenderer.BillboardNametag(
                        tag.topLine(), tag.topColor(),
                        tag.bottomLine(), tag.bottomColor(),
                        tag.x(), tag.y(), tag.z()));
            }
            TableParticipantRenderer.renderBillboardNametagsBatch(poseStack, bufferSource, batch);
        }
        nametagScratch.clear();
    }

    private static SeatBadgeStyle resolveSeatBadgeStyle(DevyatkaWorldRenderState.SeatVisual seat) {
        if (seat.finishPlace() > 0) {
            String label = I18n.get("gui.overdeck.tag.devyatka.finished", seat.finishPlace());
            int col = seat.finishPlace() == 1 ? 0xFF55EE88 : 0xFF99DDBB;
            return new SeatBadgeStyle(col, label, col, label, col & 0xFFFFFF, false);
        }
        if (seat.activeTurn()) {
            String label = I18n.get("gui.overdeck.tag.devyatka.turn");
            return new SeatBadgeStyle(0xFFFFD866, label, 0xFFFFD866, label, 0xFFD866, true);
        }
        if (seat.passedLastTurn()) {
            String label = I18n.get("gui.overdeck.tag.devyatka.passed");
            return new SeatBadgeStyle(0xFFCCCCCC, label, 0xFFFF8866, label, 0xFF8866, false);
        }
        String label = I18n.get("gui.overdeck.tag.devyatka.waiting");
        return new SeatBadgeStyle(0xFFDDDDDD, label, 0xFFAAAAAA, label, 0xB8B8B8, false);
    }
}
