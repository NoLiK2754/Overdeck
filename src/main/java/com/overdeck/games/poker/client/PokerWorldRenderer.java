package com.overdeck.games.poker.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.overdeck.core.card.Card;
import com.overdeck.core.client.OverdeckClientConfig;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableGameWorldRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.TableChipsRenderer;
import com.overdeck.core.client.render.TableDealAnimator;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.util.TableSeatLayout;
import com.overdeck.games.poker.engine.PokerClientSnapshot;
import com.overdeck.games.poker.engine.PokerLastAction;
import com.overdeck.games.poker.engine.PokerPhase;
import com.overdeck.games.poker.engine.PokerWorldRenderState;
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
 * Full 3D in-world tabletop renderer for Texas Hold'em Poker hosted inside {@link TableBlockEntityRenderer}.
 * Renders 5 centered community cards (Flop/Turn/River) with felt outlines, winning/helper highlights,
 * 3D Dealer puck, batched 3D personal chip stacks + street bets + central pot, revealed showdown hole cards,
 * opponent fans/nametags, and the local player's 2-card 3D hand.
 */
public final class PokerWorldRenderer implements TableGameWorldRenderer<PokerWorldRenderState> {

    private record QueuedNametag(String topLine, int topColor, String bottomLine, int bottomColor,
                                 float x, float y, float z) {
    }

    private record SeatBadgeStyle(int topColor, String bottomLine, int bottomColor,
                                  String rimStatus, int rimStatusColor, boolean activeTurn) {
    }

    private final List<QueuedNametag> nametagScratch = new ArrayList<>(6);
    private final Set<Integer> humanOccupiedScratch = new HashSet<>(6);
    private final List<TableChipsRenderer.ChipPile> chipPilesScratch = new ArrayList<>(14);
    private final TableBlockEntityRenderer.FlatCardBatch cardBatch = new TableBlockEntityRenderer.FlatCardBatch();

