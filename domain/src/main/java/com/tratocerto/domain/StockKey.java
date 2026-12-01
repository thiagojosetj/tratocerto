package com.tratocerto.domain;

/**
 * Identificador composto de estoque independente por cliente, produto e cocho/ponto de fornecimento (§7 do AGENTS.md).
 */
public record StockKey(String clientId, String productId, String troughId) {

    /** Valida que cliente, produto e cocho são informados. */
    public StockKey {
        Preconditions.requireNonBlank(clientId, "clientId");
        Preconditions.requireNonBlank(productId, "productId");
        Preconditions.requireNonBlank(troughId, "troughId");
    }
}
