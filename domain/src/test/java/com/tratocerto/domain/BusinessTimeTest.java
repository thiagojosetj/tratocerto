package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class BusinessTimeTest {

    @Test
    void usesAmericaSaoPauloAsCanonicalBusinessZone() {
        assertEquals(ZoneId.of("America/Sao_Paulo"), BusinessTime.ZONE_ID);
    }

    @Test
    void usesBusinessZoneInsteadOfUtcForDayBoundary() {
        // 2026-03-15T23:30:00Z em UTC equivale a 2026-03-15T20:30:00-03:00 em America/Sao_Paulo.
        Clock beforeMidnightInSaoPaulo = Clock.fixed(Instant.parse("2026-03-15T23:30:00Z"), ZoneId.of("UTC"));
        assertEquals(LocalDate.of(2026, 3, 15), BusinessTime.today(beforeMidnightInSaoPaulo));

        // 2026-03-16T02:30:00Z em UTC equivale a 2026-03-15T23:30:00-03:00 em America/Sao_Paulo (ainda dia 15).
        Clock utcNextDaySaoPauloStillPrevious = Clock.fixed(Instant.parse("2026-03-16T02:30:00Z"), ZoneId.of("UTC"));
        assertEquals(LocalDate.of(2026, 3, 15), BusinessTime.today(utcNextDaySaoPauloStillPrevious));

        // 2026-03-16T03:00:00Z em UTC equivale a 2026-03-16T00:00:00-03:00 em America/Sao_Paulo.
        Clock saoPauloMidnight = Clock.fixed(Instant.parse("2026-03-16T03:00:00Z"), ZoneId.of("UTC"));
        assertEquals(LocalDate.of(2026, 3, 16), BusinessTime.today(saoPauloMidnight));
    }

    @Test
    void rejectsNullClock() {
        IllegalArgumentException exception =
                assertThrows(IllegalArgumentException.class, () -> BusinessTime.today(null));
        assertEquals("clock must not be null", exception.getMessage());
    }
}
