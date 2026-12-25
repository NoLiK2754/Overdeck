package com.durakmod.client;

import com.durakmod.game.Card;
import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.GameMode;
import com.durakmod.game.GamePhase;
import com.durakmod.game.YoutubeUrlValidator;
import com.durakmod.network.DurakActionPayload;
import com.durakmod.network.DurakMusicControlPayload;
import com.durakmod.registry.ModSounds;
import com.durakmod.util.FestiveSeason;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Coordinator for the circular Durak table GUI.
 * Delegates layout, animations, emotes, backdrop, HUD, and card rendering to focused subsystems:
 * {@link TableLayout}, {@link TableAnimationController}, {@link TableEmoteController},
 * {@link TableBackdropRenderer}, {@link TableHudRenderer}, and {@link TableCardsRenderer}.
 */
public final class DurakTableView {

    public interface ActionDispatcher {
        void onSimpleAction(DurakActionPayload.ActionType type);

        void onCardAction(DurakActionPayload.ActionType type, int cardId);

        void onDefendAction(int cardId, int slotIndex);

        void onInspectBluff(int slotIndex);

        void onSetMusic(String youtubeUrl);

        void onMusicControl(DurakMusicControlPayload.ControlAction action, long valueMs);
    }

    private final ActionDispatcher dispatcher;
    private final TableLayout layout = new TableLayout();
    private final TableAnimationController animController = new TableAnimationController();
    private final TableEmoteController emoteController = new TableEmoteController();
    private final TableCardsRenderer cardsRenderer = new TableCardsRenderer();

    private DurakTableButton startButton;
    private DurakTableButton modeButton;
    private DurakTableButton addBotButton;
    private DurakTableButton removeBotButton;
    private DurakTableButton bitoPassButton;
    private DurakTableButton takeButton;
    private DurakTableButton transferButton;
    private DurakTableButton continueButton;
    private DurakTableButton newGameButton;
    private DurakTableButton returnLobbyButton;
    private DurakTableButton voteReplaceBotButton;
    private DurakTableButton abortPausedButton;
    private DurakTableButton emoteButton;
    private DurakTableButton musicButton;
    private EditBox musicUrlBox;
    private DurakTableButton musicApplyButton;
    private DurakTableButton musicResetButton;
    private DurakTableButton musicCloseButton;
    private DurakTableButton musicBackButton;
    private DurakTableButton musicTogglePauseButton;
    private DurakTableButton musicForwardButton;
    private DurakVolumeSlider volumeSlider;

    private boolean musicModalOpen = false;
    private boolean musicInvalidWarning = false;
    private boolean draggingProgressModal = false;
    private boolean draggingProgressBottom = false;
    private float dragProgressRatio = 0.0F;
    private int selectedCardId = -1;

    private final List<TableLayout.CardHitBox> handHitBoxes = new ArrayList<>();
    private final List<TableLayout.SlotHitBox> slotHitBoxes = new ArrayList<>();
    private final List<TableLayout.PlayerTooltipZone> playerTooltipZones = new ArrayList<>();
    @Nullable
    private TableLayout.RectHitBox deckHitBox;

    private final Map<Integer, float[]> lastHandCardPos = new HashMap<>();
    private final Map<UUID, float[]> lastSeatPos = new HashMap<>();
    private final List<float[]> lastSlotPos = new ArrayList<>();
    @Nullable
    private ClientGameSnapshot previousSnapshot;

