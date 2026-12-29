package com.tratocerto.app.service;

import com.tratocerto.domain.ConsumptionHistoryReport;

/** Visão consolidada de um estoque no relatório histórico comparativo (Fase 6). */
public record StockHistoryReportView(
        String stockAccountId,
        String producerId,
        String producerOperationalLabel,
        String productId,
        String productName,
        String troughId,
        String packagingLabel,
        ConsumptionHistoryReport report) {}
