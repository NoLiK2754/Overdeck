package com.overdeck.core.client.ui;

import com.overdeck.core.client.audio.RadioBackendState;
import com.overdeck.core.client.render.CardRenderer;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.media.RadioAudioBackend;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Shared retro-casino mahogany & brass visual chrome for Overdeck radio interfaces
 * ({@link TableMusicOverlay} and {@link com.overdeck.core.client.radio.StandaloneRadioScreen}).
 */
public final class RadioDeckChrome {
    public static final int CHASSIS_SHADOW = 0x99000000;
    public static final int CHASSIS_WOOD_OUTER = 0xF524140B;
    public static final int CHASSIS_BG_TOP = 0xF70E2919;
    public static final int CHASSIS_BG_BOTTOM = 0xF707170E;
    public static final int HEADER_BG = 0xFF1A0F08;
    public static final int DISPLAY_BG = 0xFF05110A;
    public static final int DISPLAY_BORDER = 0x99CFA24A;
    public static final int SECTION_BG = 0xAA071A10;
    public static final int SECTION_BORDER = 0x55CFA24A;

    private RadioDeckChrome() {
    }

    public static void drawChassis(GuiGraphics graphics, int x, int y, int w, int h) {
        // Drop shadow
        graphics.fill(x + 3, y + 4, x + w + 3, y + h + 4, CHASSIS_SHADOW);
        // Mahogany outer housing
        graphics.fill(x, y, x + w, y + h, CHASSIS_WOOD_OUTER);
        // Felt/emerald deck interior gradient
        graphics.fillGradient(x + 3, y + 3, x + w - 3, y + h - 3, CHASSIS_BG_TOP, CHASSIS_BG_BOTTOM);
        // Header wood strip
        graphics.fill(x + 3, y + 3, x + w - 3, y + 25, HEADER_BG);
        graphics.fill(x + 3, y + 25, x + w - 3, y + 26, TableGeometry.GOLD_TRIM);
        // Outer brass frame & subtle inner highlight
        CardRenderer.drawBorder(graphics, x, y, w, h, 2, TableGeometry.GOLD_TRIM);
        CardRenderer.drawBorder(graphics, x + 2, y + 2, w - 4, h - 4, 1, 0x44FFE599);

        // Decorative brass corner rivets
        int rivet = 0xFFFFE599;
        graphics.fill(x + 5, y + 5, x + 7, y + 7, rivet);
        graphics.fill(x + w - 7, y + 5, x + w - 5, y + 7, rivet);
        graphics.fill(x + 5, y + h - 7, x + 7, y + h - 5, rivet);
        graphics.fill(x + w - 7, y + h - 7, x + w - 5, y + h - 5, rivet);
    }

