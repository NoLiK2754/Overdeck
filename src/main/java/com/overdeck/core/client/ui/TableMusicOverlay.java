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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Shared synchronized tabletop music UI overlay (button, redesigned retro-casino radio deck modal
 * with server-synced backend selector, and bottom mini-player bar with scrubbing).
 */
public final class TableMusicOverlay {
    private final Consumer<String> onSetMusic;
    private final BiConsumer<TableMusicControlPayload.ControlAction, Long> onMusicControl;
    private final Runnable onOpeningModal;

    private TableButton musicButton;
    private EditBox musicUrlBox;
    private TableButton pasteButton;
    private TableButton clearButton;
    private TableButton musicApplyButton;
    private TableButton musicResetButton;
    private TableButton musicCloseButton;
    private TableButton musicBackButton;
    private TableButton musicTogglePauseButton;
    private TableButton musicForwardButton;

    private TableGeometry.RectHitBox closeBox;
    private int backendStripX;
    private int backendStripY;
    private int backendStripW;
    private int backendStripH;
    private TableGeometry.RectHitBox[] backendSegments;

    private boolean modalOpen = false;
    private boolean invalidWarning = false;
    private boolean suppressEditClear = false;
    private boolean draggingModalBar = false;
    private boolean draggingBottomBar = false;
    private float dragRatio = 0.0F;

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
        int innerW = mpw - pad * 2;

        this.closeBox = new TableGeometry.RectHitBox(mpx + mpw - 22, mpy + 7, 14, 13);

        // Transport row (mpy + 85)
        int transportY = mpy + 85;
        int totalTransportW = 44 + 4 + 78 + 4 + 74 + 4 + 44;
        int tx = geo.centerX - totalTransportW / 2;

        this.musicBackButton = new TableButton(
                tx, transportY, 44, 18,
                Component.translatable("gui.overdeck.music.back10"),
                b -> seekByDelta(-10_000L),
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicBackButton);

        this.musicTogglePauseButton = new TableButton(
                tx + 48, transportY, 78, 18,
                Component.translatable("gui.overdeck.music.pause_btn"),
                b -> onMusicControl.accept(TableMusicControlPayload.ControlAction.TOGGLE_PAUSE,
                        TableMusicManager.getDisplayTimeMs()),
                TableButton.Style.EMERALD);
        overlayWidgetAdder.accept(this.musicTogglePauseButton);

        this.musicResetButton = new TableButton(
                tx + 130, transportY, 74, 18,
                Component.translatable("gui.overdeck.music.reset"),
                b -> {
                    invalidWarning = false;
                    TableMusicManager.clearPlaybackError();
                    suppressEditClear = true;
                    try {
                        musicUrlBox.setValue("");
                    } finally {
                        suppressEditClear = false;
                    }
                    onSetMusic.accept("");
                },
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicResetButton);

        this.musicForwardButton = new TableButton(
                tx + 208, transportY, 44, 18,
                Component.translatable("gui.overdeck.music.fwd10"),
                b -> seekByDelta(10_000L),
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicForwardButton);

        // URL input + Paste + Clear + Play row (mpy + 109)
        int urlRowY = mpy + 109;
        int playW = 62;
        int clearW = 18;
        int pasteW = 36;
        int urlW = innerW - playW - clearW - pasteW - 9;

        this.musicUrlBox = new EditBox(font, mpx + pad, urlRowY, urlW, 18,
                Component.translatable("gui.overdeck.music.placeholder"));
        this.musicUrlBox.setMaxLength(256);
        this.musicUrlBox.setHint(Component.translatable("gui.overdeck.music.placeholder"));
        this.musicUrlBox.setVisible(false);
        this.musicUrlBox.setResponder(v -> {
            if (!suppressEditClear) {
                invalidWarning = false;
                TableMusicManager.clearPlaybackError();
            }
            updateApplyButtonState();
        });
        overlayWidgetAdder.accept(this.musicUrlBox);

        int pasteX = mpx + pad + urlW + 3;
        this.pasteButton = new TableButton(
                pasteX, urlRowY, pasteW, 18,
                Component.translatable("gui.overdeck.radio.paste"),
                b -> pasteFromClipboard(),
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.pasteButton);

        int clearX = pasteX + pasteW + 3;
        this.clearButton = new TableButton(
                clearX, urlRowY, clearW, 18,
                Component.translatable("gui.overdeck.radio.clear"),
                b -> clearUrlBox(),
                TableButton.Style.CRIMSON);
        overlayWidgetAdder.accept(this.clearButton);

