package com.tratocerto.app.service;

import com.tratocerto.app.persistence.ConsumptionMetricBracketEntity;
import com.tratocerto.app.persistence.ConsumptionMetricBracketRepository;
import com.tratocerto.app.persistence.ConsumptionMetricProfileEntity;
import com.tratocerto.app.persistence.ConsumptionMetricProfileRepository;
import com.tratocerto.app.persistence.DomainPersistenceMapper;
import com.tratocerto.app.persistence.FormulaType;
import com.tratocerto.app.persistence.HerdEventEntity;
import com.tratocerto.app.persistence.HerdEventRepository;
import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.ProductEntity;
import com.tratocerto.app.persistence.ProductRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.StockEventEntity;
import com.tratocerto.app.persistence.StockEventRepository;
import com.tratocerto.app.persistence.StockEventType;
import com.tratocerto.app.persistence.UserRole;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.CheckReconciliationResult;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.FormattedStock;
import com.tratocerto.domain.HerdEvent;
import com.tratocerto.domain.HerdTimeline;
import com.tratocerto.domain.IntakeFormula;
import com.tratocerto.domain.LiveWeightRate;
import com.tratocerto.domain.LotState;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.MetricSource;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.ProjectionResult;
import com.tratocerto.domain.ProjectionStatus;
import com.tratocerto.domain.StockEvent;
import com.tratocerto.domain.StockKey;
import com.tratocerto.domain.WeightBracketRule;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquestra consultas e comandos SSR da área do vendedor mantendo 100% da matemática no {@code domain},
 * histórico append-only e isolamento LGPD/HTTP 404 em todas as operações por cliente.
 */
@Service
public class SellerOperationsService {

    private static final int MAX_ID_LENGTH = OperationalSupport.MAX_ID_LENGTH;
    private static final int MAX_DESCRIPTION_LENGTH = OperationalSupport.MAX_DESCRIPTION_LENGTH;
    private static final int MAX_CUSTOM_BRACKETS = 12;

    private static final Comparator<ConsumptionMetricProfile> METRIC_PRECEDENCE_ORDER = Comparator.comparing(
                    ConsumptionMetricProfile::effectiveDate)
            .thenComparingInt(p -> p.source().precedence())
            .thenComparingInt(ConsumptionMetricProfile::version)
            .thenComparing(ConsumptionMetricProfile::profileId);

    private static final Comparator<ConsumptionMetricProfileEntity> ENTITY_METRIC_PRECEDENCE_ORDER =
            Comparator.comparing(ConsumptionMetricProfileEntity::getEffectiveDate)
                    .thenComparingInt(e -> e.getMetricSource().precedence())
                    .thenComparingInt(ConsumptionMetricProfileEntity::getVersion)
                    .thenComparing(ConsumptionMetricProfileEntity::getProfileId);

    private final StockProjectionApplicationService projectionService;
    private final StockWriteService writeService;
    private final LgpdConsentService lgpdConsentService;
    private final ProducerRepository producerRepository;
    private final ProductRepository productRepository;
    private final StockAccountRepository stockAccountRepository;
    private final StockEventRepository stockEventRepository;
    private final HerdEventRepository herdEventRepository;
    private final ConsumptionMetricProfileRepository metricProfileRepository;
    private final ConsumptionMetricBracketRepository metricBracketRepository;
    private final InAppAlertService inAppAlertService;
    private final Clock businessClock;

    public SellerOperationsService(
            StockProjectionApplicationService projectionService,
            StockWriteService writeService,
            LgpdConsentService lgpdConsentService,
            ProducerRepository producerRepository,
            ProductRepository productRepository,
            StockAccountRepository stockAccountRepository,
            StockEventRepository stockEventRepository,
            HerdEventRepository herdEventRepository,
            ConsumptionMetricProfileRepository metricProfileRepository,
            ConsumptionMetricBracketRepository metricBracketRepository,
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
        this.metricProfileRepository = metricProfileRepository;
        this.metricBracketRepository = metricBracketRepository;
        this.inAppAlertService = inAppAlertService;
        this.businessClock = businessClock;
    }

    /** Carrega a fila operacional ordenada do vendedor com contadores por nível de urgência. */
    @Transactional(readOnly = true)
    public SellerQueueSummary loadQueueSummary() {
        List<StockProjectionView> views = projectionService.sellerReorderQueue();
        OperationalSupport.AlertCounts counts = OperationalSupport.AlertCounts.from(views);
        int pendingAlerts = inAppAlertService.countPendingAlerts(views, UserRole.SELLER);
        return new SellerQueueSummary(
                BusinessTime.today(businessClock),
                views,
                counts.depleted(),
                counts.reorderNow(),
                counts.attention(),
                counts.ok(),
                pendingAlerts);
    }

    /**
     * Carrega a visão operacional detalhada de um estoque apenas quando há consentimento LGPD vigente (404 caso
     * contrário).
     */
    @Transactional(readOnly = true)
    public SellerStockDetailView loadStockDetail(String stockAccountId) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account =
                stockAccountRepository.findConsentedById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        StockProjectionView projectionView = projectionService.projectForSeller(stockAccountId);
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        LocalDate today = projectionView.result().basis().asOfDate();