    public static void drawHeader(GuiGraphics graphics,
                                  Font font,
                                  int x,
                                  int y,
                                  int w,
                                  Component title,
                                  String activeEngineId,
                                  boolean closeHovered,
                                  TableGeometry.RectHitBox closeBox) {
        // Title on left
        graphics.drawString(font, title, x + 12, y + 10, 0xFFFFE599, true);

        // Engine status pill to the left of the close button
        String pillText;
        int pillBg;
        int pillBorder;
        int pillColor;
        RadioAudioBackend serverMode = RadioBackendState.getActiveBackend();
        if ("builtin".equals(activeEngineId)) {
            pillText = "♪ " + Component.translatable("gui.overdeck.radio.backend.badge_builtin").getString();
            pillBg = 0xCC2C2312;
            pillBorder = 0xBBCFA24A;
            pillColor = 0xFFFFE599;
        } else if (!RadioBackendState.isActiveBackendAvailable()) {
            pillText = "⚠ " + Component.translatable(serverMode.translationKey()).getString();
            pillBg = 0xCC3A1B14;
            pillBorder = 0xBBFF8866;
            pillColor = 0xFFFFB27A;
        } else if ("watermedia".equals(activeEngineId) || serverMode == RadioAudioBackend.WATERMEDIA) {
            pillText = "● WATERMeDIA";
            pillBg = 0xCC102838;
            pillBorder = 0xBB56B4E9;
            pillColor = 0xFF9EE0FF;
        } else {
            pillText = "● LavaPlayer";
            pillBg = 0xCC113320;
            pillBorder = 0xBB4BE880;
            pillColor = 0xFF8CFFAE;
        }

        int pillW = font.width(pillText) + 10;
        int pillH = 13;
        int pillX = closeBox.x() - pillW - 6;
        int pillY = y + 7;
        graphics.fill(pillX, pillY, pillX + pillW, pillY + pillH, pillBg);
        CardRenderer.drawBorder(graphics, pillX, pillY, pillW, pillH, 1, pillBorder);
        graphics.drawCenteredString(font, pillText, pillX + pillW / 2, pillY + 3, pillColor);

        // Top-right close button [✕]
        int cBg = closeHovered ? 0xCC8A2626 : 0xAA3A1616;
        int cBrd = closeHovered ? 0xFFFF9999 : 0x99CFA24A;
        graphics.fill(closeBox.x(), closeBox.y(), closeBox.x() + closeBox.w(), closeBox.y() + closeBox.h(), cBg);
        CardRenderer.drawBorder(graphics, closeBox.x(), closeBox.y(), closeBox.w(), closeBox.h(), 1, cBrd);
        graphics.drawCenteredString(font, "✕", closeBox.x() + closeBox.w() / 2, closeBox.y() + 3,
                closeHovered ? 0xFFFFFFFF : 0xFFFFD0D0);
    }

    public static void drawDisplayPanel(GuiGraphics graphics,
                                        Font font,
                                        int x,
                                        int y,
                                        int w,
                                        int h,
                                        String primaryLine,
                                        int primaryColor,
                                        String secondaryLine,
                                        int secondaryColor,
                                        boolean playing,
                                        boolean loading,
                                        boolean error) {
        graphics.fill(x, y, x + w, y + h, DISPLAY_BG);
        CardRenderer.drawBorder(graphics, x, y, w, h, 1, DISPLAY_BORDER);
        // Subtle top glass reflection
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, 0x22FFFFFF);

        // Animated 6-bar retro equalizer on left side of display
        int eqX = x + 8;
        int eqBottomY = y + 26;
        int eqMaxH = 18;
        int bars = 6;
        double nowSec = System.nanoTime() / 1_000_000_000.0;
        for (int i = 0; i < bars; i++) {
            int bx = eqX + i * 4;
            int bh;
            int barCol;
            if (error) {
                bh = 3;
                barCol = 0xFFFF5A5A;
            } else if (loading) {
                double wave = 0.5 + 0.5 * Math.sin(nowSec * 6.0 - i * 0.7);
                bh = 3 + (int) Math.round(wave * (eqMaxH - 6));
                barCol = 0xFFFFC857;
            } else if (playing) {
                double wave = 0.5 + 0.5 * Math.sin(nowSec * (4.2 + i * 0.85) + i * 1.37)
                        * Math.cos(nowSec * (2.3 + i * 0.41));
                bh = 4 + (int) Math.round(Mth.clamp(wave, 0.0, 1.0) * (eqMaxH - 4));
                barCol = bh > 13 ? 0xFFFFE066 : 0xFF4BE880;
            } else {
                bh = 3;
                barCol = 0xFF3A664B;
            }
            graphics.fill(bx, eqBottomY - bh, bx + 3, eqBottomY, barCol);
        }

        // Track title & subtitle
        int textX = eqX + bars * 4 + 8;
        int maxTextW = (x + w - 8) - textX;
        String clippedPrimary = clipText(font, primaryLine, maxTextW);
        graphics.drawString(font, clippedPrimary, textX, y + 7, primaryColor, false);

