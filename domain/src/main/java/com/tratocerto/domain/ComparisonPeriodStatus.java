package com.tratocerto.domain;

/** Estado de um período individual na linha do tempo comparativa de consumo. */
public enum ComparisonPeriodStatus {
    MEASURED("Medido por conferência física", false),
    OPEN_AWAITING_CHECK("Período em aberto (aguardando conferência física)", false),
    INCONSISTENT_STOCK_INCREASE("Inconsistência: contagem acima do disponível", true),
    INCONSISTENT_ZERO_CONSUMPTION("Inconsistência: consumo zerado com rebanho ativo", true),
    SUSPENDED_BY_PRIOR_INCONSISTENCY("Suspenso por inconsistência física anterior", true),
    NO_HERD_IN_PERIOD("Sem rebanho declarado no período", false),
    ZERO_ELAPSED_DAYS("Conferência no mesmo dia da âncora", false);

    private final String labelPtBr;
    private final boolean inconsistent;

    ComparisonPeriodStatus(String labelPtBr, boolean inconsistent) {
        this.labelPtBr = labelPtBr;
        this.inconsistent = inconsistent;
    }

    /**
     * Retorna o rótulo legível do período em português.
     *
     * @return descrição do status do período
     */
    public String labelPtBr() {
        return labelPtBr;
    }

    /**
     * Indica se este período revelou inconsistência física não resolvida.
     *
     * @return {@code true} para aumento sem compra ou consumo zerado com rebanho ativo
     */
    public boolean isInconsistent() {
        return inconsistent;
    }
}
