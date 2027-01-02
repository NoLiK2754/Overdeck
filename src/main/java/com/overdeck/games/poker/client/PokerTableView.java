package com.overdeck.games.poker.client;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import com.overdeck.core.card.Suit;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.client.TableGameView;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.core.client.ui.GameInfoModal;
import com.overdeck.core.client.ui.LobbyGameShowcasePanel;
import com.overdeck.core.client.ui.TableButton;
import com.overdeck.core.client.ui.TableCardPreviewOverlay;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.games.poker.PokerGameModule;
import com.overdeck.games.poker.engine.PokerAction;
import com.overdeck.games.poker.engine.PokerBotAI;
import com.overdeck.games.poker.engine.PokerClientSnapshot;
import com.overdeck.games.poker.engine.PokerDrawHint;
import com.overdeck.games.poker.engine.PokerEvent;
import com.overdeck.games.poker.engine.PokerHandRank;
import com.overdeck.games.poker.engine.PokerPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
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
 * 2D HUD, lobby showcase, interactive No-Limit betting dock (Fold / Check-Call / Raise slider & presets),
 * Live Hand Helper pill, and 1-click Hand Rankings Cheat Sheet for Texas Hold'em Poker.
 */
public final class PokerTableView implements TableGameView<PokerClientSnapshot> {
    private Context context;
    private final LobbyGameShowcasePanel lobbyShowcase = new LobbyGameShowcasePanel();
    private final GameInfoModal gameInfoModal = new GameInfoModal();
    private final PokerCheatSheetModal cheatSheetModal = new PokerCheatSheetModal();

    // Betting dock widgets
    private TableButton foldButton;
    private TableButton callButton;
    private TableButton raiseButton;
    private TableButton presetMinButton;
    private TableButton presetHalfPotButton;
    private TableButton presetPotButton;
    private TableButton presetAllInButton;
    private TableButton rebuyButton;
    private TableButton cheatSheetButton;

    // Match end & pause widgets
    private TableButton nextMatchButton;
    private TableButton returnLobbyButton;
    private TableButton voteReplaceBotButton;
    private TableButton abortPausedButton;

    // Raise slider state
    private int sliderX, sliderY, sliderW, sliderH;
    private boolean draggingSlider = false;
    private int selectedRaiseTotal = 0;
    private int lastSyncedMinRaise = -1;
    private int lastSyncedMaxRaise = -1;

    private boolean chromeModalOpen = false;
    private int spectatorPreviewCatalogIndex = -1;
    @Nullable
    private PokerClientSnapshot latestSnapshot;

    private boolean isEffectiveSpectator(@Nullable PokerClientSnapshot snap) {
        if (snap == null || snap.spectator()) return true;
        Minecraft mc = Minecraft.getInstance();
        return !TableBlockEntity.isClientValidSeatedPlayer(mc.level, context.tablePos(), mc.player);
    }

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        TableGeometry geo = context.geometry();
        PokerTable3DInteraction.setActiveTable(context.tablePos());

        // Bottom-right betting dock layout
        int dockW = 248;
        int dockX = geo.screenW - dockW - 10;
        int row2Y = Math.max(86, geo.screenH - 28);
        int row1Y = row2Y - 22;
        this.sliderW = dockW - 12;
        this.sliderH = 12;
        this.sliderX = dockX + 6;
        this.sliderY = row1Y - 17;

        int presetW = 56;
        int presetGap = 4;
        this.presetMinButton = new TableButton(dockX + 6, row1Y, presetW, 17,
                Component.translatable("gui.overdeck.poker.preset.min"),
                b -> applyRaisePreset(0),
                TableButton.Style.WOOD_GOLD);
        this.presetHalfPotButton = new TableButton(dockX + 6 + (presetW + presetGap), row1Y, presetW, 17,
                Component.translatable("gui.overdeck.poker.preset.half_pot"),
                b -> applyRaisePreset(1),
                TableButton.Style.WOOD_GOLD);
        this.presetPotButton = new TableButton(dockX + 6 + (presetW + presetGap) * 2, row1Y, presetW, 17,
                Component.translatable("gui.overdeck.poker.preset.pot"),
                b -> applyRaisePreset(2),
                TableButton.Style.WOOD_GOLD);
        this.presetAllInButton = new TableButton(dockX + 6 + (presetW + presetGap) * 3, row1Y, presetW, 17,
                Component.translatable("gui.overdeck.poker.preset.all_in"),
                b -> applyRaisePreset(3),
                TableButton.Style.CRIMSON);

        this.foldButton = new TableButton(dockX + 6, row2Y, 72, 20,
                Component.translatable("gui.overdeck.poker.button.fold"),
                b -> context.sendAction(PokerAction.fold()),
                TableButton.Style.CRIMSON);
        this.callButton = new TableButton(dockX + 82, row2Y, 80, 20,
                Component.translatable("gui.overdeck.poker.button.check"),
                b -> context.sendAction(PokerAction.checkOrCall()),
                TableButton.Style.EMERALD);
        this.raiseButton = new TableButton(dockX + 166, row2Y, 76, 20,
                Component.translatable("gui.overdeck.poker.button.raise"),
                b -> sendCurrentRaise(),
                TableButton.Style.WOOD_GOLD);

        this.rebuyButton = new TableButton(geo.centerX - 68, geo.bottomMusicY - 30, 136, 20,
                Component.translatable("gui.overdeck.poker.button.rebuy"),
                b -> context.sendAction(PokerAction.rebuy()),
                TableButton.Style.EMERALD);

        this.cheatSheetButton = new TableButton(10, 8, 88, 17,
                Component.translatable("gui.overdeck.poker.button.cheatsheet"),
                b -> cheatSheetModal.toggle(),
                TableButton.Style.WOOD_GOLD);

        context.addBaseWidget(presetMinButton);
        context.addBaseWidget(presetHalfPotButton);
        context.addBaseWidget(presetPotButton);
        context.addBaseWidget(presetAllInButton);
        context.addBaseWidget(foldButton);
        context.addBaseWidget(callButton);
        context.addBaseWidget(raiseButton);
        context.addBaseWidget(rebuyButton);
        context.addBaseWidget(cheatSheetButton);

