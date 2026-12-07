package com.tratocerto.app.service;

import com.tratocerto.app.persistence.FormulaType;
import com.tratocerto.domain.MatterBasis;
import java.time.LocalDate;
import java.util.List;

/** Comando estruturado para criação de versão personalizada de métrica na loja ou no cliente. */
public record SellerMetricFormCommand(
        LocalDate effectiveDate,
        String ruleDescription,
        boolean adLibitum,
        MatterBasis matterBasis,
        String defaultGmdKgRaw,
        int bracketCount,
        List<MetricBracketInput> brackets) {

    /** Entrada textual de uma faixa de peso com regras para águas e seca. */
    public record MetricBracketInput(
            String minWeightKgRaw,
            String maxWeightKgRaw,
            FormulaType watersFormulaType,
            String watersMinRaw,
            String watersMaxRaw,
            FormulaType dryFormulaType,
            String dryMinRaw,
            String dryMaxRaw) {}
}
