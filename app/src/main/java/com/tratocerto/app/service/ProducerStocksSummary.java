package com.tratocerto.app.service;

import java.time.LocalDate;
import java.util.List;

/** Resumo consolidado da visão inicial do produtor com contadores, consentimento LGPD, avisos e estoques. */
public record ProducerStocksSummary(
        String producerOperationalLabel,
        LocalDate today,
        boolean sellerVisibilityGranted,
        List<StockProjectionView> views,
        int depletedCount,
        int reorderNowCount,
        int attentionCount,
        int okCount,
        int pendingAlertCount) {}
