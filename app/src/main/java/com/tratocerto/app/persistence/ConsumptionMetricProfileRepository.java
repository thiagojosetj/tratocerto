package com.tratocerto.app.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repositório append-only de versões de perfis de consumo. */
public interface ConsumptionMetricProfileRepository extends JpaRepository<ConsumptionMetricProfileEntity, Long> {

    /** Carrega perfis de loja do produto e sobrescritas específicas da conta de estoque. */
    @Query("""
            SELECT p
            FROM ConsumptionMetricProfileEntity p
            WHERE (p.scopeType = com.tratocerto.app.persistence.MetricScopeType.STORE_PRODUCT
                   AND p.productId = :productId)
               OR (p.scopeType = com.tratocerto.app.persistence.MetricScopeType.CLIENT_STOCK
                   AND p.stockAccountId = :stockAccountId)
            ORDER BY p.effectiveDate ASC, p.version ASC, p.id ASC
            """)
    List<ConsumptionMetricProfileEntity> findApplicableForStockAccount(
            @Param("productId") String productId, @Param("stockAccountId") String stockAccountId);

    /** Carrega em lote perfis de loja e sobrescritas aplicáveis a um conjunto de produtos e contas. */
    @Query("""
            SELECT p
            FROM ConsumptionMetricProfileEntity p
            WHERE (p.scopeType = com.tratocerto.app.persistence.MetricScopeType.STORE_PRODUCT
                   AND p.productId IN :productIds)
               OR (p.scopeType = com.tratocerto.app.persistence.MetricScopeType.CLIENT_STOCK
                   AND p.stockAccountId IN :stockAccountIds)
            ORDER BY p.effectiveDate ASC, p.version ASC, p.id ASC
            """)
    List<ConsumptionMetricProfileEntity> findApplicableForStockAccounts(
            @Param("productIds") Collection<String> productIds,
            @Param("stockAccountIds") Collection<String> stockAccountIds);

    /** Lista todas as versões de um perfil em ordem crescente de versão. */
    List<ConsumptionMetricProfileEntity> findByProfileIdOrderByVersionAsc(String profileId);

    /** Obtém a maior versão registrada para um {@code profileId}. */
    Optional<ConsumptionMetricProfileEntity> findTopByProfileIdOrderByVersionDesc(String profileId);

    /** Lista histórico de perfis de loja para um produto da versão mais recente para a mais antiga. */
    List<ConsumptionMetricProfileEntity> findByScopeTypeAndProductIdOrderByEffectiveDateDescVersionDescIdDesc(
            MetricScopeType scopeType, String productId);

    /** Lista histórico de perfis específicos de um cliente/cocho da versão mais recente para a mais antiga. */
    List<ConsumptionMetricProfileEntity> findByScopeTypeAndStockAccountIdOrderByEffectiveDateDescVersionDescIdDesc(
            MetricScopeType scopeType, String stockAccountId);

    /** Lista todos os perfis de um escopo ordenados por produto e vigência mais recente. */
    List<ConsumptionMetricProfileEntity> findByScopeTypeOrderByProductIdAscEffectiveDateDescVersionDescIdDesc(
            MetricScopeType scopeType);
}
