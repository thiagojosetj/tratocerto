package com.tratocerto.app.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório append-only de eventos de estoque. */
public interface StockEventRepository extends JpaRepository<StockEventEntity, String> {

    /** Carrega histórico ordenado de eventos de um estoque. */
    List<StockEventEntity> findByStockAccountIdOrderByEventDateAscEventIdAsc(String stockAccountId);

    /** Carrega histórico ordenado em lote para múltiplas contas de estoque. */
    List<StockEventEntity> findByStockAccountIdInOrderByStockAccountIdAscEventDateAscEventIdAsc(
            Collection<String> stockAccountIds);
}
