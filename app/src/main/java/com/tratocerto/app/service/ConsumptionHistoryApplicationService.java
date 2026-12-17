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
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.ConsumptionHistoryReport;
import com.tratocerto.domain.ConsumptionHistoryReportEngine;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.ConsumptionReportStatus;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquestra relatórios históricos comparativos (consumo projetado na loja, declarado no cliente e real medido)
 * mantendo 100% da matemática no {@code domain}, carga em lote sem N+1, consentimento LGPD e isolamento HTTP 404.
 */
@Service
public class ConsumptionHistoryApplicationService {

    private static final Comparator<HistoryReportFilterOption> OPTION_ORDER =
            Comparator.comparing(HistoryReportFilterOption::label).thenComparing(HistoryReportFilterOption::id);

    private final ProducerRepository producerRepository;
    private final ProductRepository productRepository;
    private final StockAccountRepository stockAccountRepository;
    private final StockEventRepository stockEventRepository;
    private final HerdEventRepository herdEventRepository;
    private final ConsumptionMetricProfileRepository metricProfileRepository;
    private final ConsumptionMetricBracketRepository metricBracketRepository;
    private final LgpdConsentService lgpdConsentService;
    private final Clock businessClock;

    public ConsumptionHistoryApplicationService(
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

    /**
     * Carrega a central comparativa do vendedor exclusivamente para produtores com consentimento LGPD vigente,
     * aplicando filtros seguros sem revelar existência de produtores revogados ou inexistentes.
     */
    @Transactional(readOnly = true)
    public SellerHistoryReportCenterView loadSellerReportCenter(
            String producerIdFilter, String productIdFilter, String statusFilter) {
        LocalDate today = BusinessTime.today(businessClock);
        String normalizedStatus = normalizeStatusFilter(statusFilter);
        String cleanProducerFilter = cleanOptionalId(producerIdFilter);
        String cleanProductFilter = cleanOptionalId(productIdFilter);

        List<String> consentedProducerIds = lgpdConsentService.currentlyConsentedProducerIds();
        if (consentedProducerIds.isEmpty()) {
            return new SellerHistoryReportCenterView(
                    today, 0, 0, 0, 0, 0, List.of(), List.of(), "", "", normalizedStatus, List.of());
        }
        List<StockAccountEntity> consentedAccounts =
                stockAccountRepository.findByProducerIdInOrderByIdAsc(consentedProducerIds);
        if (consentedAccounts.isEmpty()) {
            return new SellerHistoryReportCenterView(
                    today, 0, 0, 0, 0, 0, List.of(), List.of(), "", "", normalizedStatus, List.of());
        }

        BatchReportData batch = buildReportsBatch(consentedProducerIds, consentedAccounts, today);
        List<HistoryReportFilterOption> producerOptions = buildProducerOptions(batch.reports());
        List<HistoryReportFilterOption> productOptions = buildProductOptions(batch.reports());

        // Nunca reflete ID de produtor fora do conjunto consentido
        String effectiveSelectedProducer = hasOption(producerOptions, cleanProducerFilter) ? cleanProducerFilter : "";
        String effectiveSelectedProduct = hasOption(productOptions, cleanProductFilter) ? cleanProductFilter : "";

        ReportCounts counts = ReportCounts.from(batch.reports());
        List<StockHistoryReportView> filtered = batch.reports().stream()
                .filter(view ->
                        cleanProducerFilter.isEmpty() || view.producerId().equals(cleanProducerFilter))
                .filter(view -> cleanProductFilter.isEmpty() || view.productId().equals(cleanProductFilter))
                .filter(view -> matchesStatusFilter(view.report().status(), normalizedStatus))
                .toList();

        return new SellerHistoryReportCenterView(
                today,
                batch.reports().size(),
                counts.measured(),
                counts.inconsistency(),
                counts.openOnly(),
                counts.insufficient(),
                producerOptions,
                productOptions,
                effectiveSelectedProducer,
                effectiveSelectedProduct,
                normalizedStatus,
                filtered);
    }

    /**
     * Carrega o relatório histórico detalhado de um estoque para o vendedor somente quando há consentimento LGPD
     * vigente; caso contrário, lança {@link ResourceNotFoundException} (HTTP 404).
     */
    @Transactional(readOnly = true)
    public HistoryReportDetailView loadSellerStockReportDetail(String stockAccountId) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account =
                stockAccountRepository.findConsentedById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        return buildSingleReportDetail(account, null);
    }