        List<StockAccountEntity> producerAccounts =
                stockAccountRepository.findByProducerIdOrderByIdAsc(account.getProducerId());
        Map<String, ProductEntity> productsById = indexProducts(producerAccounts);
        Map<String, StockAccountEntity> accountsById = new HashMap<>(producerAccounts.size());
        Map<String, StockKey> stockKeysByAccountId = new HashMap<>(producerAccounts.size());
        for (StockAccountEntity producerAccount : producerAccounts) {
            accountsById.put(producerAccount.getId(), producerAccount);
            stockKeysByAccountId.put(producerAccount.getId(), DomainPersistenceMapper.toStockKey(producerAccount));
        }

        List<HerdEventEntity> herdEntities =
                herdEventRepository.findByProducerIdOrderByEffectiveDateAscEventIdAsc(account.getProducerId());
        List<HerdEvent> herdEvents = herdEntities.stream()
                .map(entity -> DomainPersistenceMapper.toHerdEvent(entity, stockKeysByAccountId))
                .toList();
        Map<String, LotState> activeLotMap = HerdTimeline.stateOn(today, herdEvents);

        List<SellerStockDetailView.ActiveLotView> allActiveLots = new ArrayList<>();
        List<SellerStockDetailView.ActiveLotView> stockActiveLots = new ArrayList<>();
        for (LotState lot : activeLotMap.values()) {
            String lotAccountId = OperationalSupport.findAccountIdByKey(stockKeysByAccountId, lot.stockKey());
            ProductEntity lotProduct = lotAccountId != null
                    ? productsById.get(accountsById.get(lotAccountId).getProductId())
                    : null;
            String lotProductName =
                    lotProduct != null ? lotProduct.getName() : lot.stockKey().productId();
            SellerStockDetailView.ActiveLotView lotView = new SellerStockDetailView.ActiveLotView(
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

        List<SellerStockDetailView.ProducerAccountOption> accountOptions = producerAccounts.stream()
                .map(opt -> new SellerStockDetailView.ProducerAccountOption(
                        opt.getId(),
                        productsById.containsKey(opt.getProductId())
                                ? productsById.get(opt.getProductId()).getName()
                                : opt.getProductId(),
                        opt.getTroughId()))
                .toList();

        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
        List<StockEventEntity> stockEntities =
                stockEventRepository.findByStockAccountIdOrderByEventDateAscEventIdAsc(stockAccountId);
        List<SellerStockDetailView.StockEventHistoryItem> recentStockEvents = buildStockHistory(stockEntities, unit);
        List<SellerStockDetailView.HerdEventHistoryItem> recentHerdEvents =
                buildHerdHistory(herdEntities, accountsById, productsById);

        SellerStockDetailView.InconsistencyResolutionHint inconsistencyHint =
                buildInconsistencyHint(projectionView.result(), unit);
        InAppAlertView activeAlert = inAppAlertService.buildSingleAlertView(projectionView, UserRole.SELLER);

        return new SellerStockDetailView(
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
                stockActiveLots,
                allActiveLots,
                accountOptions,
                recentStockEvents,
                recentHerdEvents,
                inconsistencyHint,
                activeAlert);
    }

    /** Lista todos os produtos da loja e o estado atual de suas métricas de consumo (sem N+1). */
    @Transactional(readOnly = true)
    public List<SellerProductMetricSummary> listStoreProductMetricSummaries() {
        LocalDate today = BusinessTime.today(businessClock);
        List<ProductEntity> products = productRepository.findAllByOrderByNameAscIdAsc();
        List<ConsumptionMetricProfileEntity> storeProfiles =
                metricProfileRepository.findByScopeTypeOrderByProductIdAscEffectiveDateDescVersionDescIdDesc(
                        MetricScopeType.STORE_PRODUCT);
        Map<String, List<ConsumptionMetricProfileEntity>> byProduct = new LinkedHashMap<>();
        for (ConsumptionMetricProfileEntity entity : storeProfiles) {
            byProduct
                    .computeIfAbsent(entity.getProductId(), ignored -> new ArrayList<>())
                    .add(entity);
        }
        return products.stream()
                .map(product ->
                        buildProductMetricSummary(product, byProduct.getOrDefault(product.getId(), List.of()), today))
                .toList();
    }

    /** Carrega o perfil vigente e o histórico de versões de métrica de um produto da loja. */
    @Transactional(readOnly = true)
    public SellerProductMetricsView loadStoreProductMetrics(String productId) {
        Objects.requireNonNull(productId, "productId");
        ProductEntity product = productRepository.findById(productId).orElseThrow(ResourceNotFoundException::new);
        LocalDate today = BusinessTime.today(businessClock);
        List<ConsumptionMetricProfileEntity> entities =
                metricProfileRepository.findByScopeTypeAndProductIdOrderByEffectiveDateDescVersionDescIdDesc(
                        MetricScopeType.STORE_PRODUCT, productId);
        List<ConsumptionMetricProfile> hydrated = hydrateProfiles(entities);
        ConsumptionMetricProfile active = selectEffectiveProfileOn(hydrated, today);
        ConsumptionMetricProfile latest = hydrated.isEmpty() ? null : hydrated.get(0);
        List<SellerMetricHistoryItem> history = toHistoryItems(entities, hydrated, today);
        return new SellerProductMetricsView(
                product.getId(), product.getName(), product.getPackagingLabel(), today, active, latest, history);
    }

    /** Carrega a comparação entre métrica da loja e sobrescritas/medições de um estoque consentido (404 se negado). */
    @Transactional(readOnly = true)
    public SellerStockMetricsView loadClientStockMetrics(String stockAccountId) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account =
                stockAccountRepository.findConsentedById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        StockProjectionView projectionView = projectionService.projectForSeller(stockAccountId);
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        LocalDate today = projectionView.result().basis().asOfDate();

        List<ConsumptionMetricProfileEntity> storeEntities =
                metricProfileRepository.findByScopeTypeAndProductIdOrderByEffectiveDateDescVersionDescIdDesc(
                        MetricScopeType.STORE_PRODUCT, account.getProductId());
        ConsumptionMetricProfile activeStore = selectEffectiveProfileOn(hydrateProfiles(storeEntities), today);

        List<ConsumptionMetricProfileEntity> clientEntities =
                metricProfileRepository.findByScopeTypeAndStockAccountIdOrderByEffectiveDateDescVersionDescIdDesc(
                        MetricScopeType.CLIENT_STOCK, stockAccountId);
        List<ConsumptionMetricProfile> hydratedClient = hydrateProfiles(clientEntities);
        ConsumptionMetricProfile latestClientOverride = hydratedClient.stream()
                .filter(p -> p.source() == MetricSource.CLIENT_OVERRIDE)
                .findFirst()
                .orElse(null);
        List<SellerMetricHistoryItem> clientHistory = toHistoryItems(clientEntities, hydratedClient, today);

        return new SellerStockMetricsView(
                projectionView,
                product.getId(),
                product.getName(),
                today,
                activeStore,
                latestClientOverride,
                clientHistory);
    }