        int playX = clearX + clearW + 3;
        this.musicApplyButton = new TableButton(
                playX, urlRowY, playW, 18,
                Component.translatable("gui.overdeck.music.play"),
                b -> submitUrl(),
                TableButton.Style.EMERALD);
        overlayWidgetAdder.accept(this.musicApplyButton);

        // Server-synchronized backend selector strip (mpy + 153)
        this.backendStripX = mpx + pad;
        this.backendStripY = mpy + 153;
        this.backendStripW = innerW;
        this.backendStripH = 24;
        this.backendSegments = RadioDeckChrome.computeBackendSegments(
                backendStripX, backendStripY, backendStripW, backendStripH);

        // Footer Close button (mpy + 185)
        this.musicCloseButton = new TableButton(
                mpx + mpw - pad - 68, mpy + 185, 68, 18,
                Component.translatable("gui.overdeck.music.close"),
                b -> closeModal(),
                TableButton.Style.CRIMSON);
        overlayWidgetAdder.accept(this.musicCloseButton);
    }

    private void pasteFromClipboard() {
        Minecraft mc = Minecraft.getInstance();
        String clip = mc.keyboardHandler.getClipboard();
        if (clip != null && !clip.isBlank()) {
            invalidWarning = false;
            TableMusicManager.clearPlaybackError();
            musicUrlBox.setValue(clip.trim());
            musicUrlBox.setFocused(true);
            updateApplyButtonState();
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
        pasteButton.visible = modalOpen;
        pasteButton.active = modalOpen;
        clearButton.visible = modalOpen;
        clearButton.active = modalOpen && !musicUrlBox.getValue().isEmpty();
        musicApplyButton.visible = modalOpen;
        updateApplyButtonState();
        musicResetButton.visible = modalOpen;
        musicResetButton.active = modalOpen;
        musicCloseButton.visible = modalOpen;
        musicCloseButton.active = modalOpen;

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
            closeModal();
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
        if (button == 0 && closeBox != null && closeBox.contains(mouseX, mouseY)) {
            closeModal();
            return true;
        }
        if (button == 0 && backendSegments != null) {
            RadioAudioBackend[] values = RadioAudioBackend.values();
            for (int i = 0; i < values.length && i < backendSegments.length; i++) {
                if (backendSegments[i].contains(mouseX, mouseY)) {
                    PacketDistributor.sendToServer(new RadioSetBackendPayload(values[i]));
                    return true;
                }
            }
        }
        if (button == 0 && TableMusicManager.isTrackReady() && TableMusicManager.canSeekCurrentTrack()
                && mouseX >= geo.modalBarX - 2 && mouseX < geo.modalBarX + geo.modalBarW + 2
                && mouseY >= geo.modalBarY - 3 && mouseY < geo.modalBarY + geo.modalBarH + 3) {
            focusSetter.accept(null);
            draggingModalBar = true;
            dragRatio = computeBarRatio(mouseX, geo.modalBarX, geo.modalBarW);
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
        if (musicResetButton != null && musicResetButton.visible && musicResetButton.mouseClicked(mouseX, mouseY, button)) {
            focusSetter.accept(musicResetButton);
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
        if (pasteButton != null && pasteButton.visible && pasteButton.mouseClicked(mouseX, mouseY, button)) {
            focusSetter.accept(pasteButton);
            return true;
        }
        if (clearButton != null && clearButton.visible && clearButton.mouseClicked(mouseX, mouseY, button)) {
            focusSetter.accept(clearButton);
            return true;
        }
        if (musicApplyButton != null && musicApplyButton.visible && musicApplyButton.mouseClicked(mouseX, mouseY, button)) {
            focusSetter.accept(musicApplyButton);
            return true;
        }
        if (musicCloseButton != null && musicCloseButton.visible && musicCloseButton.mouseClicked(mouseX, mouseY, button)) {
            focusSetter.accept(musicCloseButton);
            return true;
        }
        boolean inside = mouseX >= geo.musicModalX && mouseX < geo.musicModalX + TableGeometry.MUSIC_MODAL_W
                && mouseY >= geo.musicModalY && mouseY < geo.musicModalY + TableGeometry.MUSIC_MODAL_H;
        if (!inside && button == 0) {
            closeModal();
        }
        return true;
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

        RadioDeckChrome.drawProgressTrack(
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
                graphics, font, px, py, pw,
                Component.literal("♪ ").append(Component.translatable("gui.overdeck.music.title")),
                TableMusicManager.getActiveEngineId(),
                closeBox != null && closeBox.contains(mouseX, mouseY),
                closeBox);

        String syncedUrl = TableMusicManager.getSyncedUrl();
        YoutubeMusicPlayer.Status ytStatus = TableMusicManager.getYoutubeStatus();
        boolean isBuiltIn = syncedUrl.isEmpty();
        boolean isPaused = TableMusicManager.isSyncedPaused();
        boolean isLoading = TableMusicManager.isLoadingCurrentTrack();
        boolean isError = invalidWarning || TableMusicManager.isLimitRejected()
                || (!isBuiltIn && ytStatus == YoutubeMusicPlayer.Status.ERROR);
        boolean isPlaying = !isPaused && !isLoading && !isError
                && (isBuiltIn || ytStatus == YoutubeMusicPlayer.Status.PLAYING);

        String statusLine;
        int statusColor;
        if (invalidWarning) {
            statusLine = Component.translatable("gui.overdeck.music.invalid_url").getString();
            statusColor = 0xFFFF7A7A;
        } else if (TableMusicManager.isLimitRejected()) {
            statusLine = Component.translatable("gui.overdeck.music.err.limit_reached").getString();
            statusColor = 0xFFFF6B6B;
        } else if (isBuiltIn) {
            if (isPaused) {
                statusLine = Component.translatable("gui.overdeck.music.default_paused").getString();
                statusColor = 0xFFFFE082;
            } else {
                statusLine = Component.translatable("gui.overdeck.music.now_default").getString();
                statusColor = 0xFF8CFFAE;
            }
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            statusLine = RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA
                    ? Component.translatable("gui.overdeck.music.need_watermedia").getString()
                    : Component.translatable("gui.overdeck.radio.backend.unavailable").getString();
            statusColor = 0xFFFFC266;
        } else if (ytStatus == YoutubeMusicPlayer.Status.LOADING || ytStatus == YoutubeMusicPlayer.Status.RETRYING) {
            statusLine = Component.translatable("gui.overdeck.music.now_loading").getString();
            statusColor = 0xFFFFE082;
        } else if (ytStatus == YoutubeMusicPlayer.Status.ERROR) {
            statusLine = Component.translatable("gui.overdeck.music.now_error").getString();
            statusColor = 0xFFFF6B6B;
        } else if (isPaused) {
            String title = TableMusicManager.getYoutubeTitle();
            if (title.isEmpty()) title = syncedUrl;
            statusLine = Component.translatable("gui.overdeck.music.now_paused", title).getString();
            statusColor = 0xFFFFE082;
        } else if (ytStatus == YoutubeMusicPlayer.Status.PLAYING) {
            String title = TableMusicManager.getYoutubeTitle();
            if (title.isEmpty()) title = syncedUrl;
            statusLine = Component.translatable("gui.overdeck.music.now_playing", title).getString();
            statusColor = 0xFF8CFFAE;
        } else {
            statusLine = syncedUrl;
            statusColor = 0xFFBFDDC6;
        }

        String setBy = TableMusicManager.getSyncedSetBy();
        String subtitle = "";
        int subtitleColor = 0xFF8FA896;
        if (!invalidWarning && !syncedUrl.isEmpty() && !setBy.isEmpty()) {
            subtitle = Component.translatable("gui.overdeck.music.set_by", setBy).getString();
        } else if (!invalidWarning && !RadioBackendState.isWaterMediaAvailable()
                && RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA) {
            subtitle = Component.translatable("gui.overdeck.radio.backend.wm_missing_hint").getString();
            subtitleColor = 0xFFFFC266;
        }

        RadioDeckChrome.drawDisplayPanel(
                graphics, font,
                px + 12, py + 31, pw - 24, 48,
                statusLine, statusColor,
                subtitle, subtitleColor,
                isPlaying, isLoading, isError);

        if (TableMusicManager.hasMusicBarTrack()) {
            RadioDeckChrome.drawProgressTrack(
                    graphics, font,
                    geo.modalBarX, geo.modalBarY, geo.modalBarW, geo.modalBarH,
                    TableMusicManager.getDisplayTimeMs(),
                    TableMusicManager.getDisplayDurationMs(),
                    isLoading,
                    TableMusicManager.isLiveCurrentTrack(),
                    TableMusicManager.canSeekCurrentTrack(),
                    isPaused,
                    draggingModalBar ? dragRatio : null,
                    mouseX, mouseY,
                    0);
        }

        RadioDeckChrome.drawBackendSelector(
                graphics, font,
                backendStripX, backendStripY, backendStripW, backendStripH,
                backendSegments, mouseX, mouseY);

        String syncedHint = Component.translatable("gui.overdeck.radio.backend.synced_hint").getString();
        String changedBy = RadioBackendState.getChangedBy();
        if (!changedBy.isEmpty()) {
            syncedHint = syncedHint + " · " + changedBy;
        }
        graphics.drawString(font,
                RadioDeckChrome.clipText(font, syncedHint, pw - 104),
                px + 14, py + 190, 0xFF6F8F79, false);

        graphics.flush();
        if (musicBackButton != null && musicBackButton.visible) {
            musicBackButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (musicTogglePauseButton != null && musicTogglePauseButton.visible) {
            musicTogglePauseButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (musicResetButton != null && musicResetButton.visible) {
            musicResetButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (musicForwardButton != null && musicForwardButton.visible) {
            musicForwardButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (musicUrlBox != null && musicUrlBox.visible) {
            musicUrlBox.render(graphics, mouseX, mouseY, partialTick);
        }
        if (pasteButton != null && pasteButton.visible) {
            pasteButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (clearButton != null && clearButton.visible) {
            clearButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (musicApplyButton != null && musicApplyButton.visible) {
            musicApplyButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (musicCloseButton != null && musicCloseButton.visible) {
            musicCloseButton.render(graphics, mouseX, mouseY, partialTick);
        }

        renderInputFeedback(graphics, font, px + 14, py + 131, pw - 28, syncedUrl);
    }

    private void renderInputFeedback(GuiGraphics graphics,
                                     Font font,
                                     int x,
                                     int y,
                                     int maxWidth,
                                     String syncedUrl) {
        Component msg = null;
        int color = 0xFFCCCCCC;

        if (invalidWarning) {
            msg = Component.translatable("gui.overdeck.music.invalid_url");
            color = 0xFFFF6B6B;
        } else if (TableMusicManager.isLimitRejected()) {
            msg = Component.translatable("gui.overdeck.music.err.limit_reached");
            color = 0xFFFF6B6B;
        } else if (!syncedUrl.isEmpty() && !YoutubeMusicPlayer.isBackendAvailable()) {
            msg = RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA
                    ? Component.translatable("gui.overdeck.music.need_watermedia")
                    : Component.translatable("gui.overdeck.radio.backend.unavailable");
            color = 0xFFFFC266;
        } else if (!syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable()) {
            YoutubeMusicPlayer.Status st = TableMusicManager.getYoutubeStatus();
            if (st == YoutubeMusicPlayer.Status.LOADING) {
                msg = Component.translatable("gui.overdeck.music.status.loading");
                color = 0xFFCCCCCC;
            } else if (st == YoutubeMusicPlayer.Status.RETRYING) {
                int attempt = Math.max(2, Math.min(3, TableMusicManager.getPlaybackAttempt()));
                msg = Component.translatable("gui.overdeck.music.status.retrying", attempt);
                color = 0xFFFFE066;
            } else if (st == YoutubeMusicPlayer.Status.ERROR && TableMusicManager.isPlaybackErrorVisible()) {
                AudioErrorClassifier.ErrorKind kind = TableMusicManager.getPlaybackErrorKind();
                String key = (kind != null && !kind.translationKey().isEmpty())
                        ? kind.translationKey()
                        : "gui.overdeck.music.err.generic";
                msg = Component.translatable(key);
                color = 0xFFFF6B6B;
            }
        }

        if (msg == null) {
            return;
        }

        List<FormattedText> lines = font.getSplitter().splitLines(msg.getString(), maxWidth, Style.EMPTY);
        if (lines.isEmpty()) {
            return;
        }
        int lineCount = Math.min(2, lines.size());
        for (int i = 0; i < lineCount; i++) {
            String lineText = lines.get(i).getString();
            if (i == 1 && lines.size() > 2) {
                int ellipsisW = font.width("...");
                String truncated = font.plainSubstrByWidth(lineText, Math.max(10, maxWidth - ellipsisW)).trim() + "...";
                graphics.drawString(font, truncated, x, y + 10, color, false);
            } else {
                graphics.drawString(font, lineText, x, y + i * 10, color, false);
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
