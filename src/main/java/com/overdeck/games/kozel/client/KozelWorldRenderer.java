package com.overdeck.games.kozel.client;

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
import com.overdeck.core.client.render.TableDealAnimator;
import com.overdeck.core.client.render.TableParticipantRenderer;
import com.overdeck.core.client.render.TablePropsRenderer;
import com.overdeck.core.client.render.TableVisualSyncState;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.team.TeamColorPalette;
import org.jetbrains.annotations.Nullable;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelPhase;
import com.overdeck.games.kozel.engine.KozelWorldRenderState;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Full 3D in-world tabletop renderer for 24-card Kozel hosted inside {@link TableBlockEntityRenderer}.
 * Renders the 4 seated players/bots with team badges, the current trick cards fanned in the center,
 * pulsing drop target when a legal card is selected, and the local player's 3D hand.
 */
public final class KozelWorldRenderer implements TableGameWorldRenderer<KozelWorldRenderState> {

    private record QueuedNametag(String topLine, int topColor, String bottomLine, int bottomColor,
                                 float x, float y, float z) {
    }

    private record SeatBadgeStyle(int topColor, String bottomLine, int bottomColor,
                                  String rimStatus, int rimStatusColor, boolean activeTurn) {
    }

    private static final long THROW_ANIM_DURATION_NS = 220_000_000L;

    private final List<QueuedNametag> nametagScratch = new ArrayList<>(4);
    private final Set<Integer> humanOccupiedScratch = new HashSet<>(6);
    private final Map<BlockPos, Map<Integer, Long>> trickThrowTimesByTable = new HashMap<>();

    void clearAll() {
        trickThrowTimesByTable.clear();
    }

