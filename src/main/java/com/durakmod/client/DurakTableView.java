package com.durakmod.client;

import com.durakmod.game.Card;
import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.EpoletRank;
import com.durakmod.game.GameMode;
import com.durakmod.game.GamePhase;
import com.durakmod.game.Rank;
import com.durakmod.network.DurakActionPayload;
import com.durakmod.registry.ModSounds;
import com.durakmod.util.FestiveSeason;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Immersive circular-table GUI renderer and interaction controller for the Durak card table.
 * Features:
 *  - True 1:1 circular wooden + emerald felt tabletop matching the 3x3 in-world round table
 *  - Circular seating around the table rim with clear attacker / defender / drawer indicators
 *  - Smooth card dealing, attack/defense/transfer flight, sweep (Bito/Take), and manual draw animations
 *  - Automatic New Year / winter holiday theme active Dec 20 – Jan 31 (snowflakes, twinkling garland, pine sprig)
 *  - Durak Online sticker/emote button, 4x4 picker popup, and smooth pop-in / float / fade-out animations
 *  - High-quality tabletop foley SFX (without altering background music)
 *  - Zero gameplay move hints / card legality highlights
 */
public final class DurakTableView {

    public interface ActionDispatcher {
        void onSimpleAction(DurakActionPayload.ActionType type);

        void onCardAction(DurakActionPayload.ActionType type, int cardId);

        void onDefendAction(int cardId, int slotIndex);

        void onInspectBluff(int slotIndex);
    }

    private static final int WOOD_DARK = 0xFF3E2716;
    private static final int WOOD_MID = 0xFF6B4423;
    private static final int WOOD_HIGHLIGHT = 0xFF9C6B3B;
    private static final int FELT_DARK = 0xFF144524;
    private static final int FELT_MID = 0xFF1C5D32;
    private static final int FELT_INNER = 0xFF226B3B;
    private static final int GOLD_TRIM = 0xFFCFA24A;

    private static final int COL_ATTACK_BRIGHT = 0xFFFF9B33;
    private static final int COL_ATTACK_BG = 0xCC6B2F08;
    private static final int COL_DEFEND_BRIGHT = 0xFF45C4FF;
    private static final int COL_DEFEND_BG = 0xCC0D3C5C;
    private static final int COL_DRAW_BRIGHT = 0xFF5CE68A;
    private static final int COL_DRAW_BG = 0xCC124A28;

    private static final int EMOTE_COLS = 4;
    private static final int EMOTE_ROWS = 4;
    private static final int EMOTE_CELL_SIZE = 28;
    private static final int EMOTE_PAD = 4;
    private static final int EMOTE_PANEL_W = EMOTE_COLS * EMOTE_CELL_SIZE + EMOTE_PAD * 2 + 8;
    private static final int EMOTE_PANEL_H = EMOTE_ROWS * EMOTE_CELL_SIZE + EMOTE_PAD * 2 + 8;
    private static final long EMOTE_DURATION_NS = 2_800_000_000L;

    private final ActionDispatcher dispatcher;

    private DurakTableButton startButton;
    private DurakTableButton modeButton;
    private DurakTableButton addBotButton;
    private DurakTableButton removeBotButton;
    private DurakTableButton bitoPassButton;
    private DurakTableButton takeButton;
    private DurakTableButton transferButton;
    private DurakTableButton continueButton;
    private DurakTableButton newGameButton;
    private DurakTableButton returnLobbyButton;
    private DurakTableButton voteReplaceBotButton;
    private DurakTableButton abortPausedButton;
    private DurakTableButton emoteButton;
    private DurakVolumeSlider volumeSlider;

    private int selectedCardId = -1;
    private final float[] handHoverLift = new float[36];
    private float deckHoverLift = 0.0F;

    private int bluffCaughtSlot = -1;
    private long bluffCaughtUntilNs = 0L;

    private boolean emotePickerOpen = false;
    private int emotePickerX;
    private int emotePickerY;
    private final List<ActiveEmote> activeEmotes = new ArrayList<>();

    private final List<CardHitBox> handHitBoxes = new ArrayList<>();
    private final List<SlotHitBox> slotHitBoxes = new ArrayList<>();
    private final List<PlayerTooltipZone> playerTooltipZones = new ArrayList<>();
    @Nullable
    private RectHitBox deckHitBox;

    private record PlayerTooltipZone(int x, int y, int w, int h, ClientGameSnapshot.PlayerPublicInfo info) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    // Last known screen positions for smooth flight & emote origins/destinations
    private final Map<Integer, float[]> lastHandCardPos = new HashMap<>();
    private final Map<UUID, float[]> lastSeatPos = new HashMap<>();
    private final List<float[]> lastSlotPos = new ArrayList<>();
    @Nullable
    private ClientGameSnapshot previousSnapshot;

    // Active card flight animations
    private final List<CardFlight> activeFlights = new ArrayList<>();

    // Round table geometry (1:1 circle!)
    private int screenW;
    private int screenH;
    private int centerX;
    private int centerY;
    private int radiusX;
    private int radiusY;
    private boolean compactLayout;
    private int deckCenterX;
    private int deckCenterY;
    private int discardCenterX;
    private int discardTopY;
    private int discardCardW;
    private int discardCardH;

