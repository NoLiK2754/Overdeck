package com.overdeck.core.client.ui;

import com.overdeck.core.client.audio.RadioBackendState;
import com.overdeck.core.client.audio.TableMusicManager;
import com.overdeck.core.client.audio.YoutubeMusicPlayer;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.RadioAudioBackend;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.overdeck.core.network.payload.RadioSetBackendPayload;
import com.overdeck.core.network.payload.TableMusicControlPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Shared synchronized tabletop music UI overlay (button, emerald-and-gold vinyl radio deck modal
 * with floating backend dropdown and inline volume slider, plus bottom mini-player bar).
 */
public final class TableMusicOverlay {
    private final Consumer<String> onSetMusic;
    private final BiConsumer<TableMusicControlPayload.ControlAction, Long> onMusicControl;
    private final Runnable onOpeningModal;

    private TableButton musicButton;
    private EditBox musicUrlBox;
    private TableButton musicApplyButton;
    private TableButton musicStopButton;
    private TableButton musicResetButton;
    private TableButton musicBackButton;
    private TableButton musicTogglePauseButton;
    private TableButton musicForwardButton;

    private TableGeometry.RectHitBox backendPillBox;
    private TableGeometry.RectHitBox[] backendDropdownItems;
    private TableGeometry.RectHitBox urlFrameBox;
    private TableGeometry.RectHitBox urlClearBox;
    private TableGeometry.RectHitBox speakerBox;
    private int volTrackX;
    private int volTrackY;
    private int volTrackW;
    private int volTrackH;

    private boolean modalOpen = false;
    private boolean backendDropdownOpen = false;
    private boolean invalidWarning = false;
    private boolean suppressEditClear = false;
    private boolean draggingModalBar = false;
    private boolean draggingBottomBar = false;
    private boolean draggingVolumeBar = false;
    private float dragRatio = 0.0F;
    private float lastNonZeroVolume = 0.75F;

    public TableMusicOverlay(Consumer<String> onSetMusic,
                             BiConsumer<TableMusicControlPayload.ControlAction, Long> onMusicControl,
                             Runnable onOpeningModal) {
        this.onSetMusic = onSetMusic;
        this.onMusicControl = onMusicControl;
        this.onOpeningModal = onOpeningModal;
    }

    public boolean isModalOpen() {
        return modalOpen;
    }

    public void init(TableGeometry geo,
                     Font font,
                     Consumer<AbstractWidget> baseWidgetAdder,
                     Consumer<AbstractWidget> overlayWidgetAdder) {
        this.musicButton = new TableButton(
                geo.musicBtnX, geo.musicBtnY, geo.musicBtnW, geo.musicBtnH,
                Component.translatable("gui.overdeck.button.music"),
                b -> toggleModal(),
                TableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.musicButton);

        int mpx = geo.musicModalX;
        int mpy = geo.musicModalY;
        int mpw = TableGeometry.MUSIC_MODAL_W;
        int pad = 12;

        this.backendPillBox = RadioDeckChrome.computeBackendPillBox(mpx, mpy, mpw);
        this.backendDropdownItems = RadioDeckChrome.computeBackendDropdownItemBoxes(this.backendPillBox);

        initTransportAndVolumeRow(mpx, mpy, pad, overlayWidgetAdder);
        initUrlRow(font, mpx, mpy, mpw, pad, overlayWidgetAdder);
        initFooterButtons(mpx, mpy, mpw, pad, overlayWidgetAdder);
    }

    private void initTransportAndVolumeRow(int mpx, int mpy, int pad, Consumer<AbstractWidget> overlayWidgetAdder) {
        int transportY = mpy + 105;
        this.musicBackButton = new TableButton(
                mpx + pad, transportY, 34, 18,
                Component.translatable("gui.overdeck.music.back10"),
                b -> seekByDelta(-10_000L),
                TableButton.Style.RADIO_DARK);
        overlayWidgetAdder.accept(this.musicBackButton);

        this.musicTogglePauseButton = new TableButton(
                mpx + pad + 38, transportY, 64, 18,
                Component.translatable("gui.overdeck.music.pause_btn"),
                b -> onMusicControl.accept(TableMusicControlPayload.ControlAction.TOGGLE_PAUSE,
                        TableMusicManager.getDisplayTimeMs()),
                TableButton.Style.RADIO_DARK);
        overlayWidgetAdder.accept(this.musicTogglePauseButton);

        this.musicForwardButton = new TableButton(
                mpx + pad + 106, transportY, 34, 18,
                Component.translatable("gui.overdeck.music.fwd10"),
                b -> seekByDelta(10_000L),
                TableButton.Style.RADIO_DARK);
        overlayWidgetAdder.accept(this.musicForwardButton);

        this.speakerBox = new TableGeometry.RectHitBox(mpx + 162, transportY + 3, 13, 12);
        this.volTrackX = mpx + 178;
        this.volTrackY = transportY + 7;
        this.volTrackW = 114;
        this.volTrackH = 4;
    }

