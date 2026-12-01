package com.tratocerto.domain;

import java.time.LocalDate;

/**
 * Política configurável de ponto de reposição por cliente e produto (PRODUCT_SPEC §3.4).
 *
 * <p>O aviso dispara quando {@code dias_restantes <= prazo_entrega + folga_seguranca}, nunca fixado em código.
 */
public record ReorderPolicy(int deliveryLeadTimeDays, int safetyBufferDays) {

    /** Valida que prazo de entrega e folga de segurança são não negativos. */
    public ReorderPolicy {
        Preconditions.requireNonNegative(deliveryLeadTimeDays, "deliveryLeadTimeDays");
        Preconditions.requireNonNegative(safetyBufferDays, "safetyBufferDays");
    }

    /**
     * Soma do prazo de entrega com a folga de segurança em dias.
     *
     * @return janela total de antecedência em dias
     */
    public int triggerThresholdDays() {
        return Math.addExact(deliveryLeadTimeDays, safetyBufferDays);
    }

    /**
     * Indica se a quantidade conservadora de dias restantes já entrou na janela de reposição.
     *
     * @param conservativeDaysRemaining menor número de dias projetado (limite conservador)
     * @return {@code true} se {@code conservativeDaysRemaining <= triggerThresholdDays()}
     */
    public boolean isWithinReorderWindow(int conservativeDaysRemaining) {
        return conservativeDaysRemaining <= triggerThresholdDays();
    }

    /**
     * Calcula a data limite para disparar o pedido de reposição antes de zerar no prazo.
     *
     * @param earliestDepletionDate primeira data projetada de esgotamento
     * @return data recomendada de reposição
     */
    public LocalDate reorderDate(LocalDate earliestDepletionDate) {
        LocalDate validDate = Preconditions.requireNonNull(earliestDepletionDate, "earliestDepletionDate");
        return validDate.minusDays(triggerThresholdDays());
    }
}
