package com.durakmod.core.client.radio;

import com.durakmod.core.client.audio.YoutubeMusicPlayer;
import com.durakmod.core.client.render.CardRenderer;
import com.durakmod.core.client.render.TableGeometry;
import com.durakmod.core.client.ui.TableButton;
import com.durakmod.core.media.AudioErrorClassifier;
import com.durakmod.core.media.YoutubeUrlValidator;
import com.durakmod.core.network.payload.RadioControlPayload;
import com.durakmod.core.network.payload.RadioRequestSyncPayload;
import com.durakmod.core.network.payload.RadioSetMusicPayload;
import com.durakmod.core.radio.RadioState;
import com.durakmod.core.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Standalone retro-styled modal screen for controlling a {@code durakmod:radio} block.
 */
public class StandaloneRadioScreen extends Screen {
    private static final int MODAL_W = TableGeometry.MUSIC_MODAL_W;
    private static final int MODAL_H = TableGeometry.MUSIC_MODAL_H;

    private final BlockPos radioPos;

    private int modalX;
    private int modalY;
    private int centerX;
    private int barX;
    private int barY;
    private int barW;
    private int barH;

    private RadioVolumeSlider volumeSlider;
    private RadioRadiusSlider radiusSlider;
    private TableButton backButton;
    private TableButton togglePauseButton;
    private TableButton stopButton;
    private TableButton forwardButton;
    private EditBox urlBox;
    private TableButton playButton;
    private TableButton closeButton;

    private boolean invalidWarning = false;
    private boolean suppressEditClear = false;
    private boolean userEditedUrl = false;
    private boolean draggingBar = false;
    private float dragRatio = 0.0F;

    public StandaloneRadioScreen(BlockPos radioPos) {
        super(Component.translatable("gui.durakmod.radio.title"));
        this.radioPos = radioPos.immutable();
    }

    public BlockPos getRadioPos() {
        return radioPos;
    }

