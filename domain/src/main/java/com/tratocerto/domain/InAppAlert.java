package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Aviso interno acionável gerado a partir da projeção diária e da política configurável de reposição (§2 e §3.4).
 */
public record InAppAlert(
        StockKey stockKey,
        InAppAlertCategory category,
        ReorderAlertLevel alertLevel,
        ProjectionStatus projectionStatus,
        LocalDate asOfDate,
        ReorderPolicy reorderPolicy,
        boolean adLibitum,
        Optional<Integer> minDaysRemaining,
        Optional<Integer> maxDaysRemaining,
        Optional<LocalDate> earliestDepletionDate,
        Optional<LocalDate> latestDepletionDate,
        Optional<LocalDate> reorderDate,
        ProjectionBasis basis,
        String headlinePtBr,
        String triggerBasisPtBr,
        String conditionFingerprint) {

    /** Valida invariantes obrigatórios do aviso interno e coerência da faixa ad libitum. */
    public InAppAlert {
        Preconditions.requireNonNull(stockKey, "stockKey");
        Preconditions.requireNonNull(category, "category");
        Preconditions.requireNonNull(alertLevel, "alertLevel");
        Preconditions.requireNonNull(projectionStatus, "projectionStatus");
        Preconditions.requireNonNull(asOfDate, "asOfDate");
        Preconditions.requireNonNull(reorderPolicy, "reorderPolicy");
        Preconditions.requireNonNull(minDaysRemaining, "minDaysRemaining");
        Preconditions.requireNonNull(maxDaysRemaining, "maxDaysRemaining");
        Preconditions.requireNonNull(earliestDepletionDate, "earliestDepletionDate");
        Preconditions.requireNonNull(latestDepletionDate, "latestDepletionDate");
        Preconditions.requireNonNull(reorderDate, "reorderDate");
        Preconditions.requireNonNull(basis, "basis");
        Preconditions.requireNonBlank(headlinePtBr, "headlinePtBr");
        Preconditions.requireNonBlank(triggerBasisPtBr, "triggerBasisPtBr");
        Preconditions.requireNonBlank(conditionFingerprint, "conditionFingerprint");
        if (minDaysRemaining.isPresent()
                && maxDaysRemaining.isPresent()
                && minDaysRemaining.get() > maxDaysRemaining.get()) {
            throw new IllegalArgumentException("minDaysRemaining must not exceed maxDaysRemaining");
        }
        if (projectionStatus == ProjectionStatus.PROJECTED
                && (minDaysRemaining.isEmpty() || earliestDepletionDate.isEmpty())) {
            throw new IllegalArgumentException("PROJECTED alert requires minDaysRemaining and earliestDepletionDate");
        }
    }

    /**
     * Formata os dias restantes em português mantendo rótulo explícito de projeção e faixa para consumo livre.
     *
     * @return texto formatado de duração
     */
    public String formatDaysRemainingPtBr() {
        return ProjectionResult.formatDaysRemainingPtBr(
                projectionStatus, adLibitum, minDaysRemaining, maxDaysRemaining);
    }

    /**
     * Formata a janela configurada de entrega e folga de segurança usada como critério de disparo.
     *
     * @return descrição da política configurada em dias
     */
    public String formatReorderWindowPtBr() {
        int total = reorderPolicy.triggerThresholdDays();
        return "Entrega "
                + reorderPolicy.deliveryLeadTimeDays()
                + " d + folga "
                + reorderPolicy.safetyBufferDays()
                + " d = "
                + total
                + (total == 1 ? " dia" : " dias");
    }
}
