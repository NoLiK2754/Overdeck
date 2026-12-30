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
 * Shared emerald-felt & brushed-gold visual chrome for Overdeck radio interfaces
 * ({@link TableMusicOverlay} and {@link com.overdeck.core.client.radio.StandaloneRadioScreen}).
 */
public final class RadioDeckChrome {
    public static final int CHASSIS_SHADOW = 0x88000000;
    public static final int CHASSIS_OUTER_DARK = 0xFF0A1D12;
    public static final int CHASSIS_GOLD = 0xFFD4B055;
    public static final int CHASSIS_GOLD_INNER = 0x55FFE699;
    public static final int CHASSIS_BG_TOP = 0xF51A4D2F;
    public static final int CHASSIS_BG_BOTTOM = 0xF5113621;
    public static final int HEADER_DIVIDER = 0x44CFA24A;

    public static final int CARD_BG = 0xDD0D2A19;
    public static final int CARD_BORDER = 0xFF2B5C3E;

    public static final int SLIDER_TRACK_BG = 0xFF081B10;
    public static final int SLIDER_TRACK_BORDER = 0xFF285439;
    public static final int SLIDER_FILL_GREEN = 0xFF52DB69;
    public static final int SLIDER_FILL_GOLD = 0xFFCFA24A;
    public static final int SLIDER_FILL_LIVE = 0xFFE63946;
    public static final int THUMB_GOLD = 0xFFD8B85C;
    public static final int THUMB_GOLD_HOVER = 0xFFFFEA9E;

    public static final int INPUT_BG = 0xFF0A2014;
    public static final int INPUT_BORDER = 0xFF3E6F50;
    public static final int INPUT_BORDER_FOCUSED = 0xFFD4B055;

    public static final int DROPDOWN_BG = 0xFA123822;
    public static final int DROPDOWN_HOVER = 0xFF1E5435;
    public static final int DROPDOWN_ACTIVE_BG = 0xFF17452A;
    public static final int DROPDOWN_SEP = 0xFF2B5C3E;

    /** Display order in the upward dropdown menu (bottom-most sits closest to the header pill). */
    public static final RadioAudioBackend[] DROPDOWN_ORDER = {
            RadioAudioBackend.WATERMEDIA,
            RadioAudioBackend.AUTO,
            RadioAudioBackend.LAVAPLAYER
    };

    private static final int DROPDOWN_ROW_H = 18;

    private RadioDeckChrome() {
    }

    /**
     * Draws the chamfered emerald-felt panel with double gold trim matching the casino radio design.
     */
    public static void drawChassis(GuiGraphics graphics, int x, int y, int w, int h) {
        // Soft drop shadow
        graphics.fill(x + 3, y + 4, x + w + 3, y + h + 4, CHASSIS_SHADOW);

        // Outer crisp dark hairline with chamfered 1px corners
        graphics.fill(x + 1, y, x + w - 1, y + h, CHASSIS_OUTER_DARK);
        graphics.fill(x, y + 1, x + w, y + h - 1, CHASSIS_OUTER_DARK);

        // Outer brushed-gold border (2px)
        graphics.fill(x + 2, y + 1, x + w - 2, y + h - 1, CHASSIS_GOLD);
        graphics.fill(x + 1, y + 2, x + w - 1, y + h - 2, CHASSIS_GOLD);

        // Dark recessed inner outline
        graphics.fill(x + 3, y + 3, x + w - 3, y + h - 3, CHASSIS_OUTER_DARK);

        // Main emerald-felt gradient interior
        graphics.fillGradient(x + 4, y + 4, x + w - 4, y + h - 4, CHASSIS_BG_TOP, CHASSIS_BG_BOTTOM);

        // Subtle inner warm sheen at top
        graphics.fill(x + 4, y + 4, x + w - 4, y + 5, CHASSIS_GOLD_INNER);

        // Subtle header divider line
        graphics.fill(x + 10, y + 26, x + w - 10, y + 27, HEADER_DIVIDER);
    }

    /**
     * Computes the hit-box for the top-right backend dropdown trigger pill.
     */
    public static TableGeometry.RectHitBox computeBackendPillBox(int modalX, int modalY, int modalW) {
        int pillW = 104;
        int pillH = 16;
        return new TableGeometry.RectHitBox(modalX + modalW - pillW - 10, modalY + 6, pillW, pillH);
    }

