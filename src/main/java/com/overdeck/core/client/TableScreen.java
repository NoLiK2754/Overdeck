package com.overdeck.core.client;

import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.team.TableTeamSnapshot;
import com.overdeck.core.table.blockentity.TableBlockEntity;

import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.camera.TableChipsInteraction;
import com.overdeck.core.client.camera.TableRadioInteraction;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.LocalHand3DController;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.core.client.ui.TableBettingOverlay;
import com.overdeck.core.client.ui.TableButton;
import com.overdeck.core.client.ui.TableDeckStyleOverlay;
import com.overdeck.core.client.ui.TableEmoteController;
import com.overdeck.core.client.ui.TableIconButton;
import com.overdeck.core.client.ui.TableMusicOverlay;
import com.overdeck.core.client.ui.TableTeamModal;
import com.overdeck.core.client.ui.TableTopDock;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.network.payload.TableActionPayload;
import com.overdeck.core.network.payload.TableBettingActionC2SPayload;
import com.overdeck.core.network.payload.TableMusicControlPayload;
import com.overdeck.core.network.payload.TableRequestSyncPayload;
import com.overdeck.core.network.payload.TableReturnToSeatPayload;
import com.overdeck.core.network.payload.TableSelectGamePayload;
import com.overdeck.core.network.payload.TableSendEmotePayload;
import com.overdeck.core.network.payload.TableSetMusicPayload;
import com.overdeck.core.network.payload.TableTakeBotSeatPayload;
import com.overdeck.core.network.payload.TableTeamActionC2SPayload;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.menu.TableMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.UUID;

/**
 * Universal table screen hosting shared chrome (round felt table, snowfall, volume slider,
 * 4x4 emote picker, YouTube music modal & mini-player) plus the active {@link TableGameView}.
 */
public class TableScreen extends AbstractContainerScreen<TableMenu> {
    private final TableGeometry geometry = new TableGeometry();
    private final TableEmoteController emoteController = new TableEmoteController();
    private final TableMusicOverlay musicOverlay;
    private final TableDeckStyleOverlay deckStyleOverlay;
    private final TableBettingOverlay bettingOverlay;
    private final TableTeamModal teamModal;
    private final TableTopDock topDock;
    @SuppressWarnings("rawtypes")
    @Nullable
    private TableGameView gameView;
    private net.minecraft.resources.ResourceLocation activeViewGameId;

    private TableIconButton emoteButton;
    private TableButton returnToSeatButton;
    private final TableButton[] takeBotButtons = new TableButton[5];
    private final int[] takeBotSeatIndices = new int[]{-1, -1, -1, -1, -1};
    private boolean wasFinished = false;
    private boolean focusMode = false;
    private long focusToastUntilNs = 0L;
    @Nullable
    private Component focusToastMessage;

    private static float activeScissorScaleRatio = 1.0F;
    private int effectiveTableScale = 2;
    private double mcGuiScale = 2.0;
    private int virtualWidth = 0;
    private int virtualHeight = 0;
    private boolean reinitializingForScale = false;

    public TableScreen(TableMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.musicOverlay = new TableMusicOverlay(
                url -> PacketDistributor.sendToServer(new TableSetMusicPayload(menu.getTablePos(), url)),
                (action, val) -> PacketDistributor.sendToServer(
                        new TableMusicControlPayload(menu.getTablePos(), action, val)),
                this::onOpeningMusicModal
        );
        this.deckStyleOverlay = new TableDeckStyleOverlay(this::onOpeningDeckStyleOverlay);
        this.bettingOverlay = new TableBettingOverlay(
                action -> PacketDistributor.sendToServer(new TableBettingActionC2SPayload(menu.getTablePos(), action)),
                this::onOpeningBettingPanel
        );
        this.teamModal = new TableTeamModal(
                menu.getTablePos(),
                PacketDistributor::sendToServer,
                this::onOpeningTeamModal
        );
        this.topDock = new TableTopDock(new TableTopDock.Callbacks() {
            @Override
            public void onToggleCamera() {
                toggleCameraView();
            }

            @Override
            public Component getCameraTooltip() {
                return getCameraButtonLabel();
            }

            @Override
            public void onToggleMusic() {
                musicOverlay.toggleModal();
                updateChromeAndViewStates(menu.getLatestSnapshotFor(activeViewGameId));
            }

            @Override
            public void onToggleDeckStyle() {
                deckStyleOverlay.toggle();
                updateChromeAndViewStates(menu.getLatestSnapshotFor(activeViewGameId));
            }

            @Override
            public void onOpeningMenu() {
                emoteController.closePicker();
            }

            @Override
            public void onReturnToLobby() {
                if (gameView != null) {
                    gameView.onMenuReturnToLobby();
                }
                updateChromeAndViewStates(menu.getLatestSnapshotFor(activeViewGameId));
            }

            @Override
            public void onNewGame() {
                if (gameView != null) {
                    gameView.onMenuNewGame();
                }
                updateChromeAndViewStates(menu.getLatestSnapshotFor(activeViewGameId));
            }

            @Override
            public void onUiScaleChanged() {
                reinitializingForScale = true;
                try {
                    rebuildWidgets();
                } finally {
                    reinitializingForScale = false;
                }
            }

            @Override
            public void onStateChanged() {
                updateChromeAndViewStates(menu.getLatestSnapshotFor(activeViewGameId));
            }
        });
        this.activeViewGameId = menu.getGameId();
        this.gameView = ClientGameRegistry.createView(this.activeViewGameId);
    }

    private void onOpeningMusicModal() {
        emoteController.closePicker();
        topDock.closeMenu();
        deckStyleOverlay.close();
        bettingOverlay.closePanel();
        teamModal.close();
    }

    private void onOpeningDeckStyleOverlay() {
        emoteController.closePicker();
        topDock.closeMenu();
        musicOverlay.closeModal();
        bettingOverlay.closePanel();
        teamModal.close();
    }

    private void onOpeningBettingPanel() {
        emoteController.closePicker();
        topDock.closeMenu();
        musicOverlay.closeModal();
        deckStyleOverlay.close();
        teamModal.close();
    }

    private void onOpeningTeamModal() {
        emoteController.closePicker();
        topDock.closeMenu();
        musicOverlay.closeModal();
        deckStyleOverlay.close();
        bettingOverlay.closePanel();
    }