    /** Lança compra ou entrega de estoque pelo vendedor respeitando LGPD e separação compra vs entrega. */
    @Transactional
    public String recordPurchaseOrDelivery(
            String stockAccountId,
            StockEventType eventType,
            LocalDate eventDate,
            LocalDate expectedDeliveryDate,
            Long wholePackages,
            String extraKgRaw) {
        StockAccountEntity account = requireConsentedAccountForUpdate(stockAccountId);
        if (eventType != StockEventType.PURCHASE_ORDERED && eventType != StockEventType.STOCK_DELIVERED) {
            throw new SellerValidationException("Selecione compra (pedido) ou entrega física realizada.");
        }
        LocalDate today = BusinessTime.today(businessClock);
        OperationalSupport.validateOperationalDate(eventDate, today, "a data do evento de estoque", false);
        if (eventType == StockEventType.PURCHASE_ORDERED && expectedDeliveryDate != null) {
            OperationalSupport.validateOperationalDate(expectedDeliveryDate, today, "a previsão de entrega", true);
            if (expectedDeliveryDate.isBefore(eventDate)) {
                throw new SellerValidationException("A previsão de entrega não pode ser anterior à data da compra.");
            }
        }
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
        long totalGrams = DecimalInputParser.parsePackagingAndExtraToGrams(wholePackages, extraKgRaw, unit, false);
        Mass mass = Mass.ofGrams(totalGrams);
        StockKey stockKey = DomainPersistenceMapper.toStockKey(account);
        String eventId = generateSellerEventId();

        if (eventType == StockEventType.PURCHASE_ORDERED) {
            writeService.recordSellerStockEvent(
                    stockAccountId,
                    new StockEvent.PurchaseOrdered(
                            eventId, stockKey, eventDate, expectedDeliveryDate, mass, unit, EventAuthor.SELLER));
            return "Compra registrada ("
                    + FormattedStock.from(mass, unit).formatPtBr()
                    + "). O saldo disponível só será somado quando a entrega for lançada.";
        }

        writeService.recordSellerStockEvent(
                stockAccountId,
                new StockEvent.StockDelivered(eventId, stockKey, eventDate, mass, unit, EventAuthor.SELLER));
        return "Entrega registrada (" + FormattedStock.from(mass, unit).formatPtBr() + ") em " + eventDate + ".";
    }

    /** Registra conferência física realizada pelo vendedor e retorna o resultado honesto da conciliação. */
    @Transactional
    public PhysicalCheckFeedback recordPhysicalCheck(
            String stockAccountId, LocalDate checkDate, Long wholePackages, String extraKgRaw) {
        StockAccountEntity account = requireConsentedAccountForUpdate(stockAccountId);
        LocalDate today = BusinessTime.today(businessClock);
        OperationalSupport.validateOperationalDate(checkDate, today, "a data da conferência física", false);
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
        long countedGrams = DecimalInputParser.parsePackagingAndExtraToGrams(wholePackages, extraKgRaw, unit, true);
        StockKey stockKey = DomainPersistenceMapper.toStockKey(account);

        writeService.recordSellerStockEvent(
                stockAccountId,
                new StockEvent.PhysicalInventoryCheck(
                        generateSellerEventId(), stockKey, checkDate, Mass.ofGrams(countedGrams), EventAuthor.SELLER));

        ProjectionResult updated =
                projectionService.projectForSeller(stockAccountId).result();
        return OperationalSupport.formatPhysicalCheckFeedback(updated, checkDate, countedGrams, unit);
    }

