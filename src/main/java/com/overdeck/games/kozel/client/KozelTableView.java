package com.overdeck.games.kozel.client;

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
import com.overdeck.core.client.ui.TableCardPreviewOverlay;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.registry.ModSounds;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import com.overdeck.core.team.TeamColorPalette;
import com.overdeck.games.kozel.KozelGameModule;
import com.overdeck.games.kozel.engine.KozelAction;
import com.overdeck.games.kozel.engine.KozelClientSnapshot;
import com.overdeck.games.kozel.engine.KozelEvent;
import com.overdeck.games.kozel.engine.KozelPhase;
import com.overdeck.games.kozel.engine.KozelRules;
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
    private static final int HINT_X = 72;
    private static final int HINT_Y = 10;
    private static final int HINT_W = 20;
    private static final int HINT_H = 20;

    private Context context;
    private final LobbyGameShowcasePanel lobbyShowcase = new LobbyGameShowcasePanel();
    private final GameInfoModal gameInfoModal = new GameInfoModal();
    private final KozelNotepadModal notepadModal = new KozelNotepadModal();
    private final KozelLastTrickModal lastTrickModal = new KozelLastTrickModal();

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

    public static int teamBgColor(int colorIndex) {
        return TeamColorPalette.byIndex(colorIndex).accentArgb();
    }

    public static int teamTextColor(int colorIndex) {
        return TeamColorPalette.byIndex(colorIndex).textArgb();
    }

    public static String resolveTeamDisplayName(KozelClientSnapshot snap, int teamIdx) {
        String custom = teamIdx == 0 ? snap.team0Name() : snap.team1Name();
        if (custom != null && !custom.isBlank()) {
            return custom;
        }
        return Component.translatable(teamIdx == 0 ? "gui.overdeck.kozel.lobby.team1" : "gui.overdeck.kozel.lobby.team2").getString();
    }

    @Override
    public void onClosed() {
        notepadModal.close();
        lastTrickModal.close();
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
        boolean block3D = chromeModalOpen
                || snap.phase() == KozelPhase.LOBBY
                || snap.phase() == KozelPhase.PAUSED
                || snap.phase() == KozelPhase.MATCH_END
                || gameInfoModal.isOpen()
                || notepadModal.isOpen()
                || lastTrickModal.isOpen();
        KozelTable3DInteraction.setLatestSnapshot(snap);
        KozelTable3DInteraction.updateHover(mouseX, mouseY, block3D);

        if (snap.phase() == KozelPhase.LOBBY) {
            notepadModal.close();
            lastTrickModal.close();
            if (!chromeModalOpen) {
                renderLobbyShowcase(graphics, font, snap, mouseX, mouseY);
            }
            return;
        }

        if (context.isFocusMode()) {
            notepadModal.close();
            lastTrickModal.close();
        }
        if (!chromeModalOpen) {
            if (!context.isFocusMode()) {
                renderMatchHud(graphics, font, snap, mouseX, mouseY);
            }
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
        if (snap != null && !chromeModalOpen && snap.phase() != KozelPhase.LOBBY && lastTrickModal.isOpen()) {
            lastTrickModal.renderModal(graphics, font, context.geometry(), snap, mouseX, mouseY);
            return;
        }
        if (snap != null && !chromeModalOpen && snap.phase() == KozelPhase.PAUSED) {
            renderPausedOverlay(graphics, font, snap, mouseX, mouseY, partialTick);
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

        // Top-left interactive Score Notepad icon + Scoring Hint [?] + Last Trick button
        notepadModal.renderIconButton(graphics, font, snap, mouseX, mouseY);
        renderScoringHintBadge(graphics, font, mouseX, mouseY);
        lastTrickModal.renderButton(graphics, font, snap, mouseX, mouseY);

        // Compact Turn-Order Strip directly under status pill when cards are on the table
        if (!snap.currentTrick().isEmpty()) {
            renderTrickOrderStrip(graphics, font, snap, geo.centerX, stY + 21);
        }
    }

    private boolean isHoveringScoringHint(double mouseX, double mouseY) {
        return mouseX >= HINT_X && mouseX <= HINT_X + HINT_W
                && mouseY >= HINT_Y && mouseY <= HINT_Y + HINT_H;
    }

    private void renderScoringHintBadge(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        boolean hovered = !notepadModal.isOpen() && !lastTrickModal.isOpen() && isHoveringScoringHint(mouseX, mouseY);
        graphics.fill(HINT_X + 1, HINT_Y + 2, HINT_X + HINT_W + 1, HINT_Y + HINT_H + 2, 0x66000000);
        graphics.fillGradient(HINT_X, HINT_Y, HINT_X + HINT_W, HINT_Y + HINT_H,
                hovered ? 0xEE2B6140 : 0xDD153322,
                hovered ? 0xEE183F29 : 0xDD0B1E14);
        graphics.renderOutline(HINT_X, HINT_Y, HINT_W, HINT_H, hovered ? 0xFFF2D27A : 0xAA8C6D32);
        graphics.drawCenteredString(font, Component.literal("?"), HINT_X + HINT_W / 2, HINT_Y + 6,
                hovered ? 0xFFFFF2B8 : 0xFFE6DEC6);
    }

    private void renderTrickOrderStrip(GuiGraphics graphics, Font font, KozelClientSnapshot snap, int centerX, int y) {
        net.minecraft.network.chat.MutableComponent strip = Component.empty();
        List<KozelClientSnapshot.TrickCardView> trick = snap.currentTrick();
        for (int i = 0; i < trick.size(); i++) {
            KozelClientSnapshot.TrickCardView tc = trick.get(i);
            if (i > 0) {
                strip.append(Component.literal("  →  ").withStyle(s -> s.withColor(0x9A9280)));
            }
            String name = resolvePlayerShortName(snap, tc.playerUuid());
            int teamCol = resolvePlayerTeamTextColor(snap, tc.playerUuid()) & 0x00FFFFFF;
            Card c = tc.card();
            Component cardComp = Component.empty()
                    .append(Component.translatable("gui.overdeck.rank." + c.rank().getTextureKey()))
                    .append(c.suit().getSymbol())
                    .withStyle(CardRenderer.getActiveSuitTextStyle(c.suit()));
            int idxCol = (i == 0) ? 0xF2D27A : 0xCCCCCC;
            strip.append(Component.literal("#" + (i + 1) + " ").withStyle(s -> s.withColor(idxCol)));
            strip.append(Component.literal(name).withStyle(s -> s.withColor(teamCol)));
            strip.append(Component.literal(": ").withStyle(s -> s.withColor(0xCCCCCC)));
            strip.append(cardComp);
        }
        int w = font.width(strip) + 14;
        int x = centerX - w / 2;
        graphics.fill(x, y, x + w, y + 14, 0xAA13181E);
        graphics.renderOutline(x, y, w, 14, 0x775E5038);
        graphics.drawCenteredString(font, strip, centerX, y + 3, 0xFFEFE6D0);
    }

    private static String resolvePlayerShortName(KozelClientSnapshot snap, UUID uuid) {
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            if (pv.uuid().equals(uuid)) {
                return BotNameLocalizer.localize(pv.uuid(), pv.name());
            }
        }
        return "";
    }

    public static int resolvePlayerTeamTextColor(KozelClientSnapshot snap, @Nullable UUID uuid) {
        if (snap != null && uuid != null) {
            for (KozelClientSnapshot.PlayerView pv : snap.players()) {
                if (pv.uuid().equals(uuid)) {
                    int colorIdx = pv.teamIndex() == 0 ? snap.team0ColorIndex() : snap.team1ColorIndex();
                    return teamTextColor(colorIdx);
                }
            }
        }
        return 0xFFEFE6D0;
    }

    private static Component coloredStatusArg(KozelClientSnapshot snap, String statusKey, String rawArg) {
        String localized = BotNameLocalizer.localize(null, rawArg);
        if (localized.isEmpty() || snap == null) {
            return Component.literal(localized);
        }
        // If this status references a team number ("1" or "2"), substitute the custom team name & color
        if (("1".equals(rawArg) || "2".equals(rawArg))
                && statusKey != null
                && (statusKey.contains("match_ended") || statusKey.contains("round_won") || statusKey.contains("queen_captured"))) {
            int teamIdx = "1".equals(rawArg) ? 0 : 1;
            int col = teamTextColor(teamIdx == 0 ? snap.team0ColorIndex() : snap.team1ColorIndex()) & 0x00FFFFFF;
            return Component.literal(resolveTeamDisplayName(snap, teamIdx)).withStyle(s -> s.withColor(col));
        }
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            String pLoc = BotNameLocalizer.localize(pv.uuid(), pv.name());
            if (localized.equals(pLoc) || rawArg.equals(pv.name())) {
                int col = teamTextColor(pv.teamIndex() == 0 ? snap.team0ColorIndex() : snap.team1ColorIndex()) & 0x00FFFFFF;
                return Component.literal(localized).withStyle(s -> s.withColor(col));
            }
        }
        return Component.literal(localized);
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

        String t0Name = resolveTeamDisplayName(snap, 0);
        String t1Name = resolveTeamDisplayName(snap, 1);
        int t0Col = teamTextColor(snap.team0ColorIndex());
        int t1Col = teamTextColor(snap.team1ColorIndex());
        String winName = winTeam == 0 ? t0Name : t1Name;
        String loseName = loseTeam == 0 ? t0Name : t1Name;

        Component title = Component.translatable("gui.overdeck.kozel.match_end.winner_named", winName);
        Component kozelLine = Component.translatable("gui.overdeck.kozel.match_end.kozel_named", loseName, losePen, limit);
        graphics.drawCenteredString(font, title, geo.centerX, y + 12, winTeam == 0 ? t0Col : t1Col);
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
                Component.literal(t0Name + ": " + team0Names + " (" + snap.team0Penalty() + ")"),
                geo.centerX, y + 48, t0Col);
        graphics.drawCenteredString(font,
                Component.literal(t1Name + ": " + team1Names + " (" + snap.team1Penalty() + ")"),
                geo.centerX, y + 62, t1Col);
    }

    private void renderPausedOverlay(GuiGraphics graphics, Font font, KozelClientSnapshot snap,
                                     int mouseX, int mouseY, float partialTick) {
        TableGeometry geo = context.geometry();
        graphics.fill(0, 0, geo.screenW, geo.screenH, 0x66000000);
        int w = 276;
        int h = 96;
        int x = geo.centerX - w / 2;
        int y = geo.centerY - h / 2 - 4;
        graphics.fill(x, y, x + w, y + h, 0xF00C2216);
        graphics.renderOutline(x, y, w, h, TableGeometry.GOLD_TRIM);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.pause.title"),
                geo.centerX, y + 10, 0xFFFFE599);
        graphics.drawCenteredString(font,
                Component.translatable("gui.overdeck.status.paused_player_left",
                        BotNameLocalizer.localize(null, snap.pausedMissingNames())),
                geo.centerX, y + 25, 0xFFEFE6D0);
        Component votesLine = snap.pauseReplaceVotesRequired() <= 1
                ? Component.translatable("gui.overdeck.pause.continue_hint")
                : Component.translatable("gui.overdeck.pause.votes",
                        snap.pauseReplaceVoteCount(), snap.pauseReplaceVotesRequired());
        graphics.drawCenteredString(font, votesLine, geo.centerX, y + 39, 0xFF9EFFB8);
        graphics.flush();
        if (voteReplaceBotButton != null && voteReplaceBotButton.visible) {
            voteReplaceBotButton.render(graphics, mouseX, mouseY, partialTick);
        }
        if (abortPausedButton != null && abortPausedButton.visible) {
            abortPausedButton.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable KozelClientSnapshot snap,
                               int mouseX, int mouseY) {
        if (gameInfoModal.isOpen() || chromeModalOpen || snap == null) return;
        if (snap.phase() == KozelPhase.LOBBY) {
            lobbyShowcase.renderTooltips(graphics, font, context.geometry(), mouseX, mouseY);
            return;
        }
        if (notepadModal.isOpen() || lastTrickModal.isOpen()) {
            return;
        }
        if (!context.isFocusMode()) {
            if (notepadModal.isHoveringIcon(mouseX, mouseY)) {
                notepadModal.renderIconTooltip(graphics, font, snap, mouseX, mouseY);
                return;
            }
            if (isHoveringScoringHint(mouseX, mouseY)) {
                List<Component> hintLines = List.of(
                        Component.translatable("gui.overdeck.kozel.hint.header")
                                .withStyle(s -> s.withColor(0xF2D27A)),
                        Component.translatable("gui.overdeck.kozel.hint.cards")
                                .withStyle(s -> s.withColor(0xEFE6D0)),
                        Component.translatable("gui.overdeck.kozel.hint.trumps")
                                .withStyle(s -> s.withColor(0xA8E6B8)),
                        Component.translatable("gui.overdeck.kozel.hint.round_header")
                                .withStyle(s -> s.withColor(0xF2D27A)),
                        Component.translatable("gui.overdeck.kozel.hint.round_2")
                                .withStyle(s -> s.withColor(0xDCE6E0)),
                        Component.translatable("gui.overdeck.kozel.hint.round_4")
                                .withStyle(s -> s.withColor(0xDCE6E0)),
                        Component.translatable("gui.overdeck.kozel.hint.round_6")
                                .withStyle(s -> s.withColor(0xFF9E80)),
                        Component.translatable("gui.overdeck.kozel.hint.round_qclubs")
                                .withStyle(s -> s.withColor(0xFF8877)),
                        Component.translatable("gui.overdeck.kozel.hint.round_eggs")
                                .withStyle(s -> s.withColor(0xFFD866))
                );
                graphics.renderComponentTooltip(font, hintLines, mouseX, mouseY);
                return;
            }
            if (lastTrickModal.isHoveringButton(mouseX, mouseY)) {
                lastTrickModal.renderButtonTooltip(graphics, font, snap, mouseX, mouseY);
                return;
            }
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
            return;
        }
        if (snap.phase().isActivePlay() && !KozelTable3DInteraction.isSortModeActive()) {
            int hoveredCardId = KozelTable3DInteraction.getHoveredHandCardId();
            if (hoveredCardId >= 0 && hoveredCardId < Card.TOTAL_CARDS) {
                Card c = Card.fromId(hoveredCardId);
                graphics.renderTooltip(font, formatCardInfoLine(c), mouseX, mouseY);
                return;
            }
        }
        if (snap.phase().isInMatch() && snap.phase() != KozelPhase.PAUSED && snap.phase() != KozelPhase.MATCH_END) {
            int hoveredTrickIdx = KozelTable3DInteraction.getHoveredTrickIndex();
            List<KozelClientSnapshot.TrickCardView> trick = snap.currentTrick();
            if (hoveredTrickIdx >= 0 && hoveredTrickIdx < trick.size()) {
                KozelClientSnapshot.TrickCardView tc = trick.get(hoveredTrickIdx);
                boolean isWinnerCard = snap.phase() == KozelPhase.TRICK_PAUSE
                        && snap.trickWinnerUuid() != null
                        && Objects.equals(snap.trickWinnerUuid(), tc.playerUuid());
                boolean isLead = (hoveredTrickIdx == 0);
                Component orderComp = isWinnerCard
                        ? Component.translatable("gui.overdeck.kozel.trick_tag.winner", hoveredTrickIdx + 1)
                                .withStyle(s -> s.withColor(0xFFD866))
                        : (isLead
                                ? Component.translatable("gui.overdeck.kozel.trick_tag.lead")
                                        .withStyle(s -> s.withColor(0xF2D27A))
                                : Component.literal("#" + (hoveredTrickIdx + 1))
                                        .withStyle(s -> s.withColor(0xD6DCE2)));
                String ownerName = resolvePlayerShortName(snap, tc.playerUuid());
                int ownerTeam = resolvePlayerTeamIndex(snap, tc.seatIndex(), tc.playerUuid());
                int ownerCol = ownerTeam == 0 ? 0x77E6A0 : 0x88C8FF;
                Component header = Component.empty()
                        .append(orderComp)
                        .append(Component.literal(" · ").withStyle(s -> s.withColor(0x9A9280)))
                        .append(Component.literal(ownerName).withStyle(s -> s.withColor(ownerCol)));
                TableGeometry geo = context.geometry();
                TableCardPreviewOverlay.renderSingleCard(
                        graphics, font, tc.card(),
                        List.of(header),
                        List.of(formatCardInfoLine(tc.card())),
                        mouseX, mouseY, geo.screenW, geo.screenH);
                return;
            }
            int hoveredPileTeam = KozelTable3DInteraction.getHoveredTrickPileTeam();
            if (hoveredPileTeam == 0 || hoveredPileTeam == 1) {
                int tricks = hoveredPileTeam == 0 ? snap.team0RoundTricks() : snap.team1RoundTricks();
                int pts = hoveredPileTeam == 0 ? snap.team0RoundPoints() : snap.team1RoundPoints();
                boolean isMine = !snap.spectator() && snap.viewerTeamIndex() == hoveredPileTeam;
                int teamColor = teamTextColor(hoveredPileTeam == 0 ? snap.team0ColorIndex() : snap.team1ColorIndex()) & 0x00FFFFFF;
                String teamLabel = resolveTeamDisplayName(snap, hoveredPileTeam) + (isMine ? " ★" : "");
                StringBuilder members = new StringBuilder();
                for (KozelClientSnapshot.PlayerView pv : snap.players()) {
                    if (pv.teamIndex() == hoveredPileTeam) {
                        if (!members.isEmpty()) {
                            members.append(" & ");
                        }
                        members.append(BotNameLocalizer.localize(pv.uuid(), pv.name()));
                    }
                }
                List<Component> lines = new ArrayList<>(3);
                lines.add(Component.literal(teamLabel).withStyle(s -> s.withColor(teamColor)));
                lines.add(Component.translatable("gui.overdeck.kozel.pile.tricks", tricks, pts)
                        .withStyle(s -> s.withColor(0xFFE8A0)));
                if (!members.isEmpty()) {
                    lines.add(Component.literal(members.toString()).withStyle(s -> s.withColor(teamColor)));
                }
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            }
        }
    }

    private static Component formatCardInfoLine(Card c) {
        int pts = KozelRules.cardPoints(c);
        Component cardComp = Component.empty()
                .append(Component.translatable("gui.overdeck.rank." + c.rank().getTextureKey()))
                .append(c.suit().getSymbol())
                .withStyle(CardRenderer.getActiveSuitTextStyle(c.suit()));
        net.minecraft.network.chat.MutableComponent tip = Component.empty()
                .append(cardComp)
                .append(Component.literal(" — "))
                .append(Component.translatable("gui.overdeck.kozel.hint.card_pts", pts)
                        .withStyle(s -> s.withColor(pts > 0 ? 0xFFE8A0 : 0xB8C2CC)));
        if (KozelRules.trumpPower(c) == 12) {
            tip.append(Component.literal(" · "))
                    .append(Component.translatable("gui.overdeck.kozel.hint.top_trump")
                            .withStyle(s -> s.withColor(0xFFD866)));
        } else if (KozelRules.isTrump(c)) {
            tip.append(Component.literal(" · "))
                    .append(Component.translatable("gui.overdeck.kozel.hint.trump")
                            .withStyle(s -> s.withColor(0x77E6A0)));
        }
        return tip;
    }

    private static int resolvePlayerTeamIndex(KozelClientSnapshot snap, int seatIndex, UUID uuid) {
        if (seatIndex >= 0 && seatIndex < snap.players().size()) {
            return snap.players().get(seatIndex).teamIndex();
        }
        for (KozelClientSnapshot.PlayerView pv : snap.players()) {
            if (Objects.equals(pv.uuid(), uuid)) {
                return pv.teamIndex();
            }
        }
        return 0;
    }

    private Component formatStatus(KozelClientSnapshot snap) {
        String key = snap.statusKey();
        if (key == null || key.isEmpty()) {
            return Component.empty();
        }
        String raw1 = snap.statusArg1() != null ? snap.statusArg1() : "";
        String raw2 = snap.statusArg2() != null ? snap.statusArg2() : "";
        if (!raw2.isEmpty()) {
            return Component.translatable(key, coloredStatusArg(snap, key, raw1), coloredStatusArg(snap, key, raw2));
        }
        if (!raw1.isEmpty()) {
            return Component.translatable(key, coloredStatusArg(snap, key, raw1));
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
        if (snap != null && !chromeModalOpen && snap.phase() != KozelPhase.LOBBY && lastTrickModal.isOpen()) {
            return lastTrickModal.mouseClicked(context.geometry(), snap, mouseX, mouseY, button);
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
        if (button == 0 && snap != null && !chromeModalOpen && !context.isFocusMode() && snap.phase() != KozelPhase.LOBBY
                && notepadModal.mouseClicked(context.geometry(), mouseX, mouseY, button)) {
            lastTrickModal.close();
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.15F, 0.7F));
            return true;
        }
        if (button == 0 && snap != null && !chromeModalOpen && !context.isFocusMode() && snap.phase() != KozelPhase.LOBBY
                && lastTrickModal.mouseClicked(context.geometry(), snap, mouseX, mouseY, button)) {
            notepadModal.close();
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
        if (notepadModal.keyPressed(keyCode) || lastTrickModal.keyPressed(keyCode)) {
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
        LobbyGameShowcasePanel.LobbyReadiness readiness = LobbyGameShowcasePanel.evaluateReadiness(
                selected,
                snap.players().size(),
                4,
                true,
                true,
                spectator,
                context.bettingSnapshot(),
                context.teamSnapshot());
        lobbyShowcase.render(graphics, font, context.geometry(),
                displayIdx,
                buildLobbySettings(snap, displayIdx, spectator),
                buildLobbySeats(snap),
                snap.players().size(),
                false,
                false,
                readiness,
                spectator,
                mouseX, mouseY,
                gameInfoModal.isOpen());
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
            } else if ("teams".equals(entry.id())) {
                list.add(new LobbyGameShowcasePanel.SettingDisplayItem(
                        "teams", Component.translatable("gui.overdeck.setting.kozel_teams_swap", snap.teamPairing() + 1), canEdit));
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
                } else if ("teams".equals(settingId)) {
                    context.sendAction(KozelAction.simple(KozelAction.ActionType.CYCLE_TEAM_PAIRING));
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