    private TableTeamSnapshot currentTeamSnapshot() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(menu.getTablePos()) instanceof TableBlockEntity tableBe) {
            return tableBe.getClientTeamSnapshot();
        }
        return TableTeamSnapshot.EMPTY;
    }

    private TableBettingSnapshot currentBettingSnapshot() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(menu.getTablePos()) instanceof TableBlockEntity tableBe) {
            return tableBe.getClientBettingSnapshot();
        }
        return TableBettingSnapshot.EMPTY;
    }

    private void recomputeTableScale() {
        Minecraft mc = Minecraft.getInstance();
        int fbW = Math.max(1, mc.getWindow().getWidth());
        int fbH = Math.max(1, mc.getWindow().getHeight());
        this.mcGuiScale = Math.max(1.0, mc.getWindow().getGuiScale());
        this.effectiveTableScale = OverdeckClientConfig.computeEffectiveTableScale(fbW, fbH);
        this.virtualWidth = Math.max(1, (int) Math.ceil(fbW / (double) this.effectiveTableScale));
        this.virtualHeight = Math.max(1, (int) Math.ceil(fbH / (double) this.effectiveTableScale));
    }

    private double toVirtualCoord(double mcCoord) {
        return mcCoord * (this.mcGuiScale / this.effectiveTableScale);
    }

    private float renderScaleRatio() {
        return (float) (this.effectiveTableScale / this.mcGuiScale);
    }

    public int getVirtualWidth() {
        return this.virtualWidth > 0 ? this.virtualWidth : this.width;
    }

    public int getVirtualHeight() {
        return this.virtualHeight > 0 ? this.virtualHeight : this.height;
    }

    public static void enableScaledScissor(GuiGraphics graphics, int x1, int y1, int x2, int y2) {
        float r = activeScissorScaleRatio;
        graphics.enableScissor(
                (int) Math.floor(x1 * r),
                (int) Math.floor(y1 * r),
                (int) Math.ceil(x2 * r),
                (int) Math.ceil(y2 * r));
    }

    public List<Rect2i> getDeckStyleExtraAreas() {
        List<Rect2i> raw = deckStyleOverlay.getExtraAreas();
        if (raw.isEmpty()) {
            return raw;
        }
        float r = renderScaleRatio();
        List<Rect2i> scaled = new java.util.ArrayList<>(raw.size());
        for (Rect2i area : raw) {
            scaled.add(new Rect2i(
                    (int) Math.floor(area.getX() * r),
                    (int) Math.floor(area.getY() * r),
                    (int) Math.ceil(area.getWidth() * r),
                    (int) Math.ceil(area.getHeight() * r)));
        }
        return scaled;
    }

    @Override
    protected void init() {
        super.init();
        recomputeTableScale();
        this.width = this.virtualWidth;
        this.height = this.virtualHeight;
        this.imageWidth = this.virtualWidth;
        this.imageHeight = this.virtualHeight;
        this.leftPos = 0;
        this.topPos = 0;

        geometry.recompute(this.virtualWidth, this.virtualHeight);
        initChromeWidgets();
        initTakeBotButtons();
        initReturnToSeatButton();
        this.teamModal.init(this.font);
        this.musicOverlay.init(geometry, this.font, this::addRenderableWidget, this::addWidget);
        initGameView();

        TableGameSnapshot initialSnap = menu.getLatestSnapshotFor(this.activeViewGameId);
        if (!reinitializingForScale) {
            TableCameraManager.onTableScreenOpened(menu.getTablePos(), initialSnap != null && !initialSnap.isLobby());
        }
        updateChromeAndViewStates(initialSnap);
        if (!reinitializingForScale) {
            PacketDistributor.sendToServer(new TableRequestSyncPayload(menu.getTablePos()));
            TableMusicManager.ensurePlaying();
        }
    }

    private void initChromeWidgets() {
        this.topDock.init(menu.getTablePos(), geometry, this::addRenderableWidget, this::addWidget);

        this.emoteButton = new TableIconButton(
                geometry.emoteBtnX, geometry.emoteBtnY, geometry.emoteBtnW,
                TableIconButton.Icon.EMOTES,
                b -> {
                    topDock.closeMenu();
                    musicOverlay.closeModal();
                    deckStyleOverlay.close();
                    emoteController.togglePicker();
                },
                () -> Component.translatable("gui.overdeck.dock.emotes_tooltip"));
        this.addRenderableWidget(this.emoteButton);
    }

    private void initTakeBotButtons() {
        int botBtnX = 8;
        int botBtnYStart = 26;
        int botBtnW = 116;
        int botBtnH = 18;
        for (int i = 0; i < takeBotButtons.length; i++) {
            final int idx = i;
            takeBotButtons[i] = new TableButton(
                    botBtnX, botBtnYStart + i * (botBtnH + 3), botBtnW, botBtnH,
                    Component.empty(),
                    b -> {
                        int seatIdx = takeBotSeatIndices[idx];
                        if (seatIdx >= 0) {
                            PacketDistributor.sendToServer(new TableTakeBotSeatPayload(menu.getTablePos(), seatIdx));
                        }
                    },
                    TableButton.Style.EMERALD);
            takeBotButtons[i].visible = false;
            takeBotButtons[i].active = false;
            this.addRenderableWidget(takeBotButtons[i]);
        }
    }

    private void initReturnToSeatButton() {
        int btnW = 164;
        int btnH = 22;
        this.returnToSeatButton = new TableButton(
                geometry.centerX - btnW / 2, geometry.centerY + 4, btnW, btnH,
                Component.translatable("gui.overdeck.button.return_to_seat"),
                b -> PacketDistributor.sendToServer(new TableReturnToSeatPayload(menu.getTablePos())),
                TableButton.Style.EMERALD);
        this.returnToSeatButton.visible = false;
        this.returnToSeatButton.active = false;
        this.addWidget(this.returnToSeatButton);
    }

    private void initGameView() {
        if (this.gameView == null) {
            return;
        }
        TableGameView.Context ctx = new TableGameView.Context() {
            @Override
            public net.minecraft.core.BlockPos tablePos() {
                return menu.getTablePos();
            }

            @Override
            public void sendAction(TableGameAction action) {
                PacketDistributor.sendToServer(new TableActionPayload(
                        menu.getTablePos(), menu.getGameId(), action));
            }

            @Override
            public void selectGame(net.minecraft.resources.ResourceLocation gameId) {
                PacketDistributor.sendToServer(new TableSelectGamePayload(
                        menu.getTablePos(), gameId));
            }

            @Override
            public TableGeometry geometry() {
                return geometry;
            }

            @Override
            public void addBaseWidget(AbstractWidget widget) {
                addRenderableWidget(widget);
            }

            @Override
            public void addOverlayWidget(AbstractWidget widget) {
                addWidget(widget);
            }

            @Override
            public boolean isFocusMode() {
                return focusMode;
            }

            @Override
            public TableBettingSnapshot bettingSnapshot() {
                return currentBettingSnapshot();
            }

            @Override
            public TableTeamSnapshot teamSnapshot() {
                return currentTeamSnapshot();
            }
        };
        this.gameView.init(ctx, this.font);
    }

    private boolean canToggleCamera(@Nullable TableGameSnapshot snap) {
        return snap != null && !snap.isLobby()
                && TableCameraManager.canUseTopDown(Minecraft.getInstance().player, menu.getTablePos());
    }

    private void toggleCameraView() {
        TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
        if (!canToggleCamera(snap)) {
            return;
        }
        TableCameraManager.toggleCamera(menu.getTablePos());
        updateChromeAndViewStates(snap);
    }

    private Component getCameraButtonLabel() {
        return Component.translatable(
                TableCameraManager.isTopDownActive()
                        ? "gui.overdeck.button.camera_chair"
                        : "gui.overdeck.button.camera_top",
                ModKeyMappings.getTogglePovDisplayName());
    }

    @Override
    public void onClose() {
        LocalHand3DController.resetManualHandTucked();
        TableCameraManager.cancelFreeLook();
        TableCameraManager.resetCamera();
        super.onClose();
    }

    @Override
    public void removed() {
        TableRadioInteraction.clear();
        TableChipsInteraction.clear();
        if (!TableCameraManager.isFreeLookActive()) {
            if (this.gameView != null) {
                this.gameView.onClosed();
            }
        }
        TableCameraManager.resetCamera();
        super.removed();
    }

    @SuppressWarnings("unchecked")
    public void onGameSync(net.minecraft.resources.ResourceLocation payloadGameId, TableGameSnapshot snapshot) {
        if (payloadGameId != null) {
            menu.setLatestSnapshot(payloadGameId, snapshot);
        }
        if (payloadGameId != null && !payloadGameId.equals(this.activeViewGameId)) {
            if (this.gameView != null) {
                this.gameView.onClosed();
            }
            this.activeViewGameId = payloadGameId;
            this.gameView = ClientGameRegistry.createView(payloadGameId);
            this.rebuildWidgets();
        }
        onSnapshotUpdated(snapshot);
    }

    @SuppressWarnings("unchecked")
    public void onSnapshotUpdated(TableGameSnapshot snapshot) {
        if (this.gameView != null) {
            this.gameView.onSnapshotUpdated(snapshot);
        }
        updateChromeAndViewStates(snapshot);
    }

    public void onGameEvent(TableGameEvent event) {
        if (this.gameView != null) {
            this.gameView.onGameEvent(event);
        }
    }

    public void onEmoteReceived(UUID senderUuid, int emoteId) {
        this.emoteController.onEmoteReceived(senderUuid, emoteId);
    }

    private boolean isLocalSeatedParticipant() {
        Minecraft mc = Minecraft.getInstance();
        return TableBlockEntity.isClientValidSeatedPlayer(mc.level, menu.getTablePos(), mc.player);
    }

    private boolean isStoodUpParticipant(@Nullable TableGameSnapshot snap, boolean seatedParticipant) {
        return snap != null
                && !snap.isLobby()
                && !snap.isFinished()
                && snap.isPausedLeaverViewer()
                && !seatedParticipant;
    }

    private boolean isTrueSpectatorInMatch(@Nullable TableGameSnapshot snap, boolean seatedParticipant) {
        return snap != null
                && !snap.isLobby()
                && snap.spectator()
                && !seatedParticipant
                && !snap.isPausedLeaverViewer();
    }

    @SuppressWarnings("unchecked")
    private void updateChromeAndViewStates(@Nullable TableGameSnapshot snap) {
        boolean musicModalOpen = musicOverlay.isModalOpen();
        boolean deckModalOpen = deckStyleOverlay.isOpen();
        boolean modalOpen = musicModalOpen || deckModalOpen;
        boolean seatedParticipant = isLocalSeatedParticipant();
        boolean allowMusic = snap != null && snap.allowMusicControls() && seatedParticipant;
        boolean allowEmotes = snap != null && snap.allowEmotes() && !modalOpen && seatedParticipant;

        boolean inLobby = snap != null && snap.isLobby();
        boolean canFocus = snap != null && !inLobby && !snap.isPaused() && !snap.isFinished() && !modalOpen;
        if (!canFocus && focusMode) {
            focusMode = false;
        }
        boolean effectiveFocus = focusMode && canFocus;
        boolean showDeckBtn = snap != null
                && !musicModalOpen
                && !snap.isPaused()
                && !snap.isFinished()
                && !effectiveFocus
                && (inLobby || !deckModalOpen);
        deckStyleOverlay.updateLayout(geometry, inLobby, showDeckBtn);

        if (snap == null || snap.isLobby()) {
            if (TableCameraManager.isTableCameraActive()) {
                TableCameraManager.resetCamera();
            }
        } else {
            TableCameraManager.ensureMatchCamera(menu.getTablePos());
        }
        boolean finished = snap != null && snap.isFinished();
        if (finished && !wasFinished) {
            TableCameraManager.resetZoomAndPan();
        }
        if ((snap == null || inLobby || finished || snap.spectator()) && LocalHand3DController.isManualHandTucked()) {
            LocalHand3DController.resetManualHandTucked();
        }
        wasFinished = finished;

        boolean showMusicDock = allowMusic && !deckModalOpen && !musicModalOpen && !effectiveFocus;
        boolean showDeckDock = !inLobby && showDeckBtn && !deckModalOpen && !effectiveFocus;
        topDock.updateState(geometry, snap, canToggleCamera(snap) && !effectiveFocus, showMusicDock, showDeckDock,
                modalOpen || effectiveFocus, musicModalOpen, deckModalOpen, seatedParticipant);

        musicOverlay.updateState(allowMusic && !deckModalOpen);
        boolean showEmote = allowEmotes && !effectiveFocus;
        if (emoteButton != null) {
            emoteButton.visible = showEmote;
            emoteButton.active = showEmote;
            emoteButton.setHighlighted(emoteController.isPickerOpen());
        }
        if (!showEmote) {
            emoteController.closePicker();
        }
        updateTakeBotButtons(snap, modalOpen, seatedParticipant);
        updateReturnToSeatButton(snap, modalOpen, seatedParticipant);
        if (gameView != null) {
            gameView.updateButtonStates(snap, modalOpen);
        }
    }

    private boolean isBottomMusicBarVisible(@Nullable TableGameSnapshot snap) {
        if (focusMode || snap == null || gameView == null || !gameView.shouldShowBottomMusicBar(snap)) {
            return false;
        }
        return snap.isLobby() || OverdeckClientConfig.isShowMatchMusicBar();
    }

    private void toggleFocusMode(@Nullable TableGameSnapshot snap) {
        if (snap == null || snap.isLobby() || snap.isPaused() || snap.isFinished()) {
            return;
        }
        focusMode = !focusMode;
        if (focusMode) {
            topDock.closeMenu();
            emoteController.closePicker();
            focusToastMessage = Component.translatable("gui.overdeck.focus.enabled",
                    ModKeyMappings.getToggleFocusHudDisplayName());
            focusToastUntilNs = System.nanoTime() + 2_400_000_000L;
        } else {
            focusToastMessage = null;
            focusToastUntilNs = 0L;
        }
        updateChromeAndViewStates(snap);
    }

    private boolean canToggleHideHand(@Nullable TableGameSnapshot snap) {
        return snap != null && !snap.isLobby() && !snap.spectator() && !snap.isPaused() && !snap.isFinished();
    }

    private void toggleHideHand(@Nullable TableGameSnapshot snap) {
        if (!canToggleHideHand(snap)) {
            return;
        }
        LocalHand3DController.toggleManualHandTucked();
    }

    private void updateTakeBotButtons(@Nullable TableGameSnapshot snap, boolean modalOpen, boolean seatedParticipant) {
        boolean trueSpec = isTrueSpectatorInMatch(snap, seatedParticipant);
        boolean showBots = snap != null
                && !modalOpen
                && trueSpec
                && !snap.isFinished();
        List<TableGameSnapshot.BotSeatOption> options = showBots ? snap.availableBotSeats() : List.of();
        Minecraft mc = Minecraft.getInstance();
        List<TableChairSlots.Slot> slots = (showBots && mc.level != null)
                ? TableChairSlots.getSlotsForTable(mc.level, menu.getTablePos())
                : List.of();

        boolean showSpecBadge = !focusMode && trueSpec;
        int specExtraOffset = showSpecBadge ? 22 : 0;
        TableBettingSnapshot betSnap = currentBettingSnapshot();
        boolean betVisible = bettingOverlay.isInMatchHudVisible(snap, betSnap, focusMode);
        int botBtnYStart = betVisible
                ? (bettingOverlay.computeInMatchPillY(this.activeViewGameId, specExtraOffset)
                        + bettingOverlay.getPillHeight() + 4)
                : (bettingOverlay.computeInMatchPillY(this.activeViewGameId, 0) + specExtraOffset);
        int botBtnH = 18;

        for (int i = 0; i < takeBotButtons.length; i++) {
            TableButton btn = takeBotButtons[i];
            if (btn == null) continue;
            if (i < options.size()) {
                TableGameSnapshot.BotSeatOption opt = options.get(i);
                takeBotSeatIndices[i] = opt.seatIndex();
                boolean hasChair = mc.level != null
                        && opt.seatIndex() >= 0 && opt.seatIndex() < slots.size()
                        && mc.level.getBlockState(TableChairSlots.slotPos(menu.getTablePos(), slots.get(opt.seatIndex())))
                                .getBlock() instanceof ChairBlock;
                btn.setPosition(8, botBtnYStart + i * (botBtnH + 3));
                btn.visible = true;
                btn.active = hasChair;
                btn.setMessage(Component.translatable("gui.overdeck.button.take_bot_seat",
                        BotNameLocalizer.localize(opt.botName())));
            } else {
                takeBotSeatIndices[i] = -1;
                btn.visible = false;
                btn.active = false;
            }
        }
    }

    private void updateReturnToSeatButton(@Nullable TableGameSnapshot snap, boolean modalOpen, boolean seatedParticipant) {
        if (returnToSeatButton == null) {
            return;
        }
        boolean show = !modalOpen && isStoodUpParticipant(snap, seatedParticipant);
        if (!show) {
            returnToSeatButton.visible = false;
            returnToSeatButton.active = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int seatIdx = snap.pausedLeaverSeatIndex();
        boolean hasChair = false;
        if (mc.level != null && seatIdx >= 0) {
            List<TableChairSlots.Slot> slots = TableChairSlots.getSlotsForTable(mc.level, menu.getTablePos());
            if (seatIdx < slots.size()) {
                hasChair = mc.level.getBlockState(TableChairSlots.slotPos(menu.getTablePos(), slots.get(seatIdx)))
                        .getBlock() instanceof ChairBlock;
            }
        }
        returnToSeatButton.setPosition(geometry.centerX - returnToSeatButton.getWidth() / 2, geometry.centerY + 4);
        returnToSeatButton.visible = true;
        returnToSeatButton.active = hasChair;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public void renderTransparentBackground(GuiGraphics graphics) {
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
    }

    @SuppressWarnings("unchecked")
    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        long now = System.nanoTime();
        emoteController.pruneFinished(now);
        TableRadioInteraction.updateFromScreenMouse(
                menu.getTablePos(), mouseX, mouseY,
                musicOverlay.isModalOpen() || deckStyleOverlay.isOpen() || emoteController.isPickerOpen());

        TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
        TableChipsInteraction.updateFromScreenMouse(
                menu.getTablePos(), mouseX, mouseY,
                musicOverlay.isModalOpen() || deckStyleOverlay.isOpen() || bettingOverlay.isPanelOpen()
                        || emoteController.isPickerOpen() || (snap != null && snap.isLobby()));
        if (snap == null) {
            graphics.drawCenteredString(this.font, Component.translatable("gui.overdeck.status.loading"),
                    geometry.centerX, geometry.centerY - 4, 0xFFE8E0C8);
            return;
        }

        updateChromeAndViewStates(snap);

        boolean allowEdgePan = (TableCameraManager.isTopDownActive()
                || (TableCameraManager.isSeatedPovActive() && LocalHand3DController.isManualHandTucked()))
                && !musicOverlay.isModalOpen()
                && !deckStyleOverlay.isOpen()
                && !bettingOverlay.isPanelOpen()
                && !topDock.isMenuOpen()
                && !emoteController.isPickerOpen()
                && snap != null
                && !snap.isLobby()
                && !snap.isPaused()
                && !snap.isFinished()
                && (gameView == null || !gameView.blocksChromeTooltips(snap))
                && !isCursorOverInteractiveHud(snap, mouseX, mouseY);
        TableCameraManager.setScreenCursorState(mouseX, mouseY, this.width, this.height, allowEdgePan);

        if (gameView != null) {
            gameView.render(graphics, this.font, snap, partialTick, mouseX, mouseY);
            if (isBottomMusicBarVisible(snap)) {
                musicOverlay.renderBottomBar(graphics, this.font, geometry, snap.allowMusicControls(), mouseX, mouseY);
            }
        }
        boolean seatedNow = isLocalSeatedParticipant();
        boolean stoodUp = isStoodUpParticipant(snap, seatedNow);
        boolean showSpecBadge = !focusMode && isTrueSpectatorInMatch(snap, seatedNow);
        if (showSpecBadge) {
            renderSpectatorBadge(graphics, bettingOverlay.computeInMatchPillY(this.activeViewGameId, 0));
        }
        boolean allowDeckBtnHover = !musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && !bettingOverlay.isPanelOpen()
                && (gameView == null || !gameView.blocksChromeTooltips(snap));
        deckStyleOverlay.renderButton(graphics, mouseX, mouseY, allowDeckBtnHover);
        bettingOverlay.renderHudAndTrigger(graphics, this.font, snap, currentBettingSnapshot(),
                this.activeViewGameId, focusMode, showSpecBadge ? 22 : 0, stoodUp, mouseX, mouseY);
        teamModal.renderLobbyTrigger(graphics, this.font, snap, currentTeamSnapshot(), mouseX, mouseY);
    }

    private void renderSpectatorBadge(GuiGraphics graphics, int sy) {
        Component specText = Component.translatable("gui.overdeck.spectator");
        int sw = this.font.width(specText) + 12;
        int sx = 8;
        int sh = 18;
        graphics.fill(sx, sy, sx + sw, sy + sh, 0xCC4A3518);
        CardRenderer.drawBorder(graphics, sx, sy, sw, sh, 1, TableGeometry.GOLD_TRIM);
        graphics.drawString(this.font, specText, sx + 6, sy + 5, 0xFFFFD875, false);
    }

    private void renderFocusToast(GuiGraphics graphics, long nowNs) {
        if (focusToastMessage == null || nowNs >= focusToastUntilNs) {
            return;
        }
        long remNs = focusToastUntilNs - nowNs;
        float alpha = remNs < 450_000_000L ? (remNs / 450_000_000.0F) : 1.0F;
        int bgA = Math.max(0, Math.min(220, Math.round(210 * alpha)));
        int txtA = Math.max(8, Math.min(255, Math.round(255 * alpha)));
        int tw = this.font.width(focusToastMessage) + 18;
        int tx = geometry.centerX - tw / 2;
        int ty = 8;
        graphics.fill(tx, ty, tx + tw, ty + 16, (bgA << 24) | 0x0C2415);
        graphics.renderOutline(tx, ty, tw, 16, (txtA << 24) | (TableGeometry.GOLD_TRIM & 0x00FFFFFF));
        graphics.drawCenteredString(this.font, focusToastMessage, geometry.centerX, ty + 4, (txtA << 24) | 0xFFF2C2);
    }

    private boolean isCursorOverInteractiveHud(TableGameSnapshot snap, double mouseX, double mouseY) {
        if (deckStyleOverlay.isMouseOverButton(mouseX, mouseY)) {
            return true;
        }
        if (bettingOverlay.isMouseOver(mouseX, mouseY, snap, currentBettingSnapshot())) {
            return true;
        }
        if (teamModal.isOpen() || teamModal.isMouseOverTrigger(mouseX, mouseY)) {
            return true;
        }
        if (topDock.isMouseOverMenuOrTrigger(mouseX, mouseY)) {
            return true;
        }
        for (GuiEventListener child : this.children()) {
            if (child instanceof AbstractWidget widget && widget.visible && widget.isMouseOver(mouseX, mouseY)) {
                return true;
            }
        }
        if (isBottomMusicBarVisible(snap)) {
            if (mouseX >= geometry.bottomMusicX && mouseX < geometry.bottomMusicX + geometry.bottomMusicW
                    && mouseY >= geometry.bottomMusicY && mouseY < geometry.bottomMusicY + geometry.bottomMusicH) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        int fbW = Math.max(1, mc.getWindow().getWidth());
        int fbH = Math.max(1, mc.getWindow().getHeight());
        double curMcScale = Math.max(1.0, mc.getWindow().getGuiScale());
        int desiredScale = OverdeckClientConfig.computeEffectiveTableScale(fbW, fbH);
        int desiredW = Math.max(1, (int) Math.ceil(fbW / (double) desiredScale));
        int desiredH = Math.max(1, (int) Math.ceil(fbH / (double) desiredScale));
        if (curMcScale != this.mcGuiScale || desiredScale != this.effectiveTableScale
                || desiredW != this.virtualWidth || desiredH != this.virtualHeight) {
            reinitializingForScale = true;
            try {
                this.rebuildWidgets();
            } finally {
                reinitializingForScale = false;
            }
        }

        int vMouseX = (int) Math.round(toVirtualCoord(mouseX));
        int vMouseY = (int) Math.round(toVirtualCoord(mouseY));
        float ratio = renderScaleRatio();
        activeScissorScaleRatio = ratio;
        graphics.pose().pushPose();
        graphics.pose().scale(ratio, ratio, 1.0F);
        try {
            topDock.syncVolume();
            super.render(graphics, vMouseX, vMouseY, partialTick);
            TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
            graphics.flush();

            renderLayeredOverlays(graphics, snap, vMouseX, vMouseY, partialTick);
            renderTooltipsIfAllowed(graphics, snap, vMouseX, vMouseY);
        } finally {
            graphics.flush();
            graphics.pose().popPose();
            activeScissorScaleRatio = 1.0F;
        }
    }

    @SuppressWarnings("unchecked")
    private void renderLayeredOverlays(GuiGraphics graphics, @Nullable TableGameSnapshot snap,
                                       int mouseX, int mouseY, float partialTick) {
        boolean musicOpen = musicOverlay.isModalOpen();
        boolean stoodUp = isStoodUpParticipant(snap, isLocalSeatedParticipant());
        if (emoteController.isPickerOpen() && !musicOpen && snap != null && !snap.isLobby()) {
            renderAtZ(graphics, 220.0F, () -> emoteController.drawPicker(graphics, geometry, mouseX, mouseY));
        }
        if (stoodUp && !musicOpen) {
            renderAtZ(graphics, 320.0F, () -> renderStoodUpPausedOverlay(graphics, mouseX, mouseY, partialTick));
        } else if (gameView != null && !musicOpen) {
            renderAtZ(graphics, 320.0F, () -> gameView.renderTopOverlays(graphics, this.font, snap, mouseX, mouseY, partialTick));
        }
        if (!musicOpen) {
            renderAtZ(graphics, 380.0F, () -> topDock.renderOverlay(graphics, mouseX, mouseY, partialTick));
        }
        if (bettingOverlay.isPanelOpen() && !musicOpen) {
            renderAtZ(graphics, 395.0F, () -> bettingOverlay.renderPanelOverlay(
                    graphics, this.font, snap, currentBettingSnapshot(), this.activeViewGameId, mouseX, mouseY));
        }
        if (teamModal.isOpen() && !musicOpen) {
            renderAtZ(graphics, 410.0F, () -> teamModal.renderModal(
                    graphics, this.font, geometry, currentTeamSnapshot(), mouseX, mouseY, partialTick));
        }
        if (deckStyleOverlay.isOpen() && !musicOpen) {
            renderAtZ(graphics, 420.0F, () -> deckStyleOverlay.renderModal(graphics, this.font, geometry, mouseX, mouseY));
        }
        if (!musicOpen) {
            long now = System.nanoTime();
            renderAtZ(graphics, 430.0F, () -> renderFocusToast(graphics, now));
        }
        if (musicOpen) {
            renderAtZ(graphics, 450.0F, () -> musicOverlay.renderModal(graphics, this.font, geometry, mouseX, mouseY, partialTick));
        }
    }

    private static void renderAtZ(GuiGraphics graphics, float zOffset, Runnable drawAction) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, zOffset);
        drawAction.run();
        graphics.flush();
        graphics.pose().popPose();
    }

    private void renderStoodUpPausedOverlay(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int panelW = 216;
        int panelH = 74;
        int px = geometry.centerX - panelW / 2;
        int py = geometry.centerY - 34;
        graphics.fill(px + 2, py + 3, px + panelW + 2, py + panelH + 3, 0x66000000);
        graphics.fillGradient(px, py, px + panelW, py + panelH, 0xEE102E1C, 0xF4081A10);
        graphics.renderOutline(px, py, panelW, panelH, TableGeometry.GOLD_TRIM);
        graphics.renderOutline(px + 1, py + 1, panelW - 2, panelH - 2, 0xFF6B5322);
        graphics.drawCenteredString(this.font,
                Component.translatable("gui.overdeck.pause.title"),
                geometry.centerX, py + 14, 0xFFFFE599);
        if (returnToSeatButton != null && returnToSeatButton.visible) {
            returnToSeatButton.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    @SuppressWarnings("unchecked")
    private void renderTooltipsIfAllowed(GuiGraphics graphics, @Nullable TableGameSnapshot snap, int mouseX, int mouseY) {
        boolean blockTooltips = musicOverlay.isModalOpen()
                || deckStyleOverlay.isOpen()
                || bettingOverlay.isPanelOpen()
                || teamModal.isOpen()
                || emoteController.isPickerOpen()
                || (gameView != null && gameView.blocksChromeTooltips(snap));
        if (blockTooltips) {
            return;
        }
        if (returnToSeatButton != null && returnToSeatButton.visible && !returnToSeatButton.active
                && returnToSeatButton.isMouseOver(mouseX, mouseY)) {
            graphics.renderTooltip(this.font,
                    Component.translatable("gui.overdeck.tooltip.need_chair_for_own_seat"), mouseX, mouseY);
            return;
        }
        for (TableButton btn : takeBotButtons) {
            if (btn != null && btn.visible && !btn.active && btn.isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(this.font,
                        Component.translatable("gui.overdeck.tooltip.need_chair_for_bot"), mouseX, mouseY);
                return;
            }
        }
        if (topDock.renderTooltips(graphics, this.font, mouseX, mouseY)) {
            return;
        }
        if (emoteButton != null && emoteButton.visible && emoteButton.isMouseOver(mouseX, mouseY)) {
            Component tip = emoteButton.getTooltipText();
            if (tip != null) {
                graphics.renderTooltip(this.font, tip, mouseX, mouseY);
            }
            return;
        }
        if (deckStyleOverlay.isMouseOverButton(mouseX, mouseY)) {
            deckStyleOverlay.renderButtonTooltip(graphics, this.font, mouseX, mouseY);
        } else if (TableChipsInteraction.getHovered(menu.getTablePos()) != null) {
            TableChipsInteraction.HoveredChips chipHover = TableChipsInteraction.getHovered(menu.getTablePos());
            if (chipHover != null) {
                Component tip;
                if (chipHover.isPot()) {
                    tip = Component.translatable("gui.overdeck.bet.tooltip_pot", chipHover.amount());
                } else {
                    TableTeamSnapshot teamSnap = currentTeamSnapshot();
                    Component ownerComp;
                    if (teamSnap != null && teamSnap.isEnabled() && chipHover.ownerUuid() != null) {
                        int teamIdx = teamSnap.teamOf(chipHover.ownerUuid());
                        int col = com.overdeck.core.team.TeamColorPalette.byIndex(
                                teamSnap.teamDef(teamIdx).colorIndex()).textArgb() & 0x00FFFFFF;
                        ownerComp = Component.literal(chipHover.ownerName()).withStyle(s -> s.withColor(col));
                    } else {
                        ownerComp = Component.literal(chipHover.ownerName());
                    }
                    tip = Component.translatable("gui.overdeck.bet.tooltip_player", ownerComp, chipHover.amount());
                }
                graphics.renderTooltip(this.font, tip, mouseX, mouseY);
            }
        } else if (gameView != null) {
            gameView.renderTooltips(graphics, this.font, snap, mouseX, mouseY);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean mouseClicked(double rawMouseX, double rawMouseY, int button) {
        double mouseX = toVirtualCoord(rawMouseX);
        double mouseY = toVirtualCoord(rawMouseY);
        TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
        if (musicOverlay.mouseClickedModal(geometry, mouseX, mouseY, button, this::setFocused)) {
            return true;
        }
        if (deckStyleOverlay.isOpen()) {
            deckStyleOverlay.mouseClicked(mouseX, mouseY, button);
            updateChromeAndViewStates(snap);
            return true;
        }
        if (teamModal.mouseClicked(mouseX, mouseY, button, snap, currentTeamSnapshot())) {
            return true;
        }
        if (bettingOverlay.mouseClicked(mouseX, mouseY, button, snap, currentBettingSnapshot())) {
            return true;
        }
        if (handleTopMenuClick(snap, mouseX, mouseY, button)) {
            return true;
        }
        boolean stoodUp = isStoodUpParticipant(snap, isLocalSeatedParticipant());
        if (stoodUp) {
            if (returnToSeatButton != null && returnToSeatButton.visible
                    && returnToSeatButton.mouseClicked(mouseX, mouseY, button)) {
                this.setFocused(returnToSeatButton);
                return true;
            }
            return true;
        }
        if (gameView != null && ((TableGameView<TableGameSnapshot>) gameView).mouseClickedModal(snap, mouseX, mouseY, button, this::setFocused)) {
            return true;
        }
        if (!emoteController.isPickerOpen() && deckStyleOverlay.mouseClicked(mouseX, mouseY, button)) {
            updateChromeAndViewStates(snap);
            return true;
        }
        for (GuiEventListener child : this.children()) {
            if (child.mouseClicked(mouseX, mouseY, button)) {
                this.setFocused(child);
                if (button == 0) {
                    this.setDragging(true);
                }
                return true;
            }
        }
        if (button == 0 && snap != null && !snap.spectator() && handleBottomChromeClick(snap, mouseX, mouseY)) {
            return true;
        }
        if (gameView != null && gameView.mouseClicked(snap, mouseX, mouseY, button)) {
            return true;
        }
        if (handleMouseShortcuts(snap, mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean handleTopMenuClick(@Nullable TableGameSnapshot snap, double mouseX, double mouseY, int button) {
        return topDock.handleMenuClick(mouseX, mouseY, button, this::setFocused, this::setDragging);
    }

    @SuppressWarnings("unchecked")
    private boolean handleBottomChromeClick(TableGameSnapshot snap, double mouseX, double mouseY) {
        if (emoteController.handlePickerClick(mouseX, mouseY, geometry,
                id -> PacketDistributor.sendToServer(new TableSendEmotePayload(menu.getTablePos(), id)))) {
            return true;
        }
        return musicOverlay.mouseClickedBottomBar(geometry, mouseX, mouseY, isBottomMusicBarVisible(snap));
    }

    @SuppressWarnings("unchecked")
    private boolean handleMouseShortcuts(@Nullable TableGameSnapshot snap, double mouseX, double mouseY, int button) {
        if (!musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && ModKeyMappings.matchesMouse(ModKeyMappings.SORT_HAND.get(), button)) {
            if (gameView != null && gameView.autoSortHand(snap)) {
                return true;
            }
        }
        if (!musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && ModKeyMappings.matchesMouse(ModKeyMappings.MANUAL_SORT_HAND.get(), button)) {
            if (LocalHand3DController.isManualHandTucked()) {
                LocalHand3DController.resetManualHandTucked();
            }
            if (gameView != null && gameView.toggleHandSortMode(snap)) {
                return true;
            }
        }
        if (!musicOverlay.isModalOpen()
                && ModKeyMappings.matchesMouse(ModKeyMappings.TOGGLE_POV.get(), button)
                && canToggleCamera(snap)) {
            toggleCameraView();
            return true;
        }
        if (!musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && ModKeyMappings.matchesMouse(ModKeyMappings.TOGGLE_HIDE_HAND.get(), button)
                && canToggleHideHand(snap)) {
            toggleHideHand(snap);
            return true;
        }
        if (ModKeyMappings.matchesMouse(ModKeyMappings.TABLE_INTERACT.get(), button)
                && !musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()) {
            TableRadioInteraction.updateFromScreenMouse(menu.getTablePos(), mouseX, mouseY, false);
            if (TableRadioInteraction.isRadioHovered(menu.getTablePos())) {
                musicOverlay.openModal();
                return true;
            }
            if (TableCameraManager.canUseTopDown(Minecraft.getInstance().player)) {
                TableCameraManager.enterFreeLook(menu.getTablePos());
            }
            Minecraft.getInstance().setScreen(null);
            return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean mouseDragged(double rawMouseX, double rawMouseY, int button, double rawDragX, double rawDragY) {
        double mouseX = toVirtualCoord(rawMouseX);
        double mouseY = toVirtualCoord(rawMouseY);
        double dragX = toVirtualCoord(rawDragX);
        double dragY = toVirtualCoord(rawDragY);
        if (teamModal.mouseDragged(mouseX, mouseY, button)) {
            return true;
        }
        if (deckStyleOverlay.isOpen()) {
            return true;
        }
        if (musicOverlay.mouseDragged(geometry, mouseX, button)) {
            return true;
        }
        if (gameView != null && gameView.mouseDragged(
                menu.getLatestSnapshotFor(this.activeViewGameId), mouseX, mouseY, button, dragX, dragY)) {
            return true;
        }
        if (this.getFocused() != null && this.isDragging() && button == 0) {
            if (this.getFocused().mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean mouseReleased(double rawMouseX, double rawMouseY, int button) {
        double mouseX = toVirtualCoord(rawMouseX);
        double mouseY = toVirtualCoord(rawMouseY);
        this.setDragging(false);
        if (teamModal.mouseReleased(mouseX, mouseY, button)) {
            return true;
        }
        if (deckStyleOverlay.isOpen()) {
            return true;
        }
        if (musicOverlay.mouseReleased(geometry, mouseX, button)) {
            return true;
        }
        if (gameView != null && gameView.mouseReleased(menu.getLatestSnapshotFor(this.activeViewGameId), mouseX, mouseY, button)) {
            return true;
        }
        if (this.getFocused() != null && this.getFocused().mouseReleased(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean mouseScrolled(double rawMouseX, double rawMouseY, double scrollX, double scrollY) {
        double mouseX = toVirtualCoord(rawMouseX);
        double mouseY = toVirtualCoord(rawMouseY);
        TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
        if (musicOverlay.isModalOpen()) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        if (deckStyleOverlay.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (gameView != null
                && ((TableGameView<TableGameSnapshot>) gameView).mouseScrolled(
                        snap, mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        if (TableCameraManager.isTopDownActive() && !emoteController.isPickerOpen()) {
            TableCameraManager.onMouseScroll(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (musicOverlay.isModalOpen()) {
                musicOverlay.closeModal();
            } else if (deckStyleOverlay.isOpen()) {
                deckStyleOverlay.close();
                updateChromeAndViewStates(menu.getLatestSnapshotFor(this.activeViewGameId));
            } else if (topDock.isMenuOpen()) {
                topDock.closeMenu();
                updateChromeAndViewStates(menu.getLatestSnapshotFor(this.activeViewGameId));
            } else if (teamModal.isOpen()) {
                teamModal.keyPressed(keyCode, scanCode, modifiers);
                return true;
            } else if (bettingOverlay.isPanelOpen()) {
                bettingOverlay.closePanel();
            } else if (emoteController.isPickerOpen()) {
                emoteController.closePicker();
            } else if (focusMode) {
                toggleFocusMode(menu.getLatestSnapshotFor(this.activeViewGameId));
            } else if (gameView != null && ((TableGameView<TableGameSnapshot>) gameView).keyPressed(
                    menu.getLatestSnapshotFor(this.activeViewGameId), keyCode, scanCode, modifiers)) {
                return true;
            }
            return true;
        }
        if (teamModal.isOpen()) {
            return teamModal.keyPressed(keyCode, scanCode, modifiers);
        }
        if (musicOverlay.handleKeyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (deckStyleOverlay.isOpen()) {
            return true;
        }
        if (!musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && ModKeyMappings.matchesKey(ModKeyMappings.SORT_HAND.get(), keyCode, scanCode)) {
            if (gameView != null && gameView.autoSortHand(menu.getLatestSnapshotFor(this.activeViewGameId))) {
                return true;
            }
        }
        if (!musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && ModKeyMappings.matchesKey(ModKeyMappings.MANUAL_SORT_HAND.get(), keyCode, scanCode)) {
            if (LocalHand3DController.isManualHandTucked()) {
                LocalHand3DController.resetManualHandTucked();
            }
            if (gameView != null && gameView.toggleHandSortMode(menu.getLatestSnapshotFor(this.activeViewGameId))) {
                return true;
            }
        }
        if (!musicOverlay.isModalOpen()
                && ModKeyMappings.matchesKey(ModKeyMappings.TOGGLE_POV.get(), keyCode, scanCode)
                && canToggleCamera(menu.getLatestSnapshotFor(this.activeViewGameId))) {
            toggleCameraView();
            return true;
        }
        if (!musicOverlay.isModalOpen()
                && !deckStyleOverlay.isOpen()
                && ModKeyMappings.matchesKey(ModKeyMappings.TOGGLE_FOCUS_HUD.get(), keyCode, scanCode)) {
            toggleFocusMode(menu.getLatestSnapshotFor(this.activeViewGameId));
            return true;
        }
        if (!musicOverlay.isModalOpen()
                && !deckStyleOverlay.isOpen()
                && !emoteController.isPickerOpen()
                && ModKeyMappings.matchesKey(ModKeyMappings.TOGGLE_HIDE_HAND.get(), keyCode, scanCode)) {
            TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
            if (canToggleHideHand(snap)) {
                toggleHideHand(snap);
                return true;
            }
        }
        if (!musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && ModKeyMappings.matchesKey(ModKeyMappings.TABLE_INTERACT.get(), keyCode, scanCode)) {
            if (TableRadioInteraction.isRadioHovered(menu.getTablePos())) {
                musicOverlay.openModal();
                return true;
            }
            if (TableCameraManager.canUseTopDown(Minecraft.getInstance().player)) {
                TableCameraManager.enterFreeLook(menu.getTablePos());
            }
            Minecraft.getInstance().setScreen(null);
            return true;
        }
        // If a text input (e.g. team name or music URL) is focused, let it consume typing keys
        if (this.getFocused() instanceof net.minecraft.client.gui.components.EditBox editBox && editBox.canConsumeInput()) {
            if (gameView != null && ((TableGameView<TableGameSnapshot>) gameView).keyPressed(
                    menu.getLatestSnapshotFor(this.activeViewGameId), keyCode, scanCode, modifiers)) {
                return true;
            }
            return editBox.keyPressed(keyCode, scanCode, modifiers) || true;
        }
        if (gameView != null && ((TableGameView<TableGameSnapshot>) gameView).keyPressed(
                menu.getLatestSnapshotFor(this.activeViewGameId), keyCode, scanCode, modifiers)) {
            return true;
        }
        // Leave Shift keys untouched; block all other non-table keys (including Inventory 'E') in both lobby and match
        if (keyCode == GLFW.GLFW_KEY_LEFT_SHIFT || keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            return false;
        }
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (teamModal.isOpen()) {
            return teamModal.charTyped(codePoint, modifiers);
        }
        if (musicOverlay.handleCharTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
