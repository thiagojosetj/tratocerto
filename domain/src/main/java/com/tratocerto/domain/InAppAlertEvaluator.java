package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Avalia resultados do {@link StockProjectionEngine} contra a política de reposição e emite avisos internos
 * transparentes (§2 e §3.4).
 */
public final class InAppAlertEvaluator {

    private static final Comparator<InAppAlert> ALERT_ORDER = Comparator.comparingInt(
                    (InAppAlert alert) -> alert.category().priorityRank())
            .thenComparing(alert -> alert.reorderDate().orElse(LocalDate.MAX), Comparator.naturalOrder())
            .thenComparing(alert -> alert.minDaysRemaining().orElse(Integer.MAX_VALUE), Comparator.naturalOrder())
            .thenComparing(alert -> alert.stockKey().clientId())
            .thenComparing(alert -> alert.stockKey().productId())
            .thenComparing(alert -> alert.stockKey().troughId());

    private InAppAlertEvaluator() {}

    /**
     * Avalia se uma projeção gera aviso interno acionável (ponto de reposição atingido, estoque zerado,
     * inconsistência física ou pendência de dados).
     *
     * @param result resultado da projeção diária
     * @param reorderPolicy política configurável de entrega e folga do estoque
     * @return aviso interno quando aplicável, ou vazio quando dentro da margem segura
     */
    public static Optional<InAppAlert> evaluate(ProjectionResult result, ReorderPolicy reorderPolicy) {
        Preconditions.requireNonNull(result, "result");
        Preconditions.requireNonNull(reorderPolicy, "reorderPolicy");

        return switch (result.status()) {
            case EXCEEDS_HORIZON -> Optional.empty();
            case UNRESOLVED_INCONSISTENCY -> Optional.of(buildInconsistencyAlert(result, reorderPolicy));
            case NO_HERD_DECLARED ->
                Optional.of(buildDataPendingAlert(
                        result,
                        reorderPolicy,
                        "Sem projeção: rebanho não declarado",
                        "DP|NO_HERD|" + basisSignature(result.basis(), false)));
            case MISSING_CONSUMPTION_METRIC ->
                Optional.of(buildDataPendingAlert(
                        result,
                        reorderPolicy,
                        "Sem projeção: métrica de consumo não configurada/aceita",
                        "DP|NO_METRIC|" + basisSignature(result.basis(), true)));
            case PROJECTED -> evaluateProjected(result, reorderPolicy);
        };
    }

    /**
     * Ordena avisos internos por prioridade operacional, data recomendada de reposição, menor margem de dias e
     * desempate determinístico pela chave de estoque.
     *
     * @param alerts lista de avisos
     * @return lista imutável ordenada
     */
    public static List<InAppAlert> sortAlerts(List<InAppAlert> alerts) {
        List<InAppAlert> validAlerts = Preconditions.requireNonNull(alerts, "alerts");
        return validAlerts.stream()
                .peek(alert -> Preconditions.requireNonNull(alert, "alert"))
                .sorted(ALERT_ORDER)
                .toList();
    }

    private static Optional<InAppAlert> evaluateProjected(ProjectionResult result, ReorderPolicy reorderPolicy) {
        int minDays = result.minDaysRemaining()
                .orElseThrow(() -> new IllegalStateException("Projected result missing minDaysRemaining"));
        LocalDate earliest = result.earliestDepletionDate()
                .orElseThrow(() -> new IllegalStateException("Projected result missing earliestDepletionDate"));
        if (!reorderPolicy.isWithinReorderWindow(minDays)) {
            return Optional.empty();
        }
        LocalDate effectiveReorderDate = reorderPolicy.reorderDate(earliest);
        int d = reorderPolicy.deliveryLeadTimeDays();
        int b = reorderPolicy.safetyBufferDays();
        int total = reorderPolicy.triggerThresholdDays();

        InAppAlertCategory category;
        ReorderAlertLevel alertLevel;
        String headlinePtBr;
        String triggerBasisPtBr;
        String windowSuffix = " ≤ entrega ("
                + d
                + " d) + folga ("
                + b
                + " d) = "
                + total
                + " d. Data recomendada de reposição: "
                + effectiveReorderDate
                + ".";
        if (minDays == 0) {
            category = InAppAlertCategory.STOCK_DEPLETED;
            alertLevel = ReorderAlertLevel.DEPLETED;
            headlinePtBr = formatDepletedHeadline(result);
            triggerBasisPtBr = "Ponto de reposição excedido: " + formatTriggerDaysPart(result, 0) + windowSuffix;
        } else {
            category = InAppAlertCategory.REORDER_POINT_REACHED;
            alertLevel = ReorderAlertLevel.REORDER_NOW;
            headlinePtBr = result.formatDaysRemainingPtBr() + " — ponto de reposição atingido";
            triggerBasisPtBr = "Regra de reposição atingida: " + formatTriggerDaysPart(result, minDays) + windowSuffix;
        }

        String latestPart =
                result.latestDepletionDate().map(LocalDate::toString).orElse("OPEN");
        String mode = result.adLibitum() ? "ADLIB" : "CTRL";
        String basisPart = basisSignature(result.basis(), true);
        String fingerprint;
        if (category == InAppAlertCategory.STOCK_DEPLETED) {
            // Para saldo já esgotado hoje, ancora apenas em dados reais/política (não muda à 00:00 sem evento)
            String depletedBound =
                    result.maxDaysRemaining().filter(max -> max == 0).isPresent() ? "ZERO" : latestPart;
            fingerprint = "DEPLETED|" + mode + "|" + depletedBound + "|" + basisPart + "|" + d + "+" + b;
        } else {
            fingerprint = "REORDER|"
                    + mode
                    + "|"
                    + earliest
                    + "|"
                    + latestPart
                    + "|"
                    + effectiveReorderDate
                    + "|"
                    + checkPart(result.basis())
                    + "|"
                    + metricPart(result.basis())
                    + "|"
                    + d
                    + "+"
                    + b;
        }

        return Optional.of(new InAppAlert(
                result.stockKey(),
                category,
                alertLevel,
                result.status(),
                result.basis().asOfDate(),
                reorderPolicy,
                result.adLibitum(),
                result.minDaysRemaining(),
                result.maxDaysRemaining(),
                result.earliestDepletionDate(),
                result.latestDepletionDate(),
                Optional.of(effectiveReorderDate),
                result.basis(),
                headlinePtBr,
                triggerBasisPtBr,
                fingerprint));
    }

