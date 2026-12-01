package com.tratocerto.domain;

/** Estado estrutural da projeção de duração do estoque (§2 e §7 do AGENTS.md). */
public enum ProjectionStatus {
    PROJECTED("Projeção calculada"),
    NO_HERD_DECLARED("Sem projeção: rebanho não declarado"),
    MISSING_CONSUMPTION_METRIC("Sem projeção: taxa ou métrica de consumo não configurada/aceita"),
    UNRESOLVED_INCONSISTENCY("Projeção suspensa: inconsistência física pendente de resolução"),
    EXCEEDS_HORIZON("Projeção: estoque excede o horizonte máximo simulado");

    private final String labelPtBr;

    ProjectionStatus(String labelPtBr) {
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna o rótulo explicativo em português.
     *
     * @return texto do estado
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