    private void initUrlRow(Font font, int mpx, int mpy, int mpw, int pad, Consumer<AbstractWidget> overlayWidgetAdder) {
        int urlRowY = mpy + 131;
        int urlRowH = 20;
        int playW = 70;
        int urlW = mpw - pad * 2 - playW - 6;
        this.urlFrameBox = new TableGeometry.RectHitBox(mpx + pad, urlRowY, urlW, urlRowH);
        this.urlClearBox = new TableGeometry.RectHitBox(mpx + pad + urlW - 16, urlRowY, 16, urlRowH);

        this.musicUrlBox = new EditBox(font, mpx + pad + 6, urlRowY + 6, urlW - 22, 12,
                Component.translatable("gui.overdeck.music.placeholder"));
        this.musicUrlBox.setBordered(false);
        this.musicUrlBox.setMaxLength(256);
        this.musicUrlBox.setHint(Component.translatable("gui.overdeck.music.placeholder"));
        this.musicUrlBox.setTextColor(0xFFE6F5EA);
        this.musicUrlBox.setTextColorUneditable(0xFF7B9984);
        this.musicUrlBox.setVisible(false);
        this.musicUrlBox.setResponder(v -> {
            if (!suppressEditClear) {
                invalidWarning = false;
                TableMusicManager.clearPlaybackError();
            }
            updateApplyButtonState();
        });
        overlayWidgetAdder.accept(this.musicUrlBox);

        this.musicApplyButton = new TableButton(
                mpx + pad + urlW + 6, urlRowY, playW, urlRowH,
                Component.translatable("gui.overdeck.music.play"),
                b -> submitUrl(),
                TableButton.Style.RADIO_PRIMARY);
        overlayWidgetAdder.accept(this.musicApplyButton);
    }

    private void initFooterButtons(int mpx, int mpy, int mpw, int pad, Consumer<AbstractWidget> overlayWidgetAdder) {
        int resetW = 78;
        int stopW = 54;
        int resetX = mpx + mpw - pad - resetW;
        int stopX = resetX - 4 - stopW;

        this.musicStopButton = new TableButton(
                stopX, mpy + 164, stopW, 18,
                Component.translatable("gui.overdeck.radio.stop"),
                b -> {
                    invalidWarning = false;
                    TableMusicManager.stopAllEnginesLocally();
                    clearUrlBoxSilently();
                    updateApplyButtonState();
                    onMusicControl.accept(TableMusicControlPayload.ControlAction.STOP, 0L);
                },
                TableButton.Style.RADIO_STOP);
        overlayWidgetAdder.accept(this.musicStopButton);

        this.musicResetButton = new TableButton(
                resetX, mpy + 164, resetW, 18,
                Component.translatable("gui.overdeck.music.reset"),
                b -> {
                    invalidWarning = false;
                    TableMusicManager.clearPlaybackError();
                    clearUrlBoxSilently();
                    onSetMusic.accept("");
                },
                TableButton.Style.RADIO_DARK);
        overlayWidgetAdder.accept(this.musicResetButton);
    }

    private void clearUrlBoxSilently() {
        suppressEditClear = true;
        try {
            musicUrlBox.setValue("");
        } finally {
            suppressEditClear = false;
        }
    }

    private void clearUrlBox() {
        invalidWarning = false;
        TableMusicManager.clearPlaybackError();
        musicUrlBox.setValue("");
        musicUrlBox.setFocused(true);
        updateApplyButtonState();
    }

