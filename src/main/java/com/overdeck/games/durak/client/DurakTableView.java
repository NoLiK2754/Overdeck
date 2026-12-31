package com.overdeck.games.durak.client;

import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.client.ModKeyMappings;
import com.overdeck.core.client.TableGameView;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.GameInfoModal;
import com.overdeck.core.client.ui.LobbyGameShowcasePanel;
import com.overdeck.core.client.ui.TableButton;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import net.minecraft.client.Minecraft;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.games.durak.engine.DurakAction;
import com.overdeck.games.durak.engine.DurakClientSnapshot;
import com.overdeck.games.durak.engine.DurakEvent;
import com.overdeck.games.durak.engine.DurakGameMode;
import com.overdeck.games.durak.engine.DurakGamePhase;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Isolated Durak edge-only HUD view hosted inside {@code core.client.TableScreen}.
 * Zero 2D cards are rendered here; all gameplay cards and picking run in 3D via {@link DurakTable3DInteraction}.
 */
public final class DurakTableView implements TableGameView<DurakClientSnapshot> {
    private Context context;
    private final DurakTableLayout layout = new DurakTableLayout();
    private final DurakAnimationController animController = new DurakAnimationController();
    private final LobbyGameShowcasePanel lobbyShowcase = new LobbyGameShowcasePanel();
    private final GameInfoModal gameInfoModal = new GameInfoModal();

    private TableButton bitoPassButton;
    private TableButton takeButton;
    private TableButton transferButton;
    private TableButton acceptFinalBluffButton;
    private TableButton continueButton;
    private TableButton newGameButton;
    private TableButton returnLobbyButton;
    private TableButton voteReplaceBotButton;
    private TableButton abortPausedButton;

    private int selectedCardId = -1;
    private boolean chromeModalOpen = false;
    private int spectatorPreviewCatalogIndex = -1;
    private long lastMagnifierMoveSendNs = 0L;
    private float lastSentMagX = Float.NaN;
    private float lastSentMagZ = Float.NaN;
    private int lastFocusedAllowedSlot = -1;
    private boolean lastFocusedAllowedDefense = false;

    private boolean isEffectiveSpectator(@Nullable DurakClientSnapshot snap) {
        if (snap == null || snap.spectator()) return true;
        Minecraft mc = Minecraft.getInstance();
        return !TableBlockEntity.isClientValidSeatedPlayer(mc.level, context.tablePos(), mc.player);
    }

    private final List<DurakTableLayout.PlayerTooltipZone> playerTooltipZones = new ArrayList<>();
    private final Map<UUID, float[]> lastSeatPos = new HashMap<>();
    @Nullable
    private DurakClientSnapshot previousSnapshot;

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        this.layout.recompute(context.geometry());
        TableGeometry geo = context.geometry();
        DurakTable3DInteraction.setActiveTable(context.tablePos());

        // Contextual in-match action buttons dynamically stacked from bottom-right
        this.bitoPassButton = new TableButton(
                layout.actionBtnX, layout.actionBottomY, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.overdeck.button.bito"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.PASS_OR_BITO)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.bitoPassButton);

        this.takeButton = new TableButton(
                layout.actionBtnX, layout.actionBottomY, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.overdeck.button.take"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.TAKE)),
                TableButton.Style.CRIMSON);
        context.addBaseWidget(this.takeButton);

        this.transferButton = new TableButton(
                layout.actionBtnX, layout.actionBottomY, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.overdeck.button.transfer"),
                b -> {
                    if (selectedCardId >= 0) {
                        context.sendAction(DurakAction.card(DurakAction.ActionType.TRANSFER, selectedCardId));
                        setSelectedCardId(-1);
                    }
                },
                TableButton.Style.ROYAL_BLUE);
        context.addBaseWidget(this.transferButton);

        this.acceptFinalBluffButton = new TableButton(
                layout.actionBtnX, layout.actionBottomY, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.overdeck.button.accept_final_check"),
                b -> context.sendAction(DurakAction.acceptFinalBluffCheck()),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.acceptFinalBluffButton);

        // Finished bar buttons
        this.continueButton = new TableButton(
                geo.centerX - 140, layout.finY, 108, 19,
                Component.translatable("gui.overdeck.button.continue"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.CONTINUE_SESSION)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.continueButton);

        this.newGameButton = new TableButton(
                geo.centerX - 28, layout.finY, 82, 19,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.NEW_GAME)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.newGameButton);

