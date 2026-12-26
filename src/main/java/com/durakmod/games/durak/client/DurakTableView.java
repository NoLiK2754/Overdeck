package com.durakmod.games.durak.client;

import com.durakmod.core.client.TableGameView;
import com.durakmod.core.client.render.TableGeometry;
import com.durakmod.core.client.ui.TableButton;
import com.durakmod.core.game.TableGameEvent;
import com.durakmod.core.registry.ModSounds;
import com.durakmod.games.durak.engine.DurakAction;
import com.durakmod.games.durak.engine.DurakBluffCaughtEvent;
import com.durakmod.games.durak.engine.DurakClientSnapshot;
import com.durakmod.games.durak.engine.DurakGameMode;
import com.durakmod.games.durak.engine.DurakGamePhase;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Isolated Durak edge-only HUD view hosted inside {@code core.client.TableScreen}.
 * Zero 2D cards are rendered here; all gameplay cards and picking run in 3D via {@link DurakTable3DInteraction}.
 */
public final class DurakTableView implements TableGameView<DurakClientSnapshot> {
    private Context context;
    private final DurakTableLayout layout = new DurakTableLayout();
    private final DurakAnimationController animController = new DurakAnimationController();

    private TableButton startButton;
    private TableButton modeButton;
    private TableButton addBotButton;
    private TableButton removeBotButton;
    private TableButton bitoPassButton;
    private TableButton takeButton;
    private TableButton transferButton;
    private TableButton continueButton;
    private TableButton newGameButton;
    private TableButton returnLobbyButton;
    private TableButton voteReplaceBotButton;
    private TableButton abortPausedButton;
    private TableButton soloMenuButton;
    private TableButton soloLobbyButton;
    private TableButton soloNewGameButton;
    private TableButton soloStartButton;
    private boolean soloMenuOpen = false;

    private int selectedCardId = -1;
    private boolean chromeModalOpen = false;

    private final List<DurakTableLayout.PlayerTooltipZone> playerTooltipZones = new ArrayList<>();
    private final Map<UUID, float[]> lastSeatPos = new HashMap<>();
    @Nullable
    private DurakClientSnapshot previousSnapshot;

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        this.layout.recompute(context.geometry());
        TableGeometry geo = context.geometry();
        DurakTable3DInteraction.setActiveTable(context.tablePos());

        // Lobby buttons
        this.removeBotButton = new TableButton(
                geo.centerX - 88, layout.panelTop + 98, 86, 18,
                Component.translatable("gui.durakmod.button.remove_bot"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.REMOVE_BOT)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.removeBotButton);

        this.addBotButton = new TableButton(
                geo.centerX + 2, layout.panelTop + 98, 86, 18,
                Component.translatable("gui.durakmod.button.add_bot"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.ADD_BOT)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.addBotButton);

        this.modeButton = new TableButton(
                geo.centerX - 88, layout.panelTop + 120, 176, 18,
                Component.translatable("gui.durakmod.button.mode_podkidnoy"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.TOGGLE_MODE)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.modeButton);

        this.startButton = new TableButton(
                geo.centerX - 70, layout.panelTop + 142, 140, 20,
                Component.translatable("gui.durakmod.button.start_game"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.START_GAME)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.startButton);

        // In-match action buttons along the right edge above Music button
        this.bitoPassButton = new TableButton(
                layout.actionBtnX, layout.buttonsStartY, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.durakmod.button.bito"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.PASS_OR_BITO)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.bitoPassButton);

        this.takeButton = new TableButton(
                layout.actionBtnX, layout.buttonsStartY + layout.actionGap, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.durakmod.button.take"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.TAKE)),
                TableButton.Style.CRIMSON);
        context.addBaseWidget(this.takeButton);

        this.transferButton = new TableButton(
                layout.actionBtnX, layout.buttonsStartY + layout.actionGap * 2, layout.actionBtnW, layout.actionBtnH,
                Component.translatable("gui.durakmod.button.transfer"),
                b -> {
                    if (selectedCardId >= 0) {
                        context.sendAction(DurakAction.card(DurakAction.ActionType.TRANSFER, selectedCardId));
                        setSelectedCardId(-1);
                    }
                },
                TableButton.Style.ROYAL_BLUE);
        context.addBaseWidget(this.transferButton);

        // Finished bar buttons
        this.continueButton = new TableButton(
                geo.centerX - 134, layout.finY, 86, 19,
                Component.translatable("gui.durakmod.button.continue"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.CONTINUE_SESSION)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.continueButton);

        this.newGameButton = new TableButton(
                geo.centerX - 43, layout.finY, 86, 19,
                Component.translatable("gui.durakmod.button.new_game"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.NEW_GAME)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.newGameButton);

        this.returnLobbyButton = new TableButton(
                geo.centerX + 48, layout.finY, 86, 19,
                Component.translatable("gui.durakmod.button.to_lobby"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.RETURN_TO_LOBBY)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.returnLobbyButton);

        // Pause overlay buttons
        this.voteReplaceBotButton = new TableButton(
                geo.centerX - 108, geo.centerY + 18, 106, 20,
                Component.translatable("gui.durakmod.button.replace_with_bot"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.VOTE_REPLACE_BOT)),
                TableButton.Style.EMERALD);
        context.addOverlayWidget(this.voteReplaceBotButton);