        int finY = geo.bottomMusicY - 30;
        this.nextMatchButton = new TableButton(geo.centerX - 118, finY, 128, 19,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> context.sendAction(PokerAction.nextMatch()),
                TableButton.Style.EMERALD);
        this.returnLobbyButton = new TableButton(geo.centerX + 16, finY, 102, 19,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> context.sendAction(PokerAction.returnToLobby()),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(nextMatchButton);
        context.addBaseWidget(returnLobbyButton);

        this.voteReplaceBotButton = new TableButton(geo.centerX - 122, geo.centerY + 18, 120, 20,
                Component.translatable("gui.overdeck.button.continue_with_bot"),
                b -> context.sendAction(PokerAction.voteReplaceBot()),
                TableButton.Style.EMERALD);
        this.abortPausedButton = new TableButton(geo.centerX + 4, geo.centerY + 18, 118, 20,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> context.sendAction(PokerAction.returnToLobby()),
                TableButton.Style.CRIMSON);
        context.addOverlayWidget(voteReplaceBotButton);
        context.addOverlayWidget(abortPausedButton);
    }

    @Override
    public void onClosed() {
        draggingSlider = false;
        cheatSheetModal.close();
        PokerTable3DInteraction.clearViewState();
    }

    @Override
    public void onSnapshotUpdated(@Nullable PokerClientSnapshot snapshot) {
        this.latestSnapshot = snapshot;
        PokerTable3DInteraction.setLatestSnapshot(snapshot);
        if (snapshot != null && snapshot.viewerTurn()) {
            int minR = snapshot.minRaiseTotal();
            int maxR = snapshot.maxRaiseTotal();
            if (minR != lastSyncedMinRaise || maxR != lastSyncedMaxRaise
                    || selectedRaiseTotal < minR || selectedRaiseTotal > maxR) {
                selectedRaiseTotal = minR;
                lastSyncedMinRaise = minR;
                lastSyncedMaxRaise = maxR;
            }
        } else {
            draggingSlider = false;
            lastSyncedMinRaise = -1;
            lastSyncedMaxRaise = -1;
        }
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        if (event instanceof PokerEvent pe) {
            var sm = Minecraft.getInstance().getSoundManager();
            switch (pe.type()) {
                case DEAL_CARDS -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SHUFFLE.get(), 1.05F, 0.78F));
                case FLOP_REVEALED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.02F, 0.80F));
                case TURN_REVEALED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.14F, 0.85F));
                case RIVER_REVEALED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.26F, 0.90F));
                case PLAYER_CHECK -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.72F, 0.65F));
                case PLAYER_CALL -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.32F, 0.68F));
                case PLAYER_BET_OR_RAISE -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.46F, 0.78F));
                case PLAYER_ALL_IN -> sm.play(SimpleSoundInstance.forUI(ModSounds.BLUFF_CAUGHT.get(), 1.12F, 0.82F));
                case PLAYER_FOLD -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SWEEP.get(), 0.88F, 0.58F));
                case SHOWDOWN_WIN -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.58F, 0.90F));
                case BLINDS_INCREASED -> sm.play(SimpleSoundInstance.forUI(ModSounds.BLUFF_CAUGHT.get(), 1.32F, 0.65F));
            }
        }
    }

    @Override
    public void updateButtonStates(@Nullable PokerClientSnapshot snap, boolean chromeModalOpen) {
        this.chromeModalOpen = chromeModalOpen;
        if (foldButton == null) return;
        if (snap == null || chromeModalOpen) {
            setAllVisible(false);
            return;
        }
        this.latestSnapshot = snap;
        boolean spectator = isEffectiveSpectator(snap);
        if (snap.phase() != PokerPhase.LOBBY || !spectator) {
            spectatorPreviewCatalogIndex = -1;
        }

        boolean inMatch = snap.phase().isInMatch();
        cheatSheetButton.visible = inMatch && !cheatSheetModal.isOpen() && !context.isFocusMode();
        cheatSheetButton.active = cheatSheetButton.visible;

        boolean myTurn = !spectator && snap.viewerTurn() && !cheatSheetModal.isOpen();
        boolean canRaise = myTurn && snap.maxRaiseTotal() > snap.currentStreetBet() && snap.maxRaiseTotal() >= snap.minRaiseTotal();

        foldButton.visible = myTurn;
        foldButton.active = myTurn;

        callButton.visible = myTurn;
        callButton.active = myTurn;
        if (myTurn) {
            if (snap.canCheck()) {
                callButton.setMessage(Component.translatable("gui.overdeck.poker.button.check"));
            } else {
                callButton.setMessage(Component.translatable("gui.overdeck.poker.button.call", snap.callAmount()));
            }
        }

        raiseButton.visible = myTurn && canRaise;
        raiseButton.active = raiseButton.visible;
        if (raiseButton.visible) {
            if (selectedRaiseTotal >= snap.maxRaiseTotal()) {
                raiseButton.setMessage(Component.translatable("gui.overdeck.poker.button.all_in_amt", snap.maxRaiseTotal()));
            } else if (snap.currentStreetBet() == 0) {
                raiseButton.setMessage(Component.translatable("gui.overdeck.poker.button.bet", selectedRaiseTotal));
            } else {
                raiseButton.setMessage(Component.translatable("gui.overdeck.poker.button.raise_to", selectedRaiseTotal));
            }
        }

        presetMinButton.visible = raiseButton.visible;
        presetMinButton.active = raiseButton.visible;
        presetHalfPotButton.visible = raiseButton.visible;
        presetHalfPotButton.active = raiseButton.visible;
        presetPotButton.visible = raiseButton.visible;
        presetPotButton.active = raiseButton.visible;
        presetAllInButton.visible = raiseButton.visible;
        presetAllInButton.active = raiseButton.visible;

        boolean showRebuy = !spectator && snap.canRebuy() && !cheatSheetModal.isOpen();
        rebuyButton.visible = showRebuy;
        rebuyButton.active = showRebuy;
        if (showRebuy) {
            rebuyButton.setMessage(Component.translatable("gui.overdeck.poker.button.rebuy_amt",
                    snap.startingStack().chips()));
        }

        boolean fin = snap.phase() == PokerPhase.MATCH_END;
        nextMatchButton.visible = fin && !spectator;
        nextMatchButton.active = fin && !spectator;
        if (fin && snap.autoContinueTicks() > 0) {
            int secs = Math.max(1, (snap.autoContinueTicks() + 19) / 20);
            nextMatchButton.setMessage(Component.translatable("gui.overdeck.button.continue_countdown", secs));
        } else {
            nextMatchButton.setMessage(Component.translatable("gui.overdeck.button.new_game"));
        }
        returnLobbyButton.visible = fin && !spectator;
        returnLobbyButton.active = fin && !spectator;

        boolean paused = snap.phase() == PokerPhase.PAUSED_MISSING_PLAYER;
        voteReplaceBotButton.visible = paused && !spectator && !snap.pausedLeaverViewer();
        voteReplaceBotButton.active = voteReplaceBotButton.visible && !snap.viewerVotedReplace();
        abortPausedButton.visible = paused && !spectator;
        abortPausedButton.active = abortPausedButton.visible;
    }

    private void setAllVisible(boolean v) {
        foldButton.visible = v;
        callButton.visible = v;
        raiseButton.visible = v;
        presetMinButton.visible = v;
        presetHalfPotButton.visible = v;
        presetPotButton.visible = v;
        presetAllInButton.visible = v;
        rebuyButton.visible = v;
        cheatSheetButton.visible = v;
        nextMatchButton.visible = v;
        returnLobbyButton.visible = v;
        voteReplaceBotButton.visible = v;
        abortPausedButton.visible = v;
    }

    private void applyRaisePreset(int presetIdx) {
        if (latestSnapshot == null || !latestSnapshot.viewerTurn()) return;
        int minR = latestSnapshot.minRaiseTotal();
        int maxR = latestSnapshot.maxRaiseTotal();
        int pot = Math.max(latestSnapshot.currentBigBlind() * 2, latestSnapshot.potTotal());
        int target = switch (presetIdx) {
            case 0 -> minR;
            case 1 -> latestSnapshot.currentStreetBet() + pot / 2;
            case 2 -> latestSnapshot.currentStreetBet() + pot;
            default -> maxR;
        };
        selectedRaiseTotal = Mth.clamp(roundBetStep(target, latestSnapshot.currentBigBlind()), minR, maxR);
        if (presetIdx == 3) {
            selectedRaiseTotal = maxR;
        }
        updateButtonStates(latestSnapshot, chromeModalOpen);
    }

    private void sendCurrentRaise() {
        if (latestSnapshot == null || !latestSnapshot.viewerTurn()) return;
        if (selectedRaiseTotal >= latestSnapshot.maxRaiseTotal()) {
            context.sendAction(PokerAction.allIn());
        } else {
            context.sendAction(PokerAction.betOrRaise(selectedRaiseTotal));
        }
    }

    private static int roundBetStep(int value, int bigBlind) {
        int step = Math.max(5, bigBlind / 2);
        return ((value + step / 2) / step) * step;
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable PokerClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        if (snap == null) return;
        this.latestSnapshot = snap;
        boolean block3D = chromeModalOpen
                || cheatSheetModal.isOpen()
                || snap.phase() == PokerPhase.LOBBY
                || snap.phase() == PokerPhase.PAUSED_MISSING_PLAYER
                || snap.phase() == PokerPhase.MATCH_END;
        PokerTable3DInteraction.setLatestSnapshot(snap);
        PokerTable3DInteraction.updateHover(mouseX, mouseY, block3D);

        TableGeometry geo = context.geometry();
        if (snap.phase() == PokerPhase.LOBBY) {
            if (!chromeModalOpen) {
                renderLobbyShowcase(graphics, font, snap, mouseX, mouseY);
            }
            return;
        }
        if (gameInfoModal.isOpen()) {
            gameInfoModal.close();
        }

        if (!context.isFocusMode()) {
            renderTopInfoBar(graphics, font, geo, snap);
            renderStacksPanel(graphics, font, snap);
            if (snap.noobCoachEnabled() && snap.phase() != PokerPhase.HAND_SHOWDOWN) {
                renderNoobStreetExplainer(graphics, font, geo, snap);
            }
        }

        // Live Hand Helper pill (bottom-left)
        if (snap.handHelperEnabled() && snap.viewerHandRank() != null && !snap.viewerHoleCards().isEmpty()) {
            renderLiveHandHelper(graphics, font, geo, snap);
        }

        // Betting dock backdrop & interactive raise slider (+ Noob Coach panel & button highlight)
        if (foldButton != null && foldButton.visible) {
            renderBettingDock(graphics, font, snap, mouseX, mouseY);
            if (snap.noobCoachEnabled() && !context.isFocusMode()) {
                renderNoobCoachOverlay(graphics, font, snap);
            }
        }

        // Showdown win banner
        if (snap.phase() == PokerPhase.HAND_SHOWDOWN && !snap.winnerUuids().isEmpty()) {
            renderShowdownBanner(graphics, font, geo, snap);
        }

        // Tournament Champion panel
        if (snap.phase() == PokerPhase.MATCH_END) {
            renderMatchEndPanel(graphics, font, geo, snap);
        }
    }

    private void renderTopInfoBar(GuiGraphics graphics, Font font, TableGeometry geo, PokerClientSnapshot snap) {
        Component info = Component.translatable("gui.overdeck.poker.hud.top_bar",
                snap.handNumber(),
                snap.currentSmallBlind(),
                snap.currentBigBlind(),
                snap.potTotal());
        Component status = buildStatusComponent(snap);
        String combined = info.getString() + "  |  " + status.getString();
        int barW = Math.min(geo.screenW - 76, Math.max(210, font.width(combined) + 22));
        int barX = geo.centerX - barW / 2;
        graphics.fill(barX, 8, barX + barW, 24, 0xCC0C2A19);
        graphics.renderOutline(barX, 8, barW, 16, 0xFFCFA24A);
        graphics.drawCenteredString(font, Component.literal(font.plainSubstrByWidth(combined, barW - 10)),
                geo.centerX, 12, 0xFFFFEBA0);
    }

    private void renderStacksPanel(GuiGraphics graphics, Font font, PokerClientSnapshot snap) {
        if (snap.seats().isEmpty()) {
            return;
        }
        int px = 10;
        int py = 29;
        int pw = 132;
        int rowH = 12;
        int ph = 18 + snap.seats().size() * rowH;

        graphics.fill(px, py, px + pw, py + ph, 0xC80B2617);
        graphics.renderOutline(px, py, pw, ph, 0xFFCFA24A);

        Component potHdr = Component.translatable("gui.overdeck.poker.hud.pot_header", snap.potTotal());
        graphics.drawString(font, potHdr, px + 6, py + 4, 0xFFFFE599, false);

        int y = py + 16;
        for (PokerClientSnapshot.SeatView seat : snap.seats()) {
            boolean isViewer = Objects.equals(seat.uuid(), snap.viewerUuid());
            if (seat.activeTurn()) {
                graphics.fill(px + 2, y - 1, px + pw - 2, y + rowH - 2, 0x44F2D27A);
            }
            String prefix = seat.dealer() ? "[D] " : "";
            String rawName = BotNameLocalizer.localize(seat.uuid(), seat.name());
            String chipsStr = String.valueOf(seat.chips());
            int chipsW = font.width(chipsStr);
            int maxNameW = pw - 14 - chipsW;
            String displayName = font.plainSubstrByWidth(prefix + rawName, Math.max(24, maxNameW));

            int nameCol;
            if (seat.busted() || seat.folded()) {
                nameCol = 0xFF8E9B92;
            } else if (seat.activeTurn()) {
                nameCol = 0xFFFFE875;
            } else if (isViewer) {
                nameCol = 0xFF88F5B4;
            } else {
                nameCol = 0xFFE6EFE4;
            }
            int chipCol = seat.allIn() ? 0xFFFF7A7A : (seat.busted() ? 0xFF8E9B92 : 0xFFF2D27A);

            graphics.drawString(font, Component.literal(displayName), px + 6, y, nameCol, false);
            graphics.drawString(font, Component.literal(chipsStr), px + pw - 6 - chipsW, y, chipCol, false);
            y += rowH;
        }
    }

    private void renderNoobStreetExplainer(GuiGraphics graphics, Font font, TableGeometry geo, PokerClientSnapshot snap) {
        String key = switch (snap.phase()) {
            case DEALING, PREFLOP -> "gui.overdeck.poker.noob.street.preflop";
            case FLOP -> "gui.overdeck.poker.noob.street.flop";
            case TURN -> "gui.overdeck.poker.noob.street.turn";
            case RIVER -> "gui.overdeck.poker.noob.street.river";
            case ALL_IN_RUNOUT -> "gui.overdeck.poker.noob.street.all_in";
            default -> "";
        };
        if (key.isEmpty()) {
            return;
        }
        Component text = Component.translatable(key);
        int bw = Math.min(geo.screenW - 180, Math.max(180, font.width(text) + 20));
        int bx = geo.centerX - bw / 2;
        int by = 27;
        graphics.fill(bx, by, bx + bw, by + 15, 0xBB0A2216);
        graphics.renderOutline(bx, by, bw, 15, 0xAA6CE0BC);
        graphics.drawCenteredString(font, Component.literal(font.plainSubstrByWidth(text.getString(), bw - 10)),
                geo.centerX, by + 3, 0xFFB8F5DF);
    }

    /**
     * Computes beginner-friendly hand strength, advice key, and recommended button index
     * (0 = Fold, 1 = Check/Call, 2 = Bet/Raise).
     */
    private record NoobAdvice(int strengthPct, int barColor, String strengthKey, String tipKey, int recommendedBtn) {
    }

    private static NoobAdvice computeNoobAdvice(PokerClientSnapshot snap) {
        double raw = (snap.phase() == PokerPhase.PREFLOP || snap.communityCards().isEmpty())
                ? PokerBotAI.evaluatePreflopStrength(snap.viewerHoleCards())
                : PokerBotAI.evaluatePostflopStrength(snap.viewerHoleCards(), snap.communityCards());
        int pct = Mth.clamp((int) Math.round(raw * 100.0), 5, 99);

        String strengthKey;
        int barColor;
        if (pct >= 78) {
            strengthKey = "gui.overdeck.poker.noob.str.monster";
            barColor = 0xFFFFD84A;
        } else if (pct >= 58) {
            strengthKey = "gui.overdeck.poker.noob.str.strong";
            barColor = 0xFF55EE88;
        } else if (pct >= 38) {
            strengthKey = "gui.overdeck.poker.noob.str.medium";
            barColor = 0xFFF2B84B;
        } else {
            strengthKey = "gui.overdeck.poker.noob.str.weak";
            barColor = 0xFFE86666;
        }

        boolean canCheck = snap.canCheck();
        boolean canRaise = snap.maxRaiseTotal() > snap.currentStreetBet() && snap.maxRaiseTotal() >= snap.minRaiseTotal();
        boolean hasDraw = snap.viewerDrawHint() != null && snap.viewerDrawHint() != PokerDrawHint.NONE;
        boolean preflop = snap.phase() == PokerPhase.PREFLOP;

        String tipKey;
        int rec;
        if (pct >= 72) {
            tipKey = canRaise ? "gui.overdeck.poker.noob.tip.raise_strong" : "gui.overdeck.poker.noob.tip.call_strong";
            rec = canRaise ? 2 : 1;
        } else if (pct >= 52) {
            if (canCheck && canRaise && !preflop) {
                tipKey = "gui.overdeck.poker.noob.tip.bet_value";
                rec = 2;
            } else {
                tipKey = canCheck ? "gui.overdeck.poker.noob.tip.check_medium" : "gui.overdeck.poker.noob.tip.call_medium";
                rec = 1;
            }
        } else if (hasDraw) {
            if (canCheck) {
                tipKey = "gui.overdeck.poker.noob.tip.draw_free";
                rec = 1;
            } else if (snap.callAmount() <= Math.max(snap.currentBigBlind() * 3, snap.potTotal() / 2)) {
                tipKey = "gui.overdeck.poker.noob.tip.draw_call";
                rec = 1;
            } else {
                tipKey = "gui.overdeck.poker.noob.tip.draw_expensive";
                rec = 0;
            }
        } else if (canCheck) {
            tipKey = "gui.overdeck.poker.noob.tip.free_check";
            rec = 1;
        } else if (preflop && snap.callAmount() <= snap.currentBigBlind() && pct >= 34) {
            tipKey = "gui.overdeck.poker.noob.tip.cheap_call";
            rec = 1;
        } else {
            tipKey = "gui.overdeck.poker.noob.tip.fold_weak";
            rec = 0;
        }
        return new NoobAdvice(pct, barColor, strengthKey, tipKey, rec);
    }

    private void renderNoobCoachOverlay(GuiGraphics graphics, Font font, PokerClientSnapshot snap) {
        NoobAdvice advice = computeNoobAdvice(snap);
        int dockX = foldButton.getX() - 6;
        int dockW = 248;
        int dockTop = raiseButton.visible ? (sliderY - 14) : (foldButton.getY() - 6);

        Component tipComp = Component.translatable(advice.tipKey());
        List<net.minecraft.util.FormattedCharSequence> wrapped = font.split(tipComp, dockW - 14);
        int lines = Math.min(3, Math.max(1, wrapped.size()));
        int coachH = 26 + lines * 10;
        int coachY = Math.max(46, dockTop - coachH - 4);

        graphics.fill(dockX, coachY, dockX + dockW, coachY + coachH, 0xDF0A2518);
        graphics.renderOutline(dockX, coachY, dockW, coachH, 0xFF6CE0BC);

        // Header + strength meter bar
        Component hdr = Component.translatable("gui.overdeck.poker.noob.strength_hdr",
                Component.translatable(advice.strengthKey()), advice.strengthPct());
        graphics.drawString(font, hdr, dockX + 7, coachY + 5, advice.barColor(), false);

        int barX = dockX + 7;
        int barY = coachY + 16;
        int barW = dockW - 14;
        graphics.fill(barX, barY, barX + barW, barY + 4, 0xFF173824);
        int fillW = Math.max(2, Math.round(barW * (advice.strengthPct() / 100.0F)));
        graphics.fill(barX, barY, barX + fillW, barY + 4, advice.barColor());

        int ty = coachY + 23;
        for (int i = 0; i < lines; i++) {
            graphics.drawString(font, wrapped.get(i), dockX + 7, ty, 0xFFE5F6EE, false);
            ty += 10;
        }

        // Pulsing gold indicator frame around the recommended action button
        TableButton recBtn = switch (advice.recommendedBtn()) {
            case 0 -> foldButton;
            case 2 -> (raiseButton != null && raiseButton.visible) ? raiseButton : callButton;
            default -> callButton;
        };
        if (recBtn != null && recBtn.visible) {
            float pulse = 0.55F + 0.45F * (float) Math.sin(System.nanoTime() / 220_000_000.0);
            int alpha = Math.round(160 + 95 * pulse);
            int outlineCol = (alpha << 24) | 0x6CE0BC;
            graphics.renderOutline(recBtn.getX() - 2, recBtn.getY() - 2,
                    recBtn.getWidth() + 4, recBtn.getHeight() + 4, outlineCol);
        }
    }

    private void renderLiveHandHelper(GuiGraphics graphics, Font font, TableGeometry geo, PokerClientSnapshot snap) {
        Component handName = Component.translatable(snap.viewerHandRank().translationKey());
        String rankDetail = formatRankDetail(snap);
        String titleLine = rankDetail.isEmpty() ? handName.getString() : (handName.getString() + " (" + rankDetail + ")");
        boolean hasDraw = snap.viewerDrawHint() != null && snap.viewerDrawHint() != PokerDrawHint.NONE;
        String drawLine = hasDraw ? Component.translatable(snap.viewerDrawHint().translationKey()).getString() : "";

        int padX = 10;
        int boxW = Math.max(128, Math.max(font.width(titleLine), font.width(drawLine)) + padX * 2);
        int boxH = hasDraw ? 32 : 20;
        int boxX = 10;
        int boxY = Math.max(40, geo.screenH - boxH - 32);

        graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xD80B2617);
        graphics.renderOutline(boxX, boxY, boxW, boxH, hasDraw ? 0xFF6CE0BC : 0xFFCFA24A);
        graphics.drawString(font, Component.literal(titleLine), boxX + padX, boxY + 6, 0xFFFFE885, false);
        if (hasDraw) {
            graphics.drawString(font, Component.literal(drawLine), boxX + padX, boxY + 18, 0xFF7BEFD0, false);
        }
    }

    private void renderBettingDock(GuiGraphics graphics, Font font, PokerClientSnapshot snap, int mouseX, int mouseY) {
        int dockX = foldButton.getX() - 6;
        int dockW = 248;
        int topY = raiseButton.visible ? (sliderY - 14) : (foldButton.getY() - 6);
        int bottomY = foldButton.getY() + foldButton.getHeight() + 6;
        graphics.fill(dockX, topY, dockX + dockW, bottomY, 0xD80B2617);
        graphics.renderOutline(dockX, topY, dockW, bottomY - topY, 0xFFCFA24A);

        if (raiseButton.visible) {
            int minR = snap.minRaiseTotal();
            int maxR = Math.max(minR, snap.maxRaiseTotal());
            float frac = (maxR <= minR) ? 1.0F : (float) (selectedRaiseTotal - minR) / (float) (maxR - minR);
            frac = Mth.clamp(frac, 0.0F, 1.0F);

            // Header label above slider
            Component label = Component.translatable("gui.overdeck.poker.hud.raise_slider", selectedRaiseTotal);
            graphics.drawCenteredString(font, label, sliderX + sliderW / 2, sliderY - 11, 0xFFFFE599);

            // Track
            int trackY = sliderY + sliderH / 2 - 2;
            graphics.fill(sliderX, trackY, sliderX + sliderW, trackY + 4, 0xFF173824);
            int fillW = Math.round(sliderW * frac);
            if (fillW > 0) {
                graphics.fill(sliderX, trackY, sliderX + fillW, trackY + 4, 0xFFCFA24A);
            }
            graphics.renderOutline(sliderX, trackY, sliderW, 4, 0xFF7D622A);

            // Knob
            int knobW = 8;
            int knobX = sliderX + Math.round((sliderW - knobW) * frac);
            boolean hoverSlider = mouseX >= sliderX - 4 && mouseX <= sliderX + sliderW + 4
                    && mouseY >= sliderY - 2 && mouseY <= sliderY + sliderH + 2;
            graphics.fill(knobX, sliderY, knobX + knobW, sliderY + sliderH,
                    (draggingSlider || hoverSlider) ? 0xFFFFE885 : 0xFFF2D27A);
            graphics.renderOutline(knobX, sliderY, knobW, sliderH, 0xFF3A2A0A);
        }
    }

    private void renderShowdownBanner(GuiGraphics graphics, Font font, TableGeometry geo, PokerClientSnapshot snap) {
        StringBuilder names = new StringBuilder();
        int totalWon = 0;
        for (UUID wId : snap.winnerUuids()) {
            for (PokerClientSnapshot.SeatView sv : snap.seats()) {
                if (sv.uuid().equals(wId)) {
                    if (!names.isEmpty()) names.append(", ");
                    names.append(BotNameLocalizer.localize(sv.uuid(), sv.name()));
                    totalWon += sv.showdownPayout();
                    break;
                }
            }
        }
        String rankStr = snap.winningHandRank() != null
                ? " — " + Component.translatable(snap.winningHandRank().translationKey()).getString()
                : "";
        Component banner = Component.literal(names + rankStr + " (+" + totalWon + ")");
        int bw = Math.min(geo.screenW - 30, Math.max(180, font.width(banner) + 28));
        int bx = geo.centerX - bw / 2;
        int by = 28;
        graphics.fill(bx, by, bx + bw, by + 18, 0xE0113822);
        graphics.renderOutline(bx, by, bw, 18, 0xFFF2D27A);
        graphics.drawCenteredString(font, banner, geo.centerX, by + 5, 0xFF7BFF9E);
    }

    private void renderMatchEndPanel(GuiGraphics graphics, Font font, TableGeometry geo, PokerClientSnapshot snap) {
        List<PokerClientSnapshot.SeatView> ranked = new ArrayList<>(snap.seats());
        ranked.sort(Comparator.comparingInt(PokerClientSnapshot.SeatView::chips).reversed());

        int rows = Math.min(6, ranked.size());
        int pw = 276;
        int ph = 46 + rows * 13;
        int px = geo.centerX - pw / 2;
        int py = geo.bottomMusicY - ph - 36;
        graphics.fill(px, py, px + pw, py + ph, 0xDD0C2A19);
        graphics.renderOutline(px, py, pw, ph, 0xFFF2D27A);

        String champName = BotNameLocalizer.localize(snap.matchChampionUuid(), snap.matchChampionName());
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.poker.status.tournament_winner", champName),
                geo.centerX, py + 8, 0xFFFFE599);

        int y = py + 24;
        for (int i = 0; i < rows; i++) {
            PokerClientSnapshot.SeatView s = ranked.get(i);
            String name = BotNameLocalizer.localize(s.uuid(), s.name());
            String line = (i + 1) + ". " + name + " — " + s.chips() + " (" + s.handsWon() + ")";
            int col = i == 0 ? 0xFF7BFF9E : 0xFFE6EAD8;
            graphics.drawCenteredString(font, Component.literal(font.plainSubstrByWidth(line, pw - 20)),
                    geo.centerX, y, col);
            y += 13;
        }

        if (snap.autoContinueTicks() > 0) {
            float frac = Mth.clamp(snap.autoContinueTicks() / 100.0F, 0.0F, 1.0F);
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
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable PokerClientSnapshot snap,
                                  int mouseX, int mouseY, float partialTick) {
        if (gameInfoModal.isOpen()) {
            gameInfoModal.render(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (cheatSheetModal.isOpen()) {
            PokerHandRank currentRank = snap != null ? snap.viewerHandRank() : null;
            cheatSheetModal.render(graphics, font, context.geometry(), currentRank, mouseX, mouseY);
            return;
        }
        if (snap != null && snap.phase() == PokerPhase.PAUSED_MISSING_PLAYER) {
            TableGeometry geo = context.geometry();
            graphics.fill(geo.centerX - 130, geo.centerY - 36, geo.centerX + 130, geo.centerY + 46, 0xE60C2A19);
            graphics.renderOutline(geo.centerX - 130, geo.centerY - 36, 260, 82, 0xFFCFA24A);
            graphics.drawCenteredString(font,
                    Component.translatable("gui.overdeck.status.paused_player_left", snap.pausedMissingPlayerNames()),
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
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable PokerClientSnapshot snap,
                               int mouseX, int mouseY) {
        if (gameInfoModal.isOpen() || cheatSheetModal.isOpen() || chromeModalOpen || snap == null) return;
        if (snap.phase() == PokerPhase.LOBBY) {
            lobbyShowcase.renderTooltips(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (cheatSheetButton != null && cheatSheetButton.visible && cheatSheetButton.isMouseOver(mouseX, mouseY)) {
            graphics.renderTooltip(font,
                    Component.translatable("gui.overdeck.poker.cheatsheet.tooltip"),
                    mouseX, mouseY);
            return;
        }
        if (snap.noobCoachEnabled()) {
            if (foldButton != null && foldButton.visible && foldButton.isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(font, Component.translatable("gui.overdeck.poker.noob.btn.fold"), mouseX, mouseY);
                return;
            }
            if (callButton != null && callButton.visible && callButton.isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(font, Component.translatable(
                        snap.canCheck() ? "gui.overdeck.poker.noob.btn.check" : "gui.overdeck.poker.noob.btn.call"),
                        mouseX, mouseY);
                return;
            }
            if (raiseButton != null && raiseButton.visible && raiseButton.isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(font, Component.translatable("gui.overdeck.poker.noob.btn.raise"), mouseX, mouseY);
                return;
            }
            if (rebuyButton != null && rebuyButton.visible && rebuyButton.isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(font, Component.translatable("gui.overdeck.poker.noob.btn.rebuy"), mouseX, mouseY);
                return;
            }
        }
        int hoveredId = PokerTable3DInteraction.getHoveredCommunityCardId();
        if (hoveredId < 0) {
            hoveredId = PokerTable3DInteraction.getHoveredHandCardId();
        }
        if (hoveredId >= 0 && hoveredId < Card.TOTAL_CARDS) {
            Card c = Card.fromId(hoveredId);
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

        PokerTable3DInteraction.HoveredPokerChips chips = PokerTable3DInteraction.getHoveredChips();
        if (chips != null) {
            List<Component> lines = new ArrayList<>();
            if (chips.isPot()) {
                lines.add(Component.translatable("gui.overdeck.poker.tooltip.pot", chips.chips()));
            } else {
                String name = BotNameLocalizer.localize(chips.ownerUuid(), chips.ownerName());
                if (chips.isStreetBet()) {
                    lines.add(Component.translatable("gui.overdeck.poker.tooltip.street_bet", name, chips.streetBet()));
                    lines.add(Component.translatable("gui.overdeck.poker.tooltip.stack", chips.chips()));
                } else {
                    lines.add(Component.translatable("gui.overdeck.poker.tooltip.player_stack", name, chips.chips()));
                    if (chips.streetBet() > 0) {
                        lines.add(Component.translatable("gui.overdeck.poker.tooltip.current_bet", chips.streetBet()));
                    }
                }
            }
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClickedModal(@Nullable PokerClientSnapshot snap, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseClicked(context.geometry(), mouseX, mouseY, button);
        }
        if (cheatSheetModal.isOpen()) {
            return cheatSheetModal.mouseClicked(mouseX, mouseY, button);
        }
        if (snap != null && snap.phase() == PokerPhase.PAUSED_MISSING_PLAYER) {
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
    public boolean mouseClicked(@Nullable PokerClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (snap != null && snap.phase() == PokerPhase.LOBBY && !chromeModalOpen) {
            boolean spectator = isEffectiveSpectator(snap);
            int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
            LobbyGameShowcasePanel.Callbacks cbs = lobbyCallbacks(spectator);
            List<LobbyGameShowcasePanel.SettingDisplayItem> settings = buildLobbySettings(snap, displayIdx, spectator);
            if (lobbyShowcase.handleSettingsClick(context.geometry(), mouseX, mouseY, settings, cbs)) {
                return true;
            }
            return lobbyShowcase.mouseClicked(context.geometry(), mouseX, mouseY, button, cbs);
        }
        if (button == 0 && raiseButton != null && raiseButton.visible && snap != null && snap.viewerTurn()) {
            if (mouseX >= sliderX - 4 && mouseX <= sliderX + sliderW + 4
                    && mouseY >= sliderY - 4 && mouseY <= sliderY + sliderH + 4) {
                draggingSlider = true;
                updateSliderFromMouse(snap, mouseX);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(@Nullable PokerClientSnapshot snap, double mouseX, double mouseY, int button,
                                double dragX, double dragY) {
        if (button == 0 && draggingSlider && snap != null && snap.viewerTurn()) {
            updateSliderFromMouse(snap, mouseX);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(@Nullable PokerClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button == 0 && draggingSlider) {
            draggingSlider = false;
            return true;
        }
        return false;
    }

    private void updateSliderFromMouse(PokerClientSnapshot snap, double mouseX) {
        int minR = snap.minRaiseTotal();
        int maxR = Math.max(minR, snap.maxRaiseTotal());
        float frac = Mth.clamp((float) ((mouseX - sliderX) / Math.max(1, sliderW)), 0.0F, 1.0F);
        if (frac >= 0.985F) {
            selectedRaiseTotal = maxR;
        } else if (frac <= 0.015F) {
            selectedRaiseTotal = minR;
        } else {
            int raw = minR + Math.round((maxR - minR) * frac);
            selectedRaiseTotal = Mth.clamp(roundBetStep(raw, snap.currentBigBlind()), minR, maxR);
        }
        updateButtonStates(snap, chromeModalOpen);
    }

    @Override
    public boolean mouseScrolled(@Nullable PokerClientSnapshot snap, double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        if (snap != null && snap.phase() == PokerPhase.LOBBY) {
            return lobbyShowcase.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        return false;
    }

    @Override
    public boolean keyPressed(@Nullable PokerClientSnapshot snap, int keyCode, int scanCode, int modifiers) {
        if (cheatSheetModal.keyPressed(keyCode)) {
            return true;
        }
        if (gameInfoModal.keyPressed(keyCode)) {
            return true;
        }
        if (snap != null && snap.viewerTurn() && !chromeModalOpen && !isEffectiveSpectator(snap)) {
            if (keyCode == GLFW.GLFW_KEY_F) {
                context.sendAction(PokerAction.fold());
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_C) {
                context.sendAction(PokerAction.checkOrCall());
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_R && raiseButton != null && raiseButton.visible) {
                sendCurrentRaise();
                return true;
            }
        }
        return false;
    }

    @Override
    public void onMenuReturnToLobby() {
        context.sendAction(PokerAction.returnToLobby());
    }

    @Override
    public void onMenuNewGame() {
        context.sendAction(PokerAction.nextMatch());
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Map.of();
    }

    // ---- Lobby showcase wiring ----

    private void renderLobbyShowcase(GuiGraphics graphics, Font font, PokerClientSnapshot snap, int mouseX, int mouseY) {
        boolean spectator = isEffectiveSpectator(snap);
        int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
        CardGameDescriptor selected = GameCatalogRegistry.getByIndex(displayIdx);
        boolean canAddBot = !spectator && snap.seats().size() < 6 && snap.botCount() < 5;
        boolean canRemoveBot = !spectator && snap.botCount() > 0;
        LobbyGameShowcasePanel.LobbyReadiness readiness = LobbyGameShowcasePanel.evaluateReadiness(
                selected,
                snap.seats().size(),
                2,
                false,
                true,
                spectator,
                context.bettingSnapshot(),
                context.teamSnapshot());
        lobbyShowcase.render(graphics, font, context.geometry(),
                displayIdx,
                buildLobbySettings(snap, displayIdx, spectator),
                buildLobbySeats(snap),
                snap.seats().size(),
                canRemoveBot,
                canAddBot,
                readiness,
                spectator,
                mouseX, mouseY,
                gameInfoModal.isOpen());
    }

    private List<LobbyGameShowcasePanel.SettingDisplayItem> buildLobbySettings(PokerClientSnapshot snap,
                                                                               int catalogIndex,
                                                                               boolean spectator) {
        CardGameDescriptor game = GameCatalogRegistry.getByIndex(catalogIndex);
        if (game == null) return List.of();
        boolean isPoker = Objects.equals(game.id(), PokerGameModule.GAME_ID);
        boolean canEdit = !spectator && isPoker;
        List<LobbyGameShowcasePanel.SettingDisplayItem> list = new ArrayList<>();
        for (CardGameDescriptor.GameSettingEntry entry : game.settings()) {
            if (!isPoker) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
                continue;
            }
            switch (entry.id()) {
                case "mode" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "mode", Component.translatable(snap.gameMode().translationKey()), canEdit));
                case "stack" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "stack", Component.translatable(snap.startingStack().translationKey()), canEdit));
                case "blinds" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "blinds", Component.translatable(snap.blindLevel().translationKey()), canEdit));
                case "helper" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "helper",
                        Component.translatable(snap.helperMode().translationKey()),
                        canEdit));
                default -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
            }
        }
        return list;
    }

    private List<LobbyGameShowcasePanel.SeatDisplayEntry> buildLobbySeats(PokerClientSnapshot snap) {
        LobbyGameShowcasePanel.SeatDisplayEntry[] slots = new LobbyGameShowcasePanel.SeatDisplayEntry[6];
        for (int i = 0; i < 6; i++) {
            slots[i] = new LobbyGameShowcasePanel.SeatDisplayEntry(i + 1, null, "", false, false);
        }
        for (PokerClientSnapshot.SeatView s : snap.seats()) {
            int idx = s.chairSlotIndex();
            if (idx >= 0 && idx < 6 && slots[idx].uuid() == null) {
                slots[idx] = new LobbyGameShowcasePanel.SeatDisplayEntry(
                        idx + 1, s.uuid(), s.name(), s.bot(),
                        Objects.equals(s.uuid(), snap.viewerUuid()));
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
                    case "mode" -> context.sendAction(PokerAction.cycleGameMode());
                    case "stack" -> context.sendAction(PokerAction.cycleStartingStack());
                    case "blinds" -> context.sendAction(PokerAction.cycleBlindLevel());
                    case "helper" -> context.sendAction(PokerAction.toggleHandHelper());
                    default -> {
                    }
                }
            }

            @Override
            public void onRemoveBot() {
                if (spectator || latestSnapshot == null) return;
                context.sendAction(PokerAction.setBotCount(Math.max(0, latestSnapshot.botCount() - 1)));
            }

            @Override
            public void onAddBot() {
                if (spectator || latestSnapshot == null) return;
                context.sendAction(PokerAction.setBotCount(Math.min(5, latestSnapshot.botCount() + 1)));
            }

            @Override
            public void onStartGame() {
                if (spectator) return;
                context.sendAction(PokerAction.startGame());
            }
        };
    }

    private Component buildStatusComponent(PokerClientSnapshot snap) {
        if (snap.statusKey().isEmpty()) {
            return Component.empty();
        }
        if (!snap.statusArg2().isEmpty()) {
            return Component.translatable(snap.statusKey(),
                    BotNameLocalizer.localize(snap.statusArg1()),
                    BotNameLocalizer.localize(snap.statusArg2()));
        }
        if (!snap.statusArg1().isEmpty()) {
            return Component.translatable(snap.statusKey(), BotNameLocalizer.localize(snap.statusArg1()));
        }
        return Component.translatable(snap.statusKey());
    }

    private static String formatRankDetail(PokerClientSnapshot snap) {
        PokerHandRank rank = snap.viewerHandRank();
        if (rank == null || rank == PokerHandRank.ROYAL_FLUSH || snap.viewerPrimaryRankValue() < 2) {
            return "";
        }
        String r1 = rankLabel(snap.viewerPrimaryRankValue());
        if (rank == PokerHandRank.TWO_PAIR || rank == PokerHandRank.FULL_HOUSE) {
            String r2 = rankLabel(snap.viewerSecondaryRankValue());
            return r2.isEmpty() ? r1 : (r1 + " & " + r2);
        }
        return r1;
    }

    private static String rankLabel(int value) {
        if (value < 2 || value > 14) return "";
        Rank r = Rank.fromOrdinal(value - 2);
        return Component.translatable("gui.overdeck.rank." + r.getTextureKey()).getString();
    }
}
