package com.tratocerto.app.service;

import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.ConsumptionComparisonPeriod;
import com.tratocerto.domain.ConsumptionHistoryReport;
import com.tratocerto.domain.ConsumptionHistoryReportEngine;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.ConsumptionReportStatus;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.StockKey;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquestra relatórios históricos comparativos (consumo projetado na loja, declarado no cliente e real medido)
 * mantendo 100% da matemática no {@code domain}, carga em lote sem N+1, consentimento LGPD e isolamento HTTP 404.
 */
@Service
public class ConsumptionHistoryApplicationService {

    /** Quantidade padrão de períodos fechados e versões de métricas exibida por página no detalhe SSR. */
    public static final int DEFAULT_DETAIL_ITEM_LIMIT = 10;

    private static final Comparator<HistoryReportFilterOption> OPTION_ORDER =
            Comparator.comparing(HistoryReportFilterOption::label).thenComparing(HistoryReportFilterOption::id);

    private final ProducerRepository producerRepository;
    private final StockAccountRepository stockAccountRepository;
    private final LgpdConsentService lgpdConsentService;
    private final BatchStockTimelineLoader timelineLoader;
    private final Clock businessClock;

    public ConsumptionHistoryApplicationService(
            ProducerRepository producerRepository,
            StockAccountRepository stockAccountRepository,
            LgpdConsentService lgpdConsentService,
            BatchStockTimelineLoader timelineLoader,
            Clock businessClock) {
        this.producerRepository = producerRepository;
        this.stockAccountRepository = stockAccountRepository;
        this.lgpdConsentService = lgpdConsentService;
        this.timelineLoader = timelineLoader;
        this.businessClock = businessClock;
    }

