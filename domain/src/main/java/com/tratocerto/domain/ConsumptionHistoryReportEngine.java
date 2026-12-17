package com.tratocerto.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Motor puro de comparação histórica entre consumo projetado (métricas da loja/padrão), consumo declarado
 * (sobrescrita no cliente) e consumo real medido por conferência física (Fase 6 — §2 e §3).
 *
 * <p>Executa integração dia a dia com crescimento por GMD e transição águas × seca, preserva faixas {@code ad libitum}
 * sem número único, mantém massa exclusivamente em gramas inteiros ({@code long}) e nunca oculta inconsistências ou
 * lacunas de dados.
 */
public final class ConsumptionHistoryReportEngine {

    private static final Comparator<StockEvent> STOCK_CHRONOLOGICAL_ORDER = Comparator.comparing(StockEvent::eventDate)
            .thenComparingInt(ConsumptionHistoryReportEngine::sameDayPriority)
            .thenComparing(StockEvent::eventId);

    private static final Comparator<ConsumptionMetricProfile> METRIC_CHRONOLOGICAL_ORDER = Comparator.comparing(
                    ConsumptionMetricProfile::effectiveDate)
            .thenComparingInt(profile -> profile.source().precedence())
            .thenComparingInt(ConsumptionMetricProfile::version)
            .thenComparing(ConsumptionMetricProfile::profileId);

    private static final Comparator<ConsumptionHistoryReport> REPORT_ORDER = Comparator.comparingInt(
                    (ConsumptionHistoryReport report) -> report.status().priorityRank())
            .thenComparing(report -> report.lastPhysicalCheckDate().orElse(LocalDate.MIN), Comparator.reverseOrder())
            .thenComparing(report -> report.stockKey().clientId())
            .thenComparing(report -> report.stockKey().productId())
            .thenComparing(report -> report.stockKey().troughId());

    private ConsumptionHistoryReportEngine() {}

    /**
     * Gera o relatório histórico comparativo completo para {@code stockKey} até {@code asOfDate}.
     *
     * @param stockKey chave independente de cliente, produto e cocho
     * @param asOfDate data de corte no fuso {@link BusinessTime#ZONE_ID}
     * @param packagingUnit unidade comercial do produto para decomposição exata (ADR-008)
     * @param stockEvents histórico append-only de compras, entregas e conferências físicas
     * @param herdEvents histórico append-only de eventos de rebanho do produtor
     * @param metricProfiles histórico versionado de perfis de consumo (loja, cliente e medições)
     * @param seasonCalendar calendário sazonal águas/seca
     * @return relatório comparativo imutável e auditável
     */
    public static ConsumptionHistoryReport generate(
            StockKey stockKey,
            LocalDate asOfDate,
            PackagingUnit packagingUnit,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> metricProfiles,
            SeasonCalendar seasonCalendar) {
        Preconditions.requireNonNull(stockKey, "stockKey");
        Preconditions.requireNonNull(asOfDate, "asOfDate");
        Preconditions.requireNonNull(packagingUnit, "packagingUnit");
        Preconditions.requireNonNull(stockEvents, "stockEvents");
        Preconditions.requireNonNull(herdEvents, "herdEvents");
        Preconditions.requireNonNull(metricProfiles, "metricProfiles");
        Preconditions.requireNonNull(seasonCalendar, "seasonCalendar");

        validateUniqueStockEventIds(stockEvents);
        List<ConsumptionMetricProfile> orderedStoreMetrics = metricProfiles.stream()
                .peek(profile -> Preconditions.requireNonNull(profile, "metricProfile"))
                .filter(profile -> profile.source() == MetricSource.REFERENCE_DEFAULT_ACCEPTED
                        || profile.source() == MetricSource.SELLER_METRIC)
                .sorted(METRIC_CHRONOLOGICAL_ORDER)
                .toList();
        List<ConsumptionMetricProfile> orderedClientMetrics = metricProfiles.stream()
                .filter(profile -> profile.source() == MetricSource.CLIENT_OVERRIDE)
                .sorted(METRIC_CHRONOLOGICAL_ORDER)
                .toList();

        List<StockEvent> relevant = stockEvents.stream()
                .filter(event -> event.stockKey().equals(stockKey)
                        && !event.eventDate().isAfter(asOfDate)
                        && !(event instanceof StockEvent.PurchaseOrdered))
                .sorted(STOCK_CHRONOLOGICAL_ORDER)
                .toList();

        if (relevant.isEmpty()) {
            return buildEmptyReport(stockKey, asOfDate, packagingUnit);
        }

        List<ConsumptionComparisonPeriod> closedPeriods = new ArrayList<>();
        LocalDate firstEventDate = relevant.get(0).eventDate();
        LocalDate lastCheckDate = null;
        boolean hasUnresolvedInconsistency = false;

        LocalDate anchorDate = null;
        long anchorGrams = 0L;
        int periodIndex = 1;

        int cursor = 0;
        while (cursor < relevant.size()) {
            StockEvent event = relevant.get(cursor);
            LocalDate eventDate = event.eventDate();

            if (anchorDate == null) {
                anchorDate = eventDate;
                while (cursor < relevant.size()
                        && relevant.get(cursor).eventDate().equals(anchorDate)
                        && relevant.get(cursor) instanceof StockEvent.StockDelivered delivered) {
                    anchorGrams =
                            Math.addExact(anchorGrams, delivered.deliveredMass().grams());
                    cursor++;
                }
                if (cursor < relevant.size() && relevant.get(cursor).eventDate().equals(anchorDate)) {
                    StockEvent.PhysicalInventoryCheck check = (StockEvent.PhysicalInventoryCheck) relevant.get(cursor);
                    cursor++;
                    lastCheckDate = check.eventDate();
                    PeriodBuildOutcome outcome = buildClosedPeriod(
                            periodIndex++,
                            stockKey,
                            packagingUnit,
                            anchorDate,
                            anchorGrams,
                            0L,
                            check,
                            hasUnresolvedInconsistency,
                            herdEvents,
                            orderedStoreMetrics,
                            orderedClientMetrics,
                            seasonCalendar);
                    closedPeriods.add(outcome.period());
                    if (outcome.inconsistent()) {
                        hasUnresolvedInconsistency = true;
                    }
                    anchorGrams = outcome.nextAnchorGrams();
                }
                continue;
            }

            if (event instanceof StockEvent.StockDelivered) {
                cursor++;
                continue;
            }

            StockEvent.PhysicalInventoryCheck check = (StockEvent.PhysicalInventoryCheck) event;
            cursor++;
            lastCheckDate = check.eventDate();
            long deliveriesInPeriod = sumDeliveriesAfterAnchorUpToDate(relevant, anchorDate, check.eventDate());
            PeriodBuildOutcome outcome = buildClosedPeriod(
                    periodIndex++,
                    stockKey,
                    packagingUnit,
                    anchorDate,
                    anchorGrams,
                    deliveriesInPeriod,
                    check,
                    hasUnresolvedInconsistency,
                    herdEvents,
                    orderedStoreMetrics,
                    orderedClientMetrics,
                    seasonCalendar);
            closedPeriods.add(outcome.period());
            if (outcome.inconsistent()) {
                hasUnresolvedInconsistency = true;
            }
            anchorDate = check.eventDate();
            anchorGrams = outcome.nextAnchorGrams();
        }

        Optional<ConsumptionComparisonPeriod> openPeriod = Optional.empty();
        if (asOfDate.isAfter(anchorDate)) {
            long deliveriesInOpenPeriod = sumDeliveriesAfterAnchorUpToDate(relevant, anchorDate, asOfDate);
            openPeriod = Optional.of(buildOpenPeriod(
                    periodIndex,
                    stockKey,
                    packagingUnit,
                    anchorDate,
                    anchorGrams,
                    deliveriesInOpenPeriod,
                    asOfDate,
                    hasUnresolvedInconsistency,
                    herdEvents,
                    orderedStoreMetrics,
                    orderedClientMetrics,
                    seasonCalendar));
        }

        return finalizeReport(
                stockKey,
                asOfDate,
                packagingUnit,
                hasUnresolvedInconsistency,
                closedPeriods,
                openPeriod,
                Optional.of(firstEventDate),
                Optional.ofNullable(lastCheckDate));
    }