        this.returnLobbyButton = new TableButton(
                geo.centerX + 58, layout.finY, 82, 19,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.RETURN_TO_LOBBY)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.returnLobbyButton);

        // Pause overlay buttons
        this.voteReplaceBotButton = new TableButton(
                geo.centerX - 122, geo.centerY + 18, 120, 20,
                Component.translatable("gui.overdeck.button.continue_with_bot"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.VOTE_REPLACE_BOT)),
                TableButton.Style.EMERALD);
        context.addOverlayWidget(this.voteReplaceBotButton);

        this.abortPausedButton = new TableButton(
                geo.centerX + 4, geo.centerY + 18, 118, 20,
                Component.translatable("gui.overdeck.button.abort_match"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.ABORT_PAUSED)),
                TableButton.Style.CRIMSON);
        context.addOverlayWidget(this.abortPausedButton);
    }

    @Override
    public void onClosed() {
        DurakTable3DInteraction.clearViewState();
        DurakMagnifierRenderer.clear();
    }

    private void setSelectedCardId(int cardId) {
        this.selectedCardId = cardId;
        DurakTable3DInteraction.setSelectedCardId(cardId);
    }

    @Override
    public void onSnapshotUpdated(@Nullable DurakClientSnapshot next) {
        DurakTable3DInteraction.setLatestSnapshot(next);
        if (next != null && selectedCardId >= 0) {
            boolean stillInHand = next.myHand().stream().anyMatch(c -> c.getId() == selectedCardId);
            boolean stillDefending = next.phase() == DurakGamePhase.DEFENDING
                    && Objects.equals(next.viewerUuid(), next.defenderUuid());
            if (!stillInHand || !stillDefending) {
                setSelectedCardId(-1);
            }
        }
        if (next != null && previousSnapshot != null) {
            animController.onSnapshotUpdated(previousSnapshot, next);
        }
        previousSnapshot = next;
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        Minecraft mc = Minecraft.getInstance();
        UUID localUuid = previousSnapshot != null
                ? previousSnapshot.viewerUuid()
                : (mc.player != null ? mc.player.getUUID() : null);
        if (event instanceof DurakEvent.BluffCaught caught) {
            animController.triggerBluffCaught(caught.slotIndex());
            DurakTable3DInteraction.setBluffCaught(caught.slotIndex(), System.nanoTime() + 1_800_000_000L);
            boolean isLocalInspector = localUuid != null && localUuid.equals(caught.inspectorUuid());
            DurakMagnifierRenderer.triggerBluffCaughtVfx(
                    previousSnapshot, caught.slotIndex(), caught.isDefenseCard(),
                    caught.inspectorUuid(), isLocalInspector);
        } else if (event instanceof DurakEvent.MagnifierMiss miss) {
            // Strictly private feedback: process ONLY for the initiator!
            if (localUuid != null && localUuid.equals(miss.initiatorUuid())) {
                DurakMagnifierRenderer.triggerPrivateMissVfx(
                        previousSnapshot, localUuid, miss.slotIndex(), miss.isDefenseCard(),
                        miss.missesNow(), miss.maxMisses(), miss.locked());
                animController.playMagnifierMiss(miss.missesNow(), miss.locked());
            }
        }
    }

    @Override
    public void updateButtonStates(@Nullable DurakClientSnapshot snap, boolean chromeModalOpen) {
        this.chromeModalOpen = chromeModalOpen;
        if (bitoPassButton == null) {
            return;
        }
        if (snap == null || chromeModalOpen) {
            setAllButtonsVisible(false);
            return;
        }

        boolean spectator = isEffectiveSpectator(snap);
        boolean lobby = snap.phase() == DurakGamePhase.LOBBY;
        boolean inMatch = snap.phase().isInMatch();
        boolean paused = snap.phase() == DurakGamePhase.PAUSED;
        boolean finished = snap.phase() == DurakGamePhase.FINISHED;
        boolean finalBluffCheck = snap.finalBluffCheckActive() || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK;
        if (!lobby || !spectator) spectatorPreviewCatalogIndex = -1;

        boolean showBito = inMatch && !paused && !finalBluffCheck && !spectator
                && snap.phase() != DurakGamePhase.DRAWING && snap.canBitoOrPass();
        bitoPassButton.visible = showBito;
        bitoPassButton.active = showBito;
        bitoPassButton.setMessage(Component.translatable(
                snap.phase() == DurakGamePhase.ATTACKING ? "gui.overdeck.button.bito" : "gui.overdeck.button.pass"));

        boolean showTake = inMatch && !paused && !finalBluffCheck && !spectator
                && snap.phase() != DurakGamePhase.DRAWING && snap.canTake();
        takeButton.visible = showTake;
        takeButton.active = showTake;

        boolean isDefending = snap.phase() == DurakGamePhase.DEFENDING && Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean noDefendedCards = snap.tableSlots().stream().noneMatch(DurakClientSnapshot.TableSlotView::isDefended);
        boolean showTransfer = inMatch && !paused && !finalBluffCheck && !spectator
                && snap.mode() == DurakGameMode.PEREVODNOY
                && isDefending
                && noDefendedCards
                && selectedCardId >= 0;
        transferButton.visible = showTransfer;
        transferButton.active = showTransfer;

        boolean showAcceptFinal = finalBluffCheck && !spectator
                && snap.canAcceptFinalBluffCheck() && !snap.hasAcceptedFinalBluffCheck();
        acceptFinalBluffButton.visible = showAcceptFinal;
        acceptFinalBluffButton.active = showAcceptFinal;

        packContextualActionButtons();

        continueButton.visible = finished && !spectator;
        continueButton.active = !spectator && snap.canContinueSession();
        if (finished && snap.autoContinueTicks() > 0) {
            int secs = Math.max(1, (snap.autoContinueTicks() + 19) / 20);
            continueButton.setMessage(Component.translatable("gui.overdeck.button.continue_countdown", secs));
        } else {
            continueButton.setMessage(Component.translatable("gui.overdeck.button.continue"));
        }

        newGameButton.visible = finished && !spectator;
        newGameButton.active = !spectator && snap.canNewGame();

        returnLobbyButton.visible = finished && !spectator;
        returnLobbyButton.active = !spectator && snap.canReturnToLobby();

        voteReplaceBotButton.visible = paused && !spectator;
        voteReplaceBotButton.active = !spectator && snap.canVoteReplaceBot();

        abortPausedButton.visible = paused && !spectator;
        abortPausedButton.active = !spectator && snap.canAbortPausedMatch();
    }

    private void packContextualActionButtons() {
        int y = layout.actionBottomY;
        TableButton[] bottomToTop = {takeButton, bitoPassButton, transferButton, acceptFinalBluffButton};
        for (TableButton btn : bottomToTop) {
            if (btn != null && btn.visible) {
                btn.setPosition(layout.actionBtnX, y);
                y -= layout.actionGap;
            }
        }
    }

    private void setAllButtonsVisible(boolean visible) {
        bitoPassButton.visible = visible;
        takeButton.visible = visible;
        transferButton.visible = visible;
        acceptFinalBluffButton.visible = visible;
        continueButton.visible = visible;
        newGameButton.visible = visible;
        returnLobbyButton.visible = visible;
        voteReplaceBotButton.visible = visible;
        abortPausedButton.visible = visible;
    }

    @Override
    public void onMenuReturnToLobby() {
        context.sendAction(DurakAction.simple(DurakAction.ActionType.RETURN_TO_LOBBY));
    }

    @Override
    public void onMenuNewGame() {
        context.sendAction(DurakAction.simple(DurakAction.ActionType.NEW_GAME));
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable DurakClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        if (snap == null) {
            return;
        }
        long now = System.nanoTime();
        boolean block3DHover = chromeModalOpen
                || isEffectiveSpectator(snap)
                || snap.phase() == DurakGamePhase.PAUSED
                || snap.phase() == DurakGamePhase.LOBBY
                || snap.phase() == DurakGamePhase.FINISHED;
        DurakTable3DInteraction.setLatestSnapshot(snap);
        DurakTable3DInteraction.updateHover(mouseX, mouseY, block3DHover);

        if (!block3DHover && snap.holdingMagnifier() && snap.bluffEnabled()
                && DurakTable3DInteraction.isActiveBoutPhase(snap.phase())) {
            // Throttled ~10 Hz (100 ms) MoveMagnifier updates when displacement > 0.01
            if (DurakTable3DInteraction.hasCursorOnTable()) {
                float cx = DurakTable3DInteraction.getCursorTableX();
                float cz = DurakTable3DInteraction.getCursorTableZ();
                boolean movedEnough = Float.isNaN(lastSentMagX)
                        || Math.hypot(cx - lastSentMagX, cz - lastSentMagZ) > 0.01;
                if (movedEnough && (now - lastMagnifierMoveSendNs) >= 100_000_000L) {
                    lastMagnifierMoveSendNs = now;
                    lastSentMagX = cx;
                    lastSentMagZ = cz;
                    context.sendAction(DurakAction.moveMagnifier(cx, cz));
                }
            }
            // Focus chime when hovering a NEW allowed card
            int hovSlot = DurakTable3DInteraction.getHoveredSlotIndex();
            boolean hovDef = DurakTable3DInteraction.isHoveredSlotDefense();
            if (hovSlot >= 0 && DurakTable3DInteraction.canClientInspectSlot(snap, hovSlot, hovDef)) {
                if (hovSlot != lastFocusedAllowedSlot || hovDef != lastFocusedAllowedDefense) {
                    lastFocusedAllowedSlot = hovSlot;
                    lastFocusedAllowedDefense = hovDef;
                    animController.playMagnifierFocusChime();
                }
            } else {
                lastFocusedAllowedSlot = -1;
            }
        } else {
            lastFocusedAllowedSlot = -1;
            lastSentMagX = Float.NaN;
            lastSentMagZ = Float.NaN;
        }

        boolean focusMode = context.isFocusMode();
        if (!focusMode) {
            DurakHudRenderer.drawTopHeaderAndTurnBar(graphics, font, layout, snap, now);
        } else {
            layout.topPillBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
        }

        playerTooltipZones.clear();
        if (snap.phase() == DurakGamePhase.LOBBY) {
            if (!chromeModalOpen) {
                renderLobbyShowcase(graphics, font, snap, mouseX, mouseY);
            }
        } else {
            if (gameInfoModal.isOpen()) {
                gameInfoModal.close();
            }
            if (!focusMode) {
                DurakHudRenderer.drawViewerSessionPlaque(graphics, font, layout, snap, playerTooltipZones);
            }
            if (snap.phase() == DurakGamePhase.FINISHED) {
                graphics.flush();
                DurakHudRenderer.drawFinishedOverlay(graphics, font, layout, snap);
                graphics.flush();
            }
        }
    }

    @Override
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable DurakClientSnapshot snap,
                                  int mouseX, int mouseY, float partialTick) {
        if (gameInfoModal.isOpen()) {
            gameInfoModal.render(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (snap != null && snap.phase() == DurakGamePhase.PAUSED) {
            DurakHudRenderer.drawPausedOverlay(graphics, font, layout, snap);
            graphics.flush();
            if (voteReplaceBotButton != null && voteReplaceBotButton.visible) {
                voteReplaceBotButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (abortPausedButton != null && abortPausedButton.visible) {
                abortPausedButton.render(graphics, mouseX, mouseY, partialTick);
            }
        }
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable DurakClientSnapshot snap,
                               int mouseX, int mouseY) {
        if (gameInfoModal.isOpen() || chromeModalOpen || snap == null) {
            return;
        }
        if (snap.phase() == DurakGamePhase.LOBBY) {
            lobbyShowcase.renderTooltips(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        boolean finalBluffCheck = snap.finalBluffCheckActive() || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK;
        if (snap.phase().isInMatch() && snap.phase() != DurakGamePhase.PAUSED && !finalBluffCheck
                && DurakTable3DInteraction.isHoveredSortButton3D()) {
            List<Component> lines = List.of(
                    Component.translatable("gui.overdeck.tooltip.sort_3d_lmb", ModKeyMappings.getSortHandDisplayName()),
                    Component.translatable("gui.overdeck.tooltip.sort_3d_rmb",
                            Component.translatable(DurakTable3DInteraction.isSortModeActive()
                                    ? "gui.overdeck.toggle.on" : "gui.overdeck.toggle.off"))
            );
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        DurakHudRenderer.renderTooltips(graphics, font, layout, snap, playerTooltipZones, mouseX, mouseY);
    }

    @Override
    public boolean mouseClickedModal(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseClicked(context.geometry(), mouseX, mouseY, button);
        }
        if (snap != null && snap.phase() == DurakGamePhase.PAUSED) {
            if (voteReplaceBotButton != null && voteReplaceBotButton.visible
                    && voteReplaceBotButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(voteReplaceBotButton);
                return true;
            }
            if (abortPausedButton != null && abortPausedButton.visible
                    && abortPausedButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(abortPausedButton);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseClicked(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (snap != null && snap.phase() == DurakGamePhase.LOBBY && !chromeModalOpen) {
            return handleLobbyClick(snap, mouseX, mouseY, button);
        }
        if ((button != 0 && button != 1) || snap == null || isEffectiveSpectator(snap) || !snap.phase().isInMatch() || snap.phase() == DurakGamePhase.PAUSED) {
            return false;
        }

        DurakTable3DInteraction.setLatestSnapshot(snap);
        DurakTable3DInteraction.updateHover(mouseX, mouseY, false);

        boolean finalBluffCheck = snap.finalBluffCheckActive() || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK;
        if (!finalBluffCheck && DurakTable3DInteraction.isHoveredSortButton3D()) {
            if (button == 1) {
                toggleHandSortMode(snap);
            } else {
                if (DurakTable3DInteraction.isSortModeActive()) {
                    DurakTable3DInteraction.setSortModeActive(false);
                }
                autoSortHand(snap);
            }
            return true;
        }
        if (button != 0) {
            return false;
        }
        if (!finalBluffCheck && DurakTable3DInteraction.isSortModeActive()) {
            int hoveredHandId = DurakTable3DInteraction.getHoveredHandCardId();
            if (hoveredHandId >= 0 && DurakTable3DInteraction.beginHandDrag(hoveredHandId)) {
                animController.playSfx(ModSounds.CARD_SELECT.get(), 1.1F, 0.65F);
            }
            return true;
        }

        if (snap.holdingMagnifier() && snap.bluffEnabled() && DurakTable3DInteraction.isActiveBoutPhase(snap.phase())) {
            return handleClickWhileHoldingMagnifier(snap, finalBluffCheck);
        }
        if (!finalBluffCheck && snap.canDrawFromDeck() && DurakTable3DInteraction.isHoveredDeck()) {
            context.sendAction(DurakAction.simple(DurakAction.ActionType.DRAW_CARD));
            return true;
        }
        if (snap.phase() == DurakGamePhase.DRAWING) {
            return false;
        }
        if (handleMagnifierBaseClick(snap)) {
            return true;
        }
        if (finalBluffCheck) {
            return false;
        }
        return handlePlayfieldAndHandClick(snap);
    }

    private boolean handleLobbyClick(DurakClientSnapshot snap, double mouseX, double mouseY, int button) {
        boolean spectator = isEffectiveSpectator(snap);
        int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
        LobbyGameShowcasePanel.Callbacks cbs = lobbyCallbacks(spectator);
        List<LobbyGameShowcasePanel.SettingDisplayItem> settings = buildLobbySettings(snap, displayIdx, spectator);
        if (lobbyShowcase.handleSettingsClick(context.geometry(), mouseX, mouseY, settings, cbs)) {
            return true;
        }
        return lobbyShowcase.mouseClicked(context.geometry(), mouseX, mouseY, button, cbs);
    }

    private boolean handleClickWhileHoldingMagnifier(DurakClientSnapshot snap, boolean finalBluffCheck) {
        int hoveredSlot = DurakTable3DInteraction.getHoveredSlotIndex();
        if (hoveredSlot >= 0 && hoveredSlot < snap.tableSlots().size()) {
            boolean hitDef = DurakTable3DInteraction.isHoveredSlotDefense();
            if (DurakTable3DInteraction.canClientInspectSlot(snap, hoveredSlot, hitDef)) {
                context.sendAction(DurakAction.inspectCardWithMagnifier(hoveredSlot, hitDef));
            } else {
                DurakMagnifierRenderer.triggerForeignLockShake();
                animController.playMagnifierForeignLocked();
            }
            return true;
        }
        if (DurakTable3DInteraction.isHoveredMagnifierBase()) {
            context.sendAction(DurakAction.toggleMagnifier(false));
            return true;
        }
        int hoveredHandId = DurakTable3DInteraction.getHoveredHandCardId();
        if (hoveredHandId >= 0 && !finalBluffCheck) {
            context.sendAction(DurakAction.toggleMagnifier(false));
            handleHandCardClick(snap, hoveredHandId);
            return true;
        }
        context.sendAction(DurakAction.toggleMagnifier(false));
        return true;
    }

    private boolean handleMagnifierBaseClick(DurakClientSnapshot snap) {
        if (!DurakTable3DInteraction.isHoveredMagnifierBase()
                || !snap.bluffEnabled()
                || !DurakTable3DInteraction.isActiveBoutPhase(snap.phase())
                || !DurakTable3DInteraction.canViewerPickUpMagnifier(snap)) {
            return false;
        }
        if (snap.magnifierMissesThisGame() >= snap.maxMagnifierMisses()) {
            DurakMagnifierRenderer.triggerLockedBaseGlint();
            animController.playMagnifierBaseLockedClick();
        } else {
            setSelectedCardId(-1);
            context.sendAction(DurakAction.toggleMagnifier(true));
        }
        return true;
    }

    private boolean handlePlayfieldAndHandClick(DurakClientSnapshot snap) {
        int hoveredHandId = DurakTable3DInteraction.getHoveredHandCardId();
        if (hoveredHandId >= 0) {
            handleHandCardClick(snap, hoveredHandId);
            return true;
        }
        int hoveredSlot = DurakTable3DInteraction.getHoveredSlotIndex();
        if (hoveredSlot >= 0 && hoveredSlot < snap.tableSlots().size()) {
            DurakClientSnapshot.TableSlotView slot = snap.tableSlots().get(hoveredSlot);
            boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());
            if (selectedCardId >= 0 && snap.phase() == DurakGamePhase.DEFENDING && isDefender && !slot.isDefended()) {
                context.sendAction(DurakAction.defend(selectedCardId, hoveredSlot));
                setSelectedCardId(-1);
                updateButtonStates(snap, false);
                return true;
            }
            return false;
        }
        if (selectedCardId != -1) {
            setSelectedCardId(-1);
            updateButtonStates(snap, false);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY, int button,
                                double dragX, double dragY) {
        if (button != 0 || snap == null || isEffectiveSpectator(snap) || !DurakTable3DInteraction.isDraggingHandCard()) {
            return false;
        }
        DurakTable3DInteraction.setLatestSnapshot(snap);
        DurakTable3DInteraction.updateHover(mouseX, mouseY, false);
        int hoveredHandId = DurakTable3DInteraction.getHoveredHandCardId();
        if (hoveredHandId >= 0 && DurakTable3DInteraction.dragHandOver(hoveredHandId)) {
            animController.playSfx(ModSounds.CARD_SELECT.get(), 1.25F, 0.45F);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button == 0 && DurakTable3DInteraction.isDraggingHandCard()) {
            DurakTable3DInteraction.endHandDrag();
            return true;
        }
        if (button != 0 || snap == null || snap.spectator()) {
            return false;
        }
        if (DurakTable3DInteraction.isSortModeActive()) {
            return true;
        }
        if (selectedCardId >= 0 && snap.phase() == DurakGamePhase.DEFENDING
                && Objects.equals(snap.viewerUuid(), snap.defenderUuid())) {
            DurakTable3DInteraction.setLatestSnapshot(snap);
            DurakTable3DInteraction.updateHover(mouseX, mouseY, false);
            int hoveredSlot = DurakTable3DInteraction.getHoveredSlotIndex();
            if (hoveredSlot >= 0 && hoveredSlot < snap.tableSlots().size()
                    && !snap.tableSlots().get(hoveredSlot).isDefended()) {
                context.sendAction(DurakAction.defend(selectedCardId, hoveredSlot));
                setSelectedCardId(-1);
                updateButtonStates(snap, false);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean toggleHandSortMode(@Nullable DurakClientSnapshot snap) {
        if (DurakTable3DInteraction.isSortModeActive()) {
            DurakTable3DInteraction.setSortModeActive(false);
            animController.playSfx(ModSounds.CARD_SELECT.get(), 0.95F, 0.7F);
            updateButtonStates(snap, chromeModalOpen);
            return true;
        }
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isInMatch()
                || snap.phase() == DurakGamePhase.PAUSED || snap.phase() == DurakGamePhase.FINISHED
                || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK
                || snap.myHand().size() <= 1) {
            return false;
        }
        boolean active = DurakTable3DInteraction.toggleSortMode();
        if (active) {
            setSelectedCardId(-1);
        }
        animController.playSfx(ModSounds.CARD_SELECT.get(), active ? 1.25F : 0.95F, 0.7F);
        updateButtonStates(snap, chromeModalOpen);
        return true;
    }

    @Override
    public boolean autoSortHand(@Nullable DurakClientSnapshot snap) {
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isInMatch()
                || snap.phase() == DurakGamePhase.PAUSED || snap.phase() == DurakGamePhase.FINISHED
                || snap.phase() == DurakGamePhase.FINAL_BLUFF_CHECK
                || snap.myHand().size() <= 1) {
            return false;
        }
        DurakTable3DInteraction.autoSortHand(snap);
        animController.playSfx(ModSounds.CARD_SELECT.get(), 1.2F, 0.7F);
        return true;
    }

    private void handleHandCardClick(DurakClientSnapshot snap, int cardId) {
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());

        if (snap.phase() == DurakGamePhase.DEFENDING && isDefender) {
            if (selectedCardId == cardId) {
                setSelectedCardId(-1);
            } else {
                setSelectedCardId(cardId);
                animController.playSfx(ModSounds.CARD_SELECT.get(), 1.0F, 0.75F);
            }
            updateButtonStates(snap, false);
            return;
        }

        if (!isDefender && (snap.phase() == DurakGamePhase.ATTACKING
                || snap.phase() == DurakGamePhase.DEFENDING
                || snap.phase() == DurakGamePhase.TAKING_THROW_IN)) {
            context.sendAction(DurakAction.card(DurakAction.ActionType.ATTACK, cardId));
            setSelectedCardId(-1);
        }
    }

    @Override
    public boolean mouseScrolled(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        if (snap != null && snap.phase() == DurakGamePhase.LOBBY) {
            return lobbyShowcase.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        return false;
    }

    @Override
    public boolean keyPressed(@Nullable DurakClientSnapshot snap, int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && DurakTable3DInteraction.isSortModeActive()) {
            DurakTable3DInteraction.setSortModeActive(false);
            return true;
        }
        return gameInfoModal.keyPressed(keyCode);
    }

    @Override
    public boolean blocksChromeTooltips(@Nullable DurakClientSnapshot snapshot) {
        return gameInfoModal.isOpen() || (snapshot != null && snapshot.isPaused());
    }

    private void renderLobbyShowcase(GuiGraphics graphics, Font font, DurakClientSnapshot snap, int mouseX, int mouseY) {
        boolean spectator = isEffectiveSpectator(snap);
        int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
        List<LobbyGameShowcasePanel.SettingDisplayItem> settings = buildLobbySettings(snap, displayIdx, spectator);
        List<LobbyGameShowcasePanel.SeatDisplayEntry> seatEntries = buildLobbySeats(snap);
        CardGameDescriptor selected = GameCatalogRegistry.getByIndex(displayIdx);
        Component disabledReason = null;
        if (spectator) {
            disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_spectator");
        } else if (!snap.canStartGame()) {
            if (selected != null && !selected.playable()) {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_soon");
            } else if (snap.currentlySeatedCount() < 2) {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_players");
            }
        }
        lobbyShowcase.render(
                graphics, font, context.geometry(),
                displayIdx,
                settings,
                seatEntries,
                snap.players().size(),
                !spectator && snap.canRemoveBot(),
                !spectator && snap.canAddBot(),
                !spectator && snap.canStartGame(),
                spectator,
                disabledReason,
                mouseX, mouseY,
                gameInfoModal.isOpen());
    }

    private List<LobbyGameShowcasePanel.SettingDisplayItem> buildLobbySettings(DurakClientSnapshot snap, int catalogIndex, boolean spectator) {
        CardGameDescriptor game = GameCatalogRegistry.getByIndex(catalogIndex);
        if (game == null) {
            return List.of();
        }
        List<LobbyGameShowcasePanel.SettingDisplayItem> list = new ArrayList<>();
        boolean isDurak = game.playable() && catalogIndex == 0;
        boolean canEdit = !spectator && isDurak && snap.canToggleMode();
        for (CardGameDescriptor.GameSettingEntry entry : game.settings()) {
            if (!isDurak) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
                continue;
            }
            switch (entry.id()) {
                case "mode" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "mode",
                        Component.translatable(snap.mode() == DurakGameMode.PEREVODNOY
                                ? "gui.overdeck.mode.perevodnoy"
                                : "gui.overdeck.mode.podkidnoy"),
                        canEdit));
                case "bluff" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "bluff",
                        Component.translatable(snap.bluffEnabled()
                                ? "gui.overdeck.setting.bluff_on"
                                : "gui.overdeck.setting.bluff_off"),
                        canEdit));
                case "epolets" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "epolets",
                        Component.translatable(snap.epoletsEnabled()
                                ? "gui.overdeck.setting.epolets_on"
                                : "gui.overdeck.setting.epolets_off"),
                        canEdit));
                default -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(),
                        Component.translatable(entry.defaultLabelKey()),
                        false));
            }
        }
        return list;
    }

    private List<LobbyGameShowcasePanel.SeatDisplayEntry> buildLobbySeats(DurakClientSnapshot snap) {
        LobbyGameShowcasePanel.SeatDisplayEntry[] slots = new LobbyGameShowcasePanel.SeatDisplayEntry[6];
        for (int i = 0; i < 6; i++) {
            slots[i] = new LobbyGameShowcasePanel.SeatDisplayEntry(i + 1, null, "", false, false);
        }
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            int idx = p.chairSlotIndex();
            if (idx >= 0 && idx < 6 && slots[idx].uuid() == null) {
                slots[idx] = new LobbyGameShowcasePanel.SeatDisplayEntry(
                        idx + 1, p.uuid(), p.name(), p.bot(), Objects.equals(p.uuid(), snap.viewerUuid()));
            }
        }
        // Fallback placement for any participant without a physical chair index
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            boolean placed = false;
            for (int i = 0; i < 6; i++) {
                if (Objects.equals(slots[i].uuid(), p.uuid())) {
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                for (int i = 0; i < 6; i++) {
                    if (slots[i].uuid() == null) {
                        slots[i] = new LobbyGameShowcasePanel.SeatDisplayEntry(
                                i + 1, p.uuid(), p.name(), p.bot(), Objects.equals(p.uuid(), snap.viewerUuid()));
                        break;
                    }
                }
            }
        }
        return List.of(slots);
    }

    private LobbyGameShowcasePanel.Callbacks lobbyCallbacks(boolean spectator) {
        return new LobbyGameShowcasePanel.Callbacks() {
            @Override
            public void onSelectGame(int catalogIndex) {
                if (spectator) {
                    spectatorPreviewCatalogIndex = catalogIndex;
                    return;
                }
                CardGameDescriptor g = GameCatalogRegistry.getByIndex(catalogIndex);
                if (g != null) {
                    context.selectGame(g.id());
                } else {
                    context.sendAction(DurakAction.selectGame(catalogIndex));
                }
            }

            @Override
            public void onOpenInfo(CardGameDescriptor game) {
                gameInfoModal.open(game);
            }

            @Override
            public void onSettingClicked(String settingId) {
                if (spectator) return;
                switch (settingId) {
                    case "mode" -> context.sendAction(DurakAction.simple(DurakAction.ActionType.TOGGLE_MODE));
                    case "bluff" -> context.sendAction(DurakAction.simple(DurakAction.ActionType.TOGGLE_BLUFF));
                    case "epolets" -> context.sendAction(DurakAction.simple(DurakAction.ActionType.TOGGLE_EPOLETS));
                    default -> {
                    }
                }
            }

            @Override
            public void onRemoveBot() {
                if (spectator) return;
                context.sendAction(DurakAction.simple(DurakAction.ActionType.REMOVE_BOT));
            }

            @Override
            public void onAddBot() {
                if (spectator) return;
                context.sendAction(DurakAction.simple(DurakAction.ActionType.ADD_BOT));
            }

            @Override
            public void onStartGame() {
                if (spectator) return;
                context.sendAction(DurakAction.simple(DurakAction.ActionType.START_GAME));
            }
        };
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Collections.unmodifiableMap(lastSeatPos);
    }

    @Override
    public float[] getViewerEmoteAnchor(TableGeometry geo) {
        return new float[]{geo.centerX, geo.screenH - 52};
    }
}
