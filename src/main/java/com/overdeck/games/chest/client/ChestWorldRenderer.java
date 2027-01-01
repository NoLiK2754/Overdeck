package com.overdeck.games.chest.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.client.OverdeckClientConfig;
import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.TableGameWorldRenderer;
import com.overdeck.core.client.TableScreen;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.HandSortButton3D;
import com.overdeck.core.client.render.TableClientTransform;
import com.overdeck.core.client.render.TableDealAnimator;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.games.chest.engine.ChestClientSnapshot;
import com.overdeck.games.chest.engine.ChestPhase;
import com.overdeck.games.chest.engine.ChestWorldRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Full 3D in-world tabletop renderer for Sunduchok (Chest) hosted inside {@link TableBlockEntityRenderer}.
 * Renders the center draw pile, face-up collected 4-card chests in front of each player seat,
 * pulsing target-selection highlights, smooth 3D card flight animations, participants/fans/nametags,
 * and the local player's 3D hand with rank-group selection highlighting.
 */
public final class ChestWorldRenderer implements TableGameWorldRenderer<ChestWorldRenderState> {

    private record QueuedNametag(String topLine, int topColor, String bottomLine, int bottomColor,
                                 float x, float y, float z) {
    }

    private record SeatBadgeStyle(int topColor, String bottomLine, int bottomColor,
                                  String rimStatus, int rimStatusColor, boolean activeTurn) {
    }

    private final List<QueuedNametag> nametagScratch = new ArrayList<>(6);
    private final Set<Integer> humanOccupiedScratch = new HashSet<>(6);

    @Override
    public void render(BlockPos tablePos, ChestWorldRenderState state, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (state == null) {
            return;
        }
        float clientAngle = TableClientTransform.getClientAngleDegrees(tablePos);
        float viewerAngle = TableClientTransform.getViewerAngleDegrees(tablePos);

        if (state.phase() == ChestPhase.LOBBY) {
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

        boolean isActiveOpen = ChestTable3DInteraction.isActiveTable(tablePos);
        if (isActiveOpen && !TableCameraManager.isFreeLookActive()
                && !(Minecraft.getInstance().screen instanceof TableScreen)) {
            ChestTable3DInteraction.clearViewState();
            isActiveOpen = false;
        }
        if (isActiveOpen) {
            ChestTable3DInteraction.advanceAnimations();
        }
        ChestClientSnapshot snap = isActiveOpen ? ChestTable3DInteraction.getLatestSnapshot() : null;
        UUID viewerUuid = snap != null ? snap.viewerUuid() : null;
        boolean hideOwnFan = isActiveOpen && snap != null && !snap.spectator()
                && snap.phase().isInMatch() && snap.phase() != ChestPhase.ROUND_END;
        long nowNs = System.nanoTime();

        // 1. World-space participants, face-up collected chests, target pads, and card flights
        renderParticipantsAndChests(tablePos, state, snap, viewerUuid, viewerAngle, isActiveOpen, hideOwnFan,
                partialTick, nowNs, poseStack, bufferSource, packedLight, packedOverlay);

        if (isActiveOpen) {
            renderCardFlights(nowNs, poseStack, bufferSource, packedLight);
        }

        // 2. Client-rotated tabletop surface: center draw pile + local 3D hand
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));

        renderCenterDrawPile(tablePos, state, isActiveOpen, nowNs, poseStack, bufferSource, packedLight);

        List<TableDealAnimator.DealSeatTarget> dealTargets = new ArrayList<>(state.seats().size());
        for (ChestWorldRenderState.SeatVisual sv : state.seats()) {
            dealTargets.add(new TableDealAnimator.DealSeatTarget(
                    sv.angleRad(), sv.cardCount(),
                    viewerUuid != null && viewerUuid.equals(sv.playerUuid())));
        }
        TableDealAnimator.observeAndRender(
                tablePos, state.isMatchActive(), state.phase() == ChestPhase.DEALING,
                ChestTable3DInteraction.DECK_X, ChestTable3DInteraction.DECK_Z,
                false, dealTargets, clientAngle, isActiveOpen,
                ChestTable3DInteraction.getCurrentHandBaseX(),
                ChestTable3DInteraction.getCurrentHandBaseY(),
                ChestTable3DInteraction.getCurrentHandBaseZ(),
                nowNs, poseStack, bufferSource, packedLight);