    /**
     * Ordena relatórios priorizando inconsistências pendentes, históricos com medição recente, projeções em aberto e
     * desempate determinístico por cliente, produto e cocho.
     *
     * @param reports lista de relatórios gerados
     * @return lista imutável ordenada
     */
    public static List<ConsumptionHistoryReport> sortForReport(List<ConsumptionHistoryReport> reports) {
        List<ConsumptionHistoryReport> valid = Preconditions.requireNonNull(reports, "reports");
        return valid.stream()
                .peek(report -> Preconditions.requireNonNull(report, "report"))
                .sorted(REPORT_ORDER)
                .toList();
    }

    private static PeriodBuildOutcome buildClosedPeriod(
            int periodIndex,
            StockKey stockKey,
            PackagingUnit packagingUnit,
            LocalDate startDate,
            long anchorGrams,
            long deliveriesInPeriodGrams,
            StockEvent.PhysicalInventoryCheck check,
            boolean priorInconsistency,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> storeMetrics,
            List<ConsumptionMetricProfile> clientMetrics,
            SeasonCalendar seasonCalendar) {
        LocalDate endDate = check.eventDate();
        long elapsedDays = ChronoUnit.DAYS.between(startDate, endDate);
        PeriodSimulation sim =
                simulateWindow(stockKey, startDate, endDate, herdEvents, storeMetrics, clientMetrics, seasonCalendar);

        long availableGrams = Math.addExact(anchorGrams, deliveriesInPeriodGrams);
        long countedGrams = check.countedMass().grams();
        Mass anchorMass = Mass.ofGrams(anchorGrams);
        Mass deliveriesMass = Mass.ofGrams(deliveriesInPeriodGrams);
        Mass availableMass = Mass.ofGrams(availableGrams);

        if (priorInconsistency) {
            MetricPillarConsumption storePillar =
                    toMetricPillar(sim.storeAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, true);
            MetricPillarConsumption clientPillar =
                    toMetricPillar(sim.clientAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, false);
            String explanation =
                    "Medição suspensa: existe inconsistência física anterior não resolvida nesta linha do tempo.";
            MeasuredConsumption measured = new MeasuredConsumption(
                    PillarAvailability.INCONSISTENT,
                    anchorMass,
                    deliveriesMass,
                    availableMass,
                    Optional.of(check.countedMass()),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(check.author()),
                    explanation);
            ConsumptionComparisonPeriod period = new ConsumptionComparisonPeriod(
                    periodIndex,
                    false,
                    startDate,
                    endDate,
                    elapsedDays,
                    sim.activeHerdDays(),
                    sim.headDays(),
                    ComparisonPeriodStatus.SUSPENDED_BY_PRIOR_INCONSISTENCY,
                    storePillar,
                    clientPillar,
                    measured,
                    Optional.empty(),
                    Optional.empty());
            return new PeriodBuildOutcome(period, true, availableGrams);
        }

        if (countedGrams > availableGrams) {
            MetricPillarConsumption storePillar =
                    toMetricPillar(sim.storeAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, true);
            MetricPillarConsumption clientPillar =
                    toMetricPillar(sim.clientAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, false);
            long surplus = countedGrams - availableGrams;
            String explanation = "Conferência em "
                    + endDate
                    + " apontou "
                    + FormattedStock.formatGramsAsKg(countedGrams)
                    + ", acima do disponível de "
                    + FormattedStock.formatGramsAsKg(availableGrams)
                    + " (excedente de "
                    + FormattedStock.formatGramsAsKg(surplus)
                    + " sem entrega registrada).";
            MeasuredConsumption measured = new MeasuredConsumption(
                    PillarAvailability.INCONSISTENT,
                    anchorMass,
                    deliveriesMass,
                    availableMass,
                    Optional.of(check.countedMass()),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(check.author()),
                    explanation);
            ConsumptionComparisonPeriod period = new ConsumptionComparisonPeriod(
                    periodIndex,
                    false,
                    startDate,
                    endDate,
                    elapsedDays,
                    sim.activeHerdDays(),
                    sim.headDays(),
                    ComparisonPeriodStatus.INCONSISTENT_STOCK_INCREASE,
                    storePillar,
                    clientPillar,
                    measured,
                    Optional.empty(),
                    Optional.empty());
            return new PeriodBuildOutcome(period, true, availableGrams);
        }

        if (elapsedDays == 0L) {
            MetricPillarConsumption storePillar =
                    buildNoWindowPillar(PillarAvailability.NO_HERD_IN_PERIOD, "Conferência no mesmo dia da âncora.");
            MetricPillarConsumption clientPillar =
                    buildNoWindowPillar(PillarAvailability.NO_HERD_IN_PERIOD, "Conferência no mesmo dia da âncora.");
            MeasuredConsumption measured = new MeasuredConsumption(
                    PillarAvailability.NO_HERD_IN_PERIOD,
                    anchorMass,
                    deliveriesMass,
                    availableMass,
                    Optional.of(check.countedMass()),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(check.author()),
                    "Conferência registrada na mesma data da âncora ("
                            + endDate
                            + "), sem janela decorrida para medição de consumo.");
            ConsumptionComparisonPeriod period = new ConsumptionComparisonPeriod(
                    periodIndex,
                    false,
                    startDate,
                    endDate,
                    0L,
                    0L,
                    0L,
                    ComparisonPeriodStatus.ZERO_ELAPSED_DAYS,
                    storePillar,
                    clientPillar,
                    measured,
                    Optional.empty(),
                    Optional.empty());
            return new PeriodBuildOutcome(period, false, countedGrams);
        }

        if (sim.headDays() == 0L) {
            MetricPillarConsumption storePillar = buildNoWindowPillar(
                    PillarAvailability.NO_HERD_IN_PERIOD,
                    "Sem rebanho ativo declarado entre " + startDate + " e " + endDate + ".");
            MetricPillarConsumption clientPillar = buildNoWindowPillar(
                    PillarAvailability.NO_HERD_IN_PERIOD,
                    "Sem rebanho ativo declarado entre " + startDate + " e " + endDate + ".");
            MeasuredConsumption measured = new MeasuredConsumption(
                    PillarAvailability.NO_HERD_IN_PERIOD,
                    anchorMass,
                    deliveriesMass,
                    availableMass,
                    Optional.of(check.countedMass()),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(check.author()),
                    "Conferência em "
                            + endDate
                            + " sem cabeças ativas declaradas no período; saldo ajustado para "
                            + FormattedStock.from(check.countedMass(), packagingUnit)
                                    .formatPtBr()
                            + ".");
            ConsumptionComparisonPeriod period = new ConsumptionComparisonPeriod(
                    periodIndex,
                    false,
                    startDate,
                    endDate,
                    elapsedDays,
                    0L,
                    0L,
                    ComparisonPeriodStatus.NO_HERD_IN_PERIOD,
                    storePillar,
                    clientPillar,
                    measured,
                    Optional.empty(),
                    Optional.empty());
            return new PeriodBuildOutcome(period, false, countedGrams);
        }

        MetricPillarConsumption storePillar =
                toMetricPillar(sim.storeAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, true);
        MetricPillarConsumption clientPillar =
                toMetricPillar(sim.clientAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, false);

        if (countedGrams == availableGrams) {
            String explanation = "Conferência em "
                    + endDate
                    + " igual ao disponível no período ("
                    + FormattedStock.formatGramsAsKg(availableGrams)
                    + ") com "
                    + sim.headDays()
                    + " cabeça-dias. Consumo zerado inconsistente; verifique eventos.";
            MeasuredConsumption measured = new MeasuredConsumption(
                    PillarAvailability.INCONSISTENT,
                    anchorMass,
                    deliveriesMass,
                    availableMass,
                    Optional.of(check.countedMass()),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(check.author()),
                    explanation);
            ConsumptionComparisonPeriod period = new ConsumptionComparisonPeriod(
                    periodIndex,
                    false,
                    startDate,
                    endDate,
                    elapsedDays,
                    sim.activeHerdDays(),
                    sim.headDays(),
                    ComparisonPeriodStatus.INCONSISTENT_ZERO_CONSUMPTION,
                    storePillar,
                    clientPillar,
                    measured,
                    Optional.empty(),
                    Optional.empty());
            return new PeriodBuildOutcome(period, true, availableGrams);
        }

        long consumedGrams = availableGrams - countedGrams;
        Mass consumedMass = Mass.ofGrams(consumedGrams);
        FormattedStock formattedConsumed = FormattedStock.from(consumedMass, packagingUnit);
        long measuredAvgPerHead = roundedDivide(consumedGrams, sim.headDays());
        String explanation = "Consumo real medido de "
                + formattedConsumed.formatPtBr()
                + " ("
                + MetricPillarConsumption.formatGramsPerHead(measuredAvgPerHead)
                + "/cab/dia em "
                + sim.headDays()
                + " cabeça-dias).";
        MeasuredConsumption measured = new MeasuredConsumption(
                PillarAvailability.AVAILABLE,
                anchorMass,
                deliveriesMass,
                availableMass,
                Optional.of(check.countedMass()),
                Optional.of(consumedMass),
                Optional.of(formattedConsumed),
                Optional.of(measuredAvgPerHead),
                Optional.of(check.author()),
                explanation);

        Optional<ConsumptionVariance> vsStore = computeVarianceIfAvailable(consumedGrams, storePillar);
        Optional<ConsumptionVariance> vsClient = computeVarianceIfAvailable(consumedGrams, clientPillar);

        ConsumptionComparisonPeriod period = new ConsumptionComparisonPeriod(
                periodIndex,
                false,
                startDate,
                endDate,
                elapsedDays,
                sim.activeHerdDays(),
                sim.headDays(),
                ComparisonPeriodStatus.MEASURED,
                storePillar,
                clientPillar,
                measured,
                vsStore,
                vsClient);
        return new PeriodBuildOutcome(period, false, countedGrams);
    }