        if (secondaryLine != null && !secondaryLine.isEmpty()) {
            String clippedSecondary = clipText(font, secondaryLine, maxTextW);
            graphics.drawString(font, clippedSecondary, textX, y + 19, secondaryColor, false);
        }
    }

    public static void drawProgressTrack(GuiGraphics graphics,
                                         Font font,
                                         int barX,
                                         int barY,
                                         int barW,
                                         int barH,
                                         long timeMs,
                                         long durationMs,
                                         boolean loading,
                                         boolean live,
                                         boolean canSeek,
                                         boolean paused,
                                         @Nullable Float dragRatio,
                                         int mouseX,
                                         int mouseY,
                                         int timeOffsetY) {
        if (loading) {
            String placeholder = "--:--";
            graphics.drawString(font, placeholder, barX - font.width(placeholder) - 5, barY + timeOffsetY, 0xFF8FA896, false);
            graphics.drawString(font, placeholder, barX + barW + 5, barY + timeOffsetY, 0xFF8FA896, false);
            graphics.fill(barX, barY, barX + barW, barY + barH, 0xEE08180F);
            CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, 0x66CFA24A);

            int pulseW = Math.max(14, barW / 4);
            float t = ((System.nanoTime() / 1_000_000L) % 1400L) / 1400.0F;
            int start = barX + Math.round((barW - pulseW) * (0.5F - 0.5F * (float) Math.cos(t * Math.PI * 2.0)));
            graphics.fill(start, barY, Math.min(barX + barW, start + pulseW), barY + barH, 0xCCFFC857);
            return;
        }

        float ratio;
        long shownTimeMs;
        if (live) {
            ratio = 1.0F;
            shownTimeMs = timeMs;
        } else if (durationMs > 0L) {
            if (dragRatio != null) {
                ratio = Math.max(0.0F, Math.min(1.0F, dragRatio));
                shownTimeMs = Math.round(ratio * durationMs);
            } else {
                shownTimeMs = Math.max(0L, Math.min(timeMs, durationMs));
                ratio = (float) shownTimeMs / (float) durationMs;
            }
        } else {
            ratio = 0.0F;
            shownTimeMs = timeMs;
        }

        String leftTime = formatTime(shownTimeMs);
        graphics.drawString(font, leftTime, barX - font.width(leftTime) - 5, barY + timeOffsetY, 0xFFD9E6C8, false);
        if (live) {
            graphics.drawString(font, Component.translatable("gui.overdeck.music.live"),
                    barX + barW + 5, barY + timeOffsetY, 0xFFFF6666, false);
        } else {
            String rightTime = durationMs > 0L ? formatTime(durationMs) : "--:--";
            graphics.drawString(font, rightTime, barX + barW + 5, barY + timeOffsetY, 0xFFBFDDC6, false);
        }

        boolean hovered = canSeek && mouseX >= barX - 2 && mouseX < barX + barW + 2
                && mouseY >= barY - 3 && mouseY < barY + barH + 3;
        graphics.fill(barX, barY, barX + barW, barY + barH, 0xEE08180F);
        CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, hovered ? 0xFFFFE599 : 0x88CFA24A);

        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            int fillCol = live ? 0xFFE63946 : (paused ? 0xFFCFA24A : 0xFF4BE880);
            graphics.fill(barX, barY, barX + fillW, barY + barH, fillCol);
            graphics.fill(barX, barY, barX + fillW, barY + 1, 0x44FFFFFF);
        }
        if (canSeek) {
            int knobX = Math.max(barX + 1, Math.min(barX + barW - 2, barX + fillW));
            int knobCol = (hovered || dragRatio != null) ? 0xFFFFFFFF : 0xFFFFE599;
            graphics.fill(knobX - 2, barY - 2, knobX + 2, barY + barH + 2, knobCol);
        }
    }

    /**
     * Renders the server-synchronized 3-way backend selector strip ([LavaPlayer] [Auto] [WATERMeDIA]).
     */
    public static void drawBackendSelector(GuiGraphics graphics,
                                           Font font,
                                           int x,
                                           int y,
                                           int w,
                                           int h,
                                           TableGeometry.RectHitBox[] segmentBoxes,
                                           int mouseX,
                                           int mouseY) {
        graphics.fill(x, y, x + w, y + h, SECTION_BG);
        CardRenderer.drawBorder(graphics, x, y, w, h, 1, SECTION_BORDER);

        Component label = Component.translatable("gui.overdeck.radio.backend.label");
        graphics.drawString(font, label, x + 6, y + (h - 8) / 2, 0xFFD9C89E, false);

        RadioAudioBackend active = RadioBackendState.getActiveBackend();
        RadioAudioBackend[] values = RadioAudioBackend.values();
        for (int i = 0; i < values.length && i < segmentBoxes.length; i++) {
            RadioAudioBackend opt = values[i];
            TableGeometry.RectHitBox box = segmentBoxes[i];
            boolean selected = (opt == active);
            boolean hovered = box.contains(mouseX, mouseY);
            boolean available = RadioBackendState.isBackendAvailable(opt);

            int bg;
            int border;
            int textCol;
            if (selected) {
                bg = available ? 0xFF1F6B3D : 0xFF6B3A1F;
                border = available ? 0xFFFFE599 : 0xFFFFAA66;
                textCol = 0xFFFFFFFF;
            } else if (hovered) {
                bg = 0xFF19422A;
                border = 0xBBCFA24A;
                textCol = available ? 0xFFFFF4D2 : 0xFFFFC288;
            } else {
                bg = 0xFF0C2215;
                border = 0x66CFA24A;
                textCol = available ? 0xFF9EBBA6 : 0xFFAA8866;
            }

            graphics.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), bg);
            CardRenderer.drawBorder(graphics, box.x(), box.y(), box.w(), box.h(), 1, border);
            if (selected) {
                graphics.fill(box.x() + 1, box.y() + 1, box.x() + box.w() - 1, box.y() + 2, 0x44FFFFFF);
            }

            String text = Component.translatable(opt.translationKey()).getString();
            if (!available && opt == RadioAudioBackend.WATERMEDIA) {
                text = "⚠ " + text;
            }
            graphics.drawCenteredString(font, text, box.x() + box.w() / 2, box.y() + (box.h() - 8) / 2, textCol);
        }
    }

    public static TableGeometry.RectHitBox[] computeBackendSegments(int stripX, int stripY, int stripW, int stripH) {
        int segAreaW = 204;
        int segStartX = stripX + stripW - segAreaW - 4;
        int segY = stripY + 3;
        int segH = stripH - 6;
        int gap = 3;
        int wLava = 66;
        int wAuto = 48;
        int wWm = segAreaW - wLava - wAuto - gap * 2;
        return new TableGeometry.RectHitBox[]{
                new TableGeometry.RectHitBox(segStartX, segY, wLava, segH),
                new TableGeometry.RectHitBox(segStartX + wLava + gap, segY, wAuto, segH),
                new TableGeometry.RectHitBox(segStartX + wLava + gap + wAuto + gap, segY, wWm, segH)
        };
    }

    public static void drawRetroSlider(GuiGraphics graphics,
                                       Font font,
                                       int x,
                                       int y,
                                       int w,
                                       int h,
                                       double value,
                                       boolean hoveredOrFocused,
                                       Component message) {
        int border = hoveredOrFocused ? 0xFFF2D27A : 0xFFCFA24A;
        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF0A1D12);

        int innerW = w - 2;
        int fillW = Math.round((float) value * innerW);
        if (fillW > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, 0xFF286E40);
            graphics.fill(x + 1, y + 1, x + 1 + fillW, y + 2, 0x44FFFFFF);
        }

        int thumbW = 4;
        int thumbX = x + 1 + Math.round((float) value * (innerW - thumbW));
        graphics.fill(thumbX, y + 1, thumbX + thumbW, y + h - 1, hoveredOrFocused ? 0xFFFFE599 : 0xFFCFA24A);

        graphics.drawCenteredString(font, message, x + w / 2, y + (h - 8) / 2, 0xFFFFF4D2);
    }

    public static String formatTime(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0L) {
            return String.format("%d:%02d:%02d", hours, mins, secs);
        }
        return String.format("%02d:%02d", mins, secs);
    }

    public static String clipText(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 12) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int ellW = font.width("...");
        return font.plainSubstrByWidth(text, Math.max(8, maxWidth - ellW)).trim() + "...";
    }
}