        this.abortPausedButton = new TableButton(
                geo.centerX + 4, geo.centerY + 18, 104, 20,
                Component.translatable("gui.durakmod.button.abort_match"),
                b -> context.sendAction(DurakAction.simple(DurakAction.ActionType.ABORT_PAUSED)),
                TableButton.Style.CRIMSON);
        context.addOverlayWidget(this.abortPausedButton);

        // Compact solo-vs-bots dropdown menu (top-right beneath volume slider)
        int smX = geo.sliderX;
        int smY = geo.sliderY + geo.sliderH + 4;
        int smW = geo.sliderW;
        int smH = 15;
        this.soloMenuButton = new TableButton(
                smX, smY, smW, smH,
                Component.translatable("gui.durakmod.button.solo_menu"),
                b -> {
                    soloMenuOpen = !soloMenuOpen;
                    updateButtonStates(previousSnapshot, chromeModalOpen);
                },
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.soloMenuButton);

        this.soloLobbyButton = new TableButton(
                smX, smY + smH + 2, smW, smH,
                Component.translatable("gui.durakmod.button.to_lobby"),
                b -> {
                    soloMenuOpen = false;
                    context.sendAction(DurakAction.simple(DurakAction.ActionType.RETURN_TO_LOBBY));
                },
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.soloLobbyButton);

        this.soloNewGameButton = new TableButton(
                smX, smY + (smH + 2) * 2, smW, smH,
                Component.translatable("gui.durakmod.button.new_game"),
                b -> {
                    soloMenuOpen = false;
                    context.sendAction(DurakAction.simple(DurakAction.ActionType.NEW_GAME));
                },
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.soloNewGameButton);

