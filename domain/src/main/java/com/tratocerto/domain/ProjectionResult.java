package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Resultado completo da projeção de duração de estoque, sempre rotulado como projeção e acompanhado da sua base (§2).
 */
public record ProjectionResult(
        StockKey stockKey,
        ProjectionStatus status,
        ReorderAlertLevel alertLevel,
        boolean adLibitum,
        Optional<Integer> minDaysRemaining,
        Optional<Integer> maxDaysRemaining,
        Optional<LocalDate> earliestDepletionDate,
        Optional<LocalDate> latestDepletionDate,
        Optional<LocalDate> reorderDate,
        ProjectionBasis basis,
        String summaryNotePtBr) {

    /** Valida invariantes de projeção e coerência de faixa ad libitum. */
    public ProjectionResult {
        Preconditions.requireNonNull(stockKey, "stockKey");
        Preconditions.requireNonNull(status, "status");
        Preconditions.requireNonNull(alertLevel, "alertLevel");
        Preconditions.requireNonNull(minDaysRemaining, "minDaysRemaining");
        Preconditions.requireNonNull(maxDaysRemaining, "maxDaysRemaining");
        Preconditions.requireNonNull(earliestDepletionDate, "earliestDepletionDate");
        Preconditions.requireNonNull(latestDepletionDate, "latestDepletionDate");
        Preconditions.requireNonNull(reorderDate, "reorderDate");
        Preconditions.requireNonNull(basis, "basis");
        Preconditions.requireNonBlank(summaryNotePtBr, "summaryNotePtBr");
        if (minDaysRemaining.isPresent()
                && maxDaysRemaining.isPresent()
                && minDaysRemaining.get() > maxDaysRemaining.get()) {
            throw new IllegalArgumentException("minDaysRemaining must not exceed maxDaysRemaining");
        }
    }

    /**
     * Formata os dias restantes em português: faixa explícita para consumo livre ou valor estimado para controlado.
     *
     * @return resumo textual rotulado como projeção
     */
    public String formatDaysRemainingPtBr() {
        if (status != ProjectionStatus.PROJECTED) {
            return status.labelPtBr();
        }
        int minDays = minDaysRemaining.orElseThrow();
        if (adLibitum) {
            if (maxDaysRemaining.isPresent()) {
                return "Projeção: entre " + minDays + " e " + maxDaysRemaining.get() + " dias";
            }
            return "Projeção: a partir de " + minDays + " dias";
        }
        return "Projeção: ≈" + minDays + (minDays == 1 ? " dia" : " dias");
    }
}