    private static ConsumptionComparisonPeriod buildOpenPeriod(
            int periodIndex,
            StockKey stockKey,
            PackagingUnit packagingUnit,
            LocalDate startDate,
            long anchorGrams,
            long deliveriesInPeriodGrams,
            LocalDate asOfDate,
            boolean hasUnresolvedInconsistency,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> storeMetrics,
            List<ConsumptionMetricProfile> clientMetrics,
            SeasonCalendar seasonCalendar) {
        long elapsedDays = ChronoUnit.DAYS.between(startDate, asOfDate);
        PeriodSimulation sim =
                simulateWindow(stockKey, startDate, asOfDate, herdEvents, storeMetrics, clientMetrics, seasonCalendar);

        Mass anchorMass = Mass.ofGrams(anchorGrams);
        Mass deliveriesMass = Mass.ofGrams(deliveriesInPeriodGrams);
        Mass availableMass = Mass.ofGrams(Math.addExact(anchorGrams, deliveriesInPeriodGrams));

        MetricPillarConsumption storePillar =
                toMetricPillar(sim.storeAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, true);
        MetricPillarConsumption clientPillar =
                toMetricPillar(sim.clientAccumulator(), sim.activeHerdDays(), sim.headDays(), packagingUnit, false);

        ComparisonPeriodStatus status = sim.headDays() == 0L
                ? ComparisonPeriodStatus.NO_HERD_IN_PERIOD
                : ComparisonPeriodStatus.OPEN_AWAITING_CHECK;

        PillarAvailability measuredAvailability = hasUnresolvedInconsistency
                ? PillarAvailability.INCONSISTENT
                : PillarAvailability.AWAITING_PHYSICAL_CHECK;
        String measuredExplanation = hasUnresolvedInconsistency
                ? "Período em aberto suspenso até resolução da inconsistência física pendente."
                : "Período ainda em aberto até "
                        + asOfDate
                        + "; consumo real será medido na próxima conferência física.";
        MeasuredConsumption measured = new MeasuredConsumption(
                measuredAvailability,
                anchorMass,
                deliveriesMass,
                availableMass,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                measuredExplanation);

        return new ConsumptionComparisonPeriod(
                periodIndex,
                true,
                startDate,
                asOfDate,
                elapsedDays,
                sim.activeHerdDays(),
                sim.headDays(),
                status,
                storePillar,
                clientPillar,
                measured,
                Optional.empty(),
                Optional.empty());
    }