        this.soloStartButton = new TableButton(
                smX, smY + (smH + 2) * 3, smW, smH,
                Component.translatable("gui.durakmod.button.start_game"),
                b -> {
                    soloMenuOpen = false;
                    if (previousSnapshot != null && previousSnapshot.phase() == DurakGamePhase.FINISHED) {
                        context.sendAction(DurakAction.simple(DurakAction.ActionType.CONTINUE_SESSION));
                    } else {
                        context.sendAction(DurakAction.simple(DurakAction.ActionType.START_GAME));
                    }
                },
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.soloStartButton);
    }

    @Override
    public void onClosed() {
        DurakTable3DInteraction.clearState();
    }

    private void setSelectedCardId(int cardId) {
        this.selectedCardId = cardId;
        DurakTable3DInteraction.setSelectedCardId(cardId);
    }

    @Override
    public void onSnapshotUpdated(@Nullable DurakClientSnapshot next) {
        DurakTable3DInteraction.setLatestSnapshot(next);
        if (next != null && selectedCardId >= 0) {
            boolean stillInHand = next.myHand().stream().anyMatch(c -> c.getId() == selectedCardId);
            boolean stillDefending = next.phase() == DurakGamePhase.DEFENDING
                    && Objects.equals(next.viewerUuid(), next.defenderUuid());
            if (!stillInHand || !stillDefending) {
                setSelectedCardId(-1);
            }
        }
        if (next != null && previousSnapshot != null) {
            animController.onSnapshotUpdated(previousSnapshot, next);
        }
        previousSnapshot = next;
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        if (event instanceof DurakBluffCaughtEvent caught) {
            animController.triggerBluffCaught(caught.slotIndex());
            DurakTable3DInteraction.setBluffCaught(caught.slotIndex(), System.nanoTime() + 1_800_000_000L);
        }
    }

    @Override
    public void updateButtonStates(@Nullable DurakClientSnapshot snap, boolean chromeModalOpen) {
        this.chromeModalOpen = chromeModalOpen;
        if (startButton == null) {
            return;
        }
        if (snap == null || chromeModalOpen) {
            setAllButtonsVisible(false);
            return;
        }

        boolean lobby = snap.phase() == DurakGamePhase.LOBBY;
        boolean inMatch = snap.phase().isInMatch();
        boolean paused = snap.phase() == DurakGamePhase.PAUSED;
        boolean finished = snap.phase() == DurakGamePhase.FINISHED;

        addBotButton.visible = lobby;
        addBotButton.active = snap.canAddBot();

        removeBotButton.visible = lobby;
        removeBotButton.active = snap.canRemoveBot();

        modeButton.visible = lobby;
        modeButton.active = snap.canToggleMode();
        modeButton.setMessage(Component.translatable(
                snap.mode() == DurakGameMode.PEREVODNOY
                        ? "gui.durakmod.button.mode_perevodnoy"
                        : "gui.durakmod.button.mode_podkidnoy"));

        startButton.visible = lobby;
        startButton.active = snap.canStartGame();

        bitoPassButton.visible = inMatch && !paused && !snap.spectator() && snap.phase() != DurakGamePhase.DRAWING;
        bitoPassButton.active = snap.canBitoOrPass();
        bitoPassButton.setMessage(Component.translatable(
                snap.phase() == DurakGamePhase.ATTACKING ? "gui.durakmod.button.bito" : "gui.durakmod.button.pass"));

        takeButton.visible = inMatch && !paused && !snap.spectator() && snap.phase() != DurakGamePhase.DRAWING;
        takeButton.active = snap.canTake();

        boolean isDefending = snap.phase() == DurakGamePhase.DEFENDING && Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean noDefendedCards = snap.tableSlots().stream().noneMatch(DurakClientSnapshot.TableSlotView::isDefended);
        boolean showTransfer = inMatch && !paused && !snap.spectator()
                && snap.mode() == DurakGameMode.PEREVODNOY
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

        int humanCount = 0;
        int botCount = 0;
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.bot()) {
                botCount++;
            } else {
                humanCount++;
            }
        }
        boolean soloVsBots = humanCount == 1 && botCount >= 1 && !snap.spectator();
        soloMenuButton.visible = soloVsBots;
        soloMenuButton.active = soloVsBots;
        if (!soloVsBots) {
            soloMenuOpen = false;
        }
        boolean showItems = soloVsBots && soloMenuOpen;
        soloLobbyButton.visible = showItems;
        soloLobbyButton.active = showItems && (inMatch || finished);
        soloNewGameButton.visible = showItems;
        soloNewGameButton.active = showItems && (inMatch || finished || lobby);
        soloStartButton.visible = showItems;
        soloStartButton.active = showItems && (lobby ? snap.canStartGame() : (finished && snap.canContinueSession()));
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
        soloMenuButton.visible = visible;
        soloLobbyButton.visible = visible;
        soloNewGameButton.visible = visible;
        soloStartButton.visible = visible;
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable DurakClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        if (snap == null) {
            return;
        }
        long now = System.nanoTime();
        boolean block3DHover = chromeModalOpen
                || snap.phase() == DurakGamePhase.PAUSED
                || snap.phase() == DurakGamePhase.LOBBY
                || snap.phase() == DurakGamePhase.FINISHED;
        DurakTable3DInteraction.setLatestSnapshot(snap);
        DurakTable3DInteraction.updateHover(mouseX, mouseY, block3DHover);

        DurakHudRenderer.drawTopHeaderAndTurnBar(graphics, font, layout, snap, now);

        playerTooltipZones.clear();
        if (snap.phase() == DurakGamePhase.LOBBY) {
            DurakHudRenderer.drawLobbyPanel(graphics, font, layout, snap);
        } else {
            if (snap.phase().isInMatch() && !snap.spectator() && snap.phase() != DurakGamePhase.FINISHED) {
                DurakHudRenderer.drawMyRoleBanner(graphics, font, layout, snap, now);
            }
            DurakHudRenderer.drawViewerSessionPlaque(graphics, font, layout, snap, playerTooltipZones);
            if (snap.phase() == DurakGamePhase.FINISHED) {
                graphics.flush();
                DurakHudRenderer.drawFinishedOverlay(graphics, font, layout, snap);
                graphics.flush();
            }
        }
    }

    @Override
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable DurakClientSnapshot snap,
                                  int mouseX, int mouseY, float partialTick) {
        if (snap != null && snap.phase() == DurakGamePhase.PAUSED) {
            DurakHudRenderer.drawPausedOverlay(graphics, font, layout, snap);
            graphics.flush();
            if (voteReplaceBotButton != null && voteReplaceBotButton.visible) {
                voteReplaceBotButton.render(graphics, mouseX, mouseY, partialTick);
            }
            if (abortPausedButton != null && abortPausedButton.visible) {
                abortPausedButton.render(graphics, mouseX, mouseY, partialTick);
            }
        }
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable DurakClientSnapshot snap,
                               int mouseX, int mouseY) {
        DurakHudRenderer.renderTooltips(graphics, font, snap, playerTooltipZones, mouseX, mouseY);
    }

    @Override
    public boolean mouseClickedModal(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        if (snap != null && snap.phase() == DurakGamePhase.PAUSED) {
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
    public boolean mouseClicked(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button != 0 || snap == null || snap.spectator() || !snap.phase().isInMatch() || snap.phase() == DurakGamePhase.PAUSED) {
            return false;
        }

        DurakTable3DInteraction.setLatestSnapshot(snap);
        DurakTable3DInteraction.updateHover(mouseX, mouseY, false);

        if (snap.canDrawFromDeck() && DurakTable3DInteraction.isHoveredDeck()) {
            context.sendAction(DurakAction.simple(DurakAction.ActionType.DRAW_CARD));
            return true;
        }
        if (snap.phase() == DurakGamePhase.DRAWING) {
            return false;
        }

        int hoveredHandId = DurakTable3DInteraction.getHoveredHandCardId();
        if (hoveredHandId >= 0) {
            handleHandCardClick(snap, hoveredHandId);
            return true;
        }

        int hoveredSlot = DurakTable3DInteraction.getHoveredSlotIndex();
        if (hoveredSlot >= 0 && hoveredSlot < snap.tableSlots().size()) {
            DurakClientSnapshot.TableSlotView slot = snap.tableSlots().get(hoveredSlot);
            boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());
            boolean isMainAttacker = Objects.equals(snap.viewerUuid(), snap.mainAttackerUuid());
            if (isMainAttacker && slot.isDefended()) {
                context.sendAction(DurakAction.inspectBluff(hoveredSlot));
                return true;
            }
            if (selectedCardId >= 0 && snap.phase() == DurakGamePhase.DEFENDING && isDefender && !slot.isDefended()) {
                context.sendAction(DurakAction.defend(selectedCardId, hoveredSlot));
                setSelectedCardId(-1);
                updateButtonStates(snap, false);
                return true;
            }
        }

        if (selectedCardId != -1) {
            setSelectedCardId(-1);
            updateButtonStates(snap, false);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(@Nullable DurakClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button != 0 || snap == null || snap.spectator()) {
            return false;
        }
        if (selectedCardId >= 0 && snap.phase() == DurakGamePhase.DEFENDING
                && Objects.equals(snap.viewerUuid(), snap.defenderUuid())) {
            DurakTable3DInteraction.setLatestSnapshot(snap);
            DurakTable3DInteraction.updateHover(mouseX, mouseY, false);
            int hoveredSlot = DurakTable3DInteraction.getHoveredSlotIndex();
            if (hoveredSlot >= 0 && hoveredSlot < snap.tableSlots().size()
                    && !snap.tableSlots().get(hoveredSlot).isDefended()) {
                context.sendAction(DurakAction.defend(selectedCardId, hoveredSlot));
                setSelectedCardId(-1);
                updateButtonStates(snap, false);
                return true;
            }
        }
        return false;
    }

    private void handleHandCardClick(DurakClientSnapshot snap, int cardId) {
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());

        if (snap.phase() == DurakGamePhase.DEFENDING && isDefender) {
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
                    context.sendAction(DurakAction.defend(cardId, singleUndefendedIdx));
                }
                setSelectedCardId(-1);
            } else {
                setSelectedCardId(cardId);
                animController.playSfx(ModSounds.CARD_SELECT.get(), 1.0F, 0.75F);
            }
            updateButtonStates(snap, false);
            return;
        }

        if (!isDefender && (snap.phase() == DurakGamePhase.ATTACKING
                || snap.phase() == DurakGamePhase.DEFENDING
                || snap.phase() == DurakGamePhase.TAKING_THROW_IN)) {
            context.sendAction(DurakAction.card(DurakAction.ActionType.ATTACK, cardId));
            setSelectedCardId(-1);
        }
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Collections.unmodifiableMap(lastSeatPos);
    }

    @Override
    public float[] getViewerEmoteAnchor(TableGeometry geo) {
        return new float[]{geo.centerX, geo.screenH - 52};
    }
}