    @Override
    public void render(BlockPos tablePos, PokerWorldRenderState state, float clientAngle, float viewerAngle,
                       float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
                       int packedLight, int packedOverlay) {
        if (state == null) {
            return;
        }

        if (state.phase() == PokerPhase.LOBBY) {
            TableDealAnimator.clear(tablePos);
            renderLobbyRimNameplates(tablePos, state, viewerAngle, poseStack, bufferSource, packedLight);
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));
            float shuffleP = TableVisualSyncState.getDeckShuffleProgress(tablePos, System.nanoTime());
            if (shuffleP >= 0.0F) {
                TableVisualSyncState.renderDeckShuffleAnimation(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, shuffleP);
            } else {
                TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, 10, 12.0F);
            }
            poseStack.popPose();
            return;
        }

        boolean isActiveOpen = PokerTable3DInteraction.isActiveTable(tablePos);
        if (isActiveOpen && !TableCameraManager.isFreeLookActive()
                && !(Minecraft.getInstance().screen instanceof TableScreen)) {
            PokerTable3DInteraction.clearViewState();
            isActiveOpen = false;
        }
        if (isActiveOpen) {
            PokerTable3DInteraction.advanceAnimations();
        }
        PokerClientSnapshot snap = isActiveOpen ? PokerTable3DInteraction.getLatestSnapshot() : null;
        UUID viewerUuid = snap != null ? snap.viewerUuid() : null;
        boolean hideOwnFan = isActiveOpen && snap != null && !snap.spectator()
                && snap.phase().isInMatch() && !snap.viewerHoleCards().isEmpty();

        long nowNs = System.nanoTime();

        // 1. World-space participants, personal chip stacks, street bets, dealer button & revealed showdown cards
        renderWorldParticipantsAndChips(tablePos, state, viewerUuid, viewerAngle, isActiveOpen, hideOwnFan,
                partialTick, nowNs, poseStack, bufferSource, packedLight, packedOverlay);

        // 2. Client-rotated tabletop center: 5 community cards, pot chips, deal animation, local 3D hole cards
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));

        renderCommunityBoard(tablePos, clientAngle, state, snap, nowNs, poseStack, bufferSource, packedLight);

        boolean inDealing = state.phase() == PokerPhase.DEALING;
        if (TableDealAnimator.needsTick(tablePos, inDealing)) {
            Level level = Minecraft.getInstance().level;
            List<TableChairSlots.Slot> allSlots = level != null ? TableChairSlots.getSlotsForTable(level, tablePos) : List.of();
            List<TableDealAnimator.DealSeatTarget> dealTargets = new ArrayList<>(state.seats().size());
            for (PokerWorldRenderState.SeatRenderEntry se : state.seats()) {
                int sIdx = se.chairSlotIndex();
                float ang = (sIdx >= 0 && sIdx < allSlots.size()) ? allSlots.get(sIdx).angleRad() : 0.0F;
                dealTargets.add(new TableDealAnimator.DealSeatTarget(
                        ang, se.holeCardCount(),
                        viewerUuid != null && viewerUuid.equals(se.uuid())));
            }
            TableDealAnimator.observeAndRender(
                    tablePos, state.isMatchActive(), inDealing,
                    0.0F, -0.44F, true, dealTargets, clientAngle, isActiveOpen,
                    PokerTable3DInteraction.getCurrentHandBaseX(),
                    PokerTable3DInteraction.getCurrentHandBaseY(),
                    PokerTable3DInteraction.getCurrentHandBaseZ(),
                    nowNs, poseStack, bufferSource, packedLight);
        }

        if (hideOwnFan && PokerTable3DInteraction.getCurrentHandHideOffsetY() > -0.52F) {
            renderLocalHoleCards(tablePos, snap, state, nowNs, poseStack, bufferSource, packedLight);
        }

        poseStack.popPose();
    }

    private void renderCommunityBoard(BlockPos tablePos,
                                      float clientAngle,
                                      PokerWorldRenderState state,
                                      PokerClientSnapshot snap,
                                      long nowNs,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 210_000_000.0);
        List<Card> community = state.communityCards();
        List<Integer> showdownHighlights = state.winningHighlightCardIds();
        List<Integer> helperHighlights = (snap != null && snap.handHelperEnabled() && showdownHighlights.isEmpty())
                ? snap.viewerBestFiveCardIds() : List.of();
        int hoveredCommId = PokerTable3DInteraction.getHoveredCommunityCardId();

        // Compact deck stub slightly above the board
        TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight, -0.78F, 0.0F, -0.42F, 6, 8.0F);

        // Central pot chip cluster above the community cards
        if (state.potTotal() > 0) {
            chipPilesScratch.clear();
            chipPilesScratch.add(new TableChipsRenderer.ChipPile(0.0F, 0.0015F, -0.42F, 0.0F, state.potTotal(), false, 77));
            TableChipsRenderer.renderCustomChipPiles(poseStack, bufferSource, packedLight, chipPilesScratch);
            chipPilesScratch.clear();
        }

        cardBatch.clear();
        for (int i = 0; i < 5; i++) {
            PokerTable3DInteraction.CommunitySlotPose pose =
                    PokerTable3DInteraction.computeCommunitySlotPose(i, tablePos, clientAngle);

            if (i >= community.size()) {
                // Subtle felt outline for undealt community slot
                poseStack.pushPose();
                poseStack.translate(pose.x(), 0.0020F, pose.z());
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        pose.w() * 0.94F, pose.h() * 0.94F, packedLight, 18, 56, 34, 62);
                poseStack.popPose();
            } else {
                Card card = community.get(i);
                int id = card.getId();
                boolean isShowdownWin = showdownHighlights.contains(id);
                boolean isHelperBest = !isShowdownWin && helperHighlights.contains(id);
                boolean isHovered = id == hoveredCommId;

                if (isShowdownWin) {
                    poseStack.pushPose();
                    poseStack.translate(pose.x(), pose.y() - 0.0014F, pose.z());
                    TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                            pose.w() * 1.12F, pose.h() * 1.10F, LightTexture.FULL_BRIGHT,
                            255, 214, 88, Math.round(165 + 70 * pulse));
                    poseStack.popPose();
                } else if (isHelperBest) {
                    poseStack.pushPose();
                    poseStack.translate(pose.x(), pose.y() - 0.0014F, pose.z());
                    TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                            pose.w() * 1.08F, pose.h() * 1.07F, LightTexture.FULL_BRIGHT,
                            96, 224, 188, 125);
                    poseStack.popPose();
                } else if (isHovered) {
                    poseStack.pushPose();
                    poseStack.translate(pose.x(), pose.y() - 0.0014F, pose.z());
                    TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                            pose.w() * 1.06F, pose.h() * 1.06F, LightTexture.FULL_BRIGHT,
                            225, 225, 225, 100);
                    poseStack.popPose();
                }

                cardBatch.add(card, pose.x(), pose.y(), pose.z(), pose.w(), pose.h(), 0.0F,
                        (isShowdownWin || isHovered) ? LightTexture.FULL_BRIGHT : packedLight);
            }
        }
        cardBatch.flush(poseStack, bufferSource);
    }

    private void renderLocalHoleCards(BlockPos tablePos,
                                      PokerClientSnapshot snap,
                                      PokerWorldRenderState state,
                                      long nowNs,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        List<Card> hole = PokerTable3DInteraction.getOrderedHoleCards(snap);
        int fullCount = hole.size();
        int count = TableDealAnimator.getLocalVisibleHandCount(tablePos, fullCount, nowNs);
        if (count == 0) {
            return;
        }
        int hoveredId = PokerTable3DInteraction.getHoveredHandCardId();
        List<Integer> showdownWins = state.winningHighlightCardIds();
        List<Integer> helperBest = (snap.handHelperEnabled() && showdownWins.isEmpty())
                ? snap.viewerBestFiveCardIds() : List.of();
        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 210_000_000.0);

        for (int i = 0; i < count; i++) {
            Card card = hole.get(i);
            int cardId = card.getId();
            PokerTable3DInteraction.HandCardPose pose = PokerTable3DInteraction.computeHandCardPose(i, count, cardId);
            float w = PokerTable3DInteraction.HAND_CARD_W * pose.scale();
            float h = PokerTable3DInteraction.HAND_CARD_H * pose.scale();
            boolean isHovered = (cardId == hoveredId);
            boolean isWin = showdownWins.contains(cardId);
            boolean isHelper = !isWin && helperBest.contains(cardId);

            poseStack.pushPose();
            poseStack.translate(pose.x(), pose.y(), pose.z());
            poseStack.mulPose(Axis.YP.rotationDegrees(pose.yawDeg()));
            poseStack.mulPose(Axis.XP.rotationDegrees(pose.tiltXDeg()));

            if (isWin) {
                poseStack.pushPose();
                poseStack.translate(0.0F, -0.0020F, 0.0F);
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        w + 0.028F, h + 0.028F, LightTexture.FULL_BRIGHT,
                        255, 214, 88, Math.round(170 + 65 * pulse));
                poseStack.popPose();
            } else if (isHelper) {
                poseStack.pushPose();
                poseStack.translate(0.0F, -0.0018F, 0.0F);
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        w + 0.020F, h + 0.020F, LightTexture.FULL_BRIGHT,
                        96, 224, 188, 130);
                poseStack.popPose();
            } else if (isHovered) {
                poseStack.pushPose();
                poseStack.translate(0.0F, -0.0018F, 0.0F);
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        w + 0.018F, h + 0.018F, LightTexture.FULL_BRIGHT,
                        230, 230, 230, 110);
                poseStack.popPose();
            }

            TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                    card, w, h,
                    (isWin || isHovered) ? LightTexture.FULL_BRIGHT : packedLight,
                    255, 255, 255, 255);
            poseStack.popPose();
        }
    }

    private void renderLobbyRimNameplates(BlockPos tablePos,
                                          PokerWorldRenderState state,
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
        for (PokerWorldRenderState.SeatRenderEntry seat : state.seats()) {
            if (seat.name() == null || seat.name().isBlank()) continue;
            int slotIdx = seat.chairSlotIndex();
            if (slotIdx < 0 || slotIdx >= tableSlots.size()) continue;
            TableChairSlots.Slot slot = tableSlots.get(slotIdx);
            boolean isLocal = localPlayer != null && localPlayer.getUUID().equals(seat.uuid());
            String seatLabel = "#" + (slot.index() + 1);
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, seat.name(), seatLabel, 0xFFD4C294,
                    isLocal, false, slot, viewerAngle, packedLight);
        }
    }

    private void renderWorldParticipantsAndChips(BlockPos tablePos,
                                                 PokerWorldRenderState state,
                                                 UUID viewerUuid,
                                                 float viewerAngle,
                                                 boolean isActiveOpen,
                                                 boolean hideOwnFan,
                                                 float partialTick,
                                                 long nowNs,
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
        nametagScratch.clear();
        humanOccupiedScratch.clear();
        chipPilesScratch.clear();
        cardBatch.clear();

        List<TableChairSlots.Slot> allSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        for (PokerWorldRenderState.SeatRenderEntry se : state.seats()) {
            if (!se.bot() && se.chairSlotIndex() >= 0 && se.chairSlotIndex() < allSlots.size()) {
                humanOccupiedScratch.add(se.chairSlotIndex());
            }
        }

        for (PokerWorldRenderState.SeatRenderEntry seat : state.seats()) {
            int slotIdx = seat.chairSlotIndex();
            if (slotIdx < 0 || slotIdx >= allSlots.size()) {
                continue;
            }
            TableChairSlots.Slot slot = allSlots.get(slotIdx);
            if (seat.bot() && humanOccupiedScratch.contains(slot.index())) {
                continue;
            }
            boolean isLocal = localPlayer != null && localPlayer.getUUID().equals(seat.uuid());
            boolean isActiveTurn = (slotIdx == state.activeChairSlot());
            boolean isDealer = (slotIdx == state.dealerChairSlot());
            String name = seat.name() != null ? seat.name() : "";

            SeatBadgeStyle style = resolveSeatBadgeStyle(seat, isActiveTurn, isDealer);
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, name, style.rimStatus(), style.rimStatusColor(),
                    isLocal, style.activeTurn(), slot, viewerAngle, packedLight);

            float chairYawRad = TableParticipantRenderer.resolveChairYawRad(level, tablePos, slot);
            int fanCardCount = (!seat.revealedHoleCards().isEmpty()) ? 0 : seat.holeCardCount();

            if (seat.bot()) {
                TableParticipantRenderer.ParticipantAnchor anchor = TableParticipantRenderer.renderBotSeat(
                        level, tablePos, slot, seat.uuid(), fanCardCount, chairYawRad, nowNs,
                        poseStack, bufferSource, packedLight, packedOverlay);
                nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                        anchor.x(), anchor.headY(), anchor.z()));
            } else {
                TableParticipantRenderer.ParticipantAnchor anchor = TableParticipantRenderer.renderHumanSeat(
                        level, tablePos, slot, seat.uuid(), viewerUuid, fanCardCount,
                        seat.busted(), isLocal, hideOwnFan, isActiveOpen, chairYawRad, partialTick, nowNs,
                        poseStack, bufferSource, packedLight);
                if (!isLocal) {
                    nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                            anchor.x(), anchor.headY(), anchor.z()));
                }
            }

            // Personal poker chip rail & pushed-forward street bet pile
            TableSeatLayout.SeatVisualAnchors anchors = TableSeatLayout.computeSeatAnchors(slot.dx(), slot.dz());
            if (seat.chips() > 0) {
                chipPilesScratch.add(new TableChipsRenderer.ChipPile(
                        anchors.chipsX(), 0.0012F, anchors.chipsZ(), anchors.chipsYawRad(),
                        seat.chips(), true, slotIdx));
            }
            if (seat.streetBet() > 0) {
                // Push street bet slightly inward toward table center from the player's chip rail
                float betX = anchors.chipsX() * 0.68F;
                float betZ = anchors.chipsZ() * 0.68F;
                chipPilesScratch.add(new TableChipsRenderer.ChipPile(
                        betX, 0.0015F, betZ, anchors.chipsYawRad(),
                        seat.streetBet(), false, slotIdx * 31 + 11));
            }

            // 3D Dealer Button (white/gold puck) beside dealer's chip rail
            if (isDealer) {
                renderDealerPuck(poseStack, bufferSource, anchors, packedLight);
            }

            // Revealed showdown / all-in runout opponent hole cards flat on the felt in front of the seat
            if (!seat.revealedHoleCards().isEmpty() && !(isLocal && hideOwnFan)) {
                renderRevealedSeatCards(seat, anchors, state.winningHighlightCardIds(),
                        poseStack, bufferSource, packedLight);
            }
        }

        // Flush all batched revealed showdown cards and all 3D poker chip stacks
        cardBatch.flush(poseStack, bufferSource);
        if (!chipPilesScratch.isEmpty()) {
            TableChipsRenderer.renderCustomChipPiles(poseStack, bufferSource, packedLight, chipPilesScratch);
            chipPilesScratch.clear();
        }

        boolean showOverheadTags = !isActiveOpen || OverdeckClientConfig.isShowOverheadNametags();
        if (showOverheadTags && !nametagScratch.isEmpty()) {
            List<TableParticipantRenderer.BillboardNametag> batch = new ArrayList<>(nametagScratch.size());
            for (QueuedNametag tag : nametagScratch) {
                batch.add(new TableParticipantRenderer.BillboardNametag(
                        tag.topLine(), tag.topColor(), tag.bottomLine(), tag.bottomColor(),
                        tag.x(), tag.y(), tag.z()));
            }
            TableParticipantRenderer.renderBillboardNametagsBatch(poseStack, bufferSource, batch);
        }
        nametagScratch.clear();
    }

    private void renderDealerPuck(PoseStack poseStack,
                                  MultiBufferSource bufferSource,
                                  TableSeatLayout.SeatVisualAnchors anchors,
                                  int packedLight) {
        // Place neatly beside the dealer's chip rail toward the table center
        float px = anchors.chipsX() * 0.80F + (float) Math.cos(anchors.chipsYawRad()) * 0.19F;
        float pz = anchors.chipsZ() * 0.80F - (float) Math.sin(anchors.chipsYawRad()) * 0.19F;
        poseStack.pushPose();
        poseStack.translate(px, 0.0045F, pz);
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                0.095F, 0.095F, LightTexture.FULL_BRIGHT, 232, 190, 74, 240);
        poseStack.translate(0.0F, 0.0015F, 0.0F);
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                0.074F, 0.074F, LightTexture.FULL_BRIGHT, 250, 248, 240, 255);
        poseStack.popPose();
    }

    private void renderRevealedSeatCards(PokerWorldRenderState.SeatRenderEntry seat,
                                         TableSeatLayout.SeatVisualAnchors anchors,
                                         List<Integer> winningIds,
                                         PoseStack poseStack,
                                         MultiBufferSource bufferSource,
                                         int packedLight) {
        List<Card> cards = seat.revealedHoleCards();
        float baseX = anchors.chipsX() * 0.74F;
        float baseZ = anchors.chipsZ() * 0.74F;
        float yawDeg = (float) Math.toDegrees(anchors.chipsYawRad());
        float cos = (float) Math.cos(anchors.chipsYawRad());
        float sin = (float) Math.sin(anchors.chipsYawRad());
        float w = 0.21F;
        float h = 0.29F;

        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            float lateral = (i - (cards.size() - 1) * 0.5F) * 0.23F;
            float cx = baseX + cos * lateral;
            float cz = baseZ - sin * lateral;
            boolean isWin = winningIds.contains(c.getId());
            if (isWin) {
                poseStack.pushPose();
                poseStack.translate(cx, 0.0038F, cz);
                poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        w * 1.12F, h * 1.10F, LightTexture.FULL_BRIGHT, 255, 214, 88, 200);
                poseStack.popPose();
            }
            cardBatch.add(c, cx, 0.0052F + i * 0.0005F, cz, w, h, yawDeg,
                    isWin ? LightTexture.FULL_BRIGHT : packedLight);
        }
    }

    private static SeatBadgeStyle resolveSeatBadgeStyle(PokerWorldRenderState.SeatRenderEntry seat,
                                                        boolean activeTurn,
                                                        boolean dealer) {
        String dealerPrefix = dealer ? "[D] " : "";
        String stackText = dealerPrefix + seat.chips();
        if (seat.busted()) {
            String label = I18n.get("gui.overdeck.poker.badge.out");
            return new SeatBadgeStyle(0xFF999999, label, 0xFFCC6666, label, 0xCC6666, false);
        }
        if (seat.lastAction() == PokerLastAction.WIN && seat.lastActionAmount() > 0) {
            String label = "+" + seat.lastActionAmount();
            return new SeatBadgeStyle(0xFF55EE88, label, 0xFF55EE88, stackText + " (" + label + ")", 0x55EE88, false);
        }
        if (seat.folded()) {
            String label = I18n.get(PokerLastAction.FOLD.translationKey());
            return new SeatBadgeStyle(0xFF9A9A9A, label, 0xFF9A9A9A, stackText + " · " + label, 0x9A9A9A, false);
        }
        if (seat.allIn()) {
            String label = I18n.get(PokerLastAction.ALL_IN.translationKey());
            return new SeatBadgeStyle(0xFFFF6666, label, 0xFFFF6666, stackText + " · " + label, 0xFF6666, activeTurn);
        }
        if (activeTurn) {
            String label = I18n.get("gui.overdeck.poker.badge.turn");
            return new SeatBadgeStyle(0xFFFFD866, stackText, 0xFFFFD866, stackText + " · " + label, 0xFFD866, true);
        }
        if (seat.lastAction() != PokerLastAction.NONE) {
            String act = I18n.get(seat.lastAction().translationKey());
            String full = seat.lastActionAmount() > 0 ? (act + " " + seat.lastActionAmount()) : act;
            return new SeatBadgeStyle(0xFFDDDDDD, stackText, 0xFFB8E6C8, stackText + " · " + full, 0xB8E6C8, false);
        }
        return new SeatBadgeStyle(0xFFDDDDDD, stackText, 0xFFD4C294, stackText, 0xD4C294, false);
    }
}
