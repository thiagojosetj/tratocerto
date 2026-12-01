package com.tratocerto.domain;

/** Nível de urgência operacional do aviso de reposição na fila do vendedor (PRODUCT_SPEC §3.4). */
public enum ReorderAlertLevel {
    DEPLETED(0, "Estoque zerado / insuficiente para hoje"),
    REORDER_NOW(1, "Ponto de reposição atingido"),
    ATTENTION_REQUIRED(2, "Atenção: pendente de dado ou resolução"),
    OK(3, "Estoque dentro da margem segura");

    private final int priorityRank;
    private final String labelPtBr;

    ReorderAlertLevel(int priorityRank, String labelPtBr) {
        this.priorityRank = priorityRank;
        this.labelPtBr = labelPtBr;
    }

    /**
     * Prioridade numérica na fila do vendedor (menor valor aparece primeiro).
     *
     * @return ordem de prioridade
     */
    public int priorityRank() {
        return priorityRank;
    }

    /**
     * Rótulo descritivo em português.
     *
     * @return descrição do alerta
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
