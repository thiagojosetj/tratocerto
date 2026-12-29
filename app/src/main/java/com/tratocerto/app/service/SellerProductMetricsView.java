package com.tratocerto.app.service;

import com.tratocerto.domain.ConsumptionMetricProfile;
import java.time.LocalDate;
import java.util.List;

/** Visão completa de configuração e histórico de versões da métrica de um produto da loja. */
public record SellerProductMetricsView(
        String productId,
        String productName,
        String packagingLabel,
        LocalDate today,
        ConsumptionMetricProfile activeProfile,
        ConsumptionMetricProfile latestProfile,
        List<SellerMetricHistoryItem> history) {}
