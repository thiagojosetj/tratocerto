package com.tratocerto.app.service;

import com.tratocerto.domain.ProjectionResult;

/** Visão imutável de projeção de estoque pronta para renderização SSR sem exposição de PII. */
public record StockProjectionView(
        String stockAccountId,
        String producerOperationalLabel,
        String productName,
        String troughId,
        ProjectionResult result) {}
