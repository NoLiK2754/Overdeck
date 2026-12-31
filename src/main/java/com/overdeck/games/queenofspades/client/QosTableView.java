package com.overdeck.games.queenofspades.client;

import com.overdeck.core.card.Card;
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
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.util.ApproximateCardCount;
import com.overdeck.games.queenofspades.engine.QosAction;
import com.overdeck.games.queenofspades.engine.QosClientSnapshot;
import com.overdeck.games.queenofspades.engine.QosEvent;
import com.overdeck.games.queenofspades.engine.QosGameMode;
import com.overdeck.games.queenofspades.engine.QosPairFinder;
import com.overdeck.games.queenofspades.engine.QosPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Edge-only HUD and lobby showcase view for Queen of Spades hosted inside {@code TableScreen}.
 */
public final class QosTableView implements TableGameView<QosClientSnapshot> {
    private Context context;
    private final LobbyGameShowcasePanel lobbyShowcase = new LobbyGameShowcasePanel();
    private final GameInfoModal gameInfoModal = new GameInfoModal();

    private TableButton shuffleButton;
    private TableButton discardPairButton;
    private TableButton nextRoundButton;
    private TableButton newGameButton;
    private TableButton returnLobbyButton;
    private TableButton voteReplaceBotButton;
    private TableButton abortPausedButton;

    private boolean chromeModalOpen = false;
    private int spectatorPreviewCatalogIndex = -1;

    private boolean isEffectiveSpectator(@Nullable QosClientSnapshot snap) {
        if (snap == null || snap.spectator()) return true;
        Minecraft mc = Minecraft.getInstance();
        return !TableBlockEntity.isClientValidSeatedPlayer(mc.level, context.tablePos(), mc.player);
    }
    private int selectedCardId = -1;
    @Nullable
    private QosClientSnapshot latestSnapshot;

    private void setSelectedCardId(int cardId) {
        this.selectedCardId = cardId;
        QosTable3DInteraction.setSelectedCardId(cardId);
    }

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        TableGeometry geo = context.geometry();
        QosTable3DInteraction.setActiveTable(context.tablePos());

        int btnW = 104;
        int btnH = 20;
        int btnX = geo.screenW - btnW - 10;
        int bottomY = Math.max(40, geo.screenH - 28);

        this.shuffleButton = new TableButton(btnX, bottomY, btnW, btnH,
                Component.translatable("gui.overdeck.qos.button.shuffle"),
                b -> {
                    QosTable3DInteraction.autoSortHand(latestSnapshot);
                    context.sendAction(QosAction.simple(QosAction.ActionType.SHUFFLE_HAND));
                },
                TableButton.Style.ROYAL_BLUE);
        context.addBaseWidget(this.shuffleButton);

        this.discardPairButton = new TableButton(btnX, bottomY, btnW, btnH,
                Component.translatable("gui.overdeck.qos.button.discard_pair"),
                b -> {
                    if (selectedCardId >= 0) {
                        context.sendAction(QosAction.withValue(QosAction.ActionType.DISCARD_PAIR, selectedCardId));
                    } else {
                        context.sendAction(QosAction.simple(QosAction.ActionType.DISCARD_PAIR));
                    }
                    setSelectedCardId(-1);
                },
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.discardPairButton);

