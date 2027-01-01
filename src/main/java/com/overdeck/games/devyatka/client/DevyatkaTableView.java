package com.overdeck.games.devyatka.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.client.ModKeyMappings;
import com.overdeck.core.client.TableGameView;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.core.client.ui.GameInfoModal;
import com.overdeck.core.client.ui.LobbyGameShowcasePanel;
import com.overdeck.core.client.ui.TableButton;
import com.overdeck.core.client.ui.TableCardPreviewOverlay;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.games.devyatka.DevyatkaGameModule;
import com.overdeck.games.devyatka.engine.DevyatkaAction;
import com.overdeck.games.devyatka.engine.DevyatkaClientSnapshot;
import com.overdeck.games.devyatka.engine.DevyatkaEvent;
import com.overdeck.games.devyatka.engine.DevyatkaPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Edge-only HUD, lobby showcase, and 3D click/double-click controller for Devyatka (Nines)
 * hosted inside {@code TableScreen}.
 */
public final class DevyatkaTableView implements TableGameView<DevyatkaClientSnapshot> {
    private static final long DOUBLE_CLICK_WINDOW_NS = 380_000_000L;

    private Context context;
    private final LobbyGameShowcasePanel lobbyShowcase = new LobbyGameShowcasePanel();
    private final GameInfoModal gameInfoModal = new GameInfoModal();

    private TableButton passButton;
    private TableButton nextRoundButton;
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
    private DevyatkaClientSnapshot latestSnapshot;

    private boolean isEffectiveSpectator(@Nullable DevyatkaClientSnapshot snap) {
        if (snap == null || snap.spectator()) return true;
        Minecraft mc = Minecraft.getInstance();
        return !TableBlockEntity.isClientValidSeatedPlayer(mc.level, context.tablePos(), mc.player);
    }

    private void setSelectedCardId(int cardId) {
        this.selectedCardId = cardId;
        DevyatkaTable3DInteraction.setSelectedCardId(cardId);
    }

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        TableGeometry geo = context.geometry();
        DevyatkaTable3DInteraction.setActiveTable(context.tablePos());

        int btnW = 112;
        int btnH = 20;
        int btnX = geo.screenW - btnW - 10;
        int btnY = Math.max(40, geo.screenH - 28);