    private record CardHitBox(int x, int y, int w, int h, Card card) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record SlotHitBox(int x, int y, int w, int h, int slotIndex, boolean defended) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record RectHitBox(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record ActiveEmote(UUID senderUuid, int emoteId, long startNs) {
    }

    private static final class CardFlight {
        @Nullable
        final Card card;
        final float startX, startY, endX, endY;
        final float startRot, endRot;
        final int cardW, cardH;
        final long startNs;
        final long durationNs;
        final int hideHandCardId;
        final int hideSlotAttackIdx;
        final int hideSlotDefenseIdx;
        boolean dealSoundPending;

        CardFlight(@Nullable Card card, float startX, float startY, float endX, float endY,
                   float startRot, float endRot, int cardW, int cardH,
                   long startNs, long durationNs,
                   int hideHandCardId, int hideSlotAttackIdx, int hideSlotDefenseIdx,
                   boolean dealSoundPending) {
            this.card = card;
            this.startX = startX;
            this.startY = startY;
            this.endX = endX;
            this.endY = endY;
            this.startRot = startRot;
            this.endRot = endRot;
            this.cardW = cardW;
            this.cardH = cardH;
            this.startNs = startNs;
            this.durationNs = durationNs;
            this.hideHandCardId = hideHandCardId;
            this.hideSlotAttackIdx = hideSlotAttackIdx;
            this.hideSlotDefenseIdx = hideSlotDefenseIdx;
            this.dealSoundPending = dealSoundPending;
        }
    }

    public DurakTableView(ActionDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    public int getTableLeft() {
        return centerX - radiusX;
    }

    public int getTableTop() {
        return centerY - radiusY;
    }

    public int getTableWidth() {
        return radiusX * 2;
    }

    public int getTableHeight() {
        return radiusY * 2;
    }

    public void init(int screenWidth, int screenHeight, Consumer<AbstractWidget> widgetAdder) {
        this.screenW = screenWidth;
        this.screenH = screenHeight;
        this.centerX = screenWidth / 2;

        // Reserve a clean top HUD strip for the centered game info bar
        int topStripH = 22;
        int bottomMargin = 6;
        int availH = screenHeight - topStripH - bottomMargin;
        this.centerY = topStripH + availH / 2;

        // True 1:1 circular table (no squishing!)
        int maxR = Math.min(availH / 2, (screenWidth - 130) / 2);
        int r = Mth.clamp(maxR, 96, 184);
        this.radiusX = r;
        this.radiusY = r;
        this.compactLayout = r < 142;

        int panelH = 166;
        int panelTop = this.centerY - panelH / 2 + 6;

        // Compact tabletop volume slider neatly at top-right of screen
        int sliderW = 74;
        int sliderH = 14;
        this.volumeSlider = new DurakVolumeSlider(
                screenWidth - sliderW - 8,
                4,
                sliderW,
                sliderH);
        widgetAdder.accept(this.volumeSlider);

        // Emote button tucked cleanly into the bottom-left screen corner, well clear of the deck
        int emoteBtnW = 58;
        int emoteBtnH = 18;
        int emoteBtnX = 10;
        int emoteBtnY = Math.max(8, screenHeight - 26);
        this.emoteButton = new DurakTableButton(
                emoteBtnX, emoteBtnY, emoteBtnW, emoteBtnH,
                Component.translatable("gui.durakmod.button.emotes"),
                b -> emotePickerOpen = !emotePickerOpen,
                DurakTableButton.Style.WOOD_GOLD);
        widgetAdder.accept(this.emoteButton);

        this.emotePickerX = 10;
        this.emotePickerY = Mth.clamp(emoteBtnY - EMOTE_PANEL_H - 4, 6, Math.max(6, screenHeight - EMOTE_PANEL_H - 6));

        // Deck on left inside round felt, Discard + stylized buttons on right inside round felt
        this.deckCenterX = this.centerX - Math.round(r * 0.62F);
        this.deckCenterY = this.centerY - 4;

        this.discardCenterX = this.centerX + Math.round(r * 0.64F);
        this.discardCardW = compactLayout ? 24 : 28;
        this.discardCardH = compactLayout ? 34 : 38;
        this.discardTopY = this.centerY - (compactLayout ? 40 : 50);

        int actionBtnW = compactLayout ? 56 : 64;
        int actionBtnH = compactLayout ? 16 : 18;
        int actionGap = compactLayout ? 19 : 21;
        int actionBtnX = this.discardCenterX - actionBtnW / 2;
        int buttonsStartY = this.discardTopY + this.discardCardH + 16;

        // Lobby buttons
        this.removeBotButton = new DurakTableButton(
                centerX - 88, panelTop + 98, 86, 18,
                Component.translatable("gui.durakmod.button.remove_bot"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.REMOVE_BOT),
                DurakTableButton.Style.WOOD_GOLD);
        widgetAdder.accept(this.removeBotButton);

        this.addBotButton = new DurakTableButton(
                centerX + 2, panelTop + 98, 86, 18,
                Component.translatable("gui.durakmod.button.add_bot"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.ADD_BOT),
                DurakTableButton.Style.WOOD_GOLD);
        widgetAdder.accept(this.addBotButton);

        this.modeButton = new DurakTableButton(
                centerX - 88, panelTop + 120, 176, 18,
                Component.translatable("gui.durakmod.button.mode_podkidnoy"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.TOGGLE_MODE),
                DurakTableButton.Style.WOOD_GOLD);
        widgetAdder.accept(this.modeButton);

        this.startButton = new DurakTableButton(
                centerX - 70, panelTop + 142, 140, 20,
                Component.translatable("gui.durakmod.button.start_game"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.START_GAME),
                DurakTableButton.Style.EMERALD);
        widgetAdder.accept(this.startButton);

        // Stylized in-match action buttons directly underneath the discard pile
        this.bitoPassButton = new DurakTableButton(
                actionBtnX, buttonsStartY, actionBtnW, actionBtnH,
                Component.translatable("gui.durakmod.button.bito"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.PASS_OR_BITO),
                DurakTableButton.Style.EMERALD);
        widgetAdder.accept(this.bitoPassButton);

        this.takeButton = new DurakTableButton(
                actionBtnX, buttonsStartY + actionGap, actionBtnW, actionBtnH,
                Component.translatable("gui.durakmod.button.take"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.TAKE),
                DurakTableButton.Style.CRIMSON);
        widgetAdder.accept(this.takeButton);

        this.transferButton = new DurakTableButton(
                actionBtnX, buttonsStartY + actionGap * 2, actionBtnW, actionBtnH,
                Component.translatable("gui.durakmod.button.transfer"),
                b -> {
                    if (selectedCardId >= 0) {
                        dispatcher.onCardAction(DurakActionPayload.ActionType.TRANSFER, selectedCardId);
                        selectedCardId = -1;
                    }
                },
                DurakTableButton.Style.ROYAL_BLUE);
        widgetAdder.accept(this.transferButton);

        // Compact bottom finished bar so final bout cards remain fully visible in the center
        int finY = Math.max(centerY + 40, screenHeight - 32);
        this.continueButton = new DurakTableButton(
                centerX - 134, finY, 86, 19,
                Component.translatable("gui.durakmod.button.continue"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.CONTINUE_SESSION),
                DurakTableButton.Style.EMERALD);
        widgetAdder.accept(this.continueButton);

        this.newGameButton = new DurakTableButton(
                centerX - 43, finY, 86, 19,
                Component.translatable("gui.durakmod.button.new_game"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.NEW_GAME),
                DurakTableButton.Style.WOOD_GOLD);
        widgetAdder.accept(this.newGameButton);

        this.returnLobbyButton = new DurakTableButton(
                centerX + 48, finY, 86, 19,
                Component.translatable("gui.durakmod.button.to_lobby"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.RETURN_TO_LOBBY),
                DurakTableButton.Style.WOOD_GOLD);
        widgetAdder.accept(this.returnLobbyButton);

        // Pause / bot substitution modal buttons
        this.voteReplaceBotButton = new DurakTableButton(
                centerX - 108, centerY + 18, 106, 20,
                Component.translatable("gui.durakmod.button.replace_with_bot"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.VOTE_REPLACE_BOT),
                DurakTableButton.Style.EMERALD);
        widgetAdder.accept(this.voteReplaceBotButton);

        this.abortPausedButton = new DurakTableButton(
                centerX + 4, centerY + 18, 104, 20,
                Component.translatable("gui.durakmod.button.abort_match"),
                b -> dispatcher.onSimpleAction(DurakActionPayload.ActionType.ABORT_PAUSED),
                DurakTableButton.Style.CRIMSON);
        widgetAdder.accept(this.abortPausedButton);
    }

    public void onBluffCaught(int slotIndex, UUID blufferUuid) {
        this.bluffCaughtSlot = slotIndex;
        this.bluffCaughtUntilNs = System.nanoTime() + 1_800_000_000L;
        playSfx(ModSounds.BLUFF_CAUGHT.get(), 1.0F, 0.38F);
    }

    public void onEmoteReceived(UUID senderUuid, int emoteId) {
        if (emoteId < 0 || emoteId >= CardRenderer.EMOTE_COUNT) {
            return;
        }
        // Replace any existing emote from the same player so bubbles stay crisp
        activeEmotes.removeIf(e -> e.senderUuid().equals(senderUuid));
        activeEmotes.add(new ActiveEmote(senderUuid, emoteId, System.nanoTime()));
        playSfx(ModSounds.CARD_SELECT.get(), 1.25F, 0.50F);
    }

    // ---- Snapshot Diffing -> Card Animations & High-Quality SFX ----

    public void onSnapshotUpdated(@Nullable ClientGameSnapshot next) {
        if (next != null && selectedCardId >= 0) {
            boolean stillInHand = next.myHand().stream().anyMatch(c -> c.getId() == selectedCardId);
            boolean stillDefending = next.phase() == GamePhase.DEFENDING
                    && Objects.equals(next.viewerUuid(), next.defenderUuid());
            if (!stillInHand || !stillDefending) {
                selectedCardId = -1;
            }
        }

        if (next != null && previousSnapshot != null && centerX > 0) {
            triggerAnimationsAndSounds(previousSnapshot, next);
        }
        previousSnapshot = next;
        updateButtonStates(next);
    }

    private void triggerAnimationsAndSounds(ClientGameSnapshot prev, ClientGameSnapshot next) {
        long now = System.nanoTime();
        int cardW = compactLayout ? 36 : 40;
        int cardH = compactLayout ? 52 : 58;
        int handW = compactLayout ? 40 : 44;
        int handH = compactLayout ? 58 : 64;

        // 1. Fresh match deal
        if (!prev.phase().isInMatch() && next.phase() == GamePhase.ATTACKING) {
            activeFlights.clear();
            playSfx(ModSounds.CARD_SHUFFLE.get(), 1.0F, 0.9F);

            Map<UUID, float[]> targetSeats = computeAllSeatCoords(next);
            Map<Integer, float[]> targetHand = computeHandCardCoords(next);

            int dealIdx = 0;
            int myCount = next.myHand().size();
            for (int r = 0; r < 6; r++) {
                for (ClientGameSnapshot.PlayerPublicInfo p : next.players()) {
                    if (r >= p.cardCount()) {
                        continue;
                    }
                    long delayNs = 140_000_000L + dealIdx * 48_000_000L;
                    if (p.uuid().equals(next.viewerUuid()) && r < myCount) {
                        Card c = next.myHand().get(r);
                        float[] dst = targetHand.getOrDefault(c.getId(), new float[]{centerX, centerY + radiusY - 40});
                        activeFlights.add(new CardFlight(
                                c, deckCenterX, deckCenterY, dst[0], dst[1],
                                -18.0F, 0.0F, handW, handH,
                                now + delayNs, 240_000_000L,
                                c.getId(), -1, -1, true));
                    } else if (!p.uuid().equals(next.viewerUuid())) {
                        float[] dst = targetSeats.getOrDefault(p.uuid(), new float[]{centerX, centerY - radiusY + 34});
                        activeFlights.add(new CardFlight(
                                null, deckCenterX, deckCenterY, dst[0], dst[1],
                                -20.0F, 12.0F, 22, 32,
                                now + delayNs, 220_000_000L,
                                -1, -1, -1, (dealIdx % 2 == 0)));
                    }
                    dealIdx++;
                }
            }
            return;
        }

        // 2. Table cleared (Bito -> Discard, or Take -> Defender). Skip sweep when entering FINISHED so final cards stay visible.
        if (!prev.tableSlots().isEmpty() && next.tableSlots().isEmpty() && next.phase() != GamePhase.FINISHED) {
            playSfx(ModSounds.CARD_SWEEP.get(), 1.0F, 0.85F);
            boolean wasBito = next.discardCount() > prev.discardCount();
            float dstX, dstY;
            if (wasBito) {
                dstX = discardCenterX;
                dstY = discardTopY + discardCardH * 0.5F;
            } else {
                UUID defId = prev.defenderUuid();
                if (Objects.equals(defId, next.viewerUuid())) {
                    dstX = centerX;
                    dstY = centerY + radiusY - 36;
                } else {
                    float[] pos = lastSeatPos.getOrDefault(defId, new float[]{centerX, centerY - radiusY + 36});
                    dstX = pos[0];
                    dstY = pos[1];
                }
            }

            for (int i = 0; i < prev.tableSlots().size(); i++) {
                ClientGameSnapshot.TableSlotView slot = prev.tableSlots().get(i);
                float[] sp = i < lastSlotPos.size() ? lastSlotPos.get(i) : new float[]{centerX, centerY};
                long delay = i * 28_000_000L;
                activeFlights.add(new CardFlight(
                        wasBito ? null : slot.attackCard(),
                        sp[0], sp[1], dstX, dstY,
                        0.0F, wasBito ? 28.0F : -12.0F,
                        cardW, cardH,
                        now + delay, 260_000_000L,
                        -1, -1, -1, false));
                if (slot.defenseCard() != null) {
                    activeFlights.add(new CardFlight(
                            wasBito ? null : slot.defenseCard(),
                            sp[0] + 9, sp[1] + 11, dstX, dstY,
                            8.0F, wasBito ? 35.0F : -6.0F,
                            cardW, cardH,
                            now + delay + 20_000_000L, 260_000_000L,
                            -1, -1, -1, false));
                }
            }
            return;
        }

        // 3. New attack / throw-in / transfer card appeared on table
        List<float[]> nextSlotsPos = computeSlotCoords(next.tableSlots().size());
        if (next.tableSlots().size() > prev.tableSlots().size()) {
            playSfx(ModSounds.CARD_PLAY.get(), 0.96F + (float) Math.random() * 0.08F, 0.88F);
            Set<Integer> prevHandIds = new HashSet<>();
            for (Card c : prev.myHand()) prevHandIds.add(c.getId());
            Set<Integer> nextHandIds = new HashSet<>();
            for (Card c : next.myHand()) nextHandIds.add(c.getId());

            for (int i = prev.tableSlots().size(); i < next.tableSlots().size(); i++) {
                Card played = next.tableSlots().get(i).attackCard();
                float[] origin = resolveOriginForPlayedCard(played, prevHandIds, nextHandIds, prev, next, false);
                float[] dst = nextSlotsPos.get(i);
                activeFlights.add(new CardFlight(
                        played, origin[0], origin[1], dst[0], dst[1],
                        -14.0F, 0.0F, cardW, cardH,
                        now, 210_000_000L,
                        -1, i, -1, false));
            }
        }

        // 4. New defense card appeared on existing table slot
        int shared = Math.min(prev.tableSlots().size(), next.tableSlots().size());
        for (int i = 0; i < shared; i++) {
            if (prev.tableSlots().get(i).defenseCard() == null && next.tableSlots().get(i).defenseCard() != null) {
                playSfx(ModSounds.CARD_PLAY.get(), 1.04F + (float) Math.random() * 0.08F, 0.90F);
                Card defCard = next.tableSlots().get(i).defenseCard();
                Set<Integer> prevHandIds = new HashSet<>();
                for (Card c : prev.myHand()) prevHandIds.add(c.getId());
                Set<Integer> nextHandIds = new HashSet<>();
                for (Card c : next.myHand()) nextHandIds.add(c.getId());

                float[] origin = resolveOriginForPlayedCard(defCard, prevHandIds, nextHandIds, prev, next, true);
                float[] dst = nextSlotsPos.get(i);
                activeFlights.add(new CardFlight(
                        defCard, origin[0], origin[1], dst[0] + 9, dst[1] + 11,
                        16.0F, 0.0F, cardW, cardH,
                        now, 200_000_000L,
                        -1, -1, i, false));
            }
        }

        // 5. Manual draw from deck
        if (next.deckCount() < prev.deckCount()) {
            playSfx(ModSounds.CARD_DRAW.get(), 0.95F + (float) Math.random() * 0.10F, 0.85F);

            Set<Integer> prevMyIds = new HashSet<>();
            for (Card c : prev.myHand()) prevMyIds.add(c.getId());
            Map<Integer, float[]> nextHandCoords = computeHandCardCoords(next);
            boolean viewerDrew = false;
            for (Card c : next.myHand()) {
                if (!prevMyIds.contains(c.getId())) {
                    viewerDrew = true;
                    float[] dst = nextHandCoords.getOrDefault(c.getId(), new float[]{centerX, centerY + radiusY - 40});
                    activeFlights.add(new CardFlight(
                            c, deckCenterX, deckCenterY, dst[0], dst[1],
                            -18.0F, 0.0F, handW, handH,
                            now, 230_000_000L,
                            c.getId(), -1, -1, false));
                }
            }

            if (!viewerDrew) {
                UUID drawerId = prev.currentDrawerUuid();
                float[] dst = lastSeatPos.getOrDefault(drawerId, new float[]{centerX, centerY - radiusY + 34});
                activeFlights.add(new CardFlight(
                        null, deckCenterX, deckCenterY, dst[0], dst[1],
                        -16.0F, 8.0F, 24, 34,
                        now, 210_000_000L,
                        -1, -1, -1, false));
            }
        }
    }

    private float[] resolveOriginForPlayedCard(Card card, Set<Integer> prevHandIds, Set<Integer> nextHandIds,
                                               ClientGameSnapshot prev, ClientGameSnapshot next, boolean isDefense) {
        if (prevHandIds.contains(card.getId()) && !nextHandIds.contains(card.getId())) {
            float[] known = lastHandCardPos.get(card.getId());
            if (known != null) {
                return known;
            }
            return new float[]{centerX, centerY + radiusY - 40};
        }
        for (int i = 0; i < prev.players().size() && i < next.players().size(); i++) {
            var pp = prev.players().get(i);
            var np = next.players().get(i);
            if (pp.uuid().equals(np.uuid()) && np.cardCount() < pp.cardCount()) {
                float[] seat = lastSeatPos.get(pp.uuid());
                if (seat != null) {
                    return seat;
                }
            }
        }
        UUID fallback = isDefense ? prev.defenderUuid() : prev.mainAttackerUuid();
        return lastSeatPos.getOrDefault(fallback, new float[]{centerX, centerY - radiusY + 36});
    }

    public void updateButtonStates(@Nullable ClientGameSnapshot snap) {
        if (startButton == null) {
            return;
        }
        if (snap == null) {
            setAllButtonsVisible(false);
            return;
        }

        GamePhase phase = snap.phase();
        boolean inLobby = phase == GamePhase.LOBBY;
        boolean inMatch = phase.isInMatch();
        boolean paused = phase == GamePhase.PAUSED;
        boolean finished = phase == GamePhase.FINISHED;

        addBotButton.visible = inLobby;
        addBotButton.active = snap.canAddBot();

        removeBotButton.visible = inLobby;
        removeBotButton.active = snap.canRemoveBot();

        modeButton.visible = inLobby;
        modeButton.active = snap.canToggleMode();
        modeButton.setMessage(Component.translatable(
                snap.mode() == GameMode.PEREVODNOY
                        ? "gui.durakmod.button.mode_perevodnoy"
                        : "gui.durakmod.button.mode_podkidnoy"));

        startButton.visible = inLobby;
        startButton.active = snap.canStartGame();

        bitoPassButton.visible = inMatch && !paused && !snap.spectator();
        bitoPassButton.active = snap.canBitoOrPass();
        bitoPassButton.setMessage(Component.translatable(
                phase == GamePhase.TAKING_THROW_IN
                        ? "gui.durakmod.button.pass"
                        : "gui.durakmod.button.bito"));

        takeButton.visible = inMatch && !paused && !snap.spectator();
        takeButton.active = snap.canTake();

        boolean isDefending = phase == GamePhase.DEFENDING && Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean noDefendedCards = !snap.tableSlots().isEmpty()
                && snap.tableSlots().stream().noneMatch(ClientGameSnapshot.TableSlotView::isDefended);
        boolean showTransfer = inMatch && !paused && !snap.spectator()
                && snap.mode() == GameMode.PEREVODNOY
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

        boolean showEmote = (inMatch || finished) && !snap.spectator();
        emoteButton.visible = showEmote;
        emoteButton.active = showEmote;
        if (!showEmote) {
            emotePickerOpen = false;
        }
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
        emoteButton.visible = visible;
    }

    // ---- Rendering ----

    public void render(GuiGraphics graphics, Font font, @Nullable ClientGameSnapshot snap, float partialTick, int mouseX, int mouseY) {
        long now = System.nanoTime();
        pruneFinishedFlights(now);
        pruneFinishedEmotes(now);

        boolean festive = FestiveSeason.isNewYearSeason();
        if (festive) {
            drawFestiveSnowflakes(graphics, now);
        }

        drawRoundTableFrame(graphics, festive, now);

        if (snap == null) {
            graphics.drawCenteredString(font, Component.translatable("gui.durakmod.status.loading"),
                    centerX, centerY - 4, 0xFFE8E0C8);
            return;
        }

        updateButtonStates(snap);
        drawTopHeaderAndTurnBar(graphics, font, snap);

        if (snap.phase() == GamePhase.LOBBY) {
            playerTooltipZones.clear();
            drawLobbyPanel(graphics, font, snap);
        } else {
            playerTooltipZones.clear();
            drawCircularOpponents(graphics, font, snap, now);
            drawDeckAndDiscard(graphics, font, snap, mouseX, mouseY, now);
            drawCenterPlayfield(graphics, snap, mouseX, mouseY, now);
            if (snap.phase() != GamePhase.FINISHED) {
                drawPlayerHand(graphics, font, snap, mouseX, mouseY, now);
            } else {
                handHitBoxes.clear();
            }
            drawViewerSessionPlaque(graphics, font, snap);
            renderActiveFlights(graphics, now);
            if (snap.phase() == GamePhase.PAUSED) {
                drawPausedOverlay(graphics, font, snap);
            } else if (snap.phase() == GamePhase.FINISHED) {
                drawFinishedOverlay(graphics, font, snap);
            }
            renderActiveEmotes(graphics, snap, now);
            if (emotePickerOpen) {
                drawEmotePicker(graphics, mouseX, mouseY);
            }
        }
    }

    private void drawFestiveSnowflakes(GuiGraphics graphics, long nowNs) {
        double timeSec = nowNs / 1_000_000_000.0;
        int flakeCount = 34;
        for (int i = 0; i < flakeCount; i++) {
            float seedX = ((i * 197 + 43) % 1000) / 1000.0F;
            float seedY = ((i * 353 + 17) % 1000) / 1000.0F;
            float speed = 14.0F + (i % 5) * 6.0F;
            float y = (float) ((seedY * screenH + timeSec * speed) % (screenH + 12)) - 6.0F;
            float x = (float) (seedX * screenW + Math.sin(timeSec * 0.9 + i * 1.7) * 14.0);
            int px = Math.round(x);
            int py = Math.round(y);
            int alpha = 100 + (i % 4) * 35;
            int col = (alpha << 24) | 0xFFFFFF;
            if (i % 3 == 0) {
                graphics.fill(px - 1, py, px + 2, py + 1, col);
                graphics.fill(px, py - 1, px + 1, py + 2, col);
            } else {
                graphics.fill(px, py, px + 2, py + 2, col);
            }
        }
    }

    private void drawRoundTableFrame(GuiGraphics graphics, boolean festive, long nowNs) {
        // Outer drop shadow
        fillEllipse(graphics, centerX + 4, centerY + 5, radiusX + 2, radiusY + 2, 0x77000000);

        // Dark carved oak outer border
        fillEllipse(graphics, centerX, centerY, radiusX, radiusY, WOOD_DARK);
        // Warm oak main rim
        fillEllipse(graphics, centerX, centerY, radiusX - 2, radiusY - 2, WOOD_MID);
        // Subtle top-rim oak bevel highlight
        drawEllipseOutline(graphics, centerX, centerY - 1, radiusX - 3, radiusY - 3, WOOD_HIGHLIGHT);

        // Brass studs every 45° around the circular wooden rim
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI * 0.25;
            int sx = centerX + (int) Math.round(Math.cos(ang) * (radiusX - 6));
            int sy = centerY + (int) Math.round(Math.sin(ang) * (radiusY - 6));
            graphics.fill(sx - 2, sy - 1, sx + 2, sy + 2, GOLD_TRIM);
            graphics.fill(sx - 1, sy - 1, sx + 1, sy, 0xFFF3D578);
        }

        // Gilded inlaid brass ring
        fillEllipse(graphics, centerX, centerY, radiusX - 10, radiusY - 10, GOLD_TRIM);
        // Deep felt inner shadow edge
        fillEllipse(graphics, centerX, centerY, radiusX - 12, radiusY - 12, FELT_DARK);
        // Main lush emerald felt
        fillEllipse(graphics, centerX, centerY, radiusX - 15, radiusY - 15, FELT_MID);
        // Subtle inner illuminated casino mat circle
        fillEllipse(graphics, centerX, centerY, Math.round(radiusX * 0.62F), Math.round(radiusY * 0.58F), FELT_INNER);
        drawEllipseOutline(graphics, centerX, centerY, Math.round(radiusX * 0.62F), Math.round(radiusY * 0.58F), 0x44CFA24A);

        if (festive) {
            // Twinkling fairy-light garland (24 bulbs alternating red/gold/emerald/ice-blue)
            int[] garlandPalette = {0xFFFF4D4D, 0xFFFFE066, 0xFF4BE880, 0xFF66D9FF};
            double timeSec = nowNs / 1_000_000_000.0;
            int bulbCount = 24;
            for (int i = 0; i < bulbCount; i++) {
                double ang = (2.0 * Math.PI * i) / bulbCount;
                int bx = centerX + (int) Math.round(Math.cos(ang) * (radiusX - 6));
                int by = centerY + (int) Math.round(Math.sin(ang) * (radiusY - 6));
                float twinkle = 0.55F + 0.45F * (float) Math.sin(timeSec * 3.8 + i * 0.95);
                int base = garlandPalette[i % garlandPalette.length];
                int haloAlpha = Math.round(65 + 75 * twinkle);
                graphics.fill(bx - 3, by - 3, bx + 4, by + 4, (haloAlpha << 24) | (base & 0x00FFFFFF));
                graphics.fill(bx - 1, by - 1, bx + 2, by + 2, 0xFF000000 | (base & 0x00FFFFFF));
                graphics.fill(bx, by, bx + 1, by + 1, 0xFFFFFFFF);
            }

            // Festive pine sprig + holly berries + golden star at the top center of the rim
            int hx = centerX;
            int hy = centerY - radiusY + 6;
            graphics.fill(hx - 16, hy - 2, hx - 3, hy + 2, 0xFF1F6E38);
            graphics.fill(hx - 12, hy - 4, hx - 4, hy + 4, 0xFF288846);
            graphics.fill(hx + 3, hy - 2, hx + 16, hy + 2, 0xFF1F6E38);
            graphics.fill(hx + 4, hy - 4, hx + 12, hy + 4, 0xFF288846);
            // Red holly berries
            graphics.fill(hx - 4, hy + 1, hx - 1, hy + 4, 0xFFE62E35);
            graphics.fill(hx + 1, hy + 1, hx + 4, hy + 4, 0xFFE62E35);
            graphics.fill(hx - 1, hy - 4, hx + 2, hy - 1, 0xFFFF4D4D);
            // Tiny golden star accent
            graphics.fill(hx - 1, hy - 2, hx + 2, hy + 2, 0xFFFFE566);
            graphics.fill(hx, hy - 4, hx + 1, hy + 4, 0xFFFFF4B8);
            graphics.fill(hx - 3, hy - 1, hx + 4, hy + 1, 0xFFFFE566);
        }
    }

    private static void fillEllipse(GuiGraphics graphics, int cx, int cy, int rx, int ry, int color) {
        if (rx <= 0 || ry <= 0) {
            return;
        }
        double invRySq = 1.0 / ((double) ry * ry);
        for (int dy = -ry; dy <= ry; dy++) {
            double term = 1.0 - (dy * dy) * invRySq;
            if (term < 0.0) continue;
            int dx = (int) Math.round(rx * Math.sqrt(term));
            graphics.fill(cx - dx, cy + dy, cx + dx, cy + dy + 1, color);
        }
    }

    private static void drawEllipseOutline(GuiGraphics graphics, int cx, int cy, int rx, int ry, int color) {
        if (rx <= 1 || ry <= 1) {
            return;
        }
        int steps = Math.max(72, (rx + ry) * 2);
        for (int i = 0; i < steps; i++) {
            double a = (2.0 * Math.PI * i) / steps;
            int px = cx + (int) Math.round(Math.cos(a) * rx);
            int py = cy + (int) Math.round(Math.sin(a) * ry);
            graphics.fill(px, py, px + 1, py + 1, color);
        }
    }

    private void drawTopHeaderAndTurnBar(GuiGraphics graphics, Font font, ClientGameSnapshot snap) {
        int topY = 4;

        Component modeComp = Component.translatable(
                snap.mode() == GameMode.PEREVODNOY ? "gui.durakmod.mode.perevodnoy" : "gui.durakmod.mode.podkidnoy");
        String infoText = modeComp.getString();
        if (snap.roundsPlayed() > 0) {
            infoText += " | " + Component.translatable("gui.durakmod.round_num", snap.roundsPlayed()).getString();
        }
        if (snap.phase().isInMatch() && snap.phase() != GamePhase.PAUSED) {
            infoText += " | " + Component.translatable("gui.durakmod.bout_limit", snap.maxBoutCards()).getString();
        }
        int badgeW = font.width(infoText) + 12;
        int badgeX = (screenW - badgeW) / 2;
        graphics.fill(badgeX, topY, badgeX + badgeW, topY + 14, 0xCC102918);
        CardRenderer.drawBorder(graphics, badgeX, topY, badgeW, 14, 1, 0x88CFA24A);
        graphics.drawString(font, infoText, badgeX + 6, topY + 3, 0xFFE5D8A8, false);

        if (snap.spectator()) {
            Component specText = Component.translatable("gui.durakmod.spectator");
            int sw = font.width(specText) + 10;
            int sx = 8;
            graphics.fill(sx, topY, sx + sw, topY + 14, 0xCC4A3518);
            CardRenderer.drawBorder(graphics, sx, topY, sw, 14, 1, GOLD_TRIM);
            graphics.drawString(font, specText, sx + 5, topY + 3, 0xFFFFD875, false);
        }

        int barY;
        if (snap.phase() == GamePhase.LOBBY) {
            int panelTop = centerY - 166 / 2 + 6;
            barY = Math.max(22, Math.min(centerY - radiusY + 20, panelTop - 16));
        } else {
            barY = centerY - Math.round(radiusY * 0.54F);
        }

        if (snap.phase().isInMatch() && snap.phase() != GamePhase.DRAWING && snap.phase() != GamePhase.PAUSED) {
            String atkName = findPlayerName(snap, snap.mainAttackerUuid());
            String defName = findPlayerName(snap, snap.defenderUuid());
            String atkTag = "⚔ " + atkName;
            String arrow = " → ";
            String defTag = Component.translatable("gui.durakmod.badge.defender_prefix").getString() + " " + defName;

            int wAtk = font.width(atkTag) + 10;
            int wArr = font.width(arrow);
            int wDef = font.width(defTag) + 10;
            int totalW = wAtk + wArr + wDef + 8;
            int bx = centerX - totalW / 2;

            graphics.fill(bx, barY, bx + totalW, barY + 15, 0xCC0A1F12);
            CardRenderer.drawBorder(graphics, bx, barY, totalW, 15, 1, 0x88CFA24A);

            graphics.fill(bx + 2, barY + 2, bx + 2 + wAtk, barY + 13, COL_ATTACK_BG);
            graphics.drawString(font, atkTag, bx + 7, barY + 4, 0xFFFFC978, false);

            graphics.drawString(font, arrow, bx + 4 + wAtk, barY + 4, 0xFFE8D8A0, false);

            int defX = bx + 4 + wAtk + wArr;
            graphics.fill(defX, barY + 2, defX + wDef, barY + 13, COL_DEFEND_BG);
            graphics.drawString(font, defTag, defX + 5, barY + 4, 0xFF8CE0FF, false);
        } else {
            Component statusComp = buildStatusComponent(snap);
            int statusW = font.width(statusComp) + 16;
            int sx = centerX - statusW / 2;
            int bg = snap.phase() == GamePhase.DRAWING ? COL_DRAW_BG : 0xCC0C2415;
            int brd = snap.phase() == GamePhase.DRAWING ? COL_DRAW_BRIGHT : 0x88CFA24A;
            graphics.fill(sx, barY, sx + statusW, barY + 14, bg);
            CardRenderer.drawBorder(graphics, sx, barY, statusW, 14, 1, brd);
            graphics.drawCenteredString(font, statusComp, centerX, barY + 3, 0xFFFFF4D2);
        }
    }

    private String findPlayerName(ClientGameSnapshot snap, @Nullable UUID id) {
        if (id == null) return "?";
        for (ClientGameSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(id)) {
                return p.name();
            }
        }
        return "?";
    }

