package com.tratocerto.app.service;

import com.tratocerto.app.persistence.AlertAcknowledgementEntity;
import com.tratocerto.app.persistence.AlertAcknowledgementRepository;
import com.tratocerto.app.persistence.ProducerEntity;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.app.persistence.StockAccountEntity;
import com.tratocerto.app.persistence.StockAccountRepository;
import com.tratocerto.app.persistence.UserRole;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.InAppAlert;
import com.tratocerto.domain.InAppAlertCategory;
import com.tratocerto.domain.InAppAlertEvaluator;
import com.tratocerto.domain.StockKey;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquestra avaliação de avisos internos no ponto de reposição e registro append-only de ciência por papel,
 * preservando consentimento LGPD, consultas limitadas e isolamento HTTP 404.
 */
@Service
public class InAppAlertService {

    private static final int MAX_RECENT_ACKNOWLEDGEMENTS = 25;
    private static final DateTimeFormatter BUSINESS_TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(BusinessTime.ZONE_ID);

    private final StockProjectionApplicationService projectionService;
    private final LgpdConsentService lgpdConsentService;
    private final ProducerRepository producerRepository;
    private final StockAccountRepository stockAccountRepository;
    private final AlertAcknowledgementRepository acknowledgementRepository;
    private final Clock businessClock;

    public InAppAlertService(
            StockProjectionApplicationService projectionService,
            LgpdConsentService lgpdConsentService,
            ProducerRepository producerRepository,
            StockAccountRepository stockAccountRepository,
            AlertAcknowledgementRepository acknowledgementRepository,
            Clock businessClock) {
        this.projectionService = projectionService;
        this.lgpdConsentService = lgpdConsentService;
        this.producerRepository = producerRepository;
        this.stockAccountRepository = stockAccountRepository;
        this.acknowledgementRepository = acknowledgementRepository;
        this.businessClock = businessClock;
    }

    /** Carrega a central de avisos internos do vendedor exclusivamente para produtores com LGPD vigente. */
    @Transactional(readOnly = true)
    public InAppAlertCenterView loadSellerAlertCenter() {
        LocalDate today = BusinessTime.today(businessClock);
        List<StockProjectionView> consentedViews = projectionService.sellerReorderQueue();
        return buildAlertCenter(today, null, null, consentedViews, UserRole.SELLER);
    }

    /** Carrega a central de avisos internos do produtor autenticado (funciona mesmo com LGPD revogado). */
    @Transactional(readOnly = true)
    public InAppAlertCenterView loadProducerAlertCenter(String producerId) {
        Objects.requireNonNull(producerId, "producerId");
        ProducerEntity producer = producerRepository.findById(producerId).orElseThrow(ResourceNotFoundException::new);
        LocalDate today = BusinessTime.today(businessClock);
        List<StockProjectionView> producerViews = projectionService.producerStocks(producerId);
        boolean granted = lgpdConsentService.isSellerVisibilityGranted(producerId);
        return buildAlertCenter(today, producer.getOperationalLabel(), granted, producerViews, UserRole.PRODUCER);
    }

    /** Conta avisos ativos pendentes de ciência do vendedor (apenas produtores com LGPD vigente). */
    @Transactional(readOnly = true)
    public int countSellerPendingAlerts() {
        return countPendingAlerts(projectionService.sellerReorderQueue(), UserRole.SELLER);
    }

    /** Conta avisos ativos pendentes de ciência do produtor autenticado. */
    @Transactional(readOnly = true)
    public int countProducerPendingAlerts(String producerId) {
        Objects.requireNonNull(producerId, "producerId");
        return countPendingAlerts(projectionService.producerStocks(producerId), UserRole.PRODUCER);
    }

