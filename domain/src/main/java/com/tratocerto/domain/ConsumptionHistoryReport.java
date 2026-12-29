package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Relatório histórico consolidado de um estoque ({@link StockKey}), comparando consumo projetado (loja/padrão),
 * consumo declarado (sobrescrita no cliente) e consumo real medido por conferência física (Fase 6).
 */
public record ConsumptionHistoryReport(
        StockKey stockKey,
        LocalDate asOfDate,
        PackagingUnit packagingUnit,
        ConsumptionReportStatus status,
        boolean hasUnresolvedInconsistency,
        int measuredPeriodsCount,
        int inconsistentPeriodsCount,
        int incompletePeriodsCount,
        long totalMeasuredHeadDays,
        Optional<Mass> totalMeasuredMass,
        Optional<FormattedStock> formattedTotalMeasured,
        Optional<Long> overallMeasuredAvgPerHeadGrams,
        PillarAggregateComparison storeAggregate,
        PillarAggregateComparison clientDeclaredAggregate,
        List<ConsumptionComparisonPeriod> closedPeriods,
        Optional<ConsumptionComparisonPeriod> openPeriod,
        Optional<LocalDate> firstStockEventDate,
        Optional<LocalDate> lastPhysicalCheckDate,
        String summaryNotePtBr) {

    /** Valida invariantes estruturais e imutabilidade das listas do relatório. */
    public ConsumptionHistoryReport {
        Preconditions.requireNonNull(stockKey, "stockKey");
        Preconditions.requireNonNull(asOfDate, "asOfDate");
        Preconditions.requireNonNull(packagingUnit, "packagingUnit");
        Preconditions.requireNonNull(status, "status");
        Preconditions.requireNonNegative(measuredPeriodsCount, "measuredPeriodsCount");
        Preconditions.requireNonNegative(inconsistentPeriodsCount, "inconsistentPeriodsCount");
        Preconditions.requireNonNegative(incompletePeriodsCount, "incompletePeriodsCount");
        Preconditions.requireNonNegative(totalMeasuredHeadDays, "totalMeasuredHeadDays");
        Preconditions.requireNonNull(totalMeasuredMass, "totalMeasuredMass");
        Preconditions.requireNonNull(formattedTotalMeasured, "formattedTotalMeasured");
        Preconditions.requireNonNull(overallMeasuredAvgPerHeadGrams, "overallMeasuredAvgPerHeadGrams");
        Preconditions.requireNonNull(storeAggregate, "storeAggregate");
        Preconditions.requireNonNull(clientDeclaredAggregate, "clientDeclaredAggregate");
        closedPeriods = List.copyOf(Preconditions.requireNonNull(closedPeriods, "closedPeriods"));
        Preconditions.requireNonNull(openPeriod, "openPeriod");
        Preconditions.requireNonNull(firstStockEventDate, "firstStockEventDate");
        Preconditions.requireNonNull(lastPhysicalCheckDate, "lastPhysicalCheckDate");
        Preconditions.requireNonBlank(summaryNotePtBr, "summaryNotePtBr");
    }

    /**
     * Formata o total consumido medido acumulado nos períodos válidos de medição.
     *
     * @return total medido formatado ou {@code "Sem medição física"}
     */
    public String formatTotalMeasuredPtBr() {
        if (formattedTotalMeasured.isEmpty()) {
            return "Sem medição física";
        }
        return formattedTotalMeasured.get().formatPtBr();
    }

    /**
     * Formata a média geral medida por cabeça/dia em todos os períodos medidos válidos.
     *
     * @return consumo médio real por cabeça/dia ou {@code "—"}
     */
    public String formatOverallMeasuredPerHeadPtBr() {
        if (overallMeasuredAvgPerHeadGrams.isEmpty()) {
            return "—";
        }
        return MetricPillarConsumption.formatGramsPerHead(overallMeasuredAvgPerHeadGrams.get()) + "/cab/dia";
    }
}
