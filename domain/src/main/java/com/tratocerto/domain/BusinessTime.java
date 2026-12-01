package com.tratocerto.domain;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/** Relógio e fuso de negócio canônicos do TratoCerto ({@code America/Sao_Paulo}). */
public final class BusinessTime {

    /** Fuso horário oficial de negócio adotado para virada de dia e projeções. */
    public static final ZoneId ZONE_ID = ZoneId.of("America/Sao_Paulo");

    private BusinessTime() {}

    /**
     * Retorna a data corrente no fuso de negócio ({@code America/Sao_Paulo}) a partir de um relógio explícito.
     *
     * @param clock relógio de referência
     * @return data civil correspondente no fuso de negócio
     */
    public static LocalDate today(Clock clock) {
        Clock validClock = Preconditions.requireNonNull(clock, "clock");
        return LocalDate.now(validClock.withZone(ZONE_ID));
    }
}
