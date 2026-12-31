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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Emerald-felt & brushed-gold radio deck screen for controlling a standalone {@code overdeck:radio} block,
 * featuring a rotating vinyl disc, animated equalizer, floating server-synced backend dropdown,
 * inline volume & hearing-radius sliders, and URL stream input.
 */
public class StandaloneRadioScreen extends Screen {
    private static final int MODAL_W = 340;
    private static final int MODAL_H = 220;

    private final BlockPos radioPos;

    private int modalX;
    private int modalY;
    private int barX;
    private int barY;
    private int barW;
    private int barH;

    private TableGeometry.RectHitBox backendPillBox;
    private TableGeometry.RectHitBox[] backendDropdownItems;
    private TableGeometry.RectHitBox urlFrameBox;
    private TableGeometry.RectHitBox urlClearBox;
    private TableGeometry.RectHitBox speakerBox;

    private int volTrackX;
    private int volTrackY;
    private int volTrackW;
    private int volTrackH;

    private int radTrackX;
    private int radTrackY;
    private int radTrackW;
    private int radTrackH;

    private TableButton backButton;
    private TableButton togglePauseButton;
    private TableButton forwardButton;
    private TableButton stopButton;
    private EditBox urlBox;
    private TableButton playButton;

    private boolean backendDropdownOpen = false;
    private boolean invalidWarning = false;
    private boolean suppressEditClear = false;
    private boolean userEditedUrl = false;
    private boolean draggingBar = false;
    private boolean draggingVolume = false;
    private boolean draggingRadius = false;
    private float dragRatio = 0.0F;
    private float lastNonZeroVolume = 0.75F;
    private long lastRadiusSentMs = 0L;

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
        this.modalX = this.width / 2 - MODAL_W / 2;
        this.modalY = this.height / 2 - MODAL_H / 2;
        int pad = 12;

        // Top-right backend dropdown trigger pill & menu items
        this.backendPillBox = RadioDeckChrome.computeBackendPillBox(this.modalX, this.modalY, MODAL_W);
        this.backendDropdownItems = RadioDeckChrome.computeBackendDropdownItemBoxes(this.backendPillBox);

        // Progress bar inside Now-Playing card
        this.barX = this.modalX + 70;
        this.barY = this.modalY + 72;
        this.barW = MODAL_W - 92;
        this.barH = 4;

        // Transport + Inline Volume row (modalY + 105)
        int transportY = this.modalY + 105;
        this.backButton = new TableButton(
                this.modalX + pad, transportY, 34, 18,
                Component.translatable("gui.overdeck.music.back10"),
                b -> seekByDelta(-10_000L),
                TableButton.Style.RADIO_DARK);
        this.addWidget(this.backButton);

        this.togglePauseButton = new TableButton(
                this.modalX + pad + 38, transportY, 64, 18,
                Component.translatable("gui.overdeck.music.resume_btn"),
                b -> PacketDistributor.sendToServer(new RadioControlPayload(
                        this.radioPos,
                        RadioControlPayload.Action.TOGGLE_PAUSE,
                        StandaloneRadioManager.getDisplayTimeMs(this.radioPos))),
                TableButton.Style.RADIO_DARK);
        this.addWidget(this.togglePauseButton);

        this.forwardButton = new TableButton(
                this.modalX + pad + 106, transportY, 34, 18,
                Component.translatable("gui.overdeck.music.fwd10"),
                b -> seekByDelta(10_000L),
                TableButton.Style.RADIO_DARK);
        this.addWidget(this.forwardButton);

        // Inline Volume control on the right half of the transport row
        this.speakerBox = new TableGeometry.RectHitBox(this.modalX + 162, transportY + 3, 13, 12);
        this.volTrackX = this.modalX + 178;
        this.volTrackY = transportY + 7;
        this.volTrackW = 114;
        this.volTrackH = 4;