    private static PeriodSimulation simulateWindow(
            StockKey stockKey,
            LocalDate startInclusive,
            LocalDate endExclusive,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> storeMetrics,
            List<ConsumptionMetricProfile> clientMetrics,
            SeasonCalendar seasonCalendar) {
        long activeHerdDays = 0L;
        long headDays = 0L;
        PillarAccumulator storeAcc = new PillarAccumulator();
        PillarAccumulator clientAcc = new PillarAccumulator();

        for (LocalDate day = startInclusive; day.isBefore(endExclusive); day = day.plusDays(1L)) {
            List<LotState> activeLots = HerdTimeline.activeLotsForStockOn(stockKey, day, herdEvents);
            if (activeLots.isEmpty()) {
                continue;
            }
            activeHerdDays = Math.incrementExact(activeHerdDays);
            long dayHeads = 0L;
            for (LotState lot : activeLots) {
                dayHeads = Math.addExact(dayHeads, lot.headCount());
            }
            headDays = Math.addExact(headDays, dayHeads);
            Season season = seasonCalendar.seasonOn(day);

            ConsumptionMetricProfile storeProfile = resolveLatestMetricOn(day, storeMetrics);
            accumulateDay(storeAcc, storeProfile, activeLots, day, season);

            ConsumptionMetricProfile clientProfile = resolveLatestMetricOn(day, clientMetrics);
            accumulateDay(clientAcc, clientProfile, activeLots, day, season);
        }

        return new PeriodSimulation(activeHerdDays, headDays, storeAcc, clientAcc);
    }