    public DurakTableView(ActionDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    public int getTableLeft() {
        return layout.centerX - layout.radiusX;
    }

    public int getTableTop() {
        return layout.centerY - layout.radiusY;
    }

    public int getTableWidth() {
        return layout.radiusX * 2;
    }

    public int getTableHeight() {
        return layout.radiusY * 2;
    }

    public void init(int screenWidth, int screenHeight, Font font,
                     Consumer<AbstractWidget> baseWidgetAdder,
                     Consumer<AbstractWidget> overlayWidgetAdder) {
        layout.recompute(screenWidth, screenHeight);

        this.volumeSlider = new DurakVolumeSlider(layout.sliderX, layout.sliderY, layout.sliderW, layout.sliderH);
        baseWidgetAdder.accept(this.volumeSlider);

        this.emoteButton = new DurakTableButton(
                layout.emoteBtnX, layout.emoteBtnY, layout.emoteBtnW, layout.emoteBtnH,
                Component.translatable("gui.durakmod.button.emotes"),
                b -> {
                    musicModalOpen = false;
                    emoteController.togglePicker();
                },
                DurakTableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.emoteButton);

        this.musicButton = new DurakTableButton(
                layout.musicBtnX, layout.musicBtnY, layout.musicBtnW, layout.musicBtnH,
                Component.translatable("gui.durakmod.button.music"),
                b -> toggleMusicModal(),
                DurakTableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.musicButton);

        int mpx = layout.musicModalX;
        int mpy = layout.musicModalY;

        this.musicBackButton = new DurakTableButton(
                layout.centerX - 78, mpy + 66, 46, 16,
                Component.translatable("gui.durakmod.music.back10"),
                b -> seekByDelta(-10_000L),
                DurakTableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicBackButton);

        this.musicTogglePauseButton = new DurakTableButton(
                layout.centerX - 28, mpy + 66, 56, 16,
                Component.translatable("gui.durakmod.music.pause_btn"),
                b -> dispatcher.onMusicControl(DurakMusicControlPayload.ControlAction.TOGGLE_PAUSE, DurakTableMusic.getDisplayTimeMs()),
                DurakTableButton.Style.EMERALD);
        overlayWidgetAdder.accept(this.musicTogglePauseButton);

        this.musicForwardButton = new DurakTableButton(
                layout.centerX + 32, mpy + 66, 46, 16,
                Component.translatable("gui.durakmod.music.fwd10"),
                b -> seekByDelta(10_000L),
                DurakTableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicForwardButton);

        this.musicUrlBox = new EditBox(font, mpx + 14, mpy + 90, TableLayout.MUSIC_MODAL_W - 28, 18,
                Component.translatable("gui.durakmod.music.placeholder"));
        this.musicUrlBox.setMaxLength(256);
        this.musicUrlBox.setHint(Component.translatable("gui.durakmod.music.placeholder"));
        this.musicUrlBox.setVisible(false);
        overlayWidgetAdder.accept(this.musicUrlBox);

        this.musicApplyButton = new DurakTableButton(
                mpx + 14, mpy + 118, 88, 20,
                Component.translatable("gui.durakmod.music.play"),
                b -> submitMusicUrl(),
                DurakTableButton.Style.EMERALD);
        overlayWidgetAdder.accept(this.musicApplyButton);

        this.musicResetButton = new DurakTableButton(
                mpx + 108, mpy + 118, 86, 20,
                Component.translatable("gui.durakmod.music.reset"),
                b -> {
                    musicInvalidWarning = false;
                    dispatcher.onSetMusic("");
                    musicModalOpen = false;
                    musicUrlBox.setValue("");
                    musicUrlBox.setFocused(false);
                },
                DurakTableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicResetButton);

        this.musicCloseButton = new DurakTableButton(
                mpx + 200, mpy + 118, 68, 20,
                Component.translatable("gui.durakmod.music.close"),
                b -> closeMusicModal(),
                DurakTableButton.Style.CRIMSON);
        overlayWidgetAdder.accept(this.musicCloseButton);

        // Lobby buttons
        this.removeBotButton = new DurakTableButton(
                layout.centerX - 88, layout.panelTop + 98, 86, 18,
                Component.translatable("gui.durakmod.button.remove_bot"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.REMOVE_BOT),
                DurakTableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.removeBotButton);

        this.addBotButton = new DurakTableButton(
                layout.centerX + 2, layout.panelTop + 98, 86, 18,
                Component.translatable("gui.durakmod.button.add_bot"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.ADD_BOT),
                DurakTableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.addBotButton);

        this.modeButton = new DurakTableButton(
                layout.centerX - 88, layout.panelTop + 120, 176, 18,
                Component.translatable("gui.durakmod.button.mode_podkidnoy"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.TOGGLE_MODE),
                DurakTableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.modeButton);

        this.startButton = new DurakTableButton(
                layout.centerX - 70, layout.panelTop + 142, 140, 20,
                Component.translatable("gui.durakmod.button.start_game"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.START_GAME),
                DurakTableButton.Style.EMERALD);
        baseWidgetAdder.accept(this.startButton);

        // Stylized in-match action buttons directly underneath the discard pile
        this.bitoPassButton = new DurakTableButton(
                layout.actionBtnX, layout.buttonsStartY, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.durakmod.button.bito"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.PASS_OR_BITO),
                DurakTableButton.Style.EMERALD);
        baseWidgetAdder.accept(this.bitoPassButton);

        this.takeButton = new DurakTableButton(
                layout.actionBtnX, layout.buttonsStartY + layout.actionGap, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.durakmod.button.take"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.TAKE),
                DurakTableButton.Style.CRIMSON);
        baseWidgetAdder.accept(this.takeButton);

        this.transferButton = new DurakTableButton(
                layout.actionBtnX, layout.buttonsStartY + layout.actionGap * 2, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.durakmod.button.transfer"),
                b -> {
                    if (selectedCardId >= 0) {
                        dispatcher.onCardAction(DurakActionPayload.ActionType.TRANSFER, selectedCardId);
                        selectedCardId = -1;
                    }
                },
                DurakTableButton.Style.ROYAL_BLUE);
        baseWidgetAdder.accept(this.transferButton);

        // Compact bottom finished bar so final bout cards remain fully visible in the center
        this.continueButton = new DurakTableButton(
                layout.centerX - 134, layout.finY, 86, 19,
                Component.translatable("gui.durakmod.button.continue"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.CONTINUE_SESSION),
                DurakTableButton.Style.EMERALD);
        baseWidgetAdder.accept(this.continueButton);

        this.newGameButton = new DurakTableButton(
                layout.centerX - 43, layout.finY, 86, 19,
                Component.translatable("gui.durakmod.button.new_game"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.NEW_GAME),
                DurakTableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.newGameButton);

        this.returnLobbyButton = new DurakTableButton(
                layout.centerX + 48, layout.finY, 86, 19,
                Component.translatable("gui.durakmod.button.to_lobby"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.RETURN_TO_LOBBY),
                DurakTableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.returnLobbyButton);

        // Pause / bot substitution modal buttons (rendered on top overlay layer)
        this.voteReplaceBotButton = new DurakTableButton(
                layout.centerX - 108, layout.centerY + 18, 106, 20,
                Component.translatable("gui.durakmod.button.replace_with_bot"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.VOTE_REPLACE_BOT),
                DurakTableButton.Style.EMERALD);
        overlayWidgetAdder.accept(this.voteReplaceBotButton);

        this.abortPausedButton = new DurakTableButton(
                layout.centerX + 4, layout.centerY + 18, 104, 20,
                Component.translatable("gui.durakmod.button.abort_match"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.ABORT_PAUSED),
                DurakTableButton.Style.CRIMSON);
        overlayWidgetAdder.accept(this.abortPausedButton);
    }

    public void onBluffCaught(int slotIndex, UUID blufferUuid) {
        animController.triggerBluffCaught(slotIndex);
    }

    public void onEmoteReceived(UUID senderUuid, int emoteId) {
        emoteController.onEmoteReceived(senderUuid, emoteId, animController);
    }

    public void onSnapshotUpdated(@Nullable ClientGameSnapshot next) {
        if (next != null && selectedCardId >= 0) {
            boolean stillInHand = next.myHand().stream().anyMatch(c -> c.getId() == selectedCardId);
            boolean stillDefending = next.phase() == GamePhase.DEFENDING
                    && Objects.equals(next.viewerUuid(), next.defenderUuid());
            if (!stillInHand || !stillDefending) {
                selectedCardId = -1;
            }
        }

        if (next != null && previousSnapshot != null && layout.centerX > 0) {
            animController.onSnapshotUpdated(previousSnapshot, next, layout, lastHandCardPos, lastSeatPos, lastSlotPos);
        }
        previousSnapshot = next;
        updateButtonStates(next);
    }

    public boolean isMusicModalOpen() {
        return musicModalOpen;
    }

    private void toggleMusicModal() {
        if (musicModalOpen) {
            closeMusicModal();
            return;
        }
        emoteController.closePicker();
        musicModalOpen = true;
        musicInvalidWarning = false;
        musicUrlBox.setValue(DurakTableMusic.getSyncedUrl());
        musicUrlBox.setFocused(true);
    }

    private void closeMusicModal() {
        musicModalOpen = false;
        musicInvalidWarning = false;
        if (musicUrlBox != null) {
            musicUrlBox.setFocused(false);
        }
    }

    private void submitMusicUrl() {
        String normalized = YoutubeUrlValidator.normalizeOrNull(musicUrlBox.getValue());
        if (normalized == null) {
            musicInvalidWarning = true;
            return;
        }
        musicInvalidWarning = false;
        dispatcher.onSetMusic(normalized);
        closeMusicModal();
    }

    public boolean handleKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (!musicModalOpen) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closeMusicModal();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            submitMusicUrl();
            return true;
        }
        musicInvalidWarning = false;
        musicUrlBox.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    public boolean handleCharTyped(char codePoint, int modifiers) {
        if (!musicModalOpen) {
            return false;
        }
        musicInvalidWarning = false;
        musicUrlBox.charTyped(codePoint, modifiers);
        return true;
    }