    /** Registra ciência do vendedor para aviso ativo de conta com LGPD vigente (404 caso negado ou inexistente). */
    @Transactional
    public String acknowledgeForSeller(String sellerUserId, String stockAccountId, String noteRaw) {
        Objects.requireNonNull(sellerUserId, "sellerUserId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        StockAccountEntity account =
                stockAccountRepository.findById(stockAccountId).orElseThrow(ResourceNotFoundException::new);
        producerRepository.findByIdForUpdate(account.getProducerId()).orElseThrow(ResourceNotFoundException::new);
        if (!lgpdConsentService.isSellerVisibilityGranted(account.getProducerId())) {
            throw new ResourceNotFoundException();
        }
        String note = OperationalSupport.parseOptionalBoundedText(
                noteRaw, "Observação da ciência", OperationalSupport.MAX_DESCRIPTION_LENGTH);
        StockProjectionView view = projectionService.projectForSeller(stockAccountId);
        return recordAcknowledgementIfActive(stockAccountId, UserRole.SELLER, sellerUserId, view, note);
    }

    /** Registra ciência do produtor para aviso ativo em conta própria (HTTP 404 caso conta alheia). */
    @Transactional
    public String acknowledgeForProducer(
            String producerId, String producerUserId, String stockAccountId, String noteRaw) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(producerUserId, "producerUserId");
        Objects.requireNonNull(stockAccountId, "stockAccountId");
        producerRepository.findByIdForUpdate(producerId).orElseThrow(ResourceNotFoundException::new);
        stockAccountRepository
                .findByIdAndProducerId(stockAccountId, producerId)
                .orElseThrow(ResourceNotFoundException::new);
        String note = OperationalSupport.parseOptionalBoundedText(
                noteRaw, "Observação da ciência", OperationalSupport.MAX_DESCRIPTION_LENGTH);
        StockProjectionView view = projectionService.projectForProducer(producerId, stockAccountId);
        return recordAcknowledgementIfActive(stockAccountId, UserRole.PRODUCER, producerUserId, view, note);
    }

    int countPendingAlerts(List<StockProjectionView> views, UserRole recipientRole) {
        if (views.isEmpty()) {
            return 0;
        }
        Map<String, StockProjectionView> viewsByAccountId = new HashMap<>();
        Map<String, InAppAlert> activeByAccountId = new HashMap<>();
        List<String> alertAccountIds = new ArrayList<>();
        Set<String> activeFingerprints = new HashSet<>();
        for (StockProjectionView view : views) {
            Optional<InAppAlert> alertOpt = InAppAlertEvaluator.evaluate(view.result(), view.reorderPolicy());
            if (alertOpt.isPresent()) {
                InAppAlert alert = alertOpt.get();
                viewsByAccountId.put(view.stockAccountId(), view);
                activeByAccountId.put(view.stockAccountId(), alert);
                alertAccountIds.add(view.stockAccountId());
                activeFingerprints.add(alert.conditionFingerprint());
            }
        }
        if (alertAccountIds.isEmpty()) {
            return 0;
        }
        Map<String, List<AlertAcknowledgementEntity>> matchingByAccount =
                groupByAccountId(acknowledgementRepository.findLatestMatchingByAccountsAndRoleAndFingerprints(
                        alertAccountIds, recipientRole, activeFingerprints));
        int pending = 0;
        for (String accountId : alertAccountIds) {
            InAppAlert alert = activeByAccountId.get(accountId);
            StockProjectionView view = viewsByAccountId.get(accountId);
            AlertAcknowledgementEntity matching =
                    findValidMatchingAcknowledgement(alert, view, matchingByAccount.getOrDefault(accountId, List.of()));
            if (matching == null) {
                pending++;
            }
        }
        return pending;
    }

    InAppAlertView buildSingleAlertView(StockProjectionView view, UserRole recipientRole) {
        Optional<InAppAlert> alertOpt = InAppAlertEvaluator.evaluate(view.result(), view.reorderPolicy());
        if (alertOpt.isEmpty()) {
            return null;
        }
        InAppAlert alert = alertOpt.get();
        Optional<AlertAcknowledgementEntity> latestForFingerprint =
                acknowledgementRepository.findTopByStockAccountIdAndRecipientRoleAndConditionFingerprintOrderByIdDesc(
                        view.stockAccountId(), recipientRole, alert.conditionFingerprint());
        AlertAcknowledgementEntity validMatching = latestForFingerprint
                .filter(ack -> isValidForCurrentCycle(ack, view))
                .orElse(null);
        boolean hasAnyPrior = validMatching == null
                && acknowledgementRepository.existsByStockAccountIdAndRecipientRole(
                        view.stockAccountId(), recipientRole);
        return toAlertView(view, alert, validMatching, hasAnyPrior);
    }