    public void updateState(boolean allowMusicControls) {
        if (musicButton == null) {
            return;
        }
        if (!allowMusicControls && modalOpen) {
            closeModal();
        }
        musicButton.visible = allowMusicControls;
        musicButton.active = allowMusicControls;

        boolean hasBar = TableMusicManager.hasMusicBarTrack();
        boolean loading = TableMusicManager.isLoadingCurrentTrack();
        boolean ready = TableMusicManager.isTrackReady();
        boolean isError = !TableMusicManager.isBuiltInTrackActive()
                && TableMusicManager.getYoutubeStatus() == YoutubeMusicPlayer.Status.ERROR;
        boolean canSeek = ready && TableMusicManager.canSeekCurrentTrack();

        musicUrlBox.setVisible(modalOpen);
        musicUrlBox.active = modalOpen;
        musicApplyButton.visible = modalOpen;
        updateApplyButtonState();
        musicStopButton.visible = modalOpen;
        musicStopButton.active = modalOpen;
        musicResetButton.visible = modalOpen;
        musicResetButton.active = modalOpen;

        musicBackButton.visible = modalOpen;
        musicBackButton.active = modalOpen && hasBar && canSeek;
        musicTogglePauseButton.visible = modalOpen;
        musicTogglePauseButton.active = modalOpen && hasBar && !loading && !isError;
        musicTogglePauseButton.setMessage(Component.translatable(
                TableMusicManager.isSyncedPaused() ? "gui.overdeck.music.resume_btn" : "gui.overdeck.music.pause_btn"));
        musicForwardButton.visible = modalOpen;
        musicForwardButton.active = modalOpen && hasBar && canSeek;
    }

    private void updateApplyButtonState() {
        if (musicApplyButton != null) {
            boolean hasUrl = musicUrlBox != null && !musicUrlBox.getValue().trim().isEmpty();
            musicApplyButton.active = modalOpen && YoutubeMusicPlayer.isBackendAvailable() && hasUrl;
        }
    }

    public void openModal() {
        if (modalOpen) {
            return;
        }
        onOpeningModal.run();
        modalOpen = true;
        backendDropdownOpen = false;
        invalidWarning = false;
        TableMusicManager.clearLimitRejected();
        if (musicUrlBox != null) {
            suppressEditClear = true;
            try {
                musicUrlBox.setValue(TableMusicManager.getSyncedUrl());
            } finally {
                suppressEditClear = false;
            }
            musicUrlBox.setFocused(true);
        }
        updateApplyButtonState();
    }

    private void toggleModal() {
        if (modalOpen) {
            closeModal();
            return;
        }
        openModal();
    }

    public void closeModal() {
        modalOpen = false;
        backendDropdownOpen = false;
        invalidWarning = false;
        TableMusicManager.clearLimitRejected();
        if (musicUrlBox != null) {
            musicUrlBox.setFocused(false);
        }
    }

    private void submitUrl() {
        String normalized = YoutubeUrlValidator.normalizeOrNull(musicUrlBox.getValue());
        if (normalized == null) {
            invalidWarning = true;
            return;
        }
        invalidWarning = false;
        TableMusicManager.clearPlaybackError();
        onSetMusic.accept(normalized);
    }

    public boolean handleKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (!modalOpen) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (backendDropdownOpen) {
                backendDropdownOpen = false;
            } else {
                closeModal();
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (musicUrlBox != null && !musicUrlBox.getValue().trim().isEmpty()) {
                submitUrl();
            }
            return true;
        }
        musicUrlBox.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    public boolean handleCharTyped(char codePoint, int modifiers) {
        if (!modalOpen) {
            return false;
        }
        musicUrlBox.charTyped(codePoint, modifiers);
        return true;
    }

    public boolean mouseClickedModal(TableGeometry geo,
                                     double mouseX,
                                     double mouseY,
                                     int button,
                                     Consumer<GuiEventListener> focusSetter) {
        if (!modalOpen) {
            return false;
        }
        if (handleBackendDropdownClick(mouseX, mouseY, button, focusSetter)) {
            return true;
        }
        if (handleSliderAndAudioClick(geo, mouseX, mouseY, button, focusSetter)) {
            return true;
        }
        if (handleUrlBoxClick(mouseX, mouseY, button, focusSetter)) {
            return true;
        }
        if (handleModalButtonsClick(mouseX, mouseY, button, focusSetter)) {
            return true;
        }

        boolean inside = mouseX >= geo.musicModalX && mouseX < geo.musicModalX + TableGeometry.MUSIC_MODAL_W
                && mouseY >= geo.musicModalY && mouseY < geo.musicModalY + TableGeometry.MUSIC_MODAL_H;
        if (!inside && button == 0) {
            closeModal();
        }
        return true;
    }

