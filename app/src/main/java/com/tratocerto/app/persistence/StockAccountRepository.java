package com.tratocerto.app.persistence;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repositório JPA de contas independentes de estoque, sempre escopável por produtor. */
public interface StockAccountRepository extends JpaRepository<StockAccountEntity, String> {

    /** Busca conta de estoque garantindo pertencimento ao produtor autenticado. */
    Optional<StockAccountEntity> findByIdAndProducerId(String id, String producerId);

    /** Busca conta com lock pessimista para serializar versões de métricas do vendedor. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM StockAccountEntity s WHERE s.id = :id")
    Optional<StockAccountEntity> findByIdForUpdate(@Param("id") String id);

    /** Busca conta pertencente ao produtor com lock pessimista para serializar sobrescritas do cliente. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM StockAccountEntity s WHERE s.id = :id AND s.producerId = :producerId")
    Optional<StockAccountEntity> findByIdAndProducerIdForUpdate(
            @Param("id") String id, @Param("producerId") String producerId);

    /** Busca conta em consulta única somente se o produtor possuir consentimento LGPD {@code GRANTED} vigente. */
    @Query("""
            SELECT s
            FROM StockAccountEntity s
            WHERE s.id = :stockAccountId
              AND EXISTS (
                  SELECT 1
                  FROM LgpdConsentEventEntity e
                  WHERE e.producerId = s.producerId
                    AND e.id = (
                        SELECT MAX(latest.id)
                        FROM LgpdConsentEventEntity latest
                        WHERE latest.producerId = s.producerId
                    )
                    AND e.status = com.tratocerto.app.persistence.LgpdConsentStatus.GRANTED
              )
            """)
    Optional<StockAccountEntity> findConsentedById(@Param("stockAccountId") String stockAccountId);

    /** Lista todas as contas de estoque pertencentes a um produtor. */
    List<StockAccountEntity> findByProducerIdOrderByIdAsc(String producerId);

    /** Lista contas de estoque pertencentes a um conjunto autorizado de produtores. */
    List<StockAccountEntity> findByProducerIdInOrderByIdAsc(Collection<String> producerIds);
}
