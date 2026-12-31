package com.overdeck.games.kozel.client;

import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.client.ModKeyMappings;
import com.overdeck.core.client.TableGameView;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.core.client.ui.GameInfoModal;
import com.overdeck.core.client.ui.LobbyGameShowcasePanel;
import com.overdeck.core.client.ui.TableButton;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.games.kozel.KozelGameModule;
import com.overdeck.games.kozel.engine.KozelAction;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelEvent;
import com.overdeck.games.kozel.engine.KozelPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Edge-only HUD, lobby showcase, and 3D click/double-click controller for 24-card Kozel
 * hosted inside {@code TableScreen}.
 */
public final class KozelTableView implements TableGameView<KozelClientSnapshot> {
    private static final long DOUBLE_CLICK_WINDOW_NS = 380_000_000L;

    private Context context;
    private final LobbyGameShowcasePanel lobbyShowcase = new LobbyGameShowcasePanel();
    private final GameInfoModal gameInfoModal = new GameInfoModal();
    private final KozelNotepadModal notepadModal = new KozelNotepadModal();

    private TableButton nextMatchButton;
    private TableButton newGameButton;
    private TableButton returnLobbyButton;
    private TableButton voteReplaceBotButton;
    private TableButton abortPausedButton;

    private boolean chromeModalOpen = false;
    private int spectatorPreviewCatalogIndex = -1;
    private int selectedCardId = -1;
    private int lastClickedCardId = -1;
    private long lastCardClickNs = 0L;
    @Nullable
    private KozelClientSnapshot latestSnapshot;

    private boolean isEffectiveSpectator(@Nullable KozelClientSnapshot snap) {
        if (snap == null || snap.spectator()) return true;
        Minecraft mc = Minecraft.getInstance();
        return !TableBlockEntity.isClientValidSeatedPlayer(mc.level, context.tablePos(), mc.player);
    }

    private void setSelectedCardId(int cardId) {
        this.selectedCardId = cardId;
        KozelTable3DInteraction.setSelectedCardId(cardId);
    }

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        TableGeometry geo = context.geometry();
        KozelTable3DInteraction.setActiveTable(context.tablePos());

