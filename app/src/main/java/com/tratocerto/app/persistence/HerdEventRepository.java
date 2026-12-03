package com.tratocerto.app.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório append-only de eventos de rebanho por produtor. */
public interface HerdEventRepository extends JpaRepository<HerdEventEntity, String> {

    /** Carrega histórico completo ordenado do rebanho de um produtor. */
    List<HerdEventEntity> findByProducerIdOrderByEffectiveDateAscEventIdAsc(String producerId);

    /** Carrega histórico completo ordenado em lote para múltiplos produtores. */
    List<HerdEventEntity> findByProducerIdInOrderByProducerIdAscEffectiveDateAscEventIdAsc(
            Collection<String> producerIds);
}