    /** Carrega a central comparativa do produtor autenticado (disponível mesmo com LGPD revogado). */
    @Transactional(readOnly = true)
    public ProducerHistoryReportCenterView loadProducerReportCenter(
            String producerId, String productIdFilter, String statusFilter) {
        Objects.requireNonNull(producerId, "producerId");
        ProducerEntity producer = producerRepository.findById(producerId).orElseThrow(ResourceNotFoundException::new);
        LocalDate today = BusinessTime.today(businessClock);
        String normalizedStatus = normalizeStatusFilter(statusFilter);
        String cleanProductFilter = cleanOptionalId(productIdFilter);
        boolean granted = lgpdConsentService.isSellerVisibilityGranted(producerId);

        List<StockAccountEntity> producerAccounts = stockAccountRepository.findByProducerIdOrderByIdAsc(producerId);
        if (producerAccounts.isEmpty()) {
            return new ProducerHistoryReportCenterView(
                    producer.getOperationalLabel(),
                    today,
                    granted,
                    0,
                    0,
                    0,
                    0,
                    0,
                    List.of(),
                    "",
                    normalizedStatus,
                    List.of());
        }

        BatchReportData batch = buildReportsBatch(List.of(producerId), producerAccounts, today);
        List<HistoryReportFilterOption> productOptions = buildProductOptions(batch.reports());
        String effectiveSelectedProduct = hasOption(productOptions, cleanProductFilter) ? cleanProductFilter : "";

        ReportCounts counts = ReportCounts.from(batch.reports());
        List<StockHistoryReportView> filtered = batch.reports().stream()
                .filter(view -> cleanProductFilter.isEmpty() || view.productId().equals(cleanProductFilter))
                .filter(view -> matchesStatusFilter(view.report().status(), normalizedStatus))
                .toList();

        return new ProducerHistoryReportCenterView(
                producer.getOperationalLabel(),
                today,
                granted,
                batch.reports().size(),
                counts.measured(),
                counts.inconsistency(),
                counts.openOnly(),
                counts.insufficient(),
                productOptions,
                effectiveSelectedProduct,
                normalizedStatus,
                filtered);
    }