    public void updateButtonStates(@Nullable ClientGameSnapshot snap) {
        if (startButton == null) {
            return;
        }
        if (snap == null) {
            setAllButtonsVisible(false);
            return;
        }

        boolean showMusic = !snap.spectator();
        if (!showMusic && musicModalOpen) {
            closeMusicModal();
        }
        musicButton.visible = showMusic;
        musicButton.active = showMusic;

        boolean ytAvailable = YoutubeMusicPlayer.isBackendAvailable();
        boolean hasCustom = DurakTableMusic.isCustomTrackActive();
        boolean loading = DurakTableMusic.isLoadingCurrentTrack();
        boolean ready = DurakTableMusic.isTrackReady();
        boolean canSeek = ready && DurakTableMusic.canSeekCurrentTrack();
        musicUrlBox.setVisible(musicModalOpen);
        musicUrlBox.active = musicModalOpen && ytAvailable;
        musicApplyButton.visible = musicModalOpen;
        musicApplyButton.active = musicModalOpen && ytAvailable;
        musicResetButton.visible = musicModalOpen;
        musicResetButton.active = musicModalOpen;
        musicCloseButton.visible = musicModalOpen;
        musicCloseButton.active = musicModalOpen;

        musicBackButton.visible = musicModalOpen && hasCustom;
        musicBackButton.active = musicModalOpen && canSeek;
        musicTogglePauseButton.visible = musicModalOpen && hasCustom;
        musicTogglePauseButton.active = musicModalOpen && hasCustom && !loading;
        musicTogglePauseButton.setMessage(Component.translatable(
                DurakTableMusic.isSyncedPaused() ? "gui.durakmod.music.resume_btn" : "gui.durakmod.music.pause_btn"));
        musicForwardButton.visible = musicModalOpen && hasCustom;
        musicForwardButton.active = musicModalOpen && canSeek;

        if (musicModalOpen) {
            addBotButton.visible = false;
            removeBotButton.visible = false;
            modeButton.visible = false;
            startButton.visible = false;
            bitoPassButton.visible = false;
            takeButton.visible = false;
            transferButton.visible = false;
            continueButton.visible = false;
            newGameButton.visible = false;
            returnLobbyButton.visible = false;
            voteReplaceBotButton.visible = false;
            abortPausedButton.visible = false;
            emoteButton.visible = false;
            return;
        }

        boolean lobby = snap.phase() == GamePhase.LOBBY;
        boolean inMatch = snap.phase().isInMatch();
        boolean paused = snap.phase() == GamePhase.PAUSED;
        boolean finished = snap.phase() == GamePhase.FINISHED;

        addBotButton.visible = lobby;
        addBotButton.active = snap.canAddBot();

        removeBotButton.visible = lobby;
        removeBotButton.active = snap.canRemoveBot();

        modeButton.visible = lobby;
        modeButton.active = snap.canToggleMode();
        modeButton.setMessage(Component.translatable(
                snap.mode() == GameMode.PEREVODNOY
                        ? "gui.durakmod.button.mode_perevodnoy"
                        : "gui.durakmod.button.mode_podkidnoy"));

        startButton.visible = lobby;
        startButton.active = snap.canStartGame();

        bitoPassButton.visible = inMatch && !paused && !snap.spectator() && snap.phase() != GamePhase.DRAWING;
        bitoPassButton.active = snap.canBitoOrPass();
        bitoPassButton.setMessage(Component.translatable(
                snap.phase() == GamePhase.ATTACKING ? "gui.durakmod.button.bito" : "gui.durakmod.button.pass"));

        takeButton.visible = inMatch && !paused && !snap.spectator() && snap.phase() != GamePhase.DRAWING;
        takeButton.active = snap.canTake();

        boolean isDefending = snap.phase() == GamePhase.DEFENDING && Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean noDefendedCards = snap.tableSlots().stream().noneMatch(ClientGameSnapshot.TableSlotView::isDefended);
        boolean showTransfer = inMatch && !paused && !snap.spectator()
                && snap.mode() == GameMode.PEREVODNOY
                && isDefending
                && noDefendedCards
                && selectedCardId >= 0;
        transferButton.visible = showTransfer;
        transferButton.active = showTransfer;

        continueButton.visible = finished;
        continueButton.active = snap.canContinueSession();

        newGameButton.visible = finished;
        newGameButton.active = snap.canNewGame();

        returnLobbyButton.visible = finished;
        returnLobbyButton.active = snap.canReturnToLobby();

        voteReplaceBotButton.visible = paused;
        voteReplaceBotButton.active = snap.canVoteReplaceBot();

        abortPausedButton.visible = paused;
        abortPausedButton.active = snap.canAbortPausedMatch();

        boolean showEmote = (inMatch || finished) && !snap.spectator();
        emoteButton.visible = showEmote;
        emoteButton.active = showEmote;
        if (!showEmote) {
            emoteController.closePicker();
        }
    }