    @Override
    protected void init() {
        super.init();
        this.centerX = this.width / 2;
        this.modalX = this.centerX - MODAL_W / 2;
        this.modalY = this.height / 2 - MODAL_H / 2;
        this.barX = this.modalX + 52;
        this.barY = this.modalY + 51;
        this.barW = MODAL_W - 104;
        this.barH = 7;

        int sliderH = 16;
        int sliderW = 136;
        int sliderY = Math.max(8, this.modalY - sliderH - 6);
        this.volumeSlider = new RadioVolumeSlider(this.radioPos, this.modalX, sliderY, sliderW, sliderH);
        this.radiusSlider = new RadioRadiusSlider(this.radioPos, this.modalX + MODAL_W - sliderW, sliderY, sliderW, sliderH);
        this.addWidget(this.volumeSlider);
        this.addWidget(this.radiusSlider);

        int transportStartX = this.centerX - 105;
        this.backButton = new TableButton(
                transportStartX, this.modalY + 66, 40, 16,
                Component.translatable("gui.durakmod.music.back10"),
                b -> seekByDelta(-10_000L),
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.backButton);

        this.togglePauseButton = new TableButton(
                transportStartX + 44, this.modalY + 66, 62, 16,
                Component.translatable("gui.durakmod.music.resume_btn"),
                b -> PacketDistributor.sendToServer(new RadioControlPayload(
                        this.radioPos,
                        RadioControlPayload.Action.TOGGLE_PAUSE,
                        StandaloneRadioManager.getDisplayTimeMs(this.radioPos))),
                TableButton.Style.EMERALD);
        this.addWidget(this.togglePauseButton);

        this.stopButton = new TableButton(
                transportStartX + 110, this.modalY + 66, 56, 16,
                Component.translatable("gui.durakmod.radio.stop"),
                b -> {
                    invalidWarning = false;
                    StandaloneRadioManager.clearPlaybackError(this.radioPos);
                    PacketDistributor.sendToServer(new RadioControlPayload(
                            this.radioPos, RadioControlPayload.Action.STOP, 0L));
                },
                TableButton.Style.CRIMSON);
        this.addWidget(this.stopButton);

        this.forwardButton = new TableButton(
                transportStartX + 170, this.modalY + 66, 40, 16,
                Component.translatable("gui.durakmod.music.fwd10"),
                b -> seekByDelta(10_000L),
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.forwardButton);

        this.urlBox = new EditBox(this.font, this.modalX + 14, this.modalY + 88, MODAL_W - 28, 18,
                Component.translatable("gui.durakmod.music.placeholder"));
        this.urlBox.setMaxLength(256);
        this.urlBox.setHint(Component.translatable("gui.durakmod.music.placeholder"));
        this.suppressEditClear = true;
        try {
            this.urlBox.setValue(StandaloneRadioManager.getUrl(this.radioPos));
        } finally {
            this.suppressEditClear = false;
        }
        this.urlBox.setResponder(v -> {
            if (!suppressEditClear) {
                userEditedUrl = true;
                invalidWarning = false;
                StandaloneRadioManager.clearPlaybackError(this.radioPos);
            }
            updatePlayButtonState();
        });
        this.urlBox.setFocused(true);
        this.setFocused(this.urlBox);
        this.addWidget(this.urlBox);

        this.playButton = new TableButton(
                this.modalX + 14, this.modalY + 142, 122, 20,
                Component.translatable("gui.durakmod.music.play"),
                b -> submitUrl(),
                TableButton.Style.EMERALD);
        this.addWidget(this.playButton);

        this.closeButton = new TableButton(
                this.modalX + 146, this.modalY + 142, 122, 20,
                Component.translatable("gui.durakmod.music.close"),
                b -> this.onClose(),
                TableButton.Style.CRIMSON);
        this.addWidget(this.closeButton);

        StandaloneRadioManager.clearLimitRejected(this.radioPos);
        updateButtonStates();
        PacketDistributor.sendToServer(new RadioRequestSyncPayload(this.radioPos));
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.isLoaded(radioPos)
                || !mc.level.getBlockState(radioPos).is(ModBlocks.RADIO.get())) {
            this.onClose();
            return;
        }
        if (!userEditedUrl && urlBox != null) {
            String synced = StandaloneRadioManager.getUrl(radioPos);
            if (!synced.isEmpty() && urlBox.getValue().isEmpty()) {
                suppressEditClear = true;
                try {
                    urlBox.setValue(synced);
                } finally {
                    suppressEditClear = false;
                }
            }
        }
    }

    private void updateButtonStates() {
        boolean ytAvailable = YoutubeMusicPlayer.isBackendAvailable();
        boolean hasTrack = StandaloneRadioManager.hasTrack(radioPos);
        boolean loading = StandaloneRadioManager.isLoading(radioPos);
        boolean ready = StandaloneRadioManager.isTrackReady(radioPos);
        boolean isError = StandaloneRadioManager.getStatus(radioPos) == YoutubeMusicPlayer.Status.ERROR;
        boolean canSeek = ready && StandaloneRadioManager.canSeek(radioPos);
        boolean paused = StandaloneRadioManager.isPaused(radioPos);

        urlBox.active = ytAvailable;
        updatePlayButtonState();

        backButton.active = canSeek;
        togglePauseButton.active = ytAvailable && hasTrack && !loading && !isError;
        togglePauseButton.setMessage(Component.translatable(
                paused ? "gui.durakmod.music.resume_btn" : "gui.durakmod.music.pause_btn"));
        stopButton.active = hasTrack && (!paused || loading || ready);
        forwardButton.active = canSeek;
    }

    private void updatePlayButtonState() {
        if (playButton != null) {
            boolean hasUrl = urlBox != null && !urlBox.getValue().trim().isEmpty();
            playButton.active = YoutubeMusicPlayer.isBackendAvailable() && hasUrl;
        }
    }

    private void submitUrl() {
        String raw = urlBox.getValue();
        if (raw == null || raw.trim().isEmpty()) {
            invalidWarning = true;
            return;
        }
        String normalized = YoutubeUrlValidator.normalizeOrNull(raw);
        if (normalized == null || normalized.isEmpty()) {
            invalidWarning = true;
            return;
        }
        invalidWarning = false;
        StandaloneRadioManager.clearPlaybackError(radioPos);
        PacketDistributor.sendToServer(new RadioSetMusicPayload(radioPos, normalized));
    }

    private void seekByDelta(long deltaMs) {
        if (!StandaloneRadioManager.canSeek(radioPos)) {
            return;
        }
        long dur = StandaloneRadioManager.getDisplayDurationMs(radioPos);
        long target = StandaloneRadioManager.getDisplayTimeMs(radioPos) + deltaMs;
        if (dur > 0L) {
            target = Math.max(0L, Math.min(Math.max(0L, dur - 250L), target));
        } else {
            target = Math.max(0L, target);
        }
        PacketDistributor.sendToServer(new RadioControlPayload(
                radioPos, RadioControlPayload.Action.SEEK, target));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Rendered inside render()
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.isLoaded(radioPos)
                || !mc.level.getBlockState(radioPos).is(ModBlocks.RADIO.get())) {
            this.onClose();
            return;
        }

        updateButtonStates();
        graphics.fill(0, 0, this.width, this.height, 0x77000000);

        int px = this.modalX;
        int py = this.modalY;
        graphics.fill(px + 2, py + 3, px + MODAL_W + 2, py + MODAL_H + 3, 0x88000000);
        graphics.fill(px, py, px + MODAL_W, py + MODAL_H, 0xF60B2214);
        CardRenderer.drawBorder(graphics, px, py, MODAL_W, MODAL_H, 2, TableGeometry.GOLD_TRIM);

        graphics.drawCenteredString(this.font, Component.translatable("gui.durakmod.radio.title"),
                this.centerX, py + 9, 0xFFFFE599);

        String syncedUrl = StandaloneRadioManager.getUrl(radioPos);
        String statusLine;
        int statusColor;
        if (invalidWarning) {
            statusLine = Component.translatable("gui.durakmod.music.invalid_url").getString();
            statusColor = 0xFFFF7A7A;
        } else if (StandaloneRadioManager.isLimitRejected(radioPos)) {
            statusLine = Component.translatable("gui.durakmod.music.err.limit_reached").getString();
            statusColor = 0xFFFF6B6B;
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            statusLine = Component.translatable("gui.durakmod.music.need_watermedia").getString();
            statusColor = 0xFFFFC266;
        } else if (syncedUrl.isEmpty()) {
            statusLine = Component.translatable("gui.durakmod.radio.idle").getString();
            statusColor = 0xFF9EBBA6;
        } else {
            YoutubeMusicPlayer.Status ytStatus = StandaloneRadioManager.getStatus(radioPos);
            if (ytStatus == YoutubeMusicPlayer.Status.LOADING || ytStatus == YoutubeMusicPlayer.Status.RETRYING) {
                statusLine = Component.translatable("gui.durakmod.music.now_loading").getString();
                statusColor = 0xFFFFE082;
            } else if (ytStatus == YoutubeMusicPlayer.Status.ERROR) {
                statusLine = Component.translatable("gui.durakmod.music.now_error").getString();
                statusColor = 0xFFFF6B6B;
            } else if (StandaloneRadioManager.isPaused(radioPos)) {
                String title = StandaloneRadioManager.getTitle(radioPos);
                if (title.isEmpty()) title = syncedUrl;
                statusLine = Component.translatable("gui.durakmod.music.now_paused", title).getString();
                statusColor = 0xFFFFE082;
            } else if (ytStatus == YoutubeMusicPlayer.Status.PLAYING) {
                String title = StandaloneRadioManager.getTitle(radioPos);
                if (title.isEmpty()) title = syncedUrl;
                statusLine = Component.translatable("gui.durakmod.music.now_playing", title).getString();
                statusColor = 0xFF8CFFAE;
            } else {
                statusLine = syncedUrl;
                statusColor = 0xFFBFDDC6;
            }
        }
        String clipped = this.font.width(statusLine) > MODAL_W - 20
                ? this.font.plainSubstrByWidth(statusLine, MODAL_W - 28) + "..."
                : statusLine;
        graphics.drawCenteredString(this.font, clipped, this.centerX, py + 23, statusColor);

        String setBy = StandaloneRadioManager.getSetBy(radioPos);
        if (!invalidWarning && !syncedUrl.isEmpty() && !setBy.isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable("gui.durakmod.music.set_by", setBy),
                    this.centerX, py + 34, 0xFF9EBBA6);
        }

        if (!syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable()) {
            drawProgressTrack(
                    graphics, this.font,
                    barX, barY, barW, barH,
                    StandaloneRadioManager.getDisplayTimeMs(radioPos),
                    StandaloneRadioManager.getDisplayDurationMs(radioPos),
                    StandaloneRadioManager.isLoading(radioPos),
                    StandaloneRadioManager.isLive(radioPos),
                    StandaloneRadioManager.canSeek(radioPos),
                    StandaloneRadioManager.isPaused(radioPos),
                    draggingBar ? dragRatio : null,
                    mouseX, mouseY);
        }

        graphics.flush();
        backButton.render(graphics, mouseX, mouseY, partialTick);
        togglePauseButton.render(graphics, mouseX, mouseY, partialTick);
        stopButton.render(graphics, mouseX, mouseY, partialTick);
        forwardButton.render(graphics, mouseX, mouseY, partialTick);
        urlBox.render(graphics, mouseX, mouseY, partialTick);
        playButton.render(graphics, mouseX, mouseY, partialTick);
        closeButton.render(graphics, mouseX, mouseY, partialTick);

        renderInputFeedback(graphics, this.font, px + 14, py + 111, MODAL_W - 28, syncedUrl);

        if (volumeSlider != null) {
            volumeSlider.syncFromManager();
            volumeSlider.render(graphics, mouseX, mouseY, partialTick);
        }
        if (radiusSlider != null) {
            radiusSlider.syncFromManager();
            radiusSlider.render(graphics, mouseX, mouseY, partialTick);
        }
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
        } else if (StandaloneRadioManager.isLimitRejected(radioPos)) {
            msg = Component.translatable("gui.durakmod.music.err.limit_reached");
            color = 0xFFFF6B6B;
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            msg = Component.translatable("gui.durakmod.music.need_watermedia");
            color = 0xFFFFC266;
        } else if (!syncedUrl.isEmpty()) {
            YoutubeMusicPlayer.Status st = StandaloneRadioManager.getStatus(radioPos);
            if (st == YoutubeMusicPlayer.Status.LOADING) {
                msg = Component.translatable("gui.durakmod.music.status.loading");
                color = 0xFFCCCCCC;
            } else if (st == YoutubeMusicPlayer.Status.RETRYING) {
                int attempt = Math.max(2, Math.min(3, StandaloneRadioManager.getAttempt(radioPos)));
                msg = Component.translatable("gui.durakmod.music.status.retrying", attempt);
                color = 0xFFFFE066;
            } else if (st == YoutubeMusicPlayer.Status.ERROR && StandaloneRadioManager.isErrorVisible(radioPos)) {
                AudioErrorClassifier.ErrorKind kind = StandaloneRadioManager.getErrorKind(radioPos);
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

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (volumeSlider != null && volumeSlider.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(volumeSlider);
            if (button == 0) this.setDragging(true);
            return true;
        }
        if (radiusSlider != null && radiusSlider.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(radiusSlider);
            if (button == 0) this.setDragging(true);
            return true;
        }
        if (button == 0 && StandaloneRadioManager.canSeek(radioPos)
                && mouseX >= barX - 2 && mouseX < barX + barW + 2
                && mouseY >= barY - 3 && mouseY < barY + barH + 3) {
            this.setFocused(null);
            draggingBar = true;
            dragRatio = computeBarRatio(mouseX, barX, barW);
            return true;
        }
        if (backButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(backButton);
            return true;
        }
        if (togglePauseButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(togglePauseButton);
            return true;
        }
        if (stopButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(stopButton);
            return true;
        }
        if (forwardButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(forwardButton);
            return true;
        }
        if (urlBox.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(urlBox);
            return true;
        }
        if (playButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(playButton);
            return true;
        }
        if (closeButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(closeButton);
            return true;
        }
        boolean insideModal = mouseX >= modalX && mouseX < modalX + MODAL_W
                && mouseY >= modalY && mouseY < modalY + MODAL_H;
        if (!insideModal && button == 0) {
            this.onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && draggingBar) {
            dragRatio = computeBarRatio(mouseX, barX, barW);
            return true;
        }
        if (this.isDragging() && button == 0) {
            if (this.getFocused() == volumeSlider && volumeSlider.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
                return true;
            }
            if (this.getFocused() == radiusSlider && radiusSlider.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.setDragging(false);
        if (button == 0 && draggingBar) {
            draggingBar = false;
            long duration = StandaloneRadioManager.getDisplayDurationMs(radioPos);
            if (duration > 0L) {
                float r = computeBarRatio(mouseX, barX, barW);
                PacketDistributor.sendToServer(new RadioControlPayload(
                        radioPos, RadioControlPayload.Action.SEEK, Math.round((double) r * duration)));
            }
            return true;
        }
        if (this.getFocused() == volumeSlider && volumeSlider.mouseReleased(mouseX, mouseY, button)) {
            return true;
        }
        if (this.getFocused() == radiusSlider && radiusSlider.mouseReleased(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (urlBox != null && !urlBox.getValue().trim().isEmpty()) {
                submitUrl();
            }
            return true;
        }
        if (urlBox != null && urlBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (urlBox != null && urlBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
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
                                          boolean paused,
                                          @Nullable Float dragRatio,
                                          int mouseX,
                                          int mouseY) {
        if (loading) {
            String placeholder = "--:--";
            graphics.drawString(font, placeholder, barX - font.width(placeholder) - 4, barY, 0xFF8FA896, false);
            graphics.drawString(font, placeholder, barX + barW + 4, barY, 0xFF8FA896, false);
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
        graphics.drawString(font, leftTime, barX - font.width(leftTime) - 4, barY, 0xFFD9E6C8, false);
        if (live) {
            graphics.drawString(font, Component.translatable("gui.durakmod.music.live"),
                    barX + barW + 4, barY, 0xFFFF6666, false);
        } else {
            String rightTime = durationMs > 0L ? formatTime(durationMs) : "--:--";
            graphics.drawString(font, rightTime, barX + barW + 4, barY, 0xFFBFDDC6, false);
        }

        boolean hovered = canSeek && mouseX >= barX - 2 && mouseX < barX + barW + 2
                && mouseY >= barY - 3 && mouseY < barY + barH + 3;
        graphics.fill(barX, barY, barX + barW, barY + barH, 0xEE07180E);
        CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, hovered ? 0xFFFFE599 : 0x88CFA24A);

        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            int fillCol = live ? 0xFFE63946 : (paused ? 0xFFCFA24A : 0xFF4BE880);
            graphics.fill(barX, barY, barX + fillW, barY + barH, fillCol);
        }
        if (canSeek) {
            int knobX = Math.max(barX + 1, Math.min(barX + barW - 2, barX + fillW));
            int knobCol = (hovered || dragRatio != null) ? 0xFFFFFFFF : 0xFFFFE599;
            graphics.fill(knobX - 2, barY - 2, knobX + 2, barY + barH + 2, knobCol);
        }
    }

    private static void renderRetroSlider(GuiGraphics graphics,
                                          int x,
                                          int y,
                                          int w,
                                          int h,
                                          double value,
                                          boolean hoveredOrFocused,
                                          Component message) {
        int border = hoveredOrFocused ? 0xFFF2D27A : 0xFFCFA24A;
        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF102918);

        int innerW = w - 2;
        int fillW = Math.round((float) value * innerW);
        if (fillW > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, 0xFF286E40);
            graphics.fill(x + 1, y + 1, x + 1 + fillW, y + 2, 0x44FFFFFF);
        }

        int thumbW = 4;
        int thumbX = x + 1 + Math.round((float) value * (innerW - thumbW));
        graphics.fill(thumbX, y + 1, thumbX + thumbW, y + h - 1, hoveredOrFocused ? 0xFFFFE599 : 0xFFCFA24A);

        Font font = Minecraft.getInstance().font;
        graphics.drawCenteredString(font, message, x + w / 2, y + (h - 8) / 2, 0xFFFFF4D2);
    }

    private static final class RadioVolumeSlider extends AbstractSliderButton {
        private final BlockPos radioPos;
        private long lastSentMs = 0L;
        private boolean dragging = false;

        RadioVolumeSlider(BlockPos radioPos, int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), StandaloneRadioManager.getVolume(radioPos));
            this.radioPos = radioPos.immutable();
            updateMessage();
        }

        void syncFromManager() {
            if (!dragging) {
                float synced = StandaloneRadioManager.getVolume(radioPos);
                if (Math.abs(synced - (float) this.value) > 0.005F) {
                    this.value = synced;
                    updateMessage();
                }
            }
        }

        @Override
        protected void updateMessage() {
            int pct = Math.round((float) this.value * 100.0F);
            if (pct <= 0) {
                setMessage(Component.translatable("gui.durakmod.music_off"));
            } else {
                setMessage(Component.translatable("gui.durakmod.music_volume", pct));
            }
        }

        @Override
        protected void applyValue() {
            float vol = (float) this.value;
            StandaloneRadioManager.setLocalVolume(radioPos, vol);
            long now = System.currentTimeMillis();
            if (now - lastSentMs >= 50L) {
                PacketDistributor.sendToServer(new RadioControlPayload(
                        radioPos, RadioControlPayload.Action.SET_VOLUME, Math.round(vol * 1000.0F)));
                lastSentMs = now;
            }
        }

        @Override
        public void onClick(double mouseX, double mouseY, int button) {
            this.dragging = true;
            super.onClick(mouseX, mouseY, button);
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            this.dragging = false;
            float vol = (float) this.value;
            PacketDistributor.sendToServer(new RadioControlPayload(
                    radioPos, RadioControlPayload.Action.SET_VOLUME, Math.round(vol * 1000.0F)));
            this.lastSentMs = System.currentTimeMillis();
            super.onRelease(mouseX, mouseY);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            renderRetroSlider(graphics, getX(), getY(), getWidth(), getHeight(),
                    this.value, isHoveredOrFocused(), getMessage());
        }
    }

    private static final class RadioRadiusSlider extends AbstractSliderButton {
        private final BlockPos radioPos;
        private long lastSentMs = 0L;
        private boolean dragging = false;

        RadioRadiusSlider(BlockPos radioPos, int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), radiusToNormalized(StandaloneRadioManager.getRadius(radioPos)));
            this.radioPos = radioPos.immutable();
            updateMessage();
        }

        private static double radiusToNormalized(int radius) {
            int clamped = Mth.clamp(radius, RadioState.MIN_RADIUS, RadioState.MAX_RADIUS);
            return (double) (clamped - RadioState.MIN_RADIUS) / (double) (RadioState.MAX_RADIUS - RadioState.MIN_RADIUS);
        }

        private int normalizedToRadius() {
            return Mth.clamp(
                    RadioState.MIN_RADIUS + (int) Math.round(this.value * (RadioState.MAX_RADIUS - RadioState.MIN_RADIUS)),
                    RadioState.MIN_RADIUS,
                    RadioState.MAX_RADIUS);
        }

        void syncFromManager() {
            if (!dragging) {
                int synced = StandaloneRadioManager.getRadius(radioPos);
                if (synced != normalizedToRadius()) {
                    this.value = radiusToNormalized(synced);
                    updateMessage();
                }
            }
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("gui.durakmod.radio.radius", normalizedToRadius()));
        }

        @Override
        protected void applyValue() {
            int radius = normalizedToRadius();
            StandaloneRadioManager.setLocalRadius(radioPos, radius);
            long now = System.currentTimeMillis();
            if (now - lastSentMs >= 50L) {
                PacketDistributor.sendToServer(new RadioControlPayload(
                        radioPos, RadioControlPayload.Action.SET_RADIUS, radius));
                lastSentMs = now;
            }
        }

        @Override
        public void onClick(double mouseX, double mouseY, int button) {
            this.dragging = true;
            super.onClick(mouseX, mouseY, button);
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            this.dragging = false;
            int radius = normalizedToRadius();
            PacketDistributor.sendToServer(new RadioControlPayload(
                    radioPos, RadioControlPayload.Action.SET_RADIUS, radius));
            this.lastSentMs = System.currentTimeMillis();
            super.onRelease(mouseX, mouseY);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            renderRetroSlider(graphics, getX(), getY(), getWidth(), getHeight(),
                    this.value, isHoveredOrFocused(), getMessage());
        }
    }
}
