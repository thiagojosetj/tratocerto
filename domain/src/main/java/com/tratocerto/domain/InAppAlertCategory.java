package com.tratocerto.domain;

/** Categoria operacional de aviso interno gerado a partir da projeção de estoque (PRODUCT_SPEC §2 e §3.4). */
public enum InAppAlertCategory {
    STOCK_DEPLETED(0, "Estoque zerado / insuficiente hoje"),
    REORDER_POINT_REACHED(1, "Ponto de reposição atingido"),
    UNRESOLVED_INCONSISTENCY(2, "Inconsistência física pendente"),
    DATA_PENDING(3, "Dado pendente para projeção");

    private final int priorityRank;
    private final String labelPtBr;

    InAppAlertCategory(int priorityRank, String labelPtBr) {
        this.priorityRank = priorityRank;
        this.labelPtBr = labelPtBr;
    }

    /**
     * Prioridade numérica de exibição nos avisos (menor valor aparece primeiro).
     *
     * @return ordem de prioridade
     */
    public int priorityRank() {
        return priorityRank;
    }

    /**
     * Rótulo descritivo da categoria em português.
     *
     * @return texto legível da categoria
     */
    public String labelPtBr() {
        return labelPtBr;
    }

    /**
     * Indica se o aviso decorre diretamente do disparo do ponto de reposição ou esgotamento.
     *
     * @return {@code true} para estoque zerado hoje ou ponto de reposição atingido
     */
    public boolean isReorderTrigger() {
        return this == STOCK_DEPLETED || this == REORDER_POINT_REACHED;
    }
}