    private void setAllButtonsVisible(boolean visible) {
        addBotButton.visible = visible;
        removeBotButton.visible = visible;
        modeButton.visible = visible;
        startButton.visible = visible;
        bitoPassButton.visible = visible;
        takeButton.visible = visible;
        transferButton.visible = visible;
        continueButton.visible = visible;
        newGameButton.visible = visible;
        returnLobbyButton.visible = visible;
        voteReplaceBotButton.visible = visible;
        abortPausedButton.visible = visible;
        emoteButton.visible = visible;
        musicButton.visible = visible;
        if (musicUrlBox != null) musicUrlBox.setVisible(visible);
        if (musicApplyButton != null) musicApplyButton.visible = visible;
        if (musicResetButton != null) musicResetButton.visible = visible;
        if (musicCloseButton != null) musicCloseButton.visible = visible;
        if (musicBackButton != null) musicBackButton.visible = visible;
        if (musicTogglePauseButton != null) musicTogglePauseButton.visible = visible;
        if (musicForwardButton != null) musicForwardButton.visible = visible;
    }

    public void render(GuiGraphics graphics, Font font, @Nullable ClientGameSnapshot snap, float partialTick, int mouseX, int mouseY) {
        long now = System.nanoTime();
        animController.pruneFinishedFlights(now);
        emoteController.pruneFinished(now);

        boolean festive = FestiveSeason.isNewYearSeason();
        if (festive) {
            TableBackdropRenderer.drawFestiveSnowflakes(graphics, layout, now);
        }

        TableBackdropRenderer.drawRoundTableFrame(graphics, layout, festive, now);

        if (snap == null) {
            graphics.drawCenteredString(font, Component.translatable("gui.durakmod.status.loading"),
                    layout.centerX, layout.centerY - 4, 0xFFE8E0C8);
            return;
        }

        updateButtonStates(snap);
        TableBackdropRenderer.drawTopHeaderAndTurnBar(graphics, font, layout, snap, now);

        playerTooltipZones.clear();
        if (snap.phase() == GamePhase.LOBBY) {
            TableHudRenderer.drawLobbyPanel(graphics, font, layout, snap);
        } else {
            TableHudRenderer.drawCircularOpponents(graphics, font, layout, snap, now, lastSeatPos, playerTooltipZones);
            deckHitBox = cardsRenderer.drawDeckAndDiscard(graphics, font, layout, snap, mouseX, mouseY, now);
            cardsRenderer.drawCenterPlayfield(
                    graphics, layout, animController, snap, selectedCardId, mouseX, mouseY, now, slotHitBoxes, lastSlotPos);
            if (snap.phase() != GamePhase.FINISHED) {
                cardsRenderer.drawPlayerHand(
                        graphics, font, layout, animController, snap, selectedCardId, mouseX, mouseY, now, handHitBoxes, lastHandCardPos);
            } else {
                handHitBoxes.clear();
            }
            TableHudRenderer.drawViewerSessionPlaque(graphics, font, layout, snap, playerTooltipZones);
            animController.renderActiveFlights(graphics, now);
            emoteController.renderActiveEmotes(graphics, snap, layout, lastSeatPos, now);
            if (snap.phase() == GamePhase.FINISHED) {
                graphics.flush();
                TableHudRenderer.drawFinishedOverlay(graphics, font, layout, snap);
                graphics.flush();
            }
        }
        if (DurakTableMusic.isCustomTrackActive() && snap.phase() != GamePhase.FINISHED && !musicModalOpen) {
            TableHudRenderer.drawBottomMusicBar(
                    graphics, font, layout,
                    draggingProgressBottom ? dragProgressRatio : null,
                    !snap.spectator(),
                    mouseX, mouseY);
        }
    }

