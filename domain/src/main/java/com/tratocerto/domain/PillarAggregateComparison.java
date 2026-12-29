package com.tratocerto.domain;

import java.util.Optional;

/**
 * Comparação agregada de um pilar de regra ({@code STORE_PRODUCT} ou {@code CLIENT_OVERRIDE}) exclusivamente sobre os
 * períodos medidos em que esse pilar esteve integralmente disponível.
 */
public record PillarAggregateComparison(
        PillarAvailability availability,
        int comparableMeasuredPeriods,
        int totalMeasuredPeriods,
        boolean anyAdLibitum,
        boolean multipleVersions,
        long comparableHeadDays,
        Optional<Mass> minProjectedMass,
        Optional<Mass> maxProjectedMass,
        Optional<FormattedStock> formattedMinProjected,
        Optional<FormattedStock> formattedMaxProjected,
        Optional<Mass> comparableMeasuredMass,
        Optional<FormattedStock> formattedComparableMeasured,
        Optional<Long> minProjectedAvgPerHeadGrams,
        Optional<Long> maxProjectedAvgPerHeadGrams,
        Optional<Long> comparableMeasuredAvgPerHeadGrams,
        Optional<ConsumptionVariance> variance,
        Optional<MetricSource> latestMetricSource,
        Optional<Integer> latestMetricVersion,
        Optional<MatterBasis> latestMatterBasis,
        String notePtBr) {

    /** Valida invariantes do agregado comparável. */
    public PillarAggregateComparison {
        Preconditions.requireNonNull(availability, "availability");
        Preconditions.requireNonNegative(comparableMeasuredPeriods, "comparableMeasuredPeriods");
        Preconditions.requireNonNegative(totalMeasuredPeriods, "totalMeasuredPeriods");
        if (comparableMeasuredPeriods > totalMeasuredPeriods) {
            throw new IllegalArgumentException("comparableMeasuredPeriods must not exceed totalMeasuredPeriods");
        }
        Preconditions.requireNonNegative(comparableHeadDays, "comparableHeadDays");
        Preconditions.requireNonNull(minProjectedMass, "minProjectedMass");
        Preconditions.requireNonNull(maxProjectedMass, "maxProjectedMass");
        Preconditions.requireNonNull(formattedMinProjected, "formattedMinProjected");
        Preconditions.requireNonNull(formattedMaxProjected, "formattedMaxProjected");
        Preconditions.requireNonNull(comparableMeasuredMass, "comparableMeasuredMass");
        Preconditions.requireNonNull(formattedComparableMeasured, "formattedComparableMeasured");
        Preconditions.requireNonNull(minProjectedAvgPerHeadGrams, "minProjectedAvgPerHeadGrams");
        Preconditions.requireNonNull(maxProjectedAvgPerHeadGrams, "maxProjectedAvgPerHeadGrams");
        Preconditions.requireNonNull(comparableMeasuredAvgPerHeadGrams, "comparableMeasuredAvgPerHeadGrams");
        Preconditions.requireNonNull(variance, "variance");
        Preconditions.requireNonNull(latestMetricSource, "latestMetricSource");
        Preconditions.requireNonNull(latestMetricVersion, "latestMetricVersion");
        Preconditions.requireNonNull(latestMatterBasis, "latestMatterBasis");
        Preconditions.requireNonBlank(notePtBr, "notePtBr");
    }

    /**
     * Formata o total projetado comparável rotulado como projeção (e em faixa quando houver período ad libitum).
     *
     * @return texto legível com projeção ou indisponibilidade explícita
     */
    public String formatProjectedTotalPtBr() {
        if (formattedMinProjected.isEmpty()) {
            return availability.labelPtBr();
        }
        return MetricPillarConsumption.formatProjectedStockRange(
                anyAdLibitum, formattedMinProjected.get(), formattedMaxProjected.orElseThrow());
    }

    /**
     * Formata a taxa média por cabeça/dia projetada nos períodos comparáveis.
     *
     * @return taxa média projetada ou {@code "—"} quando indisponível
     */
    public String formatProjectedPerHeadPtBr() {
        if (minProjectedAvgPerHeadGrams.isEmpty()) {
            return "—";
        }
        return MetricPillarConsumption.formatProjectedPerHeadRange(
                anyAdLibitum, minProjectedAvgPerHeadGrams.get(), maxProjectedAvgPerHeadGrams.orElseThrow());
    }

    /**
     * Formata o consumo real medido restrito exatamente aos períodos comparáveis deste pilar.
     *
     * @return total medido comparável ou {@code "—"} quando não houver períodos comparáveis
     */
    public String formatComparableMeasuredTotalPtBr() {
        if (formattedComparableMeasured.isEmpty()) {
            return "—";
        }
        return formattedComparableMeasured.get().formatPtBr();
    }

    /**
     * Formata o consumo médio medido por cabeça/dia nos períodos comparáveis.
     *
     * @return média medida por cabeça/dia ou {@code "—"}
     */
    public String formatComparableMeasuredPerHeadPtBr() {
        if (comparableMeasuredAvgPerHeadGrams.isEmpty()) {
            return "—";
        }
        return MetricPillarConsumption.formatGramsPerHead(comparableMeasuredAvgPerHeadGrams.get()) + "/cab/dia";
    }

    /**
     * Resume a origem, versão e base de matéria mais recentes aplicadas nos períodos comparáveis.
     *
     * @return descrição da regra ou nota de disponibilidade
     */
    public String formatSourceSummaryPtBr() {
        if (latestMetricSource.isEmpty()) {
            return notePtBr;
        }
        String base = MetricPillarConsumption.formatSourceLabel(
                latestMetricSource.get(), latestMetricVersion.orElseThrow(), latestMatterBasis.orElseThrow());
        return multipleVersions ? base + " · múltiplas versões/origens" : base;
    }
}
