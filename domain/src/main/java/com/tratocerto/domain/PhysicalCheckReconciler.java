package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Concilia uma conferência física contra o consumo projetado no intervalo e recalibra a taxa medida (§2.4 e §2.5).
 *
 * <p>Nunca descarta nem ajusta silenciosamente um aumento de estoque sem compra registrada.
 */
public final class PhysicalCheckReconciler {

    private static final long BASIS_POINTS_SCALE = 10_000L;

    private PhysicalCheckReconciler() {}

    /**
     * Compara a conferência física contra o saldo esperado no intervalo {@code [anchorDate, checkDate]}.
     *
     * @param stockKey chave do estoque conferido
     * @param anchorDate data do saldo inicial (entrega inicial ou conferência anterior)
     * @param anchorMass massa disponível na data-âncora
     * @param check evento de conferência física
     * @param stockEvents histórico completo de eventos de estoque
     * @param herdEvents histórico completo de eventos de rebanho
     * @param metricProfile perfil de consumo vigente antes da conferência
     * @param seasonCalendar calendário sazonal
     * @return resultado da conciliação com eventual perfil recalibrado ou inconsistência visível
     */
    public static CheckReconciliationResult reconcile(
            StockKey stockKey,
            LocalDate anchorDate,
            Mass anchorMass,
            StockEvent.PhysicalInventoryCheck check,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            ConsumptionMetricProfile metricProfile,
            SeasonCalendar seasonCalendar) {
        Preconditions.requireNonNull(stockKey, "stockKey");
        Preconditions.requireNonNull(anchorDate, "anchorDate");
        Preconditions.requireNonNull(anchorMass, "anchorMass");
        Preconditions.requireNonNull(check, "check");
        Preconditions.requireNonNull(stockEvents, "stockEvents");
        Preconditions.requireNonNull(herdEvents, "herdEvents");
        Preconditions.requireNonNull(metricProfile, "metricProfile");
        Preconditions.requireNonNull(seasonCalendar, "seasonCalendar");

        if (!check.stockKey().equals(stockKey)) {
            throw new IllegalArgumentException("physical check stockKey does not match target stockKey");
        }
        if (check.eventDate().isBefore(anchorDate)) {
            throw new IllegalArgumentException("check date must not precede anchorDate");
        }

        IntervalSimulation sim = simulateInterval(
                stockKey,
                anchorDate,
                anchorMass,
                check.eventDate(),
                stockEvents,
                herdEvents,
                metricProfile,
                seasonCalendar);

        if (check.countedMass().isGreaterThan(sim.availableMass())) {
            long surplus = check.countedMass().grams() - sim.expectedRemaining().grams();
            String msg = "Conferência em "
                    + check.eventDate()
                    + " apontou "
                    + FormattedStock.formatGramsAsKg(check.countedMass().grams())
                    + ", acima do máximo disponível de "
                    + FormattedStock.formatGramsAsKg(sim.availableMass().grams())
                    + " sem compra/entrega registrada no período.";
            return new CheckReconciliationResult(
                    CheckReconciliationStatus.INCONSISTENT_STOCK_INCREASE,
                    anchorDate,
                    check.eventDate(),
                    sim.expectedRemaining(),
                    check.countedMass(),
                    surplus,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    msg);
        }

        if (sim.headDays() == 0L) {
            long diff = check.countedMass().grams() - sim.expectedRemaining().grams();
            String msg = "Conferência em "
                    + check.eventDate()
                    + " registrada como novo saldo físico sem janela com rebanho ativo para recalibrar taxa.";
            return new CheckReconciliationResult(
                    CheckReconciliationStatus.NO_ELAPSED_CONSUMPTION_WINDOW,
                    anchorDate,
                    check.eventDate(),
                    sim.expectedRemaining(),
                    check.countedMass(),
                    diff,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    msg);
        }

        if (check.countedMass().equals(sim.availableMass())) {
            long diff = check.countedMass().grams() - sim.expectedRemaining().grams();
            String msg = "Conferência em "
                    + check.eventDate()
                    + " igual ao disponível inicial + entregas (0 g consumidos com "
                    + sim.headDays()
                    + " cabeça-dias no intervalo). Verifique eventos.";
            return new CheckReconciliationResult(
                    CheckReconciliationStatus.INCONSISTENT_ZERO_CONSUMPTION,
                    anchorDate,
                    check.eventDate(),
                    sim.expectedRemaining(),
                    check.countedMass(),
                    diff,
                    Optional.of(roundedDivide(sim.projectedConsumedGrams(), sim.headDays())),
                    Optional.of(0L),
                    Optional.of(-BASIS_POINTS_SCALE),
                    Optional.empty(),
                    msg);
        }

        long actualConsumedGrams =
                sim.availableMass().grams() - check.countedMass().grams();
        long measuredPerHead = roundedDivide(actualConsumedGrams, sim.headDays());
        long projectedPerHead = roundedDivide(sim.projectedConsumedGrams(), sim.headDays());
        long divergenceBp = computeDivergenceBasisPoints(measuredPerHead, projectedPerHead);
        long differenceGrams =
                check.countedMass().grams() - sim.expectedRemaining().grams();

        String explanation = buildRecalibrationMessage(
                anchorDate, check.eventDate(), projectedPerHead, measuredPerHead, divergenceBp);

        ConsumptionMetricProfile recalibrated = buildRecalibratedProfile(
                metricProfile,
                check.eventDate(),
                check.author(),
                explanation,
                actualConsumedGrams,
                sim.projectedConsumedGrams(),
                sim.headWeightDayGrams(),
                measuredPerHead);

        return new CheckReconciliationResult(
                CheckReconciliationStatus.RECALIBRATED,
                anchorDate,
                check.eventDate(),
                sim.expectedRemaining(),
                check.countedMass(),
                differenceGrams,
                Optional.of(projectedPerHead),
                Optional.of(measuredPerHead),
                Optional.of(divergenceBp),
                Optional.of(recalibrated),
                explanation);
    }

