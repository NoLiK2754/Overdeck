package com.durakmod.client;

import com.durakmod.game.Card;
import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.GamePhase;
import com.durakmod.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Manages card flight animations, snapshot-diff SFX triggers, and bluff-caught red slot flash.
 */
final class TableAnimationController {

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

    private final List<CardFlight> activeFlights = new ArrayList<>();
    private int bluffCaughtSlot = -1;
    private long bluffCaughtUntilNs = 0L;

    void triggerBluffCaught(int slotIndex) {
        this.bluffCaughtSlot = slotIndex;
        this.bluffCaughtUntilNs = System.nanoTime() + 1_800_000_000L;
        playSfx(ModSounds.BLUFF_CAUGHT.get(), 1.0F, 0.38F);
    }

    boolean isBluffFlashActive(long nowNs) {
        return nowNs < bluffCaughtUntilNs;
    }

    int getBluffCaughtSlot() {
        return bluffCaughtSlot;
    }

    void onSnapshotUpdated(ClientGameSnapshot prev,
                           ClientGameSnapshot next,
                           TableLayout layout,
                           Map<Integer, float[]> lastHandCardPos,
                           Map<UUID, float[]> lastSeatPos,
                           List<float[]> lastSlotPos) {
        long now = System.nanoTime();
        int cardW = layout.compactLayout ? 36 : 40;
        int cardH = layout.compactLayout ? 52 : 58;
        int handW = layout.compactLayout ? 40 : 44;
        int handH = layout.compactLayout ? 58 : 64;

        // 1. Fresh match deal
        if (!prev.phase().isInMatch() && next.phase() == GamePhase.ATTACKING) {
            activeFlights.clear();
            playSfx(ModSounds.CARD_SHUFFLE.get(), 1.0F, 0.9F);

            Map<UUID, float[]> targetSeats = layout.computeAllSeatCoords(next);
            Map<Integer, float[]> targetHand = layout.computeHandCardCoords(next);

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
                        float[] dst = targetHand.getOrDefault(c.getId(),
                                new float[]{layout.centerX, layout.centerY + layout.radiusY - 40});
                        activeFlights.add(new CardFlight(
                                c, layout.deckCenterX, layout.deckCenterY, dst[0], dst[1],
                                -18.0F, 0.0F, handW, handH,
                                now + delayNs, 240_000_000L,
                                c.getId(), -1, -1, true));
                    } else if (!p.uuid().equals(next.viewerUuid())) {
                        float[] dst = targetSeats.getOrDefault(p.uuid(),
                                new float[]{layout.centerX, layout.centerY - layout.radiusY + 34});
                        activeFlights.add(new CardFlight(
                                null, layout.deckCenterX, layout.deckCenterY, dst[0], dst[1],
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
                dstX = layout.discardCenterX;
                dstY = layout.discardTopY + layout.discardCardH * 0.5F;
            } else {
                UUID defId = prev.defenderUuid();
                if (Objects.equals(defId, next.viewerUuid())) {
                    dstX = layout.centerX;
                    dstY = layout.centerY + layout.radiusY - 36;
                } else {
                    float[] pos = lastSeatPos.getOrDefault(defId,
                            new float[]{layout.centerX, layout.centerY - layout.radiusY + 36});
                    dstX = pos[0];
                    dstY = pos[1];
                }
            }

            for (int i = 0; i < prev.tableSlots().size(); i++) {
                ClientGameSnapshot.TableSlotView slot = prev.tableSlots().get(i);
                float[] sp = i < lastSlotPos.size() ? lastSlotPos.get(i) : new float[]{layout.centerX, layout.centerY};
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
        List<float[]> nextSlotsPos = layout.computeSlotCoords(next.tableSlots().size());
        if (next.tableSlots().size() > prev.tableSlots().size()) {
            playSfx(ModSounds.CARD_PLAY.get(), 0.96F + (float) Math.random() * 0.08F, 0.88F);
            Set<Integer> prevHandIds = new HashSet<>();
            for (Card c : prev.myHand()) prevHandIds.add(c.getId());
            Set<Integer> nextHandIds = new HashSet<>();
            for (Card c : next.myHand()) nextHandIds.add(c.getId());

            for (int i = prev.tableSlots().size(); i < next.tableSlots().size(); i++) {
                Card played = next.tableSlots().get(i).attackCard();
                float[] origin = resolveOriginForPlayedCard(
                        played, prevHandIds, nextHandIds, prev, next, layout, lastHandCardPos, lastSeatPos, false);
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

                float[] origin = resolveOriginForPlayedCard(
                        defCard, prevHandIds, nextHandIds, prev, next, layout, lastHandCardPos, lastSeatPos, true);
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
            Map<Integer, float[]> nextHandCoords = layout.computeHandCardCoords(next);
            boolean viewerDrew = false;
            for (Card c : next.myHand()) {
                if (!prevMyIds.contains(c.getId())) {
                    viewerDrew = true;
                    float[] dst = nextHandCoords.getOrDefault(c.getId(),
                            new float[]{layout.centerX, layout.centerY + layout.radiusY - 40});
                    activeFlights.add(new CardFlight(
                            c, layout.deckCenterX, layout.deckCenterY, dst[0], dst[1],
                            -18.0F, 0.0F, handW, handH,
                            now, 230_000_000L,
                            c.getId(), -1, -1, false));
                }
            }

            if (!viewerDrew) {
                UUID drawerId = prev.currentDrawerUuid();
                float[] dst = lastSeatPos.getOrDefault(drawerId,
                        new float[]{layout.centerX, layout.centerY - layout.radiusY + 34});
                activeFlights.add(new CardFlight(
                        null, layout.deckCenterX, layout.deckCenterY, dst[0], dst[1],
                        -16.0F, 8.0F, 24, 34,
                        now, 210_000_000L,
                        -1, -1, -1, false));
            }
        }
    }

    private float[] resolveOriginForPlayedCard(Card card,
                                               Set<Integer> prevHandIds,
                                               Set<Integer> nextHandIds,
                                               ClientGameSnapshot prev,
                                               ClientGameSnapshot next,
                                               TableLayout layout,
                                               Map<Integer, float[]> lastHandCardPos,
                                               Map<UUID, float[]> lastSeatPos,
                                               boolean isDefense) {
        if (prevHandIds.contains(card.getId()) && !nextHandIds.contains(card.getId())) {
            float[] known = lastHandCardPos.get(card.getId());
            if (known != null) {
                return known;
            }
            return new float[]{layout.centerX, layout.centerY + layout.radiusY - 40};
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
        return lastSeatPos.getOrDefault(fallback, new float[]{layout.centerX, layout.centerY - layout.radiusY + 36});
    }

    void pruneFinishedFlights(long nowNs) {
        Iterator<CardFlight> it = activeFlights.iterator();
        while (it.hasNext()) {
            CardFlight f = it.next();
            if (nowNs >= f.startNs + f.durationNs) {
                it.remove();
            }
        }
    }

    void renderActiveFlights(GuiGraphics graphics, long nowNs) {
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

    boolean isHandCardInFlight(int cardId) {
        for (CardFlight f : activeFlights) {
            if (f.hideHandCardId == cardId) return true;
        }
        return false;
    }

    boolean isSlotAttackInFlight(int slotIdx) {
        for (CardFlight f : activeFlights) {
            if (f.hideSlotAttackIdx == slotIdx) return true;
        }
        return false;
    }

    boolean isSlotDefenseInFlight(int slotIdx) {
        for (CardFlight f : activeFlights) {
            if (f.hideSlotDefenseIdx == slotIdx) return true;
        }
        return false;
    }

    void playSfx(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
