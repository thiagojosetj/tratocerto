package com.tratocerto.app.service;

import com.tratocerto.domain.ProjectionResult;
import com.tratocerto.domain.ReorderPolicy;
import java.time.Instant;

/** Visão imutável de projeção de estoque pronta para renderização SSR sem exposição de PII. */
public record StockProjectionView(
        String stockAccountId,
        String producerOperationalLabel,
        String productName,
        String troughId,
        ReorderPolicy reorderPolicy,
        Instant latestMaterialActivityAt,
        ProjectionResult result) {}
