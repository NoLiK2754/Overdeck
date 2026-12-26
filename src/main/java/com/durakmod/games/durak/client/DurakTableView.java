package com.durakmod.games.durak.client;

import com.durakmod.core.card.Card;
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
 * Isolated Durak GUI view hosted inside {@code core.client.TableScreen}.
 * Manages ONLY Durak gameplay controls, cards, slots, HUD, and animations.
 */
public final class DurakTableView implements TableGameView<DurakClientSnapshot> {
    private Context context;
    private final DurakTableLayout layout = new DurakTableLayout();
    private final DurakAnimationController animController = new DurakAnimationController();
    private final DurakCardsRenderer cardsRenderer = new DurakCardsRenderer();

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

    private int selectedCardId = -1;

    private final List<DurakTableLayout.CardHitBox> handHitBoxes = new ArrayList<>();
    private final List<DurakTableLayout.SlotHitBox> slotHitBoxes = new ArrayList<>();
    private final List<DurakTableLayout.PlayerTooltipZone> playerTooltipZones = new ArrayList<>();
    @Nullable
    private TableGeometry.RectHitBox deckHitBox;

    private final Map<Integer, float[]> lastHandCardPos = new HashMap<>();
    private final Map<UUID, float[]> lastSeatPos = new HashMap<>();
    private final List<float[]> lastSlotPos = new ArrayList<>();
    @Nullable
    private DurakClientSnapshot previousSnapshot;

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        this.layout.recompute(context.geometry());
        TableGeometry geo = context.geometry();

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

        // In-match action buttons underneath discard pile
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
                        selectedCardId = -1;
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

        // Pause overlay buttons (rendered on overlay layer)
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
    }

    @Override
    public void onSnapshotUpdated(@Nullable DurakClientSnapshot next) {
        if (next != null && selectedCardId >= 0) {
            boolean stillInHand = next.myHand().stream().anyMatch(c -> c.getId() == selectedCardId);
            boolean stillDefending = next.phase() == DurakGamePhase.DEFENDING
                    && Objects.equals(next.viewerUuid(), next.defenderUuid());
            if (!stillInHand || !stillDefending) {
                selectedCardId = -1;
            }
        }
        if (next != null && previousSnapshot != null && layout.geo != null) {
            animController.onSnapshotUpdated(previousSnapshot, next, layout, lastHandCardPos, lastSeatPos, lastSlotPos);
        }
        previousSnapshot = next;
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        if (event instanceof DurakBluffCaughtEvent caught) {
            animController.triggerBluffCaught(caught.slotIndex());
        }
    }

    @Override
    public void updateButtonStates(@Nullable DurakClientSnapshot snap, boolean chromeModalOpen) {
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
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable DurakClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        if (snap == null) {
            return;
        }
        long now = System.nanoTime();
        animController.pruneFinishedFlights(now);

        DurakHudRenderer.drawTopHeaderAndTurnBar(graphics, font, layout, snap, now);

        playerTooltipZones.clear();
        if (snap.phase() == DurakGamePhase.LOBBY) {
            DurakHudRenderer.drawLobbyPanel(graphics, font, layout, snap);
        } else {
            DurakHudRenderer.drawCircularOpponents(graphics, font, layout, snap, now, lastSeatPos, playerTooltipZones);
            deckHitBox = cardsRenderer.drawDeckAndDiscard(graphics, font, layout, snap, mouseX, mouseY, now);
            cardsRenderer.drawCenterPlayfield(
                    graphics, layout, animController, snap, selectedCardId, mouseX, mouseY, now, slotHitBoxes, lastSlotPos);
            if (snap.phase() != DurakGamePhase.FINISHED) {
                cardsRenderer.drawPlayerHand(
                        graphics, font, layout, animController, snap, selectedCardId, mouseX, mouseY, now, handHitBoxes, lastHandCardPos);
            } else {
                handHitBoxes.clear();
            }
            DurakHudRenderer.drawViewerSessionPlaque(graphics, font, layout, snap, playerTooltipZones);
            animController.renderActiveFlights(graphics, now);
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
        if (snap.canDrawFromDeck() && deckHitBox != null && deckHitBox.contains(mouseX, mouseY)) {
            context.sendAction(DurakAction.simple(DurakAction.ActionType.DRAW_CARD));
            return true;
        }
        if (snap.phase() == DurakGamePhase.DRAWING) {
            return false;
        }
        for (int i = handHitBoxes.size() - 1; i >= 0; i--) {
            DurakTableLayout.CardHitBox hb = handHitBoxes.get(i);
            if (hb.contains(mouseX, mouseY)) {
                handleHandCardClick(snap, hb.card());
                return true;
            }
        }

        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean isMainAttacker = Objects.equals(snap.viewerUuid(), snap.mainAttackerUuid());
        if (isMainAttacker) {
            for (DurakTableLayout.SlotHitBox sb : slotHitBoxes) {
                if (sb.defended() && sb.contains(mouseX, mouseY)) {
                    context.sendAction(DurakAction.inspectBluff(sb.slotIndex()));
                    return true;
                }
            }
        }
        if (selectedCardId >= 0 && snap.phase() == DurakGamePhase.DEFENDING && isDefender) {
            for (DurakTableLayout.SlotHitBox sb : slotHitBoxes) {
                if (!sb.defended() && sb.contains(mouseX, mouseY)) {
                    context.sendAction(DurakAction.defend(selectedCardId, sb.slotIndex()));
                    selectedCardId = -1;
                    updateButtonStates(snap, false);
                    return true;
                }
            }
        }
        if (selectedCardId != -1) {
            selectedCardId = -1;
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
            for (DurakTableLayout.SlotHitBox sb : slotHitBoxes) {
                if (!sb.defended() && sb.contains(mouseX, mouseY)) {
                    context.sendAction(DurakAction.defend(selectedCardId, sb.slotIndex()));
                    selectedCardId = -1;
                    updateButtonStates(snap, false);
                    return true;
                }
            }
        }
        return false;
    }

    private void handleHandCardClick(DurakClientSnapshot snap, Card card) {
        int cardId = card.getId();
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
                selectedCardId = -1;
            } else {
                selectedCardId = cardId;
                animController.playSfx(ModSounds.CARD_SELECT.get(), 1.0F, 0.75F);
            }
            updateButtonStates(snap, false);
            return;
        }

        if (!isDefender && (snap.phase() == DurakGamePhase.ATTACKING
                || snap.phase() == DurakGamePhase.DEFENDING
                || snap.phase() == DurakGamePhase.TAKING_THROW_IN)) {
            context.sendAction(DurakAction.card(DurakAction.ActionType.ATTACK, cardId));
            selectedCardId = -1;
        }
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Collections.unmodifiableMap(lastSeatPos);
    }
}