    private static IntervalSimulation simulateInterval(
            StockKey stockKey,
            LocalDate anchorDate,
            Mass anchorMass,
            LocalDate checkDate,
            List<StockEvent> stockEvents,
            List<HerdEvent> herdEvents,
            ConsumptionMetricProfile metricProfile,
            SeasonCalendar seasonCalendar) {
        long availableGrams = anchorMass.grams();
        long expectedRemainingGrams = anchorMass.grams();
        long projectedConsumedGrams = 0L;
        long headDays = 0L;
        long headWeightDayGrams = 0L;

        for (LocalDate day = anchorDate; day.isBefore(checkDate); day = day.plusDays(1L)) {
            if (!day.equals(anchorDate)) {
                long deliveredToday = StockEvent.deliveredGramsOnDate(stockKey, day, stockEvents);
                availableGrams = Math.addExact(availableGrams, deliveredToday);
                expectedRemainingGrams = Math.addExact(expectedRemainingGrams, deliveredToday);
            }
            Season season = seasonCalendar.seasonOn(day);
            List<LotState> activeLots = HerdTimeline.activeLotsForStockOn(stockKey, day, herdEvents);
            long dayProjectedGrams = 0L;
            for (LotState lot : activeLots) {
                Mass weightOnDay = lot.weightOn(day);
                DailyIntakeRange range = metricProfile.dailyIntakeFor(weightOnDay, season);
                long midpointPerHead = Math.addExact(
                                range.minPerHead().grams(), range.maxPerHead().grams())
                        / 2L;
                long heads = lot.headCount();
                dayProjectedGrams = Math.addExact(dayProjectedGrams, Math.multiplyExact(midpointPerHead, heads));
                headDays = Math.addExact(headDays, heads);
                headWeightDayGrams = Math.addExact(headWeightDayGrams, Math.multiplyExact(weightOnDay.grams(), heads));
            }
            projectedConsumedGrams = Math.addExact(projectedConsumedGrams, dayProjectedGrams);
            expectedRemainingGrams = Math.max(0L, expectedRemainingGrams - dayProjectedGrams);
        }

        if (!checkDate.equals(anchorDate)) {
            long deliveredOnCheckDay = StockEvent.deliveredGramsOnDate(stockKey, checkDate, stockEvents);
            availableGrams = Math.addExact(availableGrams, deliveredOnCheckDay);
            expectedRemainingGrams = Math.addExact(expectedRemainingGrams, deliveredOnCheckDay);
        }

        return new IntervalSimulation(
                Mass.ofGrams(availableGrams),
                Mass.ofGrams(expectedRemainingGrams),
                projectedConsumedGrams,
                headDays,
                headWeightDayGrams);
    }

