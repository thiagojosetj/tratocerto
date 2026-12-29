package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Motor puro de projeção dia a dia da duração de estoque de suplemento/ração (§2 e §3).
 *
 * <p>Implementa integração diária desde a primeira entrega/conferência até {@code asOfDate} e ao longo do horizonte
 * futuro (nunca {@code estoque / consumo_inicial}), faixas mín–máx para consumo livre, transição águas × seca,
 * distinção compra vs entrega, precedência temporal de métricas (ADR-006), conferência física vencendo projeção e
 * exposição explícita de inconsistências e lacunas de dados.
 */
public final class StockProjectionEngine {

    private static final Comparator<StockEvent> STOCK_CHRONOLOGICAL_ORDER = Comparator.comparing(StockEvent::eventDate)
            .thenComparingInt(StockProjectionEngine::sameDayPriority)
            .thenComparing(StockEvent::eventId);

    private static final Comparator<ConsumptionMetricProfile> METRIC_CHRONOLOGICAL_ORDER = Comparator.comparing(
                    ConsumptionMetricProfile::effectiveDate)
            .thenComparingInt(profile -> profile.source().precedence())
            .thenComparingInt(ConsumptionMetricProfile::version)
            .thenComparing(ConsumptionMetricProfile::profileId);

    private StockProjectionEngine() {}

    /**
     * Sobrecarga de conveniência para projeção com no máximo um perfil de métrica vigente.
     */
    public static ProjectionResult project(
            StockKey stockKey,
            LocalDate asOfDate,
            PackagingUnit packagingUnit,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            ConsumptionMetricProfile metricProfile,
            SeasonCalendar seasonCalendar,
            ReorderPolicy reorderPolicy,
            int maxHorizonDays) {
        List<ConsumptionMetricProfile> profiles = metricProfile == null ? List.of() : List.of(metricProfile);
        return project(
                stockKey,
                asOfDate,
                packagingUnit,
                stockEvents,
                herdEvents,
                profiles,
                seasonCalendar,
                reorderPolicy,
                maxHorizonDays);
    }

