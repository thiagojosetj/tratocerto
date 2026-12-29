package com.tratocerto.domain;

/**
 * Primitivas aritméticas inteiras compartilhadas entre os motores de reconciliação e relatório histórico (F6-16),
 * preservando cálculos exatos em gramas ({@code long}) sem ponto flutuante.
 */
final class DomainMathSupport {

    static final long BASIS_POINTS_SCALE = 10_000L;

    private DomainMathSupport() {}

    /** Divide dois inteiros não negativos com arredondamento meio-para-cima. */
    static long roundedDivide(long numerator, long denominator) {
        return Math.addExact(numerator, denominator / 2L) / denominator;
    }

    /** Calcula divergência relativa em pontos-base ({@code 100 bp = 1%}) entre medido e projetado. */
    static long computeDivergenceBasisPoints(long measured, long projected) {
        if (projected <= 0L || measured == projected) {
            return 0L;
        }
        long diff = measured - projected;
        long scaled = Math.multiplyExact(diff, BASIS_POINTS_SCALE);
        long half = projected / 2L;
        return measured > projected
                ? Math.addExact(scaled, half) / projected
                : Math.subtractExact(scaled, half) / projected;
    }
}
