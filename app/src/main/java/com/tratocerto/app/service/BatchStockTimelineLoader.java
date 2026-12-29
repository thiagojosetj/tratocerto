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
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Carregador em lote e por conta única de eventos de estoque, rebanho e métricas versionadas, compartilhado entre
 * projeções operacionais e relatórios comparativos sem consultas N+1.
 */
@Component
class BatchStockTimelineLoader {

    private final ProducerRepository producerRepository;
    private final ProductRepository productRepository;
    private final StockAccountRepository stockAccountRepository;
    private final StockEventRepository stockEventRepository;
    private final HerdEventRepository herdEventRepository;
    private final ConsumptionMetricProfileRepository metricProfileRepository;
    private final ConsumptionMetricBracketRepository metricBracketRepository;

    BatchStockTimelineLoader(
            ProducerRepository producerRepository,
            ProductRepository productRepository,
            StockAccountRepository stockAccountRepository,
            StockEventRepository stockEventRepository,
            HerdEventRepository herdEventRepository,
            ConsumptionMetricProfileRepository metricProfileRepository,
            ConsumptionMetricBracketRepository metricBracketRepository) {
        this.producerRepository = producerRepository;
        this.productRepository = productRepository;
        this.stockAccountRepository = stockAccountRepository;
        this.stockEventRepository = stockEventRepository;
        this.herdEventRepository = herdEventRepository;
        this.metricProfileRepository = metricProfileRepository;
        this.metricBracketRepository = metricBracketRepository;
    }

    BatchTimelineData loadBatch(List<String> producerIds, List<StockAccountEntity> accounts) {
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

        return new BatchTimelineData(
                producersById,
                productsById,
                stockKeysByAccountId,
                stockEventsByAccount,
                stockActivityByAccount,
                herdEventsByProducer,
                herdActivityByProducer,
                metrics);
    }

    SingleAccountTimeline loadSingleAccount(StockAccountEntity account) {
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
        List<ConsumptionMetricProfile> metricProfiles =
                MetricHistorySupport.hydrateProfiles(profileEntities, metricBracketRepository);
        Instant latestActivity = maxInstant(latestStockActivity, maxInstant(latestHerdActivity, latestMetricActivity));

        return new SingleAccountTimeline(
                producer, product, stockKey, stockEvents, herdEvents, profileEntities, metricProfiles, latestActivity);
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
                        BatchStockTimelineLoader::maxNonNullInstant);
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
                    entity.getProducerId(), entity.getRecordedAt(), BatchStockTimelineLoader::maxNonNullInstant);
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
        Map<Long, List<ConsumptionMetricBracketEntity>> bracketsByRowId =
                MetricHistorySupport.groupBracketsByRowId(profileEntities, metricBracketRepository);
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
                        entity.getProductId(), entity.getRecordedAt(), BatchStockTimelineLoader::maxNonNullInstant);
            } else {
                clientByAccount
                        .computeIfAbsent(entity.getStockAccountId(), ignored -> new ArrayList<>())
                        .add(profile);
                clientActivityByAccount.merge(
                        entity.getStockAccountId(),
                        entity.getRecordedAt(),
                        BatchStockTimelineLoader::maxNonNullInstant);
            }
        }
        return new MetricLookup(storeByProduct, clientByAccount, storeActivityByProduct, clientActivityByAccount);
    }

    static Instant maxInstant(Instant left, Instant right) {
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

    record BatchTimelineData(
            Map<String, ProducerEntity> producersById,
            Map<String, ProductEntity> productsById,
            Map<String, StockKey> stockKeysByAccountId,
            Map<String, List<StockEvent>> stockEventsByAccount,
            Map<String, Instant> stockActivityByAccount,
            Map<String, List<HerdEvent>> herdEventsByProducer,
            Map<String, Instant> herdActivityByProducer,
            MetricLookup metrics) {}

    record SingleAccountTimeline(
            ProducerEntity producer,
            ProductEntity product,
            StockKey stockKey,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfileEntity> metricProfileEntities,
            List<ConsumptionMetricProfile> metricProfiles,
            Instant latestMaterialActivityAt) {}

    record MetricLookup(
            Map<String, List<ConsumptionMetricProfile>> storeByProduct,
            Map<String, List<ConsumptionMetricProfile>> clientByAccount,
            Map<String, Instant> storeActivityByProduct,
            Map<String, Instant> clientActivityByAccount) {

        Instant latestActivityForAccount(String productId, String stockAccountId) {
            return maxInstant(storeActivityByProduct.get(productId), clientActivityByAccount.get(stockAccountId));
        }

        List<ConsumptionMetricProfile> forAccount(String productId, String stockAccountId) {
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
