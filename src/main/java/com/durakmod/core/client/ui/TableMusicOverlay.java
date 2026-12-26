package com.durakmod.core.client.ui;

import com.durakmod.core.client.audio.TableMusicManager;
import com.durakmod.core.client.audio.YoutubeMusicPlayer;
import com.durakmod.core.client.render.CardRenderer;
import com.durakmod.core.client.render.TableGeometry;
import com.durakmod.core.media.AudioErrorClassifier;
import com.durakmod.core.media.YoutubeUrlValidator;
import com.durakmod.core.network.payload.TableMusicControlPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Shared synchronized music UI overlay (button, YouTube modal, and bottom mini-player bar with scrubbing).
 */
public final class TableMusicOverlay {
    private final Consumer<String> onSetMusic;
    private final BiConsumer<TableMusicControlPayload.ControlAction, Long> onMusicControl;
    private final Runnable onOpeningModal;

    private TableButton musicButton;
    private EditBox musicUrlBox;
    private TableButton musicApplyButton;
    private TableButton musicResetButton;
    private TableButton musicCloseButton;
    private TableButton musicBackButton;
    private TableButton musicTogglePauseButton;
    private TableButton musicForwardButton;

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
                Component.translatable("gui.durakmod.button.music"),
                b -> toggleModal(),
                TableButton.Style.WOOD_GOLD);
        baseWidgetAdder.accept(this.musicButton);

        int mpx = geo.musicModalX;
        int mpy = geo.musicModalY;

        this.musicBackButton = new TableButton(
                geo.centerX - 78, mpy + 66, 46, 16,
                Component.translatable("gui.durakmod.music.back10"),
                b -> seekByDelta(-10_000L),
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicBackButton);

        this.musicTogglePauseButton = new TableButton(
                geo.centerX - 28, mpy + 66, 56, 16,
                Component.translatable("gui.durakmod.music.pause_btn"),
                b -> onMusicControl.accept(TableMusicControlPayload.ControlAction.TOGGLE_PAUSE,
                        TableMusicManager.getDisplayTimeMs()),
                TableButton.Style.EMERALD);
        overlayWidgetAdder.accept(this.musicTogglePauseButton);

        this.musicForwardButton = new TableButton(
                geo.centerX + 32, mpy + 66, 46, 16,
                Component.translatable("gui.durakmod.music.fwd10"),
                b -> seekByDelta(10_000L),
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.musicForwardButton);

        this.musicUrlBox = new EditBox(font, mpx + 14, mpy + 88, TableGeometry.MUSIC_MODAL_W - 28, 18,
                Component.translatable("gui.durakmod.music.placeholder"));
        this.musicUrlBox.setMaxLength(256);
        this.musicUrlBox.setHint(Component.translatable("gui.durakmod.music.placeholder"));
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
                mpx + 14, mpy + 142, 88, 20,
                Component.translatable("gui.durakmod.music.play"),
                b -> submitUrl(),
                TableButton.Style.EMERALD);
        overlayWidgetAdder.accept(this.musicApplyButton);

        this.musicResetButton = new TableButton(
                mpx + 108, mpy + 142, 86, 20,
                Component.translatable("gui.durakmod.music.reset"),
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

        this.musicCloseButton = new TableButton(
                mpx + 200, mpy + 142, 68, 20,
                Component.translatable("gui.durakmod.music.close"),
                b -> closeModal(),
                TableButton.Style.CRIMSON);
        overlayWidgetAdder.accept(this.musicCloseButton);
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

        boolean ytAvailable = YoutubeMusicPlayer.isBackendAvailable();
        boolean hasBar = TableMusicManager.hasMusicBarTrack();
        boolean loading = TableMusicManager.isLoadingCurrentTrack();
        boolean ready = TableMusicManager.isTrackReady();
        boolean isError = !TableMusicManager.isBuiltInTrackActive()
                && TableMusicManager.getYoutubeStatus() == YoutubeMusicPlayer.Status.ERROR;
        boolean canSeek = ready && TableMusicManager.canSeekCurrentTrack();

        musicUrlBox.setVisible(modalOpen);
        musicUrlBox.active = modalOpen && ytAvailable;
        musicApplyButton.visible = modalOpen;
        updateApplyButtonState();
        musicResetButton.visible = modalOpen;
        musicResetButton.active = modalOpen;
        musicCloseButton.visible = modalOpen;
        musicCloseButton.active = modalOpen;

        musicBackButton.visible = modalOpen && hasBar;
        musicBackButton.active = modalOpen && canSeek;
        musicTogglePauseButton.visible = modalOpen && hasBar;
        musicTogglePauseButton.active = modalOpen && hasBar && !loading && !isError;
        musicTogglePauseButton.setMessage(Component.translatable(
                TableMusicManager.isSyncedPaused() ? "gui.durakmod.music.resume_btn" : "gui.durakmod.music.pause_btn"));
        musicForwardButton.visible = modalOpen && hasBar;
        musicForwardButton.active = modalOpen && canSeek;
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
                onMusicControl.accept(TableMusicControlPayload.ControlAction.SEEK, Math.round((double) r * duration));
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

        drawProgressTrack(
                graphics, font,
                geo.bottomBarX, geo.bottomBarY, geo.bottomBarW, geo.bottomBarH,
                TableMusicManager.getDisplayTimeMs(),
                TableMusicManager.getDisplayDurationMs(),
                loading,
                TableMusicManager.isLiveCurrentTrack(),
                canSeek,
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

        graphics.fill(px + 2, py + 3, px + pw + 2, py + ph + 3, 0x88000000);
        graphics.fill(px, py, px + pw, py + ph, 0xF60B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, TableGeometry.GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.durakmod.music.title"),
                geo.centerX, py + 9, 0xFFFFE599);

        String statusLine;
        int statusColor;
        String syncedUrl = TableMusicManager.getSyncedUrl();
        if (invalidWarning) {
            statusLine = Component.translatable("gui.durakmod.music.invalid_url").getString();
            statusColor = 0xFFFF7A7A;
        } else if (TableMusicManager.isLimitRejected()) {
            statusLine = Component.translatable("gui.durakmod.music.err.limit_reached").getString();
            statusColor = 0xFFFF6B6B;
        } else if (syncedUrl.isEmpty()) {
            if (TableMusicManager.isSyncedPaused()) {
                statusLine = Component.translatable("gui.durakmod.music.default_paused").getString();
                statusColor = 0xFFFFE082;
            } else {
                statusLine = Component.translatable("gui.durakmod.music.now_default").getString();
                statusColor = 0xFF8CFFAE;
            }
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            statusLine = Component.translatable("gui.durakmod.music.need_watermedia").getString();
            statusColor = 0xFFFFC266;
        } else {
            YoutubeMusicPlayer.Status ytStatus = TableMusicManager.getYoutubeStatus();
            if (ytStatus == YoutubeMusicPlayer.Status.LOADING || ytStatus == YoutubeMusicPlayer.Status.RETRYING) {
                statusLine = Component.translatable("gui.durakmod.music.now_loading").getString();
                statusColor = 0xFFFFE082;
            } else if (ytStatus == YoutubeMusicPlayer.Status.ERROR) {
                statusLine = Component.translatable("gui.durakmod.music.now_error").getString();
                statusColor = 0xFFFF6B6B;
            } else if (TableMusicManager.isSyncedPaused()) {
                String title = TableMusicManager.getYoutubeTitle();
                if (title.isEmpty()) title = syncedUrl;
                statusLine = Component.translatable("gui.durakmod.music.now_paused", title).getString();
                statusColor = 0xFFFFE082;
            } else if (ytStatus == YoutubeMusicPlayer.Status.PLAYING) {
                String title = TableMusicManager.getYoutubeTitle();
                if (title.isEmpty()) title = syncedUrl;
                statusLine = Component.translatable("gui.durakmod.music.now_playing", title).getString();
                statusColor = 0xFF8CFFAE;
            } else {
                statusLine = syncedUrl;
                statusColor = 0xFFBFDDC6;
            }
        }
        String clipped = font.width(statusLine) > pw - 20
                ? font.plainSubstrByWidth(statusLine, pw - 28) + "..."
                : statusLine;
        graphics.drawCenteredString(font, clipped, geo.centerX, py + 23, statusColor);

        String setBy = TableMusicManager.getSyncedSetBy();
        if (!invalidWarning && syncedUrl.isEmpty() && !YoutubeMusicPlayer.isBackendAvailable()) {
            graphics.drawCenteredString(font, Component.translatable("gui.durakmod.music.need_watermedia"),
                    geo.centerX, py + 34, 0xFFFFC266);
        } else if (!invalidWarning && !syncedUrl.isEmpty() && !setBy.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("gui.durakmod.music.set_by", setBy),
                    geo.centerX, py + 34, 0xFF9EBBA6);
        }

        if (TableMusicManager.hasMusicBarTrack()) {
            drawProgressTrack(
                    graphics, font,
                    geo.modalBarX, geo.modalBarY, geo.modalBarW, geo.modalBarH,
                    TableMusicManager.getDisplayTimeMs(),
                    TableMusicManager.getDisplayDurationMs(),
                    TableMusicManager.isLoadingCurrentTrack(),
                    TableMusicManager.isLiveCurrentTrack(),
                    TableMusicManager.canSeekCurrentTrack(),
                    draggingModalBar ? dragRatio : null,
                    mouseX, mouseY,
                    0);
        }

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

        renderInputFeedback(graphics, font, px + 14, py + 111, pw - 28, syncedUrl);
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
            msg = Component.translatable("gui.durakmod.music.invalid_url");
            color = 0xFFFF6B6B;
        } else if (TableMusicManager.isLimitRejected()) {
            msg = Component.translatable("gui.durakmod.music.err.limit_reached");
            color = 0xFFFF6B6B;
        } else if (!syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable()) {
            YoutubeMusicPlayer.Status st = TableMusicManager.getYoutubeStatus();
            if (st == YoutubeMusicPlayer.Status.LOADING) {
                msg = Component.translatable("gui.durakmod.music.status.loading");
                color = 0xFFCCCCCC;
            } else if (st == YoutubeMusicPlayer.Status.RETRYING) {
                int attempt = Math.max(2, Math.min(3, TableMusicManager.getPlaybackAttempt()));
                msg = Component.translatable("gui.durakmod.music.status.retrying", attempt);
                color = 0xFFFFE066;
            } else if (st == YoutubeMusicPlayer.Status.ERROR && TableMusicManager.isPlaybackErrorVisible()) {
                AudioErrorClassifier.ErrorKind kind = TableMusicManager.getPlaybackErrorKind();
                String key = (kind != null && !kind.translationKey().isEmpty())
                        ? kind.translationKey()
                        : "gui.durakmod.music.err.generic";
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
        onMusicControl.accept(TableMusicControlPayload.ControlAction.SEEK, target);
    }

    private static float computeBarRatio(double mouseX, int barX, int barW) {
        if (barW <= 0) return 0.0F;
        return (float) Math.max(0.0, Math.min(1.0, (mouseX - barX) / (double) barW));
    }

    private static String formatTime(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0L) {
            return String.format("%d:%02d:%02d", hours, mins, secs);
        }
        return String.format("%02d:%02d", mins, secs);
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

    private static void drawProgressTrack(GuiGraphics graphics,
                                          Font font,
                                          int barX,
                                          int barY,
                                          int barW,
                                          int barH,
                                          long timeMs,
                                          long durationMs,
                                          boolean loading,
                                          boolean live,
                                          boolean canSeek,
                                          @Nullable Float dragRatio,
                                          int mouseX,
                                          int mouseY,
                                          int timeOffsetY) {
        if (loading) {
            String placeholder = "--:--";
            graphics.drawString(font, placeholder, barX - font.width(placeholder) - 4, barY + timeOffsetY, 0xFF8FA896, false);
            graphics.drawString(font, placeholder, barX + barW + 4, barY + timeOffsetY, 0xFF8FA896, false);
            graphics.fill(barX, barY, barX + barW, barY + barH, 0xEE07180E);
            CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, 0x66CFA24A);

            int pulseW = Math.max(12, barW / 4);
            float t = ((System.nanoTime() / 1_000_000L) % 1400L) / 1400.0F;
            int start = barX + Math.round((barW - pulseW) * (0.5F - 0.5F * (float) Math.cos(t * Math.PI * 2.0)));
            graphics.fill(start, barY, Math.min(barX + barW, start + pulseW), barY + barH, 0xBBFFC857);
            return;
        }

        float ratio;
        long shownTimeMs;
        if (live) {
            ratio = 1.0F;
            shownTimeMs = timeMs;
        } else if (durationMs > 0L) {
            if (dragRatio != null) {
                ratio = Math.max(0.0F, Math.min(1.0F, dragRatio));
                shownTimeMs = Math.round(ratio * durationMs);
            } else {
                shownTimeMs = Math.max(0L, Math.min(timeMs, durationMs));
                ratio = (float) shownTimeMs / (float) durationMs;
            }
        } else {
            ratio = 0.0F;
            shownTimeMs = timeMs;
        }

        String leftTime = formatTime(shownTimeMs);
        graphics.drawString(font, leftTime, barX - font.width(leftTime) - 4, barY + timeOffsetY, 0xFFD9E6C8, false);
        if (live) {
            graphics.drawString(font, Component.translatable("gui.durakmod.music.live"),
                    barX + barW + 4, barY + timeOffsetY, 0xFFFF6666, false);
        } else {
            String rightTime = durationMs > 0L ? formatTime(durationMs) : "--:--";
            graphics.drawString(font, rightTime, barX + barW + 4, barY + timeOffsetY, 0xFFBFDDC6, false);
        }

        boolean hovered = canSeek && mouseX >= barX - 2 && mouseX < barX + barW + 2
                && mouseY >= barY - 3 && mouseY < barY + barH + 3;
        graphics.fill(barX, barY, barX + barW, barY + barH, 0xEE07180E);
        CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, hovered ? 0xFFFFE599 : 0x88CFA24A);

        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            int fillCol = live ? 0xFFE63946 : (TableMusicManager.isSyncedPaused() ? 0xFFCFA24A : 0xFF4BE880);
            graphics.fill(barX, barY, barX + fillW, barY + barH, fillCol);
        }
        if (canSeek) {
            int knobX = Math.max(barX + 1, Math.min(barX + barW - 2, barX + fillW));
            int knobCol = (hovered || dragRatio != null) ? 0xFFFFFFFF : 0xFFFFE599;
            graphics.fill(knobX - 2, barY - 2, knobX + 2, barY + barH + 2, knobCol);
        }
    }
}
