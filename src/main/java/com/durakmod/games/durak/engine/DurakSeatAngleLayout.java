package com.durakmod.games.durak.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure Java helper that assigns exact tabletop seat angles around the circle:
 * seated humans keep their physical chair angle, while bots fill the open clockwise arcs
 * between anchored humans in strict logical turn order.
 */
public final class DurakSeatAngleLayout {
    private static final double TWO_PI = Math.PI * 2.0;

    private DurakSeatAngleLayout() {
    }

    public static float[] computeSeatAngles(List<UUID> activePlayerIds, Map<UUID, Float> humanSeatAngles) {
        int n = activePlayerIds.size();
        float[] result = new float[n];
        if (n == 0) {
            return result;
        }

        List<Integer> anchored = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            UUID id = activePlayerIds.get(i);
            Float ang = humanSeatAngles != null ? humanSeatAngles.get(id) : null;
            if (ang != null && Float.isFinite(ang)) {
                result[i] = normalizeAngle(ang);
                anchored.add(i);
            }
        }

        if (anchored.isEmpty()) {
            double base = Math.PI * 0.5;
            for (int i = 0; i < n; i++) {
                result[i] = normalizeAngle(base + (TWO_PI * i) / n);
            }
            return result;
        }

        if (anchored.size() == 1) {
            int a0 = anchored.get(0);
            double ang0 = result[a0];
            for (int k = 1; k < n; k++) {
                int idx = (a0 + k) % n;
                result[idx] = normalizeAngle(ang0 + (TWO_PI * k) / n);
            }
            return result;
        }

        int m = anchored.size();
        for (int k = 0; k < m; k++) {
            int aStart = anchored.get(k);
            int aEnd = anchored.get((k + 1) % m);
            int runLen = (aEnd - aStart - 1 + n) % n;
            if (runLen <= 0) {
                continue;
            }
            double angStart = result[aStart];
            double angEnd = result[aEnd];
            double arc = positiveDelta(angStart, angEnd);
            if (arc <= 1e-4) {
                arc = TWO_PI;
            }
            for (int r = 1; r <= runLen; r++) {
                int idx = (aStart + r) % n;
                result[idx] = normalizeAngle(angStart + (arc * r) / (runLen + 1.0));
            }
        }

        return result;
    }

    public static double positiveDelta(double fromRad, double toRad) {
        double d = (toRad - fromRad) % TWO_PI;
        if (d < 0.0) {
            d += TWO_PI;
        }
        return d;
    }

    public static float normalizeAngle(double angleRad) {
        double a = angleRad % TWO_PI;
        if (a > Math.PI) {
            a -= TWO_PI;
        } else if (a <= -Math.PI) {
            a += TWO_PI;
        }
        return (float) a;
    }
}
