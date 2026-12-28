package com.tratocerto.app;

import com.tratocerto.domain.BusinessTime;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Configuração compartilhada de relógio fixo ({@code 2026-11-10 12:00 America/Sao_Paulo}) para
 * permitir o reuso do {@code ApplicationContext} em cache entre as suítes de integração (F7-22).
 */
@TestConfiguration
class FixedBusinessClockTestConfig {

    static final LocalDate AS_OF_DATE = LocalDate.of(2026, 11, 10);
    static final Instant AS_OF_INSTANT =
            AS_OF_DATE.atTime(12, 0).atZone(BusinessTime.ZONE_ID).toInstant();

    @Bean
    @Primary
    Clock fixedBusinessClock() {
        return Clock.fixed(AS_OF_INSTANT, BusinessTime.ZONE_ID);
    }
}
