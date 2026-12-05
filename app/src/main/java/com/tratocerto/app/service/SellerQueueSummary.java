package com.tratocerto.app.service;

import java.time.LocalDate;
import java.util.List;

/** Visão consolidada da fila operacional do vendedor com contagens por urgência. */
public record SellerQueueSummary(
        LocalDate today,
        List<StockProjectionView> views,
        int depletedCount,
        int reorderNowCount,
        int attentionCount,
        int okCount) {}