    /**
     * Renders all floating popups and modals strictly AFTER base widgets so nothing can overlap them.
     * Z-order (bottom -> top): Emote picker (220) < Pause modal (320) < Music modal (450).
     */
    public void renderTopOverlays(GuiGraphics graphics,
                                  Font font,
                                  @Nullable ClientGameSnapshot snap,
                                  int mouseX,
                                  int mouseY,
                                  float partialTick) {
        graphics.flush();

        // Layer 1: Emote picker popup
        if (emoteController.isPickerOpen() && !musicModalOpen && snap != null && snap.phase() != GamePhase.LOBBY) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 220.0F);
            emoteController.drawPicker(graphics, layout, mouseX, mouseY);
            graphics.flush();
            graphics.pose().popPose();
        }

        // Layer 2: Pause / bot substitution modal + its buttons
        if (snap != null && snap.phase() == GamePhase.PAUSED && !musicModalOpen) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 320.0F);
            TableHudRenderer.drawPausedOverlay(graphics, font, layout, snap);
            graphics.flush();
            if (voteReplaceBotButton != null && voteReplaceBotButton.visible) {
                voteReplaceBotButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (abortPausedButton != null && abortPausedButton.visible) {
                abortPausedButton.render(graphics, mouseX, mouseY, partialTick);
            }
            graphics.flush();
            graphics.pose().popPose();
        }

        // Layer 3 (absolute highest): YouTube music selection modal + its controls
        if (musicModalOpen) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 450.0F);
            TableHudRenderer.drawMusicModal(
                    graphics, font, layout, musicInvalidWarning,
                    draggingProgressModal ? dragProgressRatio : null,
                    mouseX, mouseY);
            graphics.flush();
            if (musicBackButton != null && musicBackButton.visible) {
                musicBackButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (musicTogglePauseButton != null && musicTogglePauseButton.visible) {
                musicTogglePauseButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (musicForwardButton != null && musicForwardButton.visible) {
                musicForwardButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (musicUrlBox != null && musicUrlBox.visible) {
                musicUrlBox.render(graphics, mouseX, mouseY, partialTick);
            }
            if (musicApplyButton != null && musicApplyButton.visible) {
                musicApplyButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (musicResetButton != null && musicResetButton.visible) {
                musicResetButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (musicCloseButton != null && musicCloseButton.visible) {
                musicCloseButton.render(graphics, mouseX, mouseY, partialTick);
            }
            graphics.flush();
            graphics.pose().popPose();
        }
    }

    public boolean mouseClickedModal(@Nullable ClientGameSnapshot snap,
                                     double mouseX,
                                     double mouseY,
                                     int button,
                                     Consumer<GuiEventListener> focusSetter) {
        if (musicModalOpen) {
            if (button == 0 && DurakTableMusic.isTrackReady() && DurakTableMusic.canSeekCurrentTrack()
                    && mouseX >= layout.modalBarX - 2 && mouseX < layout.modalBarX + layout.modalBarW + 2
                    && mouseY >= layout.modalBarY - 3 && mouseY < layout.modalBarY + layout.modalBarH + 3) {
                focusSetter.accept(null);
                draggingProgressModal = true;
                dragProgressRatio = computeBarRatio(mouseX, layout.modalBarX, layout.modalBarW);
                return true;
            }
            if (musicBackButton != null && musicBackButton.visible && musicBackButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(musicBackButton);
                return true;
            }
            if (musicTogglePauseButton != null && musicTogglePauseButton.visible && musicTogglePauseButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(musicTogglePauseButton);
                return true;
            }
            if (musicForwardButton != null && musicForwardButton.visible && musicForwardButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(musicForwardButton);
                return true;
            }
            if (musicUrlBox != null && musicUrlBox.visible && musicUrlBox.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(musicUrlBox);
                return true;
            }
            if (musicApplyButton != null && musicApplyButton.visible && musicApplyButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(musicApplyButton);
                return true;
            }
            if (musicResetButton != null && musicResetButton.visible && musicResetButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(musicResetButton);
                return true;
            }
            if (musicCloseButton != null && musicCloseButton.visible && musicCloseButton.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(musicCloseButton);
                return true;
            }
            boolean inside = mouseX >= layout.musicModalX && mouseX < layout.musicModalX + TableLayout.MUSIC_MODAL_W
                    && mouseY >= layout.musicModalY && mouseY < layout.musicModalY + TableLayout.MUSIC_MODAL_H;
            if (!inside && button == 0) {
                closeMusicModal();
            }
            return true;
        }

        if (snap != null && snap.phase() == GamePhase.PAUSED) {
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

    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable ClientGameSnapshot snap, int mouseX, int mouseY) {
        if (musicModalOpen || emoteController.isPickerOpen() || (snap != null && snap.phase() == GamePhase.PAUSED)) {
            return;
        }
        TableHudRenderer.renderTooltips(graphics, font, snap, playerTooltipZones, false, mouseX, mouseY);
    }

    public boolean mouseClicked(@Nullable ClientGameSnapshot snap, double mouseX, double mouseY, int button) {
        if (button != 0 || snap == null || snap.spectator()) {
            return false;
        }

        if (musicModalOpen) {
            boolean inside = mouseX >= layout.musicModalX && mouseX < layout.musicModalX + TableLayout.MUSIC_MODAL_W
                    && mouseY >= layout.musicModalY && mouseY < layout.musicModalY + TableLayout.MUSIC_MODAL_H;
            if (!inside) {
                closeMusicModal();
            }
            return true;
        }

        if (emoteController.handlePickerClick(mouseX, mouseY, layout,
                id -> dispatcher.onCardAction(DurakActionPayload.ActionType.SEND_EMOTE, id))) {
            return true;
        }

        // Bottom mini-player bar interactions (visible when custom track active & not FINISHED)
        if (DurakTableMusic.isCustomTrackActive() && snap.phase() != GamePhase.FINISHED && !musicModalOpen) {
            boolean loading = DurakTableMusic.isLoadingCurrentTrack();
            boolean canSeek = DurakTableMusic.isTrackReady() && DurakTableMusic.canSeekCurrentTrack();
            if (canSeek && layout.bottomBackBtn.contains(mouseX, mouseY)) {
                seekByDelta(-10_000L);
                return true;
            }
            if (!loading && layout.bottomPlayBtn.contains(mouseX, mouseY)) {
                dispatcher.onMusicControl(DurakMusicControlPayload.ControlAction.TOGGLE_PAUSE, DurakTableMusic.getDisplayTimeMs());
                return true;
            }
            if (canSeek && layout.bottomFwdBtn.contains(mouseX, mouseY)) {
                seekByDelta(10_000L);
                return true;
            }
            if (canSeek
                    && mouseX >= layout.bottomBarX - 2 && mouseX < layout.bottomBarX + layout.bottomBarW + 2
                    && mouseY >= layout.bottomBarY - 3 && mouseY < layout.bottomBarY + layout.bottomBarH + 3) {
                draggingProgressBottom = true;
                dragProgressRatio = computeBarRatio(mouseX, layout.bottomBarX, layout.bottomBarW);
                return true;
            }
        }

        if (!snap.phase().isInMatch() || snap.phase() == GamePhase.PAUSED) {
            return false;
        }

        if (snap.canDrawFromDeck() && deckHitBox != null && deckHitBox.contains(mouseX, mouseY)) {
            dispatcher.onSimpleAction(DurakActionPayload.ActionType.DRAW_CARD);
            return true;
        }

        if (snap.phase() == GamePhase.DRAWING) {
            return false;
        }

        for (int i = handHitBoxes.size() - 1; i >= 0; i--) {
            TableLayout.CardHitBox hb = handHitBoxes.get(i);
            if (hb.contains(mouseX, mouseY)) {
                handleHandCardClick(snap, hb.card());
                return true;
            }
        }

        // Defended slot LMB click by the main attacker checks for a bluff ("Ложное покрытие")
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean isMainAttacker = Objects.equals(snap.viewerUuid(), snap.mainAttackerUuid());
        if (isMainAttacker) {
            for (TableLayout.SlotHitBox sb : slotHitBoxes) {
                if (sb.defended() && sb.contains(mouseX, mouseY)) {
                    dispatcher.onInspectBluff(sb.slotIndex());
                    return true;
                }
            }
        }

        if (selectedCardId >= 0 && snap.phase() == GamePhase.DEFENDING && isDefender) {
            for (TableLayout.SlotHitBox sb : slotHitBoxes) {
                if (!sb.defended() && sb.contains(mouseX, mouseY)) {
                    dispatcher.onDefendAction(selectedCardId, sb.slotIndex());
                    selectedCardId = -1;
                    updateButtonStates(snap);
                    return true;
                }
            }
        }

        if (selectedCardId != -1) {
            selectedCardId = -1;
            updateButtonStates(snap);
            return true;
        }
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        if (draggingProgressModal) {
            dragProgressRatio = computeBarRatio(mouseX, layout.modalBarX, layout.modalBarW);
            return true;
        }
        if (draggingProgressBottom) {
            dragProgressRatio = computeBarRatio(mouseX, layout.bottomBarX, layout.bottomBarW);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(@Nullable ClientGameSnapshot snap, double mouseX, double mouseY, int button) {
        if (button == 0 && (draggingProgressModal || draggingProgressBottom)) {
            boolean wasModal = draggingProgressModal;
            draggingProgressModal = false;
            draggingProgressBottom = false;
            long duration = DurakTableMusic.getDisplayDurationMs();
            if (duration > 0L) {
                float r = wasModal
                        ? computeBarRatio(mouseX, layout.modalBarX, layout.modalBarW)
                        : computeBarRatio(mouseX, layout.bottomBarX, layout.bottomBarW);
                long targetMs = Math.round(r * duration);
                dispatcher.onMusicControl(DurakMusicControlPayload.ControlAction.SEEK, targetMs);
            }
            return true;
        }
        if (button != 0 || snap == null || snap.spectator()) {
            return false;
        }
        if (selectedCardId >= 0 && snap.phase() == GamePhase.DEFENDING
                && Objects.equals(snap.viewerUuid(), snap.defenderUuid())) {
            for (TableLayout.SlotHitBox sb : slotHitBoxes) {
                if (!sb.defended() && sb.contains(mouseX, mouseY)) {
                    dispatcher.onDefendAction(selectedCardId, sb.slotIndex());
                    selectedCardId = -1;
                    updateButtonStates(snap);
                    return true;
                }
            }
        }
        return false;
    }

    private void handleHandCardClick(ClientGameSnapshot snap, Card card) {
        int cardId = card.getId();
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());

        if (snap.phase() == GamePhase.DEFENDING && isDefender) {
            int undefendedCount = 0;
            int singleUndefendedIdx = -1;
            for (int i = 0; i < snap.tableSlots().size(); i++) {
                if (!snap.tableSlots().get(i).isDefended()) {
                    undefendedCount++;
                    singleUndefendedIdx = i;
                }
            }

            if (selectedCardId == cardId) {
                if (undefendedCount == 1) {
                    dispatcher.onDefendAction(cardId, singleUndefendedIdx);
                }
                selectedCardId = -1;
            } else {
                selectedCardId = cardId;
                animController.playSfx(ModSounds.CARD_SELECT.get(), 1.0F, 0.75F);
            }
            updateButtonStates(snap);
            return;
        }

        if (!isDefender && (snap.phase() == GamePhase.ATTACKING
                || snap.phase() == GamePhase.DEFENDING
                || snap.phase() == GamePhase.TAKING_THROW_IN)) {
            dispatcher.onCardAction(DurakActionPayload.ActionType.ATTACK, cardId);
            selectedCardId = -1;
        }
    }

    private void seekByDelta(long deltaMs) {
        if (!DurakTableMusic.isTrackReady() || !DurakTableMusic.canSeekCurrentTrack()) {
            return;
        }
        long dur = DurakTableMusic.getDisplayDurationMs();
        long target = DurakTableMusic.getDisplayTimeMs() + deltaMs;
        if (dur > 0L) {
            target = Math.max(0L, Math.min(Math.max(0L, dur - 250L), target));
        } else {
            target = Math.max(0L, target);
        }
        dispatcher.onMusicControl(DurakMusicControlPayload.ControlAction.SEEK, target);
    }

    private static float computeBarRatio(double mouseX, int barX, int barW) {
        if (barW <= 0) return 0.0F;
        return (float) Math.max(0.0, Math.min(1.0, (mouseX - barX) / (double) barW));
    }
}
