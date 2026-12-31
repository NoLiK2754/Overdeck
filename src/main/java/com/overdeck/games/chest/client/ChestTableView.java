package com.overdeck.games.chest.client;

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
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.games.chest.ChestGameModule;
import com.overdeck.games.chest.engine.ChestAction;
import com.overdeck.games.chest.engine.ChestClientSnapshot;
import com.overdeck.games.chest.engine.ChestDeckSize;
import com.overdeck.games.chest.engine.ChestEvent;
import com.overdeck.games.chest.engine.ChestMode;
import com.overdeck.games.chest.engine.ChestPhase;
import com.overdeck.games.chest.engine.ChestQueryState;
import com.overdeck.games.chest.engine.ChestQuestionRecord;
import com.overdeck.games.chest.engine.ChestTurnOutcome;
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
 * Edge-only 2D HUD, lobby showcase, public interrogation dialogue banner, and interactive
 * query controller (target / count / suits) for Sunduchok (Chest) hosted inside {@code TableScreen}.
 */
public final class ChestTableView implements TableGameView<ChestClientSnapshot> {
    private static final Suit[] SUIT_ORDER = {Suit.SPADES, Suit.HEARTS, Suit.DIAMONDS, Suit.CLUBS};

    private record ChipRect(int x, int y, int w, int h, int payload, boolean enabled) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record PanelRect(int x, int y, int w, int h) {
        static final PanelRect EMPTY = new PanelRect(0, 0, 0, 0);

        boolean isEmpty() {
            return w <= 0 || h <= 0;
        }

        int bottom() {
            return y + h;
        }