    /**
     * Resolve explicitamente uma inconsistência física pendente mediante lançamento append-only da entrega omitida,
     * preservando integralmente a conferência física original no histórico (§2.5 e §2.6).
     */
    @Transactional
    public String resolveInconsistencyByDelivery(
            String stockAccountId, LocalDate deliveryDate, Long wholePackages, String extraKgRaw) {
        StockAccountEntity account = requireConsentedAccountForUpdate(stockAccountId);
        ProjectionResult current =
                projectionService.projectForSeller(stockAccountId).result();
        if (current.status() != ProjectionStatus.UNRESOLVED_INCONSISTENCY) {
            throw new SellerValidationException("Este estoque não possui inconsistência física pendente.");
        }
        OperationalSupport.validateOperationalDate(
                deliveryDate, BusinessTime.today(businessClock), "a data da entrega ausente", false);
        LocalDate checkDate = current.basis()
                .lastReconciliation()
                .map(CheckReconciliationResult::checkDate)
                .orElse(null);
        if (checkDate != null && deliveryDate.isAfter(checkDate)) {
            throw new SellerValidationException(
                    "Para resolver a inconsistência, a entrega ausente deve ter data igual ou anterior à conferência ("
                            + checkDate
                            + ").");
        }
        ProductEntity product =
                productRepository.findById(account.getProductId()).orElseThrow(ResourceNotFoundException::new);
        PackagingUnit unit = DomainPersistenceMapper.toPackagingUnit(product);
        long deliveredGrams = DecimalInputParser.parsePackagingAndExtraToGrams(wholePackages, extraKgRaw, unit, false);
        Mass mass = Mass.ofGrams(deliveredGrams);

        writeService.recordSellerStockEvent(
                stockAccountId,
                new StockEvent.StockDelivered(
                        generateSellerEventId(),
                        DomainPersistenceMapper.toStockKey(account),
                        deliveryDate,
                        mass,
                        unit,
                        EventAuthor.SELLER));

        ProjectionResult after =
                projectionService.projectForSeller(stockAccountId).result();
        if (after.status() == ProjectionStatus.UNRESOLVED_INCONSISTENCY) {
            return "Entrega retroativa registrada ("
                    + FormattedStock.from(mass, unit).formatPtBr()
                    + "), porém ainda há inconsistência física pendente: "
                    + after.basis()
                            .lastReconciliation()
                            .map(CheckReconciliationResult::explanationPtBr)
                            .orElse(after.summaryNotePtBr());
        }
        return "Entrega retroativa registrada ("
                + FormattedStock.from(mass, unit).formatPtBr()
                + "). Inconsistência física resolvida e projeção restabelecida.";
    }

    /** Registra declaração ou evento de rebanho pelo vendedor com validação prévia da {@link HerdTimeline}. */
    @Transactional
    public String recordSellerHerdEvent(String stockAccountId, SellerHerdEventCommand cmd) {
        Objects.requireNonNull(cmd, "cmd");
        StockAccountEntity account = requireConsentedAccountForUpdate(stockAccountId);
        LocalDate today = BusinessTime.today(businessClock);
        HerdEvent event = OperationalSupport.buildHerdEvent(
                generateSellerEventId(),
                account,
                today,
                EventAuthor.SELLER,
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
            writeService.recordHerdEvent(account.getProducerId(), event);
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException ex) {
            throw new OperationalValidationException(OperationalSupport.translateHerdError(ex.getMessage()));
        }
        return "Evento de rebanho registrado para o lote '"
                + OperationalSupport.primaryLotId(event)
                + "' em "
                + cmd.effectiveDate()
                + ".";
    }

    /** Aceita explicitamente um padrão de referência na loja gerando versão incremental canônica. */
    @Transactional
    public String acceptStoreReferenceDefault(
            String productId, ReferenceDefaultPreset preset, LocalDate effectiveDate, String fixedGramsPerHeadRaw) {
        Objects.requireNonNull(productId, "productId");
        productRepository.findByIdForUpdate(productId).orElseThrow(ResourceNotFoundException::new);
        if (preset == null) {
            throw new SellerValidationException("Selecione um padrão de referência para aceitar.");
        }
        OperationalSupport.validateOperationalDate(
                effectiveDate, BusinessTime.today(businessClock), "a data de vigência", true);
        long fixedGrams = 0L;
        if (preset == ReferenceDefaultPreset.FIXED_CORE_PER_HEAD) {
            fixedGrams =
                    DecimalInputParser.parseNonNegativeWholeLong(fixedGramsPerHeadRaw, "Dose fixa (g/cab/dia)", false);
            if (fixedGrams > OperationalSupport.MAX_FIXED_GRAMS_PER_HEAD) {
                throw new SellerValidationException(
                        "Dose fixa (g/cab/dia) excede o limite operacional suportado (100.000 g/cab/dia).");
            }
        }

        Optional<ConsumptionMetricProfileEntity> latestStore = findCanonicalStoreLatest(productId);
        String canonicalProfileId = latestStore
                .map(ConsumptionMetricProfileEntity::getProfileId)
                .orElseGet(() -> canonicalStoreProfileId(productId));
        int nextVersion =
                latestStore.map(e -> Math.incrementExact(e.getVersion())).orElse(1);

        if (latestStore.isPresent()) {
            ConsumptionMetricProfileEntity previous = latestStore.get();
            if (effectiveDate.isBefore(previous.getEffectiveDate())) {
                throw new SellerValidationException("A data de vigência ("
                        + effectiveDate
                        + ") não pode ser anterior à da versão vigente ("
                        + previous.getEffectiveDate()
                        + ").");
            }
            if (effectiveDate.equals(previous.getEffectiveDate())
                    && previous.getMetricSource() == MetricSource.SELLER_METRIC) {
                throw new SellerValidationException("Já existe métrica personalizada do vendedor vigente em "
                        + effectiveDate
                        + ". Informe uma data posterior para restaurar um padrão de referência.");
            }
        }

        ConsumptionMetricProfile template = preset.buildTemplate(canonicalProfileId, effectiveDate, fixedGrams);
        ConsumptionMetricProfile nextProfile = new ConsumptionMetricProfile(
                canonicalProfileId,
                nextVersion,
                effectiveDate,
                EventAuthor.SELLER,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                template.ruleDescription(),
                template.adLibitum(),
                template.matterBasis(),
                template.defaultDailyWeightGain(),
                template.brackets());

        writeService.saveSellerMetricProfileVersion(nextProfile, MetricScopeType.STORE_PRODUCT, productId, null);
        return "Padrão de referência aceito explicitamente (" + canonicalProfileId + " v" + nextVersion + ").";
    }

