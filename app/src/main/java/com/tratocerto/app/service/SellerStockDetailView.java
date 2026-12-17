package com.tratocerto.app.service;

import com.tratocerto.app.persistence.HerdEventType;
import com.tratocerto.app.persistence.StockEventType;
import com.tratocerto.domain.CheckReconciliationStatus;
import java.time.LocalDate;
import java.util.List;

/** Visão detalhada da tela operacional do vendedor para um estoque/cocho com consentimento LGPD ativo. */
public record SellerStockDetailView(
        StockProjectionView projectionView,
        String productId,
        String packagingLabel,
        long packagingUnitGrams,
        int deliveryLeadTimeDays,
        int safetyBufferDays,
        String drySeasonStart,
        String watersSeasonStart,
        LocalDate today,
        List<ActiveLotView> activeLotsOnStock,
        List<ActiveLotView> allProducerActiveLots,
        List<ProducerAccountOption> producerAccounts,
        List<StockEventHistoryItem> recentStockEvents,
        List<HerdEventHistoryItem> recentHerdEvents,
        InconsistencyResolutionHint inconsistencyHint,
        InAppAlertView activeAlert) {

    /** Lote ativo em uma data de referência para exibição e seleção em eventos. */
    public record ActiveLotView(
            String lotId,
            String stockAccountId,
            String productName,
            String troughId,
            int headCount,
            String currentAvgWeightKg,
            String dailyWeightGainKg) {}

    /** Conta de estoque do mesmo produtor elegível como destino de troca de suplemento/cocho. */
    public record ProducerAccountOption(String stockAccountId, String productName, String troughId) {}

    /** Registro append-only de estoque formatado para auditoria na tela do vendedor. */
    public record StockEventHistoryItem(
            String eventId,
            LocalDate eventDate,
            StockEventType eventType,
            String typeLabelPtBr,
            LocalDate expectedDeliveryDate,
            String quantityFormattedPtBr,
            String authorLabelPtBr) {}

    /** Registro append-only de rebanho formatado para auditoria na tela do vendedor. */
    public record HerdEventHistoryItem(
            String eventId,
            LocalDate effectiveDate,
            HerdEventType eventType,
            String typeLabelPtBr,
            String summaryPtBr,
            String authorLabelPtBr) {}

    /** Dados explícitos da inconsistência física para resolução humana sem mascaramento (§2.5). */
    public record InconsistencyResolutionHint(
            CheckReconciliationStatus status,
            LocalDate fromDate,
            LocalDate checkDate,
            String expectedMassPtBr,
            String countedMassPtBr,
            String differenceMassPtBr,
            long suggestedMissingWholePackages,
            String suggestedMissingExtraKgInput,
            String explanationPtBr) {}
}