    /**
     * Projeta a duração do estoque {@code stockKey} na data de corte {@code asOfDate}, descontando consumo ocorrido
     * desde as entregas/conferências anteriores e simulando dia a dia o horizonte futuro.
     *
     * @param stockKey chave independente de cliente, produto e cocho
     * @param asOfDate data de referência no fuso {@link BusinessTime#ZONE_ID}
     * @param packagingUnit unidade comercial de exibição do produto
     * @param stockEvents histórico append-only de compras, entregas e conferências
     * @param herdEvents histórico append-only de eventos de rebanho
     * @param metricProfiles histórico versionado de perfis de consumo (vazio se nenhum foi configurado/aceito)
     * @param seasonCalendar calendário sazonal águas/seca
     * @param reorderPolicy prazos configuráveis de entrega e folga
     * @param maxHorizonDays limite máximo de dias futuros simulados ({@code > 0})
     * @return resultado completo rotulado como projeção
     */
    public static ProjectionResult project(
            StockKey stockKey,
            LocalDate asOfDate,
            PackagingUnit packagingUnit,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> metricProfiles,
            SeasonCalendar seasonCalendar,
            ReorderPolicy reorderPolicy,
            int maxHorizonDays) {
        Preconditions.requireNonNull(stockKey, "stockKey");
        Preconditions.requireNonNull(asOfDate, "asOfDate");
        Preconditions.requireNonNull(packagingUnit, "packagingUnit");
        Preconditions.requireNonNull(stockEvents, "stockEvents");
        Preconditions.requireNonNull(herdEvents, "herdEvents");
        Preconditions.requireNonNull(metricProfiles, "metricProfiles");
        Preconditions.requireNonNull(seasonCalendar, "seasonCalendar");
        Preconditions.requireNonNull(reorderPolicy, "reorderPolicy");
        Preconditions.requirePositive(maxHorizonDays, "maxHorizonDays");

        validateUniqueStockEventIds(stockEvents);
        List<ConsumptionMetricProfile> orderedMetrics = metricProfiles.stream()
                .peek(profile -> Preconditions.requireNonNull(profile, "metricProfile"))
                .sorted(METRIC_CHRONOLOGICAL_ORDER)
                .toList();

        ReplayState replay =
                replayUpToAsOfDate(stockKey, asOfDate, stockEvents, herdEvents, orderedMetrics, seasonCalendar);

        List<LotState> activeLotsOnAsOf = HerdTimeline.activeLotsForStockOn(stockKey, asOfDate, herdEvents);
        int totalHeads = sumHeadCount(activeLotsOnAsOf);

        Mass minStarting = Mass.ofGrams(replay.minRemainingGrams());
        Mass maxStarting = Mass.ofGrams(replay.maxRemainingGrams());
        FormattedStock formattedMin = FormattedStock.from(minStarting, packagingUnit);
        FormattedStock formattedMax = FormattedStock.from(maxStarting, packagingUnit);

        ConsumptionMetricProfile activeProfileOnAsOf =
                resolveEffectiveMetricOn(asOfDate, orderedMetrics, replay.latestMeasured());

        Optional<LocalDate> lastCheckDate = Optional.ofNullable(replay.lastCheckDate());

        if (replay.firstInconsistency() != null) {
            CheckReconciliationResult inconsistency = replay.firstInconsistency();
            return buildStatusResult(
                    stockKey,
                    ProjectionStatus.UNRESOLVED_INCONSISTENCY,
                    ReorderAlertLevel.ATTENTION_REQUIRED,
                    asOfDate,
                    totalHeads,
                    minStarting,
                    maxStarting,
                    formattedMin,
                    formattedMax,
                    activeProfileOnAsOf,
                    lastCheckDate,
                    Optional.of(inconsistency),
                    "Projeção suspensa: " + inconsistency.explanationPtBr());
        }

        if (totalHeads == 0) {
            return buildStatusResult(
                    stockKey,
                    ProjectionStatus.NO_HERD_DECLARED,
                    ReorderAlertLevel.ATTENTION_REQUIRED,
                    asOfDate,
                    0,
                    minStarting,
                    maxStarting,
                    formattedMin,
                    formattedMax,
                    activeProfileOnAsOf,
                    lastCheckDate,
                    Optional.ofNullable(replay.lastReconciliation()),
                    "Sem projeção: rebanho não declarado para este cocho/lote em " + asOfDate + ".");
        }

        if (activeProfileOnAsOf == null || replay.missingMetricDuringActiveHistory()) {
            return buildStatusResult(
                    stockKey,
                    ProjectionStatus.MISSING_CONSUMPTION_METRIC,
                    ReorderAlertLevel.ATTENTION_REQUIRED,
                    asOfDate,
                    totalHeads,
                    minStarting,
                    maxStarting,
                    formattedMin,
                    formattedMax,
                    activeProfileOnAsOf,
                    lastCheckDate,
                    Optional.ofNullable(replay.lastReconciliation()),
                    "Sem projeção: nenhuma taxa declarada ou métrica do vendedor configurada/aceita.");
        }

        return simulateFutureDays(
                stockKey,
                asOfDate,
                minStarting,
                maxStarting,
                formattedMin,
                formattedMax,
                totalHeads,
                stockEvents,
                herdEvents,
                orderedMetrics,
                replay.latestMeasured(),
                activeProfileOnAsOf,
                seasonCalendar,
                reorderPolicy,
                maxHorizonDays,
                lastCheckDate,
                Optional.ofNullable(replay.lastReconciliation()));
    }

