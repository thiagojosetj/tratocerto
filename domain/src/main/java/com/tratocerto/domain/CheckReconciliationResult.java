package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Relatório detalhado da comparação entre o estoque projetado e uma conferência física real (§2.4 e §2.5).
 */
public record CheckReconciliationResult(
        CheckReconciliationStatus status,
        LocalDate fromDate,
        LocalDate checkDate,
        Mass expectedMass,
        Mass countedMass,
        long differenceGrams,
        Optional<Long> projectedAvgGramsPerHeadPerDay,
        Optional<Long> measuredAvgGramsPerHeadPerDay,
        Optional<Long> divergenceBasisPoints,
        Optional<ConsumptionMetricProfile> recalibratedProfile,
        String explanationPtBr) {

    /** Valida campos obrigatórios do resultado de conciliação. */
    public CheckReconciliationResult {
        Preconditions.requireNonNull(status, "status");
        Preconditions.requireNonNull(fromDate, "fromDate");
        Preconditions.requireNonNull(checkDate, "checkDate");
        Preconditions.requireNonNull(expectedMass, "expectedMass");
        Preconditions.requireNonNull(countedMass, "countedMass");
        Preconditions.requireNonNull(projectedAvgGramsPerHeadPerDay, "projectedAvgGramsPerHeadPerDay");
        Preconditions.requireNonNull(measuredAvgGramsPerHeadPerDay, "measuredAvgGramsPerHeadPerDay");
        Preconditions.requireNonNull(divergenceBasisPoints, "divergenceBasisPoints");
        Preconditions.requireNonNull(recalibratedProfile, "recalibratedProfile");
        Preconditions.requireNonBlank(explanationPtBr, "explanationPtBr");
    }
}
