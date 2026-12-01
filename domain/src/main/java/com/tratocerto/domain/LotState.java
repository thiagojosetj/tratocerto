package com.tratocerto.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Estado pontual de um lote de animais em uma data de referência, com cálculo determinístico de peso futuro. */
public record LotState(
        String lotId,
        StockKey stockKey,
        int headCount,
        Mass averageWeight,
        Mass dailyWeightGain,
        LocalDate weightReferenceDate) {

    /** Valida invariantes do estado do lote. */
    public LotState {
        Preconditions.requireNonBlank(lotId, "lotId");
        Preconditions.requireNonNull(stockKey, "stockKey");
        Preconditions.requireNonNegative(headCount, "headCount");
        Preconditions.requireNonNull(averageWeight, "averageWeight");
        Preconditions.requireNonNull(dailyWeightGain, "dailyWeightGain");
        Preconditions.requireNonNull(weightReferenceDate, "weightReferenceDate");
    }

    /**
     * Projeta o peso médio individual do lote na data informada ({@code peso_inicial + GMD * dias_decorridos}).
     *
     * @param date data igual ou posterior a {@link #weightReferenceDate()}
     * @return peso vivo médio projetado na data
     */
    public Mass weightOn(LocalDate date) {
        LocalDate validDate = Preconditions.requireNonNull(date, "date");
        if (validDate.isBefore(weightReferenceDate)) {
            throw new IllegalArgumentException("date must not precede weightReferenceDate");
        }
        long elapsedDays = ChronoUnit.DAYS.between(weightReferenceDate, validDate);
        return averageWeight.plus(dailyWeightGain.times(elapsedDays));
    }
}