    /** Salva nova versão personalizada de métrica da loja para o produto (`SELLER_METRIC`). */
    @Transactional
    public String saveStoreCustomMetric(String productId, SellerMetricFormCommand cmd) {
        Objects.requireNonNull(productId, "productId");
        Objects.requireNonNull(cmd, "cmd");
        productRepository.findByIdForUpdate(productId).orElseThrow(ResourceNotFoundException::new);

        Optional<ConsumptionMetricProfileEntity> latestStore = findCanonicalStoreLatest(productId);
        String canonicalProfileId = latestStore
                .map(ConsumptionMetricProfileEntity::getProfileId)
                .orElseGet(() -> canonicalStoreProfileId(productId));
        int nextVersion =
                latestStore.map(e -> Math.incrementExact(e.getVersion())).orElse(1);
        validateMetricEffectiveDate(cmd.effectiveDate(), latestStore.orElse(null), BusinessTime.today(businessClock));

        ConsumptionMetricProfile profile =
                buildCustomProfile(canonicalProfileId, nextVersion, MetricSource.SELLER_METRIC, cmd);
        writeService.saveSellerMetricProfileVersion(profile, MetricScopeType.STORE_PRODUCT, productId, null);
        return "Métrica personalizada da loja salva (" + canonicalProfileId + " v" + nextVersion + ").";
    }

    /** Salva nova versão de sobrescrita específica por cliente/lote (`CLIENT_OVERRIDE`) respeitando LGPD/404. */
    @Transactional
    public String saveClientMetricOverride(String stockAccountId, SellerMetricFormCommand cmd) {
        Objects.requireNonNull(cmd, "cmd");
        StockAccountEntity account = requireConsentedAccountForUpdate(stockAccountId);

        Optional<ConsumptionMetricProfileEntity> latestClientOverride =
                findCanonicalClientOverrideLatest(stockAccountId);
        String canonicalProfileId = latestClientOverride
                .map(ConsumptionMetricProfileEntity::getProfileId)
                .orElseGet(() -> canonicalClientOverrideProfileId(stockAccountId));
        int nextVersion = latestClientOverride
                .map(e -> Math.incrementExact(e.getVersion()))
                .orElse(1);
        validateMetricEffectiveDate(
                cmd.effectiveDate(), latestClientOverride.orElse(null), BusinessTime.today(businessClock));

        ConsumptionMetricProfile profile =
                buildCustomProfile(canonicalProfileId, nextVersion, MetricSource.CLIENT_OVERRIDE, cmd);
        writeService.saveSellerMetricProfileVersion(
                profile, MetricScopeType.CLIENT_STOCK, account.getProductId(), stockAccountId);
        return "Sobrescrita específica do cliente salva (" + canonicalProfileId + " v" + nextVersion + ").";
    }

    private StockAccountEntity requireConsentedAccountForUpdate(String stockAccountId) {
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account =
                stockAccountRepository.findById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        producerRepository.findByIdForUpdate(account.getProducerId()).orElseThrow(ResourceNotFoundException::new);
        if (!lgpdConsentService.isSellerVisibilityGranted(account.getProducerId())) {
            throw new ResourceNotFoundException();
        }
        return account;
    }