        boolean contains(double mx, double my) {
            return !isEmpty() && mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private Context context;
    private final LobbyGameShowcasePanel lobbyShowcase = new LobbyGameShowcasePanel();
    private final GameInfoModal gameInfoModal = new GameInfoModal();

    private TableButton nextRoundButton;
    private TableButton newGameButton;
    private TableButton returnLobbyButton;
    private TableButton voteReplaceBotButton;
    private TableButton abortPausedButton;

    private boolean chromeModalOpen = false;
    private int spectatorPreviewCatalogIndex = -1;
    private int pendingSuitMask = 0;
    @Nullable
    private ChestPhase lastObservedPhase = null;
    @Nullable
    private ChestClientSnapshot latestSnapshot;

    private final List<ChipRect> targetChips = new ArrayList<>(5);
    private final List<ChipRect> countChips = new ArrayList<>(3);
    private final List<ChipRect> suitChips = new ArrayList<>(4);
    @Nullable
    private ChipRect confirmSuitsRect = null;
    private PanelRect interrogationPanelRect = PanelRect.EMPTY;
    private PanelRect historyPanelRect = PanelRect.EMPTY;

    private boolean isEffectiveSpectator(@Nullable ChestClientSnapshot snap) {
        if (snap == null || snap.spectator()) return true;
        Minecraft mc = Minecraft.getInstance();
        return !TableBlockEntity.isClientValidSeatedPlayer(mc.level, context.tablePos(), mc.player);
    }

    private boolean isLocalActiveTurn(@Nullable ChestClientSnapshot snap) {
        return snap != null && !isEffectiveSpectator(snap)
                && snap.phase().isInteractiveTurn()
                && Objects.equals(snap.viewerUuid(), snap.activePlayerUuid());
    }

    @Override
    public void init(Context context, Font font) {
        this.context = context;
        TableGeometry geo = context.geometry();
        ChestTable3DInteraction.setActiveTable(context.tablePos());

        int finY = geo.bottomMusicY - 30;
        this.nextRoundButton = new TableButton(geo.centerX - 140, finY, 108, 19,
                Component.translatable("gui.overdeck.qos.button.next_round"),
                b -> context.sendAction(ChestAction.simple(ChestAction.ActionType.NEXT_ROUND)),
                TableButton.Style.EMERALD);
        context.addBaseWidget(this.nextRoundButton);

        this.newGameButton = new TableButton(geo.centerX - 28, finY, 82, 19,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> context.sendAction(ChestAction.simple(ChestAction.ActionType.NEW_GAME)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.newGameButton);

        this.returnLobbyButton = new TableButton(geo.centerX + 58, finY, 82, 19,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> context.sendAction(ChestAction.simple(ChestAction.ActionType.RETURN_TO_LOBBY)),
                TableButton.Style.WOOD_GOLD);
        context.addBaseWidget(this.returnLobbyButton);

        this.voteReplaceBotButton = new TableButton(geo.centerX - 122, geo.centerY + 18, 120, 20,
                Component.translatable("gui.overdeck.button.continue_with_bot"),
                b -> context.sendAction(ChestAction.simple(ChestAction.ActionType.VOTE_REPLACE_BOT)),
                TableButton.Style.EMERALD);
        context.addOverlayWidget(this.voteReplaceBotButton);

        this.abortPausedButton = new TableButton(geo.centerX + 4, geo.centerY + 18, 118, 20,
                Component.translatable("gui.overdeck.button.abort_match"),
                b -> context.sendAction(ChestAction.simple(ChestAction.ActionType.ABORT_PAUSED)),
                TableButton.Style.CRIMSON);
        context.addOverlayWidget(this.abortPausedButton);
    }

    @Override
    public void onClosed() {
        ChestTable3DInteraction.clearViewState();
    }

    @Override
    public void onSnapshotUpdated(@Nullable ChestClientSnapshot snapshot) {
        this.latestSnapshot = snapshot;
        ChestTable3DInteraction.setLatestSnapshot(snapshot);
        ChestPhase newPhase = snapshot != null ? snapshot.phase() : null;
        if (newPhase != lastObservedPhase) {
            pendingSuitMask = 0;
            // Convenience: if GUESS_SUITS has exact forced suits (remaining missing == guessedCount), preselect them
            if (newPhase == ChestPhase.GUESS_SUITS && isLocalActiveTurn(snapshot) && snapshot != null) {
                int missingMask = (~snapshot.viewerOwnedSuitMaskForAskedRank()) & 0xF;
                if (Integer.bitCount(missingMask) == snapshot.query().guessedCount()) {
                    pendingSuitMask = missingMask;
                }
            }
            lastObservedPhase = newPhase;
        }
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        if (!(event instanceof ChestEvent ce)) {
            return;
        }
        var sm = Minecraft.getInstance().getSoundManager();
        switch (ce.type()) {
            case RANK_CONFIRMED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.24F, 0.72F));
            case COUNT_CONFIRMED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.38F, 0.78F));
            case CARDS_TRANSFERRED -> {
                sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SWEEP.get(), 1.12F, 0.80F));
                Rank r = (ce.valueA() >= 0 && ce.valueA() < Rank.values().length) ? Rank.fromOrdinal(ce.valueA()) : null;
                ChestTable3DInteraction.spawnTransferFlights(ce.secondaryUuid(), ce.actorUuid(), r, ce.valueB());
            }
            case DECK_DRAWN -> {
                boolean lucky = ce.valueB() == 1;
                sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_DRAW.get(), lucky ? 1.32F : 1.0F, 0.76F));
                ChestTable3DInteraction.spawnDeckDrawFlight(ce.actorUuid());
            }
            case QUERY_MISSED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.72F, 0.65F));
            case CHEST_COLLECTED -> {
                sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.36F, 0.90F));
                ChestTable3DInteraction.spawnChestCollectFlight(ce.actorUuid(), ce.valueB());
            }
            case ROUND_ENDED -> sm.play(SimpleSoundInstance.forUI(ModSounds.CARD_PLAY.get(), 1.18F, 0.90F));
        }
    }

    @Override
    public void updateButtonStates(@Nullable ChestClientSnapshot snap, boolean chromeModalOpen) {
        this.chromeModalOpen = chromeModalOpen;
        if (nextRoundButton == null) return;
        if (snap == null || chromeModalOpen) {
            setAllVisible(false);
            return;
        }
        this.latestSnapshot = snap;
        boolean spectator = isEffectiveSpectator(snap);
        if (snap.phase() != ChestPhase.LOBBY || !spectator) {
            spectatorPreviewCatalogIndex = -1;
        }

        boolean fin = snap.phase() == ChestPhase.ROUND_END;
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

        boolean paused = snap.phase() == ChestPhase.PAUSED;
        voteReplaceBotButton.visible = paused && !spectator;
        voteReplaceBotButton.active = paused && !spectator;
        abortPausedButton.visible = paused && !spectator;
        abortPausedButton.active = paused && !spectator;
    }

    private void setAllVisible(boolean v) {
        nextRoundButton.visible = v;
        newGameButton.visible = v;
        returnLobbyButton.visible = v;
        voteReplaceBotButton.visible = v;
        abortPausedButton.visible = v;
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable ChestClientSnapshot snap,
                       float partialTick, int mouseX, int mouseY) {
        boolean overPrev2DPanel = interrogationPanelRect.contains(mouseX, mouseY)
                || historyPanelRect.contains(mouseX, mouseY);
        targetChips.clear();
        countChips.clear();
        suitChips.clear();
        confirmSuitsRect = null;
        interrogationPanelRect = PanelRect.EMPTY;
        historyPanelRect = PanelRect.EMPTY;
        ChestTable3DInteraction.setHovered2DTargetSeatIndex(-1);

        if (snap == null) return;
        this.latestSnapshot = snap;

        boolean block3D = chromeModalOpen
                || overPrev2DPanel
                || snap.phase() == ChestPhase.LOBBY
                || snap.phase() == ChestPhase.PAUSED
                || snap.phase() == ChestPhase.ROUND_END;
        ChestTable3DInteraction.setLatestSnapshot(snap);
        ChestTable3DInteraction.updateHover(mouseX, mouseY, block3D);

        TableGeometry geo = context.geometry();
        if (!context.isFocusMode()) {
            renderTopStatusBar(graphics, font, geo, snap);
        }

        if (snap.phase() == ChestPhase.LOBBY) {
            if (!chromeModalOpen) {
                renderLobbyShowcase(graphics, font, snap, mouseX, mouseY);
            }
            return;
        }
        if (gameInfoModal.isOpen()) {
            gameInfoModal.close();
        }

        if (snap.phase().isActivePlay() && !chromeModalOpen) {
            if (!context.isFocusMode() && snap.query() != null && snap.query().hasQuery()) {
                renderPublicFeedBanner(graphics, font, geo, snap);
            }
            if (isLocalActiveTurn(snap) && !ChestTable3DInteraction.isSortModeActive()) {
                renderInterrogationPanel(graphics, font, geo, snap, mouseX, mouseY);
            }
            if (!context.isFocusMode()) {
                renderQuestionHistoryPanel(graphics, font, geo, snap);
            }
            // Guarantee zero 3D raycast bleed-through whenever the cursor sits over a 2D panel
            if (interrogationPanelRect.contains(mouseX, mouseY) || historyPanelRect.contains(mouseX, mouseY)) {
                ChestTable3DInteraction.clearHover();
            }
        } else if (snap.phase() == ChestPhase.ROUND_END) {
            drawRoundEndPanel(graphics, font, geo, snap);
        }
    }

    private void renderTopStatusBar(GuiGraphics graphics, Font font, TableGeometry geo, ChestClientSnapshot snap) {
        Component statusComp = buildStatusComponent(snap);
        if (snap.phase().isActivePlay()) {
            int collected = 0;
            for (ChestClientSnapshot.PlayerView pv : snap.players()) {
                collected += pv.chestCount();
            }
            Component counter = Component.translatable("gui.overdeck.chest.chests_counter",
                    collected, snap.totalChestsCount());
            statusComp = Component.empty().append(statusComp).append(Component.literal("  ·  ")).append(counter);
        }
        int barW = Math.min(geo.screenW - 24, Math.max(196, font.width(statusComp) + 28));
        int barX = geo.centerX - barW / 2;
        graphics.fill(barX, 8, barX + barW, 24, 0xCC0C2A19);
        graphics.renderOutline(barX, 8, barW, 16, 0xFFCFA24A);
        graphics.drawCenteredString(font, statusComp, geo.centerX, 12, 0xFFFFEBA0);
    }

    private void renderPublicFeedBanner(GuiGraphics graphics, Font font, TableGeometry geo, ChestClientSnapshot snap) {
        ChestQueryState q = snap.query();
        Component feedComp = buildFeedComponent(q);
        if (feedComp == null) return;

        int borderCol = switch (q.outcome()) {
            case HIT_TRANSFER -> 0xFF66E89A;
            case LUCKY_DRAW_BONUS -> 0xFFFFD866;
            case ASKED_HAS_RANK, COUNT_CONFIRMED -> 0xFF7CE8FF;
            case MISS_NO_RANK, MISS_WRONG_COUNT, MISS_WRONG_SUITS -> 0xFFE68A6E;
            default -> 0xFF8AA896;
        };
        int textCol = switch (q.outcome()) {
            case HIT_TRANSFER -> 0xFFC8FFDA;
            case LUCKY_DRAW_BONUS -> 0xFFFFF0A8;
            case ASKED_HAS_RANK, COUNT_CONFIRMED -> 0xFFC8F6FF;
            default -> 0xFFF0E6D8;
        };

        int w = Math.min(geo.screenW - 28, Math.max(210, font.width(feedComp) + 24));
        int x = geo.centerX - w / 2;
        int y = 27;
        graphics.fill(x, y, x + w, y + 15, 0xC4091E12);
        graphics.renderOutline(x, y, w, 15, borderCol);
        graphics.drawCenteredString(font, feedComp, geo.centerX, y + 4, textCol);
    }

    @Nullable
    private Component buildFeedComponent(ChestQueryState q) {
        if (q == null || !q.hasQuery()) return null;
        String rankLabel = rankDisplay(q.askedRank());
        String askerName = BotNameLocalizer.localize(q.askerUuid(), q.askerName());
        String targetName = BotNameLocalizer.localize(q.targetUuid(), q.targetName());
        Component base = switch (q.outcome()) {
            case ASKED_HAS_RANK -> Component.translatable("gui.overdeck.chest.feed.ask_yes",
                    askerName, targetName, rankLabel);
            case COUNT_CONFIRMED -> Component.translatable("gui.overdeck.chest.feed.count_yes",
                    askerName, targetName, rankLabel, q.guessedCount());
            case HIT_TRANSFER -> Component.translatable("gui.overdeck.chest.feed.hit",
                    askerName, rankLabel, q.transferredCount(), targetName);
            case MISS_NO_RANK -> Component.translatable("gui.overdeck.chest.feed.miss_rank",
                    askerName, targetName, rankLabel);
            case MISS_WRONG_COUNT -> Component.translatable("gui.overdeck.chest.feed.miss_count",
                    askerName, targetName, rankLabel, q.guessedCount());
            case MISS_WRONG_SUITS -> Component.translatable("gui.overdeck.chest.feed.miss_suits",
                    askerName, targetName, rankLabel, formatSuitMask(q.guessedSuitMask()));
            case LUCKY_DRAW_BONUS -> Component.translatable("gui.overdeck.chest.feed.lucky",
                    askerName, rankLabel);
            default -> null;
        };
        if (base == null) return null;
        String full = base.getString();
        if (q.chestCollected()) {
            full += "  " + Component.translatable("gui.overdeck.chest.feed.chest_formed").getString();
        }
        return CardRenderer.colorizeSuitSymbols(full);
    }

    private void renderInterrogationPanel(GuiGraphics graphics, Font font, TableGeometry geo,
                                          ChestClientSnapshot snap, int mouseX, int mouseY) {
        int panelY = (!context.isFocusMode() && snap.query() != null && snap.query().hasQuery()) ? 46 : 29;
        switch (snap.phase()) {
            case CHOOSE_QUERY -> renderChooseQueryPanel(graphics, font, geo, snap, panelY, mouseX, mouseY);
            case GUESS_COUNT -> renderGuessCountPanel(graphics, font, geo, snap, panelY, mouseX, mouseY);
            case GUESS_SUITS -> renderGuessSuitsPanel(graphics, font, geo, snap, panelY, mouseX, mouseY);
            default -> { }
        }
    }

    private void renderChooseQueryPanel(GuiGraphics graphics, Font font, TableGeometry geo,
                                        ChestClientSnapshot snap, int panelY, int mouseX, int mouseY) {
        Rank selectedRank = ChestTable3DInteraction.getSelectedRank();
        Component prompt = selectedRank == null
                ? Component.translatable("gui.overdeck.chest.prompt.pick_rank")
                : Component.translatable("gui.overdeck.chest.prompt.pick_target", rankDisplay(selectedRank));

        // Gather eligible opponents with cards
        List<Integer> opponentIndices = new ArrayList<>();
        for (int i = 0; i < snap.players().size(); i++) {
            ChestClientSnapshot.PlayerView pv = snap.players().get(i);
            if (!Objects.equals(pv.uuid(), snap.viewerUuid()) && pv.cardCount() > 0) {
                opponentIndices.add(i);
            }
        }
        if (opponentIndices.isEmpty()) return;

        int chipH = 18;
        int gap = 5;
        List<String> labels = new ArrayList<>(opponentIndices.size());
        List<Integer> widths = new ArrayList<>(opponentIndices.size());
        int rowW = 0;
        for (int idx : opponentIndices) {
            ChestClientSnapshot.PlayerView pv = snap.players().get(idx);
            String label = font.plainSubstrByWidth(BotNameLocalizer.localize(pv.uuid(), pv.name()), 74) + " (" + pv.cardCount() + ")";
            int w = Math.max(54, font.width(label) + 12);
            labels.add(label);
            widths.add(w);
            rowW += w;
        }
        rowW += gap * Math.max(0, opponentIndices.size() - 1);

        int pw = Math.min(geo.screenW - 20, Math.max(font.width(prompt) + 24, rowW + 20));
        int ph = 42;
        int px = geo.centerX - pw / 2;
        interrogationPanelRect = new PanelRect(px, panelY, pw, ph);
        graphics.fill(px, panelY, px + pw, panelY + ph, 0xD80B2617);
        graphics.renderOutline(px, panelY, pw, ph, selectedRank != null ? 0xFFF2D27A : 0xFF7FA88E);
        graphics.drawCenteredString(font, prompt, geo.centerX, panelY + 5,
                selectedRank != null ? 0xFFFFE599 : 0xFFDCEADF);

        boolean mouseInsidePanel = interrogationPanelRect.contains(mouseX, mouseY);
        int selectedTarget = ChestTable3DInteraction.getSelectedTargetSeatIndex();
        int hovered3DTarget = mouseInsidePanel ? -1 : ChestTable3DInteraction.getHoveredTargetSeatIndex();
        int cx = geo.centerX - rowW / 2;
        int cy = panelY + 19;
        for (int i = 0; i < opponentIndices.size(); i++) {
            int seatIdx = opponentIndices.get(i);
            int w = widths.get(i);
            ChipRect rect = new ChipRect(cx, cy, w, chipH, seatIdx, true);
            targetChips.add(rect);

            boolean chipHovered = rect.contains(mouseX, mouseY);
            if (chipHovered) {
                ChestTable3DInteraction.setHovered2DTargetSeatIndex(seatIdx);
            }
            boolean hovered = chipHovered || seatIdx == hovered3DTarget;
            boolean selected = seatIdx == selectedTarget;
            int bg = selected ? 0xFF285C3A : (hovered ? 0xFF1F4E32 : 0xFF133322);
            int border = selected ? 0xFFFFD866 : (hovered ? 0xFF8EF0AE : 0xFF5A8A6E);
            graphics.fill(cx, cy, cx + w, cy + chipH, bg);
            graphics.renderOutline(cx, cy, w, chipH, border);
            graphics.drawCenteredString(font, labels.get(i), cx + w / 2, cy + 5,
                    (hovered || selected) ? 0xFFFFF4C2 : 0xFFE2ECE4);
            cx += w + gap;
        }
    }

    private void renderGuessCountPanel(GuiGraphics graphics, Font font, TableGeometry geo,
                                       ChestClientSnapshot snap, int panelY, int mouseX, int mouseY) {
        ChestQueryState q = snap.query();
        int maxValid = Math.max(1, Math.min(3, snap.maxValidGuessCount()));
        Component prompt = Component.translatable("gui.overdeck.chest.prompt.guess_count",
                BotNameLocalizer.localize(q.targetUuid(), q.targetName()), rankDisplay(q.askedRank()));

        int btnW = 44;
        int btnH = 19;
        int gap = 8;
        int rowW = 3 * btnW + 2 * gap;
        int pw = Math.min(geo.screenW - 20, Math.max(font.width(prompt) + 28, rowW + 28));
        int ph = 44;
        int px = geo.centerX - pw / 2;
        interrogationPanelRect = new PanelRect(px, panelY, pw, ph);

        graphics.fill(px, panelY, px + pw, panelY + ph, 0xDF0B2617);
        graphics.renderOutline(px, panelY, pw, ph, 0xFF7CE8FF);
        graphics.drawCenteredString(font, prompt, geo.centerX, panelY + 5, 0xFFC8F6FF);

        int cx = geo.centerX - rowW / 2;
        int cy = panelY + 19;
        for (int n = 1; n <= 3; n++) {
            boolean enabled = n <= maxValid;
            ChipRect rect = new ChipRect(cx, cy, btnW, btnH, n, enabled);
            countChips.add(rect);

            boolean hovered = enabled && rect.contains(mouseX, mouseY);
            int bg = !enabled ? 0xAA16221B : (hovered ? 0xFF28603E : 0xFF173B27);
            int border = !enabled ? 0xFF3A4A40 : (hovered ? 0xFFFFD866 : 0xFF8CD9A8);
            int textCol = !enabled ? 0xFF66756C : (hovered ? 0xFFFFF4B8 : 0xFFEFF8F0);
            graphics.fill(cx, cy, cx + btnW, cy + btnH, bg);
            graphics.renderOutline(cx, cy, btnW, btnH, border);
            graphics.drawCenteredString(font, String.valueOf(n), cx + btnW / 2, cy + 5, textCol);
            cx += btnW + gap;
        }
    }

    private void renderGuessSuitsPanel(GuiGraphics graphics, Font font, TableGeometry geo,
                                       ChestClientSnapshot snap, int panelY, int mouseX, int mouseY) {
        ChestQueryState q = snap.query();
        int needed = Math.max(1, q.guessedCount());
        int picked = Integer.bitCount(pendingSuitMask);
        Component prompt = Component.translatable("gui.overdeck.chest.prompt.guess_suits", needed, picked, needed);

        int ownedMask = snap.viewerOwnedSuitMaskForAskedRank();
        int suitW = 36;
        int btnH = 20;
        int gap = 5;
        Component confirmLabel = Component.translatable("gui.overdeck.chest.button.confirm_suits");
        int confirmW = Math.max(76, font.width(confirmLabel) + 16);
        int rowW = 4 * suitW + 4 * gap + confirmW;

        int pw = Math.min(geo.screenW - 20, Math.max(font.width(prompt) + 28, rowW + 24));
        int ph = 46;
        int px = geo.centerX - pw / 2;
        interrogationPanelRect = new PanelRect(px, panelY, pw, ph);

        graphics.fill(px, panelY, px + pw, panelY + ph, 0xDF0B2617);
        graphics.renderOutline(px, panelY, pw, ph, 0xFFFFD866);
        graphics.drawCenteredString(font, prompt, geo.centerX, panelY + 5, 0xFFFFEBA0);

        int cx = geo.centerX - rowW / 2;
        int cy = panelY + 20;
        for (Suit suit : SUIT_ORDER) {
            int bit = 1 << suit.ordinal();
            boolean owned = (ownedMask & bit) != 0;
            boolean selected = !owned && (pendingSuitMask & bit) != 0;
            ChipRect rect = new ChipRect(cx, cy, suitW, btnH, bit, !owned);
            suitChips.add(rect);

            boolean hovered = !owned && rect.contains(mouseX, mouseY);
            int bg = owned ? 0x99161E19 : (selected ? 0xFF2B6842 : (hovered ? 0xFF1F4E32 : 0xFF133322));
            int border = owned ? 0xFF3A4840 : (selected ? 0xFFFFD866 : (hovered ? 0xFF8EF0AE : 0xFF5A8A6E));
            graphics.fill(cx, cy, cx + suitW, cy + btnH, bg);
            graphics.renderOutline(cx, cy, suitW, btnH, border);

            int suitRgb = CardRenderer.getActiveSuitTextColorRgb(suit);
            int symbolColor = owned ? 0xFF606E66 : (0xFF000000 | suitRgb);
            graphics.drawCenteredString(font, suit.getSymbol(), cx + suitW / 2, cy + 6, symbolColor);
            cx += suitW + gap;
        }

        boolean canConfirm = picked == needed;
        confirmSuitsRect = new ChipRect(cx, cy, confirmW, btnH, 0, canConfirm);
        boolean confirmHovered = canConfirm && confirmSuitsRect.contains(mouseX, mouseY);
        int cBg = !canConfirm ? 0xAA17241D : (confirmHovered ? 0xFF2E7D4A : 0xFF1F5D35);
        int cBorder = !canConfirm ? 0xFF3B4D42 : (confirmHovered ? 0xFFFFE588 : 0xFF7BE8A2);
        graphics.fill(cx, cy, cx + confirmW, cy + btnH, cBg);
        graphics.renderOutline(cx, cy, confirmW, btnH, cBorder);
        graphics.drawCenteredString(font, confirmLabel, cx + confirmW / 2, cy + 6,
                canConfirm ? 0xFFFFFFFF : 0xFF76857C);
    }

    private void renderQuestionHistoryPanel(GuiGraphics graphics, Font font, TableGeometry geo, ChestClientSnapshot snap) {
        if (snap.players().isEmpty()) return;

        int pw = geo.compactLayout ? 136 : 158;
        int px = 8;
        // Never collide with the top-center interrogation panel even on narrow/compact GUI scales
        int py = 30;
        if (!interrogationPanelRect.isEmpty() && (px + pw + 8) > interrogationPanelRect.x()) {
            py = interrogationPanelRect.bottom() + 6;
        }

        int maxBottom = Math.max(py + 40, geo.bottomMusicY - 30);
        int contentH = 16; // header
        for (ChestClientSnapshot.PlayerView pv : snap.players()) {
            int qLines = Math.min(2, pv.recentQuestions().size());
            contentH += 11 + (qLines * 10) + 3;
        }
        int ph = Math.min(contentH + 4, Math.max(36, maxBottom - py));
        if (ph < 32) return;

        historyPanelRect = new PanelRect(px, py, pw, ph);
        graphics.fill(px, py, px + pw, py + ph, 0xB8091E12);
        graphics.renderOutline(px, py, pw, ph, 0xAA8E7944);

        Component header = Component.translatable("gui.overdeck.chest.history.title");
        graphics.drawString(font, header, px + 6, py + 4, 0xFFE5CF8E, false);
        graphics.fill(px + 4, py + 14, px + pw - 4, py + 15, 0x55CFA24A);

        int y = py + 17;
        for (ChestClientSnapshot.PlayerView pv : snap.players()) {
            int neededH = 11 + Math.min(2, pv.recentQuestions().size()) * 10;
            if (y + 10 > py + ph - 2) {
                break;
            }
            boolean isViewer = Objects.equals(pv.uuid(), snap.viewerUuid());
            int nameCol = pv.activeTurn() ? 0xFFFFD866
                    : (pv.queryTarget() ? 0xFF7CE8FF : (isViewer ? 0xFF9AF0B4 : 0xFFE2EBE4));
            String meta = pv.cardCount() + " · " + pv.chestCount() + "★";
            int metaW = font.width(meta);
            int maxNameW = Math.max(32, pw - 14 - metaW);
            String trimmedName = font.plainSubstrByWidth(BotNameLocalizer.localize(pv.uuid(), pv.name()), maxNameW);
            graphics.drawString(font, trimmedName, px + 6, y, nameCol, false);
            graphics.drawString(font, meta, px + pw - 6 - metaW, y, 0xFFB8C9B8, false);
            y += 10;

            List<ChestQuestionRecord> history = pv.recentQuestions();
            for (int i = 0; i < Math.min(2, history.size()); i++) {
                if (y + 9 > py + ph - 2) {
                    break;
                }
                ChestQuestionRecord qr = history.get(i);
                Component line = formatHistoryLine(font, qr, pw - 14);
                int lineCol = switch (qr.outcome()) {
                    case HIT_TRANSFER -> 0xFFA8F5C2;
                    case LUCKY_DRAW_BONUS -> 0xFFFFE58A;
                    default -> 0xFFC5CFC8;
                };
                graphics.drawString(font, line, px + 8, y, lineCol, false);
                y += 10;
            }
            y += 3;
        }
    }

    private Component formatHistoryLine(Font font, ChestQuestionRecord qr, int maxWidth) {
        String target = font.plainSubstrByWidth(BotNameLocalizer.localize(qr.targetName()), Math.max(28, maxWidth / 2));
        String rank = rankDisplay(qr.askedRank());
        StringBuilder sb = new StringBuilder();
        sb.append("→ ").append(target).append(": ").append(rank);
        if (qr.guessedCount() > 0) {
            sb.append(" ×").append(qr.guessedCount());
        }
        if (qr.guessedSuitMask() > 0) {
            sb.append(' ').append(formatSuitMask(qr.guessedSuitMask()));
        }
        String suffix = switch (qr.outcome()) {
            case HIT_TRANSFER -> " ✓";
            case LUCKY_DRAW_BONUS -> " ★";
            default -> " ✕";
        };
        sb.append(suffix);
        return CardRenderer.colorizeSuitSymbols(font.plainSubstrByWidth(sb.toString(), maxWidth));
    }

    private Component buildStatusComponent(ChestClientSnapshot snap) {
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

    private void drawRoundEndPanel(GuiGraphics graphics, Font font, TableGeometry geo, ChestClientSnapshot snap) {
        List<ChestClientSnapshot.PlayerView> ranked = new ArrayList<>(snap.players());
        ranked.sort(Comparator.comparingInt(ChestClientSnapshot.PlayerView::chestCount).reversed());

        int rows = Math.min(6, ranked.size());
        int pw = 282;
        int ph = 48 + rows * 13;
        int px = geo.centerX - pw / 2;
        int py = geo.bottomMusicY - ph - 36;
        graphics.fill(px, py, px + pw, py + ph, 0xDD0C2A19);
        graphics.renderOutline(px, py, pw, ph, 0xFFF2D27A);

        List<String> winnerNames = new ArrayList<>();
        for (ChestClientSnapshot.PlayerView p : ranked) {
            if (snap.winnerUuids().contains(p.uuid())) {
                winnerNames.add(BotNameLocalizer.localize(p.uuid(), p.name()));
            }
        }
        Component header = winnerNames.size() > 1
                ? Component.translatable("gui.overdeck.chest.round_end.tie", String.join(", ", winnerNames))
                : Component.translatable("gui.overdeck.chest.round_end.winner",
                winnerNames.isEmpty() ? "" : winnerNames.get(0));
        graphics.drawCenteredString(font, header, geo.centerX, py + 8, 0xFFFFE599);

        int y = py + 24;
        for (int i = 0; i < rows; i++) {
            ChestClientSnapshot.PlayerView p = ranked.get(i);
            boolean isWinner = snap.winnerUuids().contains(p.uuid());
            Component rowText = Component.translatable("gui.overdeck.chest.round_end.row",
                    i + 1, BotNameLocalizer.localize(p.uuid(), p.name()), p.chestCount());
            String line = font.plainSubstrByWidth(
                    rowText.getString() + "  [" + p.wins() + "W · " + p.totalChests() + "★]", pw - 20);
            graphics.drawCenteredString(font, Component.literal(line), geo.centerX, y,
                    isWinner ? 0xFF7BFF9E : 0xFFE6EAD8);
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
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable ChestClientSnapshot snap,
                                  int mouseX, int mouseY, float partialTick) {
        if (gameInfoModal.isOpen()) {
            gameInfoModal.render(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (snap != null && snap.phase() == ChestPhase.PAUSED) {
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
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable ChestClientSnapshot snap,
                               int mouseX, int mouseY) {
        if (gameInfoModal.isOpen() || chromeModalOpen || snap == null) return;
        if (snap.phase() == ChestPhase.LOBBY) {
            lobbyShowcase.renderTooltips(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (!snap.phase().isActivePlay()) return;

        // Disabled owned-suit tooltip in GUESS_SUITS
        if (snap.phase() == ChestPhase.GUESS_SUITS) {
            for (ChipRect rect : suitChips) {
                if (!rect.enabled() && rect.contains(mouseX, mouseY)) {
                    graphics.renderTooltip(font, Component.translatable("gui.overdeck.chest.suit_owned"), mouseX, mouseY);
                    return;
                }
            }
        }

        // Never show 3D hover tooltips through 2D HUD panels
        if (interrogationPanelRect.contains(mouseX, mouseY) || historyPanelRect.contains(mouseX, mouseY)) {
            return;
        }

        if (ChestTable3DInteraction.isHoveredSortButton3D()) {
            List<Component> lines = List.of(
                    Component.translatable("gui.overdeck.tooltip.sort_3d_lmb",
                            ModKeyMappings.getManualSortHandDisplayName(),
                            Component.translatable(ChestTable3DInteraction.isSortModeActive()
                                    ? "gui.overdeck.toggle.on" : "gui.overdeck.toggle.off")),
                    Component.translatable("gui.overdeck.tooltip.sort_3d_auto", ModKeyMappings.getSortHandDisplayName())
            );
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }

        if (ChestTable3DInteraction.isHoveredDrawPile()) {
            graphics.renderTooltip(font,
                    Component.translatable("gui.overdeck.deck_count", snap.drawPileCount()),
                    mouseX, mouseY);
            return;
        }

        int hoveredTargetIdx = ChestTable3DInteraction.getHoveredTargetSeatIndex();
        if (hoveredTargetIdx >= 0 && hoveredTargetIdx < snap.players().size()) {
            ChestClientSnapshot.PlayerView pv = snap.players().get(hoveredTargetIdx);
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(BotNameLocalizer.localize(pv.uuid(), pv.name())));
            lines.add(Component.translatable("gui.overdeck.cards_count", pv.cardCount()));
            lines.add(Component.translatable("gui.overdeck.chest.chests_short", pv.chestCount()));
            if (!pv.recentQuestions().isEmpty()) {
                lines.add(Component.translatable("gui.overdeck.chest.history.tooltip_header"));
                for (ChestQuestionRecord qr : pv.recentQuestions()) {
                    lines.add(formatHistoryLine(font, qr, 170));
                }
            }
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    @Override
    public void onMenuReturnToLobby() {
        context.sendAction(ChestAction.simple(ChestAction.ActionType.RETURN_TO_LOBBY));
    }

    @Override
    public void onMenuNewGame() {
        context.sendAction(ChestAction.simple(ChestAction.ActionType.NEW_GAME));
    }

    @Override
    public boolean mouseClickedModal(@Nullable ChestClientSnapshot snap, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseClicked(context.geometry(), mouseX, mouseY, button);
        }
        if (snap != null && snap.phase() == ChestPhase.PAUSED) {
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
    public boolean mouseClicked(@Nullable ChestClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (snap != null && snap.phase() == ChestPhase.LOBBY && !chromeModalOpen) {
            boolean spectator = isEffectiveSpectator(snap);
            int displayIdx = (spectator && spectatorPreviewCatalogIndex >= 0) ? spectatorPreviewCatalogIndex : snap.selectedCatalogIndex();
            LobbyGameShowcasePanel.Callbacks cbs = lobbyCallbacks(spectator);
            List<LobbyGameShowcasePanel.SettingDisplayItem> settings = buildLobbySettings(snap, displayIdx, spectator);
            if (lobbyShowcase.handleSettingsClick(context.geometry(), mouseX, mouseY, settings, cbs)) {
                return true;
            }
            return lobbyShowcase.mouseClicked(context.geometry(), mouseX, mouseY, button, cbs);
        }
        if (button != 0 || snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay()) {
            return false;
        }

        // 1. Handle 2D interrogation panel clicks first (so they take priority over 3D raycast behind them)
        if (isLocalActiveTurn(snap) && !ChestTable3DInteraction.isSortModeActive()) {
            if (snap.phase() == ChestPhase.CHOOSE_QUERY) {
                for (ChipRect rect : targetChips) {
                    if (rect.enabled() && rect.contains(mouseX, mouseY)) {
                        handleTargetSelected(snap, rect.payload());
                        return true;
                    }
                }
            } else if (snap.phase() == ChestPhase.GUESS_COUNT) {
                for (ChipRect rect : countChips) {
                    if (rect.enabled() && rect.contains(mouseX, mouseY)) {
                        context.sendAction(ChestAction.guessCount(rect.payload()));
                        return true;
                    }
                }
            } else if (snap.phase() == ChestPhase.GUESS_SUITS) {
                for (ChipRect rect : suitChips) {
                    if (rect.enabled() && rect.contains(mouseX, mouseY)) {
                        toggleSuitBit(rect.payload(), snap.query().guessedCount());
                        return true;
                    }
                }
                if (confirmSuitsRect != null && confirmSuitsRect.enabled() && confirmSuitsRect.contains(mouseX, mouseY)) {
                    context.sendAction(ChestAction.guessSuits(pendingSuitMask));
                    pendingSuitMask = 0;
                    return true;
                }
            }
        }

        // Swallow clicks anywhere inside 2D HUD panels so they never click through to 3D seats/cards behind them
        if (interrogationPanelRect.contains(mouseX, mouseY) || historyPanelRect.contains(mouseX, mouseY)) {
            return true;
        }

        // 2. 3D interaction (sort button, hand drag, rank selection, opponent seat picking)
        ChestTable3DInteraction.setLatestSnapshot(snap);
        ChestTable3DInteraction.updateHover(mouseX, mouseY, false);

        if (ChestTable3DInteraction.isHoveredSortButton3D()) {
            toggleHandSortMode(snap);
            return true;
        }
        if (ChestTable3DInteraction.isSortModeActive()) {
            int cardId = ChestTable3DInteraction.getHoveredHandCardId();
            if (cardId >= 0 && ChestTable3DInteraction.beginHandDrag(cardId)) {
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.1F, 0.65F));
            }
            return true;
        }

        if (!isLocalActiveTurn(snap) || snap.phase() != ChestPhase.CHOOSE_QUERY) {
            return false;
        }

        int handCardId = ChestTable3DInteraction.getHoveredHandCardId();
        if (handCardId >= 0) {
            Rank clickedRank = Card.fromId(handCardId).rank();
            int preselectedTarget = ChestTable3DInteraction.getSelectedTargetSeatIndex();
            if (preselectedTarget >= 0) {
                // Target already chosen -> clicking a card immediately sends ASK_RANK!
                sendAskRank(preselectedTarget, clickedRank);
                return true;
            }
            Rank current = ChestTable3DInteraction.getSelectedRank();
            ChestTable3DInteraction.setSelectedRank(current == clickedRank ? null : clickedRank);
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.05F, 0.75F));
            return true;
        }

        int hovered3DTarget = ChestTable3DInteraction.getHoveredTargetSeatIndex();
        if (hovered3DTarget >= 0) {
            handleTargetSelected(snap, hovered3DTarget);
            return true;
        }

        return false;
    }

    private void handleTargetSelected(ChestClientSnapshot snap, int targetSeatIndex) {
        Rank selectedRank = ChestTable3DInteraction.getSelectedRank();
        if (selectedRank != null) {
            sendAskRank(targetSeatIndex, selectedRank);
        } else {
            int prev = ChestTable3DInteraction.getSelectedTargetSeatIndex();
            ChestTable3DInteraction.setSelectedTargetSeatIndex(prev == targetSeatIndex ? -1 : targetSeatIndex);
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.0F, 0.72F));
        }
    }

    private void sendAskRank(int targetSeatIndex, Rank rank) {
        context.sendAction(ChestAction.askRank(targetSeatIndex, rank));
        ChestTable3DInteraction.setSelectedRank(null);
        ChestTable3DInteraction.setSelectedTargetSeatIndex(-1);
    }

    private void toggleSuitBit(int bit, int maxSelect) {
        if ((pendingSuitMask & bit) != 0) {
            pendingSuitMask &= ~bit;
        } else if (maxSelect == 1) {
            pendingSuitMask = bit;
        } else if (Integer.bitCount(pendingSuitMask) < maxSelect) {
            pendingSuitMask |= bit;
        }
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.15F, 0.65F));
    }

    @Override
    public boolean mouseDragged(@Nullable ChestClientSnapshot snap, double mouseX, double mouseY, int button,
                                double dragX, double dragY) {
        if (button != 0 || snap == null || isEffectiveSpectator(snap) || !ChestTable3DInteraction.isDraggingHandCard()) {
            return false;
        }
        ChestTable3DInteraction.setLatestSnapshot(snap);
        ChestTable3DInteraction.updateHover(mouseX, mouseY, false);
        int hoveredCardId = ChestTable3DInteraction.getHoveredHandCardId();
        if (hoveredCardId >= 0 && ChestTable3DInteraction.dragHandOver(hoveredCardId)) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.25F, 0.45F));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@Nullable ChestClientSnapshot snap, double mouseX, double mouseY, int button) {
        if (button == 0 && ChestTable3DInteraction.isDraggingHandCard()) {
            ChestTable3DInteraction.endHandDrag();
            return true;
        }
        return false;
    }

    @Override
    public boolean toggleHandSortMode(@Nullable ChestClientSnapshot snap) {
        if (ChestTable3DInteraction.isSortModeActive()) {
            ChestTable3DInteraction.setSortModeActive(false);
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 0.95F, 0.7F));
            updateButtonStates(snap, chromeModalOpen);
            return true;
        }
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.viewerHand().size() <= 1) {
            return false;
        }
        boolean active = ChestTable3DInteraction.toggleSortMode();
        if (active) {
            ChestTable3DInteraction.setSelectedRank(null);
            ChestTable3DInteraction.setSelectedTargetSeatIndex(-1);
        }
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), active ? 1.25F : 0.95F, 0.7F));
        updateButtonStates(snap, chromeModalOpen);
        return true;
    }

    @Override
    public boolean autoSortHand(@Nullable ChestClientSnapshot snap) {
        if (snap == null || isEffectiveSpectator(snap) || !snap.phase().isActivePlay() || snap.viewerHand().size() <= 1) {
            return false;
        }
        ChestTable3DInteraction.autoSortHand(snap);
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.2F, 0.7F));
        return true;
    }

    @Override
    public boolean mouseScrolled(@Nullable ChestClientSnapshot snap, double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (gameInfoModal.isOpen()) {
            return gameInfoModal.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        if (snap != null && snap.phase() == ChestPhase.LOBBY) {
            return lobbyShowcase.mouseScrolled(context.geometry(), mouseX, mouseY, scrollY);
        }
        return false;
    }

    @Override
    public boolean keyPressed(@Nullable ChestClientSnapshot snap, int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && ChestTable3DInteraction.isSortModeActive()) {
            ChestTable3DInteraction.setSortModeActive(false);
            return true;
        }
        return gameInfoModal.keyPressed(keyCode);
    }

    // ---- Lobby Showcase ----

    private void renderLobbyShowcase(GuiGraphics graphics, Font font, ChestClientSnapshot snap, int mouseX, int mouseY) {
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

    private List<LobbyGameShowcasePanel.SettingDisplayItem> buildLobbySettings(ChestClientSnapshot snap,
                                                                               int catalogIndex,
                                                                               boolean spectator) {
        CardGameDescriptor game = GameCatalogRegistry.getByIndex(catalogIndex);
        if (game == null) return List.of();
        boolean isChest = Objects.equals(game.id(), ChestGameModule.GAME_ID);
        boolean canEdit = !spectator && isChest;
        List<LobbyGameShowcasePanel.SettingDisplayItem> list = new ArrayList<>();
        for (CardGameDescriptor.GameSettingEntry entry : game.settings()) {
            if (!isChest) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
                continue;
            }
            switch (entry.id()) {
                case "deck" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "deck",
                        Component.translatable(snap.deckSize() == ChestDeckSize.DECK_52
                                ? "gui.overdeck.setting.deck_52"
                                : "gui.overdeck.setting.deck_36"),
                        canEdit));
                case "mode" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "mode",
                        Component.translatable(snap.mode() == ChestMode.SIMPLE
                                ? "gui.overdeck.setting.chest_mode_simple"
                                : "gui.overdeck.setting.chest_mode_classic"),
                        canEdit));
                case "lucky_draw" -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "lucky_draw",
                        Component.translatable(snap.luckyDrawEnabled()
                                ? "gui.overdeck.setting.chest_lucky_draw_on"
                                : "gui.overdeck.setting.chest_lucky_draw_off"),
                        canEdit));
                default -> list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        entry.id(), Component.translatable(entry.defaultLabelKey()), false));
            }
        }
        return list;
    }

    private List<LobbyGameShowcasePanel.SeatDisplayEntry> buildLobbySeats(ChestClientSnapshot snap) {
        LobbyGameShowcasePanel.SeatDisplayEntry[] slots = new LobbyGameShowcasePanel.SeatDisplayEntry[6];
        for (int i = 0; i < 6; i++) {
            slots[i] = new LobbyGameShowcasePanel.SeatDisplayEntry(i + 1, null, "", false, false);
        }
        for (ChestClientSnapshot.PlayerView p : snap.players()) {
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
                    case "deck" -> context.sendAction(ChestAction.simple(ChestAction.ActionType.CYCLE_DECK_SIZE));
                    case "mode" -> context.sendAction(ChestAction.simple(ChestAction.ActionType.TOGGLE_MODE));
                    case "lucky_draw" -> context.sendAction(ChestAction.simple(ChestAction.ActionType.TOGGLE_LUCKY_DRAW));
                    default -> { }
                }
            }

            @Override
            public void onRemoveBot() {
                if (spectator) return;
                context.sendAction(ChestAction.simple(ChestAction.ActionType.REMOVE_BOT));
            }

            @Override
            public void onAddBot() {
                if (spectator) return;
                context.sendAction(ChestAction.simple(ChestAction.ActionType.ADD_BOT));
            }

            @Override
            public void onStartGame() {
                if (spectator) return;
                context.sendAction(ChestAction.simple(ChestAction.ActionType.START_GAME));
            }
        };
    }

    private static String rankDisplay(@Nullable Rank rank) {
        if (rank == null) return "";
        return Component.translatable("gui.overdeck.rank." + rank.getTextureKey()).getString();
    }

    private static String formatSuitMask(int suitMask) {
        StringBuilder sb = new StringBuilder();
        for (Suit s : SUIT_ORDER) {
            if ((suitMask & (1 << s.ordinal())) != 0) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(s.getSymbol());
            }
        }
        return sb.toString();
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Map.of();
    }
}
