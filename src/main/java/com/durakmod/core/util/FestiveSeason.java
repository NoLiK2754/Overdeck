package com.durakmod.core.util;

import java.time.LocalDate;
import java.time.Month;

/**
 * Seasonal calendar helper for automatic New Year / winter holiday theming
 * (active every year from December 20 through January 31 inclusive).
 */
public final class FestiveSeason {
    private FestiveSeason() {
    }

    public static boolean isNewYearSeason() {
        LocalDate today = LocalDate.now();
        Month month = today.getMonth();
        int day = today.getDayOfMonth();
        return (month == Month.DECEMBER && day >= 20) || (month == Month.JANUARY && day <= 31);
    }
}
