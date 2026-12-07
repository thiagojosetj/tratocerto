package com.tratocerto.app.service;

import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.app.persistence.HerdEventEntity;
import com.tratocerto.app.persistence.HerdEventRepository;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.ProductRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.StockEventEntity;
import com.tratocerto.app.persistence.StockEventRepository;
import com.tratocerto.app.persistence.UserRole;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.CheckReconciliationResult;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.FormattedStock;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.HerdTimeline;
import com.tratocerto.domain.LotState;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ProjectionResult;
import com.tratocerto.domain.ProjectionStatus;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquestra consultas e comandos SSR da área do produtor ({@code /produtor/**}) mantendo isolamento estrito por
 * {@code producerId}, histórico append-only com autoria {@code PRODUCER} e premissas transparentes.
 */
@Service
public class ProducerOperationsService {

    private final StockProjectionApplicationService projectionService;
    private final StockWriteService writeService;
    private final LgpdConsentService lgpdConsentService;
    private final ProducerRepository producerRepository;
    private final ProductRepository productRepository;
    private final StockAccountRepository stockAccountRepository;
    private final StockEventRepository stockEventRepository;
    private final HerdEventRepository herdEventRepository;
    private final InAppAlertService inAppAlertService;
    private final Clock businessClock;

    public ProducerOperationsService(
            StockProjectionApplicationService projectionService,
            StockWriteService writeService,
            LgpdConsentService lgpdConsentService,
            ProducerRepository producerRepository,
            ProductRepository productRepository,
            StockAccountRepository stockAccountRepository,
            StockEventRepository stockEventRepository,
            HerdEventRepository herdEventRepository,
            InAppAlertService inAppAlertService,
            Clock businessClock) {
        this.projectionService = projectionService;
        this.writeService = writeService;
        this.lgpdConsentService = lgpdConsentService;
        this.producerRepository = producerRepository;
        this.productRepository = productRepository;
        this.stockAccountRepository = stockAccountRepository;
        this.stockEventRepository = stockEventRepository;
        this.herdEventRepository = herdEventRepository;
        this.inAppAlertService = inAppAlertService;
        this.businessClock = businessClock;
    }

    /** Carrega o resumo inicial dos estoques do produtor autenticado ordenados por urgência. */
    @Transactional(readOnly = true)
    public ProducerStocksSummary loadStocksSummary(String producerId) {
        Objects.requireNonNull(producerId, "producerId");
        ProducerEntity producer = producerRepository.findById(producerId).orElseThrow(ResourceNotFoundException::new);
        List<StockProjectionView> views = projectionService.producerStocks(producerId);
        OperationalSupport.AlertCounts counts = OperationalSupport.AlertCounts.from(views);
        boolean granted = lgpdConsentService.isSellerVisibilityGranted(producerId);
        int pendingAlerts = inAppAlertService.countPendingAlerts(views, UserRole.PRODUCER);
        return new ProducerStocksSummary(
                producer.getOperationalLabel(),
                BusinessTime.today(businessClock),
                granted,
                views,
                counts.depleted(),
                counts.reorderNow(),
                counts.attention(),
                counts.ok(),
                pendingAlerts);
    }

    /**
     * Carrega o detalhe completo e as premissas explícitas de um estoque do produtor autenticado (HTTP 404 caso
     * pertença a outro produtor ou não exista).
     */
    @Transactional(readOnly = true)
    public ProducerStockDetailView loadStockDetail(String producerId, String stockAccountId) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        StockProjectionView projectionView = projectionService.projectForProducer(producerId, stockAccountId);
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        LocalDate today = projectionView.result().basis().asOfDate();

        List<StockAccountEntity> producerAccounts = stockAccountRepository.findByProducerIdOrderByIdAsc(producerId);
        Map<String, ProductEntity> productsById = indexProducts(producerAccounts);
        Map<String, StockAccountEntity> accountsById = new HashMap<>(producerAccounts.size());
        Map<String, StockKey> stockKeysByAccountId = new HashMap<>(producerAccounts.size());
        for (StockAccountEntity producerAccount : producerAccounts) {
            accountsById.put(producerAccount.getId(), producerAccount);
            stockKeysByAccountId.put(producerAccount.getId(), DomainPersistenceMapper.toStockKey(producerAccount));
        }

        List<HerdEventEntity> herdEntities =
                herdEventRepository.findByProducerIdOrderByEffectiveDateAscEventIdAsc(producerId);
        List<HerdEvent> herdEvents = herdEntities.stream()
                .map(entity -> DomainPersistenceMapper.toHerdEvent(entity, stockKeysByAccountId))
                .toList();
        Map<String, LotState> activeLotMap = HerdTimeline.stateOn(today, herdEvents);

        List<ProducerStockDetailView.ActiveLotView> allActiveLots = new ArrayList<>();
        List<ProducerStockDetailView.ActiveLotView> stockActiveLots = new ArrayList<>();
        for (LotState lot : activeLotMap.values()) {
            String lotAccountId = OperationalSupport.findAccountIdByKey(stockKeysByAccountId, lot.stockKey());
            ProductEntity lotProduct = lotAccountId != null
                    ? productsById.get(accountsById.get(lotAccountId).getProductId())
                    : null;
            String lotProductName =
                    lotProduct != null ? lotProduct.getName() : lot.stockKey().productId();
            ProducerStockDetailView.ActiveLotView lotView = new ProducerStockDetailView.ActiveLotView(
                    lot.lotId(),
                    lotAccountId,
                    lotProductName,
                    lot.stockKey().troughId(),
                    lot.headCount(),
                    DecimalInputParser.formatGramsAsKgPtBr(lot.weightOn(today).grams()),
                    DecimalInputParser.formatGramsAsKgPtBr(lot.dailyWeightGain().grams()));
            allActiveLots.add(lotView);
            if (stockAccountId.equals(lotAccountId)) {
                stockActiveLots.add(lotView);
            }
        }

        List<ProducerStockDetailView.ProducerAccountOption> accountOptions = producerAccounts.stream()
                .map(opt -> new ProducerStockDetailView.ProducerAccountOption(
                        opt.getId(),
                        productsById.containsKey(opt.getProductId())
                                ? productsById.get(opt.getProductId()).getName()
                                : opt.getProductId(),
                        opt.getTroughId()))
                .toList();

        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
        List<StockEventEntity> stockEntities =
                stockEventRepository.findByStockAccountIdOrderByEventDateAscEventIdAsc(stockAccountId);
        List<ProducerStockDetailView.StockEventHistoryItem> recentStockEvents = buildStockHistory(stockEntities, unit);
        List<ProducerStockDetailView.HerdEventHistoryItem> recentHerdEvents =
                buildHerdHistory(herdEntities, accountsById, productsById);

        Optional<ConsumptionMetricProfile> activeMetric =
                projectionView.result().basis().activeMetricProfile();
        List<String> activeMetricBrackets = activeMetric
                .map(profile -> profile.brackets().stream()
                        .map(DecimalInputParser::formatBracketSummaryPtBr)
                        .toList())
                .orElse(List.of());
        String activeDefaultGmdKg = activeMetric
                .map(profile -> DecimalInputParser.formatGramsAsKgPtBr(
                                profile.defaultDailyWeightGain().grams())
                        + " kg/dia")
                .orElse(null);

        boolean granted = lgpdConsentService.isSellerVisibilityGranted(producerId);
        ProducerStockDetailView.InconsistencySummary inconsistencySummary =
                buildInconsistencySummary(projectionView.result(), unit);
        InAppAlertView activeAlert = inAppAlertService.buildSingleAlertView(projectionView, UserRole.PRODUCER);

        return new ProducerStockDetailView(
                projectionView,
                product.getId(),
                product.getPackagingLabel(),
                product.getPackagingUnitGrams(),
                account.getDeliveryLeadTimeDays(),
                account.getSafetyBufferDays(),
                OperationalSupport.formatMonthDay(account.getDrySeasonStartMonth(), account.getDrySeasonStartDay()),
                OperationalSupport.formatMonthDay(
                        account.getWatersSeasonStartMonth(), account.getWatersSeasonStartDay()),
                today,
                granted,
                activeMetricBrackets,
                activeDefaultGmdKg,
                stockActiveLots,
                allActiveLots,
                accountOptions,
                recentStockEvents,
                recentHerdEvents,
                inconsistencySummary,
                activeAlert);
    }

    /** Registra conferência física rápida realizada pelo produtor autenticado (HTTP 404 caso conta alheia). */
    @Transactional
    public PhysicalCheckFeedback recordPhysicalCheck(
            String producerId, String stockAccountId, LocalDate checkDate, Long wholePackages, String extraKgRaw) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        producerRepository.findByIdForUpdate(producerId).orElseThrow(ResourceNotFoundException::new);
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        LocalDate today = BusinessTime.today(businessClock);
        OperationalSupport.validateOperationalDate(checkDate, today, "a data da conferência física", false);
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
        long countedGrams = DecimalInputParser.parsePackagingAndExtraToGrams(wholePackages, extraKgRaw, unit, true);
        StockKey stockKey = DomainPersistenceMapper.toStockKey(account);

        writeService.recordProducerStockEvent(
                producerId,
                stockAccountId,
                new StockEvent.PhysicalInventoryCheck(
                        generateProducerEventId(),
                        stockKey,
                        checkDate,
                        Mass.ofGrams(countedGrams),
                        EventAuthor.PRODUCER));

        ProjectionResult updated =
                projectionService.projectForProducer(producerId, stockAccountId).result();
        return OperationalSupport.formatPhysicalCheckFeedback(updated, checkDate, countedGrams, unit);
    }

    /** Registra declaração ou evento raro de rebanho com autoria {@code PRODUCER} (HTTP 404 caso conta alheia). */
    @Transactional
    public String recordProducerHerdEvent(String producerId, String stockAccountId, ProducerHerdEventCommand cmd) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        Objects.requireNonNull(cmd, "cmd");
        StockAccountEntity account = stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        LocalDate today = BusinessTime.today(businessClock);
        HerdEvent event = OperationalSupport.buildHerdEvent(
                generateProducerEventId(),
                account,
                today,
                EventAuthor.PRODUCER,
                cmd.eventType(),
                cmd.effectiveDate(),
                cmd.lotId(),
                cmd.targetLotId(),
                cmd.targetStockAccountId(),
                cmd.headCount(),
                cmd.averageWeightKgRaw(),
                cmd.dailyWeightGainKgRaw(),
                cmd.reason(),
                stockAccountRepository);

        try {
            writeService.recordHerdEvent(producerId, event);
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException ex) {
            throw new OperationalValidationException(OperationalSupport.translateHerdError(ex.getMessage()));
        }
        return "Evento de rebanho registrado para o lote '"
                + OperationalSupport.primaryLotId(event)
                + "' em "
                + cmd.effectiveDate()
                + ".";
    }

    private Map<String, ProductEntity> indexProducts(List<StockAccountEntity> accounts) {
        List<String> productIds = accounts.stream()
                .map(StockAccountEntity::getProductId)
                .distinct()
                .toList();
        Map<String, ProductEntity> map = new HashMap<>(productIds.size());
        for (ProductEntity product : productRepository.findAllById(productIds)) {
            map.put(product.getId(), product);
        }
        return map;
    }

    private static List<ProducerStockDetailView.StockEventHistoryItem> buildStockHistory(
            List<StockEventEntity> entities, PackagingUnit unit) {
        List<ProducerStockDetailView.StockEventHistoryItem> items = new ArrayList<>(entities.size());
        for (int i = entities.size() - 1; i >= 0; i--) {
            StockEventEntity entity = entities.get(i);
            String label = OperationalSupport.stockEventTypeLabelPtBr(entity.getEventType());
            String formattedQty = FormattedStock.from(Mass.ofGrams(entity.getMassGrams()), unit)
                    .formatPtBr();
            items.add(new ProducerStockDetailView.StockEventHistoryItem(
                    entity.getEventId(),
                    entity.getEventDate(),
                    entity.getEventType(),
                    label,
                    entity.getExpectedDeliveryDate(),
                    formattedQty,
                    entity.getAuthor().labelPtBr()));
        }
        return items;
    }

    private static List<ProducerStockDetailView.HerdEventHistoryItem> buildHerdHistory(
            List<HerdEventEntity> entities,
            Map<String, StockAccountEntity> accountsById,
            Map<String, ProductEntity> productsById) {
        List<ProducerStockDetailView.HerdEventHistoryItem> items = new ArrayList<>(entities.size());
        for (int i = entities.size() - 1; i >= 0; i--) {
            HerdEventEntity entity = entities.get(i);
            String summary = OperationalSupport.describeHerdEvent(entity, accountsById, productsById);
            String label = OperationalSupport.herdEventTypeLabelPtBr(entity.getEventType());
            items.add(new ProducerStockDetailView.HerdEventHistoryItem(
                    entity.getEventId(),
                    entity.getEffectiveDate(),
                    entity.getEventType(),
                    label,
                    summary,
                    entity.getAuthor().labelPtBr()));
        }
        return items;
    }

    private static ProducerStockDetailView.InconsistencySummary buildInconsistencySummary(
            ProjectionResult result, PackagingUnit unit) {
        if (result.status() != ProjectionStatus.UNRESOLVED_INCONSISTENCY
                || result.basis().lastReconciliation().isEmpty()) {
            return null;
        }
        CheckReconciliationResult rec = result.basis().lastReconciliation().get();
        return new ProducerStockDetailView.InconsistencySummary(
                rec.status(),
                rec.fromDate(),
                rec.checkDate(),
                FormattedStock.from(rec.expectedMass(), unit).formatPtBr(),
                FormattedStock.from(rec.countedMass(), unit).formatPtBr(),
                FormattedStock.from(Mass.ofGrams(Math.abs(rec.differenceGrams())), unit)
                        .formatPtBr(),
                rec.explanationPtBr());
    }

    private static String generateProducerEventId() {
        return "prd-" + UUID.randomUUID();
    }
}