    @Override
    public void render(BlockPos tablePos, KozelWorldRenderState state, float clientAngle, float viewerAngle,
                       float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
                       int packedLight, int packedOverlay) {
        if (state == null) {
            return;
        }

        if (state.phase() == KozelPhase.LOBBY) {
            TableDealAnimator.clear(tablePos);
            trickThrowTimesByTable.remove(tablePos);
            renderLobbyRimNameplates(tablePos, state, viewerAngle, poseStack, bufferSource, packedLight);
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));
            float shuffleP = TableVisualSyncState.getDeckShuffleProgress(tablePos, System.nanoTime());
            if (shuffleP >= 0.0F) {
                TableVisualSyncState.renderDeckShuffleAnimation(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, shuffleP);
            } else {
                TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight, 0.0F, 0.0F, 0.0F, 6, 10.0F);
            }
            poseStack.popPose();
            return;
        }

        boolean isActiveOpen = KozelTable3DInteraction.isActiveTable(tablePos);
        if (isActiveOpen && !TableCameraManager.isFreeLookActive()
                && !(Minecraft.getInstance().screen instanceof TableScreen)) {
            KozelTable3DInteraction.clearViewState();
            isActiveOpen = false;
        }
        if (isActiveOpen) {
            KozelTable3DInteraction.advanceAnimations();
        }
        KozelClientSnapshot snap = isActiveOpen ? KozelTable3DInteraction.getLatestSnapshot() : null;
        UUID viewerUuid = snap != null ? snap.viewerUuid() : null;
        boolean hideOwnFan = isActiveOpen && snap != null && !snap.spectator()
                && snap.phase().isInMatch() && snap.phase() != KozelPhase.MATCH_END;

        // 1. World-space participants (bots, humans, opponent fans, rim nameplates, 3D nametags)
        renderParticipants(tablePos, state, viewerUuid, viewerAngle, isActiveOpen, hideOwnFan, partialTick,
                poseStack, bufferSource, packedLight, packedOverlay);

        // 2. Client-rotated tabletop surface: center trick cards, team trick piles, drop zone, and local 3D hand
        long nowNs = System.nanoTime();
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(clientAngle));

        renderTeamTrickPiles(tablePos, clientAngle, state, isActiveOpen, poseStack, bufferSource, packedLight);
        renderCenterTrick(tablePos, state, snap, isActiveOpen, clientAngle, poseStack, bufferSource, packedLight, nowNs);

        boolean inDealing = state.phase() == KozelPhase.DEALING;
        if (TableDealAnimator.needsTick(tablePos, inDealing)) {
            List<TableDealAnimator.DealSeatTarget> dealTargets = new ArrayList<>(state.seats().size());
            for (KozelWorldRenderState.SeatVisual sv : state.seats()) {
                dealTargets.add(new TableDealAnimator.DealSeatTarget(
                        sv.angleRad(), sv.cardCount(),
                        viewerUuid != null && viewerUuid.equals(sv.playerUuid())));
            }
            TableDealAnimator.observeAndRender(
                    tablePos, state.isMatchActive(), inDealing,
                    0.0F, 0.0F, true, dealTargets, clientAngle, isActiveOpen,
                    KozelTable3DInteraction.getCurrentHandBaseX(),
                    KozelTable3DInteraction.getCurrentHandBaseY(),
                    KozelTable3DInteraction.getCurrentHandBaseZ(),
                    nowNs, poseStack, bufferSource, packedLight);
        }

        if (hideOwnFan && KozelTable3DInteraction.getCurrentHandHideOffsetY() > -0.52F) {
            renderLocalPlayerHand(tablePos, snap, nowNs, poseStack, bufferSource, packedLight);
        }

        poseStack.popPose();
    }

    private void renderTeamTrickPiles(BlockPos tablePos,
                                      float clientAngle,
                                      KozelWorldRenderState state,
                                      boolean isActiveOpen,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        int hoveredPileTeam = isActiveOpen ? KozelTable3DInteraction.getHoveredTrickPileTeam() : -1;
        if (state.team0RoundTricks() > 0) {
            renderSingleTeamTrickPile(
                    KozelTable3DInteraction.teamPileX(0, tablePos, clientAngle),
                    KozelTable3DInteraction.teamPileZ(0, tablePos, clientAngle),
                    KozelTable3DInteraction.TEAM0_PILE_ROT_DEG,
                    state.team0RoundTricks(), hoveredPileTeam == 0,
                    119, 230, 160,
                    poseStack, bufferSource, packedLight);
        }
        if (state.team1RoundTricks() > 0) {
            renderSingleTeamTrickPile(
                    KozelTable3DInteraction.teamPileX(1, tablePos, clientAngle),
                    KozelTable3DInteraction.teamPileZ(1, tablePos, clientAngle),
                    KozelTable3DInteraction.TEAM1_PILE_ROT_DEG,
                    state.team1RoundTricks(), hoveredPileTeam == 1,
                    136, 200, 255,
                    poseStack, bufferSource, packedLight);
        }
    }

    private static void renderSingleTeamTrickPile(float px, float pz, float rotDeg,
                                                  int tricksCount, boolean hovered,
                                                  int r, int g, int b,
                                                  PoseStack poseStack,
                                                  MultiBufferSource bufferSource,
                                                  int packedLight) {
        float cw = KozelTable3DInteraction.TRICK_CARD_W;
        float ch = KozelTable3DInteraction.TRICK_CARD_H;
        TablePropsRenderer.renderDiscardZoneMat(poseStack, bufferSource, packedLight,
                px, pz, cw + 0.08F, ch + 0.08F, rotDeg);

        poseStack.pushPose();
        poseStack.translate(px, 0.0022F, pz);
        poseStack.mulPose(Axis.YP.rotationDegrees(rotDeg));
        TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                hovered ? (cw + 0.10F) : (cw + 0.05F),
                hovered ? (ch + 0.10F) : (ch + 0.05F),
                LightTexture.FULL_BRIGHT, r, g, b, hovered ? 165 : 70);
        poseStack.popPose();

        int stackCards = Math.min(18, tricksCount * 3);
        TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource,
                hovered ? LightTexture.FULL_BRIGHT : packedLight,
                px, 0.003F, pz, cw, ch, stackCards, 0.005F, rotDeg, 0.0F, null);
    }

    private void renderCenterTrick(BlockPos tablePos,
                                   KozelWorldRenderState state,
                                   KozelClientSnapshot snap,
                                   boolean isActiveOpen,
                                   float clientAngleDeg,
                                   PoseStack poseStack,
                                   MultiBufferSource bufferSource,
                                   int packedLight,
                                   long nowNs) {
        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 210_000_000.0);

        // Drop zone glow when local player selected a legal card
        if (isActiveOpen && snap != null && snap.canPlayCard()
                && !KozelTable3DInteraction.isSortModeActive()
                && KozelTable3DInteraction.getSelectedCardId() >= 0
                && snap.legalCardIds().contains(KozelTable3DInteraction.getSelectedCardId())) {
            boolean hovered = KozelTable3DInteraction.isHoveredCenterDrop();
            int alpha = hovered ? Math.round(135 + 70 * pulse) : Math.round(68 + 42 * pulse);
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0025F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    hovered ? 0.96F : 0.86F, hovered ? 0.96F : 0.86F,
                    LightTexture.FULL_BRIGHT,
                    hovered ? 255 : 112, hovered ? 226 : 238, hovered ? 120 : 148, alpha);
            poseStack.popPose();
        }

        // Render up to 4 played cards in the current trick, sliding in from each thrower's exact seat side
        List<KozelWorldRenderState.TrickCardVisual> trick = state.trickCards();
        Map<Integer, Long> throwTimes = trickThrowTimesByTable.computeIfAbsent(tablePos.immutable(), k -> new HashMap<>(4));
        if (trick.isEmpty()) {
            throwTimes.clear();
            return;
        }
        int hoveredTrickIdx = isActiveOpen ? KozelTable3DInteraction.getHoveredTrickIndex() : -1;
        UUID trickWinner = state.trickWinnerUuid();
        for (int i = 0; i < trick.size(); i++) {
            KozelWorldRenderState.TrickCardVisual tc = trick.get(i);
            KozelTable3DInteraction.TrickPose pose =
                    KozelTable3DInteraction.computeTrickCardPose(tablePos, i, tc.seatAngleRad(), clientAngleDeg);

            int cardId = tc.card().getId();
            long startNs = throwTimes.computeIfAbsent(cardId, k -> nowNs);
            float t = Mth.clamp((nowNs - startNs) / (float) THROW_ANIM_DURATION_NS, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            float renderX = pose.x();
            float renderY = pose.y();
            float renderZ = pose.z();
            if (t < 1.0F) {
                float[] startXZ = KozelTable3DInteraction.computeTrickThrowStart(tablePos, tc.seatAngleRad(), clientAngleDeg);
                renderX = Mth.lerp(ease, startXZ[0], pose.x());
                renderZ = Mth.lerp(ease, startXZ[1], pose.z());
                renderY = pose.y() + (float) Math.sin(t * Math.PI) * 0.085F;
            }

            boolean isWinnerCard = state.phase() == KozelPhase.TRICK_PAUSE
                    && trickWinner != null && Objects.equals(trickWinner, tc.playerUuid());
            boolean isLead = (i == 0);
            boolean isHovered = (i == hoveredTrickIdx);

            if (isWinnerCard) {
                poseStack.pushPose();
                poseStack.translate(renderX, renderY - 0.0014F, renderZ);
                poseStack.mulPose(Axis.YP.rotationDegrees(pose.rotDeg()));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        pose.w() * 1.12F, pose.h() * 1.10F,
                        LightTexture.FULL_BRIGHT, 248, 210, 96, Math.round(150 + 70 * pulse));
                poseStack.popPose();
            } else if (isHovered) {
                poseStack.pushPose();
                poseStack.translate(renderX, renderY - 0.0014F, renderZ);
                poseStack.mulPose(Axis.YP.rotationDegrees(pose.rotDeg()));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        pose.w() * 1.10F, pose.h() * 1.08F,
                        LightTexture.FULL_BRIGHT, 255, 236, 152, 185);
                poseStack.popPose();
            } else if (isLead) {
                poseStack.pushPose();
                poseStack.translate(renderX, renderY - 0.0014F, renderZ);
                poseStack.mulPose(Axis.YP.rotationDegrees(pose.rotDeg()));
                TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                        pose.w() * 1.07F, pose.h() * 1.06F,
                        LightTexture.FULL_BRIGHT, 210, 185, 110, 130);
                poseStack.popPose();
            }

            boolean isEnchanted = isSpecialEnchantedCard(tc.card());
            TableBlockEntityRenderer.renderFlatCard(poseStack, bufferSource,
                    tc.card(),
                    renderX, renderY, renderZ,
                    pose.w(), pose.h(), pose.rotDeg(),
                    (isWinnerCard || isLead || isHovered || isEnchanted) ? LightTexture.FULL_BRIGHT : packedLight);
            if (isEnchanted) {
                poseStack.pushPose();
                poseStack.translate(renderX, renderY, renderZ);
                if (pose.rotDeg() != 0.0F) {
                    poseStack.mulPose(Axis.YP.rotationDegrees(pose.rotDeg()));
                }
                TableBlockEntityRenderer.renderEnchantmentGlint3D(poseStack, bufferSource, pose.w(), pose.h());
                poseStack.popPose();
            }
        }
    }

    private void renderLocalPlayerHand(BlockPos tablePos,
                                       KozelClientSnapshot snap,
                                       long nowNs,
                                       PoseStack poseStack,
                                       MultiBufferSource bufferSource,
                                       int packedLight) {
        List<Card> hand = KozelTable3DInteraction.getOrderedHand(snap);
        int fullCount = hand.size();
        int count = TableDealAnimator.getLocalVisibleHandCount(tablePos, fullCount, nowNs);
        if (count == 0) {
            return;
        }
        boolean dealingPartial = count < fullCount;
        boolean sortMode = KozelTable3DInteraction.isSortModeActive();
        int draggingId = KozelTable3DInteraction.getDraggingHandCardId();
        int selectedId = KozelTable3DInteraction.getSelectedCardId();
        int hoveredId = KozelTable3DInteraction.getHoveredHandCardId();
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
        if (!dealingPartial && KozelTable3DInteraction.shouldShowSortButton(count)) {
            HandSortButton3D.render(
                    poseStack, bufferSource,
                    KozelTable3DInteraction.computeSortButtonPose(count),
                    sortMode,
                    KozelTable3DInteraction.isHoveredSortButton3D(),
                    packedLight);
        }
    }

    private void renderSingleHandCard(Card card,
                                      int index,
                                      int count,
                                      KozelClientSnapshot snap,
                                      int selectedId,
                                      int hoveredId,
                                      int draggingId,
                                      boolean sortMode,
                                      boolean isMyTurn,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        int cardId = card.getId();
        KozelTable3DInteraction.HandCardPose pose = KozelTable3DInteraction.computeHandCardPose(index, count, cardId);
        float w = KozelTable3DInteraction.HAND_CARD_W * pose.scale();
        float h = KozelTable3DInteraction.HAND_CARD_H * pose.scale();
        boolean isSelected = (cardId == selectedId);
        boolean isHovered = (cardId == hoveredId);
        boolean isDragged = (cardId == draggingId);
        boolean isLegal = isMyTurn && snap.legalCardIds().contains(cardId);
        boolean isEnchanted = isSpecialEnchantedCard(card);

        float legalLiftY = (isLegal && !isSelected && !isHovered) ? 0.024F : 0.0F;
        int tint = (isMyTurn && !isLegal && !isHovered) ? 168 : 255;
        int light = (isSelected || isHovered || isDragged || isLegal || isEnchanted) ? LightTexture.FULL_BRIGHT : packedLight;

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
        if (isEnchanted) {
            TableBlockEntityRenderer.renderEnchantmentGlint3D(poseStack, bufferSource, w, h);
        }
        poseStack.popPose();
    }

    private static boolean isSpecialEnchantedCard(Card card) {
        return card != null
                && card.suit() == Suit.CLUBS
                && (card.rank() == Rank.SIX || card.rank() == Rank.QUEEN);
    }

    private void renderLobbyRimNameplates(BlockPos tablePos,
                                          KozelWorldRenderState state,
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
        for (KozelWorldRenderState.SeatVisual seat : state.seats()) {
            if (seat.playerName() == null || seat.playerName().isBlank()) {
                continue;
            }
            int slotIdx = seat.chairSlotIndex();
            TableChairSlots.Slot slot = (slotIdx >= 0 && slotIdx < tableSlots.size())
                    ? tableSlots.get(slotIdx)
                    : TableChairSlots.findClosestSlotToAngle(tableSlots, seat.angleRad());
            boolean isLocal = localPlayer != null && localPlayer.getUUID().equals(seat.playerUuid());
            TableTeamSnapshot teamSnap = resolveClientTeamSnapshot(tablePos);
            int teamIdx = (teamSnap != null && teamSnap.isEnabled()) ? teamSnap.teamOf(seat.playerUuid()) : seat.teamIndex();
            String teamTag = resolveTeamTag(teamSnap, teamIdx);
            int teamCol = resolveTeamTextColor(teamSnap, teamIdx);
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, seat.playerName(), teamTag, teamCol, teamCol,
                    isLocal, false, slot, viewerAngle, packedLight);
        }
    }

    private void renderParticipants(BlockPos tablePos,
                                    KozelWorldRenderState state,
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
        for (KozelWorldRenderState.SeatVisual sv : state.seats()) {
            if (!BotIdentityRegistry.isBotUuid(sv.playerUuid()) && !sv.leftTable()
                    && sv.chairSlotIndex() >= 0 && sv.chairSlotIndex() < allSlots.size()) {
                humanOccupiedScratch.add(sv.chairSlotIndex());
            }
        }

        TableTeamSnapshot teamSnap = resolveClientTeamSnapshot(tablePos);
        for (KozelWorldRenderState.SeatVisual seat : state.seats()) {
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

            SeatBadgeStyle style = resolveSeatBadgeStyle(seat, teamSnap);
            int teamNameCol = resolveTeamTextColor(teamSnap, seat.teamIndex());
            TableParticipantRenderer.renderRimNameplate(
                    poseStack, bufferSource, name, style.rimStatus(), style.rimStatusColor(), teamNameCol,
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

    @Nullable
    private static TableTeamSnapshot resolveClientTeamSnapshot(BlockPos tablePos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(tablePos) instanceof TableBlockEntity be) {
            return be.getClientTeamSnapshot();
        }
        return null;
    }

    private static String resolveTeamTag(@Nullable TableTeamSnapshot teamSnap, int teamIdx) {
        if (teamSnap != null && teamSnap.isEnabled()) {
            String custom = teamSnap.teamDef(teamIdx).customName();
            if (custom != null && !custom.isBlank()) {
                return custom;
            }
        }
        return I18n.get(teamIdx == 0 ? "gui.overdeck.tag.kozel.team1" : "gui.overdeck.tag.kozel.team2");
    }

    private static int resolveTeamTextColor(@Nullable TableTeamSnapshot teamSnap, int teamIdx) {
        if (teamSnap != null && teamSnap.isEnabled()) {
            return TeamColorPalette.byIndex(teamSnap.teamDef(teamIdx).colorIndex()).textArgb();
        }
        return teamIdx == 0 ? 0xFF77E6A0 : 0xFF88C8FF;
    }

    private static SeatBadgeStyle resolveSeatBadgeStyle(KozelWorldRenderState.SeatVisual seat,
                                                        @Nullable TableTeamSnapshot teamSnap) {
        int teamCol = resolveTeamTextColor(teamSnap, seat.teamIndex());
        int teamRgb = teamCol & 0x00FFFFFF;
        if (seat.activeTurn()) {
            String label = I18n.get("gui.overdeck.tag.kozel.turn");
            return new SeatBadgeStyle(teamCol, label, 0xFFFFD866, label, 0xFFD866, true);
        }
        String label = resolveTeamTag(teamSnap, seat.teamIndex());
        return new SeatBadgeStyle(teamCol, label, teamCol, label, teamRgb, false);
    }
}
