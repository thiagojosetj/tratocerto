package com.tratocerto.app.service;

import com.tratocerto.app.persistence.ConsumptionMetricBracketEntity;
import com.tratocerto.app.persistence.ConsumptionMetricBracketRepository;
import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.ConsumptionMetricProfileRepository;
import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.app.persistence.HerdEventEntity;
import com.tratocerto.app.persistence.HerdEventRepository;
import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.StockEventRepository;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.HerdTimeline;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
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

/** Serviço de gravação append-only validado pelas regras imutáveis do {@code domain}. */
@Service
public class StockWriteService {

    private final ProducerRepository producerRepository;
    private final ProductRepository productRepository;
    private final StockAccountRepository stockAccountRepository;
    private final StockEventRepository stockEventRepository;
    private final HerdEventRepository herdEventRepository;
    private final ConsumptionMetricProfileRepository metricProfileRepository;
    private final ConsumptionMetricBracketRepository metricBracketRepository;
    private final Clock businessClock;

    public StockWriteService(
            ProducerRepository producerRepository,
            ProductRepository productRepository,
            StockAccountRepository stockAccountRepository,
            StockEventRepository stockEventRepository,
            HerdEventRepository herdEventRepository,
            ConsumptionMetricProfileRepository metricProfileRepository,
            ConsumptionMetricBracketRepository metricBracketRepository,
            Clock businessClock) {
        this.producerRepository = producerRepository;
        this.productRepository = productRepository;
        this.stockAccountRepository = stockAccountRepository;
        this.stockEventRepository = stockEventRepository;
        this.herdEventRepository = herdEventRepository;
        this.metricProfileRepository = metricProfileRepository;
        this.metricBracketRepository = metricBracketRepository;
        this.businessClock = businessClock;
    }

