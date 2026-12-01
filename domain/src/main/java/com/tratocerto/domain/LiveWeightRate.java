package com.tratocerto.domain;

/**
 * Taxa de consumo proporcional ao peso vivo em miligramas por quilograma de peso vivo ao dia ({@code mg/kg PV/dia}),
 * sem ponto flutuante.
 *
 * <p>Exemplos: {@code 1,00% PV/dia} = {@code 10 g/kg PV/dia} = {@code 10.000 mg/kg PV/dia}; {@code 0,10% PV/dia} =
 * {@code 1 g/kg PV/dia} = {@code 1.000 mg/kg PV/dia}.
 */
public record LiveWeightRate(long mgPerKgPerDay) implements Comparable<LiveWeightRate> {

    private static final long MG_PER_BASIS_POINT = 100L;
    private static final long MG_PER_GRAM = 1_000L;
    private static final long GRAMS_PER_KILOGRAM_IN_MG = 1_000_000L;
    private static final long HALF_ROUNDING_OFFSET = 500_000L;

    /** Valida que a taxa não é negativa. */
    public LiveWeightRate {
        Preconditions.requireNonNegative(mgPerKgPerDay, "mgPerKgPerDay");
    }

    /**
     * Cria taxa a partir de pontos-base de percentual do peso vivo ({@code 100 bp = 1,00% PV/dia}).
     *
     * @param basisPoints pontos-base de % PV/dia ({@code >= 0})
     * @return {@link LiveWeightRate} equivalente
     */
    public static LiveWeightRate ofPercentBasisPoints(long basisPoints) {
        Preconditions.requireNonNegative(basisPoints, "basisPoints");
        return new LiveWeightRate(Math.multiplyExact(basisPoints, MG_PER_BASIS_POINT));
    }

    /**
     * Cria taxa a partir de gramas por quilograma de peso vivo por dia.
     *
     * @param gramsPerKg g/kg PV/dia ({@code >= 0})
     * @return {@link LiveWeightRate} equivalente
     */
    public static LiveWeightRate ofGramsPerKg(long gramsPerKg) {
        Preconditions.requireNonNegative(gramsPerKg, "gramsPerKg");
        return new LiveWeightRate(Math.multiplyExact(gramsPerKg, MG_PER_GRAM));
    }

    /**
     * Cria taxa diretamente em mg/kg de peso vivo por dia.
     *
     * @param mgPerKgPerDay mg/kg PV/dia ({@code >= 0})
     * @return {@link LiveWeightRate} correspondente
     */
    public static LiveWeightRate ofMgPerKg(long mgPerKgPerDay) {
        return new LiveWeightRate(mgPerKgPerDay);
    }

    /**
     * Calcula o consumo diário em gramas inteiros para o peso vivo informado (arredondamento HALF_UP).
     *
     * @param animalWeight peso vivo do animal em gramas
     * @return massa diária consumida por cabeça
     */
    public Mass dailyIntakeFor(Mass animalWeight) {
        Mass validWeight = Preconditions.requireNonNull(animalWeight, "animalWeight");
        long numerator = Math.addExact(Math.multiplyExact(validWeight.grams(), mgPerKgPerDay), HALF_ROUNDING_OFFSET);
        return Mass.ofGrams(numerator / GRAMS_PER_KILOGRAM_IN_MG);
    }

    @Override
    public int compareTo(LiveWeightRate other) {
        LiveWeightRate valid = Preconditions.requireNonNull(other, "other");
        return Long.compare(mgPerKgPerDay, valid.mgPerKgPerDay);
    }
}
