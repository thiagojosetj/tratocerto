package com.tratocerto.app.service;

import com.tratocerto.app.persistence.ConsumptionMetricBracketEntity;
import com.tratocerto.app.persistence.ConsumptionMetricBracketRepository;
import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.ConsumptionMetricProfileRepository;
import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.app.persistence.HerdEventEntity;
import com.tratocerto.app.persistence.HerdEventRepository;
import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.ProductRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.StockEventEntity;
import com.tratocerto.app.persistence.StockEventRepository;
import com.tratocerto.app.persistence.StockEventType;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

    private final ProducerRepository producerRepository;
    private final ProductRepository productRepository;
    private final StockAccountRepository stockAccountRepository;
    private final StockEventRepository stockEventRepository;
    private final HerdEventRepository herdEventRepository;
    private final ConsumptionMetricProfileRepository metricProfileRepository;
    private final ConsumptionMetricBracketRepository metricBracketRepository;
    private final LgpdConsentService lgpdConsentService;
    private final Clock businessClock;

    public StockProjectionApplicationService(
            ProducerRepository producerRepository,
            ProductRepository productRepository,
            StockAccountRepository stockAccountRepository,
            StockEventRepository stockEventRepository,
            HerdEventRepository herdEventRepository,
            ConsumptionMetricProfileRepository metricProfileRepository,
            ConsumptionMetricBracketRepository metricBracketRepository,
            LgpdConsentService lgpdConsentService,
            Clock businessClock) {
        this.producerRepository = producerRepository;
        this.productRepository = productRepository;
        this.stockAccountRepository = stockAccountRepository;
        this.stockEventRepository = stockEventRepository;
        this.herdEventRepository = herdEventRepository;
        this.metricProfileRepository = metricProfileRepository;
        this.metricBracketRepository = metricBracketRepository;
        this.lgpdConsentService = lgpdConsentService;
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
        Map<String, ProducerEntity> producersById = indexProducers(producerIds);
        Set<String> productIds = new HashSet<>();
        List<String> accountIds = new ArrayList<>(accounts.size());
        Map<String, StockKey> stockKeysByAccountId = new HashMap<>(accounts.size());
        for (StockAccountEntity account : accounts) {
            productIds.add(account.getProductId());
            accountIds.add(account.getId());
            stockKeysByAccountId.put(account.getId(), DomainPersistenceMapper.toStockKey(account));
        }

        Map<String, ProductEntity> productsById = indexProducts(productIds);
        Map<String, Instant> stockActivityByAccount = new HashMap<>();
        Map<String, List<StockEvent>> stockEventsByAccount =
                loadStockEventsByAccount(accountIds, stockKeysByAccountId, stockActivityByAccount);
        Map<String, Instant> herdActivityByProducer = new HashMap<>();
        Map<String, List<HerdEvent>> herdEventsByProducer =
                loadHerdEventsByProducer(producerIds, stockKeysByAccountId, herdActivityByProducer);
        MetricLookup metrics = loadBatchMetrics(productIds, accountIds);

        Map<StockKey, StockProjectionView> viewsByKey = new HashMap<>(accounts.size());
        List<ProjectionResult> unsortedResults = new ArrayList<>(accounts.size());
        for (StockAccountEntity account : accounts) {
            ProducerEntity producer = producersById.get(account.getProducerId());
            ProductEntity product = productsById.get(account.getProductId());
            if (producer == null || product == null) {
                throw new ResourceNotFoundException();
            }
            List<ConsumptionMetricProfile> applicableMetrics =
                    metrics.forAccount(account.getProductId(), account.getId());
            Instant latestActivity = maxInstant(
                    stockActivityByAccount.get(account.getId()),
                    maxInstant(
                            herdActivityByProducer.get(account.getProducerId()),
                            metrics.latestActivityForAccount(account.getProductId(), account.getId())));
            StockProjectionView view = computeProjectionView(
                    account,
                    today,
                    producer,
                    product,
                    stockEventsByAccount.getOrDefault(account.getId(), List.of()),
                    herdEventsByProducer.getOrDefault(account.getProducerId(), List.of()),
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
        ProducerEntity producer =
                producerRepository.findById(account.getProducerId()).orElseThrow(ResourceNotFoundException::new);
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        StockKey stockKey = DomainPersistenceMapper.toStockKey(account);
        List<StockEventEntity> stockEntities =
                stockEventRepository.findByStockAccountIdOrderByEventDateAscEventIdAsc(account.getId());
        Instant latestStockActivity = null;
        List<StockEvent> stockEvents = new ArrayList<>(stockEntities.size());
        for (StockEventEntity entity : stockEntities) {
            if (entity.getEventType() != StockEventType.PURCHASE_ORDERED) {
                latestStockActivity = maxInstant(latestStockActivity, entity.getRecordedAt());
            }
            stockEvents.add(DomainPersistenceMapper.toStockEvent(entity, stockKey));
        }

        List<StockAccountEntity> producerAccounts =
                stockAccountRepository.findByProducerIdOrderByIdAsc(account.getProducerId());
        Map<String, StockKey> stockKeysByAccountId = new HashMap<>(producerAccounts.size());
        for (StockAccountEntity producerAccount : producerAccounts) {
            stockKeysByAccountId.put(producerAccount.getId(), DomainPersistenceMapper.toStockKey(producerAccount));
        }
        List<HerdEventEntity> herdEntities =
                herdEventRepository.findByProducerIdOrderByEffectiveDateAscEventIdAsc(account.getProducerId());
        Instant latestHerdActivity = null;
        List<HerdEvent> herdEvents = new ArrayList<>(herdEntities.size());
        for (HerdEventEntity entity : herdEntities) {
            latestHerdActivity = maxInstant(latestHerdActivity, entity.getRecordedAt());
            herdEvents.add(DomainPersistenceMapper.toHerdEvent(entity, stockKeysByAccountId));
        }

        List<ConsumptionMetricProfileEntity> profileEntities =
                metricProfileRepository.findApplicableForStockAccount(account.getProductId(), account.getId());
        Instant latestMetricActivity = null;
        for (ConsumptionMetricProfileEntity entity : profileEntities) {
            latestMetricActivity = maxInstant(latestMetricActivity, entity.getRecordedAt());
        }
        List<ConsumptionMetricProfile> metricProfiles = hydrateMetricProfiles(profileEntities);
        Instant latestActivity = maxInstant(latestStockActivity, maxInstant(latestHerdActivity, latestMetricActivity));
        return computeProjectionView(
                account, asOfDate, producer, product, stockEvents, herdEvents, metricProfiles, latestActivity);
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

    private Map<String, ProducerEntity> indexProducers(List<String> producerIds) {
        Map<String, ProducerEntity> map = new HashMap<>(producerIds.size());
        for (ProducerEntity producer : producerRepository.findAllById(producerIds)) {
            map.put(producer.getId(), producer);
        }
        return map;
    }

    private Map<String, ProductEntity> indexProducts(Set<String> productIds) {
        Map<String, ProductEntity> map = new HashMap<>(productIds.size());
        for (ProductEntity product : productRepository.findAllById(productIds)) {
            map.put(product.getId(), product);
        }
        return map;
    }

    private Map<String, List<StockEvent>> loadStockEventsByAccount(
            List<String> accountIds,
            Map<String, StockKey> stockKeysByAccountId,
            Map<String, Instant> stockActivityByAccount) {
        Map<String, List<StockEvent>> grouped = new HashMap<>();
        for (StockEventEntity entity :
                stockEventRepository.findByStockAccountIdInOrderByStockAccountIdAscEventDateAscEventIdAsc(accountIds)) {
            if (entity.getEventType() != StockEventType.PURCHASE_ORDERED) {
                stockActivityByAccount.merge(
                        entity.getStockAccountId(),
                        entity.getRecordedAt(),
                        StockProjectionApplicationService::maxNonNullInstant);
            }
            StockKey key = stockKeysByAccountId.get(entity.getStockAccountId());
            grouped.computeIfAbsent(entity.getStockAccountId(), ignored -> new ArrayList<>())
                    .add(DomainPersistenceMapper.toStockEvent(entity, key));
        }
        return grouped;
    }

    private Map<String, List<HerdEvent>> loadHerdEventsByProducer(
            List<String> producerIds,
            Map<String, StockKey> stockKeysByAccountId,
            Map<String, Instant> herdActivityByProducer) {
        Map<String, List<HerdEvent>> grouped = new HashMap<>();
        for (HerdEventEntity entity :
                herdEventRepository.findByProducerIdInOrderByProducerIdAscEffectiveDateAscEventIdAsc(producerIds)) {
            herdActivityByProducer.merge(
                    entity.getProducerId(),
                    entity.getRecordedAt(),
                    StockProjectionApplicationService::maxNonNullInstant);
            grouped.computeIfAbsent(entity.getProducerId(), ignored -> new ArrayList<>())
                    .add(DomainPersistenceMapper.toHerdEvent(entity, stockKeysByAccountId));
        }
        return grouped;
    }

    private MetricLookup loadBatchMetrics(Set<String> productIds, List<String> accountIds) {
        List<ConsumptionMetricProfileEntity> profileEntities =
                metricProfileRepository.findApplicableForStockAccounts(productIds, accountIds);
        if (profileEntities.isEmpty()) {
            return new MetricLookup(Map.of(), Map.of(), Map.of(), Map.of());
        }
        Map<Long, List<ConsumptionMetricBracketEntity>> bracketsByRowId = groupBracketsByRowId(profileEntities);
        Map<String, List<ConsumptionMetricProfile>> storeByProduct = new HashMap<>();
        Map<String, List<ConsumptionMetricProfile>> clientByAccount = new HashMap<>();
        Map<String, Instant> storeActivityByProduct = new HashMap<>();
        Map<String, Instant> clientActivityByAccount = new HashMap<>();
        for (ConsumptionMetricProfileEntity entity : profileEntities) {
            ConsumptionMetricProfile profile = DomainPersistenceMapper.toMetricProfile(
                    entity, bracketsByRowId.getOrDefault(entity.getId(), List.of()));
            if (entity.getScopeType() == MetricScopeType.STORE_PRODUCT) {
                storeByProduct
                        .computeIfAbsent(entity.getProductId(), ignored -> new ArrayList<>())
                        .add(profile);
                storeActivityByProduct.merge(
                        entity.getProductId(),
                        entity.getRecordedAt(),
                        StockProjectionApplicationService::maxNonNullInstant);
            } else {
                clientByAccount
                        .computeIfAbsent(entity.getStockAccountId(), ignored -> new ArrayList<>())
                        .add(profile);
                clientActivityByAccount.merge(
                        entity.getStockAccountId(),
                        entity.getRecordedAt(),
                        StockProjectionApplicationService::maxNonNullInstant);
            }
        }
        return new MetricLookup(storeByProduct, clientByAccount, storeActivityByProduct, clientActivityByAccount);
    }

    private List<ConsumptionMetricProfile> hydrateMetricProfiles(List<ConsumptionMetricProfileEntity> profileEntities) {
        if (profileEntities.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ConsumptionMetricBracketEntity>> bracketsByProfileRowId = groupBracketsByRowId(profileEntities);
        return profileEntities.stream()
                .map(profileEntity -> DomainPersistenceMapper.toMetricProfile(
                        profileEntity, bracketsByProfileRowId.getOrDefault(profileEntity.getId(), List.of())))
                .toList();
    }

    private Map<Long, List<ConsumptionMetricBracketEntity>> groupBracketsByRowId(
            List<ConsumptionMetricProfileEntity> profileEntities) {
        List<Long> profileRowIds = profileEntities.stream()
                .map(ConsumptionMetricProfileEntity::getId)
                .toList();
        List<ConsumptionMetricBracketEntity> allBrackets =
                metricBracketRepository.findByMetricProfileRowIdInOrderByMetricProfileRowIdAscBracketOrderAsc(
                        profileRowIds);
        Map<Long, List<ConsumptionMetricBracketEntity>> bracketsByProfileRowId = new HashMap<>(profileEntities.size());
        for (ConsumptionMetricBracketEntity bracket : allBrackets) {
            bracketsByProfileRowId
                    .computeIfAbsent(bracket.getMetricProfileRowId(), ignored -> new ArrayList<>())
                    .add(bracket);
        }
        return bracketsByProfileRowId;
    }

    private static Instant maxInstant(Instant left, Instant right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isAfter(right) ? left : right;
    }

    private static Instant maxNonNullInstant(Instant left, Instant right) {
        return left.isAfter(right) ? left : right;
    }

    private record MetricLookup(
            Map<String, List<ConsumptionMetricProfile>> storeByProduct,
            Map<String, List<ConsumptionMetricProfile>> clientByAccount,
            Map<String, Instant> storeActivityByProduct,
            Map<String, Instant> clientActivityByAccount) {

        private Instant latestActivityForAccount(String productId, String stockAccountId) {
            return maxInstant(storeActivityByProduct.get(productId), clientActivityByAccount.get(stockAccountId));
        }

        private List<ConsumptionMetricProfile> forAccount(String productId, String stockAccountId) {
            List<ConsumptionMetricProfile> store = storeByProduct.getOrDefault(productId, List.of());
            List<ConsumptionMetricProfile> client = clientByAccount.getOrDefault(stockAccountId, List.of());
            if (client.isEmpty()) {
                return store;
            }
            if (store.isEmpty()) {
                return client;
            }
            List<ConsumptionMetricProfile> combined = new ArrayList<>(store.size() + client.size());
            combined.addAll(store);
            combined.addAll(client);
            return combined;
        }
    }
}