        // URL input + Play row (modalY + 131)
        int urlRowY = this.modalY + 131;
        int urlRowH = 20;
        int playW = 70;
        int urlW = MODAL_W - pad * 2 - playW - 6;
        this.urlFrameBox = new TableGeometry.RectHitBox(this.modalX + pad, urlRowY, urlW, urlRowH);
        this.urlClearBox = new TableGeometry.RectHitBox(this.modalX + pad + urlW - 16, urlRowY, 16, urlRowH);

        this.urlBox = new EditBox(this.font, this.modalX + pad + 6, urlRowY + 6, urlW - 22, 12,
                Component.translatable("gui.overdeck.music.placeholder"));
        this.urlBox.setBordered(false);
        this.urlBox.setMaxLength(256);
        this.urlBox.setHint(Component.translatable("gui.overdeck.music.placeholder"));
        this.urlBox.setTextColor(0xFFE6F5EA);
        this.urlBox.setTextColorUneditable(0xFF7B9984);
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
                this.modalX + pad + urlW + 6, urlRowY, playW, urlRowH,
                Component.translatable("gui.overdeck.music.play"),
                b -> submitUrl(),
                TableButton.Style.RADIO_PRIMARY);
        this.addWidget(this.playButton);

        // Hearing Radius inline slider row (modalY + 160)
        int radRowY = this.modalY + 160;
        this.radTrackX = this.modalX + 78;
        this.radTrackY = radRowY + 6;
        this.radTrackW = 204;
        this.radTrackH = 4;

        // Footer right: Stop button (modalY + 188)
        int stopW = 64;
        this.stopButton = new TableButton(
                this.modalX + MODAL_W - pad - stopW, this.modalY + 188, stopW, 18,
                Component.translatable("gui.overdeck.radio.stop"),
                b -> {
                    invalidWarning = false;
                    userEditedUrl = false;
                    StandaloneRadioManager.stopLocalEngine(this.radioPos);
                    suppressEditClear = true;
                    try {
                        urlBox.setValue("");
                    } finally {
                        suppressEditClear = false;
                    }
                    updatePlayButtonState();
                    PacketDistributor.sendToServer(new RadioControlPayload(
                            this.radioPos, RadioControlPayload.Action.STOP, 0L));
                },
                TableButton.Style.RADIO_STOP);
        this.addWidget(this.stopButton);

        StandaloneRadioManager.clearLimitRejected(this.radioPos);
        updateButtonStates();
        PacketDistributor.sendToServer(new RadioRequestSyncPayload(this.radioPos));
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
        updatePlayButtonState();

        backButton.active = canSeek;
        togglePauseButton.active = backendAvailable && hasTrack && !loading && !isError;
        togglePauseButton.setMessage(Component.translatable(
                paused ? "gui.overdeck.music.resume_btn" : "gui.overdeck.music.pause_btn"));
        stopButton.active = true;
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

    private void applyRadiusFromMouse(double mouseX, boolean forceSend) {
        float ratio = computeBarRatio(mouseX, radTrackX, radTrackW);
        int radius = Mth.clamp(
                RadioState.MIN_RADIUS + Math.round(ratio * (RadioState.MAX_RADIUS - RadioState.MIN_RADIUS)),
                RadioState.MIN_RADIUS,
                RadioState.MAX_RADIUS);
        StandaloneRadioManager.setLocalRadius(radioPos, radius);
        long now = System.currentTimeMillis();
        if (forceSend || now - lastRadiusSentMs >= 50L) {
            PacketDistributor.sendToServer(new RadioControlPayload(
                    radioPos, RadioControlPayload.Action.SET_RADIUS, radius));
            lastRadiusSentMs = now;
        }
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
        RadioDeckChrome.drawHeader(
                graphics, this.font, px, py,
                Component.literal("♪ ").append(Component.translatable("gui.overdeck.radio.title")),
                backendPillBox, backendDropdownOpen, mouseX, mouseY);

        String syncedUrl = StandaloneRadioManager.getUrl(radioPos);
        YoutubeMusicPlayer.Status ytStatus = StandaloneRadioManager.getStatus(radioPos);
        boolean isPaused = StandaloneRadioManager.isPaused(radioPos);
        boolean isLoading = StandaloneRadioManager.isLoading(radioPos);
        boolean isError = invalidWarning || StandaloneRadioManager.isLimitRejected(radioPos)
                || ytStatus == YoutubeMusicPlayer.Status.ERROR;
        boolean isPlaying = !syncedUrl.isEmpty() && !isPaused && !isLoading && !isError
                && ytStatus == YoutubeMusicPlayer.Status.PLAYING;

        // Primary title line
        String statusLine;
        int statusColor;
        if (invalidWarning) {
            statusLine = Component.translatable("gui.overdeck.music.invalid_url").getString();
            statusColor = 0xFFFF7A7A;
        } else if (StandaloneRadioManager.isLimitRejected(radioPos)) {
            statusLine = Component.translatable("gui.overdeck.music.err.limit_reached").getString();
            statusColor = 0xFFFF6B6B;
        } else if (!YoutubeMusicPlayer.isBackendAvailable()) {
            String key = switch (RadioBackendState.getActiveBackend()) {
                case WATERMEDIA -> "gui.overdeck.music.need_watermedia";
                case LAVAPLAYER -> "gui.overdeck.music.need_lavaplayer";
                default -> "gui.overdeck.radio.backend.unavailable";
            };
            statusLine = Component.translatable(key).getString();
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
        } else {
            String title = StandaloneRadioManager.getTitle(radioPos);
            if (title.isEmpty()) title = syncedUrl;
            statusLine = isPaused
                    ? Component.translatable("gui.overdeck.music.now_paused", title).getString()
                    : title;
            statusColor = isPaused ? 0xFFFFE082 : 0xFFFFFFFF;
        }

        // Secondary subtitle line (error/retry details, "Set by: Player", or missing WM hint)
        String subtitle = "";
        int subtitleColor = 0xFF8FA896;
        if (!syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable() && ytStatus == YoutubeMusicPlayer.Status.RETRYING) {
            int attempt = Math.max(2, Math.min(3, StandaloneRadioManager.getAttempt(radioPos)));
            subtitle = Component.translatable("gui.overdeck.music.status.retrying", attempt).getString();
            subtitleColor = 0xFFFFE066;
        } else if (!syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable()
                && ytStatus == YoutubeMusicPlayer.Status.ERROR && StandaloneRadioManager.isErrorVisible(radioPos)) {
            AudioErrorClassifier.ErrorKind kind = StandaloneRadioManager.getErrorKind(radioPos);
            String key = (kind != null && !kind.translationKey().isEmpty())
                    ? kind.translationKey()
                    : "gui.overdeck.music.err.generic";
            subtitle = Component.translatable(key).getString();
            subtitleColor = 0xFFFF8888;
        } else if (!invalidWarning && !syncedUrl.isEmpty() && !StandaloneRadioManager.getSetBy(radioPos).isEmpty()) {
            subtitle = Component.translatable("gui.overdeck.music.set_by", StandaloneRadioManager.getSetBy(radioPos)).getString();
        } else if (!invalidWarning && !RadioBackendState.isWaterMediaAvailable()
                && RadioBackendState.getActiveBackend() == RadioAudioBackend.WATERMEDIA) {
            subtitle = Component.translatable("gui.overdeck.radio.backend.wm_missing_hint").getString();
            subtitleColor = 0xFFFFC266;
        } else if (!invalidWarning && !RadioBackendState.isLavaPlayerAvailable()
                && RadioBackendState.getActiveBackend() == RadioAudioBackend.LAVAPLAYER) {
            subtitle = Component.translatable("gui.overdeck.radio.backend.lava_missing_hint").getString();
            subtitleColor = 0xFFFFC266;
        }

        boolean showProgress = !syncedUrl.isEmpty() && YoutubeMusicPlayer.isBackendAvailable();
        RadioDeckChrome.drawNowPlayingCard(
                graphics, this.font,
                px + 12, py + 32, MODAL_W - 24, 66,
                statusLine, statusColor,
                subtitle, subtitleColor,
                isPlaying, isLoading, isError,
                showProgress,
                barX, barY, barW, barH,
                StandaloneRadioManager.getDisplayTimeMs(radioPos),
                StandaloneRadioManager.getDisplayDurationMs(radioPos),
                StandaloneRadioManager.isLive(radioPos),
                StandaloneRadioManager.canSeek(radioPos),
                isPaused,
                draggingBar ? dragRatio : null,
                StandaloneRadioManager.getActiveEngineId(radioPos),
                mouseX, mouseY);

        // Inline Volume control on the right half of the transport row
        float vol = StandaloneRadioManager.getVolume(radioPos);
        int volPct = Math.round(vol * 100.0F);
        boolean volHovered = draggingVolume
                || (mouseX >= volTrackX - 3 && mouseX < volTrackX + volTrackW + 3
                && mouseY >= volTrackY - 5 && mouseY < volTrackY + volTrackH + 5);
        RadioDeckChrome.drawSpeakerIcon(graphics, speakerBox.x() + 1, speakerBox.y() + 1, volPct <= 0, volPct < 45);
        RadioDeckChrome.drawThinSliderTrack(graphics, volTrackX, volTrackY, volTrackW, volTrackH, vol, volHovered);
        String pctText = volPct + "%";
        graphics.drawString(this.font, pctText, px + MODAL_W - 12 - this.font.width(pctText), volTrackY - 2, 0xFFD9E8DC, false);

        // Custom dark emerald URL input frame
        boolean hasUrlText = urlBox != null && !urlBox.getValue().isEmpty();
        RadioDeckChrome.drawUrlInputFrame(
                graphics, this.font,
                urlFrameBox.x(), urlFrameBox.y(), urlFrameBox.w(), urlFrameBox.h(),
                urlBox != null && urlBox.isFocused(),
                hasUrlText,
                hasUrlText && urlClearBox != null && urlClearBox.contains(mouseX, mouseY));

        // Hearing Radius inline slider row
        int radius = StandaloneRadioManager.getRadius(radioPos);
        float radRatio = (float) (Mth.clamp(radius, RadioState.MIN_RADIUS, RadioState.MAX_RADIUS) - RadioState.MIN_RADIUS)
                / (float) (RadioState.MAX_RADIUS - RadioState.MIN_RADIUS);
        boolean radHovered = draggingRadius
                || (mouseX >= radTrackX - 3 && mouseX < radTrackX + radTrackW + 3
                && mouseY >= radTrackY - 5 && mouseY < radTrackY + radTrackH + 5);
        RadioDeckChrome.drawSignalIcon(graphics, px + 13, radTrackY - 3);
        graphics.drawString(this.font, Component.translatable("gui.overdeck.radio.radius_label"),
                px + 28, radTrackY - 2, 0xFFC5DAC9, false);
        RadioDeckChrome.drawThinSliderTrack(graphics, radTrackX, radTrackY, radTrackW, radTrackH, radRatio, radHovered);
        String radText = Component.translatable("gui.overdeck.radio.radius_value", radius).getString();
        graphics.drawString(this.font, radText, px + MODAL_W - 12 - this.font.width(radText), radTrackY - 2, 0xFFD9E8DC, false);

        // Footer left: Gold sync status text
        String syncedHint = Component.translatable("gui.overdeck.radio.backend.synced_hint").getString();
        String changedBy = RadioBackendState.getChangedBy();
        if (!changedBy.isEmpty()) {
            syncedHint = syncedHint + " · " + changedBy;
        }
        graphics.drawString(this.font,
                RadioDeckChrome.clipText(this.font, syncedHint, MODAL_W - 104),
                px + 12, py + 193, 0xFFD4B86A, false);

        // Render widgets
        graphics.flush();
        backButton.render(graphics, mouseX, mouseY, partialTick);
        togglePauseButton.render(graphics, mouseX, mouseY, partialTick);
        forwardButton.render(graphics, mouseX, mouseY, partialTick);
        urlBox.render(graphics, mouseX, mouseY, partialTick);
        playButton.render(graphics, mouseX, mouseY, partialTick);
        stopButton.render(graphics, mouseX, mouseY, partialTick);

        // Render floating backend dropdown menu last so it floats above everything
        if (backendDropdownOpen) {
            RadioDeckChrome.drawBackendDropdownMenu(graphics, this.font, backendPillBox, backendDropdownItems, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Handle open backend dropdown first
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
            this.setFocused(null);
            return true;
        }

        // Progress bar scrubbing
        if (button == 0 && StandaloneRadioManager.canSeek(radioPos)
                && mouseX >= barX - 2 && mouseX < barX + barW + 2
                && mouseY >= barY - 5 && mouseY < barY + barH + 5) {
            this.setFocused(null);
            draggingBar = true;
            dragRatio = computeBarRatio(mouseX, barX, barW);
            return true;
        }

        // Speaker mute/unmute toggle
        if (button == 0 && speakerBox != null && speakerBox.contains(mouseX, mouseY)) {
            float current = StandaloneRadioManager.getVolume(radioPos);
            if (current > 0.005F) {
                lastNonZeroVolume = current;
                StandaloneRadioManager.setLocalVolume(radioPos, 0.0F);
            } else {
                StandaloneRadioManager.setLocalVolume(radioPos, lastNonZeroVolume > 0.05F ? lastNonZeroVolume : 0.75F);
            }
            return true;
        }

        // Inline Volume slider click & drag
        if (button == 0
                && mouseX >= volTrackX - 3 && mouseX < volTrackX + volTrackW + 3
                && mouseY >= volTrackY - 5 && mouseY < volTrackY + volTrackH + 5) {
            this.setFocused(null);
            draggingVolume = true;
            float vol = computeBarRatio(mouseX, volTrackX, volTrackW);
            if (vol > 0.005F) {
                lastNonZeroVolume = vol;
            }
            StandaloneRadioManager.setLocalVolume(radioPos, vol);
            return true;
        }

        // Inline Hearing Radius slider click & drag
        if (button == 0
                && mouseX >= radTrackX - 3 && mouseX < radTrackX + radTrackW + 3
                && mouseY >= radTrackY - 5 && mouseY < radTrackY + radTrackH + 5) {
            this.setFocused(null);
            draggingRadius = true;
            applyRadiusFromMouse(mouseX, false);
            return true;
        }

        // Inline clear [✕] inside URL frame
        if (button == 0 && urlClearBox != null && urlBox != null
                && !urlBox.getValue().isEmpty() && urlClearBox.contains(mouseX, mouseY)) {
            clearUrlBox();
            return true;
        }

        // Clicking anywhere in custom URL frame focuses borderless EditBox
        if (urlFrameBox != null && urlFrameBox.contains(mouseX, mouseY) && urlBox != null) {
            urlBox.mouseClicked(mouseX, mouseY, button);
            urlBox.setFocused(true);
            this.setFocused(urlBox);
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
        if (forwardButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(forwardButton);
            return true;
        }
        if (playButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(playButton);
            return true;
        }
        if (stopButton.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(stopButton);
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
        if (button == 0 && draggingVolume) {
            float vol = computeBarRatio(mouseX, volTrackX, volTrackW);
            if (vol > 0.005F) {
                lastNonZeroVolume = vol;
            }
            StandaloneRadioManager.setLocalVolume(radioPos, vol);
            return true;
        }
        if (button == 0 && draggingRadius) {
            applyRadiusFromMouse(mouseX, false);
            return true;
        }
        if (button == 0 && draggingBar) {
            dragRatio = computeBarRatio(mouseX, barX, barW);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.setDragging(false);
        if (button == 0 && draggingVolume) {
            draggingVolume = false;
            float vol = computeBarRatio(mouseX, volTrackX, volTrackW);
            if (vol > 0.005F) {
                lastNonZeroVolume = vol;
            }
            StandaloneRadioManager.setLocalVolume(radioPos, vol);
            return true;
        }
        if (button == 0 && draggingRadius) {
            draggingRadius = false;
            applyRadiusFromMouse(mouseX, true);
            return true;
        }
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
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (backendDropdownOpen) {
                backendDropdownOpen = false;
            } else {
                this.onClose();
            }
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
}