    private InAppAlertCenterView buildAlertCenter(
            LocalDate today,
            String producerOperationalLabel,
            Boolean sellerVisibilityGranted,
            List<StockProjectionView> views,
            UserRole recipientRole) {
        if (views.isEmpty()) {
            return new InAppAlertCenterView(
                    today,
                    producerOperationalLabel,
                    sellerVisibilityGranted,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    List.of(),
                    List.of(),
                    List.of());
        }

        Map<String, StockProjectionView> viewsByAccountId = new HashMap<>(views.size());
        Map<StockKey, StockProjectionView> viewsByKey = new HashMap<>(views.size());
        Map<String, InAppAlert> activeAlertsByAccountId = new HashMap<>();
        List<String> allAccountIds = new ArrayList<>(views.size());
        List<String> alertAccountIds = new ArrayList<>();
        Set<String> activeFingerprints = new HashSet<>();
        List<InAppAlert> unsortedAlerts = new ArrayList<>();

        for (StockProjectionView view : views) {
            viewsByAccountId.put(view.stockAccountId(), view);
            viewsByKey.put(view.result().stockKey(), view);
            allAccountIds.add(view.stockAccountId());
            Optional<InAppAlert> alertOpt = InAppAlertEvaluator.evaluate(view.result(), view.reorderPolicy());
            if (alertOpt.isPresent()) {
                InAppAlert alert = alertOpt.get();
                unsortedAlerts.add(alert);
                activeAlertsByAccountId.put(view.stockAccountId(), alert);
                alertAccountIds.add(view.stockAccountId());
                activeFingerprints.add(alert.conditionFingerprint());
            }
        }

        List<InAppAlert> sortedAlerts = InAppAlertEvaluator.sortAlerts(unsortedAlerts);
        Map<String, List<AlertAcknowledgementEntity>> matchingByAccount = alertAccountIds.isEmpty()
                ? Map.of()
                : groupByAccountId(acknowledgementRepository.findLatestMatchingByAccountsAndRoleAndFingerprints(
                        alertAccountIds, recipientRole, activeFingerprints));
        Set<String> accountsWithAnyAck = alertAccountIds.isEmpty()
                ? Set.of()
                : new HashSet<>(
                        acknowledgementRepository.findAccountIdsWithAnyAcknowledgement(alertAccountIds, recipientRole));
        List<AlertAcknowledgementEntity> recentAcks =
                acknowledgementRepository.findByStockAccountIdInAndRecipientRoleOrderByIdDesc(
                        allAccountIds, recipientRole, PageRequest.of(0, MAX_RECENT_ACKNOWLEDGEMENTS));

        List<InAppAlertView> pendingAlerts = new ArrayList<>();
        List<InAppAlertView> acknowledgedAlerts = new ArrayList<>();
        int depletedCount = 0;
        int reorderNowCount = 0;
        int inconsistencyCount = 0;
        int dataPendingCount = 0;

        for (InAppAlert alert : sortedAlerts) {
            StockProjectionView view = viewsByKey.get(alert.stockKey());
            String accountId = view.stockAccountId();
            AlertAcknowledgementEntity validMatching =
                    findValidMatchingAcknowledgement(alert, view, matchingByAccount.getOrDefault(accountId, List.of()));
            boolean hasPrior = validMatching == null && accountsWithAnyAck.contains(accountId);
            InAppAlertView alertView = toAlertView(view, alert, validMatching, hasPrior);
            if (alertView.acknowledged()) {
                acknowledgedAlerts.add(alertView);
            } else {
                pendingAlerts.add(alertView);
            }
            if (alert.category() == InAppAlertCategory.STOCK_DEPLETED) {
                depletedCount++;
            } else if (alert.category() == InAppAlertCategory.REORDER_POINT_REACHED) {
                reorderNowCount++;
            } else if (alert.category() == InAppAlertCategory.UNRESOLVED_INCONSISTENCY) {
                inconsistencyCount++;
            } else {
                dataPendingCount++;
            }
        }

        List<AlertAcknowledgementHistoryItem> recentHistory =
                buildRecentHistory(recentAcks, viewsByAccountId, activeAlertsByAccountId);

        return new InAppAlertCenterView(
                today,
                producerOperationalLabel,
                sellerVisibilityGranted,
                sortedAlerts.size(),
                pendingAlerts.size(),
                acknowledgedAlerts.size(),
                depletedCount,
                reorderNowCount,
                inconsistencyCount,
                dataPendingCount,
                List.copyOf(pendingAlerts),
                List.copyOf(acknowledgedAlerts),
                recentHistory);
    }

