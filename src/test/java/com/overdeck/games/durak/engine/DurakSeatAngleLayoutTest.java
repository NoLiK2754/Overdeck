package com.overdeck.games.durak.engine;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DurakSeatAngleLayoutTest {
    private static final double EPS = 1e-4;

    private static double deg(float rad) {
        double d = Math.toDegrees(rad) % 360.0;
        if (d < 0.0) {
            d += 360.0;
        }
        return d;
    }

    @Test
    void oneHumanTwoBotsEvenlySpacedClockwise() {
        UUID h1 = UUID.randomUUID();
        UUID b1 = UUID.randomUUID();
        UUID b2 = UUID.randomUUID();
        float[] angles = DurakSeatAngleLayout.computeSeatAngles(
                List.of(h1, b1, b2),
                Map.of(h1, (float) Math.toRadians(90.0))
        );

        assertEquals(90.0, deg(angles[0]), EPS);
        assertEquals(210.0, deg(angles[1]), EPS);
        assertEquals(330.0, deg(angles[2]), EPS);
    }

    @Test
    void twoHumansTwoBotsFillOpenClockwiseArc() {
        UUID h1 = UUID.randomUUID();
        UUID h2 = UUID.randomUUID();
        UUID b1 = UUID.randomUUID();
        UUID b2 = UUID.randomUUID();
        float[] angles = DurakSeatAngleLayout.computeSeatAngles(
                List.of(h1, h2, b1, b2),
                Map.of(
                        h1, (float) Math.toRadians(0.0),
                        h2, (float) Math.toRadians(180.0)
                )
        );

        assertEquals(0.0, deg(angles[0]), EPS);
        assertEquals(180.0, deg(angles[1]), EPS);
        assertEquals(240.0, deg(angles[2]), EPS);
        assertEquals(300.0, deg(angles[3]), EPS);
    }

    @Test
    void botBetweenTwoHumansCenteredInArc() {
        UUID h1 = UUID.randomUUID();
        UUID b1 = UUID.randomUUID();
        UUID h2 = UUID.randomUUID();
        float[] angles = DurakSeatAngleLayout.computeSeatAngles(
                List.of(h1, b1, h2),
                Map.of(
                        h1, (float) Math.toRadians(0.0),
                        h2, (float) Math.toRadians(240.0)
                )
        );

        assertEquals(0.0, deg(angles[0]), EPS);
        assertEquals(120.0, deg(angles[1]), EPS);
        assertEquals(240.0, deg(angles[2]), EPS);
    }

    @Test
    void zeroHumansDistributesBotsEvenly() {
        UUID b1 = UUID.randomUUID();
        UUID b2 = UUID.randomUUID();
        UUID b3 = UUID.randomUUID();
        float[] angles = DurakSeatAngleLayout.computeSeatAngles(List.of(b1, b2, b3), Map.of());

        assertEquals(90.0, deg(angles[0]), EPS);
        assertEquals(210.0, deg(angles[1]), EPS);
        assertEquals(330.0, deg(angles[2]), EPS);
    }
}
