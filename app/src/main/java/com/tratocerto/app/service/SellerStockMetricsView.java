package com.tratocerto.app.service;

import com.tratocerto.domain.ConsumptionMetricProfile;
import java.time.LocalDate;
import java.util.List;

/** Visão de métricas aplicadas a um estoque específico do cliente (loja vs sobrescritas/medições). */
public record SellerStockMetricsView(
        StockProjectionView projectionView,
        String productId,
        String productName,
        LocalDate today,
        ConsumptionMetricProfile activeStoreProfile,
        ConsumptionMetricProfile latestClientProfile,
        List<SellerMetricHistoryItem> clientHistory) {}
