package com.tratocerto.domain;

/** Resultado da conciliação entre projeção teórica e conferência física de estoque (§2.4 e §2.5). */
public enum CheckReconciliationStatus {
    RECALIBRATED("Taxa recalibrada com base na conferência física"),
    INCONSISTENT_STOCK_INCREASE("Inconsistência: estoque conferido maior que o disponível sem compra registrada"),
    INCONSISTENT_ZERO_CONSUMPTION("Inconsistência: consumo medido igual a zero com rebanho ativo no período"),
    NO_ELAPSED_CONSUMPTION_WINDOW("Conferência registrada sem janela de consumo mensurável");

    private final String labelPtBr;

    CheckReconciliationStatus(String labelPtBr) {
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna a descrição em português do estado da conciliação.
     *
     * @return rótulo em português
     */
    public String labelPtBr() {
        return labelPtBr;
    }

    /**
     * Indica se a conciliação apontou inconsistência que exige resolução humana (§2.5).
     *
     * @return {@code true} para aumento inexplicado ou consumo nulo com rebanho ativo
     */
    public boolean isInconsistent() {
        return this == INCONSISTENT_STOCK_INCREASE || this == INCONSISTENT_ZERO_CONSUMPTION;
    }
}
