package com.tratocerto.domain;

/** Disponibilidade explícita de cada fonte de consumo (loja/padrão, declarado no cliente ou medido). */
public enum PillarAvailability {
    AVAILABLE("Disponível"),
    PARTIAL_COVERAGE("Cobertura parcial no período"),
    MIXED_MATTER_BASIS("Bases de matéria incompatíveis (MN × MS)"),
    NOT_CONFIGURED("Não configurada / não aceita"),
    NOT_DECLARED("Não declarada no cliente"),
    AWAITING_PHYSICAL_CHECK("Aguardando conferência física"),
    INCONSISTENT("Suspenso por inconsistência física"),
    NO_HERD_IN_PERIOD("Sem rebanho ativo no período");

    private final String labelPtBr;

    PillarAvailability(String labelPtBr) {
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna a descrição explícita da disponibilidade em português.
     *
     * @return rótulo legível
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