        this.passButton = new TableButton(btnX, btnY, btnW, btnH,
                Component.translatable("gui.overdeck.devyatka.button.pass"),
                b -> {
                    context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.PASS));
                    setSelectedCardId(-1);
                },
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.passButton);

        int finY = geo.bottomMusicY - 30;
        this.nextRoundButton = new TableButton(geo.centerX - 140, finY, 108, 19,
                Component.translatable("gui.overdeck.qos.button.next_round"),
                b -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.NEXT_ROUND)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.nextRoundButton);

        this.newGameButton = new TableButton(geo.centerX - 28, finY, 82, 19,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.NEW_GAME)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.newGameButton);

        this.returnLobbyButton = new TableButton(geo.centerX + 58, finY, 82, 19,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.RETURN_TO_LOBBY)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.returnLobbyButton);

        this.voteReplaceBotButton = new TableButton(geo.centerX - 122, geo.centerY + 18, 120, 20,
                Component.translatable("gui.overdeck.button.continue_with_bot"),
                b -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.VOTE_REPLACE_BOT)),
                TableButton.Style.EMERALD);
        context.addOverlayWidget(this.voteReplaceBotButton);

        this.abortPausedButton = new TableButton(geo.centerX + 4, geo.centerY + 18, 118, 20,
                Component.translatable("gui.overdeck.button.abort_match"),
                b -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.ABORT_PAUSED)),
                TableButton.Style.CRIMSON);
        context.addOverlayWidget(this.abortPausedButton);
    }

    @Override
    public void onClosed() {
        DevyatkaTable3DInteraction.clearViewState();
    }

    @Override
    public void onSnapshotUpdated(@Nullable DevyatkaClientSnapshot snapshot) {
        this.latestSnapshot = snapshot;
        if (snapshot == null || !snapshot.canPlayCard()
                || (selectedCardId >= 0 && !snapshot.legalCardIds().contains(selectedCardId))) {
            setSelectedCardId(-1);
        }
        DevyatkaTable3DInteraction.setLatestSnapshot(snapshot);
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        if (event instanceof DevyatkaEvent de) {
            var sm = Minecraft.getInstance().getSoundManager();
            switch (de.type()) {
                case CARD_PLAYED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.05F, 0.72F));
                case PLAYER_PASSED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.78F, 0.6F));
                case PLAYER_FINISHED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.32F, 0.85F));
                case ROUND_ENDED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.18F, 0.9F));
            }
        }
    }

    @Override
    public void updateButtonStates(@Nullable DevyatkaClientSnapshot snap, boolean chromeModalOpen) {
        this.chromeModalOpen = chromeModalOpen;
        if (passButton == null) return;
        if (snap == null || chromeModalOpen) {
            setAllVisible(false);
            return;
        }
        this.latestSnapshot = snap;
        boolean spectator = isEffectiveSpectator(snap);
        if (snap.phase() != DevyatkaPhase.LOBBY || !spectator) {
            spectatorPreviewCatalogIndex = -1;
        }
        boolean inPlay = snap.phase().isActivePlay() && !spectator;

        boolean showPass = inPlay && snap.canPass();
        passButton.visible = showPass;
        passButton.active = showPass;
        if (showPass) {
            passButton.setMessage(Component.translatable(
                    snap.legalCardIds().isEmpty()
                            ? "gui.overdeck.devyatka.button.pass_no_moves"
                            : "gui.overdeck.devyatka.button.pass"));
        }

        boolean fin = snap.phase() == DevyatkaPhase.ROUND_END;
        nextRoundButton.visible = fin && !spectator;
        nextRoundButton.active = fin && !spectator && snap.players().size() >= 2;
        if (fin && snap.autoContinueTicks() > 0) {
            int secs = Math.max(1, (snap.autoContinueTicks() + 19) / 20);
            nextRoundButton.setMessage(Component.translatable("gui.overdeck.button.continue_countdown", secs));
        } else {
            nextRoundButton.setMessage(Component.translatable("gui.overdeck.qos.button.next_round"));
        }
        newGameButton.visible = fin && !spectator;
        newGameButton.active = fin && !spectator;
        returnLobbyButton.visible = fin && !spectator;
        returnLobbyButton.active = fin && !spectator;

        boolean paused = snap.phase() == DevyatkaPhase.PAUSED;
        voteReplaceBotButton.visible = paused && !spectator;
        voteReplaceBotButton.active = paused && !spectator;
        abortPausedButton.visible = paused && !spectator;
        abortPausedButton.active = paused && !spectator;
    }

    private void setAllVisible(boolean v) {
        passButton.visible = v;
        nextRoundButton.visible = v;
        newGameButton.visible = v;
        returnLobbyButton.visible = v;
        voteReplaceBotButton.visible = v;
        abortPausedButton.visible = v;
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable DevyatkaClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        if (snap == null) return;
        this.latestSnapshot = snap;
        boolean block3D = chromeModalOpen
                || snap.phase() == DevyatkaPhase.LOBBY
                || snap.phase() == DevyatkaPhase.PAUSED
                || snap.phase() == DevyatkaPhase.ROUND_END;
        DevyatkaTable3DInteraction.setLatestSnapshot(snap);
        DevyatkaTable3DInteraction.updateHover(mouseX, mouseY, block3D);

        TableGeometry geo = context.geometry();
        if (!context.isFocusMode()) {
            Component statusComp = buildStatusComponent(snap);
            int barW = Math.min(geo.screenW - 24, Math.max(190, font.width(statusComp) + 28));
            int barX = geo.centerX - barW / 2;
            graphics.fill(barX, 8, barX + barW, 24, 0xCC0C2A19);
            graphics.renderOutline(barX, 8, barW, 16, 0xFFCFA24A);
            graphics.drawCenteredString(font, statusComp, geo.centerX, 12, 0xFFFFEBA0);
        }

        if (snap.phase() == DevyatkaPhase.LOBBY) {
            if (!chromeModalOpen) {
                renderLobbyShowcase(graphics, font, snap, mouseX, mouseY);
            }
            return;
        }
        if (gameInfoModal.isOpen()) {
            gameInfoModal.close();
        }
        if (snap.phase() == DevyatkaPhase.ROUND_END) {
            drawRoundEndPanel(graphics, font, geo, snap);
        }
    }

    private Component buildStatusComponent(DevyatkaClientSnapshot snap) {
        Component raw;
        if (!snap.statusArg2().isEmpty()) {
            raw = Component.translatable(snap.statusKey(),
                    BotNameLocalizer.localize(snap.statusArg1()),
                    BotNameLocalizer.localize(snap.statusArg2()));
        } else if (!snap.statusArg1().isEmpty()) {
            raw = Component.translatable(snap.statusKey(), BotNameLocalizer.localize(snap.statusArg1()));
        } else {
            raw = Component.translatable(snap.statusKey());
        }
        return CardRenderer.colorizeSuitSymbols(raw.getString());
    }

    private void drawRoundEndPanel(GuiGraphics graphics, Font font, TableGeometry geo, DevyatkaClientSnapshot snap) {
        List<DevyatkaClientSnapshot.PlayerView> ranked = new ArrayList<>(snap.players());
        ranked.sort(Comparator.comparingInt(p -> p.finishPlace() > 0 ? p.finishPlace() : 99));

        int rows = Math.min(6, ranked.size());
        int pw = 276;
        int ph = 48 + rows * 13;
        int px = geo.centerX - pw / 2;
        int py = geo.bottomMusicY - ph - 36;
        graphics.fill(px, py, px + pw, py + ph, 0xDD0C2A19);
        graphics.renderOutline(px, py, pw, ph, 0xFFF2D27A);

        String winnerName = "";
        for (DevyatkaClientSnapshot.PlayerView p : ranked) {
            if (Objects.equals(p.uuid(), snap.winnerUuid()) || p.finishPlace() == 1) {
                winnerName = BotNameLocalizer.localize(p.uuid(), p.name());
                break;
            }
        }
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.devyatka.round_end.winner", winnerName),
                geo.centerX, py + 8, 0xFFFFE599);

        int y = py + 24;
        for (int i = 0; i < rows; i++) {
            DevyatkaClientSnapshot.PlayerView p = ranked.get(i);
            String playerName = BotNameLocalizer.localize(p.uuid(), p.name());
            Component rowText = p.cardCount() == 0
                    ? Component.translatable("gui.overdeck.devyatka.round_end.place_out", p.finishPlace(), playerName)
                    : Component.translatable("gui.overdeck.devyatka.round_end.place", p.finishPlace(), playerName, p.cardCount());
            String line = font.plainSubstrByWidth(rowText.getString() + "  [" + p.wins() + "/" + p.losses() + "]", pw - 20);
            int color = p.finishPlace() == 1 ? 0xFF7BFF9E : 0xFFE6EAD8;
            graphics.drawCenteredString(font, Component.literal(line), geo.centerX, y, color);
            y += 13;
        }

        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.qos.rounds_played", snap.roundsPlayed()),
                geo.centerX, py + ph - 16, 0xFFB8C9B8);

        if (snap.autoContinueTicks() > 0) {
            float frac = Math.max(0.0F, Math.min(1.0F, snap.autoContinueTicks() / 100.0F));
            int barX = px + 6;
            int barY = py + ph - 5;
            int barW = pw - 12;
            graphics.fill(barX, barY, barX + barW, barY + 3, 0xFF1A3A26);
            int fillW = Math.round(barW * frac);
            if (fillW > 0) {
                graphics.fill(barX, barY, barX + fillW, barY + 3, 0xFFF2D27A);
            }
        }
    }

    @Override
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable DevyatkaClientSnapshot snap,
                                  int mouseX, int mouseY, float partialTick) {
        if (gameInfoModal.isOpen()) {
            gameInfoModal.render(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (snap != null && snap.phase() == DevyatkaPhase.PAUSED) {
            TableGeometry geo = context.geometry();
            graphics.fill(geo.centerX - 130, geo.centerY - 36, geo.centerX + 130, geo.centerY + 46, 0xE60C2A19);
            graphics.renderOutline(geo.centerX - 130, geo.centerY - 36, 260, 82, 0xFFCFA24A);
            graphics.drawCenteredString(font,
                    Component.translatable("gui.overdeck.status.paused_player_left", snap.pausedMissingNames()),
                    geo.centerX, geo.centerY - 22, 0xFFFFE599);
            if (voteReplaceBotButton != null && voteReplaceBotButton.visible) {
                voteReplaceBotButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (abortPausedButton != null && abortPausedButton.visible) {
                abortPausedButton.render(graphics, mouseX, mouseY, partialTick);
            }
        }
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable DevyatkaClientSnapshot snap,
                               int mouseX, int mouseY) {
        if (gameInfoModal.isOpen() || chromeModalOpen || snap == null) return;
        if (snap.phase() == DevyatkaPhase.LOBBY) {
            lobbyShowcase.renderTooltips(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (snap.phase().isActivePlay() && DevyatkaTable3DInteraction.isHoveredSortButton3D()) {
            List<Component> lines = List.of(
                    Component.translatable("gui.overdeck.tooltip.sort_3d_lmb",
                            ModKeyMappings.getManualSortHandDisplayName(),
                            Component.translatable(DevyatkaTable3DInteraction.isSortModeActive()
                                    ? "gui.overdeck.toggle.on" : "gui.overdeck.toggle.off")),
                    Component.translatable("gui.overdeck.tooltip.sort_3d_auto", ModKeyMappings.getSortHandDisplayName())
            );
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        if (snap.phase().isActivePlay()) {
            int targetId = DevyatkaTable3DInteraction.getHoveredTargetCardId();
            if (targetId >= 0) {
                Card c = Card.fromId(targetId);
                Suit s = c.suit();
                Component cardComp = Component.empty()
                        .append(Component.translatable("gui.overdeck.rank." + c.rank().getTextureKey()))
                        .append(s.getSymbol())
                        .withStyle(CardRenderer.getActiveSuitTextStyle(s));
                Component suitName = Component.translatable("gui.overdeck.suit." + s.getTextureKey())
                        .withStyle(CardRenderer.getActiveSuitTextStyle(s));
                graphics.renderTooltip(font,
                        Component.empty().append(cardComp).append(Component.literal(" — ")).append(suitName),
                        mouseX, mouseY);
                return;
            }
            int boardCardId = DevyatkaTable3DInteraction.getHoveredBoardCardId();
            if (boardCardId >= 0 && boardCardId < Card.TOTAL_CARDS) {
                Card c = Card.fromId(boardCardId);
                Suit s = c.suit();
                Component cardComp = Component.empty()
                        .append(Component.translatable("gui.overdeck.rank." + c.rank().getTextureKey()))
                        .append(s.getSymbol())
                        .withStyle(CardRenderer.getActiveSuitTextStyle(s));
                Component suitName = Component.translatable("gui.overdeck.suit." + s.getTextureKey())
                        .withStyle(CardRenderer.getActiveSuitTextStyle(s));
                TableGeometry geo = context.geometry();
                TableCardPreviewOverlay.renderSingleCard(
                        graphics, font, c,
                        List.of(Component.empty().append(cardComp).append(Component.literal(" — ")).append(suitName)),
                        List.of(),
                        mouseX, mouseY, geo.screenW, geo.screenH);
                return;
            }
            Suit unopenedSuit = DevyatkaTable3DInteraction.getHoveredUnopenedSuit();
            if (unopenedSuit != null) {
                Component nineComp = Component.empty()
                        .append(Component.translatable("gui.overdeck.rank." + Rank.NINE.getTextureKey()))
                        .append(unopenedSuit.getSymbol())
                        .withStyle(CardRenderer.getActiveSuitTextStyle(unopenedSuit));
                Component suitName = Component.translatable("gui.overdeck.suit." + unopenedSuit.getTextureKey())
                        .withStyle(CardRenderer.getActiveSuitTextStyle(unopenedSuit));
                graphics.renderTooltip(font,
                        Component.empty().append(nineComp).append(Component.literal(" — ")).append(suitName),
                        mouseX, mouseY);
            }
        }
    }

    @Override
    public void onMenuReturnToLobby() {
        context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.RETURN_TO_LOBBY));
    }

    @Override
    public void onMenuNewGame() {
        context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.NEW_GAME));
    }

    @Override
    public boolean mouseClickedModal(@Nullable DevyatkaClientSnapshot snap, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseClicked(context.geometry(), mouseX, mouseY, button);
        }
        if (snap != null && snap.phase() == DevyatkaPhase.PAUSED) {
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
    public boolean mouseClicked(@Nullable DevyatkaClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (snap != null && snap.phase() == DevyatkaPhase.LOBBY && !chromeModalOpen) {
            boolean spectator = isEffectiveSpectator(snap);
            int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
            LobbyGameShowcasePanel.Callbacks cbs = lobbyCallbacks(spectator);
            List<LobbyGameShowcasePanel.SettingDisplayItem> settings = buildLobbySettings(snap, displayIdx, spectator);
            if (lobbyShowcase.handleSettingsClick(context.geometry(), mouseX, mouseY, settings, cbs)) {
                return true;
            }
            return lobbyShowcase.mouseClicked(context.geometry(), mouseX, mouseY, button, cbs);
        }
        if ((button != 0 && button != 1) || snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay()) {
            return false;
        }
        DevyatkaTable3DInteraction.setLatestSnapshot(snap);
        DevyatkaTable3DInteraction.updateHover(mouseX, mouseY, false);

        if (button != 0) {
            return false;
        }
        if (DevyatkaTable3DInteraction.isHoveredSortButton3D()) {
            toggleHandSortMode(snap);
            return true;
        }
        if (DevyatkaTable3DInteraction.isSortModeActive()) {
            int cardId = DevyatkaTable3DInteraction.getHoveredHandCardId();
            if (cardId >= 0 && DevyatkaTable3DInteraction.beginHandDrag(cardId)) {
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.1F, 0.65F));
            }
            return true;
        }

        if (!snap.canPlayCard()) {
            return false;
        }

        // 1. Clicking a card in hand: select on first click, play immediately on double-click
        int handCardId = DevyatkaTable3DInteraction.getHoveredHandCardId();
        if (handCardId >= 0) {
            if (!snap.legalCardIds().contains(handCardId)) {
                return true;
            }
            long nowNs = System.nanoTime();
            if (handCardId == lastClickedCardId && (nowNs - lastCardClickNs) <= DOUBLE_CLICK_WINDOW_NS) {
                context.sendAction(DevyatkaAction.withValue(DevyatkaAction.ActionType.PLAY_CARD, handCardId));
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

        // 2. Clicking a glowing target slot on the 3D table plays that card
        int targetCardId = DevyatkaTable3DInteraction.getHoveredTargetCardId();
        if (targetCardId >= 0 && snap.legalCardIds().contains(targetCardId)) {
            context.sendAction(DevyatkaAction.withValue(DevyatkaAction.ActionType.PLAY_CARD, targetCardId));
            setSelectedCardId(-1);
            lastClickedCardId = -1;
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseDragged(@Nullable DevyatkaClientSnapshot snap, double mouseX, double mouseY, int button,
                                double dragX, double dragY) {
        if (button != 0 || snap == null || isEffectiveSpectator(snap) || !DevyatkaTable3DInteraction.isDraggingHandCard()) {
            return false;
        }
        DevyatkaTable3DInteraction.setLatestSnapshot(snap);
        DevyatkaTable3DInteraction.updateHover(mouseX, mouseY, false);
        int hoveredCardId = DevyatkaTable3DInteraction.getHoveredHandCardId();
        if (hoveredCardId >= 0 && DevyatkaTable3DInteraction.dragHandOver(hoveredCardId)) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.25F, 0.45F));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@Nullable DevyatkaClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button == 0 && DevyatkaTable3DInteraction.isDraggingHandCard()) {
            DevyatkaTable3DInteraction.endHandDrag();
            return true;
        }
        return false;
    }

    @Override
    public boolean toggleHandSortMode(@Nullable DevyatkaClientSnapshot snap) {
        if (DevyatkaTable3DInteraction.isSortModeActive()) {
            DevyatkaTable3DInteraction.setSortModeActive(false);
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.95F, 0.7F));
            updateButtonStates(snap, chromeModalOpen);
            return true;
        }
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.viewerHand().size() <= 1) {
            return false;
        }
        boolean active = DevyatkaTable3DInteraction.toggleSortMode();
        if (active) {
            setSelectedCardId(-1);
        }
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), active ? 1.25F : 0.95F, 0.7F));
        updateButtonStates(snap, chromeModalOpen);
        return true;
    }

    @Override
    public boolean autoSortHand(@Nullable DevyatkaClientSnapshot snap) {
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.viewerHand().size() <= 1) {
            return false;
        }
        DevyatkaTable3DInteraction.autoSortHand(snap);
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.2F, 0.7F));
        return true;
    }

    @Override
    public boolean mouseScrolled(@Nullable DevyatkaClientSnapshot snap, double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        if (snap != null && snap.phase() == DevyatkaPhase.LOBBY) {
            return lobbyShowcase.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        return false;
    }

    @Override
    public boolean keyPressed(@Nullable DevyatkaClientSnapshot snap, int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && DevyatkaTable3DInteraction.isSortModeActive()) {
            DevyatkaTable3DInteraction.setSortModeActive(false);
            return true;
        }
        return gameInfoModal.keyPressed(keyCode);
    }

    private void renderLobbyShowcase(GuiGraphics graphics, Font font, DevyatkaClientSnapshot snap, int mouseX, int mouseY) {
        boolean spectator = isEffectiveSpectator(snap);
        int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
        CardGameDescriptor selected = GameCatalogRegistry.getByIndex(displayIdx);
        boolean canStart = !spectator && selected != null && selected.playable() && snap.players().size() >= 2;
        boolean canAddBot = !spectator && snap.players().size() < 6 && snap.lobbyBotCount() < 5;
        boolean canRemoveBot = !spectator && snap.lobbyBotCount() > 0;

        Component disabledReason = null;
        if (spectator) {
            disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_spectator");
        } else if (!canStart) {
            if (selected != null && !selected.playable()) {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_soon");
            } else if (snap.players().size() < 2) {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_players");
            }
        }
        lobbyShowcase.render(graphics, font, context.geometry(),
                displayIdx,
                buildLobbySettings(snap, displayIdx, spectator),
                buildLobbySeats(snap),
                snap.players().size(),
                canRemoveBot,
                canAddBot,
                canStart,
                spectator,
                disabledReason,
                mouseX, mouseY,
                gameInfoModal.isOpen());
    }

    private List<LobbyGameShowcasePanel.SettingDisplayItem> buildLobbySettings(DevyatkaClientSnapshot snap,
                                                                               int catalogIndex,
                                                                               boolean spectator) {
        CardGameDescriptor game = GameCatalogRegistry.getByIndex(catalogIndex);
        if (game == null) return List.of();
        boolean isDevyatka = Objects.equals(game.id(), DevyatkaGameModule.GAME_ID);
        boolean canEdit = !spectator && isDevyatka;
        List<LobbyGameShowcasePanel.SettingDisplayItem> list = new ArrayList<>();
        for (CardGameDescriptor.GameSettingEntry entry : game.settings()) {
            if (!isDevyatka) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
                continue;
            }
            switch (entry.id()) {
                case "deck" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "deck", Component.translatable(snap.deckSize().getTranslationKey()), canEdit));
                case "end_mode" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "end_mode", Component.translatable(snap.endMode().getTranslationKey()), canEdit));
                case "free_pass" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "free_pass",
                        Component.translatable(snap.freePassEnabled()
                                ? "gui.overdeck.setting.devyatka_free_pass_on"
                                : "gui.overdeck.setting.devyatka_free_pass_off"),
                        canEdit));
                default -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
            }
        }
        return list;
    }

    private List<LobbyGameShowcasePanel.SeatDisplayEntry> buildLobbySeats(DevyatkaClientSnapshot snap) {
        LobbyGameShowcasePanel.SeatDisplayEntry[] slots = new LobbyGameShowcasePanel.SeatDisplayEntry[6];
        for (int i = 0; i < 6; i++) {
            slots[i] = new LobbyGameShowcasePanel.SeatDisplayEntry(i + 1, null, "", false, false);
        }
        for (DevyatkaClientSnapshot.PlayerView p : snap.players()) {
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
                switch (settingId) {
                    case "deck" -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.CYCLE_DECK_SIZE));
                    case "end_mode" -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.TOGGLE_END_MODE));
                    case "free_pass" -> context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.TOGGLE_FREE_PASS));
                    default -> {
                    }
                }
            }

            @Override
            public void onRemoveBot() {
                if (spectator) return;
                context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.REMOVE_BOT));
            }

            @Override
            public void onAddBot() {
                if (spectator) return;
                context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.ADD_BOT));
            }

            @Override
            public void onStartGame() {
                if (spectator) return;
                context.sendAction(DevyatkaAction.simple(DevyatkaAction.ActionType.START_GAME));
            }
        };
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Map.of();
    }
}
