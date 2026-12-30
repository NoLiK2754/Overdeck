package com.overdeck.core.client.radio;

import com.overdeck.core.client.audio.RadioBackendState;
import com.overdeck.core.client.audio.YoutubeMusicPlayer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.RadioDeckChrome;
import com.overdeck.core.client.ui.TableButton;
import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.RadioAudioBackend;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.overdeck.core.network.payload.RadioControlPayload;
import com.overdeck.core.network.payload.RadioRequestSyncPayload;
import com.overdeck.core.network.payload.RadioSetBackendPayload;
import com.overdeck.core.network.payload.RadioSetMusicPayload;
import com.overdeck.core.radio.RadioState;
import com.overdeck.core.registry.ModBlocks;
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
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Vintage mahogany & brass radio deck screen for controlling a standalone {@code overdeck:radio} block,
 * including server-synchronized audio backend selection, animated equalizer, quick paste/clear actions,
 * and integrated volume/radius sliders.
 */
public class StandaloneRadioScreen extends Screen {
    private static final int MODAL_W = 336;
    private static final int MODAL_H = 224;

    private final BlockPos radioPos;

    private int modalX;
    private int modalY;
    private int centerX;
    private int barX;
    private int barY;
    private int barW;
    private int barH;

    private TableGeometry.RectHitBox closeBox;
    private int backendStripX;
    private int backendStripY;
    private int backendStripW;
    private int backendStripH;
    private TableGeometry.RectHitBox[] backendSegments;

    private RadioVolumeSlider volumeSlider;
    private RadioRadiusSlider radiusSlider;
    private TableButton backButton;
    private TableButton togglePauseButton;
    private TableButton stopButton;
    private TableButton forwardButton;
    private EditBox urlBox;
    private TableButton pasteButton;
    private TableButton clearButton;
    private TableButton playButton;

    private boolean invalidWarning = false;
    private boolean suppressEditClear = false;
    private boolean userEditedUrl = false;
    private boolean draggingBar = false;
    private float dragRatio = 0.0F;

    public StandaloneRadioScreen(BlockPos radioPos) {
        super(Component.translatable("gui.overdeck.radio.title"));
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

        this.closeBox = new TableGeometry.RectHitBox(this.modalX + MODAL_W - 22, this.modalY + 7, 14, 13);

        this.barX = this.modalX + 52;
        this.barY = this.modalY + 67;
        this.barW = MODAL_W - 104;
        this.barH = 7;

        int pad = 12;
        int innerW = MODAL_W - pad * 2;

        // Transport row (y + 85)
        int transportY = this.modalY + 85;
        int totalTransportW = 44 + 4 + 78 + 4 + 64 + 4 + 44;
        int tx = this.centerX - totalTransportW / 2;

        this.backButton = new TableButton(
                tx, transportY, 44, 18,
                Component.translatable("gui.overdeck.music.back10"),
                b -> seekByDelta(-10_000L),
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.backButton);

        this.togglePauseButton = new TableButton(
                tx + 48, transportY, 78, 18,
                Component.translatable("gui.overdeck.music.resume_btn"),
                b -> PacketDistributor.sendToServer(new RadioControlPayload(
                        this.radioPos,
                        RadioControlPayload.Action.TOGGLE_PAUSE,
                        StandaloneRadioManager.getDisplayTimeMs(this.radioPos))),
                TableButton.Style.EMERALD);
        this.addWidget(this.togglePauseButton);

        this.stopButton = new TableButton(
                tx + 130, transportY, 64, 18,
                Component.translatable("gui.overdeck.radio.stop"),
                b -> {
                    invalidWarning = false;
                    StandaloneRadioManager.clearPlaybackError(this.radioPos);
                    PacketDistributor.sendToServer(new RadioControlPayload(
                            this.radioPos, RadioControlPayload.Action.STOP, 0L));
                },
                TableButton.Style.CRIMSON);
        this.addWidget(this.stopButton);

        this.forwardButton = new TableButton(
                tx + 198, transportY, 44, 18,
                Component.translatable("gui.overdeck.music.fwd10"),
                b -> seekByDelta(10_000L),
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.forwardButton);

        // URL input + Paste + Clear + Play row (y + 109)
        int urlRowY = this.modalY + 109;
        int playW = 62;
        int clearW = 18;
        int pasteW = 36;
        int urlW = innerW - playW - clearW - pasteW - 9;

        this.urlBox = new EditBox(this.font, this.modalX + pad, urlRowY, urlW, 18,
                Component.translatable("gui.overdeck.music.placeholder"));
        this.urlBox.setMaxLength(256);
        this.urlBox.setHint(Component.translatable("gui.overdeck.music.placeholder"));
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

        int pasteX = this.modalX + pad + urlW + 3;
        this.pasteButton = new TableButton(
                pasteX, urlRowY, pasteW, 18,
                Component.translatable("gui.overdeck.radio.paste"),
                b -> pasteFromClipboard(),
                TableButton.Style.WOOD_GOLD);
        this.addWidget(this.pasteButton);

        int clearX = pasteX + pasteW + 3;
        this.clearButton = new TableButton(
                clearX, urlRowY, clearW, 18,
                Component.translatable("gui.overdeck.radio.clear"),
                b -> clearUrlBox(),
                TableButton.Style.CRIMSON);
        this.addWidget(this.clearButton);

        int playX = clearX + clearW + 3;
        this.playButton = new TableButton(
                playX, urlRowY, playW, 18,
                Component.translatable("gui.overdeck.music.play"),
                b -> submitUrl(),
                TableButton.Style.EMERALD);
        this.addWidget(this.playButton);

        // Server-synchronized backend selector strip (y + 153)
        this.backendStripX = this.modalX + pad;
        this.backendStripY = this.modalY + 153;
        this.backendStripW = innerW;
        this.backendStripH = 24;
        this.backendSegments = RadioDeckChrome.computeBackendSegments(
                backendStripX, backendStripY, backendStripW, backendStripH);

        // Integrated Volume & Radius sliders inside the bottom deck (y + 183)
        int sliderY = this.modalY + 183;
        int sliderH = 18;
        int sliderW = (innerW - 8) / 2;
        this.volumeSlider = new RadioVolumeSlider(this.radioPos, this.modalX + pad, sliderY, sliderW, sliderH);
        this.radiusSlider = new RadioRadiusSlider(this.radioPos, this.modalX + pad + sliderW + 8, sliderY, sliderW, sliderH);
        this.addWidget(this.volumeSlider);
        this.addWidget(this.radiusSlider);

        StandaloneRadioManager.clearLimitRejected(this.radioPos);
        updateButtonStates();
        PacketDistributor.sendToServer(new RadioRequestSyncPayload(this.radioPos));
    }