    /**
     * Draws the header: left music note + title, right gold-framed backend dropdown pill.
     */
    public static void drawHeader(GuiGraphics graphics,
                                  Font font,
                                  int x,
                                  int y,
                                  Component title,
                                  TableGeometry.RectHitBox pillBox,
                                  boolean dropdownOpen,
                                  int mouseX,
                                  int mouseY) {
        // Title on left in warm cream-gold
        graphics.drawString(font, title, x + 12, y + 10, 0xFFEBD07A, true);

        // Backend dropdown pill on right
        RadioAudioBackend active = RadioBackendState.getActiveBackend();
        boolean available = RadioBackendState.isActiveBackendAvailable();
        boolean hovered = pillBox.contains(mouseX, mouseY) || dropdownOpen;

        int bg = hovered ? 0xFF1A4A2E : 0xFF113520;
        int border = hovered ? 0xFFEBD07A : CHASSIS_GOLD;

        // Chamfered pill frame
        graphics.fill(pillBox.x() + 1, pillBox.y(), pillBox.x() + pillBox.w() - 1, pillBox.y() + pillBox.h(), border);
        graphics.fill(pillBox.x(), pillBox.y() + 1, pillBox.x() + pillBox.w(), pillBox.y() + pillBox.h() - 1, border);
        graphics.fill(pillBox.x() + 1, pillBox.y() + 1, pillBox.x() + pillBox.w() - 1, pillBox.y() + pillBox.h() - 1, bg);

        int dotColor = available ? 0xFF52E57B : 0xFFFFAA55;
        String dot = available ? "●" : "⚠";
        String label = Component.translatable(active.translationKey()).getString();
        String arrow = dropdownOpen ? "▴" : "▾";

        int textY = pillBox.y() + (pillBox.h() - 8) / 2;
        graphics.drawString(font, dot, pillBox.x() + 6, textY, dotColor, false);

        int labelX = pillBox.x() + 15;
        int maxLabelW = pillBox.w() - 28;
        graphics.drawString(font, clipText(font, label, maxLabelW), labelX, textY,
                available ? 0xFFDCFFE5 : 0xFFFFCC88, false);

        graphics.drawString(font, arrow, pillBox.x() + pillBox.w() - 11, textY, 0xFFEBD07A, false);
    }

    /**
     * Computes hit-boxes for each item in the floating backend dropdown menu (opens upward above the pill,
     * flipping below only if there is insufficient room at the top of the screen).
     */
    public static TableGeometry.RectHitBox[] computeBackendDropdownItemBoxes(TableGeometry.RectHitBox pillBox) {
        int menuW = Math.max(pillBox.w(), 104);
        int menuX = pillBox.x() + pillBox.w() - menuW;
        int menuH = DROPDOWN_ORDER.length * DROPDOWN_ROW_H + 4;
        int menuY = pillBox.y() - menuH - 2;
        if (menuY < 6) {
            menuY = pillBox.y() + pillBox.h() + 2;
        }
        TableGeometry.RectHitBox[] boxes = new TableGeometry.RectHitBox[DROPDOWN_ORDER.length];
        for (int i = 0; i < DROPDOWN_ORDER.length; i++) {
            boxes[i] = new TableGeometry.RectHitBox(menuX + 2, menuY + 2 + i * DROPDOWN_ROW_H, menuW - 4, DROPDOWN_ROW_H);
        }
        return boxes;
    }

