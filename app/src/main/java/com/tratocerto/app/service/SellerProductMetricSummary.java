package com.tratocerto.app.service;

import java.time.LocalDate;

/** Resumo de configuração de métrica de consumo por produto no catálogo da loja. */
public record SellerProductMetricSummary(
        String productId,
        String productName,
        String packagingLabel,
        boolean configured,
        boolean futureScheduled,
        String profileId,
        Integer version,
        LocalDate effectiveDate,
        String sourceLabelPtBr,
        String matterBasisLabelPtBr,
        boolean adLibitum,
        String ruleDescription) {}