    private boolean handleBackendDropdownClick(double mouseX, double mouseY, int button, Consumer<GuiEventListener> focusSetter) {
        if (backendDropdownOpen) {
            if (button == 0 && backendDropdownItems != null) {
                for (int i = 0; i < RadioDeckChrome.DROPDOWN_ORDER.length && i < backendDropdownItems.length; i++) {
                    if (backendDropdownItems[i].contains(mouseX, mouseY)) {
                        PacketDistributor.sendToServer(new RadioSetBackendPayload(RadioDeckChrome.DROPDOWN_ORDER[i]));
                        backendDropdownOpen = false;
                        return true;
                    }
                }
            }
            backendDropdownOpen = false;
            return true;
        }
        if (button == 0 && backendPillBox != null && backendPillBox.contains(mouseX, mouseY)) {
            backendDropdownOpen = true;
            focusSetter.accept(null);
            return true;
        }
        return false;
    }

    private boolean handleSliderAndAudioClick(TableGeometry geo, double mouseX, double mouseY, int button, Consumer<GuiEventListener> focusSetter) {
        if (button != 0) {
            return false;
        }
        if (TableMusicManager.isTrackReady() && TableMusicManager.canSeekCurrentTrack()
                && mouseX >= geo.modalBarX - 2 && mouseX < geo.modalBarX + geo.modalBarW + 2
                && mouseY >= geo.modalBarY - 5 && mouseY < geo.modalBarY + geo.modalBarH + 5) {
            focusSetter.accept(null);
            draggingModalBar = true;
            dragRatio = computeBarRatio(mouseX, geo.modalBarX, geo.modalBarW);
            return true;
        }
        if (speakerBox != null && speakerBox.contains(mouseX, mouseY)) {
            float current = TableMusicManager.getVolume();
            if (current > 0.005F) {
                lastNonZeroVolume = current;
                TableMusicManager.setVolume(0.0F);
            } else {
                TableMusicManager.setVolume(lastNonZeroVolume > 0.05F ? lastNonZeroVolume : 0.75F);
            }
            return true;
        }
        if (mouseX >= volTrackX - 3 && mouseX < volTrackX + volTrackW + 3
                && mouseY >= volTrackY - 5 && mouseY < volTrackY + volTrackH + 5) {
            focusSetter.accept(null);
            draggingVolumeBar = true;
            float vol = computeBarRatio(mouseX, volTrackX, volTrackW);
            if (vol > 0.005F) {
                lastNonZeroVolume = vol;
            }
            TableMusicManager.setVolume(vol);
            return true;
        }
        return false;
    }

    private boolean handleUrlBoxClick(double mouseX, double mouseY, int button, Consumer<GuiEventListener> focusSetter) {
        if (button == 0 && urlClearBox != null && musicUrlBox != null
                && !musicUrlBox.getValue().isEmpty() && urlClearBox.contains(mouseX, mouseY)) {
            clearUrlBox();
            focusSetter.accept(musicUrlBox);
            return true;
        }
        if (urlFrameBox != null && urlFrameBox.contains(mouseX, mouseY) && musicUrlBox != null && musicUrlBox.visible) {
            musicUrlBox.mouseClicked(mouseX, mouseY, button);
            musicUrlBox.setFocused(true);
            focusSetter.accept(musicUrlBox);
            return true;
        }
        return false;
    }

    private boolean handleModalButtonsClick(double mouseX, double mouseY, int button, Consumer<GuiEventListener> focusSetter) {
        TableButton[] buttons = {
                musicBackButton, musicTogglePauseButton, musicForwardButton,
                musicApplyButton, musicStopButton, musicResetButton
        };
        for (TableButton btn : buttons) {
            if (btn != null && btn.visible && btn.mouseClicked(mouseX, mouseY, button)) {
                focusSetter.accept(btn);
                return true;
            }
        }
        return false;
    }

