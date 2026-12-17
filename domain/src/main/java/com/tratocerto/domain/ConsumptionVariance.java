package com.tratocerto.domain;

/**
 * Desvio exato entre consumo real medido e consumo projetado ou declarado (§2.4 e §2.7).
 *
 * <p>Para produtos {@code ad libitum}, o consumo medido é comparado exclusivamente contra a faixa {@code [mín, máx]}
 * sem colapsar para um número único.
 */
public record ConsumptionVariance(
        ConsumptionVarianceStatus status,
        boolean againstAdLibitumRange,
        long differenceGrams,
        long divergenceBasisPoints,
        String summaryPtBr) {

    private static final long BASIS_POINTS_SCALE = 10_000L;

    /** Valida invariantes do desvio calculado. */
    public ConsumptionVariance {
        Preconditions.requireNonNull(status, "status");
        Preconditions.requireNonBlank(summaryPtBr, "summaryPtBr");
    }

    /**
     * Calcula o desvio do consumo medido em relação ao intervalo projetado
     * {@code [minProjectedGrams, maxProjectedGrams]}.
     *
     * @param measuredGrams massa total medida em gramas ({@code >= 0})
     * @param minProjectedGrams limite inferior projetado em gramas ({@code >= 0})
     * @param maxProjectedGrams limite superior projetado em gramas ({@code >= minProjectedGrams})
     * @param adLibitum {@code true} quando a regra exige avaliação por faixa {@code mín–máx}
     * @return desvio estruturado e formatado em português
     */
    public static ConsumptionVariance between(
            long measuredGrams, long minProjectedGrams, long maxProjectedGrams, boolean adLibitum) {
        Preconditions.requireNonNegative(measuredGrams, "measuredGrams");
        Preconditions.requireNonNegative(minProjectedGrams, "minProjectedGrams");
        if (maxProjectedGrams < minProjectedGrams) {
            throw new IllegalArgumentException("maxProjectedGrams must not be smaller than minProjectedGrams");
        }
        if (adLibitum) {
            if (measuredGrams < minProjectedGrams) {
                long diff = measuredGrams - minProjectedGrams;
                long bp = computeDivergenceBasisPoints(measuredGrams, minProjectedGrams);
                String text = "-"
                        + formatBasisPointsPercent(Math.abs(bp))
                        + "% abaixo do mínimo da faixa ad libitum (-"
                        + FormattedStock.formatGramsAsKg(Math.abs(diff))
                        + ")";
                return new ConsumptionVariance(ConsumptionVarianceStatus.BELOW_PROJECTED, true, diff, bp, text);
            }
            if (measuredGrams > maxProjectedGrams) {
                long diff = measuredGrams - maxProjectedGrams;
                long bp = computeDivergenceBasisPoints(measuredGrams, maxProjectedGrams);
                String text = "+"
                        + formatBasisPointsPercent(Math.abs(bp))
                        + "% acima do máximo da faixa ad libitum (+"
                        + FormattedStock.formatGramsAsKg(diff)
                        + ")";
                return new ConsumptionVariance(ConsumptionVarianceStatus.ABOVE_PROJECTED, true, diff, bp, text);
            }
            return new ConsumptionVariance(
                    ConsumptionVarianceStatus.WITHIN_EXPECTED, true, 0L, 0L, "Dentro da faixa projetada ad libitum");
        }

        long diff = measuredGrams - minProjectedGrams;
        long bp = computeDivergenceBasisPoints(measuredGrams, minProjectedGrams);
        String absKg = FormattedStock.formatGramsAsKg(Math.abs(diff));
        if (diff > 0L) {
            if (minProjectedGrams == 0L) {
                return new ConsumptionVariance(
                        ConsumptionVarianceStatus.ABOVE_PROJECTED,
                        false,
                        diff,
                        0L,
                        "+" + absKg + " acima do projetado (base projetada 0 kg; % indefinido)");
            }
            String absPct = formatBasisPointsPercent(Math.abs(bp));
            return new ConsumptionVariance(
                    ConsumptionVarianceStatus.ABOVE_PROJECTED,
                    false,
                    diff,
                    bp,
                    "+" + absPct + "% acima do projetado (+" + absKg + ")");
        }
        if (diff < 0L) {
            String absPct = formatBasisPointsPercent(Math.abs(bp));
            return new ConsumptionVariance(
                    ConsumptionVarianceStatus.BELOW_PROJECTED,
                    false,
                    diff,
                    bp,
                    "-" + absPct + "% abaixo do projetado (-" + absKg + ")");
        }
        return new ConsumptionVariance(
                ConsumptionVarianceStatus.WITHIN_EXPECTED, false, 0L, 0L, "Exatamente no projetado (0%)");
    }

    static long computeDivergenceBasisPoints(long measured, long projected) {
        if (projected <= 0L || measured == projected) {
            return 0L;
        }
        long diff = measured - projected;
        long scaled = Math.multiplyExact(diff, BASIS_POINTS_SCALE);
        long half = projected / 2L;
        return measured > projected ? (scaled + half) / projected : (scaled - half) / projected;
    }

    static String formatBasisPointsPercent(long absBasisPoints) {
        long wholePercent = absBasisPoints / 100L;
        long hundredths = absBasisPoints % 100L;
        if (hundredths == 0L) {
            return Long.toString(wholePercent);
        }
        return wholePercent + "," + String.format("%02d", hundredths);
    }
}
