package com.tratocerto.app.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repositório append-only de ciências registradas para avisos internos por conta e papel. */
public interface AlertAcknowledgementRepository extends JpaRepository<AlertAcknowledgementEntity, Long> {

    /** Lista em lote as ciências mais recentes (limitadas por {@link Pageable}) para contas autorizadas. */
    List<AlertAcknowledgementEntity> findByStockAccountIdInAndRecipientRoleOrderByIdDesc(
            Collection<String> stockAccountIds, UserRole recipientRole, Pageable pageable);

    /** Lista em lote apenas a ciência mais recente compatível com cada impressão digital ativa. */
    @Query("""
            SELECT a
            FROM AlertAcknowledgementEntity a
            WHERE a.id IN (
                SELECT MAX(sub.id)
                FROM AlertAcknowledgementEntity sub
                WHERE sub.stockAccountId IN :accountIds
                  AND sub.recipientRole = :role
                  AND sub.conditionFingerprint IN :fingerprints
                GROUP BY sub.stockAccountId, sub.conditionFingerprint
            )
            """)
    List<AlertAcknowledgementEntity> findLatestMatchingByAccountsAndRoleAndFingerprints(
            @Param("accountIds") Collection<String> accountIds,
            @Param("role") UserRole role,
            @Param("fingerprints") Collection<String> fingerprints);

    /** Lista IDs de contas autorizadas que já possuem ao menos uma ciência histórica neste papel. */
    @Query("""
            SELECT DISTINCT a.stockAccountId
            FROM AlertAcknowledgementEntity a
            WHERE a.stockAccountId IN :accountIds
              AND a.recipientRole = :role
            """)
    List<String> findAccountIdsWithAnyAcknowledgement(
            @Param("accountIds") Collection<String> accountIds, @Param("role") UserRole role);

    /** Verifica se a conta já possui qualquer ciência anterior registrada neste papel. */
    boolean existsByStockAccountIdAndRecipientRole(String stockAccountId, UserRole recipientRole);

    /** Lista ciências de uma conta específica para um papel (usado em auditoria/teste). */
    List<AlertAcknowledgementEntity> findByStockAccountIdAndRecipientRoleOrderByIdDesc(
            String stockAccountId, UserRole recipientRole);

    /** Verifica se já existe ciência para a mesma conta, papel e impressão digital da condição atual. */
    Optional<AlertAcknowledgementEntity> findTopByStockAccountIdAndRecipientRoleAndConditionFingerprintOrderByIdDesc(
            String stockAccountId, UserRole recipientRole, String conditionFingerprint);
}