    private Optional<ConsumptionMetricProfileEntity> findCanonicalStoreLatest(String productId) {
        List<ConsumptionMetricProfileEntity> existing =
                metricProfileRepository.findByScopeTypeAndProductIdOrderByEffectiveDateDescVersionDescIdDesc(
                        MetricScopeType.STORE_PRODUCT, productId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        String canonicalProfileId = existing.get(0).getProfileId();
        return metricProfileRepository.findTopByProfileIdOrderByVersionDesc(canonicalProfileId);
    }

    private Optional<ConsumptionMetricProfileEntity> findCanonicalClientOverrideLatest(String stockAccountId) {
        List<ConsumptionMetricProfileEntity> existing =
                metricProfileRepository.findByScopeTypeAndStockAccountIdOrderByEffectiveDateDescVersionDescIdDesc(
                        MetricScopeType.CLIENT_STOCK, stockAccountId);
        for (ConsumptionMetricProfileEntity entity : existing) {
            if (entity.getMetricSource() == MetricSource.CLIENT_OVERRIDE) {
                return metricProfileRepository.findTopByProfileIdOrderByVersionDesc(entity.getProfileId());
            }
        }
        return Optional.empty();
    }

    private static void validateMetricEffectiveDate(
            LocalDate effectiveDate, ConsumptionMetricProfileEntity previous, LocalDate today) {
        OperationalSupport.validateOperationalDate(effectiveDate, today, "a data de vigência da métrica", true);
        if (previous != null && effectiveDate.isBefore(previous.getEffectiveDate())) {
            throw new SellerValidationException("A data de vigência ("
                    + effectiveDate
                    + ") não pode ser anterior à da versão anterior ("
                    + previous.getEffectiveDate()
                    + ").");
        }
    }

    private static ConsumptionMetricProfile buildCustomProfile(
            String profileId, int version, MetricSource source, SellerMetricFormCommand cmd) {
        if (cmd.effectiveDate() == null) {
            throw new SellerValidationException("Informe a data de vigência da métrica.");
        }
        if (cmd.matterBasis() == null) {
            throw new SellerValidationException("Selecione a base de matéria (Matéria natural ou Matéria seca).");
        }
        String description = OperationalSupport.requireBoundedText(
                cmd.ruleDescription(), "Descrição da regra", MAX_DESCRIPTION_LENGTH);
        long defaultGmdGrams =
                OperationalSupport.parseBoundedDailyWeightGainGrams(cmd.defaultGmdKgRaw(), "GMD padrão (kg/dia)");

        if (cmd.bracketCount() < 1 || cmd.bracketCount() > MAX_CUSTOM_BRACKETS) {
            throw new SellerValidationException(
                    "Quantidade de faixas deve estar entre 1 e " + MAX_CUSTOM_BRACKETS + ".");
        }
        List<SellerMetricFormCommand.MetricBracketInput> inputs = cmd.brackets() == null ? List.of() : cmd.brackets();
        if (inputs.size() < cmd.bracketCount()) {
            throw new SellerValidationException("Informe os parâmetros de todas as faixas selecionadas.");
        }
        List<WeightBracketRule> brackets = new ArrayList<>();
        for (int i = 0; i < cmd.bracketCount(); i++) {
            SellerMetricFormCommand.MetricBracketInput input = inputs.get(i);
            long minWeightGrams = DecimalInputParser.parseKilogramsToGrams(
                    input.minWeightKgRaw(), "Faixa " + (i + 1) + " — peso mínimo (kg)", true);
            if (minWeightGrams > OperationalSupport.MAX_ANIMAL_WEIGHT_GRAMS) {
                throw new SellerValidationException(
                        "Faixa " + (i + 1) + " — peso mínimo excede o limite operacional suportado (2.000 kg).");
            }
            Optional<Mass> maxExclusive = isBlank(input.maxWeightKgRaw())
                    ? Optional.empty()
                    : Optional.of(Mass.ofGrams(OperationalSupport.parseBoundedAnimalWeightGrams(
                            input.maxWeightKgRaw(), "Faixa " + (i + 1) + " — peso máximo (kg)")));
            if (i < cmd.bracketCount() - 1 && maxExclusive.isEmpty()) {
                throw new SellerValidationException(
                        "Somente a última faixa de peso pode ficar aberta (sem peso máximo).");
            }
            IntakeFormula waters = parseSeasonFormula(
                    "Faixa " + (i + 1) + " (Águas)",
                    cmd.adLibitum(),
                    input.watersFormulaType(),
                    input.watersMinRaw(),
                    input.watersMaxRaw());
            IntakeFormula dry = parseSeasonFormula(
                    "Faixa " + (i + 1) + " (Seca)",
                    cmd.adLibitum(),
                    input.dryFormulaType(),
                    input.dryMinRaw(),
                    input.dryMaxRaw());
            try {
                brackets.add(new WeightBracketRule(Mass.ofGrams(minWeightGrams), maxExclusive, waters, dry));
            } catch (IllegalArgumentException ex) {
                throw new SellerValidationException(
                        "Faixa " + (i + 1) + ": o peso mínimo deve ser menor que o peso máximo.");
            }
        }
        if (brackets.isEmpty()) {
            throw new SellerValidationException("Informe pelo menos uma faixa de peso.");
        }
        if (!brackets.get(0).minWeightInclusive().equals(Mass.ZERO)) {
            throw new SellerValidationException(
                    "A primeira faixa de peso deve iniciar em 0 kg para cobrir qualquer peso do lote.");
        }
        if (brackets.get(brackets.size() - 1).maxWeightExclusive().isPresent()) {
            throw new SellerValidationException(
                    "A última faixa de peso deve ficar sem peso máximo (aberta) para cobrir o crescimento do rebanho.");
        }
        try {
            return new ConsumptionMetricProfile(
                    profileId,
                    version,
                    cmd.effectiveDate(),
                    EventAuthor.SELLER,
                    source,
                    description,
                    cmd.adLibitum(),
                    cmd.matterBasis(),
                    Mass.ofGrams(defaultGmdGrams),
                    brackets);
        } catch (IllegalArgumentException ex) {
            throw new SellerValidationException(translateMetricError(ex.getMessage()));
        }
    }

    private static IntakeFormula parseSeasonFormula(
            String label, boolean adLibitum, FormulaType formulaType, String minRaw, String maxRaw) {
        if (formulaType == null) {
            throw new SellerValidationException(label + ": selecione o tipo de fórmula.");
        }
        return switch (formulaType) {
            case PROPORTIONAL_TO_WEIGHT -> {
                long minMg = DecimalInputParser.parsePercentLiveWeightToMgPerKg(minRaw, label + " — taxa mínima");
                long maxMg = resolveMaxBound(
                        adLibitum,
                        minMg,
                        maxRaw,
                        "taxa máxima",
                        raw -> DecimalInputParser.parsePercentLiveWeightToMgPerKg(raw, label + " — taxa máxima"),
                        label);
                yield new IntakeFormula.ProportionalToWeight(
                        LiveWeightRate.ofMgPerKg(minMg), LiveWeightRate.ofMgPerKg(maxMg));
            }
            case FIXED_PER_HEAD -> {
                long minGrams = parseBoundedFixedGrams(minRaw, label + " — dose mínima (g/cab/dia)");
                long maxGrams = resolveMaxBound(
                        adLibitum,
                        minGrams,
                        maxRaw,
                        "dose máxima",
                        raw -> parseBoundedFixedGrams(raw, label + " — dose máxima (g/cab/dia)"),
                        label);
                yield new IntakeFormula.FixedPerHead(Mass.ofGrams(minGrams), Mass.ofGrams(maxGrams));
            }
        };
    }

    private static long resolveMaxBound(
            boolean adLibitum,
            long minVal,
            String maxRaw,
            String boundLabel,
            java.util.function.ToLongFunction<String> parser,
            String label) {
        if (!adLibitum) {
            if (isBlank(maxRaw)) {
                return minVal;
            }
            long maxVal = parser.applyAsLong(maxRaw);
            if (maxVal != minVal) {
                throw new SellerValidationException(
                        label + ": no modo controlado, " + boundLabel + " deve ser igual ao mínimo.");
            }
            return maxVal;
        }
        if (isBlank(maxRaw)) {
            throw new SellerValidationException(label + ": consumo livre (ad libitum) exige valor mínimo e máximo.");
        }
        long maxVal = parser.applyAsLong(maxRaw);
        if (maxVal <= minVal) {
            throw new SellerValidationException(
                    label + ": no consumo livre (ad libitum), " + boundLabel + " deve ser maior que o mínimo.");
        }
        return maxVal;
    }

    private static long parseBoundedFixedGrams(String raw, String fieldLabel) {
        long grams = DecimalInputParser.parseNonNegativeWholeLong(raw, fieldLabel, true);
        if (grams > OperationalSupport.MAX_FIXED_GRAMS_PER_HEAD) {
            throw new SellerValidationException(
                    fieldLabel + " excede o limite operacional suportado (100.000 g/cab/dia).");
        }
        return grams;
    }

    private List<ConsumptionMetricProfile> hydrateProfiles(List<ConsumptionMetricProfileEntity> entities) {
        if (entities.isEmpty()) {
            return List.of();
        }
        List<Long> rowIds =
                entities.stream().map(ConsumptionMetricProfileEntity::getId).toList();
        List<ConsumptionMetricBracketEntity> brackets =
                metricBracketRepository.findByMetricProfileRowIdInOrderByMetricProfileRowIdAscBracketOrderAsc(rowIds);
        Map<Long, List<ConsumptionMetricBracketEntity>> byRowId = new HashMap<>(entities.size());
        for (ConsumptionMetricBracketEntity bracket : brackets) {
            byRowId.computeIfAbsent(bracket.getMetricProfileRowId(), ignored -> new ArrayList<>())
                    .add(bracket);
        }
        return entities.stream()
                .map(entity -> DomainPersistenceMapper.toMetricProfile(
                        entity, byRowId.getOrDefault(entity.getId(), List.of())))
                .toList();
    }

    private static SellerProductMetricSummary buildProductMetricSummary(
            ProductEntity product, List<ConsumptionMetricProfileEntity> entities, LocalDate today) {
        ConsumptionMetricProfileEntity activeToday = entities.stream()
                .filter(e -> !e.getEffectiveDate().isAfter(today))
                .max(ENTITY_METRIC_PRECEDENCE_ORDER)
                .orElse(null);
        if (activeToday != null) {
            return new SellerProductMetricSummary(
                    product.getId(),
                    product.getName(),
                    product.getPackagingLabel(),
                    true,
                    false,
                    activeToday.getProfileId(),
                    activeToday.getVersion(),
                    activeToday.getEffectiveDate(),
                    activeToday.getMetricSource().labelPtBr(),
                    activeToday.getMatterBasis().labelPtBr(),
                    activeToday.isAdLibitum(),
                    activeToday.getRuleDescription());
        }
        ConsumptionMetricProfileEntity futureScheduled =
                entities.stream().max(ENTITY_METRIC_PRECEDENCE_ORDER).orElse(null);
        if (futureScheduled != null) {
            return new SellerProductMetricSummary(
                    product.getId(),
                    product.getName(),
                    product.getPackagingLabel(),
                    false,
                    true,
                    futureScheduled.getProfileId(),
                    futureScheduled.getVersion(),
                    futureScheduled.getEffectiveDate(),
                    "Vigência futura (" + futureScheduled.getEffectiveDate() + ")",
                    futureScheduled.getMatterBasis().labelPtBr(),
                    futureScheduled.isAdLibitum(),
                    futureScheduled.getRuleDescription());
        }
        return new SellerProductMetricSummary(
                product.getId(),
                product.getName(),
                product.getPackagingLabel(),
                false,
                false,
                null,
                null,
                null,
                "Não configurada",
                "Não definida",
                false,
                "Nenhuma métrica ou padrão de referência aceito.");
    }

    private static List<SellerMetricHistoryItem> toHistoryItems(
            List<ConsumptionMetricProfileEntity> entities, List<ConsumptionMetricProfile> profiles, LocalDate today) {
        List<SellerMetricHistoryItem> items = new ArrayList<>(profiles.size());
        for (int i = 0; i < profiles.size(); i++) {
            ConsumptionMetricProfileEntity entity = entities.get(i);
            ConsumptionMetricProfile profile = profiles.get(i);
            List<String> bracketSummaries = profile.brackets().stream()
                    .map(DecimalInputParser::formatBracketSummaryPtBr)
                    .toList();
            items.add(new SellerMetricHistoryItem(
                    profile.profileId(),
                    profile.version(),
                    entity.getScopeType(),
                    profile.effectiveDate(),
                    profile.effectiveDate().isAfter(today),
                    profile.source(),
                    profile.source().labelPtBr(),
                    profile.author().labelPtBr(),
                    profile.matterBasis().labelPtBr(),
                    profile.adLibitum(),
                    DecimalInputParser.formatGramsAsKgPtBr(
                                    profile.defaultDailyWeightGain().grams()) + " kg/dia",
                    profile.ruleDescription(),
                    bracketSummaries));
        }
        return items;
    }

    private static ConsumptionMetricProfile selectEffectiveProfileOn(
            List<ConsumptionMetricProfile> profiles, LocalDate asOfDate) {
        return profiles.stream()
                .filter(p -> !p.effectiveDate().isAfter(asOfDate))
                .max(METRIC_PRECEDENCE_ORDER)
                .orElse(null);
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

    private static List<SellerStockDetailView.StockEventHistoryItem> buildStockHistory(
            List<StockEventEntity> entities, PackagingUnit unit) {
        List<SellerStockDetailView.StockEventHistoryItem> items = new ArrayList<>(entities.size());
        for (int i = entities.size() - 1; i >= 0; i--) {
            StockEventEntity entity = entities.get(i);
            String label = OperationalSupport.stockEventTypeLabelPtBr(entity.getEventType());
            String formattedQty = FormattedStock.from(Mass.ofGrams(entity.getMassGrams()), unit)
                    .formatPtBr();
            items.add(new SellerStockDetailView.StockEventHistoryItem(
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

    private static List<SellerStockDetailView.HerdEventHistoryItem> buildHerdHistory(
            List<HerdEventEntity> entities,
            Map<String, StockAccountEntity> accountsById,
            Map<String, ProductEntity> productsById) {
        List<SellerStockDetailView.HerdEventHistoryItem> items = new ArrayList<>(entities.size());
        for (int i = entities.size() - 1; i >= 0; i--) {
            HerdEventEntity entity = entities.get(i);
            String summary = OperationalSupport.describeHerdEvent(entity, accountsById, productsById);
            String label = OperationalSupport.herdEventTypeLabelPtBr(entity.getEventType());
            items.add(new SellerStockDetailView.HerdEventHistoryItem(
                    entity.getEventId(),
                    entity.getEffectiveDate(),
                    entity.getEventType(),
                    label,
                    summary,
                    entity.getAuthor().labelPtBr()));
        }
        return items;
    }

    private static SellerStockDetailView.InconsistencyResolutionHint buildInconsistencyHint(
            ProjectionResult result, PackagingUnit unit) {
        if (result.status() != ProjectionStatus.UNRESOLVED_INCONSISTENCY
                || result.basis().lastReconciliation().isEmpty()) {
            return null;
        }
        CheckReconciliationResult rec = result.basis().lastReconciliation().get();
        long suggestedGrams = Math.max(1L, rec.differenceGrams());
        FormattedStock suggestedFormatted = FormattedStock.from(Mass.ofGrams(suggestedGrams), unit);
        return new SellerStockDetailView.InconsistencyResolutionHint(
                rec.status(),
                rec.fromDate(),
                rec.checkDate(),
                FormattedStock.from(rec.expectedMass(), unit).formatPtBr(),
                FormattedStock.from(rec.countedMass(), unit).formatPtBr(),
                FormattedStock.from(Mass.ofGrams(Math.abs(rec.differenceGrams())), unit)
                        .formatPtBr(),
                suggestedFormatted.wholeUnits(),
                DecimalInputParser.formatGramsAsKgInput(suggestedFormatted.remainderGrams()),
                rec.explanationPtBr());
    }

    private static String generateSellerEventId() {
        return "sel-" + UUID.randomUUID();
    }

    private static String canonicalStoreProfileId(String productId) {
        String candidate = "sp-" + productId;
        return candidate.length() <= MAX_ID_LENGTH ? candidate : "sp-" + shortSha256(productId);
    }

    private static String canonicalClientOverrideProfileId(String stockAccountId) {
        String candidate = "co-" + stockAccountId;
        return candidate.length() <= MAX_ID_LENGTH ? candidate : "co-" + shortSha256(stockAccountId);
    }

    private static String shortSha256(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 24);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String translateMetricError(String message) {
        if (message == null) {
            return "Configuração de métrica inválida.";
        }
        if (message.contains("contiguous")) {
            return "As faixas de peso devem ser contíguas, sem lacunas nem sobreposições"
                    + " (o mínimo da faixa seguinte deve ser igual ao máximo da anterior).";
        }
        if (message.contains("open-ended")) {
            return "Somente a última faixa de peso pode ficar sem peso máximo.";
        }
        if (message.contains("ad libitum")) {
            return "No modo consumo livre (ad libitum), todas as estações exigem faixa mínima"
                    + " estritamente menor que a máxima.";
        }
        if (message.contains("controlled")) {
            return "No modo controlado, todas as estações exigem taxa mínima igual à máxima.";
        }
        return "Parâmetros de métrica inválidos.";
    }
}