    public boolean mouseClickedBottomBar(TableGeometry geo, double mouseX, double mouseY, boolean showBar) {
        if (!showBar || modalOpen || !TableMusicManager.hasMusicBarTrack()) {
            return false;
        }
        boolean loading = TableMusicManager.isLoadingCurrentTrack();
        boolean isError = !TableMusicManager.isBuiltInTrackActive()
                && TableMusicManager.getYoutubeStatus() == YoutubeMusicPlayer.Status.ERROR;
        boolean canSeek = TableMusicManager.isTrackReady() && TableMusicManager.canSeekCurrentTrack();
        if (canSeek && geo.bottomBackBtn.contains(mouseX, mouseY)) {
            seekByDelta(-10_000L);
            return true;
        }
        if (!loading && !isError && geo.bottomPlayBtn.contains(mouseX, mouseY)) {
            onMusicControl.accept(TableMusicControlPayload.ControlAction.TOGGLE_PAUSE,
                    TableMusicManager.getDisplayTimeMs());
            return true;
        }
        if (canSeek && geo.bottomFwdBtn.contains(mouseX, mouseY)) {
            seekByDelta(10_000L);
            return true;
        }
        if (canSeek
                && mouseX >= geo.bottomBarX - 2 && mouseX < geo.bottomBarX + geo.bottomBarW + 2
                && mouseY >= geo.bottomBarY - 3 && mouseY < geo.bottomBarY + geo.bottomBarH + 3) {
            draggingBottomBar = true;
            dragRatio = computeBarRatio(mouseX, geo.bottomBarX, geo.bottomBarW);
            return true;
        }
        return false;
    }