    private static ConsumptionMetricProfile buildRecalibratedProfile(
            ConsumptionMetricProfile previous,
            LocalDate checkDate,
            EventAuthor checkAuthor,
            String explanation,
            long actualConsumedGrams,
            long projectedConsumedGrams,
            long headWeightDayGrams,
            long measuredPerHead) {
        if (previous.adLibitum()) {
            return previous.withMeasuredAdLibitumRatio(
                    checkDate, checkAuthor, explanation, actualConsumedGrams, projectedConsumedGrams);
        }
        boolean allProportional = previous.brackets().stream()
                .allMatch(bracket -> bracket.watersFormula() instanceof IntakeFormula.ProportionalToWeight
                        && bracket.dryFormula() instanceof IntakeFormula.ProportionalToWeight);
        if (allProportional) {
            long mgPerKg = roundedDivide(Math.multiplyExact(actualConsumedGrams, 1_000_000L), headWeightDayGrams);
            return previous.withMeasuredWeightRate(
                    checkDate, checkAuthor, explanation, LiveWeightRate.ofMgPerKg(mgPerKg));
        }
        return previous.withMeasuredFixedPerHead(checkDate, checkAuthor, explanation, Mass.ofGrams(measuredPerHead));
    }

    private static long computeDivergenceBasisPoints(long measured, long projected) {
        if (projected <= 0L) {
            return 0L;
        }
        long diff = measured - projected;
        long scaled = Math.multiplyExact(diff, BASIS_POINTS_SCALE);
        long half = projected / 2L;
        return scaled >= 0L ? (scaled + half) / projected : (scaled - half) / projected;
    }

    private static long roundedDivide(long numerator, long denominator) {
        return Math.addExact(numerator, denominator / 2L) / denominator;
    }

    private static String buildRecalibrationMessage(
            LocalDate fromDate, LocalDate checkDate, long projectedGrams, long measuredGrams, long divergenceBp) {
        long absBp = Math.abs(divergenceBp);
        String direction = divergenceBp > 0L ? "% a mais" : (divergenceBp < 0L ? "% a menos" : "% de variação");
        return "Você projetava "
                + formatProjectedPerHead(projectedGrams)
                + "/cab/dia; o consumo medido entre "
                + fromDate
                + " e "
                + checkDate
                + " foi "
                + formatProjectedPerHead(measuredGrams)
                + "/cab/dia ("
                + formatBasisPointsPercent(absBp)
                + direction
                + "). Adotado o medido.";
    }

    private static String formatProjectedPerHead(long grams) {
        if (grams == 0L) {
            return "0 kg";
        }
        return grams < 1_000L
                ? "0," + String.format("%03d", grams).replaceAll("0+$", "") + " kg"
                : FormattedStock.formatGramsAsKg(grams);
    }

    private static String formatBasisPointsPercent(long absBasisPoints) {
        long wholePercent = absBasisPoints / 100L;
        long hundredths = absBasisPoints % 100L;
        if (hundredths == 0L) {
            return Long.toString(wholePercent);
        }
        return wholePercent + "," + String.format("%02d", hundredths);
    }

    private record IntervalSimulation(
            Mass availableMass,
            Mass expectedRemaining,
            long projectedConsumedGrams,
            long headDays,
            long headWeightDayGrams) {}
}
