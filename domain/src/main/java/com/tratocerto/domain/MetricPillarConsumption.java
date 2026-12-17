package com.tratocerto.domain;

import java.util.Optional;

/**
 * Consumo simulado para um pilar de regra ({@code STORE_PRODUCT} ou {@code CLIENT_OVERRIDE}) em um período (§2.2,
 * §2.3 e §2.7).
 */
public record MetricPillarConsumption(
        PillarAvailability availability,
        boolean adLibitum,
        Optional<Mass> minTotalMass,
        Optional<Mass> maxTotalMass,
        Optional<FormattedStock> formattedMinTotal,
        Optional<FormattedStock> formattedMaxTotal,
        Optional<Long> minAvgGramsPerHeadPerDay,
        Optional<Long> maxAvgGramsPerHeadPerDay,
        Optional<String> appliedProfileId,
        Optional<MetricSource> appliedMetricSource,
        Optional<EventAuthor> appliedMetricAuthor,
        Optional<MatterBasis> appliedMatterBasis,
        Optional<Integer> appliedMetricVersion,
        Optional<String> appliedRuleDescription,
        boolean multipleVersionsInPeriod,
        long coveredActiveDays,
        long totalActiveDays,
        String availabilityNotePtBr) {

    /** Valida consistência dos campos obrigatórios e opcionais do pilar. */
    public MetricPillarConsumption {
        Preconditions.requireNonNull(availability, "availability");
        Preconditions.requireNonNull(minTotalMass, "minTotalMass");
        Preconditions.requireNonNull(maxTotalMass, "maxTotalMass");
        Preconditions.requireNonNull(formattedMinTotal, "formattedMinTotal");
        Preconditions.requireNonNull(formattedMaxTotal, "formattedMaxTotal");
        Preconditions.requireNonNull(minAvgGramsPerHeadPerDay, "minAvgGramsPerHeadPerDay");
        Preconditions.requireNonNull(maxAvgGramsPerHeadPerDay, "maxAvgGramsPerHeadPerDay");
        Preconditions.requireNonNull(appliedProfileId, "appliedProfileId");
        Preconditions.requireNonNull(appliedMetricSource, "appliedMetricSource");
        Preconditions.requireNonNull(appliedMetricAuthor, "appliedMetricAuthor");
        Preconditions.requireNonNull(appliedMatterBasis, "appliedMatterBasis");
        Preconditions.requireNonNull(appliedMetricVersion, "appliedMetricVersion");
        Preconditions.requireNonNull(appliedRuleDescription, "appliedRuleDescription");
        Preconditions.requireNonNegative(coveredActiveDays, "coveredActiveDays");
        Preconditions.requireNonNegative(totalActiveDays, "totalActiveDays");
        Preconditions.requireNonBlank(availabilityNotePtBr, "availabilityNotePtBr");
        if (coveredActiveDays > totalActiveDays) {
            throw new IllegalArgumentException("coveredActiveDays must not exceed totalActiveDays");
        }
    }

    /**
     * Formata o consumo total projetado deste pilar, sempre rotulado como projeção e em faixa para consumo livre.
     *
     * @return texto legível com rótulo de projeção ou estado explícito de indisponibilidade
     */
    public String formatTotalPtBr() {
        if (availability != PillarAvailability.AVAILABLE) {
            return availability.labelPtBr();
        }
        return formatProjectedStockRange(adLibitum, formattedMinTotal.orElseThrow(), formattedMaxTotal.orElseThrow());
    }

    /**
     * Formata o consumo médio por cabeça/dia projetado pelo pilar.
     *
     * @return taxa média diária rotulada como projeção ou {@code "—"} quando indisponível
     */
    public String formatPerHeadPtBr() {
        if (availability != PillarAvailability.AVAILABLE) {
            return "—";
        }
        return formatProjectedPerHeadRange(
                adLibitum, minAvgGramsPerHeadPerDay.orElseThrow(), maxAvgGramsPerHeadPerDay.orElseThrow());
    }

    /**
     * Resume a origem, versão e base de matéria aplicadas neste período.
     *
     * @return base auditável da regra ou motivo da indisponibilidade
     */
    public String formatSourceSummaryPtBr() {
        if (appliedMetricSource.isEmpty()) {
            return availabilityNotePtBr;
        }
        String base = formatSourceLabel(
                appliedMetricSource.get(), appliedMetricVersion.orElseThrow(), appliedMatterBasis.orElseThrow());
        if (availability == PillarAvailability.PARTIAL_COVERAGE
                || availability == PillarAvailability.MIXED_MATTER_BASIS) {
            return base + " — " + availabilityNotePtBr;
        }
        return multipleVersionsInPeriod ? base + " · múltiplas versões no período" : base;
    }

    static String formatProjectedStockRange(boolean adLibitum, FormattedStock minStock, FormattedStock maxStock) {
        if (adLibitum) {
            return "Projeção: entre " + minStock.formatPtBr() + " e " + maxStock.formatPtBr();
        }
        return "Projeção: " + minStock.formatPtBr();
    }

    static String formatProjectedPerHeadRange(boolean adLibitum, long minGrams, long maxGrams) {
        if (adLibitum) {
            return "Projeção: " + formatGramsPerHead(minGrams) + " a " + formatGramsPerHead(maxGrams) + "/cab/dia";
        }
        return "Projeção: " + formatGramsPerHead(minGrams) + "/cab/dia";
    }

    static String formatSourceLabel(MetricSource source, int version, MatterBasis matterBasis) {
        return source.labelPtBr() + " (v" + version + " · " + matterBasis.labelPtBr() + ")";
    }

    static String formatGramsPerHead(long grams) {
        Preconditions.requireNonNegative(grams, "grams");
        if (grams == 0L) {
            return "0 kg";
        }
        if (grams < 1_000L) {
            String padded = String.format("%03d", grams);
            int end = padded.length();
            while (padded.charAt(end - 1) == '0') {
                end--;
            }
            return "0," + padded.substring(0, end) + " kg";
        }
        return FormattedStock.formatGramsAsKg(grams);
    }
}
