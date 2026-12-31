package com.overdeck.core.client.render;

/**
 * Shared adaptive 3D hand fan layout math supporting single-row fans for small hands
 * and staggered two-row layouts for large hands (up to 36+ cards), plus hover spread
 * and card-plane lift/pop offsets.
 */
public final class HandFanLayout {
    public static final int TWO_ROW_THRESHOLD = 12;

    public record CardPose(float x, float y, float z,
                           float yawDeg, float tiltXDeg, float scale,
                           int row, int colInRow, int rowCount) {
    }

    private HandFanLayout() {
    }

    public static int rowOf(int index, int count) {
        if (count <= TWO_ROW_THRESHOLD) {
            return 0;
        }
        int backCount = (count + 1) / 2;
        return index < backCount ? 0 : 1;
    }

    public static float computeTargetSpread(int index, int hoveredIndex, int count, float baseScale) {
        if (hoveredIndex < 0 || index == hoveredIndex || count <= 1) {
            return 0.0F;
        }
        if (rowOf(index, count) != rowOf(hoveredIndex, count)) {
            return 0.0F;
        }
        int dist = index - hoveredIndex;
        int abs = Math.abs(dist);
        float sign = dist > 0 ? 1.0F : -1.0F;
        if (abs == 1) {
            return sign * 0.085F * baseScale;
        }
        if (abs == 2) {
            return sign * 0.040F * baseScale;
        }
        if (abs == 3) {
            return sign * 0.015F * baseScale;
        }
        return 0.0F;
    }

    public static CardPose computeCardPose(int index,
                                           int count,
                                           float cardH,
                                           float baseX,
                                           float baseY,
                                           float baseZ,
                                           float baseYawDeg,
                                           float tiltXDeg,
                                           float baseScale,
                                           float hideOffsetY,
                                           float lift,
                                           float frontPop,
                                           float spreadX,
                                           float hoverScale) {
        boolean twoRows = count > TWO_ROW_THRESHOLD;
        int row;
        int col;
        int rowCount;
        if (!twoRows) {
            row = 0;
            col = index;
            rowCount = count;
        } else {
            int backCount = (count + 1) / 2;
            if (index < backCount) {
                row = 0;
                col = index;
                rowCount = backCount;
            } else {
                row = 1;
                col = index - backCount;
                rowCount = count - backCount;
            }
        }

        float densityScale = count <= 16 ? 1.0F : Math.max(0.80F, 1.0F - (count - 16) * 0.011F);
        float span;
        if (!twoRows) {
            span = (rowCount <= 8
                    ? Math.min(1.56F, 0.24F * Math.max(1, rowCount - 1))
                    : Math.min(2.16F, 0.205F * Math.max(1, rowCount - 1))) * baseScale;
        } else {
            span = Math.min(2.36F, 0.215F * Math.max(1, rowCount - 1)) * baseScale;
        }

        float norm = rowCount <= 1 ? 0.0F : ((float) col / (rowCount - 1)) - 0.5F;
        float maxFanDeg = twoRows ? 14.0F : Math.min(24.0F, Math.max(0.0F, (rowCount - 1) * 3.8F));
        float fanYawDeg = -norm * maxFanDeg;

        double tiltRad = Math.toRadians(tiltXDeg);
        float cosT = (float) Math.cos(tiltRad);
        float sinT = (float) Math.sin(tiltRad);

        float upOffset = lift;
        float normalOffset = col * 0.0028F + frontPop;
        if (twoRows) {
            if (row == 0) {
                upOffset += cardH * baseScale * densityScale * 0.56F;
            } else {
                upOffset -= cardH * baseScale * densityScale * 0.12F;
                normalOffset += 0.026F;
            }
        }

        float hx = norm * span + spreadX;
        float hy = upOffset * sinT + normalOffset * cosT;
        float hz = norm * norm * (twoRows ? 0.08F : 0.13F) - upOffset * cosT + normalOffset * sinT;

        double rad = Math.toRadians(baseYawDeg);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float rx = hx * cos + hz * sin;
        float rz = -hx * sin + hz * cos;

        float lx = baseX + rx;
        float ly = baseY + hy + hideOffsetY;
        float lz = baseZ + rz;
        float totalYaw = baseYawDeg + fanYawDeg;
        float finalScale = baseScale * densityScale * hoverScale;
        return new CardPose(lx, ly, lz, totalYaw, tiltXDeg, finalScale, row, col, rowCount);
    }
}