    private Component buildStatusComponent(ClientGameSnapshot snap) {
        if (snap.statusKey() == null || snap.statusKey().isEmpty()) {
            return Component.empty();
        }
        return Component.translatable(snap.statusKey(), snap.statusArg1(), snap.statusArg2());
    }

    private void drawLobbyPanel(GuiGraphics graphics, Font font, ClientGameSnapshot snap) {
        int panelW = Math.min(254, radiusX * 2 - 36);
        int panelH = 166;
        int px = centerX - panelW / 2;
        int py = centerY - panelH / 2 + 6;

        graphics.fill(px, py, px + panelW, py + panelH, 0xCC10301C);
        CardRenderer.drawBorder(graphics, px, py, panelW, panelH, 1, GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.durakmod.lobby.title"),
                centerX, py + 7, 0xFFFFE599);

        Component seatedHeader = Component.translatable("gui.durakmod.lobby.seated_bots",
                snap.players().size(), 6, snap.botCount());
        graphics.drawCenteredString(font, seatedHeader, centerX, py + 19, 0xFFBFDDC6);

        int listY = py + 32;
        for (int i = 0; i < snap.players().size(); i++) {
            ClientGameSnapshot.PlayerPublicInfo p = snap.players().get(i);
            StringBuilder line = new StringBuilder();
            line.append(i + 1).append(". ").append(p.name());
            if (p.host()) {
                line.append(" [").append(Component.translatable("gui.durakmod.role.host").getString()).append("]");
            } else if (p.bot()) {
                line.append(" [").append(Component.translatable("gui.durakmod.role.bot").getString()).append("]");
            }
            int color = p.uuid().equals(snap.viewerUuid()) ? 0xFF98FB98 : (p.bot() ? 0xFF9ED8FF : 0xFFFFFFFF);
            graphics.drawCenteredString(font, line.toString(), centerX, listY + i * 10, color);
        }

        if (snap.players().isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("gui.durakmod.lobby.empty_hint"),
                    centerX, listY + 14, 0xFFAAAAAA);
        }
    }

    // ---- Circular Seating Around Round Table ----

    private Map<UUID, float[]> computeAllSeatCoords(ClientGameSnapshot snap) {
        Map<UUID, float[]> map = new HashMap<>();
        List<ClientGameSnapshot.PlayerPublicInfo> all = snap.players();
        if (all.isEmpty()) return map;

        int viewerIdx = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).uuid().equals(snap.viewerUuid())) {
                viewerIdx = i;
                break;
            }
        }

        List<ClientGameSnapshot.PlayerPublicInfo> opponents = new ArrayList<>();
        boolean spectatorView = (viewerIdx == -1);
        if (!spectatorView) {
            map.put(snap.viewerUuid(), new float[]{centerX, centerY + radiusY - 38});
            for (int step = 1; step < all.size(); step++) {
                opponents.add(all.get((viewerIdx + step) % all.size()));
            }
        } else {
            opponents.addAll(all);
        }

        double[] anglesDeg = computeCircularAnglesDeg(opponents.size(), spectatorView);
        float seatRx = radiusX + 34.0F;
        float seatRy = radiusY - 4.0F;

        for (int i = 0; i < opponents.size() && i < anglesDeg.length; i++) {
            double rad = Math.toRadians(anglesDeg[i]);
            float sx = centerX + (float) Math.cos(rad) * seatRx;
            float sy = centerY + (float) Math.sin(rad) * seatRy;
            sx = Mth.clamp(sx, 50.0F, screenW - 50.0F);
            sy = Mth.clamp(sy, 48.0F, screenH - 26.0F);
            map.put(opponents.get(i).uuid(), new float[]{sx, sy});
        }
        return map;
    }

    private double[] computeCircularAnglesDeg(int count, boolean spectatorView) {
        if (spectatorView) {
            double[] arr = new double[count];
            for (int i = 0; i < count; i++) {
                arr[i] = -90.0 + (360.0 * i) / Math.max(1, count);
            }
            return arr;
        }
        return switch (count) {
            case 1 -> new double[]{-90.0};
            case 2 -> new double[]{-132.0, -48.0};
            case 3 -> new double[]{180.0, -90.0, 0.0};
            case 4 -> new double[]{166.0, -124.0, -56.0, 14.0};
            default -> new double[]{144.0, -156.0, -90.0, -24.0, 36.0};
        };
    }

    private void drawCircularOpponents(GuiGraphics graphics, Font font, ClientGameSnapshot snap, long nowNs) {
        Map<UUID, float[]> coords = computeAllSeatCoords(snap);
        lastSeatPos.clear();
        lastSeatPos.putAll(coords);

        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 220_000_000.0);

        for (ClientGameSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(snap.viewerUuid())) {
                continue;
            }
            float[] pos = coords.get(p.uuid());
            if (pos != null) {
                boolean isDrawer = snap.phase() == GamePhase.DRAWING && Objects.equals(snap.currentDrawerUuid(), p.uuid());
                drawOpponentBadge(graphics, font, p, isDrawer, Math.round(pos[0]), Math.round(pos[1]), pulse);
            }
        }
    }

    private void drawOpponentBadge(GuiGraphics graphics, Font font, ClientGameSnapshot.PlayerPublicInfo p,
                                   boolean isDrawer, int cx, int cy, float pulse) {
        int boxW = p.epoletLevel() > 0 ? 104 : 92;
        int boxH = 34;
        int bx = cx - boxW / 2;
        int by = cy - boxH / 2;

        boolean highlightedRole = p.mainAttacker() || p.defender() || isDrawer;
        int borderColor = 0xFF4A6B52;
        int fillBg = 0xD80D2315;
        String rolePill = "";
        int rolePillBg = 0;
        int rolePillFg = 0xFFFFFFFF;

        if (p.leftTable()) {
            borderColor = 0xFF666666;
        } else if (isDrawer) {
            borderColor = pulseColor(COL_DRAW_BRIGHT, 0xFFB8FFD0, pulse);
            fillBg = 0xE610361F;
            rolePill = Component.translatable("gui.durakmod.badge.drawing").getString();
            rolePillBg = COL_DRAW_BG;
            rolePillFg = 0xFF8CFFAE;
        } else if (p.defender()) {
            borderColor = pulseColor(COL_DEFEND_BRIGHT, 0xFFAEEBFF, pulse);
            fillBg = 0xE60B2A42;
            rolePill = Component.translatable("gui.durakmod.badge.defender").getString();
            rolePillBg = COL_DEFEND_BG;
            rolePillFg = 0xFF9EE8FF;
        } else if (p.mainAttacker()) {
            borderColor = pulseColor(COL_ATTACK_BRIGHT, 0xFFFFE082, pulse);
            fillBg = 0xE63D1C07;
            rolePill = Component.translatable("gui.durakmod.badge.attacker").getString();
            rolePillBg = COL_ATTACK_BG;
            rolePillFg = 0xFFFFD480;
        } else if (p.finished()) {
            borderColor = 0xFF55DD77;
        }

        if (highlightedRole) {
            int auraAlpha = (int) (75 + 95 * pulse);
            int auraColor = (auraAlpha << 24) | (borderColor & 0x00FFFFFF);
            CardRenderer.drawBorder(graphics, bx - 1, by - 1, boxW + 2, boxH + 2, 2, auraColor);
        }

        graphics.fill(bx, by, bx + boxW, by + boxH, fillBg);
        CardRenderer.drawBorder(graphics, bx, by, boxW, boxH, highlightedRole ? 2 : 1, borderColor);

        int textOffsetX = 0;
        if (p.epoletLevel() > 0) {
            CardRenderer.drawEpoletIcon(graphics, p.epoletLevel(), bx + 3, by + 10, 14);
            textOffsetX = 7;
        }
        int textCx = cx + textOffsetX;
        int availW = boxW - (p.epoletLevel() > 0 ? 22 : 8);

        int visibleMini = Math.min(p.cardCount(), 7);
        int miniW = 9;
        int miniH = 13;
        if (visibleMini > 0) {
            int step = 6;
            int totalW = miniW + (visibleMini - 1) * step;
            int startX = cx - totalW / 2;
            int miniY = by - 9;
            for (int c = 0; c < visibleMini; c++) {
                CardRenderer.drawCardBack(graphics, startX + c * step, miniY, miniW, miniH);
            }
        }

        String name = p.name();
        if (font.width(name) > availW) {
            name = font.plainSubstrByWidth(name, Math.max(20, availW - 6)) + "...";
        }
        int nameColor = p.leftTable() ? 0xFF999999 : (p.bot() ? 0xFFD4EEFF : 0xFFFFFFFF);
        graphics.drawCenteredString(font, name, textCx, by + 5, nameColor);

        if (!rolePill.isEmpty()) {
            String full = rolePill + " (" + p.cardCount() + ")";
            int pw = Math.min(availW + 4, font.width(full) + 8);
            graphics.fill(textCx - pw / 2, by + 17, textCx + pw / 2, by + 29, rolePillBg);
            graphics.drawCenteredString(font, full, textCx, by + 19, rolePillFg);
        } else {
            String roleText = getPassiveRoleLabel(p);
            String sub = roleText.isEmpty()
                    ? Component.translatable("gui.durakmod.cards_count", p.cardCount()).getString()
                    : roleText + " (" + p.cardCount() + ")";
            int subColor = p.passed() ? 0xFFE6DE88 : 0xFFB8D6BF;
            graphics.drawCenteredString(font, sub, textCx, by + 19, subColor);
        }

        playerTooltipZones.add(new PlayerTooltipZone(bx, by, boxW, boxH, p));
    }

    private void drawViewerSessionPlaque(GuiGraphics graphics, Font font, ClientGameSnapshot snap) {
        if (snap.spectator()) {
            return;
        }
        ClientGameSnapshot.PlayerPublicInfo me = null;
        for (ClientGameSnapshot.PlayerPublicInfo p : snap.players()) {
            if (p.uuid().equals(snap.viewerUuid())) {
                me = p;
                break;
            }
        }
        if (me == null) {
            return;
        }

        int px = 10;
        int py = Math.max(8, screenH - 58);
        int pw = 96;
        int ph = 28;
        graphics.fill(px, py, px + pw, py + ph, 0xCC0D2315);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 1, 0x88CFA24A);

        int tx = px + 5;
        if (me.epoletLevel() > 0) {
            CardRenderer.drawEpoletIcon(graphics, me.epoletLevel(), px + 3, py + 7, 14);
            tx = px + 20;
        }
        String scoreLine = Component.translatable("gui.durakmod.score_short", me.wins(), me.losses()).getString();
        graphics.drawString(font, scoreLine, tx, py + 4, 0xFFFFE599, false);

        String bluffLine = Component.translatable(
                snap.viewerCanBluff() ? "gui.durakmod.bluff_ready" : "gui.durakmod.bluff_used").getString();
        graphics.drawString(font, bluffLine, tx, py + 15, snap.viewerCanBluff() ? 0xFF9EFFB8 : 0xFFAAAAAA, false);

        playerTooltipZones.add(new PlayerTooltipZone(px, py, pw, ph, me));
    }

    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable ClientGameSnapshot snap, int mouseX, int mouseY) {
        if (snap == null || emotePickerOpen) {
            return;
        }
        for (PlayerTooltipZone zone : playerTooltipZones) {
            if (zone.contains(mouseX, mouseY)) {
                ClientGameSnapshot.PlayerPublicInfo p = zone.info();
                EpoletRank rank = EpoletRank.fromLevel(p.epoletLevel());
                Rank nextRank = rank.getNextTargetRank();
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(p.name()));
                lines.add(Component.translatable("gui.durakmod.tooltip.score", p.wins(), p.losses()));
                lines.add(Component.translatable("gui.durakmod.tooltip.rank",
                        Component.translatable(rank.getTranslationKey())));
                if (nextRank != null) {
                    lines.add(Component.translatable("gui.durakmod.tooltip.next_epolet", nextRank.getShortLabel()));
                } else {
                    lines.add(Component.translatable("gui.durakmod.tooltip.max_rank"));
                }
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
                return;
            }
        }
    }

    private String getPassiveRoleLabel(ClientGameSnapshot.PlayerPublicInfo p) {
        if (p.leftTable()) return Component.translatable("gui.durakmod.role.left").getString();
        if (p.finished()) return Component.translatable("gui.durakmod.role.finished").getString();
        if (p.passed()) return Component.translatable("gui.durakmod.role.passed").getString();
        if (p.bot()) return Component.translatable("gui.durakmod.role.bot").getString();
        if (p.host()) return Component.translatable("gui.durakmod.role.host").getString();
        return "";
    }

    private static int pulseColor(int c1, int c2, float t) {
        int r = Math.round(((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
        int g = Math.round(((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
        int b = Math.round((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void drawDeckAndDiscard(GuiGraphics graphics, Font font, ClientGameSnapshot snap,
                                    int mouseX, int mouseY, long nowNs) {
        int cardW = compactLayout ? 32 : 36;
        int cardH = compactLayout ? 46 : 52;
        int deckX = deckCenterX - cardW / 2;
        int deckY = deckCenterY - cardH / 2;

        if (snap.deckCount() > 0 && snap.bottomTrumpCard() != null) {
            RectHitBox hit = new RectHitBox(deckX - 6, deckY - 6, cardW + 42, cardH + 12);
            deckHitBox = hit;

            boolean hoveringDeck = snap.canDrawFromDeck() && hit.contains(mouseX, mouseY);
            float targetLift = hoveringDeck ? 4.0F : 0.0F;
            deckHoverLift = Mth.lerp(0.3F, deckHoverLift, targetLift);
            int lift = Math.round(deckHoverLift);

            CardRenderer.drawCardRotated90(graphics, snap.bottomTrumpCard(),
                    deckX + cardW / 2 + 15, deckY + cardH / 2 - (snap.deckCount() == 1 ? lift : 0), cardW, cardH);

            if (snap.deckCount() > 1) {
                int layers = Math.min(3, snap.deckCount() - 1);
                for (int i = layers; i >= 2; i--) {
                    CardRenderer.drawCardBack(graphics, deckX - i, deckY - i, cardW, cardH);
                }
                CardRenderer.drawCardBack(graphics, deckX - 1, deckY - 1 - lift, cardW, cardH);
                if (snap.canDrawFromDeck()) {
                    float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 200_000_000.0);
                    int glow = pulseColor(COL_DRAW_BRIGHT, 0xFFFFFFFF, p);
                    CardRenderer.drawBorder(graphics, deckX - 1, deckY - 1 - lift, cardW, cardH, hoveringDeck ? 2 : 1, glow);
                }
            } else if (snap.canDrawFromDeck()) {
                float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 200_000_000.0);
                int glow = pulseColor(COL_DRAW_BRIGHT, 0xFFFFFFFF, p);
                CardRenderer.drawBorder(graphics, deckX + 15 - cardH / 2, deckY + cardH / 2 - cardW / 2 - lift,
                        cardH, cardW, hoveringDeck ? 2 : 1, glow);
            }
        } else {
            deckHitBox = null;
            deckHoverLift = 0.0F;
            if (snap.trumpSuit() != null) {
                int boxX = deckCenterX - 16;
                int boxY = deckCenterY - 16;
                graphics.fill(boxX, boxY, boxX + 32, boxY + 32, 0xAA0C2415);
                CardRenderer.drawBorder(graphics, boxX, boxY, 32, 32, 1, GOLD_TRIM);
                CardRenderer.drawSuitIcon(graphics, snap.trumpSuit(), boxX + 4, boxY + 4, 24);
            }
        }

        int infoY = deckY + cardH + 6;
        String deckLabel = Component.translatable("gui.durakmod.deck_count", snap.deckCount()).getString();
        graphics.drawCenteredString(font, deckLabel, deckCenterX, infoY, 0xFFE8E4CC);

        int discW = discardCardW;
        int discH = discardCardH;
        int dx = discardCenterX - discW / 2;
        int dy = discardTopY;

        graphics.fill(dx - 2, dy - 2, dx + discW + 2, dy + discH + 2, 0x44081B0F);
        CardRenderer.drawBorder(graphics, dx - 2, dy - 2, discW + 4, discH + 4, 1, 0x55CFA24A);

        if (snap.discardCount() > 0) {
            int layers = Math.min(3, (snap.discardCount() + 1) / 2);
            for (int i = layers; i >= 1; i--) {
                CardRenderer.drawCardBack(graphics, dx + i - 1, dy + i - 1, discW, discH);
            }
        }

        String discardLabel = Component.translatable("gui.durakmod.discard_count", snap.discardCount()).getString();
        graphics.drawCenteredString(font, discardLabel, discardCenterX, dy + discH + 5, 0xFFD9E6C8);
    }

    private List<float[]> computeSlotCoords(int count) {
        List<float[]> out = new ArrayList<>(count);
        if (count == 0) return out;

        int cardW = compactLayout ? 36 : 40;
        int cardH = compactLayout ? 52 : 58;
        int offsetDefX = 9;
        int offsetDefY = 11;

        int cols = count <= 3 ? count : (count == 4 ? 2 : 3);
        int rows = (count + cols - 1) / cols;
        int slotPitchX = cardW + offsetDefX + 10;
        int slotPitchY = cardH + offsetDefY + 6;

        int cy = centerY - 6;
        for (int i = 0; i < count; i++) {
            int row = i / cols;
            int col = i % cols;
            int rowCount = (row == rows - 1) ? (count - row * cols) : cols;

            int rowWidth = rowCount * slotPitchX - 10;
            int sx = centerX - rowWidth / 2 + col * slotPitchX;
            int sy = cy - (rows * slotPitchY - 6) / 2 + row * slotPitchY;
            out.add(new float[]{sx + cardW * 0.5F, sy + cardH * 0.5F});
        }
        return out;
    }

    private void drawCenterPlayfield(GuiGraphics graphics, ClientGameSnapshot snap, int mouseX, int mouseY, long nowNs) {
        slotHitBoxes.clear();
        lastSlotPos.clear();
        List<ClientGameSnapshot.TableSlotView> slots = snap.tableSlots();
        if (slots.isEmpty()) {
            return;
        }

        int cardW = compactLayout ? 36 : 40;
        int cardH = compactLayout ? 52 : 58;
        int offsetDefX = 9;
        int offsetDefY = 11;

        List<float[]> centers = computeSlotCoords(slots.size());
        lastSlotPos.addAll(centers);

        boolean holdingCardToDefend = selectedCardId >= 0
                && snap.phase() == GamePhase.DEFENDING
                && Objects.equals(snap.viewerUuid(), snap.defenderUuid());

        boolean bluffFlashActive = nowNs < bluffCaughtUntilNs;

        for (int i = 0; i < slots.size(); i++) {
            float[] c = centers.get(i);
            int sx = Math.round(c[0] - cardW * 0.5F);
            int sy = Math.round(c[1] - cardH * 0.5F);
            ClientGameSnapshot.TableSlotView slot = slots.get(i);

            if (holdingCardToDefend && !slot.isDefended()) {
                boolean hovered = mouseX >= sx - 2 && mouseX < sx + cardW + 2 && mouseY >= sy - 2 && mouseY < sy + cardH + 2;
                if (hovered) {
                    CardRenderer.drawBorder(graphics, sx, sy, cardW, cardH, 1, 0xBBF2E6C8);
                }
            }

            if (!isSlotAttackInFlight(i)) {
                CardRenderer.drawCard(graphics, slot.attackCard(), sx, sy, cardW, cardH);
            }

            if (slot.defenseCard() != null && !isSlotDefenseInFlight(i)) {
                CardRenderer.drawCard(graphics, slot.defenseCard(), sx + offsetDefX, sy + offsetDefY, cardW, cardH);
            }

            if (bluffFlashActive && i == bluffCaughtSlot) {
                float p = 0.5F + 0.5F * (float) Math.sin(nowNs / 90_000_000.0);
                int fillAlpha = Math.round(70 + 60 * p);
                graphics.fill(sx - 2, sy - 2, sx + cardW + 2, sy + cardH + 2, (fillAlpha << 24) | 0xFF2222);
                int borderCol = pulseColor(0xFFFF2222, 0xFFFF9999, p);
                CardRenderer.drawBorder(graphics, sx - 1, sy - 1, cardW + 2, cardH + 2, 3, borderCol);
            }

            int hitW = slot.isDefended() ? (cardW + offsetDefX + 4) : (cardW + 4);
            int hitH = slot.isDefended() ? (cardH + offsetDefY + 4) : (cardH + 4);
            slotHitBoxes.add(new SlotHitBox(sx - 2, sy - 2, hitW, hitH, i, slot.isDefended()));
        }
    }

    private Map<Integer, float[]> computeHandCardCoords(ClientGameSnapshot snap) {
        Map<Integer, float[]> map = new HashMap<>();
        List<Card> hand = snap.myHand();
        if (hand.isEmpty()) return map;

        int cardW = compactLayout ? 40 : 44;
        int cardH = compactLayout ? 58 : 64;
        int count = hand.size();
        int maxFanWidth = Math.max(120, Math.min(Math.round(radiusX * 1.55F), 340));
        int spacing = count <= 1 ? 0 : Math.min(cardW + 4, Math.max(13, (maxFanWidth - cardW) / (count - 1)));

        int totalW = cardW + (count - 1) * spacing;
        int startX = centerX - totalW / 2;
        int baseY = centerY + radiusY - cardH - 6;

        for (int i = 0; i < count; i++) {
            int cx = startX + i * spacing;
            int cy = baseY + Math.round(computeArchY(i, count));
            map.put(hand.get(i).getId(), new float[]{cx + cardW * 0.5F, cy + cardH * 0.5F});
        }
        return map;
    }

    private void drawPlayerHand(GuiGraphics graphics, Font font, ClientGameSnapshot snap,
                                int mouseX, int mouseY, long nowNs) {
        handHitBoxes.clear();

        if (snap.phase().isInMatch() && !snap.spectator()) {
            drawMyRoleBanner(graphics, font, snap, nowNs);
        }

        List<Card> hand = snap.myHand();
        if (hand.isEmpty()) {
            return;
        }

        int cardW = compactLayout ? 40 : 44;
        int cardH = compactLayout ? 58 : 64;
        int count = hand.size();
        int maxFanWidth = Math.max(120, Math.min(Math.round(radiusX * 1.55F), 340));
        int spacing = count <= 1 ? 0 : Math.min(cardW + 4, Math.max(13, (maxFanWidth - cardW) / (count - 1)));

        int totalW = cardW + (count - 1) * spacing;
        int startX = centerX - totalW / 2;
        int baseY = centerY + radiusY - cardH - 6;

        int hoveredIdx = -1;
        for (int i = count - 1; i >= 0; i--) {
            int cx = startX + i * spacing;
            float archOffset = computeArchY(i, count);
            int cardId = hand.get(i).getId();
            int lift = Math.round(handHoverLift[cardId]);
            int cy = baseY + Math.round(archOffset) - lift;
            if (mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH) {
                hoveredIdx = i;
                break;
            }
        }

        for (int i = 0; i < count; i++) {
            Card card = hand.get(i);
            int cardId = card.getId();
            boolean isSelected = (cardId == selectedCardId);
            boolean isHovered = (i == hoveredIdx);

            float targetLift = isSelected ? 16.0F : (isHovered ? 10.0F : 0.0F);
            handHoverLift[cardId] = Mth.lerp(0.28F, handHoverLift[cardId], targetLift);

            int cx = startX + i * spacing;
            int cy = baseY + Math.round(computeArchY(i, count)) - Math.round(handHoverLift[cardId]);

            lastHandCardPos.put(cardId, new float[]{cx + cardW * 0.5F, cy + cardH * 0.5F});

            if (!isHandCardInFlight(cardId)) {
                CardRenderer.drawCard(graphics, card, cx, cy, cardW, cardH, 1.0F);
                if (isSelected) {
                    CardRenderer.drawBorder(graphics, cx, cy, cardW, cardH, 2, 0xFFF2E6C8);
                }
            }

            handHitBoxes.add(new CardHitBox(cx, cy, cardW, cardH, card));
        }
    }

    private void drawMyRoleBanner(GuiGraphics graphics, Font font, ClientGameSnapshot snap, long nowNs) {
        String text = null;
        int bg = 0;
        int border = 0;
        int fg = 0xFFFFFFFF;

        boolean isMeDrawer = snap.phase() == GamePhase.DRAWING && Objects.equals(snap.currentDrawerUuid(), snap.viewerUuid());
        boolean isMeDefender = snap.phase() != GamePhase.DRAWING && Objects.equals(snap.defenderUuid(), snap.viewerUuid());
        boolean isMeMainAttacker = snap.phase() != GamePhase.DRAWING && Objects.equals(snap.mainAttackerUuid(), snap.viewerUuid());

        float pulse = 0.55F + 0.45F * (float) Math.sin(nowNs / 220_000_000.0);

        if (isMeDrawer) {
            text = Component.translatable("gui.durakmod.my_role.drawing").getString();
            bg = COL_DRAW_BG;
            border = pulseColor(COL_DRAW_BRIGHT, 0xFFB8FFD0, pulse);
            fg = 0xFF9EFFB8;
        } else if (isMeDefender) {
            text = Component.translatable("gui.durakmod.my_role.defender").getString();
            bg = COL_DEFEND_BG;
            border = pulseColor(COL_DEFEND_BRIGHT, 0xFFAEEBFF, pulse);
            fg = 0xFFA0EAFF;
        } else if (isMeMainAttacker) {
            text = Component.translatable("gui.durakmod.my_role.attacker").getString();
            bg = COL_ATTACK_BG;
            border = pulseColor(COL_ATTACK_BRIGHT, 0xFFFFE082, pulse);
            fg = 0xFFFFDA8A;
        }

        if (text != null) {
            int cardH = compactLayout ? 58 : 64;
            int pillY = centerY + radiusY - cardH - 25;
            int pw = font.width(text) + 16;
            int px = centerX - pw / 2;
            graphics.fill(px, pillY, px + pw, pillY + 14, bg);
            CardRenderer.drawBorder(graphics, px, pillY, pw, 14, 1, border);
            graphics.drawCenteredString(font, text, centerX, pillY + 3, fg);
        }
    }

    // ---- Emote Picker & Floating Pop-in / Fade-out Emotes ----

    private void drawEmotePicker(GuiGraphics graphics, int mouseX, int mouseY) {
        int px = emotePickerX;
        int py = emotePickerY;

        graphics.fill(px + 2, py + 3, px + EMOTE_PANEL_W + 2, py + EMOTE_PANEL_H + 3, 0x66000000);
        graphics.fill(px, py, px + EMOTE_PANEL_W, py + EMOTE_PANEL_H, WOOD_DARK);
        CardRenderer.drawBorder(graphics, px, py, EMOTE_PANEL_W, EMOTE_PANEL_H, 1, GOLD_TRIM);
        graphics.fill(px + 2, py + 2, px + EMOTE_PANEL_W - 2, py + EMOTE_PANEL_H - 2, 0xEE102E1B);

        int gridLeft = px + 4 + EMOTE_PAD;
        int gridTop = py + 4 + EMOTE_PAD;

        for (int id = 0; id < CardRenderer.EMOTE_COUNT; id++) {
            int col = id % EMOTE_COLS;
            int row = id / EMOTE_COLS;
            int cx = gridLeft + col * EMOTE_CELL_SIZE;
            int cy = gridTop + row * EMOTE_CELL_SIZE;
            boolean hovered = mouseX >= cx && mouseX < cx + EMOTE_CELL_SIZE && mouseY >= cy && mouseY < cy + EMOTE_CELL_SIZE;
            if (hovered) {
                graphics.fill(cx + 1, cy + 1, cx + EMOTE_CELL_SIZE - 1, cy + EMOTE_CELL_SIZE - 1, 0x66CFA24A);
            }
            CardRenderer.drawEmote(graphics, id, cx + EMOTE_CELL_SIZE * 0.5F, cy + EMOTE_CELL_SIZE * 0.5F,
                    24, hovered ? 1.12F : 1.0F, 0.0F, 1.0F);
        }
    }

    private void pruneFinishedEmotes(long nowNs) {
        activeEmotes.removeIf(e -> nowNs - e.startNs() >= EMOTE_DURATION_NS);
    }

    private void renderActiveEmotes(GuiGraphics graphics, ClientGameSnapshot snap, long nowNs) {
        for (ActiveEmote e : activeEmotes) {
            long elapsedNs = nowNs - e.startNs();
            if (elapsedNs < 0 || elapsedNs >= EMOTE_DURATION_NS) {
                continue;
            }
            float t = elapsedNs / 1_000_000_000.0F; // seconds 0..2.8

            float alpha;
            float scale;
            float driftY;
            float swayDeg;

            if (t < 0.25F) {
                // Pop-in elastic 0.35 -> 1.12 -> 1.0
                float u = t / 0.25F;
                alpha = Mth.clamp(u * 1.4F, 0.0F, 1.0F);
                scale = u < 0.65F
                        ? Mth.lerp(u / 0.65F, 0.35F, 1.12F)
                        : Mth.lerp((u - 0.65F) / 0.35F, 1.12F, 1.0F);
                driftY = Mth.lerp(u, 6.0F, 0.0F);
                swayDeg = (float) Math.sin(u * Math.PI) * 5.0F;
            } else if (t < 2.0F) {
                // Gentle float & soft sway
                float u = (t - 0.25F) / 1.75F;
                alpha = 1.0F;
                scale = 1.0F;
                driftY = -10.0F * u;
                swayDeg = (float) Math.sin(u * Math.PI * 3.0) * 4.0F;
            } else {
                // Smooth fade-out
                float u = (t - 2.0F) / 0.8F;
                alpha = 1.0F - u * u;
                scale = Mth.lerp(u, 1.0F, 0.90F);
                driftY = Mth.lerp(u, -10.0F, -18.0F);
                swayDeg = (float) Math.sin(u * Math.PI * 2.0) * 2.5F;
            }

            float[] anchor;
            if (Objects.equals(e.senderUuid(), snap.viewerUuid())) {
                int cardH = compactLayout ? 58 : 64;
                anchor = new float[]{centerX, centerY + radiusY - cardH - 46};
            } else {
                float[] seat = lastSeatPos.get(e.senderUuid());
                if (seat != null) {
                    anchor = new float[]{seat[0], seat[1] - 28.0F};
                } else {
                    anchor = new float[]{centerX, centerY - 24.0F};
                }
            }

            float drawX = Mth.clamp(anchor[0], 30.0F, screenW - 30.0F);
            float drawY = Mth.clamp(anchor[1] + driftY, 30.0F, screenH - 30.0F);
            CardRenderer.drawEmote(graphics, e.emoteId(), drawX, drawY, 48, scale, swayDeg, alpha);
        }
    }

    // ---- Card Flight Rendering ----

    private void pruneFinishedFlights(long nowNs) {
        Iterator<CardFlight> it = activeFlights.iterator();
        while (it.hasNext()) {
            CardFlight f = it.next();
            if (nowNs >= f.startNs + f.durationNs) {
                it.remove();
            }
        }
    }

    private void renderActiveFlights(GuiGraphics graphics, long nowNs) {
        for (CardFlight f : activeFlights) {
            if (nowNs < f.startNs) {
                continue;
            }
            if (f.dealSoundPending) {
                f.dealSoundPending = false;
                playSfx(ModSounds.CARD_DRAW.get(), 1.05F + (float) Math.random() * 0.14F, 0.45F);
            }
            float rawT = Mth.clamp((float) (nowNs - f.startNs) / (float) f.durationNs, 0.0F, 1.0F);
            float eased = 1.0F - (1.0F - rawT) * (1.0F - rawT) * (1.0F - rawT);
            float arcLift = (float) Math.sin(rawT * Math.PI) * 14.0F;

            float x = Mth.lerp(eased, f.startX, f.endX);
            float y = Mth.lerp(eased, f.startY, f.endY) - arcLift;
            float rot = Mth.lerp(eased, f.startRot, f.endRot);
            float scale = 1.0F + 0.08F * (float) Math.sin(rawT * Math.PI);

            if (f.card != null) {
                CardRenderer.drawCardRotated(graphics, f.card, x, y, f.cardW, f.cardH, rot, scale);
            } else {
                CardRenderer.drawCardBackRotated(graphics, x, y, f.cardW, f.cardH, rot, scale);
            }
        }
    }

    private boolean isHandCardInFlight(int cardId) {
        for (CardFlight f : activeFlights) {
            if (f.hideHandCardId == cardId) return true;
        }
        return false;
    }

    private boolean isSlotAttackInFlight(int slotIdx) {
        for (CardFlight f : activeFlights) {
            if (f.hideSlotAttackIdx == slotIdx) return true;
        }
        return false;
    }

    private boolean isSlotDefenseInFlight(int slotIdx) {
        for (CardFlight f : activeFlights) {
            if (f.hideSlotDefenseIdx == slotIdx) return true;
        }
        return false;
    }

    private float computeArchY(int index, int count) {
        if (count <= 2) {
            return 0.0F;
        }
        float norm = ((float) index / (count - 1)) * 2.0F - 1.0F;
        return norm * norm * 6.0F;
    }

    private void drawPausedOverlay(GuiGraphics graphics, Font font, ClientGameSnapshot snap) {
        int pw = 250;
        int ph = 98;
        int px = centerX - pw / 2;
        int py = centerY - ph / 2;

        graphics.fill(px, py, px + pw, py + ph, 0xEE0B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, GOLD_TRIM);

        graphics.drawCenteredString(font, Component.translatable("gui.durakmod.pause.title"),
                centerX, py + 10, 0xFFFFE599);
        graphics.drawCenteredString(font,
                Component.translatable("gui.durakmod.pause.leaver", snap.pausedLeaverName()),
                centerX, py + 26, 0xFFFFFFFF);
        graphics.drawCenteredString(font,
                Component.translatable("gui.durakmod.pause.votes", snap.replaceVotesHave(), snap.replaceVotesNeeded()),
                centerX, py + 40, 0xFF9EFFB8);
    }

    private void drawFinishedOverlay(GuiGraphics graphics, Font font, ClientGameSnapshot snap) {
        int pw = 286;
        int ph = snap.lastMatchEpoletsAwarded() ? 66 : 56;
        int px = centerX - pw / 2;
        int py = Math.max(centerY + 40 - (ph - 24), screenH - ph - 6);

        graphics.fill(px, py, px + pw, py + ph, 0xEC0B2214);
        CardRenderer.drawBorder(graphics, px, py, pw, ph, 2, GOLD_TRIM);

        Component resultLine;
        if (snap.draw()) {
            resultLine = Component.translatable("gui.durakmod.finished.draw");
        } else {
            resultLine = Component.translatable("gui.durakmod.finished.loser", findPlayerName(snap, snap.loserUuid()));
        }
        graphics.drawCenteredString(font, resultLine, centerX, py + 6, snap.draw() ? 0xFF99EEFF : 0xFFFF8080);

        if (snap.lastMatchEpoletsAwarded()) {
            EpoletRank awarded = EpoletRank.fromLevel(snap.lastMatchEpoletsLevel());
            Component epLine = Component.translatable("gui.durakmod.finished.epolets",
                    Component.translatable(awarded.getTranslationKey()));
            graphics.drawCenteredString(font, epLine, centerX, py + 18, 0xFFFFE599);
        }
    }

    // ---- Input Handling ----

    public boolean mouseClicked(@Nullable ClientGameSnapshot snap, double mouseX, double mouseY, int button) {
        if (button != 0 || snap == null || snap.spectator()) {
            return false;
        }

        // 1. Emote picker popup intercepts clicks first when open
        if (emotePickerOpen) {
            int gridLeft = emotePickerX + 4 + EMOTE_PAD;
            int gridTop = emotePickerY + 4 + EMOTE_PAD;
            for (int id = 0; id < CardRenderer.EMOTE_COUNT; id++) {
                int col = id % EMOTE_COLS;
                int row = id / EMOTE_COLS;
                int cx = gridLeft + col * EMOTE_CELL_SIZE;
                int cy = gridTop + row * EMOTE_CELL_SIZE;
                if (mouseX >= cx && mouseX < cx + EMOTE_CELL_SIZE && mouseY >= cy && mouseY < cy + EMOTE_CELL_SIZE) {
                    dispatcher.onCardAction(DurakActionPayload.ActionType.SEND_EMOTE, id);
                    emotePickerOpen = false;
                    return true;
                }
            }
            emotePickerOpen = false;
            return true;
        }

        if (!snap.phase().isInMatch() || snap.phase() == GamePhase.PAUSED) {
            return false;
        }

        if (snap.canDrawFromDeck() && deckHitBox != null && deckHitBox.contains(mouseX, mouseY)) {
            dispatcher.onSimpleAction(DurakActionPayload.ActionType.DRAW_CARD);
            return true;
        }

        if (snap.phase() == GamePhase.DRAWING) {
            return false;
        }

        for (int i = handHitBoxes.size() - 1; i >= 0; i--) {
            CardHitBox hb = handHitBoxes.get(i);
            if (hb.contains(mouseX, mouseY)) {
                handleHandCardClick(snap, hb.card());
                return true;
            }
        }

        // Defended slot LMB click by the main attacker checks for a bluff ("Ложное покрытие")
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());
        boolean isMainAttacker = Objects.equals(snap.viewerUuid(), snap.mainAttackerUuid());
        if (isMainAttacker) {
            for (SlotHitBox sb : slotHitBoxes) {
                if (sb.defended() && sb.contains(mouseX, mouseY)) {
                    dispatcher.onInspectBluff(sb.slotIndex());
                    return true;
                }
            }
        }

        if (selectedCardId >= 0 && snap.phase() == GamePhase.DEFENDING && isDefender) {
            for (SlotHitBox sb : slotHitBoxes) {
                if (!sb.defended() && sb.contains(mouseX, mouseY)) {
                    dispatcher.onDefendAction(selectedCardId, sb.slotIndex());
                    selectedCardId = -1;
                    updateButtonStates(snap);
                    return true;
                }
            }
        }

        if (selectedCardId != -1) {
            selectedCardId = -1;
            updateButtonStates(snap);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(@Nullable ClientGameSnapshot snap, double mouseX, double mouseY, int button) {
        if (button != 0 || snap == null || snap.spectator()) {
            return false;
        }
        if (selectedCardId >= 0 && snap.phase() == GamePhase.DEFENDING
                && Objects.equals(snap.viewerUuid(), snap.defenderUuid())) {
            for (SlotHitBox sb : slotHitBoxes) {
                if (!sb.defended() && sb.contains(mouseX, mouseY)) {
                    dispatcher.onDefendAction(selectedCardId, sb.slotIndex());
                    selectedCardId = -1;
                    updateButtonStates(snap);
                    return true;
                }
            }
        }
        return false;
    }

    private void playSfx(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private void handleHandCardClick(ClientGameSnapshot snap, Card card) {
        int cardId = card.getId();
        boolean isDefender = Objects.equals(snap.viewerUuid(), snap.defenderUuid());

        if (snap.phase() == GamePhase.DEFENDING && isDefender) {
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
                    dispatcher.onDefendAction(cardId, singleUndefendedIdx);
                }
                selectedCardId = -1;
            } else {
                selectedCardId = cardId;
                playSfx(ModSounds.CARD_SELECT.get(), 1.0F, 0.75F);
            }
            updateButtonStates(snap);
            return;
        }

        if (!isDefender && (snap.phase() == GamePhase.ATTACKING
                || snap.phase() == GamePhase.DEFENDING
                || snap.phase() == GamePhase.TAKING_THROW_IN)) {
            dispatcher.onCardAction(DurakActionPayload.ActionType.ATTACK, cardId);
            selectedCardId = -1;
        }
    }
}
