package com.overdeck.core.client;

import com.overdeck.core.table.blockentity.TableBlockEntity;

import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.camera.TableRadioInteraction;
import com.overdeck.core.client.render.TableBackdropRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.TableButton;
import com.overdeck.core.client.ui.TableDeckStyleOverlay;
import com.overdeck.core.client.ui.TableEmoteController;
import com.overdeck.core.client.ui.TableMusicOverlay;
import com.overdeck.core.client.ui.TableVolumeSlider;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.network.payload.TableActionPayload;
import com.overdeck.core.network.payload.TableMusicControlPayload;
import com.overdeck.core.network.payload.TableRequestSyncPayload;
import com.overdeck.core.network.payload.TableSelectGamePayload;
import com.overdeck.core.network.payload.TableSendEmotePayload;
import com.overdeck.core.network.payload.TableSetMusicPayload;
import com.overdeck.core.network.payload.TableTakeBotSeatPayload;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.table.menu.TableMenu;
import com.overdeck.core.util.FestiveSeason;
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
    @SuppressWarnings("rawtypes")
    @Nullable
    private TableGameView gameView;
    private net.minecraft.resources.ResourceLocation activeViewGameId;

    private TableButton cameraButton;
    private TableVolumeSlider volumeSlider;
    private TableButton emoteButton;
    private TableButton menuButton;
    private TableButton menuToLobbyButton;
    private TableButton menuNewGameButton;
    private final TableButton[] takeBotButtons = new TableButton[5];
    private final int[] takeBotSeatIndices = new int[]{-1, -1, -1, -1, -1};
    private boolean topMenuOpen = false;
    private boolean wasFinished = false;

    public TableScreen(TableMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.musicOverlay = new TableMusicOverlay(
                url -> PacketDistributor.sendToServer(new TableSetMusicPayload(menu.getTablePos(), url)),
                (action, val) -> PacketDistributor.sendToServer(
                        new TableMusicControlPayload(menu.getTablePos(), action, val)),
                this::onOpeningMusicModal
        );
        this.deckStyleOverlay = new TableDeckStyleOverlay(this::onOpeningDeckStyleOverlay);
        this.activeViewGameId = menu.getGameId();
        this.gameView = ClientGameRegistry.createView(this.activeViewGameId);
    }

    private void onOpeningMusicModal() {
        emoteController.closePicker();
        deckStyleOverlay.close();
    }

    private void onOpeningDeckStyleOverlay() {
        emoteController.closePicker();
        topMenuOpen = false;
        musicOverlay.closeModal();
    }

    public List<Rect2i> getDeckStyleExtraAreas() {
        return deckStyleOverlay.getExtraAreas();
    }

    @Override
    protected void init() {
        super.init();
        this.imageWidth = this.width;
        this.imageHeight = this.height;
        this.leftPos = 0;
        this.topPos = 0;

        geometry.recompute(this.width, this.height);
        initChromeWidgets();
        initTakeBotButtons();
        this.musicOverlay.init(geometry, this.font, this::addRenderableWidget, this::addWidget);
        initGameView();

        TableGameSnapshot initialSnap = menu.getLatestSnapshotFor(this.activeViewGameId);
        TableCameraManager.onTableScreenOpened(menu.getTablePos(), initialSnap != null && !initialSnap.isLobby());
        updateChromeAndViewStates(initialSnap);
        PacketDistributor.sendToServer(new TableRequestSyncPayload(menu.getTablePos()));
        TableMusicManager.ensurePlaying();
    }

    private void initChromeWidgets() {
        this.cameraButton = new TableButton(
                geometry.cameraBtnX, geometry.cameraBtnY, geometry.cameraBtnW, geometry.cameraBtnH,
                getCameraButtonLabel(),
                b -> toggleCameraView(),
                TableButton.Style.WOOD_GOLD);
        this.addRenderableWidget(this.cameraButton);

        this.volumeSlider = new TableVolumeSlider(
                menu.getTablePos(), geometry.sliderX, geometry.sliderY, geometry.sliderW, geometry.sliderH);
        this.addRenderableWidget(this.volumeSlider);

        int smX = geometry.sliderX;
        int smY = geometry.sliderY + geometry.sliderH + 4;
        int smW = geometry.sliderW;
        int smH = 15;
        this.menuButton = new TableButton(
                smX, smY, smW, smH,
                Component.translatable("gui.overdeck.button.solo_menu"),
                b -> {
                    topMenuOpen = !topMenuOpen;
                    updateChromeAndViewStates(menu.getLatestSnapshotFor(this.activeViewGameId));
                },
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.menuButton);

        this.menuToLobbyButton = new TableButton(
                smX, smY + smH + 2, smW, smH,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> {
                    topMenuOpen = false;
                    if (gameView != null) {
                        gameView.onMenuReturnToLobby();
                    }
                    updateChromeAndViewStates(menu.getLatestSnapshotFor(this.activeViewGameId));
                },
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.menuToLobbyButton);

        this.menuNewGameButton = new TableButton(
                smX, smY + (smH + 2) * 2, smW, smH,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> {
                    topMenuOpen = false;
                    if (gameView != null) {
                        gameView.onMenuNewGame();
                    }
                    updateChromeAndViewStates(menu.getLatestSnapshotFor(this.activeViewGameId));
                },
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.menuNewGameButton);

        this.emoteButton = new TableButton(
                geometry.emoteBtnX, geometry.emoteBtnY, geometry.emoteBtnW, geometry.emoteBtnH,
                Component.translatable("gui.overdeck.button.emotes"),
                b -> {
                    musicOverlay.closeModal();
                    deckStyleOverlay.close();
                    emoteController.togglePicker();
                },
                TableButton.Style.WOOD_GOLD);
        this.addRenderableWidget(this.emoteButton);
    }

    private void initTakeBotButtons() {
        int botBtnX = 8;
        int botBtnYStart = geometry.cameraBtnY + geometry.cameraBtnH + 22;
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
        updateCameraButtonState(snap);
    }

    private Component getCameraButtonLabel() {
        return Component.translatable(
                TableCameraManager.isTopDownActive()
                        ? "gui.overdeck.button.camera_chair"
                        : "gui.overdeck.button.camera_top",
                ModKeyMappings.getTogglePovDisplayName());
    }

    private void updateCameraButtonState(@Nullable TableGameSnapshot snap) {
        if (cameraButton == null) {
            return;
        }
        boolean show = canToggleCamera(snap) && !musicOverlay.isModalOpen() && !deckStyleOverlay.isOpen();
        cameraButton.visible = show;
        cameraButton.active = show;
        if (show) {
            cameraButton.setMessage(getCameraButtonLabel());
        }
    }

    @Override
    public void onClose() {
        TableCameraManager.cancelFreeLook();
        TableCameraManager.resetCamera();
        super.onClose();
    }

    @Override
    public void removed() {
        TableRadioInteraction.clear();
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

    @SuppressWarnings("unchecked")
    private void updateChromeAndViewStates(@Nullable TableGameSnapshot snap) {
        boolean musicModalOpen = musicOverlay.isModalOpen();
        boolean deckModalOpen = deckStyleOverlay.isOpen();
        boolean modalOpen = musicModalOpen || deckModalOpen;
        boolean seatedParticipant = isLocalSeatedParticipant();
        boolean allowMusic = snap != null && snap.allowMusicControls() && seatedParticipant;
        boolean allowEmotes = snap != null && snap.allowEmotes() && !modalOpen && seatedParticipant;

        boolean inLobby = snap != null && snap.isLobby();
        boolean showDeckBtn = snap != null
                && !musicModalOpen
                && !snap.isPaused()
                && !snap.isFinished()
                && (inLobby || !deckModalOpen);
        deckStyleOverlay.updateLayout(geometry, inLobby, showDeckBtn);

        if (snap == null || snap.isLobby()) {
            if (TableCameraManager.isTopDownActive()) {
                TableCameraManager.resetCamera();
            }
        }
        boolean finished = snap != null && snap.isFinished();
        if (finished && !wasFinished) {
            TableCameraManager.resetZoomAndPan();
        }
        wasFinished = finished;

        updateCameraButtonState(snap);
        boolean showMenu = snap != null && !snap.isLobby() && !modalOpen && seatedParticipant;
        if (menuButton != null) {
            menuButton.visible = showMenu;
            menuButton.active = showMenu;
        }
        if (!showMenu) {
            topMenuOpen = false;
        }
        boolean showMenuItems = showMenu && topMenuOpen;
        if (menuToLobbyButton != null) {
            menuToLobbyButton.visible = showMenuItems;
            menuToLobbyButton.active = showMenuItems;
        }
        if (menuNewGameButton != null) {
            menuNewGameButton.visible = showMenuItems;
            menuNewGameButton.active = showMenuItems;
        }
        musicOverlay.updateState(allowMusic && !deckModalOpen);
        if (emoteButton != null) {
            emoteButton.visible = allowEmotes;
            emoteButton.active = allowEmotes;
        }
        if (!allowEmotes) {
            emoteController.closePicker();
        }
        updateTakeBotButtons(snap, modalOpen, seatedParticipant);
        if (gameView != null) {
            gameView.updateButtonStates(snap, modalOpen);
        }
    }

    private void updateTakeBotButtons(@Nullable TableGameSnapshot snap, boolean modalOpen, boolean seatedParticipant) {
        boolean showBots = snap != null
                && !modalOpen
                && snap.spectator()
                && !seatedParticipant
                && !snap.isLobby()
                && !snap.isFinished();
        List<TableGameSnapshot.BotSeatOption> options = showBots ? snap.availableBotSeats() : List.of();
        Minecraft mc = Minecraft.getInstance();
        List<TableChairSlots.Slot> slots = (showBots && mc.level != null)
                ? TableChairSlots.getSlotsForTable(mc.level, menu.getTablePos())
                : List.of();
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
                btn.visible = true;
                btn.active = hasChair;
                btn.setMessage(Component.translatable("gui.overdeck.button.take_bot_seat", opt.botName()));
            } else {
                takeBotSeatIndices[i] = -1;
                btn.visible = false;
                btn.active = false;
            }
        }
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

        boolean festive = FestiveSeason.isNewYearSeason();

        TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
        if (snap == null) {
            graphics.drawCenteredString(this.font, Component.translatable("gui.overdeck.status.loading"),
                    geometry.centerX, geometry.centerY - 4, 0xFFE8E0C8);
            return;
        }

        updateChromeAndViewStates(snap);

        boolean allowEdgePan = TableCameraManager.isTopDownActive()
                && !musicOverlay.isModalOpen()
                && !deckStyleOverlay.isOpen()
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
            if (gameView.shouldShowBottomMusicBar(snap)) {
                musicOverlay.renderBottomBar(graphics, this.font, geometry, snap.allowMusicControls(), mouseX, mouseY);
            }
        }
        boolean allowDeckBtnHover = !musicOverlay.isModalOpen()
                && !emoteController.isPickerOpen()
                && (gameView == null || !gameView.blocksChromeTooltips(snap));
        deckStyleOverlay.renderButton(graphics, mouseX, mouseY, allowDeckBtnHover);
    }

    private boolean isCursorOverInteractiveHud(TableGameSnapshot snap, double mouseX, double mouseY) {
        if (deckStyleOverlay.isMouseOverButton(mouseX, mouseY)) {
            return true;
        }
        for (GuiEventListener child : this.children()) {
            if (child instanceof AbstractWidget widget && widget.visible && widget.isMouseOver(mouseX, mouseY)) {
                return true;
            }
        }
        if (gameView != null && gameView.shouldShowBottomMusicBar(snap)) {
            if (mouseX >= geometry.bottomMusicX && mouseX < geometry.bottomMusicX + geometry.bottomMusicW
                    && mouseY >= geometry.bottomMusicY && mouseY < geometry.bottomMusicY + geometry.bottomMusicH) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (volumeSlider != null) {
            volumeSlider.syncFromManager();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
        graphics.flush();

        renderLayeredOverlays(graphics, snap, mouseX, mouseY, partialTick);
        renderTooltipsIfAllowed(graphics, snap, mouseX, mouseY);
    }

    @SuppressWarnings("unchecked")
    private void renderLayeredOverlays(GuiGraphics graphics, @Nullable TableGameSnapshot snap,
                                       int mouseX, int mouseY, float partialTick) {
        boolean musicOpen = musicOverlay.isModalOpen();
        if (emoteController.isPickerOpen() && !musicOpen && snap != null && !snap.isLobby()) {
            renderAtZ(graphics, 220.0F, () -> emoteController.drawPicker(graphics, geometry, mouseX, mouseY));
        }
        if (gameView != null && !musicOpen) {
            renderAtZ(graphics, 320.0F, () -> gameView.renderTopOverlays(graphics, this.font, snap, mouseX, mouseY, partialTick));
        }
        if (!musicOpen && menuButton != null && menuButton.visible) {
            renderAtZ(graphics, 380.0F, () -> {
                menuButton.render(graphics, mouseX, mouseY, partialTick);
                if (menuToLobbyButton != null && menuToLobbyButton.visible) {
                    menuToLobbyButton.render(graphics, mouseX, mouseY, partialTick);
                }
                if (menuNewGameButton != null && menuNewGameButton.visible) {
                    menuNewGameButton.render(graphics, mouseX, mouseY, partialTick);
                }
            });
        }
        if (deckStyleOverlay.isOpen() && !musicOpen) {
            renderAtZ(graphics, 420.0F, () -> deckStyleOverlay.renderModal(graphics, this.font, geometry, mouseX, mouseY));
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

    @SuppressWarnings("unchecked")
    private void renderTooltipsIfAllowed(GuiGraphics graphics, @Nullable TableGameSnapshot snap, int mouseX, int mouseY) {
        boolean blockTooltips = musicOverlay.isModalOpen()
                || deckStyleOverlay.isOpen()
                || emoteController.isPickerOpen()
                || (gameView != null && gameView.blocksChromeTooltips(snap));
        if (blockTooltips) {
            return;
        }
        for (TableButton btn : takeBotButtons) {
            if (btn != null && btn.visible && !btn.active && btn.isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(this.font,
                        Component.translatable("gui.overdeck.tooltip.need_chair_for_bot"), mouseX, mouseY);
                return;
            }
        }
        if (deckStyleOverlay.isMouseOverButton(mouseX, mouseY)) {
            deckStyleOverlay.renderButtonTooltip(graphics, this.font, mouseX, mouseY);
        } else if (gameView != null) {
            gameView.renderTooltips(graphics, this.font, snap, mouseX, mouseY);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        TableGameSnapshot snap = menu.getLatestSnapshotFor(this.activeViewGameId);
        if (musicOverlay.mouseClickedModal(geometry, mouseX, mouseY, button, this::setFocused)) {
            return true;
        }
        if (deckStyleOverlay.isOpen()) {
            deckStyleOverlay.mouseClicked(mouseX, mouseY, button);
            updateChromeAndViewStates(snap);
            return true;
        }
        if (handleTopMenuClick(snap, mouseX, mouseY, button)) {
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
        TableButton[] menuButtons = {menuButton, menuToLobbyButton, menuNewGameButton};
        for (TableButton btn : menuButtons) {
            if (btn != null && btn.visible && btn.mouseClicked(mouseX, mouseY, button)) {
                this.setFocused(btn);
                return true;
            }
        }
        if (topMenuOpen) {
            topMenuOpen = false;
            updateChromeAndViewStates(snap);
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private boolean handleBottomChromeClick(TableGameSnapshot snap, double mouseX, double mouseY) {
        if (emoteController.handlePickerClick(mouseX, mouseY, geometry,
                id -> PacketDistributor.sendToServer(new TableSendEmotePayload(menu.getTablePos(), id)))) {
            return true;
        }
        boolean showBar = gameView != null && gameView.shouldShowBottomMusicBar(snap);
        return musicOverlay.mouseClickedBottomBar(geometry, mouseX, mouseY, showBar);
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
                && ModKeyMappings.matchesMouse(ModKeyMappings.TOGGLE_POV.get(), button)
                && canToggleCamera(snap)) {
            toggleCameraView();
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
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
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
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.setDragging(false);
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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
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
            } else if (topMenuOpen) {
                topMenuOpen = false;
                updateChromeAndViewStates(menu.getLatestSnapshotFor(this.activeViewGameId));
            } else if (emoteController.isPickerOpen()) {
                emoteController.closePicker();
            } else if (gameView != null && ((TableGameView<TableGameSnapshot>) gameView).keyPressed(
                    menu.getLatestSnapshotFor(this.activeViewGameId), keyCode, scanCode, modifiers)) {
                return true;
            }
            return true;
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
                && ModKeyMappings.matchesKey(ModKeyMappings.TOGGLE_POV.get(), keyCode, scanCode)
                && canToggleCamera(menu.getLatestSnapshotFor(this.activeViewGameId))) {
            toggleCameraView();
            return true;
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
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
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
