package com.tratocerto.domain;

/** Massa não negativa representada exclusivamente em gramas inteiros ({@code long}). */
public record Mass(long grams) implements Comparable<Mass> {

    /** Massa nula (0 gramas). */
    public static final Mass ZERO = new Mass(0L);

    private static final long GRAMS_PER_KILOGRAM = 1_000L;
    private static final long GRAMS_PER_TONNE = 1_000_000L;

    /** Valida que a massa não é negativa. */
    public Mass {
        Preconditions.requireNonNegative(grams, "grams");
    }

    /**
     * Cria uma massa a partir de gramas inteiros.
     *
     * @param grams quantidade em gramas ({@code >= 0})
     * @return instância de {@link Mass}
     */
    public static Mass ofGrams(long grams) {
        return new Mass(grams);
    }

    /**
     * Cria uma massa a partir de quilogramas inteiros.
     *
     * @param kilograms quantidade em quilogramas ({@code >= 0})
     * @return instância de {@link Mass}
     */
    public static Mass ofKilograms(long kilograms) {
        Preconditions.requireNonNegative(kilograms, "kilograms");
        return new Mass(Math.multiplyExact(kilograms, GRAMS_PER_KILOGRAM));
    }

    /**
     * Cria uma massa a partir de toneladas inteiras.
     *
     * @param tonnes quantidade em toneladas ({@code >= 0})
     * @return instância de {@link Mass}
     */
    public static Mass ofTonnes(long tonnes) {
        Preconditions.requireNonNegative(tonnes, "tonnes");
        return new Mass(Math.multiplyExact(tonnes, GRAMS_PER_TONNE));
    }

    /**
     * Soma duas massas com verificação contra overflow.
     *
     * @param other parcela a somar
     * @return nova massa somada
     */
    public Mass plus(Mass other) {
        Mass valid = Preconditions.requireNonNull(other, "other");
        return new Mass(Math.addExact(grams, valid.grams));
    }

    /**
     * Subtrai outra massa desta massa, falhando se o resultado for negativo.
     *
     * @param other massa a subtrair
     * @return diferença em gramas
     */
    public Mass minus(Mass other) {
        Mass valid = Preconditions.requireNonNull(other, "other");
        if (valid.grams > grams) {
            throw new IllegalArgumentException("cannot subtract larger mass from smaller mass");
        }
        return new Mass(grams - valid.grams);
    }

    /**
     * Multiplica a massa por um fator inteiro não negativo.
     *
     * @param factor multiplicador ({@code >= 0})
     * @return massa multiplicada
     */
    public Mass times(long factor) {
        Preconditions.requireNonNegative(factor, "factor");
        return new Mass(Math.multiplyExact(grams, factor));
    }

    /**
     * Indica se a massa é exatamente zero.
     *
     * @return {@code true} se {@code grams == 0}
     */
    public boolean isZero() {
        return grams == 0L;
    }

    /**
     * Indica se a massa é estritamente positiva.
     *
     * @return {@code true} se {@code grams > 0}
     */
    public boolean isPositive() {
        return grams > 0L;
    }

    /**
     * Compara se esta massa é estritamente maior que outra.
     *
     * @param other massa de comparação
     * @return {@code true} se {@code this.grams > other.grams}
     */
    public boolean isGreaterThan(Mass other) {
        Mass valid = Preconditions.requireNonNull(other, "other");
        return grams > valid.grams;
    }

    /**
     * Compara se esta massa é estritamente menor que outra.
     *
     * @param other massa de comparação
     * @return {@code true} se {@code this.grams < other.grams}
     */
    public boolean isLessThan(Mass other) {
        Mass valid = Preconditions.requireNonNull(other, "other");
        return grams < valid.grams;
    }

    @Override
    public int compareTo(Mass other) {
        Mass valid = Preconditions.requireNonNull(other, "other");
        return Long.compare(grams, valid.grams);
    }
}
