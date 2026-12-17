package com.tratocerto.domain;

/** Direção do desvio entre consumo real medido e consumo projetado/declarado. */
public enum ConsumptionVarianceStatus {
    WITHIN_EXPECTED("Dentro do projetado"),
    ABOVE_PROJECTED("Acima do projetado"),
    BELOW_PROJECTED("Abaixo do projetado");

    private final String labelPtBr;

    ConsumptionVarianceStatus(String labelPtBr) {
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna o rótulo do desvio em português.
     *
     * @return descrição do desvio
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