    private static ReplayState replayUpToAsOfDate(
            StockKey stockKey,
            LocalDate asOfDate,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> orderedMetrics,
            SeasonCalendar seasonCalendar) {
        List<StockEvent> relevant = stockEvents.stream()
                .filter(event -> event.stockKey().equals(stockKey)
                        && !event.eventDate().isAfter(asOfDate)
                        && !(event instanceof StockEvent.PurchaseOrdered))
                .sorted(STOCK_CHRONOLOGICAL_ORDER)
                .toList();

        if (relevant.isEmpty()) {
            return new ReplayState(0L, 0L, null, null, null, null, false);
        }

        LocalDate firstDate = relevant.get(0).eventDate();
        long minRemainingGrams = 0L;
        long maxRemainingGrams = 0L;
        long maxPossibleAvailableGrams = 0L;
        LocalDate anchorDate = null;
        long anchorGrams = 0L;
        ConsumptionMetricProfile anchorMetric = null;
        ConsumptionMetricProfile latestMeasured = null;
        LocalDate lastCheckDate = null;
        CheckReconciliationResult lastReconciliation = null;
        CheckReconciliationResult firstInconsistency = null;
        boolean missingMetricDuringActiveHistory = false;

        int index = 0;
        for (LocalDate day = firstDate; !day.isAfter(asOfDate); day = day.plusDays(1L)) {
            while (index < relevant.size() && relevant.get(index).eventDate().equals(day)) {
                StockEvent event = relevant.get(index++);
                switch (event) {
                    case StockEvent.PurchaseOrdered ignored -> {
                        // Filtrado anteriormente; compra nunca soma estoque.
                    }
                    case StockEvent.StockDelivered delivered -> {
                        long grams = delivered.deliveredMass().grams();
                        if (anchorDate == null) {
                            anchorDate = day;
                            anchorGrams = grams;
                        } else if (day.equals(anchorDate)) {
                            anchorGrams = Math.addExact(anchorGrams, grams);
                        }
                        maxPossibleAvailableGrams = Math.addExact(maxPossibleAvailableGrams, grams);
                        minRemainingGrams = Math.addExact(minRemainingGrams, grams);
                        maxRemainingGrams = Math.addExact(maxRemainingGrams, grams);
                    }
                    case StockEvent.PhysicalInventoryCheck check -> {
                        LocalDate windowStart = anchorDate != null ? anchorDate : day;
                        ConsumptionMetricProfile configuredOnDay = resolveConfiguredMetricOn(day, orderedMetrics);
                        ConsumptionMetricProfile checkWindowMetric = anchorMetric != null
                                ? anchorMetric
                                : resolveEffectiveMetricOn(day, orderedMetrics, latestMeasured);
                        lastCheckDate = day;

                        if (checkWindowMetric == null
                                || (checkWindowMetric.source() == MetricSource.MEASURED_CHECK
                                        && checkWindowMetric.equals(configuredOnDay))) {
                            if (check.countedMass().grams() > maxPossibleAvailableGrams) {
                                CheckReconciliationResult inc = buildMetriclessIncreaseInconsistency(
                                        windowStart, day, maxPossibleAvailableGrams, check.countedMass());
                                lastReconciliation = inc;
                                if (firstInconsistency == null) {
                                    firstInconsistency = inc;
                                }
                            } else {
                                minRemainingGrams = check.countedMass().grams();
                                maxRemainingGrams = check.countedMass().grams();
                                maxPossibleAvailableGrams = check.countedMass().grams();
                            }
                        } else {
                            CheckReconciliationResult reconciliation = PhysicalCheckReconciler.reconcile(
                                    stockKey,
                                    windowStart,
                                    Mass.ofGrams(anchorGrams),
                                    check,
                                    stockEvents,
                                    herdEvents,
                                    checkWindowMetric,
                                    seasonCalendar);
                            lastReconciliation = reconciliation;
                            if (reconciliation.status().isInconsistent()) {
                                if (firstInconsistency == null) {
                                    firstInconsistency = reconciliation;
                                }
                            } else {
                                minRemainingGrams = check.countedMass().grams();
                                maxRemainingGrams = check.countedMass().grams();
                                maxPossibleAvailableGrams = check.countedMass().grams();
                                if (reconciliation.recalibratedProfile().isPresent()) {
                                    latestMeasured =
                                            reconciliation.recalibratedProfile().get();
                                }
                            }
                        }
                        anchorDate = day;
                        anchorGrams = maxPossibleAvailableGrams;
                        anchorMetric = resolveEffectiveMetricOn(day, orderedMetrics, latestMeasured);
                    }
                }
            }

            if (day.isBefore(asOfDate) && firstInconsistency == null) {
                List<LotState> lotsOnDay = HerdTimeline.activeLotsForStockOn(stockKey, day, herdEvents);
                if (!lotsOnDay.isEmpty()) {
                    ConsumptionMetricProfile metricOnDay =
                            resolveEffectiveMetricOn(day, orderedMetrics, latestMeasured);
                    if (metricOnDay == null) {
                        missingMetricDuringActiveHistory = true;
                    } else {
                        if (anchorMetric == null) {
                            anchorMetric = metricOnDay;
                        }
                        Season season = seasonCalendar.seasonOn(day);
                        DayConsumption dayConsumption = sumDayConsumption(lotsOnDay, day, metricOnDay, season);
                        minRemainingGrams = Math.max(0L, minRemainingGrams - dayConsumption.maxGrams());
                        maxRemainingGrams = Math.max(0L, maxRemainingGrams - dayConsumption.minGrams());
                    }
                }
            }
        }

        return new ReplayState(
                minRemainingGrams,
                maxRemainingGrams,
                latestMeasured,
                lastCheckDate,
                lastReconciliation,
                firstInconsistency,
                missingMetricDuringActiveHistory);
    }

