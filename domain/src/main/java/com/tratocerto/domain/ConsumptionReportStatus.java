package com.tratocerto.domain;

/** Situação consolidada do relatório histórico comparativo por cliente e produto. */
public enum ConsumptionReportStatus {
    UNRESOLVED_INCONSISTENCY(1, "Inconsistência física pendente"),
    COMPLETE_MEASURED_HISTORY(2, "Histórico com medições físicas"),
    OPEN_PROJECTION_ONLY(3, "Somente projeção em aberto"),
    INSUFFICIENT_DATA(4, "Dados insuficientes para comparação");

    private final int priorityRank;
    private final String labelPtBr;

    ConsumptionReportStatus(int priorityRank, String labelPtBr) {
        this.priorityRank = priorityRank;
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna a prioridade de ordenação operacional do relatório (menor valor aparece primeiro).
     *
     * @return ordem de prioridade
     */
    public int priorityRank() {
        return priorityRank;
    }

    /**
     * Retorna o rótulo em português para exibição em tela e relatório.
     *
     * @return descrição do estado consolidado
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
