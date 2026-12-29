package com.tratocerto.app.service;

import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ProjectionResult;
import com.tratocerto.domain.ReorderPolicy;
import com.tratocerto.domain.ReorderQueue;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import com.tratocerto.domain.StockProjectionEngine;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquestra carregamento escopado de dados no PostgreSQL e delega integralmente o cálculo de projeção e fila ao
 * módulo puro {@code domain}.
 */
@Service
public class StockProjectionApplicationService {

    /** Horizonte padrão de simulação diária em projeções operacionais. */
    public static final int DEFAULT_HORIZON_DAYS = 365;

    private final StockAccountRepository stockAccountRepository;
    private final LgpdConsentService lgpdConsentService;
    private final BatchStockTimelineLoader timelineLoader;
    private final Clock businessClock;

    public StockProjectionApplicationService(
            StockAccountRepository stockAccountRepository,
            LgpdConsentService lgpdConsentService,
            BatchStockTimelineLoader timelineLoader,
            Clock businessClock) {
        this.stockAccountRepository = stockAccountRepository;
        this.lgpdConsentService = lgpdConsentService;
        this.timelineLoader = timelineLoader;
        this.businessClock = businessClock;
    }

    /** Projeta um estoque escopado estritamente pelo {@code producerId} autenticado (404 se alheio). */
    @Transactional(readOnly = true)
    public StockProjectionView projectForProducer(String producerId, String stockAccountId) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        return buildSingleProjectionView(account, BusinessTime.today(businessClock));
    }

    /**
     * Projeta um estoque para o vendedor em consulta única somente quando o produtor possui consentimento LGPD
     * {@code GRANTED} vigente; caso contrário, retorna 404 sem revelar existência ou conteúdo.
     */
    @Transactional(readOnly = true)
    public StockProjectionView projectForSeller(String stockAccountId) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account =
                stockAccountRepository.findConsentedById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        return buildSingleProjectionView(account, BusinessTime.today(businessClock));
    }

    /**
     * Lista e projeta todos os estoques pertencentes ao produtor autenticado ordenados por urgência, com carga
     * em lote ({@code O(1)} consultas).
     */
    @Transactional(readOnly = true)
    public List<StockProjectionView> producerStocks(String producerId) {
        Objects.requireNonNull(producerId, "producerId");
        List<StockAccountEntity> producerAccounts = stockAccountRepository.findByProducerIdOrderByIdAsc(producerId);
        if (producerAccounts.isEmpty()) {
            return List.of();
        }
        return projectAccountsBatch(List.of(producerId), producerAccounts);
    }

    /**
     * Monta a fila operacional do vendedor ordenada por urgência e data de reposição carregando dados em lote apenas
     * de produtores com consentimento LGPD ativo.
     */
    @Transactional(readOnly = true)
    public List<StockProjectionView> sellerReorderQueue() {
        List<String> consentedProducerIds = lgpdConsentService.currentlyConsentedProducerIds();
        if (consentedProducerIds.isEmpty()) {
            return List.of();
        }
        List<StockAccountEntity> consentedAccounts =
                stockAccountRepository.findByProducerIdInOrderByIdAsc(consentedProducerIds);
        if (consentedAccounts.isEmpty()) {
            return List.of();
        }
        return projectAccountsBatch(consentedProducerIds, consentedAccounts);
    }

    private List<StockProjectionView> projectAccountsBatch(
            List<String> producerIds, List<StockAccountEntity> accounts) {
        LocalDate today = BusinessTime.today(businessClock);
        BatchStockTimelineLoader.BatchTimelineData batch = timelineLoader.loadBatch(producerIds, accounts);

        Map<StockKey, StockProjectionView> viewsByKey = new HashMap<>(accounts.size());
        List<ProjectionResult> unsortedResults = new ArrayList<>(accounts.size());
        for (StockAccountEntity account : accounts) {
            ProducerEntity producer = batch.producersById().get(account.getProducerId());
            ProductEntity product = batch.productsById().get(account.getProductId());
            if (producer == null || product == null) {
                throw new ResourceNotFoundException();
            }
            List<ConsumptionMetricProfile> applicableMetrics =
                    batch.metrics().forAccount(account.getProductId(), account.getId());
            Instant latestActivity = BatchStockTimelineLoader.maxInstant(
                    batch.stockActivityByAccount().get(account.getId()),
                    BatchStockTimelineLoader.maxInstant(
                            batch.herdActivityByProducer().get(account.getProducerId()),
                            batch.metrics().latestActivityForAccount(account.getProductId(), account.getId())));
            StockProjectionView view = computeProjectionView(
                    account,
                    today,
                    producer,
                    product,
                    batch.stockEventsByAccount().getOrDefault(account.getId(), List.of()),
                    batch.herdEventsByProducer().getOrDefault(account.getProducerId(), List.of()),
                    applicableMetrics,
                    latestActivity);
            viewsByKey.put(view.result().stockKey(), view);
            unsortedResults.add(view.result());
        }
        return ReorderQueue.sortForSeller(unsortedResults).stream()
                .map(result -> viewsByKey.get(result.stockKey()))
                .toList();
    }

    private StockProjectionView buildSingleProjectionView(StockAccountEntity account, LocalDate asOfDate) {
        BatchStockTimelineLoader.SingleAccountTimeline single = timelineLoader.loadSingleAccount(account);
        return computeProjectionView(
                account,
                asOfDate,
                single.producer(),
                single.product(),
                single.stockEvents(),
                single.herdEvents(),
                single.metricProfiles(),
                single.latestMaterialActivityAt());
    }

    private StockProjectionView computeProjectionView(
            StockAccountEntity account,
            LocalDate asOfDate,
            ProducerEntity producer,
            ProductEntity product,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> metricProfiles,
            Instant latestMaterialActivityAt) {
        StockKey stockKey = DomainPersistenceMapper.toStockKey(account);
        PackagingUnit packagingUnit = DomainPersistenceMapper.toPackagingUnit(product);
        ReorderPolicy reorderPolicy = DomainPersistenceMapper.toReorderPolicy(account);
        ProjectionResult result = StockProjectionEngine.project(
                stockKey,
                asOfDate,
                packagingUnit,
                stockEvents,
                herdEvents,
                metricProfiles,
                DomainPersistenceMapper.toSeasonCalendar(account),
                reorderPolicy,
                DEFAULT_HORIZON_DAYS);
        return new StockProjectionView(
                account.getId(),
                producer.getOperationalLabel(),
                product.getName(),
                account.getTroughId(),
                reorderPolicy,
                latestMaterialActivityAt,
                result);
    }
}
