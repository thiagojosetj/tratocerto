package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PhysicalCheckReconcilerTest {

    private static final StockKey STOCK = new StockKey("cli-1", "prod-racao", "cocho-1");
    private static final PackagingUnit SACK_30 = PackagingUnit.sack(30);
    private static final SeasonCalendar CALENDAR = SeasonCalendar.centralBrazilDefault();

    @Test
    void recalibratesFixedPerHeadRateAndStaysWeightIndependentAcrossDifferentWeights() {
        // Exemplo do §2.4: 100 cabeças projetando 0,50 kg/cab/dia entre 20/11 e 01/12 (11 dias)
        LocalDate nov20 = LocalDate.of(2026, 11, 20);
        LocalDate dec01 = LocalDate.of(2026, 12, 1);

        ConsumptionMetricProfile declaredFixed = new ConsumptionMetricProfile(
                "m-fixo",
                1,
                nov20,
                EventAuthor.PRODUCER,
                MetricSource.CLIENT_OVERRIDE,
                "0,5 kg/cab/dia declarado",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(500L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(500L)))));

        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov20, "lote-1", STOCK, 100, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        StockEvent.PhysicalInventoryCheck check =
                new StockEvent.PhysicalInventoryCheck("c1", STOCK, dec01, Mass.ofKilograms(362L), EventAuthor.PRODUCER);

        CheckReconciliationResult result = PhysicalCheckReconciler.reconcile(
                STOCK, nov20, Mass.ofKilograms(1_000L), check, List.of(check), herd, declaredFixed, CALENDAR);

        assertEquals(CheckReconciliationStatus.RECALIBRATED, result.status());
        assertFalse(result.status().isInconsistent());
        assertEquals(Mass.ofKilograms(450L), result.expectedMass());
        assertEquals(Mass.ofKilograms(362L), result.countedMass());
        assertEquals(-88_000L, result.differenceGrams());
        assertEquals(500L, result.projectedAvgGramsPerHeadPerDay().orElseThrow());
        assertEquals(580L, result.measuredAvgGramsPerHeadPerDay().orElseThrow());
        assertEquals(1_600L, result.divergenceBasisPoints().orElseThrow());

        ConsumptionMetricProfile recalibrated = result.recalibratedProfile().orElseThrow();
        assertEquals(MetricSource.MEASURED_CHECK, recalibrated.source());
        assertEquals(dec01, recalibrated.effectiveDate());
        assertEquals(EventAuthor.PRODUCER, recalibrated.author());
        assertEquals(2, recalibrated.version());
        // Como a regra anterior era FixedPerHead, a dose medida permanece 580 g mesmo em peso diferente (450 kg)
        assertEquals(
                Mass.ofGrams(580L),
                recalibrated
                        .dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS)
                        .minPerHead());
        assertEquals(
                Mass.ofGrams(580L),
                recalibrated.dailyIntakeFor(Mass.ofKilograms(450L), Season.DRY).minPerHead());
        assertEquals(
                "Você projetava 0,5 kg/cab/dia; o consumo medido entre 2026-11-20 e 2026-12-01 foi"
                        + " 0,58 kg/cab/dia (16% a mais). Adotado o medido.",
                result.explanationPtBr());
    }

    @Test
    void recalibratesProportionalWeightProfileAndPreservesAdLibitumRangeAfterCheck() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        LocalDate nov11 = LocalDate.of(2026, 11, 11);

        ConsumptionMetricProfile proportional =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("m-pv", nov01, EventAuthor.SELLER);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", STOCK, 10, Mass.ofKilograms(200L), Mass.ZERO, EventAuthor.PRODUCER));

        List<StockEvent> stockEvents = List.of(
                new StockEvent.StockDelivered("d1", STOCK, nov01, Mass.ofKilograms(300L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered("d2", STOCK, nov05, Mass.ofKilograms(200L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered("d3", STOCK, nov11, Mass.ofKilograms(100L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PurchaseOrdered(
                        "p1", STOCK, nov05, nov11, Mass.ofKilograms(500L), SACK_30, EventAuthor.SELLER));
        StockEvent.PhysicalInventoryCheck check =
                new StockEvent.PhysicalInventoryCheck("c1", STOCK, nov11, Mass.ofKilograms(450L), EventAuthor.PRODUCER);

        CheckReconciliationResult result = PhysicalCheckReconciler.reconcile(
                STOCK, nov01, Mass.ofKilograms(300L), check, stockEvents, herd, proportional, CALENDAR);

        assertEquals(CheckReconciliationStatus.RECALIBRATED, result.status());
        assertEquals(
                "Taxa recalibrada com base na conferência física",
                result.status().labelPtBr());
        assertEquals(Mass.ofKilograms(400L), result.expectedMass());
        assertEquals(50_000L, result.differenceGrams());
        assertEquals(-2_500L, result.divergenceBasisPoints().orElseThrow());
        assertEquals(
                "Você projetava 2 kg/cab/dia; o consumo medido entre 2026-11-01 e 2026-11-11 foi"
                        + " 1,5 kg/cab/dia (25% a menos). Adotado o medido.",
                result.explanationPtBr());

        ConsumptionMetricProfile recalibrated = result.recalibratedProfile().orElseThrow();
        assertEquals(MetricSource.MEASURED_CHECK, recalibrated.source());
        assertEquals(
                Mass.ofGrams(1_500L),
                recalibrated
                        .dailyIntakeFor(Mass.ofKilograms(200L), Season.WATERS)
                        .minPerHead());
        assertEquals(
                Mass.ofGrams(3_000L),
                recalibrated
                        .dailyIntakeFor(Mass.ofKilograms(400L), Season.WATERS)
                        .minPerHead());

        // Ad libitum mantém faixa mín-máx e transição águas x seca após conferência física (§2.7)
        ConsumptionMetricProfile proteinAdLib =
                ReferenceConsumptionDefaults.proteinSupplementAdLibitum("m-prot", nov01, EventAuthor.SELLER);
        // 10 cab * 300 kg em nov (águas): faixa 300–450 g (média 375 g/cab/dia -> 37,5 kg em 10 dias).
        // Inicial 100 kg, contado 55 kg -> consumiu 45 kg (450 g/cab/dia -> +20% sobre 375 g).
        CheckReconciliationResult adLibRes = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(100L),
                new StockEvent.PhysicalInventoryCheck(
                        "c-adlib", STOCK, nov11, Mass.ofKilograms(55L), EventAuthor.PRODUCER),
                List.of(),
                List.of(new HerdEvent.LotDeclared(
                        "ha", nov01, "l-prot", STOCK, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER)),
                proteinAdLib,
                CALENDAR);
        ConsumptionMetricProfile adLibRecal = adLibRes.recalibratedProfile().orElseThrow();
        assertTrue(adLibRecal.adLibitum());
        DailyIntakeRange watersScaled = adLibRecal.dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS);
        DailyIntakeRange dryScaled = adLibRecal.dailyIntakeFor(Mass.ofKilograms(300L), Season.DRY);
        assertTrue(watersScaled.isRange());
        assertTrue(dryScaled.isRange());
        assertTrue(dryScaled.minPerHead().isGreaterThan(watersScaled.minPerHead()));
    }

    @Test
    void formatsExactMatchAndFractionalPercentageDivergenceAndZeroProjectedBaseline() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov11 = LocalDate.of(2026, 11, 11);

        ConsumptionMetricProfile fixed1000 =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-1kg", nov01, EventAuthor.SELLER, 1_000L);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", STOCK, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));
        CheckReconciliationResult exact = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(300L),
                new StockEvent.PhysicalInventoryCheck(
                        "c-ex", STOCK, nov11, Mass.ofKilograms(200L), EventAuthor.PRODUCER),
                List.of(),
                herd,
                fixed1000,
                CALENDAR);
        assertEquals(0L, exact.divergenceBasisPoints().orElseThrow());
        assertEquals(
                "Você projetava 1 kg/cab/dia; o consumo medido entre 2026-11-01 e 2026-11-11 foi"
                        + " 1 kg/cab/dia (0% de variação). Adotado o medido.",
                exact.explanationPtBr());

        ConsumptionMetricProfile fixed800 =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-800g", nov01, EventAuthor.SELLER, 800L);
        CheckReconciliationResult fractional = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(300L),
                new StockEvent.PhysicalInventoryCheck(
                        "c-fr", STOCK, nov11, Mass.ofKilograms(210L), EventAuthor.PRODUCER),
                List.of(),
                herd,
                fixed800,
                CALENDAR);
        assertEquals(1_250L, fractional.divergenceBasisPoints().orElseThrow());
        assertEquals(
                "Você projetava 0,8 kg/cab/dia; o consumo medido entre 2026-11-01 e 2026-11-11 foi"
                        + " 0,9 kg/cab/dia (12,50% a mais). Adotado o medido.",
                fractional.explanationPtBr());

        IntakeFormula zeroFormula = IntakeFormula.FixedPerHead.fixed(Mass.ZERO);
        ConsumptionMetricProfile zeroMetric = new ConsumptionMetricProfile(
                "m-zero",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "taxa zero",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(Mass.ZERO, zeroFormula, zeroFormula)));
        CheckReconciliationResult fromZero = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(100L),
                new StockEvent.PhysicalInventoryCheck("c-z", STOCK, nov11, Mass.ofKilograms(80L), EventAuthor.PRODUCER),
                List.of(),
                herd,
                zeroMetric,
                CALENDAR);
        assertEquals(0L, fromZero.divergenceBasisPoints().orElseThrow());
        assertEquals(
                "Você projetava 0 kg/cab/dia; o consumo medido entre 2026-11-01 e 2026-11-11 foi"
                        + " 0,2 kg/cab/dia (0% de variação). Adotado o medido.",
                fromZero.explanationPtBr());

        // Perfil misto (águas proporcional ao peso e seca fixa) recalibra como dose fixa independente de peso
        ConsumptionMetricProfile mixedProfile = new ConsumptionMetricProfile(
                "m-misto",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "misto",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofGramsPerKg(1L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(500L)))));
        CheckReconciliationResult mixedRes = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(100L),
                new StockEvent.PhysicalInventoryCheck(
                        "c-mix", STOCK, nov11, Mass.ofKilograms(40L), EventAuthor.PRODUCER),
                List.of(),
                herd,
                mixedProfile,
                CALENDAR);
        ConsumptionMetricProfile mixedRecal = mixedRes.recalibratedProfile().orElseThrow();
        assertEquals(
                Mass.ofGrams(600L),
                mixedRecal.dailyIntakeFor(Mass.ofKilograms(500L), Season.WATERS).minPerHead());

        // Perfil misto simétrico (águas fixa e seca proporcional) também recalibra como dose fixa independente de peso
        ConsumptionMetricProfile mixedReverse = new ConsumptionMetricProfile(
                "m-misto-rev",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "misto inverso",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(500L)),
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofGramsPerKg(1L)))));
        CheckReconciliationResult mixedRevRes = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(100L),
                new StockEvent.PhysicalInventoryCheck(
                        "c-mix-rev", STOCK, nov11, Mass.ofKilograms(40L), EventAuthor.PRODUCER),
                List.of(),
                herd,
                mixedReverse,
                CALENDAR);
        assertEquals(
                Mass.ofGrams(600L),
                mixedRevRes
                        .recalibratedProfile()
                        .orElseThrow()
                        .dailyIntakeFor(Mass.ofKilograms(500L), Season.WATERS)
                        .minPerHead());
    }

    @Test
    void flagsUnexplainedStockIncreaseAsInconsistencyWithoutSilentClamp() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov10 = LocalDate.of(2026, 11, 10);

        ConsumptionMetricProfile profile =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("m-pv", nov01, EventAuthor.SELLER);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", STOCK, 10, Mass.ofKilograms(200L), Mass.ZERO, EventAuthor.PRODUCER));

        StockEvent.PhysicalInventoryCheck impossibleCheck =
                new StockEvent.PhysicalInventoryCheck("c1", STOCK, nov10, Mass.ofKilograms(360L), EventAuthor.PRODUCER);

        CheckReconciliationResult result = PhysicalCheckReconciler.reconcile(
                STOCK, nov01, Mass.ofKilograms(300L), impossibleCheck, List.of(), herd, profile, CALENDAR);

        assertEquals(CheckReconciliationStatus.INCONSISTENT_STOCK_INCREASE, result.status());
        assertTrue(result.status().isInconsistent());
        assertTrue(result.recalibratedProfile().isEmpty());
        assertTrue(result.measuredAvgGramsPerHeadPerDay().isEmpty());
        assertEquals(240_000L, result.differenceGrams());
        assertTrue(result.explanationPtBr().contains("360 kg"));
        assertTrue(result.explanationPtBr().contains("300 kg"));
    }

    @Test
    void flagsZeroConsumptionWhenActiveHerdWasPresentAndHandlesZeroWindow() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        ConsumptionMetricProfile profile =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-fixo", nov01, EventAuthor.SELLER, 100L);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", STOCK, 50, Mass.ofKilograms(250L), Mass.ZERO, EventAuthor.PRODUCER));

        StockEvent.PhysicalInventoryCheck zeroConsumedCheck =
                new StockEvent.PhysicalInventoryCheck("c1", STOCK, nov05, Mass.ofKilograms(300L), EventAuthor.PRODUCER);

        CheckReconciliationResult zeroRes = PhysicalCheckReconciler.reconcile(
                STOCK, nov01, Mass.ofKilograms(300L), zeroConsumedCheck, List.of(), herd, profile, CALENDAR);
        assertEquals(CheckReconciliationStatus.INCONSISTENT_ZERO_CONSUMPTION, zeroRes.status());
        assertTrue(zeroRes.status().isInconsistent());
        assertTrue(zeroRes.recalibratedProfile().isEmpty());
        assertEquals(20_000L, zeroRes.differenceGrams());

        StockEvent.PhysicalInventoryCheck sameDayCheck =
                new StockEvent.PhysicalInventoryCheck("c0", STOCK, nov01, Mass.ofKilograms(280L), EventAuthor.PRODUCER);
        CheckReconciliationResult sameDayRes = PhysicalCheckReconciler.reconcile(
                STOCK, nov01, Mass.ofKilograms(300L), sameDayCheck, List.of(), herd, profile, CALENDAR);
        assertEquals(CheckReconciliationStatus.NO_ELAPSED_CONSUMPTION_WINDOW, sameDayRes.status());
        assertFalse(sameDayRes.status().isInconsistent());
        assertEquals(-20_000L, sameDayRes.differenceGrams());

        CheckReconciliationResult noHerdRes = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(300L),
                new StockEvent.PhysicalInventoryCheck(
                        "c-nh", STOCK, nov05, Mass.ofKilograms(290L), EventAuthor.PRODUCER),
                List.of(),
                List.of(),
                profile,
                CALENDAR);
        assertEquals(CheckReconciliationStatus.NO_ELAPSED_CONSUMPTION_WINDOW, noHerdRes.status());
        assertEquals(-10_000L, noHerdRes.differenceGrams());
    }

    @Test
    void rejectsMismatchedStockKeyOrCheckBeforeAnchor() {
        LocalDate nov10 = LocalDate.of(2026, 11, 10);
        ConsumptionMetricProfile profile =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-fixo", nov10, EventAuthor.SELLER, 100L);
        StockKey other = new StockKey("cli-2", "prod-racao", "cocho-1");

        assertThrows(
                IllegalArgumentException.class,
                () -> PhysicalCheckReconciler.reconcile(
                        STOCK,
                        nov10,
                        Mass.ofKilograms(100L),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", other, nov10, Mass.ofKilograms(90L), EventAuthor.PRODUCER),
                        List.of(),
                        List.of(),
                        profile,
                        CALENDAR));

        assertThrows(
                IllegalArgumentException.class,
                () -> PhysicalCheckReconciler.reconcile(
                        STOCK,
                        nov10,
                        Mass.ofKilograms(100L),
                        new StockEvent.PhysicalInventoryCheck(
                                "c2", STOCK, nov10.minusDays(1L), Mass.ofKilograms(90L), EventAuthor.PRODUCER),
                        List.of(),
                        List.of(),
                        profile,
                        CALENDAR));
    }

    @Test
    void enforcesPositiveMinimumWidthWhenScalingNarrowAdLibitumRangeDownward() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        ConsumptionMetricProfile narrowAdLib = new ConsumptionMetricProfile(
                "m-narrow",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Faixa estreita",
                true,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(100L), Mass.ofGrams(101L)),
                        new IntakeFormula.ProportionalToWeight(
                                LiveWeightRate.ofMgPerKg(100L), LiveWeightRate.ofMgPerKg(101L)))));
        CheckReconciliationResult res = PhysicalCheckReconciler.reconcile(
                STOCK,
                nov01,
                Mass.ofKilograms(30L),
                new StockEvent.PhysicalInventoryCheck(
                        "c-narrow", STOCK, nov05, Mass.ofGrams(29_500L), EventAuthor.PRODUCER),
                List.of(),
                List.of(new HerdEvent.LotDeclared(
                        "h-narrow",
                        nov01,
                        "lote-n",
                        STOCK,
                        5,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER)),
                narrowAdLib,
                CALENDAR);
        assertEquals(CheckReconciliationStatus.RECALIBRATED, res.status());
        ConsumptionMetricProfile recal = res.recalibratedProfile().orElseThrow();
        // actual=500 g / projected=2000 g (0,25): 100 e 101 colapsam ambos para 25 -> guarda impõe 26
        WeightBracketRule bracket = recal.brackets().get(0);
        IntakeFormula.FixedPerHead watersFormula = (IntakeFormula.FixedPerHead) bracket.watersFormula();
        assertEquals(Mass.ofGrams(25L), watersFormula.minMass());
        assertEquals(Mass.ofGrams(26L), watersFormula.maxMass());
        var waters = recal.dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS);
        assertEquals(Mass.ofGrams(25L), waters.minPerHead());
        assertEquals(Mass.ofGrams(26L), waters.maxPerHead());

        IntakeFormula.ProportionalToWeight dryFormula = (IntakeFormula.ProportionalToWeight) bracket.dryFormula();
        assertEquals(LiveWeightRate.ofMgPerKg(25L), dryFormula.minRate());
        assertEquals(LiveWeightRate.ofMgPerKg(26L), dryFormula.maxRate());
    }
}