    public boolean mouseDragged(TableGeometry geo, double mouseX, int button) {
        if (button != 0) {
            return false;
        }
        if (draggingVolumeBar) {
            float vol = computeBarRatio(mouseX, volTrackX, volTrackW);
            if (vol > 0.005F) {
                lastNonZeroVolume = vol;
            }
            TableMusicManager.setVolume(vol);
            return true;
        }
        if (draggingModalBar) {
            dragRatio = computeBarRatio(mouseX, geo.modalBarX, geo.modalBarW);
            return true;
        }
        if (draggingBottomBar) {
            dragRatio = computeBarRatio(mouseX, geo.bottomBarX, geo.bottomBarW);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(TableGeometry geo, double mouseX, int button) {
        if (button == 0 && draggingVolumeBar) {
            draggingVolumeBar = false;
            float vol = computeBarRatio(mouseX, volTrackX, volTrackW);
            if (vol > 0.005F) {
                lastNonZeroVolume = vol;
            }
            TableMusicManager.setVolume(vol);
            return true;
        }
        if (button == 0 && (draggingModalBar || draggingBottomBar)) {
            boolean wasModal = draggingModalBar;
            draggingModalBar = false;
            draggingBottomBar = false;
            long duration = TableMusicManager.getDisplayDurationMs();
            if (duration > 0L) {
                float r = wasModal
                        ? computeBarRatio(mouseX, geo.modalBarX, geo.modalBarW)
                        : computeBarRatio(mouseX, geo.bottomBarX, geo.bottomBarW);
                long target = Math.round((double) r * duration);
                TableMusicManager.notifyOptimisticSeek(target);
                onMusicControl.accept(TableMusicControlPayload.ControlAction.SEEK, target);
            }
            return true;
        }
        return false;
    }

    public void renderBottomBar(GuiGraphics graphics,
                                Font font,
                                TableGeometry geo,
                                boolean canControl,
                                int mouseX,
                                int mouseY) {
        if (!TableMusicManager.hasMusicBarTrack() || modalOpen) {
            return;
        }
        int px = geo.bottomMusicX;
        int py = geo.bottomMusicY;
        int pw = geo.bottomMusicW;
        int ph = geo.bottomMusicH;

        graphics.fill(px + 1, py + 2, px + pw + 1, py + ph + 2, 0x55000000);
        graphics.fill(px, py, px + pw, py + ph, 0xDC0C2617);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 1, 0xAACFA24A);

        boolean loading = TableMusicManager.isLoadingCurrentTrack();
        boolean isError = !TableMusicManager.isBuiltInTrackActive()
                && TableMusicManager.getYoutubeStatus() == YoutubeMusicPlayer.Status.ERROR;
        boolean canSeek = canControl && TableMusicManager.isTrackReady() && TableMusicManager.canSeekCurrentTrack();
        boolean paused = TableMusicManager.isSyncedPaused();
        drawMiniTransportBtn(graphics, font, geo.bottomBackBtn, "«", canSeek, mouseX, mouseY, 0xFFE8E4CC);
        drawMiniTransportBtn(graphics, font, geo.bottomPlayBtn, paused ? "▶" : "⏸", canControl && !loading && !isError, mouseX, mouseY,
                paused ? 0xFFFFE082 : 0xFF8CFFAE);
        drawMiniTransportBtn(graphics, font, geo.bottomFwdBtn, "»", canSeek, mouseX, mouseY, 0xFFE8E4CC);

        RadioDeckChrome.drawMiniProgressTrack(
                graphics, font,
                geo.bottomBarX, geo.bottomBarY, geo.bottomBarW, geo.bottomBarH,
                TableMusicManager.getDisplayTimeMs(),
                TableMusicManager.getDisplayDurationMs(),
                loading,
                TableMusicManager.isLiveCurrentTrack(),
                canSeek,
                paused,
                draggingBottomBar ? dragRatio : null,
                mouseX, mouseY,
                -1);
    }

    private record StatusText(String text, int color) {
    }

    public void renderModal(GuiGraphics graphics, Font font, TableGeometry geo, int mouseX, int mouseY, float partialTick) {
        if (!modalOpen) {
            return;
        }
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x77000000);

        int px = geo.musicModalX;
        int py = geo.musicModalY;
        int pw = TableGeometry.MUSIC_MODAL_W;
        int ph = TableGeometry.MUSIC_MODAL_H;

        RadioDeckChrome.drawChassis(graphics, px, py, pw, ph);
        RadioDeckChrome.drawHeader(
                graphics, font, px, py,
                Component.literal("♪ ").append(Component.translatable("gui.overdeck.music.title")),
                backendPillBox, backendDropdownOpen, mouseX, mouseY);

        renderNowPlayingSection(graphics, font, geo, px, py, pw, mouseX, mouseY);
        renderVolumeAndUrlChrome(graphics, font, px, py, pw, mouseX, mouseY);
        renderModalWidgets(graphics, mouseX, mouseY, partialTick);

        if (backendDropdownOpen) {
            RadioDeckChrome.drawBackendDropdownMenu(graphics, font, backendPillBox, backendDropdownItems, mouseX, mouseY);
        }
    }

    private void renderNowPlayingSection(GuiGraphics graphics, Font font, TableGeometry geo,
                                         int px, int py, int pw, int mouseX, int mouseY) {
        String syncedUrl = TableMusicManager.getSyncedUrl();
        YoutubeMusicPlayer.Status ytStatus = TableMusicManager.getYoutubeStatus();
        boolean isBuiltIn = syncedUrl.isEmpty();
        boolean isPaused = TableMusicManager.isSyncedPaused();
        boolean isLoading = TableMusicManager.isLoadingCurrentTrack();
        boolean isError = invalidWarning || TableMusicManager.isLimitRejected()
                || (!isBuiltIn && ytStatus == YoutubeMusicPlayer.Status.ERROR);
        boolean isPlaying = !isPaused && !isLoading && !isError
                && (isBuiltIn || ytStatus == YoutubeMusicPlayer.Status.PLAYING);

        StatusText primary = resolvePrimaryStatus(syncedUrl, ytStatus, isBuiltIn, isPaused);
        StatusText subtitle = resolveSubtitleStatus(syncedUrl, ytStatus, isBuiltIn);

        RadioDeckChrome.drawNowPlayingCard(
                graphics, font,
                px + 12, py + 32, pw - 24, 66,
                primary.text(), primary.color(),
                subtitle.text(), subtitle.color(),
                isPlaying, isLoading, isError,
                TableMusicManager.hasMusicBarTrack(),
                geo.modalBarX, geo.modalBarY, geo.modalBarW, geo.modalBarH,
                TableMusicManager.getDisplayTimeMs(),
                TableMusicManager.getDisplayDurationMs(),
                TableMusicManager.isLiveCurrentTrack(),
                TableMusicManager.canSeekCurrentTrack(),
                isPaused,
                draggingModalBar ? dragRatio : null,
                TableMusicManager.getActiveEngineId(),
                mouseX, mouseY);
    }