    private static ProjectionResult simulateFutureDays(
            StockKey stockKey,
            LocalDate asOfDate,
            Mass minStarting,
            Mass maxStarting,
            FormattedStock formattedMin,
            FormattedStock formattedMax,
            int totalHeadsOnAsOf,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            List<ConsumptionMetricProfile> orderedMetrics,
            ConsumptionMetricProfile latestMeasured,
            ConsumptionMetricProfile activeProfileOnAsOf,
            SeasonCalendar seasonCalendar,
            ReorderPolicy reorderPolicy,
            int maxHorizonDays,
            Optional<LocalDate> lastCheckDate,
            Optional<CheckReconciliationResult> reconciliation) {
        long remainingAtMaxIntake = minStarting.grams();
        long remainingAtMinIntake = maxStarting.grams();
        Integer minDaysRemaining = null;
        Integer maxDaysRemaining = null;
        LocalDate earliestDepletion = null;
        LocalDate latestDepletion = null;

        for (int dayOffset = 0; dayOffset < maxHorizonDays; dayOffset++) {
            LocalDate simDate = asOfDate.plusDays(dayOffset);
            if (dayOffset > 0) {
                long delivered = StockEvent.deliveredGramsOnDate(stockKey, simDate, stockEvents);
                remainingAtMaxIntake = Math.addExact(remainingAtMaxIntake, delivered);
                remainingAtMinIntake = Math.addExact(remainingAtMinIntake, delivered);
            }

            ConsumptionMetricProfile effectiveToday = resolveEffectiveMetricOn(simDate, orderedMetrics, latestMeasured);
            Season season = seasonCalendar.seasonOn(simDate);
            List<LotState> lotsToday = HerdTimeline.activeLotsForStockOn(stockKey, simDate, herdEvents);
            DayConsumption dayConsumption = sumDayConsumption(lotsToday, simDate, effectiveToday, season);

            if (earliestDepletion == null) {
                if (remainingAtMaxIntake == 0L || remainingAtMaxIntake < dayConsumption.maxGrams()) {
                    earliestDepletion = simDate;
                    minDaysRemaining = dayOffset;
                } else {
                    remainingAtMaxIntake -= dayConsumption.maxGrams();
                }
            }

            if (latestDepletion == null) {
                if (remainingAtMinIntake == 0L || remainingAtMinIntake < dayConsumption.minGrams()) {
                    latestDepletion = simDate;
                    maxDaysRemaining = dayOffset;
                } else {
                    remainingAtMinIntake -= dayConsumption.minGrams();
                }
            }

            if (earliestDepletion != null && latestDepletion != null) {
                break;
            }
        }

        ProjectionBasis basis = buildBasis(
                asOfDate,
                totalHeadsOnAsOf,
                minStarting,
                maxStarting,
                formattedMin,
                formattedMax,
                activeProfileOnAsOf,
                lastCheckDate,
                reconciliation);

        if (earliestDepletion == null) {
            return new ProjectionResult(
                    stockKey,
                    ProjectionStatus.EXCEEDS_HORIZON,
                    ReorderAlertLevel.OK,
                    activeProfileOnAsOf.adLibitum(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    basis,
                    "Projeção: estoque atual ("
                            + formatStockBasis(formattedMin, formattedMax, activeProfileOnAsOf.adLibitum())
                            + ") supera o horizonte simulado de "
                            + maxHorizonDays
                            + " dias — "
                            + buildBasisDetails(basis, activeProfileOnAsOf.adLibitum())
                            + ".");
        }

        LocalDate reorderDate = reorderPolicy.reorderDate(earliestDepletion);
        ReorderAlertLevel alertLevel;
        if (minDaysRemaining == 0) {
            alertLevel = ReorderAlertLevel.DEPLETED;
        } else if (reorderPolicy.isWithinReorderWindow(minDaysRemaining)) {
            alertLevel = ReorderAlertLevel.REORDER_NOW;
        } else {
            alertLevel = ReorderAlertLevel.OK;
        }

        return new ProjectionResult(
                stockKey,
                ProjectionStatus.PROJECTED,
                alertLevel,
                activeProfileOnAsOf.adLibitum(),
                Optional.of(minDaysRemaining),
                Optional.ofNullable(maxDaysRemaining),
                Optional.of(earliestDepletion),
                Optional.ofNullable(latestDepletion),
                Optional.of(reorderDate),
                basis,
                buildSummaryNote(
                        basis,
                        earliestDepletion,
                        Optional.of(minDaysRemaining),
                        Optional.ofNullable(maxDaysRemaining),
                        activeProfileOnAsOf.adLibitum()));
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

    private static ConsumptionMetricProfile resolveConfiguredMetricOn(
            LocalDate date, List<ConsumptionMetricProfile> orderedMetrics) {
        ConsumptionMetricProfile active = null;
        for (ConsumptionMetricProfile profile : orderedMetrics) {
            if (!profile.effectiveDate().isAfter(date)) {
                active = profile;
            }
        }
        return active;
    }

    private static ConsumptionMetricProfile resolveEffectiveMetricOn(
            LocalDate date, List<ConsumptionMetricProfile> orderedMetrics, ConsumptionMetricProfile latestMeasured) {
        ConsumptionMetricProfile configured = resolveConfiguredMetricOn(date, orderedMetrics);
        if (latestMeasured == null || configured == null) {
            return configured;
        }
        boolean configuredAfterCheck = configured.effectiveDate().isAfter(latestMeasured.effectiveDate());
        boolean explicitOverrideAfterCheck = configuredAfterCheck
                && (configured.source() == MetricSource.SELLER_METRIC
                        || configured.source() == MetricSource.CLIENT_OVERRIDE);
        return explicitOverrideAfterCheck ? configured : latestMeasured;
    }

    private static DayConsumption sumDayConsumption(
            List<LotState> lots, LocalDate day, ConsumptionMetricProfile profile, Season season) {
        long minGrams = 0L;
        long maxGrams = 0L;
        for (LotState lot : lots) {
            Mass weightToday = lot.weightOn(day);
            DailyIntakeRange range = profile.dailyIntakeFor(weightToday, season);
            long heads = lot.headCount();
            minGrams = Math.addExact(
                    minGrams, Math.multiplyExact(range.minPerHead().grams(), heads));
            maxGrams = Math.addExact(
                    maxGrams, Math.multiplyExact(range.maxPerHead().grams(), heads));
        }
        return new DayConsumption(minGrams, maxGrams);
    }

    private static int sumHeadCount(List<LotState> lots) {
        int sum = 0;
        for (LotState lot : lots) {
            sum = Math.addExact(sum, lot.headCount());
        }
        return sum;
    }

    private static CheckReconciliationResult buildMetriclessIncreaseInconsistency(
            LocalDate fromDate, LocalDate checkDate, long availableGrams, Mass countedMass) {
        Mass available = Mass.ofGrams(availableGrams);
        long surplus = countedMass.grams() - availableGrams;
        String msg = "Conferência em "
                + checkDate
                + " apontou "
                + FormattedStock.formatGramsAsKg(countedMass.grams())
                + ", acima do máximo disponível de "
                + FormattedStock.formatGramsAsKg(availableGrams)
                + " sem compra/entrega registrada no período.";
        return new CheckReconciliationResult(
                CheckReconciliationStatus.INCONSISTENT_STOCK_INCREASE,
                fromDate,
                checkDate,
                available,
                countedMass,
                surplus,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                msg);
    }

    private static ProjectionResult buildStatusResult(
            StockKey stockKey,
            ProjectionStatus status,
            ReorderAlertLevel alertLevel,
            LocalDate asOfDate,
            int totalHeads,
            Mass minStarting,
            Mass maxStarting,
            FormattedStock formattedMin,
            FormattedStock formattedMax,
            ConsumptionMetricProfile profile,
            Optional<LocalDate> lastCheckDate,
            Optional<CheckReconciliationResult> reconciliation,
            String note) {
        ProjectionBasis basis = buildBasis(
                asOfDate,
                totalHeads,
                minStarting,
                maxStarting,
                formattedMin,
                formattedMax,
                profile,
                lastCheckDate,
                reconciliation);
        return new ProjectionResult(
                stockKey,
                status,
                alertLevel,
                profile != null && profile.adLibitum(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                basis,
                note);
    }

    private static ProjectionBasis buildBasis(
            LocalDate asOfDate,
            int totalHeads,
            Mass minStarting,
            Mass maxStarting,
            FormattedStock formattedMin,
            FormattedStock formattedMax,
            ConsumptionMetricProfile profile,
            Optional<LocalDate> lastCheckDate,
            Optional<CheckReconciliationResult> reconciliation) {
        return new ProjectionBasis(
                true,
                asOfDate,
                totalHeads,
                minStarting,
                maxStarting,
                formattedMin,
                formattedMax,
                Optional.ofNullable(profile).map(ConsumptionMetricProfile::profileId),
                Optional.ofNullable(profile).map(ConsumptionMetricProfile::source),
                Optional.ofNullable(profile).map(ConsumptionMetricProfile::author),
                Optional.ofNullable(profile).map(ConsumptionMetricProfile::matterBasis),
                Optional.ofNullable(profile).map(ConsumptionMetricProfile::ruleDescription),
                Optional.ofNullable(profile).map(ConsumptionMetricProfile::version),
                lastCheckDate,
                reconciliation,
                Optional.ofNullable(profile));
    }

    private static String buildSummaryNote(
            ProjectionBasis basis,
            LocalDate earliestDepletion,
            Optional<Integer> minDays,
            Optional<Integer> maxDays,
            boolean adLibitum) {
        String durationPart;
        if (adLibitum) {
            durationPart = maxDays.isPresent()
                    ? "Projeção: entre " + minDays.orElse(0) + " e " + maxDays.get() + " dias"
                    : "Projeção: a partir de " + minDays.orElse(0) + " dias";
        } else {
            int days = minDays.orElse(0);
            durationPart = "Projeção: ≈" + days + (days == 1 ? " dia" : " dias") + " (até " + earliestDepletion + ")";
        }
        return durationPart + " — " + buildBasisDetails(basis, adLibitum) + ".";
    }

    private static String buildBasisDetails(ProjectionBasis basis, boolean adLibitum) {
        String headsPart = basis.totalHeadCount() == 1 ? "1 cabeça" : basis.totalHeadCount() + " cabeças";
        String stockPart = formatStockBasis(basis.formattedMinStock(), basis.formattedMaxStock(), adLibitum);
        String checkPart = basis.lastPhysicalCheckDate()
                .map(date -> "última conferência física em " + date)
                .orElse("estoque ainda não conferido fisicamente");
        return headsPart
                + ", saldo "
                + stockPart
                + ", base: "
                + basis.metricSource().map(MetricSource::labelPtBr).orElse("sem métrica")
                + " ("
                + basis.metricDescription().orElse("sem regra")
                + ", "
                + basis.matterBasis().map(MatterBasis::labelPtBr).orElse("sem base de matéria")
                + ", v"
                + basis.metricVersion().orElse(0)
                + "), "
                + checkPart;
    }

    private static String formatStockBasis(FormattedStock minStock, FormattedStock maxStock, boolean adLibitum) {
        if (adLibitum && !minStock.equals(maxStock)) {
            return "entre " + minStock.formatPtBr() + " e " + maxStock.formatPtBr();
        }
        return minStock.formatPtBr();
    }

    private record DayConsumption(long minGrams, long maxGrams) {}

    private record ReplayState(
            long minRemainingGrams,
            long maxRemainingGrams,
            ConsumptionMetricProfile latestMeasured,
            LocalDate lastCheckDate,
            CheckReconciliationResult lastReconciliation,
            CheckReconciliationResult firstInconsistency,
            boolean missingMetricDuringActiveHistory) {}
}
