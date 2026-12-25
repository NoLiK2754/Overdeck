package com.durakmod.client;

import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.registry.ModSounds;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * Manages the 4x4 emote picker popup and floating pop-in / fade-out sticker animations.
 */
final class TableEmoteController {
    static final int EMOTE_COLS = 4;
    static final int EMOTE_ROWS = 4;
    static final int EMOTE_CELL_SIZE = 28;
    static final int EMOTE_PAD = 4;
    static final int EMOTE_PANEL_W = EMOTE_COLS * EMOTE_CELL_SIZE + EMOTE_PAD * 2 + 8;
    static final int EMOTE_PANEL_H = EMOTE_ROWS * EMOTE_CELL_SIZE + EMOTE_PAD * 2 + 8;
    static final long EMOTE_DURATION_NS = 2_800_000_000L;

    private record ActiveEmote(UUID senderUuid, int emoteId, long startNs) {
    }

    private boolean pickerOpen = false;
    private final List<ActiveEmote> activeEmotes = new ArrayList<>();

    boolean isPickerOpen() {
        return pickerOpen;
    }

    void togglePicker() {
        pickerOpen = !pickerOpen;
    }

    void closePicker() {
        pickerOpen = false;
    }

    void onEmoteReceived(UUID senderUuid, int emoteId, TableAnimationController animController) {
        if (emoteId < 0 || emoteId >= CardRenderer.EMOTE_COUNT) {
            return;
        }
        activeEmotes.removeIf(e -> e.senderUuid().equals(senderUuid));
        activeEmotes.add(new ActiveEmote(senderUuid, emoteId, System.nanoTime()));
        animController.playSfx(ModSounds.CARD_SELECT.get(), 1.25F, 0.50F);
    }

    void pruneFinished(long nowNs) {
        activeEmotes.removeIf(e -> nowNs - e.startNs() >= EMOTE_DURATION_NS);
    }

    boolean handlePickerClick(double mouseX, double mouseY, TableLayout layout, IntConsumer onSelect) {
        if (!pickerOpen) {
            return false;
        }
        int gridLeft = layout.emotePickerX + 4 + EMOTE_PAD;
        int gridTop = layout.emotePickerY + 4 + EMOTE_PAD;
        for (int id = 0; id < CardRenderer.EMOTE_COUNT; id++) {
            int col = id % EMOTE_COLS;
            int row = id / EMOTE_COLS;
            int cx = gridLeft + col * EMOTE_CELL_SIZE;
            int cy = gridTop + row * EMOTE_CELL_SIZE;
            if (mouseX >= cx && mouseX < cx + EMOTE_CELL_SIZE && mouseY >= cy && mouseY < cy + EMOTE_CELL_SIZE) {
                onSelect.accept(id);
                pickerOpen = false;
                return true;
            }
        }
        pickerOpen = false;
        return true;
    }

    void drawPicker(GuiGraphics graphics, TableLayout layout, int mouseX, int mouseY) {
        int px = layout.emotePickerX;
        int py = layout.emotePickerY;

        graphics.fill(px + 2, py + 3, px + EMOTE_PANEL_W + 2, py + EMOTE_PANEL_H + 3, 0x66000000);
        graphics.fill(px, py, px + EMOTE_PANEL_W, py + EMOTE_PANEL_H, TableLayout.WOOD_DARK);
        CardRenderer.drawBorder(graphics, px, py, EMOTE_PANEL_W, EMOTE_PANEL_H, 1, TableLayout.GOLD_TRIM);
        graphics.fill(px + 2, py + 2, px + EMOTE_PANEL_W - 2, py + EMOTE_PANEL_H - 2, 0xEE102E1B);

        int gridLeft = px + 4 + EMOTE_PAD;
        int gridTop = py + 4 + EMOTE_PAD;

        for (int id = 0; id < CardRenderer.EMOTE_COUNT; id++) {
            int col = id % EMOTE_COLS;
            int row = id / EMOTE_COLS;
            int cx = gridLeft + col * EMOTE_CELL_SIZE;
            int cy = gridTop + row * EMOTE_CELL_SIZE;
            boolean hovered = mouseX >= cx && mouseX < cx + EMOTE_CELL_SIZE
                    && mouseY >= cy && mouseY < cy + EMOTE_CELL_SIZE;
            if (hovered) {
                graphics.fill(cx + 1, cy + 1, cx + EMOTE_CELL_SIZE - 1, cy + EMOTE_CELL_SIZE - 1, 0x66CFA24A);
            }
            CardRenderer.drawEmote(graphics, id, cx + EMOTE_CELL_SIZE * 0.5F, cy + EMOTE_CELL_SIZE * 0.5F,
                    24, hovered ? 1.12F : 1.0F, 0.0F, 1.0F);
        }
    }

    void renderActiveEmotes(GuiGraphics graphics,
                            ClientGameSnapshot snap,
                            TableLayout layout,
                            Map<UUID, float[]> lastSeatPos,
                            long nowNs) {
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
                float u = t / 0.25F;
                alpha = Mth.clamp(u * 1.4F, 0.0F, 1.0F);
                scale = u < 0.65F
                        ? Mth.lerp(u / 0.65F, 0.35F, 1.12F)
                        : Mth.lerp((u - 0.65F) / 0.35F, 1.12F, 1.0F);
                driftY = Mth.lerp(u, 6.0F, 0.0F);
                swayDeg = (float) Math.sin(u * Math.PI) * 5.0F;
            } else if (t < 2.0F) {
                float u = (t - 0.25F) / 1.75F;
                alpha = 1.0F;
                scale = 1.0F;
                driftY = -10.0F * u;
                swayDeg = (float) Math.sin(u * Math.PI * 3.0) * 4.0F;
            } else {
                float u = (t - 2.0F) / 0.8F;
                alpha = 1.0F - u * u;
                scale = Mth.lerp(u, 1.0F, 0.90F);
                driftY = Mth.lerp(u, -10.0F, -18.0F);
                swayDeg = (float) Math.sin(u * Math.PI * 2.0) * 2.5F;
            }

            float[] anchor;
            if (Objects.equals(e.senderUuid(), snap.viewerUuid())) {
                int cardH = layout.compactLayout ? 58 : 64;
                anchor = new float[]{layout.centerX, layout.centerY + layout.radiusY - cardH - 46};
            } else {
                float[] seat = lastSeatPos.get(e.senderUuid());
                if (seat != null) {
                    anchor = new float[]{seat[0], seat[1] - 28.0F};
                } else {
                    anchor = new float[]{layout.centerX, layout.centerY - 24.0F};
                }
            }

            float drawX = Mth.clamp(anchor[0], 30.0F, layout.screenW - 30.0F);
            float drawY = Mth.clamp(anchor[1] + driftY, 30.0F, layout.screenH - 30.0F);
            CardRenderer.drawEmote(graphics, e.emoteId(), drawX, drawY, 48, scale, swayDeg, alpha);
        }
    }
}
