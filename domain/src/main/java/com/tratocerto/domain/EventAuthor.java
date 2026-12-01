package com.tratocerto.domain;

/** Ator responsável pelo registro de um evento imutável (ADR-009). */
public enum EventAuthor {
    SELLER("Vendedor"),
    PRODUCER("Produtor");

    private final String labelPtBr;

    EventAuthor(String labelPtBr) {
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna o nome legível do autor em português.
     *
     * @return {@code "Vendedor"} ou {@code "Produtor"}
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
