package com.tratocerto.domain;

/**
 * Origem da métrica de consumo aplicada na projeção, ordenada pela precedência de honestidade (ADR-006).
 */
public enum MetricSource {
    REFERENCE_DEFAULT_ACCEPTED(1, "Padrão de referência (aceito)"),
    SELLER_METRIC(2, "Métrica do vendedor"),
    CLIENT_OVERRIDE(3, "Sobrescrito/declarado no cliente"),
    MEASURED_CHECK(4, "Medido por conferência física");

    private final int precedence;
    private final String labelPtBr;

    MetricSource(int precedence, String labelPtBr) {
        this.precedence = precedence;
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna o nível de precedência numérica (maior vence menor).
     *
     * @return rank de precedência
     */
    public int precedence() {
        return precedence;
    }

    /**
     * Retorna o rótulo legível em português para exibição obrigatória da base.
     *
     * @return descrição da origem
     */
    public String labelPtBr() {
        return labelPtBr;
    }

    /**
     * Verifica se esta origem tem precedência estritamente maior que outra.
     *
     * @param other origem comparada
     * @return {@code true} se {@code this.precedence > other.precedence}
     */
    public boolean outranks(MetricSource other) {
        MetricSource valid = Preconditions.requireNonNull(other, "other");
        return precedence > valid.precedence;
    }
}
