package com.tratocerto.app.service;

import com.tratocerto.domain.ConsumptionComparisonPeriod;
import com.tratocerto.domain.ConsumptionHistoryReport;
import java.util.List;

/** Detalhe auditável do relatório comparativo de consumo por estoque (períodos, origens e histórico de métricas). */
public record HistoryReportDetailView(
        String stockAccountId,
        String producerOperationalLabel,
        String productId,
        String productName,
        String troughId,
        String packagingLabel,
        String drySeasonStart,
        String watersSeasonStart,
        Boolean sellerVisibilityGranted,
        ConsumptionHistoryReport report,
        List<ConsumptionComparisonPeriod> displayedClosedPeriods,
        int totalClosedPeriods,
        boolean showingAllPeriods,
        List<SellerMetricHistoryItem> storeMetricHistory,
        int totalStoreMetricVersions,
        List<SellerMetricHistoryItem> clientMetricHistory,
        int totalClientMetricVersions) {}
