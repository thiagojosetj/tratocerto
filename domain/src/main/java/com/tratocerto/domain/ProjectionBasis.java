package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Base explícita que acompanha toda projeção para garantir honestidade dos números (§2.1 e §2.2).
 */
public record ProjectionBasis(
        boolean projection,
        LocalDate asOfDate,
        int totalHeadCount,
        Mass minStartingStock,
        Mass maxStartingStock,
        FormattedStock formattedMinStock,
        FormattedStock formattedMaxStock,
        Optional<String> metricProfileId,
        Optional<MetricSource> metricSource,
        Optional<EventAuthor> metricAuthor,
        Optional<MatterBasis> matterBasis,
        Optional<String> metricDescription,
        Optional<Integer> metricVersion,
        Optional<LocalDate> lastPhysicalCheckDate,
        Optional<CheckReconciliationResult> lastReconciliation,
        Optional<ConsumptionMetricProfile> activeMetricProfile) {

    /** Valida que toda saída é explicitamente marcada como projeção e traz seus metadados de origem. */
    public ProjectionBasis {
        if (!projection) {
            throw new IllegalArgumentException("projection flag must always be true for forecasts");
        }
        Preconditions.requireNonNull(asOfDate, "asOfDate");
        Preconditions.requireNonNegative(totalHeadCount, "totalHeadCount");
        Preconditions.requireNonNull(minStartingStock, "minStartingStock");
        Preconditions.requireNonNull(maxStartingStock, "maxStartingStock");
        if (minStartingStock.isGreaterThan(maxStartingStock)) {
            throw new IllegalArgumentException("minStartingStock must not exceed maxStartingStock");
        }
        Preconditions.requireNonNull(formattedMinStock, "formattedMinStock");
        Preconditions.requireNonNull(formattedMaxStock, "formattedMaxStock");
        Preconditions.requireNonNull(metricProfileId, "metricProfileId");
        Preconditions.requireNonNull(metricSource, "metricSource");
        Preconditions.requireNonNull(metricAuthor, "metricAuthor");
        Preconditions.requireNonNull(matterBasis, "matterBasis");
        Preconditions.requireNonNull(metricDescription, "metricDescription");
        Preconditions.requireNonNull(metricVersion, "metricVersion");
        Preconditions.requireNonNull(lastPhysicalCheckDate, "lastPhysicalCheckDate");
        Preconditions.requireNonNull(lastReconciliation, "lastReconciliation");
        Preconditions.requireNonNull(activeMetricProfile, "activeMetricProfile");
    }

    /**
     * Atalho para o saldo conservador (ou exato quando não há faixa acumulada até {@code asOfDate}).
     *
     * @return saldo conservador na data da projeção
     */
    public Mass startingStock() {
        return minStartingStock;
    }

    /**
     * Atalho para o saldo formatado conservador na unidade comercial.
     *
     * @return saldo formatado
     */
    public FormattedStock formattedStock() {
        return formattedMinStock;
    }
}