    private void pasteFromClipboard() {
        Minecraft mc = Minecraft.getInstance();
        String clip = mc.keyboardHandler.getClipboard();
        if (clip != null && !clip.isBlank()) {
            userEditedUrl = true;
            invalidWarning = false;
            StandaloneRadioManager.clearPlaybackError(this.radioPos);
            urlBox.setValue(clip.trim());
            urlBox.setFocused(true);
            this.setFocused(urlBox);
            updatePlayButtonState();
        }
    }

    private void clearUrlBox() {
        userEditedUrl = true;
        invalidWarning = false;
        StandaloneRadioManager.clearPlaybackError(this.radioPos);
        urlBox.setValue("");
        urlBox.setFocused(true);
        this.setFocused(urlBox);
        updatePlayButtonState();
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
        boolean backendAvailable = YoutubeMusicPlayer.isBackendAvailable();
        boolean hasTrack = StandaloneRadioManager.hasTrack(radioPos);
        boolean loading = StandaloneRadioManager.isLoading(radioPos);
        boolean ready = StandaloneRadioManager.isTrackReady(radioPos);
        boolean isError = StandaloneRadioManager.getStatus(radioPos) == YoutubeMusicPlayer.Status.ERROR;
        boolean canSeek = ready && StandaloneRadioManager.canSeek(radioPos);
        boolean paused = StandaloneRadioManager.isPaused(radioPos);

        urlBox.active = true;
        pasteButton.active = true;
        clearButton.active = !urlBox.getValue().isEmpty();
        updatePlayButtonState();

        backButton.active = canSeek;
        togglePauseButton.active = backendAvailable && hasTrack && !loading && !isError;
        togglePauseButton.setMessage(Component.translatable(
                paused ? "gui.overdeck.music.resume_btn" : "gui.overdeck.music.pause_btn"));
        stopButton.active = hasTrack || loading || ready;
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
        StandaloneRadioManager.notifyOptimisticSeek(radioPos, target);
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
        RadioDeckChrome.drawChassis(graphics, px, py, MODAL_W, MODAL_H);

        String activeEngine = StandaloneRadioManager.getActiveEngineId(radioPos);
        RadioDeckChrome.drawHeader(
                graphics, this.font, px, py, MODAL_W,
                Component.literal("♪ ").append(Component.translatable("gui.overdeck.radio.title")),
                activeEngine,
                closeBox.contains(mouseX, mouseY),
                closeBox);

        String syncedUrl = StandaloneRadioManager.getUrl(radioPos);
        YoutubeMusicPlayer.Status ytStatus = StandaloneRadioManager.getStatus(radioPos);
        boolean isPlaying = !syncedUrl.isEmpty() && !StandaloneRadioManager.isPaused(radioPos)
                && ytStatus == YoutubeMusicPlayer.Status.PLAYING;
        boolean isLoading = StandaloneRadioManager.isLoading(radioPos);
        boolean isError = invalidWarning || StandaloneRadioManager.isLimitRejected(radioPos)
                || ytStatus == YoutubeMusicPlayer.Status.ERROR;

        String statusLine;
        int statusColor;
        if (invalidWarning) {
            statusLine = Component.translatable("gui.overdeck.music.invalid_url").getString();
            statusColor = 0xFFFF7A7A;
        } else if (StandaloneRadioManager.isLimitRejected(radioPos)) {
            statusLine = Component.translatable("gui.overdeck.music.err.limit_reached").getString();
            statusColor = 0xFFFF6B6B;
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            statusLine = RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA
                    ? Component.translatable("gui.overdeck.music.need_watermedia").getString()
                    : Component.translatable("gui.overdeck.radio.backend.unavailable").getString();
            statusColor = 0xFFFFC266;
        } else if (syncedUrl.isEmpty()) {
            statusLine = Component.translatable("gui.overdeck.radio.idle").getString();
            statusColor = 0xFF9EBBA6;
        } else if (ytStatus == YoutubeMusicPlayer.Status.LOADING || ytStatus == YoutubeMusicPlayer.Status.RETRYING) {
            statusLine = Component.translatable("gui.overdeck.music.now_loading").getString();
            statusColor = 0xFFFFE082;
        } else if (ytStatus == YoutubeMusicPlayer.Status.ERROR) {
            statusLine = Component.translatable("gui.overdeck.music.now_error").getString();
            statusColor = 0xFFFF6B6B;
        } else if (StandaloneRadioManager.isPaused(radioPos)) {
            String title = StandaloneRadioManager.getTitle(radioPos);
            if (title.isEmpty()) title = syncedUrl;
            statusLine = Component.translatable("gui.overdeck.music.now_paused", title).getString();
            statusColor = 0xFFFFE082;
        } else if (ytStatus == YoutubeMusicPlayer.Status.PLAYING) {
            String title = StandaloneRadioManager.getTitle(radioPos);
            if (title.isEmpty()) title = syncedUrl;
            statusLine = Component.translatable("gui.overdeck.music.now_playing", title).getString();
            statusColor = 0xFF8CFFAE;
        } else {
            statusLine = syncedUrl;
            statusColor = 0xFFBFDDC6;
        }

        String setBy = StandaloneRadioManager.getSetBy(radioPos);
        String subtitle = "";
        int subtitleColor = 0xFF8FA896;
        if (!syncedUrl.isEmpty() && !setBy.isEmpty()) {
            subtitle = Component.translatable("gui.overdeck.music.set_by", setBy).getString();
        } else if (!RadioBackendState.isWaterMediaAvailable()
                && RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA) {
            subtitle = Component.translatable("gui.overdeck.radio.backend.wm_missing_hint").getString();
            subtitleColor = 0xFFFFC266;
        }

        RadioDeckChrome.drawDisplayPanel(
                graphics, this.font,
                px + 12, py + 31, MODAL_W - 24, 48,
                statusLine, statusColor,
                subtitle, subtitleColor,
                isPlaying, isLoading, isError);

        if (!syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable()) {
            RadioDeckChrome.drawProgressTrack(
                    graphics, this.font,
                    barX, barY, barW, barH,
                    StandaloneRadioManager.getDisplayTimeMs(radioPos),
                    StandaloneRadioManager.getDisplayDurationMs(radioPos),
                    isLoading,
                    StandaloneRadioManager.isLive(radioPos),
                    StandaloneRadioManager.canSeek(radioPos),
                    StandaloneRadioManager.isPaused(radioPos),
                    draggingBar ? dragRatio : null,
                    mouseX, mouseY,
                    0);
        }

        // Server-wide backend selector
        RadioDeckChrome.drawBackendSelector(
                graphics, this.font,
                backendStripX, backendStripY, backendStripW, backendStripH,
                backendSegments, mouseX, mouseY);

        // Footer synced note
        String syncedHint = Component.translatable("gui.overdeck.radio.backend.synced_hint").getString();
        String changedBy = RadioBackendState.getChangedBy();
        if (!changedBy.isEmpty()) {
            syncedHint = syncedHint + " · " + changedBy;
        }
        graphics.drawCenteredString(this.font,
                RadioDeckChrome.clipText(this.font, syncedHint, MODAL_W - 28),
                this.centerX, py + MODAL_H - 16, 0xFF6F8F79);

        graphics.flush();
        backButton.render(graphics, mouseX, mouseY, partialTick);
        togglePauseButton.render(graphics, mouseX, mouseY, partialTick);
        stopButton.render(graphics, mouseX, mouseY, partialTick);
        forwardButton.render(graphics, mouseX, mouseY, partialTick);
        urlBox.render(graphics, mouseX, mouseY, partialTick);
        pasteButton.render(graphics, mouseX, mouseY, partialTick);
        clearButton.render(graphics, mouseX, mouseY, partialTick);
        playButton.render(graphics, mouseX, mouseY, partialTick);

        renderInputFeedback(graphics, this.font, px + 14, py + 131, MODAL_W - 28, syncedUrl);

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
            msg = Component.translatable("gui.overdeck.music.invalid_url");
            color = 0xFFFF6B6B;
        } else if (StandaloneRadioManager.isLimitRejected(radioPos)) {
            msg = Component.translatable("gui.overdeck.music.err.limit_reached");
            color = 0xFFFF6B6B;
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            msg = RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA
                    ? Component.translatable("gui.overdeck.music.need_watermedia")
                    : Component.translatable("gui.overdeck.radio.backend.unavailable");
            color = 0xFFFFC266;
        } else if (!syncedUrl.isEmpty()) {
            YoutubeMusicPlayer.Status st = StandaloneRadioManager.getStatus(radioPos);
            if (st == YoutubeMusicPlayer.Status.LOADING) {
                msg = Component.translatable("gui.overdeck.music.status.loading");
                color = 0xFFCCCCCC;
            } else if (st == YoutubeMusicPlayer.Status.RETRYING) {
                int attempt = Math.max(2, Math.min(3, StandaloneRadioManager.getAttempt(radioPos)));
                msg = Component.translatable("gui.overdeck.music.status.retrying", attempt);
                color = 0xFFFFE066;
            } else if (st == YoutubeMusicPlayer.Status.ERROR && StandaloneRadioManager.isErrorVisible(radioPos)) {
                AudioErrorClassifier.ErrorKind kind = StandaloneRadioManager.getErrorKind(radioPos);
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

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && closeBox != null && closeBox.contains(mouseX, mouseY)) {
            this.onClose();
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
        if (pasteButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(pasteButton);
            return true;
        }
        if (clearButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(clearButton);
            return true;
        }
        if (playButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(playButton);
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
                long target = Math.round((double) r * duration);
                StandaloneRadioManager.notifyOptimisticSeek(radioPos, target);
                PacketDistributor.sendToServer(new RadioControlPayload(
                        radioPos, RadioControlPayload.Action.SEEK, target));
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

    private static final class RadioVolumeSlider extends AbstractSliderButton {
        private final BlockPos radioPos;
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
                setMessage(Component.translatable("gui.overdeck.music_off"));
            } else {
                setMessage(Component.translatable("gui.overdeck.music_volume", pct));
            }
        }

        @Override
        protected void applyValue() {
            StandaloneRadioManager.setLocalVolume(radioPos, (float) this.value);
        }

        @Override
        public void onClick(double mouseX, double mouseY, int button) {
            this.dragging = true;
            super.onClick(mouseX, mouseY, button);
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            this.dragging = false;
            StandaloneRadioManager.setLocalVolume(radioPos, (float) this.value);
            super.onRelease(mouseX, mouseY);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            RadioDeckChrome.drawRetroSlider(graphics, Minecraft.getInstance().font,
                    getX(), getY(), getWidth(), getHeight(),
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
            setMessage(Component.translatable("gui.overdeck.radio.radius", normalizedToRadius()));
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
            RadioDeckChrome.drawRetroSlider(graphics, Minecraft.getInstance().font,
                    getX(), getY(), getWidth(), getHeight(),
                    this.value, isHoveredOrFocused(), getMessage());
        }
    }
}