        int finY = geo.bottomMusicY - 30;
        this.nextMatchButton = new TableButton(geo.centerX - 140, finY, 108, 19,
                Component.translatable("gui.overdeck.kozel.button.next_match"),
                b -> context.sendAction(KozelAction.simple(KozelAction.ActionType.NEXT_MATCH)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.nextMatchButton);

        this.newGameButton = new TableButton(geo.centerX - 28, finY, 82, 19,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> context.sendAction(KozelAction.simple(KozelAction.ActionType.NEW_GAME)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.newGameButton);

        this.returnLobbyButton = new TableButton(geo.centerX + 58, finY, 82, 19,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> context.sendAction(KozelAction.simple(KozelAction.ActionType.RETURN_TO_LOBBY)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.returnLobbyButton);

        this.voteReplaceBotButton = new TableButton(geo.centerX - 122, geo.centerY + 18, 120, 20,
                Component.translatable("gui.overdeck.button.continue_with_bot"),
                b -> context.sendAction(KozelAction.simple(KozelAction.ActionType.VOTE_REPLACE_BOT)),
                TableButton.Style.EMERALD);
        context.addOverlayWidget(this.voteReplaceBotButton);

        this.abortPausedButton = new TableButton(geo.centerX + 4, geo.centerY + 18, 118, 20,
                Component.translatable("gui.overdeck.button.abort_match"),
                b -> context.sendAction(KozelAction.simple(KozelAction.ActionType.ABORT_PAUSED)),
                TableButton.Style.CRIMSON);
        context.addOverlayWidget(this.abortPausedButton);
    }

    @Override
    public void onClosed() {
        notepadModal.close();
        KozelTable3DInteraction.clearViewState();
    }

    @Override
    public void onSnapshotUpdated(@Nullable KozelClientSnapshot snapshot) {
        this.latestSnapshot = snapshot;
        if (snapshot == null || !snapshot.canPlayCard()
                || (selectedCardId >= 0 && !snapshot.legalCardIds().contains(selectedCardId))) {
            setSelectedCardId(-1);
        }
        KozelTable3DInteraction.setLatestSnapshot(snapshot);
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        if (event instanceof KozelEvent ke) {
            var sm = Minecraft.getInstance().getSoundManager();
            switch (ke.type()) {
                case CARD_PLAYED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.05F, 0.72F));
                case TRICK_WON -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.18F, 0.72F));
                case ROUND_ENDED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.24F, 0.85F));
                case MATCH_ENDED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.32F, 0.95F));
            }
        }
    }

    @Override
    public void updateButtonStates(@Nullable KozelClientSnapshot snap, boolean chromeModalOpen) {
        this.chromeModalOpen = chromeModalOpen;
        if (nextMatchButton == null) return;
        if (snap == null || chromeModalOpen) {
            setAllVisible(false);
            return;
        }
        this.latestSnapshot = snap;
        boolean spectator = isEffectiveSpectator(snap);
        if (snap.phase() != KozelPhase.LOBBY || !spectator) {
            spectatorPreviewCatalogIndex = -1;
        }

        boolean fin = snap.phase() == KozelPhase.MATCH_END;
        nextMatchButton.visible = fin && !spectator;
        nextMatchButton.active = fin && !spectator;
        if (fin && snap.autoContinueTicks() > 0) {
            int secs = Math.max(1, (snap.autoContinueTicks() + 19) / 20);
            nextMatchButton.setMessage(Component.translatable("gui.overdeck.button.continue_countdown", secs));
        } else {
            nextMatchButton.setMessage(Component.translatable("gui.overdeck.kozel.button.next_match"));
        }
        newGameButton.visible = fin && !spectator;
        newGameButton.active = fin && !spectator;
        returnLobbyButton.visible = fin && !spectator;
        returnLobbyButton.active = fin && !spectator;

        boolean paused = snap.phase() == KozelPhase.PAUSED;
        voteReplaceBotButton.visible = paused && !spectator;
        voteReplaceBotButton.active = paused && !spectator;
        abortPausedButton.visible = paused && !spectator;
        abortPausedButton.active = paused && !spectator;
    }

    private void setAllVisible(boolean v) {
        nextMatchButton.visible = v;
        newGameButton.visible = v;
        returnLobbyButton.visible = v;
        voteReplaceBotButton.visible = v;
        abortPausedButton.visible = v;
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable KozelClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        if (snap == null) return;
        this.latestSnapshot = snap;
        boolean block3D = chromeModalOpen || isEffectiveSpectator(snap)
                || snap.phase() == KozelPhase.LOBBY
                || snap.phase() == KozelPhase.PAUSED
                || snap.phase() == KozelPhase.MATCH_END
                || gameInfoModal.isOpen()
                || notepadModal.isOpen();
        KozelTable3DInteraction.setLatestSnapshot(snap);
        KozelTable3DInteraction.updateHover(mouseX, mouseY, block3D);

        if (snap.phase() == KozelPhase.LOBBY) {
            notepadModal.close();
            if (!chromeModalOpen) {
                renderLobbyShowcase(graphics, font, snap, mouseX, mouseY);
            }
            return;
        }

        if (!chromeModalOpen) {
            renderMatchHud(graphics, font, snap, mouseX, mouseY);
            if (snap.phase() == KozelPhase.MATCH_END) {
                renderMatchEndPanel(graphics, font, snap);
            }
        }
    }

    @Override
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable KozelClientSnapshot snap,
                                  int mouseX, int mouseY, float partialTick) {
        if (gameInfoModal.isOpen()) {
            gameInfoModal.render(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (snap != null && !chromeModalOpen && snap.phase() != KozelPhase.LOBBY && notepadModal.isOpen()) {
            notepadModal.renderModal(graphics, font, context.geometry(), snap, mouseX, mouseY);
            return;
        }
        if (snap != null && !chromeModalOpen && snap.phase() == KozelPhase.PAUSED) {
            renderPausedOverlay(graphics, font, snap);
        }
    }

    private void renderMatchHud(GuiGraphics graphics, Font font, KozelClientSnapshot snap, int mouseX, int mouseY) {
        TableGeometry geo = context.geometry();

        // Top-center compact status pill
        Component statusText = formatStatus(snap);
        int stW = Math.max(120, font.width(statusText) + 18);
        int stX = geo.centerX - stW / 2;
        int stY = 8;
        graphics.fill(stX, stY, stX + stW, stY + 18, 0xBB161B22);
        graphics.renderOutline(stX, stY, stW, 18, 0xAA6A5A3A);
        graphics.drawCenteredString(font, statusText, geo.centerX, stY + 5, 0xFFEFE6D0);

        // Top-left interactive Score Notepad icon
        notepadModal.renderIconButton(graphics, font, snap, mouseX, mouseY);
    }

    private void renderMatchEndPanel(GuiGraphics graphics, Font font, KozelClientSnapshot snap) {
        TableGeometry geo = context.geometry();
        int w = 260;
        int h = 84;
        int x = geo.centerX - w / 2;
        int y = geo.bottomMusicY - h - 38;
        graphics.fill(x, y, x + w, y + h, 0xDD151A20);
        graphics.renderOutline(x, y, w, h, 0xFFD4AF37);

        int winTeam = snap.winningTeamIndex() >= 0 ? snap.winningTeamIndex() : 0;
        int loseTeam = 1 - winTeam;
        int losePen = loseTeam == 0 ? snap.team0Penalty() : snap.team1Penalty();
        int limit = snap.scoreLimit().getPoints();

        Component title = Component.translatable("gui.overdeck.kozel.match_end.winner", winTeam + 1);
        Component kozelLine = Component.translatable("gui.overdeck.kozel.match_end.kozel", loseTeam + 1, losePen, limit);
        graphics.drawCenteredString(font, title, geo.centerX, y + 12, 0xFF77E6A0);
        graphics.drawCenteredString(font, kozelLine, geo.centerX, y + 28, 0xFFFF9070);

        StringBuilder team0Names = new StringBuilder();
        StringBuilder team1Names = new StringBuilder();
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            String localized = BotNameLocalizer.localize(pv.uuid(), pv.name());
            StringBuilder target = pv.teamIndex() == 0 ? team0Names : team1Names;
            if (!target.isEmpty()) target.append(" & ");
            target.append(localized);
        }
        graphics.drawCenteredString(font,
                Component.literal("1: " + team0Names + " (" + snap.team0Penalty() + ")"),
                geo.centerX, y + 48, 0xFFC5F0D4);
        graphics.drawCenteredString(font,
                Component.literal("2: " + team1Names + " (" + snap.team1Penalty() + ")"),
                geo.centerX, y + 62, 0xFFC5DDF7);
    }

    private void renderPausedOverlay(GuiGraphics graphics, Font font, KozelClientSnapshot snap) {
        TableGeometry geo = context.geometry();
        int w = 276;
        int h = 88;
        int x = geo.centerX - w / 2;
        int y = geo.centerY - h / 2 - 6;
        graphics.fill(x, y, x + w, y + h, 0xE014171D);
        graphics.renderOutline(x, y, w, h, 0xFFD4AF37);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.status.paused_player_left",
                        BotNameLocalizer.localize(null, snap.pausedMissingNames())),
                geo.centerX, y + 12, 0xFFFFD866);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.pause.votes",
                        snap.pauseReplaceVoteCount(), snap.pauseReplaceVotesRequired()),
                geo.centerX, y + 28, 0xFFCCCCCC);
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable KozelClientSnapshot snap,
                               int mouseX, int mouseY) {
        if (gameInfoModal.isOpen() || chromeModalOpen || snap == null) return;
        if (snap.phase() == KozelPhase.LOBBY) {
            lobbyShowcase.renderTooltips(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (notepadModal.isOpen()) {
            return;
        }
        if (notepadModal.isHoveringIcon(mouseX, mouseY)) {
            notepadModal.renderIconTooltip(graphics, font, snap, mouseX, mouseY);
            return;
        }
        if (snap.phase().isActivePlay() && KozelTable3DInteraction.isHoveredSortButton3D()) {
            List<Component> lines = List.of(
                    Component.translatable("gui.overdeck.tooltip.sort_3d_lmb",
                            ModKeyMappings.getManualSortHandDisplayName(),
                            Component.translatable(KozelTable3DInteraction.isSortModeActive()
                                    ? "gui.overdeck.toggle.on" : "gui.overdeck.toggle.off")),
                    Component.translatable("gui.overdeck.tooltip.sort_3d_auto", ModKeyMappings.getSortHandDisplayName())
            );
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private Component formatStatus(KozelClientSnapshot snap) {
        String key = snap.statusKey();
        if (key == null || key.isEmpty()) {
            return Component.empty();
        }
        String arg1 = BotNameLocalizer.localize(null, snap.statusArg1());
        String arg2 = BotNameLocalizer.localize(null, snap.statusArg2());
        if (!arg2.isEmpty()) {
            return Component.translatable(key, arg1, arg2);
        }
        if (!arg1.isEmpty()) {
            return Component.translatable(key, arg1);
        }
        return Component.translatable(key);
    }

    @Override
    public void onMenuReturnToLobby() {
        context.sendAction(KozelAction.simple(KozelAction.ActionType.RETURN_TO_LOBBY));
    }

    @Override
    public void onMenuNewGame() {
        context.sendAction(KozelAction.simple(KozelAction.ActionType.NEW_GAME));
    }

    @Override
    public boolean mouseClickedModal(@Nullable KozelClientSnapshot snap, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseClicked(context.geometry(), mouseX, mouseY, button);
        }
        if (snap != null && !chromeModalOpen && snap.phase() != KozelPhase.LOBBY && notepadModal.isOpen()) {
            return notepadModal.mouseClicked(context.geometry(), mouseX, mouseY, button);
        }
        if (snap != null && snap.phase() == KozelPhase.PAUSED) {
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
    public boolean mouseClicked(@Nullable KozelClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (snap != null && snap.phase() == KozelPhase.LOBBY && !chromeModalOpen) {
            boolean spectator = isEffectiveSpectator(snap);
            int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
            LobbyGameShowcasePanel.Callbacks cbs = lobbyCallbacks(spectator);
            List<LobbyGameShowcasePanel.SettingDisplayItem> settings = buildLobbySettings(snap, displayIdx, spectator);
            if (lobbyShowcase.handleSettingsClick(context.geometry(), mouseX, mouseY, settings, cbs)) {
                return true;
            }
            return lobbyShowcase.mouseClicked(context.geometry(), mouseX, mouseY, button, cbs);
        }
        if (button == 0 && snap != null && !chromeModalOpen && snap.phase() != KozelPhase.LOBBY
                && notepadModal.mouseClicked(context.geometry(), mouseX, mouseY, button)) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.15F, 0.7F));
            return true;
        }
        if (button != 0 || snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay()) {
            return false;
        }
        KozelTable3DInteraction.setLatestSnapshot(snap);
        KozelTable3DInteraction.updateHover(mouseX, mouseY, false);

        if (KozelTable3DInteraction.isHoveredSortButton3D()) {
            toggleHandSortMode(snap);
            return true;
        }
        if (KozelTable3DInteraction.isSortModeActive()) {
            int cardId = KozelTable3DInteraction.getHoveredHandCardId();
            if (cardId >= 0 && KozelTable3DInteraction.beginHandDrag(cardId)) {
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.1F, 0.65F));
            }
            return true;
        }

        if (!snap.canPlayCard()) {
            return false;
        }

        // 1. Click a legal card in hand: select on first click, play immediately on double-click
        int handCardId = KozelTable3DInteraction.getHoveredHandCardId();
        if (handCardId >= 0) {
            if (!snap.legalCardIds().contains(handCardId)) {
                return true;
            }
            long nowNs = System.nanoTime();
            if (handCardId == lastClickedCardId && (nowNs - lastCardClickNs) <= DOUBLE_CLICK_WINDOW_NS) {
                context.sendAction(KozelAction.withValue(KozelAction.ActionType.PLAY_CARD, handCardId));
                setSelectedCardId(-1);
                lastClickedCardId = -1;
                lastCardClickNs = 0L;
                return true;
            }
            lastClickedCardId = handCardId;
            lastCardClickNs = nowNs;
            setSelectedCardId(selectedCardId == handCardId ? -1 : handCardId);
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.0F, 0.75F));
            return true;
        }

        // 2. Click the center drop zone with a selected legal card to play it
        if (KozelTable3DInteraction.isHoveredCenterDrop()
                && selectedCardId >= 0 && snap.legalCardIds().contains(selectedCardId)) {
            context.sendAction(KozelAction.withValue(KozelAction.ActionType.PLAY_CARD, selectedCardId));
            setSelectedCardId(-1);
            lastClickedCardId = -1;
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseDragged(@Nullable KozelClientSnapshot snap, double mouseX, double mouseY, int button,
                                double dragX, double dragY) {
        if (button != 0 || snap == null || isEffectiveSpectator(snap) || !KozelTable3DInteraction.isDraggingHandCard()) {
            return false;
        }
        KozelTable3DInteraction.setLatestSnapshot(snap);
        KozelTable3DInteraction.updateHover(mouseX, mouseY, false);
        int hoveredCardId = KozelTable3DInteraction.getHoveredHandCardId();
        if (hoveredCardId >= 0 && KozelTable3DInteraction.dragHandOver(hoveredCardId)) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.25F, 0.45F));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@Nullable KozelClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button == 0 && KozelTable3DInteraction.isDraggingHandCard()) {
            KozelTable3DInteraction.endHandDrag();
            return true;
        }
        return false;
    }

    @Override
    public boolean toggleHandSortMode(@Nullable KozelClientSnapshot snap) {
        if (KozelTable3DInteraction.isSortModeActive()) {
            KozelTable3DInteraction.setSortModeActive(false);
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.95F, 0.7F));
            updateButtonStates(snap, chromeModalOpen);
            return true;
        }
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.viewerHand().size() <= 1) {
            return false;
        }
        boolean active = KozelTable3DInteraction.toggleSortMode();
        if (active) {
            setSelectedCardId(-1);
        }
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), active ? 1.25F : 0.95F, 0.7F));
        updateButtonStates(snap, chromeModalOpen);
        return true;
    }

    @Override
    public boolean autoSortHand(@Nullable KozelClientSnapshot snap) {
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.viewerHand().size() <= 1) {
            return false;
        }
        KozelTable3DInteraction.autoSortHand(snap);
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.2F, 0.7F));
        return true;
    }

    @Override
    public boolean mouseScrolled(@Nullable KozelClientSnapshot snap, double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        if (snap != null && snap.phase() == KozelPhase.LOBBY) {
            return lobbyShowcase.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        return false;
    }

    @Override
    public boolean keyPressed(@Nullable KozelClientSnapshot snap, int keyCode, int scanCode, int modifiers) {
        if (notepadModal.keyPressed(keyCode)) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && KozelTable3DInteraction.isSortModeActive()) {
            KozelTable3DInteraction.setSortModeActive(false);
            return true;
        }
        return gameInfoModal.keyPressed(keyCode);
    }

    private void renderLobbyShowcase(GuiGraphics graphics, Font font, KozelClientSnapshot snap, int mouseX, int mouseY) {
        boolean spectator = isEffectiveSpectator(snap);
        int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
        CardGameDescriptor selected = GameCatalogRegistry.getByIndex(displayIdx);
        boolean canStart = !spectator && selected != null && selected.playable() && snap.players().size() == 4;

        Component disabledReason = null;
        if (spectator) {
            disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_spectator");
        } else if (!canStart) {
            if (selected != null && !selected.playable()) {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_soon");
            } else {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_players");
            }
        }
        lobbyShowcase.render(graphics, font, context.geometry(),
                displayIdx,
                buildLobbySettings(snap, displayIdx, spectator),
                buildLobbySeats(snap),
                snap.players().size(),
                false,
                false,
                canStart,
                spectator,
                disabledReason,
                mouseX, mouseY,
                gameInfoModal.isOpen());

        // Clear 2v2 Team Roster Bar directly below the lobby showcase when Kozel is selected
        if (selected != null && Objects.equals(selected.id(), KozelGameModule.GAME_ID) && !snap.players().isEmpty()) {
            renderLobbyTeamRosterBar(graphics, font, snap);
        }
    }

    private void renderLobbyTeamRosterBar(GuiGraphics graphics, Font font, KozelClientSnapshot snap) {
        TableGeometry geo = context.geometry();
        int barW = Math.min(372, geo.screenW - 24);
        int barH = 26;
        int bx = geo.centerX - barW / 2;
        int by = Math.min(geo.bottomMusicY - barH - 6, geo.screenH - barH - 36);

        graphics.fill(bx + 2, by + 2, bx + barW + 2, by + barH + 2, 0x77000000);
        graphics.fillGradient(bx, by, bx + barW, by + barH, 0xEE103621, 0xF4081B10);
        graphics.renderOutline(bx, by, barW, barH, 0xFFCFA24A);

        int halfW = barW / 2 - 14;
        // Team 1 (left, emerald)
        graphics.fill(bx + 2, by + 2, bx + 2 + halfW, by + barH - 2, 0x3334B866);
        // Team 2 (right, sapphire)
        graphics.fill(bx + barW - 2 - halfW, by + 2, bx + barW - 2, by + barH - 2, 0x334488DD);

        String t1Names = formatLobbyTeamNames(snap, 0);
        String t2Names = formatLobbyTeamNames(snap, 1);
        Component t1Header = Component.translatable(
                snap.viewerTeamIndex() == 0 ? "gui.overdeck.kozel.lobby.team1_you" : "gui.overdeck.kozel.lobby.team1");
        Component t2Header = Component.translatable(
                snap.viewerTeamIndex() == 1 ? "gui.overdeck.kozel.lobby.team2_you" : "gui.overdeck.kozel.lobby.team2");

        int leftCx = bx + 2 + halfW / 2;
        int rightCx = bx + barW - 2 - halfW / 2;
        graphics.drawCenteredString(font, t1Header, leftCx, by + 3, 0xFF77E6A0);
        graphics.drawCenteredString(font, clip(font, t1Names, halfW - 6), leftCx, by + 14, 0xFFE6FAEE);

        graphics.drawCenteredString(font, Component.literal("VS"), geo.centerX, by + 9, 0xFFF2D27A);

        graphics.drawCenteredString(font, t2Header, rightCx, by + 3, 0xFF88C8FF);
        graphics.drawCenteredString(font, clip(font, t2Names, halfW - 6), rightCx, by + 14, 0xFFE6F2FF);
    }

    private static String formatLobbyTeamNames(KozelClientSnapshot snap, int teamIdx) {
        StringBuilder sb = new StringBuilder();
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            if (pv.teamIndex() == teamIdx) {
                if (!sb.isEmpty()) sb.append("  +  ");
                String name = BotNameLocalizer.localize(pv.uuid(), pv.name());
                sb.append("#").append(pv.chairSlotIndex() + 1).append(" ").append(name);
            }
        }
        return sb.toString();
    }

    private static String clip(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        String ellipsis = "…";
        int ellW = font.width(ellipsis);
        String trimmed = text;
        while (!trimmed.isEmpty() && font.width(trimmed) + ellW > maxWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + ellipsis;
    }

    private List<LobbyGameShowcasePanel.SettingDisplayItem> buildLobbySettings(KozelClientSnapshot snap,
                                                                               int catalogIndex,
                                                                               boolean spectator) {
        CardGameDescriptor game = GameCatalogRegistry.getByIndex(catalogIndex);
        if (game == null) return List.of();
        boolean isKozel = Objects.equals(game.id(), KozelGameModule.GAME_ID);
        boolean canEdit = !spectator && isKozel;
        List<LobbyGameShowcasePanel.SettingDisplayItem> list = new ArrayList<>();
        for (CardGameDescriptor.GameSettingEntry entry : game.settings()) {
            if (!isKozel) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
                continue;
            }
            if ("score_limit".equals(entry.id())) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "score_limit", Component.translatable(snap.scoreLimit().getLangKey()), canEdit));
            } else {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
            }
        }
        return list;
    }

    private List<LobbyGameShowcasePanel.SeatDisplayEntry> buildLobbySeats(KozelClientSnapshot snap) {
        LobbyGameShowcasePanel.SeatDisplayEntry[] slots = new LobbyGameShowcasePanel.SeatDisplayEntry[6];
        for (int i = 0; i < 6; i++) {
            slots[i] = new LobbyGameShowcasePanel.SeatDisplayEntry(i + 1, null, "", false, false);
        }
        for (KozelClientSnapshot.PlayerView p : snap.players()) {
            int idx = p.chairSlotIndex();
            if (idx >= 0 && idx < 6 && slots[idx].uuid() == null) {
                slots[idx] = new LobbyGameShowcasePanel.SeatDisplayEntry(
                        idx + 1, p.uuid(), p.name(), BotIdentityRegistry.isBotUuid(p.uuid()),
                        Objects.equals(p.uuid(), snap.viewerUuid()));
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
                }
            }

            @Override
            public void onOpenInfo(CardGameDescriptor game) {
                gameInfoModal.open(game);
            }

            @Override
            public void onSettingClicked(String settingId) {
                if (spectator) return;
                if ("score_limit".equals(settingId)) {
                    context.sendAction(KozelAction.simple(KozelAction.ActionType.CYCLE_SCORE_LIMIT));
                }
            }

            @Override
            public void onRemoveBot() {
                // Bots auto-fill to 4 seats in Kozel
            }

            @Override
            public void onAddBot() {
                // Bots auto-fill to 4 seats in Kozel
            }

            @Override
            public void onStartGame() {
                if (spectator) return;
                context.sendAction(KozelAction.simple(KozelAction.ActionType.START_GAME));
            }
        };
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Map.of();
    }
}