    private static void accumulateDay(
            PillarAccumulator acc,
            ConsumptionMetricProfile profile,
            List<LotState> activeLots,
            LocalDate day,
            Season season) {
        if (profile == null) {
            acc.missingActiveDays++;
            return;
        }
        acc.coveredActiveDays++;
        acc.recordProfile(profile);
        for (LotState lot : activeLots) {
            Mass weightOnDay = lot.weightOn(day);
            DailyIntakeRange range = profile.dailyIntakeFor(weightOnDay, season);
            long heads = lot.headCount();
            acc.minGrams = Math.addExact(
                    acc.minGrams, Math.multiplyExact(range.minPerHead().grams(), heads));
            acc.maxGrams = Math.addExact(
                    acc.maxGrams, Math.multiplyExact(range.maxPerHead().grams(), heads));
        }
    }

    private static MetricPillarConsumption toMetricPillar(
            PillarAccumulator acc, long totalActiveDays, long headDays, PackagingUnit unit, boolean isStorePillar) {
        if (headDays == 0L) {
            return buildNoWindowPillar(
                    PillarAvailability.NO_HERD_IN_PERIOD, "Sem rebanho ativo declarado neste período.");
        }
        if (acc.coveredActiveDays == 0L) {
            PillarAvailability unavailable =
                    isStorePillar ? PillarAvailability.NOT_CONFIGURED : PillarAvailability.NOT_DECLARED;
            String note = isStorePillar
                    ? "Nenhuma métrica da loja ou padrão de referência aceito vigente no período."
                    : "Nenhuma sobrescrita/declaração específica do cliente vigente no período.";
            return buildNoWindowPillar(unavailable, note);
        }
        if (acc.mixedMatterBasis) {
            ConsumptionMetricProfile last = acc.lastProfile;
            String note = "Regra alternou entre Matéria natural e Matéria seca no período ("
                    + acc.coveredActiveDays
                    + "/"
                    + totalActiveDays
                    + " dia(s) cobertos); totais incompatíveis omitidos.";
            return new MetricPillarConsumption(
                    PillarAvailability.MIXED_MATTER_BASIS,
                    acc.anyAdLibitum,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(last.profileId()),
                    Optional.of(last.source()),
                    Optional.of(last.author()),
                    Optional.of(last.matterBasis()),
                    Optional.of(last.version()),
                    Optional.of(last.ruleDescription()),
                    acc.multipleVersions,
                    acc.coveredActiveDays,
                    totalActiveDays,
                    note);
        }
        if (acc.missingActiveDays > 0L) {
            ConsumptionMetricProfile last = acc.lastProfile;
            String note = "Métrica cobriu apenas "
                    + acc.coveredActiveDays
                    + " de "
                    + totalActiveDays
                    + " dia(s) com rebanho ativo; comparação direta omitida para não fabricar número.";
            return new MetricPillarConsumption(
                    PillarAvailability.PARTIAL_COVERAGE,
                    acc.anyAdLibitum,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(last.profileId()),
                    Optional.of(last.source()),
                    Optional.of(last.author()),
                    Optional.of(last.matterBasis()),
                    Optional.of(last.version()),
                    Optional.of(last.ruleDescription()),
                    acc.multipleVersions,
                    acc.coveredActiveDays,
                    totalActiveDays,
                    note);
        }

        ConsumptionMetricProfile last = acc.lastProfile;
        Mass minMass = Mass.ofGrams(acc.minGrams);
        Mass maxMass = Mass.ofGrams(acc.maxGrams);
        long minAvg = roundedDivide(acc.minGrams, headDays);
        long maxAvg = roundedDivide(acc.maxGrams, headDays);
        boolean isRange = acc.anyAdLibitum || acc.minGrams != acc.maxGrams;
        return new MetricPillarConsumption(
                PillarAvailability.AVAILABLE,
                isRange,
                Optional.of(minMass),
                Optional.of(maxMass),
                Optional.of(FormattedStock.from(minMass, unit)),
                Optional.of(FormattedStock.from(maxMass, unit)),
                Optional.of(minAvg),
                Optional.of(maxAvg),
                Optional.of(last.profileId()),
                Optional.of(last.source()),
                Optional.of(last.author()),
                Optional.of(last.matterBasis()),
                Optional.of(last.version()),
                Optional.of(last.ruleDescription()),
                acc.multipleVersions,
                acc.coveredActiveDays,
                totalActiveDays,
                "Cobertura completa de " + totalActiveDays + " dia(s) com rebanho ativo.");
    }

    private static MetricPillarConsumption buildNoWindowPillar(PillarAvailability availability, String note) {
        return new MetricPillarConsumption(
                availability,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                false,
                0L,
                0L,
                note);
    }

