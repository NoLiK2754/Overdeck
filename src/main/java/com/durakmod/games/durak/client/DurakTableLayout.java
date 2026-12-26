package com.durakmod.games.durak.client;

import com.durakmod.core.card.Card;
import com.durakmod.core.client.render.TableGeometry;
import com.durakmod.games.durak.engine.DurakClientSnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Durak-specific layout coordinates and hit-box records built on top of {@link TableGeometry}.
 */
final class DurakTableLayout {
    static final int COL_ATTACK_BRIGHT = 0xFFFF9B33;
    static final int COL_ATTACK_BG = 0xCC6B2F08;
    static final int COL_DEFEND_BRIGHT = 0xFF45C4FF;
    static final int COL_DEFEND_BG = 0xCC0D3C5C;
    static final int COL_DRAW_BRIGHT = 0xFF5CE68A;
    static final int COL_DRAW_BG = 0xCC124A28;

    static final int LOBBY_PANEL_H = 166;

    record PlayerTooltipZone(int x, int y, int w, int h, DurakClientSnapshot.PlayerPublicInfo info) {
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

    TableGeometry geo;
    int panelTop;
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

    void recompute(TableGeometry geometry) {
        this.geo = geometry;
        int r = geometry.radiusX;
        this.panelTop = geometry.centerY - LOBBY_PANEL_H / 2 + 6;
        this.deckCenterX = geometry.centerX - Math.round(r * 0.62F);
        this.deckCenterY = geometry.centerY - 4;

        this.discardCenterX = geometry.centerX + Math.round(r * 0.64F);
        this.discardCardW = geometry.compactLayout ? 24 : 28;
        this.discardCardH = geometry.compactLayout ? 34 : 38;
        this.discardTopY = geometry.centerY - (geometry.compactLayout ? 40 : 50);

        this.actionBtnW = geometry.compactLayout ? 56 : 64;
        this.actionBtnH = geometry.compactLayout ? 16 : 18;
        this.actionGap = geometry.compactLayout ? 19 : 21;
        this.actionBtnX = this.discardCenterX - this.actionBtnW / 2;
        this.buttonsStartY = this.discardTopY + this.discardCardH + 16;

        this.finY = Math.max(geometry.centerY + 40, geometry.screenH - 32);
    }

    Map<UUID, float[]> computeAllSeatCoords(DurakClientSnapshot snap) {
        List<UUID> ids = new ArrayList<>(snap.players().size());
        for (DurakClientSnapshot.PlayerPublicInfo p : snap.players()) {
            ids.add(p.uuid());
        }
        return geo.computeCircularSeatCoords(ids, snap.viewerUuid());
    }

    List<float[]> computeSlotCoords(int count) {
        List<float[]> out = new ArrayList<>(count);
        if (count == 0) {
            return out;
        }
        int cardW = geo.compactLayout ? 36 : 40;
        int cardH = geo.compactLayout ? 52 : 58;
        int offsetDefX = 9;
        int offsetDefY = 11;

        int cols = count <= 3 ? count : (count == 4 ? 2 : 3);
        int rows = (count + cols - 1) / cols;
        int slotPitchX = cardW + offsetDefX + 10;
        int slotPitchY = cardH + offsetDefY + 6;

        int cy = geo.centerY - 6;
        for (int i = 0; i < count; i++) {
            int row = i / cols;
            int col = i % cols;
            int rowCount = (row == rows - 1) ? (count - row * cols) : cols;

            int rowWidth = rowCount * slotPitchX - 10;
            int sx = geo.centerX - rowWidth / 2 + col * slotPitchX;
            int sy = cy - (rows * slotPitchY - 6) / 2 + row * slotPitchY;
            out.add(new float[]{sx + cardW * 0.5F, sy + cardH * 0.5F});
        }
        return out;
    }

    Map<Integer, float[]> computeHandCardCoords(DurakClientSnapshot snap) {
        Map<Integer, float[]> map = new HashMap<>();
        List<Card> hand = snap.myHand();
        if (hand.isEmpty()) {
            return map;
        }
        int cardW = geo.compactLayout ? 40 : 44;
        int cardH = geo.compactLayout ? 58 : 64;
        int count = hand.size();
        int maxFanWidth = Math.max(120, Math.min(Math.round(geo.radiusX * 1.55F), 340));
        int spacing = count <= 1 ? 0 : Math.min(cardW + 4, Math.max(13, (maxFanWidth - cardW) / (count - 1)));

        int totalW = cardW + (count - 1) * spacing;
        int startX = geo.centerX - totalW / 2;
        int baseY = geo.centerY + geo.radiusY - cardH - 6;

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