        int finY = geo.bottomMusicY - 30;
        this.nextRoundButton = new TableButton(geo.centerX - 140, finY, 108, 19,
                Component.translatable("gui.overdeck.qos.button.next_round"),
                b -> context.sendAction(QosAction.simple(QosAction.ActionType.NEXT_ROUND)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.nextRoundButton);

        this.newGameButton = new TableButton(geo.centerX - 28, finY, 82, 19,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> context.sendAction(QosAction.simple(QosAction.ActionType.NEW_GAME)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.newGameButton);

        this.returnLobbyButton = new TableButton(geo.centerX + 58, finY, 82, 19,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> context.sendAction(QosAction.simple(QosAction.ActionType.RETURN_TO_LOBBY)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.returnLobbyButton);

        this.voteReplaceBotButton = new TableButton(geo.centerX - 122, geo.centerY + 18, 120, 20,
                Component.translatable("gui.overdeck.button.continue_with_bot"),
                b -> context.sendAction(QosAction.simple(QosAction.ActionType.VOTE_REPLACE_BOT)),
                TableButton.Style.EMERALD);
        context.addOverlayWidget(this.voteReplaceBotButton);

        this.abortPausedButton = new TableButton(geo.centerX + 4, geo.centerY + 18, 118, 20,
                Component.translatable("gui.overdeck.button.abort_match"),
                b -> context.sendAction(QosAction.simple(QosAction.ActionType.ABORT_PAUSED)),
                TableButton.Style.CRIMSON);
        context.addOverlayWidget(this.abortPausedButton);
    }

    @Override
    public void onClosed() {
        QosTable3DInteraction.clearViewState();
    }

    @Override
    public void onSnapshotUpdated(@Nullable QosClientSnapshot snapshot) {
        this.latestSnapshot = snapshot;
        if (snapshot == null || !snapshot.canDiscardPair()
                || (selectedCardId >= 0 && snapshot.myHand().stream().noneMatch(c -> c.getId() == selectedCardId))) {
            setSelectedCardId(-1);
        }
        QosTable3DInteraction.setLatestSnapshot(snapshot);
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        if (event instanceof QosEvent qe) {
            var sm = Minecraft.getInstance().getSoundManager();
            switch (qe.type()) {
                case PAIR_DISCARDED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.1F, 0.7F));
                case HAND_SHUFFLED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.3F, 0.65F));
                case CARD_DRAWN -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.95F, 0.65F));
                case QUEEN_REVEALED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 0.72F, 0.9F));
            }
        }
    }

    @Override
    public void updateButtonStates(@Nullable QosClientSnapshot snap, boolean chromeModalOpen) {
        this.chromeModalOpen = chromeModalOpen;
        if (shuffleButton == null) return;
        if (snap == null || chromeModalOpen) {
            setAllVisible(false);
            return;
        }
        this.latestSnapshot = snap;
        boolean spectator = isEffectiveSpectator(snap);
        if (snap.phase() != QosPhase.LOBBY || !spectator) spectatorPreviewCatalogIndex = -1;
        boolean inPlay = snap.phase().isActivePlay() && !spectator;

        shuffleButton.visible = inPlay && snap.canShuffleHand();
        shuffleButton.active = !spectator && snap.canShuffleHand();

        discardPairButton.visible = inPlay && snap.canDiscardPair();
        discardPairButton.active = !spectator && snap.canDiscardPair();

        TableGeometry geo = context.geometry();
        int btnX = geo.screenW - 114;
        int curY = Math.max(40, geo.screenH - 28);
        if (discardPairButton.visible) {
            discardPairButton.setPosition(btnX, curY);
            curY -= 24;
        }
        if (shuffleButton.visible) {
            shuffleButton.setPosition(btnX, curY);
        }

        boolean fin = snap.phase() == QosPhase.ROUND_END;
        nextRoundButton.visible = fin && !spectator;
        nextRoundButton.active = !spectator && snap.canNextRound();
        if (fin && snap.autoContinueTicks() > 0) {
            int secs = Math.max(1, (snap.autoContinueTicks() + 19) / 20);
            nextRoundButton.setMessage(Component.translatable("gui.overdeck.button.continue_countdown", secs));
        } else {
            nextRoundButton.setMessage(Component.translatable("gui.overdeck.qos.button.next_round"));
        }
        newGameButton.visible = fin && !spectator;
        newGameButton.active = !spectator && snap.canNewGame();
        returnLobbyButton.visible = fin && !spectator;
        returnLobbyButton.active = !spectator && snap.canReturnToLobby();

        boolean paused = snap.phase() == QosPhase.PAUSED;
        voteReplaceBotButton.visible = paused && !spectator;
        voteReplaceBotButton.active = !spectator && snap.canVoteReplaceBot();
        abortPausedButton.visible = paused && !spectator;
        abortPausedButton.active = !spectator && snap.canAbortPaused();
    }

    private void setAllVisible(boolean v) {
        shuffleButton.visible = v;
        discardPairButton.visible = v;
        nextRoundButton.visible = v;
        newGameButton.visible = v;
        returnLobbyButton.visible = v;
        voteReplaceBotButton.visible = v;
        abortPausedButton.visible = v;
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable QosClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        if (snap == null) return;
        this.latestSnapshot = snap;
        boolean block3D = chromeModalOpen || isEffectiveSpectator(snap) || snap.phase() == QosPhase.LOBBY || snap.phase() == QosPhase.PAUSED || snap.phase() == QosPhase.ROUND_END;
        QosTable3DInteraction.setLatestSnapshot(snap);
        QosTable3DInteraction.updateHover(mouseX, mouseY, block3D);

        TableGeometry geo = context.geometry();
        if (!context.isFocusMode()) {
            Component statusComp = buildStatusComponent(snap);
            int barW = Math.min(geo.screenW - 24, Math.max(190, font.width(statusComp) + 28));
            int barX = geo.centerX - barW / 2;
            graphics.fill(barX, 8, barX + barW, 24, 0xCC0C2A19);
            graphics.renderOutline(barX, 8, barW, 16, 0xFFCFA24A);
            graphics.drawCenteredString(font, statusComp, geo.centerX, 12, 0xFFFFEBA0);
        }

        if (snap.phase() == QosPhase.LOBBY) {
            if (!chromeModalOpen) {
                renderLobbyShowcase(graphics, font, snap, mouseX, mouseY);
            }
            return;
        }
        if (gameInfoModal.isOpen()) {
            gameInfoModal.close();
        }
        if (snap.phase() == QosPhase.ROUND_END) {
            drawRoundEndPanel(graphics, font, geo, snap);
        }
    }

    private Component buildStatusComponent(QosClientSnapshot snap) {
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

    private void drawRoundEndPanel(GuiGraphics graphics, Font font, TableGeometry geo, QosClientSnapshot snap) {
        int pw = 264;
        int ph = 72;
        int px = geo.centerX - pw / 2;
        int py = geo.bottomMusicY - 108;
        graphics.fill(px, py, px + pw, py + ph, 0xDD0C2A19);
        graphics.renderOutline(px, py, pw, ph, 0xFFF2D27A);
        String holderName = "";
        for (QosClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (Objects.equals(p.uuid(), snap.finalHolderUuid())) {
                holderName = BotNameLocalizer.localize(p.uuid(), p.name());
                break;
            }
        }
        String key = snap.gameMode() == QosGameMode.CLASSIC
                ? "gui.overdeck.qos.round_end.loser"
                : "gui.overdeck.qos.round_end.winner";
        graphics.drawCenteredString(font, Component.translatable(key, holderName), geo.centerX, py + 12, 0xFFFFE599);

        StringBuilder statsLine = new StringBuilder();
        for (QosClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (statsLine.length() > 0) statsLine.append("  |  ");
            statsLine.append(BotNameLocalizer.localize(p.uuid(), p.name())).append(": ").append(p.wins()).append("/").append(p.losses());
        }
        String clipped = font.plainSubstrByWidth(statsLine.toString(), pw - 16);
        graphics.drawCenteredString(font, Component.literal(clipped), geo.centerX, py + 34, 0xFFE6EAD8);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.qos.rounds_played", snap.roundsPlayed()),
                geo.centerX, py + 50, 0xFFB8C9B8);
        if (snap.autoContinueTicks() > 0) {
            float frac = Math.max(0.0F, Math.min(1.0F, snap.autoContinueTicks() / 100.0F));
            int barX = px + 6;
            int barY = py + ph - 6;
            int barW = pw - 12;
            graphics.fill(barX, barY, barX + barW, barY + 3, 0xFF1A3A26);
            int fillW = Math.round(barW * frac);
            if (fillW > 0) {
                graphics.fill(barX, barY, barX + fillW, barY + 3, 0xFFF2D27A);
            }
        }
    }

    @Override
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable QosClientSnapshot snap,
                                  int mouseX, int mouseY, float partialTick) {
        if (gameInfoModal.isOpen()) {
            gameInfoModal.render(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (snap != null && snap.phase() == QosPhase.PAUSED) {
            TableGeometry geo = context.geometry();
            graphics.fill(geo.centerX - 130, geo.centerY - 36, geo.centerX + 130, geo.centerY + 46, 0xE60C2A19);
            graphics.renderOutline(geo.centerX - 130, geo.centerY - 36, 260, 82, 0xFFCFA24A);
            graphics.drawCenteredString(font,
                    Component.translatable("gui.overdeck.status.paused_player_left",
                            BotNameLocalizer.localize(snap.pausedPlayerName())),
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
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable QosClientSnapshot snap,
                               int mouseX, int mouseY) {
        if (gameInfoModal.isOpen() || chromeModalOpen || snap == null) return;
        if (snap.phase() == QosPhase.LOBBY) {
            lobbyShowcase.renderTooltips(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (snap.phase().isActivePlay() && QosTable3DInteraction.isHoveredSortButton3D()) {
            List<Component> lines = List.of(
                    Component.translatable("gui.overdeck.tooltip.sort_3d_lmb",
                            ModKeyMappings.getManualSortHandDisplayName(),
                            Component.translatable(QosTable3DInteraction.isSortModeActive()
                                    ? "gui.overdeck.toggle.on" : "gui.overdeck.toggle.off")),
                    Component.translatable("gui.overdeck.tooltip.sort_3d_shuffle", ModKeyMappings.getSortHandDisplayName())
            );
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        if (snap.phase().isInMatch() && snap.phase() != QosPhase.PAUSED && snap.phase() != QosPhase.ROUND_END
                && QosTable3DInteraction.isHoveredDiscard()) {
            ApproximateCardCount.Estimate est = ApproximateCardCount.estimate(snap.discardPileCount());
            Component countComp = est.bucket() == ApproximateCardCount.Bucket.APPROX_STEP_FIVE
                    ? Component.translatable(est.translationKey(), est.approxValue())
                    : Component.translatable(est.translationKey());
            graphics.renderTooltip(font, Component.translatable("gui.overdeck.pile.discard", countComp), mouseX, mouseY);
        }
    }

    @Override
    public void onMenuReturnToLobby() {
        context.sendAction(QosAction.simple(QosAction.ActionType.RETURN_TO_LOBBY));
    }

    @Override
    public void onMenuNewGame() {
        context.sendAction(QosAction.simple(QosAction.ActionType.NEW_GAME));
    }

    @Override
    public boolean mouseClickedModal(@Nullable QosClientSnapshot snap, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseClicked(context.geometry(), mouseX, mouseY, button);
        }
        if (snap != null && snap.phase() == QosPhase.PAUSED) {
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
    public boolean mouseClicked(@Nullable QosClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (snap != null && snap.phase() == QosPhase.LOBBY && !chromeModalOpen) {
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
        QosTable3DInteraction.setLatestSnapshot(snap);
        QosTable3DInteraction.updateHover(mouseX, mouseY, false);

        if (button != 0) {
            return false;
        }
        if (QosTable3DInteraction.isHoveredSortButton3D()) {
            toggleHandSortMode(snap);
            return true;
        }
        if (QosTable3DInteraction.isSortModeActive()) {
            int cardId = QosTable3DInteraction.getHoveredHandCardId();
            if (cardId >= 0 && QosTable3DInteraction.beginHandDrag(cardId)) {
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.1F, 0.65F));
            }
            return true;
        }

        if (snap.canDrawFromDonor()) {
            int donorIdx = QosTable3DInteraction.getHoveredDonorIndex();
            if (donorIdx >= 0) {
                context.sendAction(QosAction.withValue(QosAction.ActionType.DRAW_CARD, donorIdx));
                return true;
            }
        }
        if (snap.canDiscardPair()) {
            int cardId = QosTable3DInteraction.getHoveredHandCardId();
            if (cardId >= 0) {
                if (selectedCardId == cardId) {
                    setSelectedCardId(-1);
                } else if (selectedCardId >= 0 && QosPairFinder.isPair(Card.fromId(selectedCardId), Card.fromId(cardId), snap.pairRule())) {
                    context.sendAction(QosAction.withValue(QosAction.ActionType.DISCARD_PAIR, selectedCardId));
                    setSelectedCardId(-1);
                } else {
                    setSelectedCardId(cardId);
                    Minecraft.getInstance().getSoundManager().play(
                            SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.0F, 0.75F));
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(@Nullable QosClientSnapshot snap, double mouseX, double mouseY, int button,
                                double dragX, double dragY) {
        if (button != 0 || snap == null || isEffectiveSpectator(snap) || !QosTable3DInteraction.isDraggingHandCard()) {
            return false;
        }
        QosTable3DInteraction.setLatestSnapshot(snap);
        QosTable3DInteraction.updateHover(mouseX, mouseY, false);
        int hoveredCardId = QosTable3DInteraction.getHoveredHandCardId();
        if (hoveredCardId >= 0 && QosTable3DInteraction.dragHandOver(hoveredCardId)) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.25F, 0.45F));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@Nullable QosClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button == 0 && QosTable3DInteraction.isDraggingHandCard()) {
            QosTable3DInteraction.endHandDrag();
            return true;
        }
        return false;
    }

    @Override
    public boolean toggleHandSortMode(@Nullable QosClientSnapshot snap) {
        if (QosTable3DInteraction.isSortModeActive()) {
            QosTable3DInteraction.setSortModeActive(false);
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.95F, 0.7F));
            updateButtonStates(snap, chromeModalOpen);
            return true;
        }
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.myHand().size() <= 1) {
            return false;
        }
        boolean active = QosTable3DInteraction.toggleSortMode();
        if (active) {
            setSelectedCardId(-1);
        }
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), active ? 1.25F : 0.95F, 0.7F));
        updateButtonStates(snap, chromeModalOpen);
        return true;
    }

    @Override
    public boolean autoSortHand(@Nullable QosClientSnapshot snap) {
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.myHand().size() <= 1) {
            return false;
        }
        QosTable3DInteraction.autoSortHand(snap);
        if (snap.canShuffleHand()) {
            context.sendAction(QosAction.simple(QosAction.ActionType.SHUFFLE_HAND));
        } else {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.3F, 0.65F));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(@Nullable QosClientSnapshot snap, double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        if (snap != null && snap.phase() == QosPhase.LOBBY) {
            return lobbyShowcase.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        return false;
    }

    @Override
    public boolean keyPressed(@Nullable QosClientSnapshot snap, int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && QosTable3DInteraction.isSortModeActive()) {
            QosTable3DInteraction.setSortModeActive(false);
            return true;
        }
        return gameInfoModal.keyPressed(keyCode);
    }

    private void renderLobbyShowcase(GuiGraphics graphics, Font font, QosClientSnapshot snap, int mouseX, int mouseY) {
        boolean spectator = isEffectiveSpectator(snap);
        int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
        CardGameDescriptor selected = GameCatalogRegistry.getByIndex(displayIdx);
        Component disabledReason = null;
        if (spectator) {
            disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_spectator");
        } else if (!snap.canStartGame()) {
            if (selected != null && !selected.playable()) {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_soon");
            } else if (snap.currentlySeatedCount() < 2) {
                disabledReason = Component.translatable("gui.overdeck.lobby.start_disabled_players");
            }
        }
        lobbyShowcase.render(graphics, font, context.geometry(),
                displayIdx,
                buildLobbySettings(snap, displayIdx, spectator),
                buildLobbySeats(snap),
                snap.players().size(),
                !spectator && snap.canRemoveBot(),
                !spectator && snap.canAddBot(),
                !spectator && snap.canStartGame(),
                spectator,
                disabledReason,
                mouseX, mouseY,
                gameInfoModal.isOpen());
    }

    private List<LobbyGameShowcasePanel.SettingDisplayItem> buildLobbySettings(QosClientSnapshot snap, int catalogIndex, boolean spectator) {
        CardGameDescriptor game = GameCatalogRegistry.getByIndex(catalogIndex);
        if (game == null) return List.of();
        boolean isQos = Objects.equals(game.id(), GameCatalogRegistry.QUEEN_OF_SPADES_ID);
        boolean canEdit = !spectator && isQos && snap.canEditSettings();
        List<LobbyGameShowcasePanel.SettingDisplayItem> list = new ArrayList<>();
        for (CardGameDescriptor.GameSettingEntry entry : game.settings()) {
            if (!isQos) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
                continue;
            }
            switch (entry.id()) {
                case "deck" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "deck", Component.translatable(snap.deckSize().getLabelKey()), canEdit));
                case "pairs" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "pairs", Component.translatable(snap.pairRule().getLabelKey()), canEdit));
                case "auto_discard" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "auto_discard",
                        Component.translatable(snap.autoDiscardPairs()
                                ? "gui.overdeck.setting.auto_discard_on"
                                : "gui.overdeck.setting.auto_discard_off"),
                        canEdit));
                case "mode" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "mode", Component.translatable(snap.gameMode().getLabelKey()), canEdit));
                default -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
            }
        }
        return list;
    }

    private List<LobbyGameShowcasePanel.SeatDisplayEntry> buildLobbySeats(QosClientSnapshot snap) {
        LobbyGameShowcasePanel.SeatDisplayEntry[] slots = new LobbyGameShowcasePanel.SeatDisplayEntry[6];
        for (int i = 0; i < 6; i++) {
            slots[i] = new LobbyGameShowcasePanel.SeatDisplayEntry(i + 1, null, "", false, false);
        }
        for (QosClientSnapshot.PlayerPublicInfo p : snap.players()) {
            int idx = p.chairSlotIndex();
            if (idx >= 0 && idx < 6 && slots[idx].uuid() == null) {
                slots[idx] = new LobbyGameShowcasePanel.SeatDisplayEntry(
                        idx + 1, p.uuid(), p.name(), p.bot(), Objects.equals(p.uuid(), snap.viewerUuid()));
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
                    case "deck" -> context.sendAction(QosAction.simple(QosAction.ActionType.CYCLE_DECK_SIZE));
                    case "pairs" -> context.sendAction(QosAction.simple(QosAction.ActionType.TOGGLE_PAIR_RULE));
                    case "auto_discard" -> context.sendAction(QosAction.simple(QosAction.ActionType.TOGGLE_AUTO_DISCARD));
                    case "mode" -> context.sendAction(QosAction.simple(QosAction.ActionType.TOGGLE_MODE));
                    default -> {
                    }
                }
            }

            @Override
            public void onRemoveBot() {
                if (spectator) return;
                context.sendAction(QosAction.simple(QosAction.ActionType.REMOVE_BOT));
            }

            @Override
            public void onAddBot() {
                if (spectator) return;
                context.sendAction(QosAction.simple(QosAction.ActionType.ADD_BOT));
            }

            @Override
            public void onStartGame() {
                if (spectator) return;
                context.sendAction(QosAction.simple(QosAction.ActionType.START_GAME));
            }
        };
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Map.of();
    }
}