    private static Optional<ConsumptionVariance> computeVarianceIfAvailable(
            long measuredGrams, MetricPillarConsumption pillar) {
        if (pillar.availability() != PillarAvailability.AVAILABLE) {
            return Optional.empty();
        }
        return Optional.of(ConsumptionVariance.between(
                measuredGrams,
                pillar.minTotalMass().orElseThrow().grams(),
                pillar.maxTotalMass().orElseThrow().grams(),
                pillar.adLibitum()));
    }

    private static ConsumptionHistoryReport finalizeReport(
            StockKey stockKey,
            LocalDate asOfDate,
            PackagingUnit packagingUnit,
            boolean hasUnresolvedInconsistency,
            List<ConsumptionComparisonPeriod> closedPeriods,
            Optional<ConsumptionComparisonPeriod> openPeriod,
            Optional<LocalDate> firstStockEventDate,
            Optional<LocalDate> lastPhysicalCheckDate) {
        int measuredCount = 0;
        int inconsistentCount = 0;
        int incompleteCount = 0;
        long totalMeasuredGrams = 0L;
        long totalMeasuredHeadDays = 0L;

        for (ConsumptionComparisonPeriod period : closedPeriods) {
            if (period.status() == ComparisonPeriodStatus.MEASURED) {
                measuredCount++;
                totalMeasuredGrams = Math.addExact(
                        totalMeasuredGrams,
                        period.measured().consumedMass().orElseThrow().grams());
                totalMeasuredHeadDays = Math.addExact(totalMeasuredHeadDays, period.headDays());
            } else if (period.status().isInconsistent()) {
                inconsistentCount++;
            } else {
                incompleteCount++;
            }
        }

        boolean hasMeasured = measuredCount > 0;
        Optional<Mass> totalMeasuredMass =
                hasMeasured ? Optional.of(Mass.ofGrams(totalMeasuredGrams)) : Optional.empty();
        Optional<FormattedStock> formattedTotalMeasured =
                totalMeasuredMass.map(mass -> FormattedStock.from(mass, packagingUnit));
        Optional<Long> overallAvg =
                hasMeasured ? Optional.of(roundedDivide(totalMeasuredGrams, totalMeasuredHeadDays)) : Optional.empty();

        PillarAggregateComparison storeAggregate = buildPillarAggregate(
                closedPeriods, measuredCount, hasUnresolvedInconsistency, openPeriod, packagingUnit, true);
        PillarAggregateComparison clientAggregate = buildPillarAggregate(
                closedPeriods, measuredCount, hasUnresolvedInconsistency, openPeriod, packagingUnit, false);

        ConsumptionReportStatus reportStatus;
        if (hasUnresolvedInconsistency) {
            reportStatus = ConsumptionReportStatus.UNRESOLVED_INCONSISTENCY;
        } else if (hasMeasured) {
            reportStatus = ConsumptionReportStatus.COMPLETE_MEASURED_HISTORY;
        } else if (openPeriod.isPresent() || !closedPeriods.isEmpty()) {
            reportStatus = ConsumptionReportStatus.OPEN_PROJECTION_ONLY;
        } else {
            reportStatus = ConsumptionReportStatus.INSUFFICIENT_DATA;
        }

        String summary = buildSummaryNote(
                reportStatus, measuredCount, inconsistentCount, openPeriod, storeAggregate, clientAggregate);

        return new ConsumptionHistoryReport(
                stockKey,
                asOfDate,
                packagingUnit,
                reportStatus,
                hasUnresolvedInconsistency,
                measuredCount,
                inconsistentCount,
                incompleteCount,
                totalMeasuredHeadDays,
                totalMeasuredMass,
                formattedTotalMeasured,
                overallAvg,
                storeAggregate,
                clientAggregate,
                closedPeriods,
                openPeriod,
                firstStockEventDate,
                lastPhysicalCheckDate,
                summary);
    }

