package com.tratocerto.domain;

/** Estação forrageira para diferenciação de consumo entre águas e seca. */
public enum Season {
    WATERS("Águas"),
    DRY("Seca");

    private final String labelPtBr;

    Season(String labelPtBr) {
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna o nome da estação em português.
     *
     * @return {@code "Águas"} ou {@code "Seca"}
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
