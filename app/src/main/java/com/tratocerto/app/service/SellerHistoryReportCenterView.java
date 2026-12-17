package com.tratocerto.app.service;

import java.time.LocalDate;
import java.util.List;

/** Visão consolidada da central de relatórios históricos do vendedor (escopada por LGPD). */
public record SellerHistoryReportCenterView(
        LocalDate asOfDate,
        int totalConsentedAccounts,
        int measuredCount,
        int inconsistencyCount,
        int openOnlyCount,
        int insufficientCount,
        List<HistoryReportFilterOption> producerOptions,
        List<HistoryReportFilterOption> productOptions,
        String selectedProducerId,
        String selectedProductId,
        String activeStatusFilter,
        List<StockHistoryReportView> reports) {}