    /**
     * Renders the floating backend selector dropdown menu (must be called last so it renders above all controls).
     */
    public static void drawBackendDropdownMenu(GuiGraphics graphics,
                                               Font font,
                                               TableGeometry.RectHitBox pillBox,
                                               TableGeometry.RectHitBox[] itemBoxes,
                                               int mouseX,
                                               int mouseY) {
        if (itemBoxes == null || itemBoxes.length == 0) {
            return;
        }
        int menuX = itemBoxes[0].x() - 2;
        int menuY = itemBoxes[0].y() - 2;
        int menuW = itemBoxes[0].w() + 4;
        int menuH = itemBoxes.length * DROPDOWN_ROW_H + 4;

        // Shadow + gold chamfered frame
        graphics.fill(menuX + 2, menuY + 3, menuX + menuW + 2, menuY + menuH + 3, CHASSIS_SHADOW);
        graphics.fill(menuX + 1, menuY, menuX + menuW - 1, menuY + menuH, CHASSIS_GOLD);
        graphics.fill(menuX, menuY + 1, menuX + menuW, menuY + menuH - 1, CHASSIS_GOLD);
        graphics.fill(menuX + 2, menuY + 2, menuX + menuW - 2, menuY + menuH - 2, DROPDOWN_BG);

        RadioAudioBackend active = RadioBackendState.getActiveBackend();
        for (int i = 0; i < DROPDOWN_ORDER.length && i < itemBoxes.length; i++) {
            RadioAudioBackend opt = DROPDOWN_ORDER[i];
            TableGeometry.RectHitBox box = itemBoxes[i];
            boolean selected = (opt == active);
            boolean hovered = box.contains(mouseX, mouseY);
            boolean available = RadioBackendState.isBackendAvailable(opt);

            if (hovered) {
                graphics.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), DROPDOWN_HOVER);
            } else if (selected) {
                graphics.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), DROPDOWN_ACTIVE_BG);
            }
            if (i > 0) {
                graphics.fill(box.x() + 2, box.y(), box.x() + box.w() - 2, box.y() + 1, DROPDOWN_SEP);
            }

            int textY = box.y() + (box.h() - 8) / 2;
            String label = Component.translatable(opt.translationKey()).getString();

            int labelX = box.x() + 6;
            if (selected) {
                graphics.drawString(font, "●", box.x() + 5, textY, available ? 0xFF52E57B : 0xFFFFAA55, false);
                labelX = box.x() + 14;
            } else if (!available) {
                graphics.drawString(font, "⚠", box.x() + 5, textY, 0xFFFFAA55, false);
                labelX = box.x() + 15;
            }

            int textColor;
            if (selected) {
                textColor = available ? 0xFF7BFF9E : 0xFFFFCC88;
            } else if (!available) {
                textColor = 0xFFB89B72;
            } else {
                textColor = hovered ? 0xFFFFFFFF : 0xFFD9E8DC;
            }
            graphics.drawString(font, clipText(font, label, box.w() - (labelX - box.x()) - 14),
                    labelX, textY, textColor, false);

            if (selected) {
                graphics.drawString(font, "✓", box.x() + box.w() - 11, textY,
                        available ? 0xFF52E57B : 0xFFFFAA55, false);
            }
        }
    }

    /**
     * Draws the inset Now-Playing card with a rotating vinyl record, track title & subtitle,
     * animated green equalizer bars, sleek progress bar, and timestamp underneath.
     */
    public static void drawNowPlayingCard(GuiGraphics graphics,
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
                                          boolean error,
                                          boolean showProgress,
                                          int barX,
                                          int barY,
                                          int barW,
                                          int barH,
                                          long timeMs,
                                          long durationMs,
                                          boolean live,
                                          boolean canSeek,
                                          boolean paused,
                                          @Nullable Float dragRatio,
                                          @Nullable String activeEngineId,
                                          int mouseX,
                                          int mouseY) {
        // Inset dark emerald card with subtle chamfered corners
        graphics.fill(x + 1, y, x + w - 1, y + h, CARD_BORDER);
        graphics.fill(x, y + 1, x + w, y + h - 1, CARD_BORDER);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, CARD_BG);
        graphics.fill(x + 2, y + 1, x + w - 2, y + 2, 0x1AFFFFFF);

        // Left: Rotating Vinyl Disc
        int vinylCx = x + 29;
        int vinylCy = y + h / 2;
        drawVinylDisc(graphics, vinylCx, vinylCy, 20, playing, loading, error);

        // Right-Top: 12-bar animated green equalizer
        int eqBars = 12;
        int eqBarW = 2;
        int eqGap = 1;
        int eqTotalW = eqBars * (eqBarW + eqGap) - eqGap;
        int eqX = x + w - 10 - eqTotalW;
        int eqBottomY = y + 30;
        int eqMaxH = 18;
        drawEqualizer(graphics, eqX, eqBottomY, eqBars, eqBarW, eqGap, eqMaxH, playing, loading, error);

        // Middle-Top: Track title & subtitle
        int textX = x + 58;
        int maxTextW = Math.max(40, eqX - textX - 8);
        String clippedPrimary = clipText(font, primaryLine, maxTextW);
        graphics.drawString(font, clippedPrimary, textX, y + 9, primaryColor, true);

        if (secondaryLine != null && !secondaryLine.isEmpty()) {
            String clippedSecondary = clipText(font, secondaryLine, maxTextW);
            graphics.drawString(font, clippedSecondary, textX, y + 21, secondaryColor, false);
        }

        // Middle-Bottom: Progress track + timestamp underneath + active engine badge
        int timeY = barY + barH + 5;
        int timestampEndX;
        if (showProgress) {
            timestampEndX = drawCardProgressBar(graphics, font, barX, barY, barW, barH,
                    timeMs, durationMs, loading, live, canSeek, paused, dragRatio, mouseX, mouseY);
        } else {
            // Subtle idle track line
            graphics.fill(barX, barY, barX + barW, barY + barH, SLIDER_TRACK_BG);
            CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, 0x55285439);
            String idleTime = "--:-- — --:--";
            graphics.drawString(font, idleTime, barX, timeY, 0xFF5A7563, false);
            timestampEndX = barX + font.width(idleTime);
        }
        drawActiveEngineBadge(graphics, font, timestampEndX + 8, barX + barW, timeY, activeEngineId);
    }

    private static void drawActiveEngineBadge(GuiGraphics graphics,
                                              Font font,
                                              int minLeftX,
                                              int rightEdgeX,
                                              int textY,
                                              @Nullable String activeEngineId) {
        int maxW = rightEdgeX - minLeftX;
        if (maxW < 36) {
            return;
        }
        String resolvedId = resolveConcreteEngineId(activeEngineId);
        String engineName = switch (resolvedId) {
            case "builtin" -> Component.translatable("gui.overdeck.radio.engine.builtin").getString();
            case "lavaplayer" -> Component.translatable("gui.overdeck.radio.backend.lavaplayer").getString();
            case "watermedia" -> Component.translatable("gui.overdeck.radio.backend.watermedia").getString();
            default -> Component.translatable(RadioBackendState.getActiveBackend().translationKey()).getString();
        };
        String badgeText = Component.translatable("gui.overdeck.radio.engine.badge", engineName).getString();
        String clipped = clipText(font, badgeText, maxW - 8);
        if (clipped.isEmpty()) {
            return;
        }

        boolean fallbackActive = "watermedia".equals(resolvedId)
                && RadioBackendState.getActiveBackend() == RadioAudioBackend.AUTO;
        int textColor = switch (resolvedId) {
            case "builtin" -> 0xFFE8CA72;
            case "watermedia" -> fallbackActive ? 0xFFFFC970 : 0xFF8BE8A8;
            case "lavaplayer" -> 0xFF8BE8A8;
            default -> 0xFF9EBBA6;
        };
        int borderColor = switch (resolvedId) {
            case "builtin" -> 0x66CFA24A;
            case "watermedia" -> fallbackActive ? 0x88FFAA44 : 0x6645B86B;
            case "lavaplayer" -> 0x6645B86B;
            default -> 0x552B5C3E;
        };

        int textW = font.width(clipped);
        int pillW = textW + 8;
        int pillX = rightEdgeX - pillW;
        int pillY = textY - 2;
        int pillH = 11;

        graphics.fill(pillX, pillY, pillX + pillW, pillY + pillH, 0xCC092013);
        CardRenderer.drawBorder(graphics, pillX, pillY, pillW, pillH, 1, borderColor);
        graphics.drawString(font, clipped, pillX + 4, textY, textColor, false);
    }

    private static String resolveConcreteEngineId(@Nullable String activeEngineId) {
        if (activeEngineId != null && !activeEngineId.isBlank() && !"auto".equals(activeEngineId)) {
            return activeEngineId;
        }
        RadioAudioBackend mode = RadioBackendState.getActiveBackend();
        if (mode == RadioAudioBackend.LAVAPLAYER) {
            return "lavaplayer";
        }
        if (mode == RadioAudioBackend.WATERMEDIA) {
            return "watermedia";
        }
        if (RadioBackendState.isLavaPlayerAvailable()) {
            return "lavaplayer";
        }
        if (RadioBackendState.isWaterMediaAvailable()) {
            return "watermedia";
        }
        return "auto";
    }

    private static void drawVinylDisc(GuiGraphics graphics,
                                      int cx,
                                      int cy,
                                      int radius,
                                      boolean playing,
                                      boolean loading,
                                      boolean error) {
        double nowSec = System.nanoTime() / 1_000_000_000.0;
        double angle = playing ? (nowSec * 1.6) : (loading ? (nowSec * 0.45) : 0.4);
        double sheenDirX = Math.cos(angle);
        double sheenDirY = Math.sin(angle);

        int rSq = radius * radius;
        int outerRimSq = (radius - 1) * (radius - 1);
        int labelGoldSq = 7 * 7;
        int labelInnerSq = 6 * 6;
        int holeSq = 2 * 2;

        // Draw disc scanlines for clean circular shape
        for (int dy = -radius; dy <= radius; dy++) {
            int maxDx = (int) Math.floor(Math.sqrt(rSq - dy * dy));
            int py = cy + dy;
            // Base vinyl scanline
            graphics.fill(cx - maxDx, py, cx + maxDx + 1, py + 1, 0xFF151916);
            // Outer rim highlight/edge
            graphics.fill(cx - maxDx, py, cx - maxDx + 1, py + 1, 0xFF2B332E);
            graphics.fill(cx + maxDx, py, cx + maxDx + 1, py + 1, 0xFF0A0D0B);

            for (int dx = -maxDx + 1; dx < maxDx; dx++) {
                int distSq = dx * dx + dy * dy;
                if (distSq <= holeSq) {
                    graphics.fill(cx + dx, py, cx + dx + 1, py + 1, 0xFF09120D);
                } else if (distSq <= labelInnerSq) {
                    int lblCol = error ? 0xFF7A2A2A : (loading ? 0xFF6B5A20 : 0xFF2F7847);
                    graphics.fill(cx + dx, py, cx + dx + 1, py + 1, lblCol);
                } else if (distSq <= labelGoldSq) {
                    graphics.fill(cx + dx, py, cx + dx + 1, py + 1, CHASSIS_GOLD);
                } else if (distSq < outerRimSq) {
                    // Subtle concentric grooves + rotating specular sheen
                    int dist = (int) Math.sqrt(distSq);
                    double proj = (dx * sheenDirX + dy * sheenDirY) / Math.max(1.0, Math.sqrt(distSq));
                    boolean isSheen = Math.abs(proj) > 0.86;
                    if (isSheen) {
                        graphics.fill(cx + dx, py, cx + dx + 1, py + 1, 0xFF333E37);
                    } else if (dist == 17 || dist == 14 || dist == 11) {
                        graphics.fill(cx + dx, py, cx + dx + 1, py + 1, 0xFF212824);
                    }
                }
            }
        }
    }

    private static void drawEqualizer(GuiGraphics graphics,
                                      int startX,
                                      int bottomY,
                                      int bars,
                                      int barW,
                                      int gap,
                                      int maxH,
                                      boolean playing,
                                      boolean loading,
                                      boolean error) {
        double nowSec = System.nanoTime() / 1_000_000_000.0;
        for (int i = 0; i < bars; i++) {
            int bx = startX + i * (barW + gap);
            float taper = 1.0F - (i / (float) bars) * 0.35F;
            int bh;
            int barCol;
            if (error) {
                bh = 2;
                barCol = 0xFFFF5A5A;
            } else if (loading) {
                double wave = 0.5 + 0.5 * Math.sin(nowSec * 6.0 - i * 0.55);
                bh = 2 + (int) Math.round(wave * (maxH - 6) * taper);
                barCol = 0xFFFFC857;
            } else if (playing) {
                double wave = 0.5 + 0.5 * Math.sin(nowSec * (4.0 + (i % 5) * 0.9) + i * 1.15)
                        * Math.cos(nowSec * (2.1 + (i % 3) * 0.65) - i * 0.4);
                bh = 3 + (int) Math.round(Mth.clamp(wave, 0.0, 1.0) * (maxH - 3) * taper);
                int alpha = Math.round(255 * (1.0F - (i / (float) bars) * 0.45F));
                int rgb = bh > 13 ? 0x80FF9E : 0x4CE073;
                barCol = (alpha << 24) | rgb;
            } else {
                bh = 2 + (i % 2);
                barCol = 0x88386649;
            }
            graphics.fill(bx, bottomY - bh, bx + barW, bottomY, barCol);
        }
    }

    private static int drawCardProgressBar(GuiGraphics graphics,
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
                                           int mouseY) {
        if (loading) {
            graphics.fill(barX, barY, barX + barW, barY + barH, SLIDER_TRACK_BG);
            CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, SLIDER_TRACK_BORDER);

            int pulseW = Math.max(18, barW / 4);
            float t = ((System.nanoTime() / 1_000_000L) % 1400L) / 1400.0F;
            int start = barX + Math.round((barW - pulseW) * (0.5F - 0.5F * (float) Math.cos(t * Math.PI * 2.0)));
            graphics.fill(start, barY + 1, Math.min(barX + barW - 1, start + pulseW), barY + barH - 1, 0xCCFFC857);
            String loadingTime = "--:-- — --:--";
            graphics.drawString(font, loadingTime, barX, barY + barH + 5, 0xFF8FA896, false);
            return barX + font.width(loadingTime);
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

        boolean hovered = canSeek && mouseX >= barX - 2 && mouseX < barX + barW + 2
                && mouseY >= barY - 4 && mouseY < barY + barH + 4;

        // Track
        graphics.fill(barX, barY, barX + barW, barY + barH, SLIDER_TRACK_BG);
        CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, hovered ? 0x99EBD07A : SLIDER_TRACK_BORDER);

        // Filled bar
        int fillW = Math.round((barW - 2) * ratio);
        if (fillW > 0) {
            int fillCol = live ? SLIDER_FILL_LIVE : (paused ? SLIDER_FILL_GOLD : SLIDER_FILL_GREEN);
            graphics.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, fillCol);
        }

        // Gold vertical thumb
        if (canSeek) {
            int thumbX = Math.max(barX + 2, Math.min(barX + barW - 3, barX + 1 + fillW));
            int thumbCol = (hovered || dragRatio != null) ? THUMB_GOLD_HOVER : THUMB_GOLD;
            graphics.fill(thumbX - 2, barY - 3, thumbX + 2, barY + barH + 3, 0xFF0A1D12);
            graphics.fill(thumbX - 1, barY - 2, thumbX + 1, barY + barH + 2, thumbCol);
        }

        // Timestamp directly below progress bar (reference style: "00:48 — 03:15")
        int timeY = barY + barH + 5;
        String leftTime = formatTime(shownTimeMs);
        if (live) {
            String prefix = leftTime + " — ";
            Component liveComp = Component.translatable("gui.overdeck.music.live");
            graphics.drawString(font, prefix, barX, timeY, 0xFF9EBBA6, false);
            graphics.drawString(font, liveComp, barX + font.width(prefix), timeY, 0xFFFF6666, false);
            return barX + font.width(prefix) + font.width(liveComp);
        } else {
            String rightTime = durationMs > 0L ? formatTime(durationMs) : "--:--";
            String full = leftTime + " — " + rightTime;
            graphics.drawString(font, full, barX, timeY, 0xFF9EBBA6, false);
            return barX + font.width(full);
        }
    }

    /**
     * Draws a sleek thin horizontal green slider with gold vertical thumb (used for inline Volume & Radius).
     */
    public static void drawThinSliderTrack(GuiGraphics graphics,
                                           int trackX,
                                           int trackY,
                                           int trackW,
                                           int trackH,
                                           float ratio,
                                           boolean hoveredOrDragging) {
        float clamped = Mth.clamp(ratio, 0.0F, 1.0F);
        graphics.fill(trackX, trackY, trackX + trackW, trackY + trackH, SLIDER_TRACK_BG);
        CardRenderer.drawBorder(graphics, trackX, trackY, trackW, trackH, 1,
                hoveredOrDragging ? 0x99EBD07A : SLIDER_TRACK_BORDER);

        int fillW = Math.round((trackW - 2) * clamped);
        if (fillW > 0) {
            graphics.fill(trackX + 1, trackY + 1, trackX + 1 + fillW, trackY + trackH - 1, SLIDER_FILL_GREEN);
        }

        int thumbX = Math.max(trackX + 2, Math.min(trackX + trackW - 3, trackX + 1 + fillW));
        int thumbCol = hoveredOrDragging ? THUMB_GOLD_HOVER : THUMB_GOLD;
        graphics.fill(thumbX - 2, trackY - 3, thumbX + 2, trackY + trackH + 3, 0xFF0A1D12);
        graphics.fill(thumbX - 1, trackY - 2, thumbX + 1, trackY + trackH + 2, thumbCol);
    }

    /**
     * Draws a crisp pixel-art gold speaker icon (with sound waves or muted cross).
     */
    public static void drawSpeakerIcon(GuiGraphics graphics, int x, int y, boolean muted, boolean low) {
        int col = muted ? 0xFF7B8E81 : 0xFFE5C158;
        // Speaker body
        graphics.fill(x, y + 3, x + 2, y + 7, col);
        graphics.fill(x + 2, y + 2, x + 4, y + 8, col);
        graphics.fill(x + 4, y + 1, x + 5, y + 9, col);
        if (muted) {
            // Small red X
            int xCol = 0xFFFF6B6B;
            graphics.fill(x + 7, y + 3, x + 8, y + 4, xCol);
            graphics.fill(x + 8, y + 4, x + 9, y + 6, xCol);
            graphics.fill(x + 9, y + 3, x + 10, y + 4, xCol);
            graphics.fill(x + 7, y + 6, x + 8, y + 7, xCol);
            graphics.fill(x + 9, y + 6, x + 10, y + 7, xCol);
        } else {
            // Inner wave
            graphics.fill(x + 7, y + 3, x + 8, y + 7, col);
            if (!low) {
                // Outer wave
                graphics.fill(x + 9, y + 2, x + 10, y + 8, 0xAAE5C158);
            }
        }
    }

    /**
     * Draws a crisp pixel-art gold broadcast/signal wave icon (for standalone radio radius).
     */
    public static void drawSignalIcon(GuiGraphics graphics, int x, int y) {
        int col = 0xFFE5C158;
        // Center dot + antenna
        graphics.fill(x + 4, y + 4, x + 6, y + 6, col);
        graphics.fill(x + 4, y + 6, x + 6, y + 9, 0xBBE5C158);
        // Left & right inner arcs
        graphics.fill(x + 2, y + 3, x + 3, y + 7, col);
        graphics.fill(x + 7, y + 3, x + 8, y + 7, col);
        // Outer arcs
        graphics.fill(x, y + 2, x + 1, y + 8, 0x99E5C158);
        graphics.fill(x + 9, y + 2, x + 10, y + 8, 0x99E5C158);
    }

    /**
     * Draws the dark emerald recessed URL input frame (for borderless EditBox) and optional subtle clear [✕].
     */
    public static void drawUrlInputFrame(GuiGraphics graphics,
                                         Font font,
                                         int x,
                                         int y,
                                         int w,
                                         int h,
                                         boolean focused,
                                         boolean showClear,
                                         boolean clearHovered) {
        int border = focused ? INPUT_BORDER_FOCUSED : INPUT_BORDER;
        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, INPUT_BG);
        if (showClear) {
            int cx = x + w - 12;
            int cy = y + (h - 8) / 2;
            graphics.drawString(font, "✕", cx, cy, clearHovered ? 0xFFFF8888 : 0xFF6B8E76, false);
        }
    }

    /**
     * Compact progress track for the bottom mini-player bar (timestamps on left and right of track).
     */
    public static void drawMiniProgressTrack(GuiGraphics graphics,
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
            graphics.fill(barX, barY, barX + barW, barY + barH, SLIDER_TRACK_BG);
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
        graphics.fill(barX, barY, barX + barW, barY + barH, SLIDER_TRACK_BG);
        CardRenderer.drawBorder(graphics, barX, barY, barW, barH, 1, hovered ? 0xFFFFE599 : 0x88CFA24A);

        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            int fillCol = live ? SLIDER_FILL_LIVE : (paused ? SLIDER_FILL_GOLD : SLIDER_FILL_GREEN);
            graphics.fill(barX, barY, barX + fillW, barY + barH, fillCol);
            graphics.fill(barX, barY, barX + fillW, barY + 1, 0x44FFFFFF);
        }
        if (canSeek) {
            int knobX = Math.max(barX + 1, Math.min(barX + barW - 2, barX + fillW));
            int knobCol = (hovered || dragRatio != null) ? 0xFFFFFFFF : THUMB_GOLD;
            graphics.fill(knobX - 2, barY - 2, knobX + 2, barY + barH + 2, knobCol);
        }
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