    /** Grava evento de estoque em nome do vendedor validando autoria, conta de destino e unicidade do ID. */
    @Transactional
    public void recordSellerStockEvent(String stockAccountId, StockEvent event) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        Objects.requireNonNull(event, "event");
        if (event.author() != EventAuthor.SELLER) {
            throw new IllegalArgumentException("Seller stock event must have author SELLER");
        }
        StockAccountEntity account =
                stockAccountRepository.findById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        persistStockEvent(account, event);
    }

    /** Grava evento de estoque em nome de um produtor, retornando 404 caso a conta não lhe pertença. */
    @Transactional
    public void recordProducerStockEvent(String producerId, String stockAccountId, StockEvent event) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        Objects.requireNonNull(event, "event");
        if (event.author() != EventAuthor.PRODUCER) {
            throw new IllegalArgumentException("Producer stock event must have author PRODUCER");
        }
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        persistStockEvent(account, event);
    }

    /**
     * Grava evento append-only de rebanho sob lock do produtor, validando consistência completa da
     * {@link HerdTimeline} antes de persistir.
     */
    @Transactional
    public void recordHerdEvent(String producerId, HerdEvent event) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(event, "event");
        producerRepository.findByIdForUpdate(producerId).orElseThrow(ResourceNotFoundException::new);
        if (herdEventRepository.existsById(event.eventId())) {
            throw new IllegalArgumentException("Duplicate herd eventId: " + event.eventId());
        }
        List<StockAccountEntity> producerAccounts = stockAccountRepository.findByProducerIdOrderByIdAsc(producerId);
        Map<StockKey, String> accountIdsByKey = new HashMap<>(producerAccounts.size());
        Map<String, StockKey> stockKeysByAccountId = new HashMap<>(producerAccounts.size());
        for (StockAccountEntity account : producerAccounts) {
            StockKey key = DomainPersistenceMapper.toStockKey(account);
            accountIdsByKey.put(key, account.getId());
            stockKeysByAccountId.put(account.getId(), key);
        }

        List<HerdEventEntity> existingEntities =
                herdEventRepository.findByProducerIdOrderByEffectiveDateAscEventIdAsc(producerId);
        List<HerdEvent> combinedTimeline = new ArrayList<>(existingEntities.size() + 1);
        LocalDate maxDate = event.effectiveDate();
        for (HerdEventEntity existingEntity : existingEntities) {
            HerdEvent mapped = DomainPersistenceMapper.toHerdEvent(existingEntity, stockKeysByAccountId);
            combinedTimeline.add(mapped);
            if (mapped.effectiveDate().isAfter(maxDate)) {
                maxDate = mapped.effectiveDate();
            }
        }
        combinedTimeline.add(event);
        HerdTimeline.stateOn(maxDate, combinedTimeline);

        herdEventRepository.saveAndFlush(DomainPersistenceMapper.toHerdEventEntity(
                producerId, event, accountIdsByKey, Instant.now(businessClock)));
    }

    /** Persiste nova versão imutável de perfil de consumo na área do vendedor sob lock do alvo. */
    @Transactional
    public ConsumptionMetricProfile saveSellerMetricProfileVersion(
            ConsumptionMetricProfile profile, MetricScopeType scopeType, String productId, String stockAccountId) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(scopeType, "scopeType");
        Objects.requireNonNull(productId, "productId");
        if (profile.author() != EventAuthor.SELLER) {
            throw new IllegalArgumentException("Seller metric version must be authored by SELLER");
        }
        validateMetricScopeAndSource(profile, scopeType, stockAccountId);
        if (scopeType == MetricScopeType.STORE_PRODUCT) {
            productRepository.findByIdForUpdate(productId).orElseThrow(ResourceNotFoundException::new);
        } else {
            StockAccountEntity account = stockAccountRepository
                    .findByIdForUpdate(stockAccountId)
                    .orElseThrow(ResourceNotFoundException::new);
            if (!account.getProductId().equals(productId)) {
                throw new IllegalArgumentException("stockAccountId belongs to another product");
            }
        }
        return persistMetricProfileVersion(profile, scopeType, productId, stockAccountId);
    }

    /** Persiste nova versão de sobrescrita no cliente escopada estritamente ao produtor (404 se alheio). */
    @Transactional
    public ConsumptionMetricProfile saveProducerMetricProfileVersion(
            String producerId, ConsumptionMetricProfile profile, String stockAccountId) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        if (profile.author() != EventAuthor.PRODUCER) {
            throw new IllegalArgumentException("Producer metric version must be authored by PRODUCER");
        }
        validateMetricScopeAndSource(profile, MetricScopeType.CLIENT_STOCK, stockAccountId);
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerIdForUpdate(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        return persistMetricProfileVersion(
                profile, MetricScopeType.CLIENT_STOCK, account.getProductId(), stockAccountId);
    }

    private void persistStockEvent(StockAccountEntity account, StockEvent event) {
        StockKey expected = DomainPersistenceMapper.toStockKey(account);
        if (!expected.equals(event.stockKey())) {
            throw new IllegalArgumentException("StockEvent stockKey does not match target StockAccount");
        }
        if (stockEventRepository.existsById(event.eventId())) {
            throw new IllegalArgumentException("Duplicate stock eventId: " + event.eventId());
        }
        stockEventRepository.saveAndFlush(
                DomainPersistenceMapper.toStockEventEntity(account.getId(), event, Instant.now(businessClock)));
    }

    private ConsumptionMetricProfile persistMetricProfileVersion(
            ConsumptionMetricProfile profile, MetricScopeType scopeType, String productId, String stockAccountId) {
        ConsumptionMetricProfileEntity existing = metricProfileRepository
                .findTopByProfileIdOrderByVersionDesc(profile.profileId())
                .orElse(null);
        if (existing == null) {
            if (profile.version() != 1) {
                throw new IllegalArgumentException("Initial metric version must be 1");
            }
        } else {
            if (existing.getScopeType() != scopeType
                    || !existing.getProductId().equals(productId)
                    || !Objects.equals(existing.getStockAccountId(), stockAccountId)) {
                throw new IllegalArgumentException(
                        "New version of metric profile cannot change scopeType, productId or stockAccountId");
            }
            if (profile.version() != existing.getVersion() + 1) {
                throw new IllegalArgumentException("New metric version must be " + (existing.getVersion() + 1));
            }
            if (profile.effectiveDate().isBefore(existing.getEffectiveDate())) {
                throw new IllegalArgumentException(
                        "New metric version effectiveDate cannot precede previous version effectiveDate");
            }
        }

        ConsumptionMetricProfileEntity savedProfile =
                metricProfileRepository.saveAndFlush(DomainPersistenceMapper.toMetricProfileEntity(
                        profile, scopeType, productId, stockAccountId, Instant.now(businessClock)));
        List<ConsumptionMetricBracketEntity> brackets =
                DomainPersistenceMapper.toMetricBracketEntities(savedProfile.getId(), profile);
        metricBracketRepository.saveAllAndFlush(brackets);
        return profile;
    }

    private static void validateMetricScopeAndSource(
            ConsumptionMetricProfile profile, MetricScopeType scopeType, String stockAccountId) {
        if (scopeType == MetricScopeType.STORE_PRODUCT) {
            if (stockAccountId != null) {
                throw new IllegalArgumentException("STORE_PRODUCT metric must not reference a stockAccountId");
            }
            if (profile.source() != MetricSource.REFERENCE_DEFAULT_ACCEPTED
                    && profile.source() != MetricSource.SELLER_METRIC) {
                throw new IllegalArgumentException(
                        "STORE_PRODUCT metric requires REFERENCE_DEFAULT_ACCEPTED or SELLER_METRIC source");
            }
            return;
        }
        if (stockAccountId == null) {
            throw new IllegalArgumentException("CLIENT_STOCK metric requires a stockAccountId");
        }
        if (profile.source() != MetricSource.CLIENT_OVERRIDE && profile.source() != MetricSource.MEASURED_CHECK) {
            throw new IllegalArgumentException("CLIENT_STOCK metric requires CLIENT_OVERRIDE or MEASURED_CHECK source");
        }
    }
}