    private String recordAcknowledgementIfActive(
            String stockAccountId, UserRole recipientRole, String userId, StockProjectionView view, String note) {
        InAppAlert alert = InAppAlertEvaluator.evaluate(view.result(), view.reorderPolicy())
                .orElseThrow(() -> new OperationalValidationException(
                        "Este estoque está dentro da margem segura e não possui aviso ativo para ciência."));

        Optional<AlertAcknowledgementEntity> existing =
                acknowledgementRepository.findTopByStockAccountIdAndRecipientRoleAndConditionFingerprintOrderByIdDesc(
                        stockAccountId, recipientRole, alert.conditionFingerprint());
        if (existing.filter(ack -> isValidForCurrentCycle(ack, view)).isPresent()) {
            return "Ciência já registrada anteriormente para esta condição do aviso ("
                    + alert.category().labelPtBr()
                    + ").";
        }

        acknowledgementRepository.saveAndFlush(new AlertAcknowledgementEntity(
                stockAccountId,
                recipientRole,
                userId,
                alert.category(),
                alert.conditionFingerprint(),
                alert.asOfDate(),
                note,
                Instant.now(businessClock)));
        return "Ciência registrada para o aviso (" + alert.category().labelPtBr() + ") em " + alert.asOfDate() + ".";
    }

    private static Map<String, List<AlertAcknowledgementEntity>> groupByAccountId(
            List<AlertAcknowledgementEntity> acks) {
        Map<String, List<AlertAcknowledgementEntity>> grouped = new HashMap<>();
        for (AlertAcknowledgementEntity ack : acks) {
            grouped.computeIfAbsent(ack.getStockAccountId(), ignored -> new ArrayList<>())
                    .add(ack);
        }
        return grouped;
    }

    private static AlertAcknowledgementEntity findValidMatchingAcknowledgement(
            InAppAlert alert, StockProjectionView view, List<AlertAcknowledgementEntity> accountAcks) {
        for (AlertAcknowledgementEntity ack : accountAcks) {
            if (ack.getConditionFingerprint().equals(alert.conditionFingerprint())
                    && isValidForCurrentCycle(ack, view)) {
                return ack;
            }
        }
        return null;
    }

    private static boolean isValidForCurrentCycle(AlertAcknowledgementEntity ack, StockProjectionView view) {
        Instant latestActivity = view.latestMaterialActivityAt();
        return latestActivity == null || !latestActivity.isAfter(ack.getRecordedAt());
    }

    private static InAppAlertView toAlertView(
            StockProjectionView view,
            InAppAlert alert,
            AlertAcknowledgementEntity validMatching,
            boolean hasPriorCycleAcknowledgement) {
        boolean acknowledged = validMatching != null;
        return new InAppAlertView(
                view.stockAccountId(),
                view.producerOperationalLabel(),
                view.productName(),
                view.troughId(),
                alert,
                acknowledged,
                acknowledged ? validMatching.getAsOfDate() : null,
                acknowledged ? formatTimestamp(validMatching.getRecordedAt()) : null,
                acknowledged ? validMatching.getNote() : null,
                hasPriorCycleAcknowledgement);
    }

    private static List<AlertAcknowledgementHistoryItem> buildRecentHistory(
            List<AlertAcknowledgementEntity> recentAcks,
            Map<String, StockProjectionView> viewsByAccountId,
            Map<String, InAppAlert> activeAlertsByAccountId) {
        List<AlertAcknowledgementHistoryItem> items = new ArrayList<>(recentAcks.size());
        for (AlertAcknowledgementEntity ack : recentAcks) {
            StockProjectionView view = viewsByAccountId.get(ack.getStockAccountId());
            if (view == null) {
                continue;
            }
            InAppAlert currentAlert = activeAlertsByAccountId.get(ack.getStockAccountId());
            boolean matchesCurrent = currentAlert != null
                    && currentAlert.conditionFingerprint().equals(ack.getConditionFingerprint())
                    && isValidForCurrentCycle(ack, view);
            items.add(new AlertAcknowledgementHistoryItem(
                    ack.getId(),
                    ack.getStockAccountId(),
                    view.producerOperationalLabel(),
                    view.productName(),
                    view.troughId(),
                    ack.getAlertCategory(),
                    ack.getAsOfDate(),
                    ack.getNote(),
                    formatTimestamp(ack.getRecordedAt()),
                    matchesCurrent));
        }
        return List.copyOf(items);
    }

    private static String formatTimestamp(Instant recordedAt) {
        return BUSINESS_TIMESTAMP_FORMAT.format(recordedAt) + " (" + BusinessTime.ZONE_ID.getId() + ")";
    }
}
