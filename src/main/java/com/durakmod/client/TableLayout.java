package com.durakmod.client;

import com.durakmod.game.Card;
import com.durakmod.game.ClientGameSnapshot;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared palette constants, hit-box records, round-table geometry, and seat/slot/hand coordinate calculators.
 */
final class TableLayout {
    static final int WOOD_DARK = 0xFF3E2716;
    static final int WOOD_MID = 0xFF6B4423;
    static final int WOOD_HIGHLIGHT = 0xFF9C6B3B;
    static final int FELT_DARK = 0xFF144524;
    static final int FELT_MID = 0xFF1C5D32;
    static final int FELT_INNER = 0xFF226B3B;
    static final int GOLD_TRIM = 0xFFCFA24A;

    static final int COL_ATTACK_BRIGHT = 0xFFFF9B33;
    static final int COL_ATTACK_BG = 0xCC6B2F08;
    static final int COL_DEFEND_BRIGHT = 0xFF45C4FF;
    static final int COL_DEFEND_BG = 0xCC0D3C5C;
    static final int COL_DRAW_BRIGHT = 0xFF5CE68A;
    static final int COL_DRAW_BG = 0xCC124A28;

    static final int LOBBY_PANEL_H = 166;
    static final int MUSIC_MODAL_W = 284;
    static final int MUSIC_MODAL_H = 152;

    record PlayerTooltipZone(int x, int y, int w, int h, ClientGameSnapshot.PlayerPublicInfo info) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    record CardHitBox(int x, int y, int w, int h, Card card) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    record SlotHitBox(int x, int y, int w, int h, int slotIndex, boolean defended) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    record RectHitBox(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    int screenW;
    int screenH;
    int centerX;
    int centerY;
    int radiusX;
    int radiusY;
    boolean compactLayout;

    int panelTop;
    int sliderX;
    int sliderY;
    int sliderW = 74;
    int sliderH = 14;

    int emoteBtnX;
    int emoteBtnY;
    int emoteBtnW = 58;
    int emoteBtnH = 18;
    int emotePickerX;
    int emotePickerY;

    int musicBtnX;
    int musicBtnY;
    int musicBtnW = 66;
    int musicBtnH = 18;
    int musicModalX;
    int musicModalY;

    // Modal progress track rect
    int modalBarX;
    int modalBarY;
    int modalBarW;
    int modalBarH = 8;

    // Bottom mini-player bar under player hand cards (between Emotes and Music buttons)
    int bottomMusicX;
    int bottomMusicY;
    int bottomMusicW;
    int bottomMusicH = 20;
    RectHitBox bottomBackBtn;
    RectHitBox bottomPlayBtn;
    RectHitBox bottomFwdBtn;
    int bottomBarX;
    int bottomBarY;
    int bottomBarW;
    int bottomBarH = 6;

    int deckCenterX;
    int deckCenterY;
    int discardCenterX;
    int discardTopY;
    int discardCardW;
    int discardCardH;

    int actionBtnW;
    int actionBtnH;
    int actionGap;
    int actionBtnX;
    int buttonsStartY;
    int finY;

    void recompute(int screenWidth, int screenHeight) {
        this.screenW = screenWidth;
        this.screenH = screenHeight;
        this.centerX = screenWidth / 2;

        // Reserve a clean top HUD strip for the centered game info bar and bottom strip for the mini-player bar
        int topStripH = 22;
        int bottomStripH = 28;
        int availH = screenHeight - topStripH - bottomStripH;
        this.centerY = topStripH + availH / 2;

        // True 1:1 circular table (no squishing!)
        int maxR = Math.min(availH / 2, (screenWidth - 130) / 2);
        int r = Mth.clamp(maxR, 94, 184);
        this.radiusX = r;
        this.radiusY = r;
        this.compactLayout = r < 142;

        this.panelTop = this.centerY - LOBBY_PANEL_H / 2 + 6;

        this.sliderW = 74;
        this.sliderH = 14;
        this.sliderX = screenWidth - this.sliderW - 8;
        this.sliderY = 4;

        this.emoteBtnW = 58;
        this.emoteBtnH = 18;
        this.emoteBtnX = 10;
        this.emoteBtnY = Math.max(8, screenHeight - 26);

        this.emotePickerX = 10;
        this.emotePickerY = Mth.clamp(
                this.emoteBtnY - TableEmoteController.EMOTE_PANEL_H - 4,
                6,
                Math.max(6, screenHeight - TableEmoteController.EMOTE_PANEL_H - 6));

        this.musicBtnW = 66;
        this.musicBtnH = 18;
        this.musicBtnX = screenWidth - this.musicBtnW - 10;
        this.musicBtnY = Math.max(8, screenHeight - 26);
        this.musicModalX = this.centerX - MUSIC_MODAL_W / 2;
        this.musicModalY = this.centerY - MUSIC_MODAL_H / 2;

        this.modalBarX = this.musicModalX + 46;
        this.modalBarY = this.musicModalY + 51;
        this.modalBarW = MUSIC_MODAL_W - 92;
        this.modalBarH = 8;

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

        this.deckCenterX = this.centerX - Math.round(r * 0.62F);
        this.deckCenterY = this.centerY - 4;

        this.discardCenterX = this.centerX + Math.round(r * 0.64F);
        this.discardCardW = compactLayout ? 24 : 28;
        this.discardCardH = compactLayout ? 34 : 38;
        this.discardTopY = this.centerY - (compactLayout ? 40 : 50);

        this.actionBtnW = compactLayout ? 56 : 64;
        this.actionBtnH = compactLayout ? 16 : 18;
        this.actionGap = compactLayout ? 19 : 21;
        this.actionBtnX = this.discardCenterX - this.actionBtnW / 2;
        this.buttonsStartY = this.discardTopY + this.discardCardH + 16;

        this.finY = Math.max(centerY + 40, screenHeight - 32);
    }

    static int pulseColor(int c1, int c2, float t) {
        int r = Math.round(((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
        int g = Math.round(((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
        int b = Math.round((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    Map<UUID, float[]> computeAllSeatCoords(ClientGameSnapshot snap) {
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

    List<float[]> computeSlotCoords(int count) {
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

    Map<Integer, float[]> computeHandCardCoords(ClientGameSnapshot snap) {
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

    float computeArchY(int index, int count) {
        if (count <= 2) {
            return 0.0F;
        }
        float norm = ((float) index / (count - 1)) * 2.0F - 1.0F;
        return norm * norm * 6.0F;
    }
}