    /**
     * Carrega o relatório histórico detalhado de um estoque do produtor autenticado; lança
     * {@link ResourceNotFoundException} (HTTP 404) se o estoque pertencer a outro produtor ou não existir.
     */
    @Transactional(readOnly = true)
    public HistoryReportDetailView loadProducerStockReportDetail(String producerId, String stockAccountId) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        boolean granted = lgpdConsentService.isSellerVisibilityGranted(producerId);
        return buildSingleReportDetail(account, granted);
    }

    private BatchReportData buildReportsBatch(
            List<String> producerIds, List<StockAccountEntity> accounts, LocalDate today) {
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
        Map<String, List<StockEvent>> stockEventsByAccount = loadStockEventsByAccount(accountIds, stockKeysByAccountId);
        Map<String, List<HerdEvent>> herdEventsByProducer = loadHerdEventsByProducer(producerIds, stockKeysByAccountId);
        MetricLookup metrics = loadBatchMetrics(productIds, accountIds);

        Map<StockKey, StockHistoryReportView> viewsByKey = new HashMap<>(accounts.size());
        List<ConsumptionHistoryReport> unsortedReports = new ArrayList<>(accounts.size());
        for (StockAccountEntity account : accounts) {
            ProducerEntity producer = producersById.get(account.getProducerId());
            ProductEntity product = productsById.get(account.getProductId());
            if (producer == null || product == null) {
                throw new ResourceNotFoundException();
            }
            StockKey stockKey = stockKeysByAccountId.get(account.getId());
            PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
            ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                    stockKey,
                    today,
                    unit,
                    stockEventsByAccount.getOrDefault(account.getId(), List.of()),
                    herdEventsByProducer.getOrDefault(account.getProducerId(), List.of()),
                    metrics.forAccount(account.getProductId(), account.getId()),
                    DomainPersistenceMapper.toSeasonCalendar(account));
            StockHistoryReportView view = new StockHistoryReportView(
                    account.getId(),
                    producer.getId(),
                    producer.getOperationalLabel(),
                    product.getId(),
                    product.getName(),
                    account.getTroughId(),
                    product.getPackagingLabel(),
                    report);
            viewsByKey.put(stockKey, view);
            unsortedReports.add(report);
        }
        List<StockHistoryReportView> sorted = ConsumptionHistoryReportEngine.sortForReport(unsortedReports).stream()
                .map(report -> viewsByKey.get(report.stockKey()))
                .toList();
        return new BatchReportData(sorted);
    }

    private HistoryReportDetailView buildSingleReportDetail(
            StockAccountEntity account, Boolean sellerVisibilityGranted) {
        LocalDate today = BusinessTime.today(businessClock);
        ProducerEntity producer =
                producerRepository.findById(account.getProducerId()).orElseThrow(ResourceNotFoundException::new);
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        StockKey stockKey = DomainPersistenceMapper.toStockKey(account);
        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);

        List<StockEvent> stockEvents =
                stockEventRepository.findByStockAccountIdOrderByEventDateAscEventIdAsc(account.getId()).stream()
                        .map(entity -> DomainPersistenceMapper.toStockEvent(entity, stockKey))
                        .toList();

        List<StockAccountEntity> producerAccounts =
                stockAccountRepository.findByProducerIdOrderByIdAsc(account.getProducerId());
        Map<String, StockKey> stockKeysByAccountId = new HashMap<>(producerAccounts.size());
        for (StockAccountEntity producerAccount : producerAccounts) {
            stockKeysByAccountId.put(producerAccount.getId(), DomainPersistenceMapper.toStockKey(producerAccount));
        }
        List<HerdEvent> herdEvents =
                herdEventRepository.findByProducerIdOrderByEffectiveDateAscEventIdAsc(account.getProducerId()).stream()
                        .map(entity -> DomainPersistenceMapper.toHerdEvent(entity, stockKeysByAccountId))
                        .toList();

        List<ConsumptionMetricProfileEntity> applicableEntities =
                metricProfileRepository.findApplicableForStockAccount(account.getProductId(), account.getId());
        List<ConsumptionMetricProfile> applicableProfiles =
                MetricHistorySupport.hydrateProfiles(applicableEntities, metricBracketRepository);

        ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                stockKey,
                today,
                unit,
                stockEvents,
                herdEvents,
                applicableProfiles,
                DomainPersistenceMapper.toSeasonCalendar(account));

        List<ConsumptionMetricProfileEntity> storeDescEntities = new ArrayList<>();
        List<ConsumptionMetricProfile> storeDescProfiles = new ArrayList<>();
        List<ConsumptionMetricProfileEntity> clientDescEntities = new ArrayList<>();
        List<ConsumptionMetricProfile> clientDescProfiles = new ArrayList<>();
        for (int i = applicableEntities.size() - 1; i >= 0; i--) {
            ConsumptionMetricProfileEntity entity = applicableEntities.get(i);
            ConsumptionMetricProfile profile = applicableProfiles.get(i);
            if (entity.getScopeType() == MetricScopeType.STORE_PRODUCT) {
                storeDescEntities.add(entity);
                storeDescProfiles.add(profile);
            } else if (profile.source() == MetricSource.CLIENT_OVERRIDE) {
                clientDescEntities.add(entity);
                clientDescProfiles.add(profile);
            }
        }

        List<SellerMetricHistoryItem> storeHistory =
                MetricHistorySupport.toHistoryItems(storeDescEntities, storeDescProfiles, today);
        List<SellerMetricHistoryItem> clientHistory =
                MetricHistorySupport.toHistoryItems(clientDescEntities, clientDescProfiles, today);

        return new HistoryReportDetailView(
                account.getId(),
                producer.getOperationalLabel(),
                product.getId(),
                product.getName(),
                account.getTroughId(),
                product.getPackagingLabel(),
                OperationalSupport.formatMonthDay(account.getDrySeasonStartMonth(), account.getDrySeasonStartDay()),
                OperationalSupport.formatMonthDay(
                        account.getWatersSeasonStartMonth(), account.getWatersSeasonStartDay()),
                sellerVisibilityGranted,
                report,
                storeHistory,
                clientHistory);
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
            List<String> accountIds, Map<String, StockKey> stockKeysByAccountId) {
        Map<String, List<StockEvent>> grouped = new HashMap<>();
        for (StockEventEntity entity :
                stockEventRepository.findByStockAccountIdInOrderByStockAccountIdAscEventDateAscEventIdAsc(accountIds)) {
            StockKey key = stockKeysByAccountId.get(entity.getStockAccountId());
            grouped.computeIfAbsent(entity.getStockAccountId(), ignored -> new ArrayList<>())
                    .add(DomainPersistenceMapper.toStockEvent(entity, key));
        }
        return grouped;
    }

    private Map<String, List<HerdEvent>> loadHerdEventsByProducer(
            List<String> producerIds, Map<String, StockKey> stockKeysByAccountId) {
        Map<String, List<HerdEvent>> grouped = new HashMap<>();
        for (HerdEventEntity entity :
                herdEventRepository.findByProducerIdInOrderByProducerIdAscEffectiveDateAscEventIdAsc(producerIds)) {
            grouped.computeIfAbsent(entity.getProducerId(), ignored -> new ArrayList<>())
                    .add(DomainPersistenceMapper.toHerdEvent(entity, stockKeysByAccountId));
        }
        return grouped;
    }

    private MetricLookup loadBatchMetrics(Set<String> productIds, List<String> accountIds) {
        List<ConsumptionMetricProfileEntity> profileEntities =
                metricProfileRepository.findApplicableForStockAccounts(productIds, accountIds);
        if (profileEntities.isEmpty()) {
            return new MetricLookup(Map.of(), Map.of());
        }
        Map<Long, List<ConsumptionMetricBracketEntity>> bracketsByRowId =
                MetricHistorySupport.groupBracketsByRowId(profileEntities, metricBracketRepository);
        Map<String, List<ConsumptionMetricProfile>> storeByProduct = new HashMap<>();
        Map<String, List<ConsumptionMetricProfile>> clientByAccount = new HashMap<>();
        for (ConsumptionMetricProfileEntity entity : profileEntities) {
            ConsumptionMetricProfile profile = DomainPersistenceMapper.toMetricProfile(
                    entity, bracketsByRowId.getOrDefault(entity.getId(), List.of()));
            if (entity.getScopeType() == MetricScopeType.STORE_PRODUCT) {
                storeByProduct
                        .computeIfAbsent(entity.getProductId(), ignored -> new ArrayList<>())
                        .add(profile);
            } else {
                clientByAccount
                        .computeIfAbsent(entity.getStockAccountId(), ignored -> new ArrayList<>())
                        .add(profile);
            }
        }
        return new MetricLookup(storeByProduct, clientByAccount);
    }

    private static List<HistoryReportFilterOption> buildProducerOptions(List<StockHistoryReportView> reports) {
        Map<String, HistoryReportFilterOption> unique = new LinkedHashMap<>();
        for (StockHistoryReportView report : reports) {
            unique.putIfAbsent(
                    report.producerId(),
                    new HistoryReportFilterOption(report.producerId(), report.producerOperationalLabel()));
        }
        return unique.values().stream().sorted(OPTION_ORDER).toList();
    }

    private static List<HistoryReportFilterOption> buildProductOptions(List<StockHistoryReportView> reports) {
        Map<String, HistoryReportFilterOption> unique = new LinkedHashMap<>();
        for (StockHistoryReportView report : reports) {
            unique.putIfAbsent(
                    report.productId(), new HistoryReportFilterOption(report.productId(), report.productName()));
        }
        return unique.values().stream().sorted(OPTION_ORDER).toList();
    }

    private static boolean hasOption(List<HistoryReportFilterOption> options, String targetId) {
        if (targetId.isEmpty()) {
            return false;
        }
        for (HistoryReportFilterOption option : options) {
            if (option.id().equals(targetId)) {
                return true;
            }
        }
        return false;
    }

    private static String cleanOptionalId(String raw) {
        if (raw == null) {
            return "";
        }
        String sanitized = raw.replaceAll("[\\p{Cntrl}]+", "").trim();
        return sanitized.length() > OperationalSupport.MAX_ID_LENGTH ? "" : sanitized;
    }

    private static String normalizeStatusFilter(String rawFilter) {
        if (rawFilter == null) {
            return "TODOS";
        }
        String candidate = rawFilter.trim().toUpperCase(Locale.ROOT);
        return switch (candidate) {
            case "MEDIDOS", "INCONSISTENCIAS", "EM_ABERTO", "INCOMPLETOS" -> candidate;
            default -> "TODOS";
        };
    }

    private static boolean matchesStatusFilter(ConsumptionReportStatus status, String normalizedFilter) {
        return switch (normalizedFilter) {
            case "MEDIDOS" -> status == ConsumptionReportStatus.COMPLETE_MEASURED_HISTORY;
            case "INCONSISTENCIAS" -> status == ConsumptionReportStatus.UNRESOLVED_INCONSISTENCY;
            case "EM_ABERTO" -> status == ConsumptionReportStatus.OPEN_PROJECTION_ONLY;
            case "INCOMPLETOS" -> status == ConsumptionReportStatus.INSUFFICIENT_DATA;
            default -> true;
        };
    }

    private record BatchReportData(List<StockHistoryReportView> reports) {}

    private record ReportCounts(int measured, int inconsistency, int openOnly, int insufficient) {
        private static ReportCounts from(List<StockHistoryReportView> reports) {
            int measured = 0;
            int inconsistency = 0;
            int openOnly = 0;
            int insufficient = 0;
            for (StockHistoryReportView view : reports) {
                ConsumptionReportStatus status = view.report().status();
                if (status == ConsumptionReportStatus.COMPLETE_MEASURED_HISTORY) {
                    measured++;
                } else if (status == ConsumptionReportStatus.UNRESOLVED_INCONSISTENCY) {
                    inconsistency++;
                } else if (status == ConsumptionReportStatus.OPEN_PROJECTION_ONLY) {
                    openOnly++;
                } else {
                    insufficient++;
                }
            }
            return new ReportCounts(measured, inconsistency, openOnly, insufficient);
        }
    }

    private record MetricLookup(
            Map<String, List<ConsumptionMetricProfile>> storeByProduct,
            Map<String, List<ConsumptionMetricProfile>> clientByAccount) {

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
