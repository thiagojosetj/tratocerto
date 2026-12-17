package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Período individual (fechado por conferência física ou em aberto até {@code asOfDate}) comparando os três pilares
 * de consumo: projetado pela loja/padrão, declarado no cliente e medido fisicamente.
 */
public record ConsumptionComparisonPeriod(
        int periodIndex,
        boolean openPeriod,
        LocalDate startDate,
        LocalDate endDate,
        long elapsedDays,
        long activeHerdDays,
        long headDays,
        ComparisonPeriodStatus status,
        MetricPillarConsumption storeProjected,
        MetricPillarConsumption clientDeclared,
        MeasuredConsumption measured,
        Optional<ConsumptionVariance> measuredVsStoreVariance,
        Optional<ConsumptionVariance> measuredVsClientVariance) {

    /** Valida consistência temporal e de referências do período comparativo. */
    public ConsumptionComparisonPeriod {
        Preconditions.requirePositive(periodIndex, "periodIndex");
        Preconditions.requireNonNull(startDate, "startDate");
        Preconditions.requireNonNull(endDate, "endDate");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate must not precede startDate");
        }
        Preconditions.requireNonNegative(elapsedDays, "elapsedDays");
        Preconditions.requireNonNegative(activeHerdDays, "activeHerdDays");
        Preconditions.requireNonNegative(headDays, "headDays");
        Preconditions.requireNonNull(status, "status");
        Preconditions.requireNonNull(storeProjected, "storeProjected");
        Preconditions.requireNonNull(clientDeclared, "clientDeclared");
        Preconditions.requireNonNull(measured, "measured");
        Preconditions.requireNonNull(measuredVsStoreVariance, "measuredVsStoreVariance");
        Preconditions.requireNonNull(measuredVsClientVariance, "measuredVsClientVariance");
    }
}