    private static PillarAggregateComparison buildPillarAggregate(
            List<ConsumptionComparisonPeriod> closedPeriods,
            int totalMeasuredPeriods,
            boolean hasUnresolvedInconsistency,
            Optional<ConsumptionComparisonPeriod> openPeriod,
            PackagingUnit packagingUnit,
            boolean isStorePillar) {
        if (totalMeasuredPeriods == 0) {
            PillarAvailability availability;
            String note;
            if (hasUnresolvedInconsistency) {
                availability = PillarAvailability.INCONSISTENT;
                note = "Agregado suspenso até resolução da inconsistência física pendente.";
            } else if (openPeriod.isPresent()) {
                availability = PillarAvailability.AWAITING_PHYSICAL_CHECK;
                note = "Sem conferência física com consumo medido ainda; acompanhe a projeção do período em aberto.";
            } else {
                availability = isStorePillar ? PillarAvailability.NOT_CONFIGURED : PillarAvailability.NOT_DECLARED;
                note = isStorePillar
                        ? "Sem períodos medidos com métrica da loja vigente."
                        : "Sem períodos medidos com sobrescrita do cliente vigente.";
            }
            return emptyAggregate(availability, totalMeasuredPeriods, note);
        }

        int comparableCount = 0;
        boolean anyAdLibitum = false;
        boolean anyPartial = false;
        boolean anyMixedBasis = false;
        boolean multipleVersions = false;
        long comparableHeadDays = 0L;
        long minProjectedGrams = 0L;
        long maxProjectedGrams = 0L;
        long comparableMeasuredGrams = 0L;
        String firstProfileId = null;
        MetricSource latestSource = null;
        Integer latestVersion = null;
        MatterBasis firstMatterBasis = null;
        MatterBasis latestMatterBasis = null;

        for (ConsumptionComparisonPeriod period : closedPeriods) {
            if (period.status() != ComparisonPeriodStatus.MEASURED) {
                continue;
            }
            MetricPillarConsumption pillar = isStorePillar ? period.storeProjected() : period.clientDeclared();
            if (pillar.availability() == PillarAvailability.PARTIAL_COVERAGE) {
                anyPartial = true;
            } else if (pillar.availability() == PillarAvailability.MIXED_MATTER_BASIS) {
                anyMixedBasis = true;
            }
            if (pillar.availability() != PillarAvailability.AVAILABLE) {
                continue;
            }
            comparableCount++;
            anyAdLibitum = anyAdLibitum || pillar.adLibitum();
            comparableHeadDays = Math.addExact(comparableHeadDays, period.headDays());
            minProjectedGrams = Math.addExact(
                    minProjectedGrams, pillar.minTotalMass().orElseThrow().grams());
            maxProjectedGrams = Math.addExact(
                    maxProjectedGrams, pillar.maxTotalMass().orElseThrow().grams());
            comparableMeasuredGrams = Math.addExact(
                    comparableMeasuredGrams,
                    period.measured().consumedMass().orElseThrow().grams());
            String profileId = pillar.appliedProfileId().orElseThrow();
            MetricSource source = pillar.appliedMetricSource().orElseThrow();
            int version = pillar.appliedMetricVersion().orElseThrow();
            MatterBasis basis = pillar.appliedMatterBasis().orElseThrow();
            if (firstMatterBasis == null) {
                firstMatterBasis = basis;
                firstProfileId = profileId;
            } else {
                if (firstMatterBasis != basis) {
                    anyMixedBasis = true;
                }
                if (!firstProfileId.equals(profileId) || latestSource != source || latestVersion != version) {
                    multipleVersions = true;
                }
            }
            if (pillar.multipleVersionsInPeriod()) {
                multipleVersions = true;
            }
            latestSource = source;
            latestVersion = version;
            latestMatterBasis = basis;
        }

        if (anyMixedBasis) {
            return emptyAggregate(
                    PillarAvailability.MIXED_MATTER_BASIS,
                    totalMeasuredPeriods,
                    "Períodos medidos alternaram entre Matéria natural e Matéria seca; totais incompatíveis omitidos.");
        }

        if (comparableCount == 0) {
            PillarAvailability availability = anyPartial
                    ? PillarAvailability.PARTIAL_COVERAGE
                    : (isStorePillar ? PillarAvailability.NOT_CONFIGURED : PillarAvailability.NOT_DECLARED);
            String note = anyPartial
                    ? "Cobertura parcial nos períodos medidos; sem janela completa para comparação direta."
                    : (isStorePillar
                            ? "Nenhuma métrica da loja ou padrão aceito cobriu integralmente os períodos medidos."
                            : "Nenhuma sobrescrita declarada no cliente cobriu integralmente os períodos medidos.");
            return emptyAggregate(availability, totalMeasuredPeriods, note);
        }

        Mass minMass = Mass.ofGrams(minProjectedGrams);
        Mass maxMass = Mass.ofGrams(maxProjectedGrams);
        Mass measuredMass = Mass.ofGrams(comparableMeasuredGrams);
        long minAvg = roundedDivide(minProjectedGrams, comparableHeadDays);
        long maxAvg = roundedDivide(maxProjectedGrams, comparableHeadDays);
        long measuredAvg = roundedDivide(comparableMeasuredGrams, comparableHeadDays);
        ConsumptionVariance variance = ConsumptionVariance.between(
                comparableMeasuredGrams, minProjectedGrams, maxProjectedGrams, anyAdLibitum);

        PillarAvailability availability = comparableCount == totalMeasuredPeriods
                ? PillarAvailability.AVAILABLE
                : PillarAvailability.PARTIAL_COVERAGE;
        String note = comparableCount == totalMeasuredPeriods
                ? "Comparável em todos os " + totalMeasuredPeriods + " período(s) medido(s)."
                : "Comparável em "
                        + comparableCount
                        + " de "
                        + totalMeasuredPeriods
                        + " período(s) medido(s) (soma medida restrita aos mesmos períodos).";

        return new PillarAggregateComparison(
                availability,
                comparableCount,
                totalMeasuredPeriods,
                anyAdLibitum,
                multipleVersions,
                comparableHeadDays,
                Optional.of(minMass),
                Optional.of(maxMass),
                Optional.of(FormattedStock.from(minMass, packagingUnit)),
                Optional.of(FormattedStock.from(maxMass, packagingUnit)),
                Optional.of(measuredMass),
                Optional.of(FormattedStock.from(measuredMass, packagingUnit)),
                Optional.of(minAvg),
                Optional.of(maxAvg),
                Optional.of(measuredAvg),
                Optional.of(variance),
                Optional.ofNullable(latestSource),
                Optional.ofNullable(latestVersion),
                Optional.ofNullable(latestMatterBasis),
                note);
    }

    private static PillarAggregateComparison emptyAggregate(
            PillarAvailability availability, int totalMeasuredPeriods, String note) {
        return new PillarAggregateComparison(
                availability,
                0,
                totalMeasuredPeriods,
                false,
                false,
                0L,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                note);
    }

