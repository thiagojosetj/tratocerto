package com.tratocerto.app.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Repositório append-only do histórico de consentimento LGPD. */
public interface LgpdConsentEventRepository extends JpaRepository<LgpdConsentEventEntity, Long> {

    /** Obtém o evento mais recente de consentimento de um produtor. */
    Optional<LgpdConsentEventEntity> findTopByProducerIdOrderByIdDesc(String producerId);

    /** Lista o histórico completo do consentimento do produtor (mais recente primeiro). */
    List<LgpdConsentEventEntity> findByProducerIdOrderByIdDesc(String producerId);

    /** Retorna os IDs dos produtores cujo último evento LGPD vigente é {@code GRANTED}. */
    @Query("""
            SELECT e.producerId
            FROM LgpdConsentEventEntity e
            WHERE e.id = (
                SELECT MAX(latest.id)
                FROM LgpdConsentEventEntity latest
                WHERE latest.producerId = e.producerId
            )
            AND e.status = com.tratocerto.app.persistence.LgpdConsentStatus.GRANTED
            """)
    List<String> findCurrentlyConsentedProducerIds();
}