    /**
     * Normaliza o filtro de situação de relatório usando allow-list fechada.
     *
     * @param rawFilter valor informado na query string
     * @return filtro canônico permitido ({@code TODOS} como padrão)
     */
    public static String normalizeStatusFilter(String rawFilter) {
        if (rawFilter == null) {
            return "TODOS";
        }
        String candidate = rawFilter.trim().toUpperCase(Locale.ROOT);
        return switch (candidate) {
            case "MEDIDOS", "INCONSISTENCIAS", "EM_ABERTO", "INCOMPLETOS" -> candidate;
            default -> "TODOS";
        };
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

        List<StockHistoryReportView> allReports = buildReportsBatch(consentedProducerIds, consentedAccounts, today);
        List<HistoryReportFilterOption> producerOptions = buildProducerOptions(allReports);
        List<HistoryReportFilterOption> productOptions = buildProductOptions(allReports);

        // Nunca reflete ID de produtor fora do conjunto consentido
        String effectiveSelectedProducer = hasOption(producerOptions, cleanProducerFilter) ? cleanProducerFilter : "";
        String effectiveSelectedProduct = hasOption(productOptions, cleanProductFilter) ? cleanProductFilter : "";

        ReportCounts counts = ReportCounts.from(allReports);
        List<StockHistoryReportView> filtered = allReports.stream()
                .filter(view ->
                        cleanProducerFilter.isEmpty() || view.producerId().equals(cleanProducerFilter))
                .filter(view -> cleanProductFilter.isEmpty() || view.productId().equals(cleanProductFilter))
                .filter(view -> matchesStatusFilter(view.report().status(), normalizedStatus))
                .toList();

        return new SellerHistoryReportCenterView(
                today,
                allReports.size(),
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
    public HistoryReportDetailView loadSellerStockReportDetail(String stockAccountId, boolean showAll) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account =
                stockAccountRepository.findConsentedById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        return buildSingleReportDetail(account, null, showAll);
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

        List<StockHistoryReportView> allReports = buildReportsBatch(List.of(producerId), producerAccounts, today);
        List<HistoryReportFilterOption> productOptions = buildProductOptions(allReports);
        String effectiveSelectedProduct = hasOption(productOptions, cleanProductFilter) ? cleanProductFilter : "";

        ReportCounts counts = ReportCounts.from(allReports);
        List<StockHistoryReportView> filtered = allReports.stream()
                .filter(view -> cleanProductFilter.isEmpty() || view.productId().equals(cleanProductFilter))
                .filter(view -> matchesStatusFilter(view.report().status(), normalizedStatus))
                .toList();

        return new ProducerHistoryReportCenterView(
                producer.getOperationalLabel(),
                today,
                granted,
                allReports.size(),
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
    public HistoryReportDetailView loadProducerStockReportDetail(
            String producerId, String stockAccountId, boolean showAll) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        boolean granted = lgpdConsentService.isSellerVisibilityGranted(producerId);
        return buildSingleReportDetail(account, granted, showAll);
    }

    private List<StockHistoryReportView> buildReportsBatch(
            List<String> producerIds, List<StockAccountEntity> accounts, LocalDate today) {
        BatchStockTimelineLoader.BatchTimelineData batch = timelineLoader.loadBatch(producerIds, accounts);
        Map<StockKey, StockHistoryReportView> viewsByKey = new HashMap<>(accounts.size());
        List<ConsumptionHistoryReport> unsortedReports = new ArrayList<>(accounts.size());
        for (StockAccountEntity account : accounts) {
            ProducerEntity producer = batch.producersById().get(account.getProducerId());
            ProductEntity product = batch.productsById().get(account.getProductId());
            if (producer == null || product == null) {
                throw new ResourceNotFoundException();
            }
            StockKey stockKey = batch.stockKeysByAccountId().get(account.getId());
            PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
            ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                    stockKey,
                    today,
                    unit,
                    batch.stockEventsByAccount().getOrDefault(account.getId(), List.of()),
                    batch.herdEventsByProducer().getOrDefault(account.getProducerId(), List.of()),
                    batch.metrics().forAccount(account.getProductId(), account.getId()),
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
        return ConsumptionHistoryReportEngine.sortForReport(unsortedReports).stream()
                .map(report -> viewsByKey.get(report.stockKey()))
                .toList();
    }

    private HistoryReportDetailView buildSingleReportDetail(
            StockAccountEntity account, Boolean sellerVisibilityGranted, boolean showAll) {
        LocalDate today = BusinessTime.today(businessClock);
        BatchStockTimelineLoader.SingleAccountTimeline single = timelineLoader.loadSingleAccount(account);
        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(single.product());

        ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                single.stockKey(),
                today,
                unit,
                single.stockEvents(),
                single.herdEvents(),
                single.metricProfiles(),
                DomainPersistenceMapper.toSeasonCalendar(account));

        List<ConsumptionMetricProfileEntity> applicableEntities = single.metricProfileEntities();
        List<ConsumptionMetricProfile> applicableProfiles = single.metricProfiles();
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

        List<SellerMetricHistoryItem> fullStoreHistory =
                MetricHistorySupport.toHistoryItems(storeDescEntities, storeDescProfiles, today);
        List<SellerMetricHistoryItem> fullClientHistory =
                MetricHistorySupport.toHistoryItems(clientDescEntities, clientDescProfiles, today);

        List<ConsumptionComparisonPeriod> reversedPeriods = reversePeriods(report.closedPeriods());
        List<ConsumptionComparisonPeriod> displayedPeriods = showAll
                ? reversedPeriods
                : reversedPeriods.subList(0, Math.min(DEFAULT_DETAIL_ITEM_LIMIT, reversedPeriods.size()));
        List<SellerMetricHistoryItem> displayedStoreHistory = showAll
                ? fullStoreHistory
                : fullStoreHistory.subList(0, Math.min(DEFAULT_DETAIL_ITEM_LIMIT, fullStoreHistory.size()));
        List<SellerMetricHistoryItem> displayedClientHistory = showAll
                ? fullClientHistory
                : fullClientHistory.subList(0, Math.min(DEFAULT_DETAIL_ITEM_LIMIT, fullClientHistory.size()));

        return new HistoryReportDetailView(
                account.getId(),
                single.producer().getOperationalLabel(),
                single.product().getId(),
                single.product().getName(),
                account.getTroughId(),
                single.product().getPackagingLabel(),
                OperationalSupport.formatMonthDay(account.getDrySeasonStartMonth(), account.getDrySeasonStartDay()),
                OperationalSupport.formatMonthDay(
                        account.getWatersSeasonStartMonth(), account.getWatersSeasonStartDay()),
                sellerVisibilityGranted,
                report,
                List.copyOf(displayedPeriods),
                reversedPeriods.size(),
                showAll,
                List.copyOf(displayedStoreHistory),
                fullStoreHistory.size(),
                List.copyOf(displayedClientHistory),
                fullClientHistory.size());
    }

    private static List<ConsumptionComparisonPeriod> reversePeriods(List<ConsumptionComparisonPeriod> periods) {
        List<ConsumptionComparisonPeriod> reversed = new ArrayList<>(periods.size());
        for (int i = periods.size() - 1; i >= 0; i--) {
            reversed.add(periods.get(i));
        }
        return reversed;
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

    private static boolean matchesStatusFilter(ConsumptionReportStatus status, String normalizedFilter) {
        return switch (normalizedFilter) {
            case "MEDIDOS" -> status == ConsumptionReportStatus.COMPLETE_MEASURED_HISTORY;
            case "INCONSISTENCIAS" -> status == ConsumptionReportStatus.UNRESOLVED_INCONSISTENCY;
            case "EM_ABERTO" -> status == ConsumptionReportStatus.OPEN_PROJECTION_ONLY;
            case "INCOMPLETOS" -> status == ConsumptionReportStatus.INSUFFICIENT_DATA;
            default -> true;
        };
    }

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
}