    private static String formatTriggerDaysPart(ProjectionResult result, int minDays) {
        String minLabel = minDays + (minDays == 1 ? " dia" : " dias");
        if (!result.adLibitum()) {
            return minLabel;
        }
        String rangeLabel = result.maxDaysRemaining()
                .map(max -> "faixa " + minDays + "–" + max + (max == 1 ? " dia" : " dias"))
                .orElse("a partir de " + minLabel);
        return "limite conservador de " + minLabel + " (" + rangeLabel + ")";
    }

    private static String formatDepletedHeadline(ProjectionResult result) {
        if (!result.adLibitum()) {
            return "Projeção: estoque zerado ou insuficiente para hoje (0 dias restantes)";
        }
        if (result.maxDaysRemaining().isPresent()) {
            int maxDays = result.maxDaysRemaining().get();
            return "Projeção: estoque zerado/insuficiente hoje (faixa entre 0 e "
                    + maxDays
                    + (maxDays == 1 ? " dia" : " dias")
                    + ")";
        }
        return "Projeção: estoque zerado/insuficiente hoje (a partir de 0 dias)";
    }

    private static InAppAlert buildInconsistencyAlert(ProjectionResult result, ReorderPolicy reorderPolicy) {
        Optional<CheckReconciliationResult> reconciliation = result.basis().lastReconciliation();
        String triggerBasis =
                reconciliation.map(CheckReconciliationResult::explanationPtBr).orElse(result.summaryNotePtBr());
        String basisPart = basisSignature(result.basis(), true);
        String fingerprint = reconciliation
                .map(rec -> "INC|"
                        + rec.checkDate()
                        + "|"
                        + rec.expectedMass().grams()
                        + "|"
                        + rec.countedMass().grams()
                        + "|"
                        + basisPart)
                .orElse("INC|NONE|" + basisPart);
        return new InAppAlert(
                result.stockKey(),
                InAppAlertCategory.UNRESOLVED_INCONSISTENCY,
                ReorderAlertLevel.ATTENTION_REQUIRED,
                result.status(),
                result.basis().asOfDate(),
                reorderPolicy,
                result.adLibitum(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                result.basis(),
                "Projeção suspensa: inconsistência física pendente de resolução",
                triggerBasis,
                fingerprint);
    }

    private static InAppAlert buildDataPendingAlert(
            ProjectionResult result, ReorderPolicy reorderPolicy, String headlinePtBr, String fingerprint) {
        return new InAppAlert(
                result.stockKey(),
                InAppAlertCategory.DATA_PENDING,
                ReorderAlertLevel.ATTENTION_REQUIRED,
                result.status(),
                result.basis().asOfDate(),
                reorderPolicy,
                result.adLibitum(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                result.basis(),
                headlinePtBr,
                result.summaryNotePtBr(),
                fingerprint);
    }

    private static String basisSignature(ProjectionBasis basis, boolean includeHeads) {
        long minGrams = basis.minStartingStock().grams();
        long maxGrams = basis.maxStartingStock().grams();
        String stockPart = minGrams == maxGrams ? Long.toString(minGrams) : minGrams + "-" + maxGrams;
        String base = stockPart + "|" + checkPart(basis) + "|" + metricPart(basis);
        return includeHeads ? basis.totalHeadCount() + "|" + base : base;
    }

    private static String checkPart(ProjectionBasis basis) {
        return basis.lastPhysicalCheckDate().map(LocalDate::toString).orElse("N");
    }

    private static String metricPart(ProjectionBasis basis) {
        if (basis.metricSource().isEmpty()) {
            return "N";
        }
        return "M" + basis.metricSource().get().precedence() + "v"
                + basis.metricVersion().orElse(0);
    }
}
