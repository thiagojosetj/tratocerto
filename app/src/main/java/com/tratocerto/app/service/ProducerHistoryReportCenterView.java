package com.tratocerto.app.service;

import java.time.LocalDate;
import java.util.List;

/** Visão consolidada da central de relatórios históricos do produtor autenticado. */
public record ProducerHistoryReportCenterView(
        String producerOperationalLabel,
        LocalDate asOfDate,
        boolean sellerVisibilityGranted,
        int totalAccounts,
        int measuredCount,
        int inconsistencyCount,
        int openOnlyCount,
        int insufficientCount,
        List<HistoryReportFilterOption> productOptions,
        String selectedProductId,
        String activeStatusFilter,
        List<StockHistoryReportView> reports) {}
