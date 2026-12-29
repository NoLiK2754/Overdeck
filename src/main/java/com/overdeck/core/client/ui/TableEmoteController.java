package com.overdeck.core.client.ui;

import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * Shared 4x4 emote picker popup and floating sticker animation controller for all table games.
 */
public final class TableEmoteController {
    private static final long EMOTE_DURATION_NS = 2_800_000_000L;

    private record ActiveEmote(UUID senderUuid, int emoteId, long startNs) {
    }

    private boolean pickerOpen = false;
    private final List<ActiveEmote> activeEmotes = new ArrayList<>();

    public boolean isPickerOpen() {
        return pickerOpen;
    }

    public void togglePicker() {
        pickerOpen = !pickerOpen;
    }

    public void closePicker() {
        pickerOpen = false;
    }

    public void onEmoteReceived(UUID senderUuid, int emoteId) {
        if (emoteId < 0 || emoteId >= CardRenderer.EMOTE_COUNT) {
            return;
        }
        activeEmotes.removeIf(e -> e.senderUuid().equals(senderUuid));
        activeEmotes.add(new ActiveEmote(senderUuid, emoteId, System.nanoTime()));
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.CARD_SELECT.get(), 1.25F, 0.50F));
    }

    public void pruneFinished(long nowNs) {
        activeEmotes.removeIf(e -> nowNs - e.startNs() >= EMOTE_DURATION_NS);
    }

    public boolean handlePickerClick(double mouseX, double mouseY, TableGeometry geo, IntConsumer onSelect) {
        if (!pickerOpen) {
            return false;
        }
        int gridLeft = geo.emotePickerX + 4 + TableGeometry.EMOTE_PAD;
        int gridTop = geo.emotePickerY + 4 + TableGeometry.EMOTE_PAD;
        for (int id = 0; id < CardRenderer.EMOTE_COUNT; id++) {
            int col = id % TableGeometry.EMOTE_COLS;
            int row = id / TableGeometry.EMOTE_COLS;
            int cx = gridLeft + col * TableGeometry.EMOTE_CELL_SIZE;
            int cy = gridTop + row * TableGeometry.EMOTE_CELL_SIZE;
            if (mouseX >= cx && mouseX < cx + TableGeometry.EMOTE_CELL_SIZE
                    && mouseY >= cy && mouseY < cy + TableGeometry.EMOTE_CELL_SIZE) {
                onSelect.accept(id);
                pickerOpen = false;
                return true;
            }
        }
        pickerOpen = false;
        return true;
    }

    public void drawPicker(GuiGraphics graphics, TableGeometry geo, int mouseX, int mouseY) {
        int px = geo.emotePickerX;
        int py = geo.emotePickerY;

        graphics.fill(px + 2, py + 3, px + TableGeometry.EMOTE_PANEL_W + 2, py + TableGeometry.EMOTE_PANEL_H + 3, 0x66000000);
        graphics.fill(px, py, px + TableGeometry.EMOTE_PANEL_W, py + TableGeometry.EMOTE_PANEL_H, TableGeometry.WOOD_DARK);
        CardRenderer.drawBorder(graphics, px, py, TableGeometry.EMOTE_PANEL_W, TableGeometry.EMOTE_PANEL_H, 1, TableGeometry.GOLD_TRIM);
        graphics.fill(px + 2, py + 2, px + TableGeometry.EMOTE_PANEL_W - 2, py + TableGeometry.EMOTE_PANEL_H - 2, 0xEE102E1B);

        int gridLeft = px + 4 + TableGeometry.EMOTE_PAD;
        int gridTop = py + 4 + TableGeometry.EMOTE_PAD;

        for (int id = 0; id < CardRenderer.EMOTE_COUNT; id++) {
            int col = id % TableGeometry.EMOTE_COLS;
            int row = id / TableGeometry.EMOTE_COLS;
            int cx = gridLeft + col * TableGeometry.EMOTE_CELL_SIZE;
            int cy = gridTop + row * TableGeometry.EMOTE_CELL_SIZE;
            boolean hovered = mouseX >= cx && mouseX < cx + TableGeometry.EMOTE_CELL_SIZE
                    && mouseY >= cy && mouseY < cy + TableGeometry.EMOTE_CELL_SIZE;
            if (hovered) {
                graphics.fill(cx + 1, cy + 1, cx + TableGeometry.EMOTE_CELL_SIZE - 1, cy + TableGeometry.EMOTE_CELL_SIZE - 1, 0x66CFA24A);
            }
            CardRenderer.drawEmote(graphics, id,
                    cx + TableGeometry.EMOTE_CELL_SIZE * 0.5F,
                    cy + TableGeometry.EMOTE_CELL_SIZE * 0.5F,
                    24, hovered ? 1.12F : 1.0F, 0.0F, 1.0F);
        }
    }

    public void renderActiveEmotes(GuiGraphics graphics,
                                   UUID viewerUuid,
                                   TableGeometry geo,
                                   Map<UUID, float[]> seatPositions,
                                   float[] viewerAnchor,
                                   long nowNs) {
        for (ActiveEmote e : activeEmotes) {
            long elapsedNs = nowNs - e.startNs();
            if (elapsedNs < 0 || elapsedNs >= EMOTE_DURATION_NS) {
                continue;
            }
            float t = elapsedNs / 1_000_000_000.0F;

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
            if (Objects.equals(e.senderUuid(), viewerUuid)) {
                anchor = viewerAnchor;
            } else {
                float[] seat = seatPositions.get(e.senderUuid());
                anchor = seat != null
                        ? new float[]{seat[0], seat[1] - 28.0F}
                        : new float[]{geo.centerX, geo.centerY - 24.0F};
            }

            float drawX = Mth.clamp(anchor[0], 30.0F, geo.screenW - 30.0F);
            float drawY = Mth.clamp(anchor[1] + driftY, 30.0F, geo.screenH - 30.0F);
            CardRenderer.drawEmote(graphics, e.emoteId(), drawX, drawY, 48, scale, swayDeg, alpha);
        }
    }
}
