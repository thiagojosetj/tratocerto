package com.tratocerto.app.service;

import com.tratocerto.app.persistence.MetricScopeType;
import com.tratocerto.domain.MetricSource;
import java.time.LocalDate;
import java.util.List;

/** Versão histórica imutável de métrica de consumo pronta para renderização SSR (ADR-006). */
public record SellerMetricHistoryItem(
        String profileId,
        int version,
        MetricScopeType scopeType,
        LocalDate effectiveDate,
        boolean futureScheduled,
        MetricSource source,
        String sourceLabelPtBr,
        String authorLabelPtBr,
        String matterBasisLabelPtBr,
        boolean adLibitum,
        String defaultGmdKgPtBr,
        String ruleDescription,
        List<String> bracketSummaries) {}