    private StatusText resolvePrimaryStatus(String syncedUrl, YoutubeMusicPlayer.Status ytStatus,
                                            boolean isBuiltIn, boolean isPaused) {
        if (invalidWarning) {
            return new StatusText(Component.translatable("gui.overdeck.music.invalid_url").getString(), 0xFFFF7A7A);
        }
        if (TableMusicManager.isLimitRejected()) {
            return new StatusText(Component.translatable("gui.overdeck.music.err.limit_reached").getString(), 0xFFFF6B6B);
        }
        if (isBuiltIn) {
            return isPaused
                    ? new StatusText(Component.translatable("gui.overdeck.music.default_paused").getString(), 0xFFFFE082)
                    : new StatusText(Component.translatable("gui.overdeck.music.now_default").getString(), 0xFFFFFFFF);
        }
        if (!YoutubeMusicPlayer.isBackendAvailable()) {
            String key = switch (RadioBackendState.getActiveBackend()) {
                case WATERMEDIA -> "gui.overdeck.music.need_watermedia";
                case LAVAPLAYER -> "gui.overdeck.music.need_lavaplayer";
                default -> "gui.overdeck.radio.backend.unavailable";
            };
            return new StatusText(Component.translatable(key).getString(), 0xFFFFC266);
        }
        if (ytStatus == YoutubeMusicPlayer.Status.LOADING || ytStatus == YoutubeMusicPlayer.Status.RETRYING) {
            return new StatusText(Component.translatable("gui.overdeck.music.now_loading").getString(), 0xFFFFE082);
        }
        if (ytStatus == YoutubeMusicPlayer.Status.ERROR) {
            return new StatusText(Component.translatable("gui.overdeck.music.now_error").getString(), 0xFFFF6B6B);
        }
        String title = TableMusicManager.getYoutubeTitle();
        if (title.isEmpty()) {
            title = syncedUrl;
        }
        return isPaused
                ? new StatusText(Component.translatable("gui.overdeck.music.now_paused", title).getString(), 0xFFFFE082)
                : new StatusText(title, 0xFFFFFFFF);
    }

    private StatusText resolveSubtitleStatus(String syncedUrl, YoutubeMusicPlayer.Status ytStatus, boolean isBuiltIn) {
        if (!isBuiltIn && YoutubeMusicPlayer.isBackendAvailable() && ytStatus == YoutubeMusicPlayer.Status.RETRYING) {
            int attempt = Math.max(2, Math.min(3, TableMusicManager.getPlaybackAttempt()));
            return new StatusText(Component.translatable("gui.overdeck.music.status.retrying", attempt).getString(), 0xFFFFE066);
        }
        if (!isBuiltIn && YoutubeMusicPlayer.isBackendAvailable()
                && ytStatus == YoutubeMusicPlayer.Status.ERROR && TableMusicManager.isPlaybackErrorVisible()) {
            AudioErrorClassifier.ErrorKind kind = TableMusicManager.getPlaybackErrorKind();
            String key = (kind != null && !kind.translationKey().isEmpty())
                    ? kind.translationKey()
                    : "gui.overdeck.music.err.generic";
            return new StatusText(Component.translatable(key).getString(), 0xFFFF8888);
        }
        if (!invalidWarning && !syncedUrl.isEmpty() && !TableMusicManager.getSyncedSetBy().isEmpty()) {
            return new StatusText(Component.translatable("gui.overdeck.music.set_by", TableMusicManager.getSyncedSetBy()).getString(), 0xFF8FA896);
        }
        if (!invalidWarning && !RadioBackendState.isWaterMediaAvailable()
                && RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA) {
            return new StatusText(Component.translatable("gui.overdeck.radio.backend.wm_missing_hint").getString(), 0xFFFFC266);
        }
        if (!invalidWarning && !RadioBackendState.isLavaPlayerAvailable()
                && RadioBackendState.getActiveBackend() == RadioAudioBackend.LAVAPLAYER) {
            return new StatusText(Component.translatable("gui.overdeck.radio.backend.lava_missing_hint").getString(), 0xFFFFC266);
        }
        return new StatusText("", 0xFF8FA896);
    }

