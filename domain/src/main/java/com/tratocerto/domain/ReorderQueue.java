package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * Ordenação da fila operacional do vendedor pela urgência e data de reposição (PRODUCT_SPEC §3.4).
 */
public final class ReorderQueue {

    private static final Comparator<ProjectionResult> SELLER_ORDER = Comparator.comparingInt(
                    (ProjectionResult result) -> result.alertLevel().priorityRank())
            .thenComparing(result -> result.reorderDate().orElse(LocalDate.MAX), Comparator.naturalOrder())
            .thenComparing(result -> result.stockKey().clientId())
            .thenComparing(result -> result.stockKey().productId())
            .thenComparing(result -> result.stockKey().troughId());

    private ReorderQueue() {}

    /**
     * Ordena projeções pela prioridade de reposição e menor data de reposição, com desempate determinístico.
     *
     * @param results lista de projeções calculadas
     * @return lista imutável ordenada para ação do vendedor
     */
    public static List<ProjectionResult> sortForSeller(List<ProjectionResult> results) {
        List<ProjectionResult> validResults = Preconditions.requireNonNull(results, "results");
        return validResults.stream()
                .peek(result -> Preconditions.requireNonNull(result, "result"))
                .sorted(SELLER_ORDER)
                .toList();
    }
}
