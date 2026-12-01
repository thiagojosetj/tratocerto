package com.tratocerto.domain;

/** Faixa diária de consumo por cabeça em gramas ({@code minPerHead <= maxPerHead}). */
public record DailyIntakeRange(Mass minPerHead, Mass maxPerHead) {

    /** Valida que mínimo e máximo são não nulos e que {@code minPerHead <= maxPerHead}. */
    public DailyIntakeRange {
        Preconditions.requireNonNull(minPerHead, "minPerHead");
        Preconditions.requireNonNull(maxPerHead, "maxPerHead");
        if (minPerHead.isGreaterThan(maxPerHead)) {
            throw new IllegalArgumentException("minPerHead must not exceed maxPerHead");
        }
    }

    /**
     * Cria faixa pontual (mínimo igual ao máximo) para consumo controlado ou medido.
     *
     * @param exactIntake consumo diário exato por cabeça
     * @return faixa com {@code min == max}
     */
    public static DailyIntakeRange fixed(Mass exactIntake) {
        Mass valid = Preconditions.requireNonNull(exactIntake, "exactIntake");
        return new DailyIntakeRange(valid, valid);
    }

    /**
     * Indica se há intervalo aberto ({@code min < max}).
     *
     * @return {@code true} quando mínimo é estritamente menor que máximo
     */
    public boolean isRange() {
        return minPerHead.isLessThan(maxPerHead);
    }
}