        if (hideOwnFan && ChestTable3DInteraction.getCurrentHandHideOffsetY() > -0.52F) {
            renderLocalPlayerHand(tablePos, snap, nowNs, poseStack, bufferSource, packedLight);
        }

        poseStack.popPose();
    }

    private void renderCenterDrawPile(BlockPos tablePos,
                                      ChestWorldRenderState state,
                                      boolean isActiveOpen,
                                      long nowNs,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        float shuffleP = TableVisualSyncState.getDeckShuffleProgress(tablePos, nowNs);
        if (shuffleP >= 0.0F) {
            TableVisualSyncState.renderDeckShuffleAnimation(poseStack, bufferSource, packedLight,
                    ChestTable3DInteraction.DECK_X, 0.0F, ChestTable3DInteraction.DECK_Z, shuffleP);
            return;
        }

        int drawCount = state.drawPileCount();
        if (drawCount <= 0) {
            // Subtle empty deck outline on felt
            poseStack.pushPose();
            poseStack.translate(ChestTable3DInteraction.DECK_X, 0.002F, ChestTable3DInteraction.DECK_Z);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    ChestTable3DInteraction.DECK_W * 0.94F, ChestTable3DInteraction.DECK_H * 0.94F,
                    packedLight, 20, 48, 30, 56);
            poseStack.popPose();
            return;
        }

        int layers = Math.max(1, Math.min(10, (drawCount + 3) / 4));
        if (isActiveOpen && ChestTable3DInteraction.isHoveredDrawPile()) {
            poseStack.pushPose();
            poseStack.translate(ChestTable3DInteraction.DECK_X, 0.002F, ChestTable3DInteraction.DECK_Z);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    ChestTable3DInteraction.DECK_W + 0.045F, ChestTable3DInteraction.DECK_H + 0.045F,
                    LightTexture.FULL_BRIGHT, 255, 224, 130, 145);
            poseStack.popPose();
        }
        TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight,
                ChestTable3DInteraction.DECK_X, 0.0F, ChestTable3DInteraction.DECK_Z, layers, 0.0F);
    }

    private void renderParticipantsAndChests(BlockPos tablePos,
                                             ChestWorldRenderState state,
                                             @Nullable ChestClientSnapshot snap,
                                             @Nullable UUID viewerUuid,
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
        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 210_000_000.0);

        nametagScratch.clear();
        humanOccupiedScratch.clear();
        List<TableChairSlots.Slot> allSlots = TableChairSlots.getSlotsForTable(level, tablePos);
        for (ChestWorldRenderState.SeatVisual sv : state.seats()) {
            if (!BotIdentityRegistry.isBotUuid(sv.playerUuid()) && !sv.leftTable()
                    && sv.chairSlotIndex() >= 0 && sv.chairSlotIndex() < allSlots.size()) {
                humanOccupiedScratch.add(sv.chairSlotIndex());
            }
        }

        boolean localChoosingTarget = isActiveOpen && snap != null && !snap.spectator()
                && !ChestTable3DInteraction.isSortModeActive()
                && snap.phase() == ChestPhase.CHOOSE_QUERY
                && Objects.equals(snap.viewerUuid(), snap.activePlayerUuid());
        int hoveredTargetIdx = localChoosingTarget ? ChestTable3DInteraction.getHoveredTargetSeatIndex() : -1;
        int hovered2DTargetIdx = localChoosingTarget ? ChestTable3DInteraction.getHovered2DTargetSeatIndex() : -1;
        int selectedTargetIdx = localChoosingTarget ? ChestTable3DInteraction.getSelectedTargetSeatIndex() : -1;

        for (int seatListIdx = 0; seatListIdx < state.seats().size(); seatListIdx++) {
            ChestWorldRenderState.SeatVisual seat = state.seats().get(seatListIdx);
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

            ChestTable3DInteraction.SeatAnchor anchor = ChestTable3DInteraction.computeSeatAnchor(slot);
            if (isActiveOpen) {
                ChestTable3DInteraction.recordSeatAnchor(seat.playerUuid(), anchor);
            }

            // Render collected chests: face-up ONLY for local player's own chests (or at round end);
            // ALWAYS face-down (card back) for other players during the match.
            List<Rank> visibleRanks = resolveVisibleChestRanks(snap, seat.playerUuid(), isLocal, state.phase());
            renderSeatChests(seat, state, visibleRanks, anchor, pulse, poseStack, bufferSource, packedLight);

            // Render glowing target highlight pad when hovered (2D or 3D) / selected during CHOOSE_QUERY or answering
            boolean isHoveredTarget = (seatListIdx == hoveredTargetIdx) || (seatListIdx == hovered2DTargetIdx);
            boolean isSelectedTarget = (seatListIdx == selectedTargetIdx);
            boolean isAnsweringTarget = seat.queryTarget();
            if ((isHoveredTarget || isSelectedTarget || isAnsweringTarget) && !isLocal) {
                Vec3 pad = anchor.pointAtRadius(ChestTable3DInteraction.TARGET_PAD_RADIUS, 0.003F);
                poseStack.pushPose();
                poseStack.translate(pad.x, pad.y, pad.z);
                poseStack.mulPose(Axis.YP.rotationDegrees(anchor.yawDeg()));
                int r = isAnsweringTarget ? 92 : (isSelectedTarget ? 255 : 120);
                int g = isAnsweringTarget ? 226 : (isSelectedTarget ? 216 : 242);
                int b = isAnsweringTarget ? 255 : (isSelectedTarget ? 96 : 156);
                int a = Math.round((isSelectedTarget || isAnsweringTarget ? 120 : 85) + 65 * pulse);
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        0.58F, 0.22F, LightTexture.FULL_BRIGHT, r, g, b, a);
                poseStack.popPose();
            }

            SeatBadgeStyle style = resolveSeatBadgeStyle(seat);
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, name, style.rimStatus(), style.rimStatusColor(),
                    isLocal, style.activeTurn(), slot, viewerAngle, packedLight);
            float chairYawRad = TableParticipantRenderer.resolveChairYawRad(level, tablePos, slot);

            if (isBot) {
                TableParticipantRenderer.ParticipantAnchor pAnchor = TableParticipantRenderer.renderBotSeat(
                        level, tablePos, slot, seat.playerUuid(), seat.cardCount(), chairYawRad, nowNs,
                        poseStack, bufferSource, packedLight, packedOverlay);
                nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                        pAnchor.x(), pAnchor.headY(), pAnchor.z()));
            } else {
                TableParticipantRenderer.ParticipantAnchor pAnchor = TableParticipantRenderer.renderHumanSeat(
                        level, tablePos, slot, seat.playerUuid(), viewerUuid, seat.cardCount(),
                        seat.leftTable(), isLocal, hideOwnFan, isActiveOpen, chairYawRad, partialTick, nowNs,
                        poseStack, bufferSource, packedLight);
                if (!(isLocal && !TableCameraManager.isTopDownActive())) {
                    nametagScratch.add(new QueuedNametag(name, style.topColor(), style.bottomLine(), style.bottomColor(),
                            pAnchor.x(), pAnchor.headY(), pAnchor.z()));
                }
            }
        }

        boolean showOverheadTags = !isActiveOpen || OverdeckClientConfig.isShowOverheadNametags();
        if (showOverheadTags && !nametagScratch.isEmpty()) {
            if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
                bs.endBatch();
            }
            for (QueuedNametag tag : nametagScratch) {
                TableParticipantRenderer.renderTwoLineBillboardNametag(
                        poseStack, bufferSource,
                        tag.topLine(), tag.topColor(),
                        tag.bottomLine(), tag.bottomColor(),
                        tag.x(), tag.y(), tag.z());
            }
        }
        nametagScratch.clear();
    }

    private static List<Rank> resolveVisibleChestRanks(@Nullable ChestClientSnapshot snap,
                                                       UUID seatUuid,
                                                       boolean isLocal,
                                                       ChestPhase phase) {
        if (snap == null) return List.of();
        if (!isLocal && phase != ChestPhase.ROUND_END) {
            return List.of();
        }
        for (ChestClientSnapshot.PlayerView pv : snap.players()) {
            if (Objects.equals(pv.uuid(), seatUuid)) {
                return pv.collectedChests();
            }
        }
        return List.of();
    }

    private static void renderSeatChests(ChestWorldRenderState.SeatVisual seat,
                                         ChestWorldRenderState state,
                                         List<Rank> visibleRanks,
                                         ChestTable3DInteraction.SeatAnchor anchor,
                                         float pulse,
                                         PoseStack poseStack,
                                         MultiBufferSource bufferSource,
                                         int packedLight) {
        int count = seat.chestCount();
        if (count <= 0) {
            return;
        }
        boolean chestJustCollected = state.query() != null && state.query().chestCollected();
        UUID latestCollector = state.query() != null ? state.query().lastChestCollectorUuid() : null;
        boolean highlightNewest = state.phase() == ChestPhase.RESOLVE_RESULT
                && chestJustCollected
                && Objects.equals(seat.playerUuid(), latestCollector);

        for (int i = 0; i < count; i++) {
            Vec3 pos = anchor.chestSlotPos(i, count);
            boolean isNewest = highlightNewest && (i == count - 1);

            // Golden aura beneath a freshly completed chest
            if (isNewest) {
                poseStack.pushPose();
                poseStack.translate(pos.x, pos.y - 0.0015F, pos.z);
                poseStack.mulPose(Axis.YP.rotationDegrees(anchor.yawDeg()));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        ChestTable3DInteraction.CHEST_CARD_W * 1.24F,
                        ChestTable3DInteraction.CHEST_CARD_H * 1.20F,
                        LightTexture.FULL_BRIGHT, 255, 215, 90, Math.round(135 + 85 * pulse));
                poseStack.popPose();
            }

            // 3 stacked card-back base layers to convey a thick 4-card chest stack
            for (int layer = 0; layer < 3; layer++) {
                float ly = (float) pos.y + layer * 0.0032F;
                float ox = (layer - 1) * 0.0025F;
                TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource,
                        CardRenderer.getCardBackTexture(),
                        (float) pos.x + ox, ly, (float) pos.z,
                        ChestTable3DInteraction.CHEST_CARD_W,
                        ChestTable3DInteraction.CHEST_CARD_H,
                        anchor.yawDeg(), packedLight);
            }

            // Top card: face-up ONLY if rank is revealed for this viewer (local player's own chests or ROUND_END);
            // otherwise strictly face-down (card back) so opponents cannot see the rank.
            Rank knownRank = i < visibleRanks.size() ? visibleRanks.get(i) : null;
            if (knownRank != null) {
                Card faceCard = new Card(Suit.SPADES, knownRank);
                TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                        CardRenderer.getCardTexture(faceCard),
                        CardRenderer.getCardEmissiveTexture(faceCard),
                        (float) pos.x, (float) pos.y + 0.0108F, (float) pos.z,
                        ChestTable3DInteraction.CHEST_CARD_W,
                        ChestTable3DInteraction.CHEST_CARD_H,
                        anchor.yawDeg(),
                        isNewest ? LightTexture.FULL_BRIGHT : packedLight);
            } else {
                TableBlockEntityRenderer.renderFlatQuad(poseStack, bufferSource,
                        CardRenderer.getCardBackTexture(),
                        (float) pos.x, (float) pos.y + 0.0108F, (float) pos.z,
                        ChestTable3DInteraction.CHEST_CARD_W,
                        ChestTable3DInteraction.CHEST_CARD_H,
                        anchor.yawDeg(),
                        isNewest ? LightTexture.FULL_BRIGHT : packedLight);
            }
        }
    }

    private static void renderCardFlights(long nowNs, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        List<ChestTable3DInteraction.FlightCard> flights = ChestTable3DInteraction.getActiveFlights(nowNs);
        if (flights.isEmpty()) return;

        for (ChestTable3DInteraction.FlightCard f : flights) {
            float t = f.progress(nowNs);
            if (t <= 0.0F || t >= 1.0F) continue;
            // Smooth ease-in-out cubic
            float ease = t < 0.5F ? (4.0F * t * t * t) : (1.0F - (float) Math.pow(-2.0F * t + 2.0F, 3) * 0.5F);
            double x = Mth.lerp(ease, f.start().x, f.end().x);
            double z = Mth.lerp(ease, f.start().z, f.end().z);
            double y = Mth.lerp(ease, f.start().y, f.end().y) + Math.sin(ease * Math.PI) * f.arcHeight();
            float yaw = Mth.rotLerp(ease, f.startYawDeg(), f.endYawDeg());

            poseStack.pushPose();
            poseStack.translate(x, y, z);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            if (f.faceCard() != null) {
                TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                        CardRenderer.getCardTexture(f.faceCard()),
                        CardRenderer.getCardEmissiveTexture(f.faceCard()),
                        0.22F, 0.31F, LightTexture.FULL_BRIGHT, 255, 255, 255, 255);
            } else {
                TableBlockEntityRenderer.renderQuad3D(poseStack, bufferSource,
                        CardRenderer.getCardBackTexture(),
                        0.22F, 0.31F, packedLight, 255, 255, 255, 255);
            }
            poseStack.popPose();
        }
    }

    private void renderLocalPlayerHand(BlockPos tablePos,
                                       ChestClientSnapshot snap,
                                       long nowNs,
                                       PoseStack poseStack,
                                       MultiBufferSource bufferSource,
                                       int packedLight) {
        List<Card> hand = ChestTable3DInteraction.getOrderedHand(snap);
        int fullCount = hand.size();
        int count = TableDealAnimator.getLocalVisibleHandCount(tablePos, fullCount, nowNs);
        if (count == 0) {
            return;
        }
        boolean dealingPartial = count < fullCount;
        boolean sortMode = ChestTable3DInteraction.isSortModeActive();
        int draggingId = ChestTable3DInteraction.getDraggingHandCardId();
        int hoveredId = ChestTable3DInteraction.getHoveredHandCardId();
        Rank selectedRank = ChestTable3DInteraction.getSelectedRank();
        Rank hoveredRank = ChestTable3DInteraction.getHoveredRank();
        boolean isMyChooseTurn = !sortMode
                && snap.phase() == ChestPhase.CHOOSE_QUERY
                && Objects.equals(snap.viewerUuid(), snap.activePlayerUuid());
        Rank askedRankActive = (!sortMode
                && (snap.phase() == ChestPhase.GUESS_COUNT || snap.phase() == ChestPhase.GUESS_SUITS)
                && Objects.equals(snap.viewerUuid(), snap.activePlayerUuid()))
                ? snap.query().askedRank()
                : null;

        int topIdx = -1;
        for (int i = 0; i < count; i++) {
            Card card = hand.get(i);
            if (card.getId() == draggingId || (draggingId < 0 && card.getId() == hoveredId)) {
                topIdx = i;
                continue;
            }
            renderSingleHandCard(card, i, count, selectedRank, hoveredRank, askedRankActive,
                    hoveredId, draggingId, sortMode, isMyChooseTurn, poseStack, bufferSource, packedLight);
        }
        if (topIdx >= 0) {
            renderSingleHandCard(hand.get(topIdx), topIdx, count, selectedRank, hoveredRank, askedRankActive,
                    hoveredId, draggingId, sortMode, isMyChooseTurn, poseStack, bufferSource, packedLight);
        }
        if (!dealingPartial && ChestTable3DInteraction.shouldShowSortButton(count)) {
            HandSortButton3D.render(
                    poseStack, bufferSource,
                    ChestTable3DInteraction.computeSortButtonPose(count),
                    sortMode,
                    ChestTable3DInteraction.isHoveredSortButton3D(),
                    packedLight);
        }
    }

    private static void renderSingleHandCard(Card card,
                                             int index,
                                             int count,
                                             @Nullable Rank selectedRank,
                                             @Nullable Rank hoveredRank,
                                             @Nullable Rank askedRankActive,
                                             int hoveredId,
                                             int draggingId,
                                             boolean sortMode,
                                             boolean isMyChooseTurn,
                                             PoseStack poseStack,
                                             MultiBufferSource bufferSource,
                                             int packedLight) {
        int cardId = card.getId();
        ChestTable3DInteraction.HandCardPose pose = ChestTable3DInteraction.computeHandCardPose(index, count, cardId);
        float w = ChestTable3DInteraction.HAND_CARD_W * pose.scale();
        float h = ChestTable3DInteraction.HAND_CARD_H * pose.scale();
        boolean isHovered = (cardId == hoveredId);
        boolean isDragged = (cardId == draggingId);
        boolean inSelectedRank = !sortMode && ((selectedRank != null && card.rank() == selectedRank)
                || (askedRankActive != null && card.rank() == askedRankActive));
        boolean inHoveredRank = !sortMode && isMyChooseTurn && hoveredRank != null && card.rank() == hoveredRank;

        float groupLiftY = inSelectedRank ? 0.055F : (inHoveredRank && !isHovered ? 0.024F : 0.0F);
        int light = (inSelectedRank || isHovered || isDragged || inHoveredRank) ? LightTexture.FULL_BRIGHT : packedLight;

        poseStack.pushPose();
        poseStack.translate(pose.x(), pose.y() + groupLiftY, pose.z());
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
        } else if (inSelectedRank) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.002F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + 0.030F, h + 0.030F, LightTexture.FULL_BRIGHT, 255, 220, 108, 235);
            poseStack.popPose();
        } else if (inHoveredRank) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0018F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + (isHovered ? 0.026F : 0.018F), h + (isHovered ? 0.026F : 0.018F),
                    LightTexture.FULL_BRIGHT, 118, 238, 162, isHovered ? 215 : 145);
            poseStack.popPose();
        } else if (isHovered) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.0018F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    w + 0.016F, h + 0.016F, LightTexture.FULL_BRIGHT, 220, 220, 220, 110);
            poseStack.popPose();
        }

        TableBlockEntityRenderer.renderCardQuad3D(poseStack, bufferSource,
                CardRenderer.getCardTexture(card), CardRenderer.getCardEmissiveTexture(card),
                w, h, light, 255, 255, 255, 255);
        poseStack.popPose();
    }

    private void renderLobbyRimNameplates(BlockPos tablePos,
                                          ChestWorldRenderState state,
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
        for (ChestWorldRenderState.SeatVisual seat : state.seats()) {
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

    private static SeatBadgeStyle resolveSeatBadgeStyle(ChestWorldRenderState.SeatVisual seat) {
        int chests = seat.chestCount();
        String chestsText = I18n.get("gui.overdeck.chest.chests_short", chests);
        if (seat.activeTurn()) {
            String tag = I18n.get("gui.overdeck.tag.chest.turn");
            String full = chests == 0 ? tag : tag + " · " + chestsText;
            return new SeatBadgeStyle(0xFFFFD866, full, 0xFFFFD866, full, 0xFFD866, true);
        }
        if (seat.queryTarget()) {
            String tag = I18n.get("gui.overdeck.tag.chest.target");
            String full = chests == 0 ? tag : tag + " · " + chestsText;
            return new SeatBadgeStyle(0xFF7CE8FF, full, 0xFF7CE8FF, full, 0x7CE8FF, false);
        }
        if (seat.cardCount() <= 0) {
            String tag = I18n.get("gui.overdeck.tag.chest.empty");
            String full = chests == 0 ? tag : chestsText;
            return new SeatBadgeStyle(0xFFBBBBBB, full, 0xFF9EDEA8, full, 0x9EDEA8, false);
        }
        String tag = chests == 0 ? I18n.get("gui.overdeck.tag.chest.waiting") : chestsText;
        int col = chests == 0 ? 0xFFAAAAAA : 0xFFE5CF8E;
        return new SeatBadgeStyle(0xFFDDDDDD, tag, col, tag, col & 0xFFFFFF, false);
    }
}
