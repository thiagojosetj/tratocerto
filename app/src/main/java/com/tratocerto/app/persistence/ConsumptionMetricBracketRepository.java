package com.tratocerto.app.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório append-only de faixas de peso pertencentes a perfis de consumo. */
public interface ConsumptionMetricBracketRepository extends JpaRepository<ConsumptionMetricBracketEntity, Long> {

    /** Carrega faixas em lote ordenadas por versão e índice de faixa. */
    List<ConsumptionMetricBracketEntity> findByMetricProfileRowIdInOrderByMetricProfileRowIdAscBracketOrderAsc(
            Collection<Long> metricProfileRowIds);
}
