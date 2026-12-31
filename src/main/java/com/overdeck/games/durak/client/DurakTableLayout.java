package com.overdeck.games.durak.client;

import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.games.durak.engine.DurakClientSnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Durak-specific edge-only HUD layout coordinates and tooltip hit-box records
 * built on top of {@link TableGeometry}. All gameplay cards are rendered in 3D on the table.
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

    TableGeometry geo;
    int panelTop;
    int actionBtnW;
    int actionBtnH;
    int actionGap;
    int actionBtnX;
    int actionBottomY;
    int buttonsStartY;
    int finY;
    TableGeometry.RectHitBox topPillBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);

    void recompute(TableGeometry geometry) {
        this.geo = geometry;
        this.panelTop = geometry.centerY - LOBBY_PANEL_H / 2 + 6;

        // Place contextual gameplay action buttons neatly anchored to bottom-right
        this.actionBtnW = geometry.compactLayout ? 72 : 80;
        this.actionBtnH = 19;
        this.actionGap = 22;
        this.actionBtnX = geometry.screenW - this.actionBtnW - 10;
        this.actionBottomY = Math.max(40, geometry.screenH - 28);
        this.buttonsStartY = Math.max(30, this.actionBottomY - this.actionGap * 2);

        this.finY = Math.max(geometry.centerY + 40, geometry.screenH - 32);
    }

    Map<UUID, float[]> computeEdgeOpponentCoords(DurakClientSnapshot snap) {
        Map<UUID, float[]> map = new HashMap<>();
        List<DurakClientSnapshot.PlayerPublicInfo> players = snap.players();
        if (players.isEmpty()) {
            return map;
        }

        int viewerIdx = -1;
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).uuid().equals(snap.viewerUuid())) {
                viewerIdx = i;
                map.put(snap.viewerUuid(), new float[]{geo.centerX, geo.screenH - 52});
                break;
            }
        }

        List<UUID> opponents = new ArrayList<>();
        if (viewerIdx != -1) {
            for (int step = 1; step < players.size(); step++) {
                opponents.add(players.get((viewerIdx + step) % players.size()).uuid());
            }
        } else {
            for (DurakClientSnapshot.PlayerPublicInfo p : players) {
                opponents.add(p.uuid());
            }
        }

        float cx = 56.0F;
        float startY = snap.spectator() ? 60.0F : 42.0F;
        float pitchY = 36.0F;
        for (int i = 0; i < opponents.size(); i++) {
            map.put(opponents.get(i), new float[]{cx, startY + i * pitchY});
        }
        return map;
    }
}
