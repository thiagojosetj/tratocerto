package com.tratocerto.domain;

import java.time.LocalDate;
import java.time.MonthDay;

/**
 * Calendário configurável que determina a transição entre época das águas e época da seca.
 *
 * <p>Permite avaliar dia a dia se uma projeção cruza mudança de estação.
 */
public record SeasonCalendar(MonthDay drySeasonStart, MonthDay watersSeasonStart) {

    /** Valida que os marcos de início de seca e águas são distintos e não nulos. */
    public SeasonCalendar {
        Preconditions.requireNonNull(drySeasonStart, "drySeasonStart");
        Preconditions.requireNonNull(watersSeasonStart, "watersSeasonStart");
        if (drySeasonStart.equals(watersSeasonStart)) {
            throw new IllegalArgumentException("drySeasonStart and watersSeasonStart must differ");
        }
    }

    /**
     * Retorna o calendário de referência editável típico do Brasil Central (seca de 01/05 a 30/09; águas de 01/10 a
     * 30/04).
     *
     * @return calendário de referência
     */
    public static SeasonCalendar centralBrazilDefault() {
        return new SeasonCalendar(MonthDay.of(5, 1), MonthDay.of(10, 1));
    }

    /**
     * Determina a estação vigente na data civil informada.
     *
     * @param date data de negócio
     * @return {@link Season#DRY} ou {@link Season#WATERS}
     */
    public Season seasonOn(LocalDate date) {
        LocalDate validDate = Preconditions.requireNonNull(date, "date");
        MonthDay monthDay = MonthDay.from(validDate);
        boolean isDry;
        if (drySeasonStart.isBefore(watersSeasonStart)) {
            isDry = !monthDay.isBefore(drySeasonStart) && monthDay.isBefore(watersSeasonStart);
        } else {
            isDry = !monthDay.isBefore(drySeasonStart) || monthDay.isBefore(watersSeasonStart);
        }
        return isDry ? Season.DRY : Season.WATERS;
    }
}