    private static ConsumptionHistoryReport buildEmptyReport(
            StockKey stockKey, LocalDate asOfDate, PackagingUnit packagingUnit) {
        PillarAggregateComparison emptyStore = emptyAggregate(
                PillarAvailability.NOT_CONFIGURED,
                0,
                "Sem entregas físicas ou conferências registradas até " + asOfDate + ".");
        PillarAggregateComparison emptyClient = emptyAggregate(
                PillarAvailability.NOT_DECLARED,
                0,
                "Sem entregas físicas ou conferências registradas até " + asOfDate + ".");
        return new ConsumptionHistoryReport(
                stockKey,
                asOfDate,
                packagingUnit,
                ConsumptionReportStatus.INSUFFICIENT_DATA,
                false,
                0,
                0,
                0,
                0L,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                emptyStore,
                emptyClient,
                List.of(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                "Dados insuficientes: nenhuma entrega física ou conferência registrada até "
                        + asOfDate
                        + " (compras pendentes não iniciam estoque).");
    }

    private static String buildSummaryNote(
            ConsumptionReportStatus status,
            int measuredCount,
            int inconsistentCount,
            Optional<ConsumptionComparisonPeriod> openPeriod,
            PillarAggregateComparison storeAggregate,
            PillarAggregateComparison clientAggregate) {
        if (status == ConsumptionReportStatus.UNRESOLVED_INCONSISTENCY) {
            return "Atenção: "
                    + inconsistentCount
                    + " período(s) com inconsistência física exigindo revisão; "
                    + measuredCount
                    + " período(s) medido(s) válido(s).";
        }
        if (status == ConsumptionReportStatus.COMPLETE_MEASURED_HISTORY) {
            String storePart = storeAggregate.variance().isPresent()
                    ? "Loja: " + storeAggregate.variance().get().summaryPtBr()
                    : "Loja: " + storeAggregate.availability().labelPtBr();
            String clientPart = clientAggregate.variance().isPresent()
                    ? "Cliente: " + clientAggregate.variance().get().summaryPtBr()
                    : "Cliente: " + clientAggregate.availability().labelPtBr();
            return measuredCount + " período(s) medido(s). " + storePart + " | " + clientPart + ".";
        }
        if (openPeriod.isPresent()) {
            ConsumptionComparisonPeriod open = openPeriod.get();
            return "Sem conferência física com consumo medido ainda; período em aberto desde "
                    + open.startDate()
                    + " ("
                    + open.elapsedDays()
                    + " dia(s)).";
        }
        return "Histórico sem janela de consumo medido até a data de corte.";
    }

    private static long sumDeliveriesAfterAnchorUpToDate(
            List<StockEvent> relevant, LocalDate anchorDate, LocalDate endInclusive) {
        long sum = 0L;
        for (StockEvent event : relevant) {
            if (event instanceof StockEvent.StockDelivered delivered
                    && delivered.eventDate().isAfter(anchorDate)
                    && !delivered.eventDate().isAfter(endInclusive)) {
                sum = Math.addExact(sum, delivered.deliveredMass().grams());
            }
        }
        return sum;
    }

    private static ConsumptionMetricProfile resolveLatestMetricOn(
            LocalDate date, List<ConsumptionMetricProfile> orderedMetrics) {
        ConsumptionMetricProfile active = null;
        for (ConsumptionMetricProfile profile : orderedMetrics) {
            if (!profile.effectiveDate().isAfter(date)) {
                active = profile;
            }
        }
        return active;
    }

    private static void validateUniqueStockEventIds(List<StockEvent> stockEvents) {
        Set<String> seenIds = new HashSet<>();
        for (StockEvent event : stockEvents) {
            Preconditions.requireNonNull(event, "stockEvent");
            if (!seenIds.add(event.eventId())) {
                throw new IllegalArgumentException("duplicate stock eventId: " + event.eventId());
            }
        }
    }

    private static int sameDayPriority(StockEvent event) {
        return switch (event) {
            case StockEvent.PurchaseOrdered ignored -> 0;
            case StockEvent.StockDelivered ignored -> 1;
            case StockEvent.PhysicalInventoryCheck ignored -> 2;
        };
    }

    private static long roundedDivide(long numerator, long denominator) {
        return Math.addExact(numerator, denominator / 2L) / denominator;
    }

    private static final class PillarAccumulator {
        private long minGrams;
        private long maxGrams;
        private long coveredActiveDays;
        private long missingActiveDays;
        private boolean anyAdLibitum;
        private boolean multipleVersions;
        private boolean mixedMatterBasis;
        private MatterBasis firstMatterBasis;
        private ConsumptionMetricProfile lastProfile;

        private void recordProfile(ConsumptionMetricProfile profile) {
            if (firstMatterBasis == null) {
                firstMatterBasis = profile.matterBasis();
            } else if (firstMatterBasis != profile.matterBasis()) {
                mixedMatterBasis = true;
            }
            if (lastProfile != null
                    && (!lastProfile.profileId().equals(profile.profileId())
                            || lastProfile.version() != profile.version())) {
                multipleVersions = true;
            }
            lastProfile = profile;
            if (profile.adLibitum()) {
                anyAdLibitum = true;
            }
        }
    }

    private record PeriodSimulation(
            long activeHerdDays,
            long headDays,
            PillarAccumulator storeAccumulator,
            PillarAccumulator clientAccumulator) {}

    private record PeriodBuildOutcome(ConsumptionComparisonPeriod period, boolean inconsistent, long nextAnchorGrams) {}
}
