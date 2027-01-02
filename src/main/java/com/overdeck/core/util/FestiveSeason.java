package com.overdeck.core.util;

import java.time.LocalDate;
import java.time.Month;

/**
 * Seasonal calendar helper for automatic New Year / winter holiday theming
 * (active every year from December 20 through January 31 inclusive).
 */
public final class FestiveSeason {
    private static final long CACHE_TTL_MS = 60_000L;
    private static volatile long lastCheckMs = Long.MIN_VALUE;
    private static volatile boolean cachedResult = false;

    private FestiveSeason() {
    }

    public static boolean isNewYearSeason() {
        long now = System.currentTimeMillis();
        if (lastCheckMs != Long.MIN_VALUE && (now - lastCheckMs) < CACHE_TTL_MS) {
            return cachedResult;
        }
        LocalDate today = LocalDate.now();
        Month month = today.getMonth();
        int day = today.getDayOfMonth();
        boolean festive = (month == Month.DECEMBER && day >= 20) || (month == Month.JANUARY && day <= 31);
        cachedResult = festive;
        lastCheckMs = now;
        return festive;
    }
}
