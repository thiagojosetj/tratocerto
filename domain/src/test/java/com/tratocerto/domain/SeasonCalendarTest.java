package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.time.MonthDay;
import org.junit.jupiter.api.Test;

class SeasonCalendarTest {

    @Test
    void classifiesCentralBrazilWatersAndDryBoundariesCorrectly() {
        SeasonCalendar calendar = SeasonCalendar.centralBrazilDefault();

        assertEquals(Season.WATERS, calendar.seasonOn(LocalDate.of(2026, 4, 30)));
        assertEquals(Season.DRY, calendar.seasonOn(LocalDate.of(2026, 5, 1)));
        assertEquals(Season.DRY, calendar.seasonOn(LocalDate.of(2026, 9, 30)));
        assertEquals(Season.WATERS, calendar.seasonOn(LocalDate.of(2026, 10, 1)));
        assertEquals("Águas", Season.WATERS.labelPtBr());
        assertEquals("Seca", Season.DRY.labelPtBr());
    }

    @Test
    void supportsYearWrappingDrySeasonCalendar() {
        SeasonCalendar northeastLike = new SeasonCalendar(MonthDay.of(10, 1), MonthDay.of(3, 1));

        assertEquals(Season.WATERS, northeastLike.seasonOn(LocalDate.of(2026, 9, 30)));
        assertEquals(Season.DRY, northeastLike.seasonOn(LocalDate.of(2026, 10, 1)));
        assertEquals(Season.DRY, northeastLike.seasonOn(LocalDate.of(2026, 12, 31)));
        assertEquals(Season.DRY, northeastLike.seasonOn(LocalDate.of(2027, 2, 28)));
        assertEquals(Season.WATERS, northeastLike.seasonOn(LocalDate.of(2027, 3, 1)));
    }

    @Test
    void rejectsIdenticalSeasonStartsAndNullDate() {
        MonthDay same = MonthDay.of(5, 1);
        assertThrows(IllegalArgumentException.class, () -> new SeasonCalendar(same, same));
        assertThrows(
                IllegalArgumentException.class,
                () -> SeasonCalendar.centralBrazilDefault().seasonOn(null));
    }
}
