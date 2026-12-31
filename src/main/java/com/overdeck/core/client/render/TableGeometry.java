package com.overdeck.core.client.render;

import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared tabletop palette constants, hit-box record, circular 1:1 table geometry,
 * and shared chrome (slider, emote button/picker, music modal & bottom mini-player) coordinates.
 */
public final class TableGeometry {
    public static final int WOOD_DARK = 0xFF3E2716;
    public static final int WOOD_MID = 0xFF6B4423;
    public static final int WOOD_HIGHLIGHT = 0xFF9C6B3B;
    public static final int FELT_DARK = 0xFF144524;
    public static final int FELT_MID = 0xFF1C5D32;
    public static final int FELT_INNER = 0xFF226B3B;
    public static final int GOLD_TRIM = 0xFFCFA24A;

    public static final int MUSIC_MODAL_W = 340;
    public static final int MUSIC_MODAL_H = 196;

    public static final int EMOTE_COLS = 4;
    public static final int EMOTE_ROWS = 4;
    public static final int EMOTE_CELL_SIZE = 28;
    public static final int EMOTE_PAD = 4;
    public static final int EMOTE_PANEL_W = EMOTE_COLS * EMOTE_CELL_SIZE + EMOTE_PAD * 2 + 8;
    public static final int EMOTE_PANEL_H = EMOTE_ROWS * EMOTE_CELL_SIZE + EMOTE_PAD * 2 + 8;

    public record RectHitBox(int x, int y, int w, int h) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public int screenW;
    public int screenH;
    public int centerX;
    public int centerY;
    public int radiusX;
    public int radiusY;
    public boolean compactLayout;

    public int cameraBtnX;
    public int cameraBtnY;
    public int cameraBtnW = 96;
    public int cameraBtnH = 16;

    public int dockBtnSize = 20;
    public int dockGap = 4;
    public int dockRightX;
    public int dockY = 6;

    public int sliderX;
    public int sliderY;
    public int sliderW = 74;
    public int sliderH = 14;

    public int emoteBtnX;
    public int emoteBtnY;
    public int emoteBtnW = 22;
    public int emoteBtnH = 22;
    public int emotePickerX;
    public int emotePickerY;

    public int musicBtnX;
    public int musicBtnY;
    public int musicBtnW = 66;
    public int musicBtnH = 18;
    public int musicModalX;
    public int musicModalY;

    public int modalBarX;
    public int modalBarY;
    public int modalBarW;
    public int modalBarH = 8;

    public int bottomMusicX;
    public int bottomMusicY;
    public int bottomMusicW;
    public int bottomMusicH = 20;
    public RectHitBox bottomBackBtn;
    public RectHitBox bottomPlayBtn;
    public RectHitBox bottomFwdBtn;
    public int bottomBarX;
    public int bottomBarY;
    public int bottomBarW;
    public int bottomBarH = 6;

    public void recompute(int screenWidth, int screenHeight) {
        this.screenW = screenWidth;
        this.screenH = screenHeight;
        this.centerX = screenWidth / 2;

        int topStripH = 22;
        int bottomStripH = 28;
        int availH = screenHeight - topStripH - bottomStripH;
        this.centerY = topStripH + availH / 2;

        // True 1:1 circular table
        int maxR = Math.min(availH / 2, (screenWidth - 130) / 2);
        int r = Mth.clamp(maxR, 94, 184);
        this.radiusX = r;
        this.radiusY = r;
        this.compactLayout = r < 142;

        this.cameraBtnW = this.compactLayout ? 86 : 96;
        this.cameraBtnH = 16;
        this.cameraBtnX = 8;
        this.cameraBtnY = 4;

        this.dockBtnSize = 20;
        this.dockGap = 4;
        this.dockRightX = screenWidth - 8;
        this.dockY = 6;

        this.sliderW = 128;
        this.sliderH = 15;
        this.sliderX = screenWidth - this.sliderW - 12;
        this.sliderY = this.dockY + this.dockBtnSize + 8;

        this.emoteBtnW = 22;
        this.emoteBtnH = 22;
        this.emoteBtnX = 8;
        this.emoteBtnY = Math.max(8, screenHeight - 30);

        this.emotePickerX = 8;
        this.emotePickerY = Mth.clamp(
                this.emoteBtnY - EMOTE_PANEL_H - 4,
                6,
                Math.max(6, screenHeight - EMOTE_PANEL_H - 6));

        this.musicBtnW = 66;
        this.musicBtnH = 18;
        this.musicBtnX = screenWidth - this.musicBtnW - 10;
        this.musicBtnY = Math.max(8, screenHeight - 26);
        this.musicModalX = this.centerX - MUSIC_MODAL_W / 2;
        this.musicModalY = this.centerY - MUSIC_MODAL_H / 2;

        this.modalBarX = this.musicModalX + 70;
        this.modalBarY = this.musicModalY + 72;
        this.modalBarW = MUSIC_MODAL_W - 92;
        this.modalBarH = 4;

        this.bottomMusicW = Mth.clamp(screenWidth - 172, 160, 290);
        this.bottomMusicH = 20;
        this.bottomMusicX = this.centerX - this.bottomMusicW / 2;
        this.bottomMusicY = Math.max(8, screenHeight - 27);
        this.bottomBackBtn = new RectHitBox(bottomMusicX + 4, bottomMusicY + 3, 18, 14);
        this.bottomPlayBtn = new RectHitBox(bottomMusicX + 24, bottomMusicY + 3, 18, 14);
        this.bottomFwdBtn = new RectHitBox(bottomMusicX + 44, bottomMusicY + 3, 18, 14);
        this.bottomBarX = bottomMusicX + 98;
        this.bottomBarY = bottomMusicY + 7;
        this.bottomBarW = Math.max(40, bottomMusicW - 134);
        this.bottomBarH = 6;
    }

    public static int pulseColor(int c1, int c2, float t) {
        int r = Math.round(((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
        int g = Math.round(((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
        int b = Math.round((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public Map<UUID, float[]> computeCircularSeatCoords(List<UUID> playerIds, UUID viewerUuid) {
        Map<UUID, float[]> map = new HashMap<>();
        if (playerIds.isEmpty()) {
            return map;
        }

        int viewerIdx = playerIds.indexOf(viewerUuid);
        List<UUID> opponents = new ArrayList<>();
        boolean spectatorView = (viewerIdx == -1);
        if (!spectatorView) {
            map.put(viewerUuid, new float[]{centerX, centerY + radiusY - 38});
            for (int step = 1; step < playerIds.size(); step++) {
                opponents.add(playerIds.get((viewerIdx + step) % playerIds.size()));
            }
        } else {
            opponents.addAll(playerIds);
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
            map.put(opponents.get(i), new float[]{sx, sy});
        }
        return map;
    }

    private static double[] computeCircularAnglesDeg(int count, boolean spectatorView) {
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
}
