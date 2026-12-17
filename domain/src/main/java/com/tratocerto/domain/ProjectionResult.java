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
        return formatDaysRemainingPtBr(status, adLibitum, minDaysRemaining, maxDaysRemaining);
    }

    /**
     * Formata dias restantes de forma uniforme e honesta entre projeções e avisos internos.
     *
     * @param status estado estrutural da projeção
     * @param adLibitum {@code true} quando consumo livre exige faixa
     * @param minDaysRemaining menor duração projetada
     * @param maxDaysRemaining maior duração projetada quando fechada
     * @return texto rotulado como projeção
     */
    static String formatDaysRemainingPtBr(
            ProjectionStatus status,
            boolean adLibitum,
            Optional<Integer> minDaysRemaining,
            Optional<Integer> maxDaysRemaining) {
        if (status != ProjectionStatus.PROJECTED) {
            return status.labelPtBr();
        }
        int minDays = minDaysRemaining.orElseThrow();
        if (adLibitum) {
            if (maxDaysRemaining.isPresent()) {
                int maxDays = maxDaysRemaining.get();
                return "Projeção: entre " + minDays + " e " + maxDays + (maxDays == 1 ? " dia" : " dias");
            }
            return "Projeção: a partir de " + minDays + (minDays == 1 ? " dia" : " dias");
        }
        return "Projeção: ≈" + minDays + (minDays == 1 ? " dia" : " dias");
    }
}