    private void renderVolumeAndUrlChrome(GuiGraphics graphics, Font font, int px, int py, int pw, int mouseX, int mouseY) {
        float vol = TableMusicManager.getVolume();
        int volPct = Math.round(vol * 100.0F);
        boolean volHovered = draggingVolumeBar
                || (mouseX >= volTrackX - 3 && mouseX < volTrackX + volTrackW + 3
                && mouseY >= volTrackY - 5 && mouseY < volTrackY + volTrackH + 5);
        RadioDeckChrome.drawSpeakerIcon(graphics, speakerBox.x() + 1, speakerBox.y() + 1, volPct <= 0, volPct < 45);
        RadioDeckChrome.drawThinSliderTrack(graphics, volTrackX, volTrackY, volTrackW, volTrackH, vol, volHovered);
        String pctText = volPct + "%";
        graphics.drawString(font, pctText, px + pw - 12 - font.width(pctText), volTrackY - 2, 0xFFD9E8DC, false);

        boolean hasUrlText = musicUrlBox != null && !musicUrlBox.getValue().isEmpty();
        RadioDeckChrome.drawUrlInputFrame(
                graphics, font,
                urlFrameBox.x(), urlFrameBox.y(), urlFrameBox.w(), urlFrameBox.h(),
                musicUrlBox != null && musicUrlBox.isFocused(),
                hasUrlText,
                hasUrlText && urlClearBox != null && urlClearBox.contains(mouseX, mouseY));

        String syncedHint = Component.translatable("gui.overdeck.radio.backend.synced_hint").getString();
        String changedBy = RadioBackendState.getChangedBy();
        if (!changedBy.isEmpty()) {
            syncedHint = syncedHint + " · " + changedBy;
        }
        graphics.drawString(font,
                RadioDeckChrome.clipText(font, syncedHint, pw - 168),
                px + 12, py + 169, 0xFFD4B86A, false);
    }

    private void renderModalWidgets(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.flush();
        AbstractWidget[] widgets = {
                musicBackButton, musicTogglePauseButton, musicForwardButton,
                musicUrlBox, musicApplyButton, musicStopButton, musicResetButton
        };
        for (AbstractWidget w : widgets) {
            if (w != null && w.visible) {
                w.render(graphics, mouseX, mouseY, partialTick);
            }
        }
    }

    private void seekByDelta(long deltaMs) {
        if (!TableMusicManager.isTrackReady() || !TableMusicManager.canSeekCurrentTrack()) {
            return;
        }
        long dur = TableMusicManager.getDisplayDurationMs();
        long target = TableMusicManager.getDisplayTimeMs() + deltaMs;
        if (dur > 0L) {
            target = Math.max(0L, Math.min(Math.max(0L, dur - 250L), target));
        } else {
            target = Math.max(0L, target);
        }
        TableMusicManager.notifyOptimisticSeek(target);
        onMusicControl.accept(TableMusicControlPayload.ControlAction.SEEK, target);
    }

    private static float computeBarRatio(double mouseX, int barX, int barW) {
        if (barW <= 0) return 0.0F;
        return (float) Math.max(0.0, Math.min(1.0, (mouseX - barX) / (double) barW));
    }

    private static void drawMiniTransportBtn(GuiGraphics graphics,
                                             Font font,
                                             TableGeometry.RectHitBox box,
                                             String label,
                                             boolean enabled,
                                             int mouseX,
                                             int mouseY,
                                             int textColor) {
        boolean hovered = enabled && box.contains(mouseX, mouseY);
        int bg = !enabled ? 0x881A241E : (hovered ? 0xCC2C5E3E : 0xCC163A24);
        int brd = hovered ? 0xFFFFE599 : 0x88CFA24A;
        graphics.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), bg);
        CardRenderer.drawBorder(graphics, box.x(), box.y(), box.w(), box.h(), 1, brd);
        graphics.drawCenteredString(font, label, box.x() + box.w() / 2, box.y() + 3, enabled ? textColor : 0xFF777777);
    }
}
