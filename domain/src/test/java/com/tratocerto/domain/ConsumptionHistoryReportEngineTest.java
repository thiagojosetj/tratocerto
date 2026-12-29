package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ConsumptionHistoryReportEngineTest {

    private static final StockKey KEY_FEED = new StockKey("cli-1", "prod-racao", "cocho-1");
    private static final StockKey KEY_SAL = new StockKey("cli-1", "prod-sal", "cocho-pasto");
    private static final StockKey KEY_OTHER = new StockKey("cli-2", "prod-racao", "cocho-1");
    private static final PackagingUnit SACK_30 = PackagingUnit.sack(30);
    private static final PackagingUnit SACK_25 = PackagingUnit.sack(25);
    private static final SeasonCalendar CALENDAR = SeasonCalendar.centralBrazilDefault();

    @Test
    void comparesStoreProjectedClientDeclaredAndMeasuredUsingDayByDayGmd() {
        // 10 cabeças com peso inicial 200 kg e GMD 1,0 kg/dia em 10 dias (01/11 a 10/11 inclusive).
        // Peso diário: 200, 201, ..., 209 kg -> média 204,5 kg; soma dos pesos = 2.045 kg * 10 = 20.450 kg-dia.
        // Loja (SELLER_METRIC, 1,0% PV): 204.500 g = 6 sacos e 24,5 kg (2.045 g/cab/dia).
        // Cliente (CLIENT_OVERRIDE, 1,5% PV): 306.750 g = 10 sacos e 6,75 kg (3.068 g/cab/dia).
        // Entrega 01/11: 500 kg. Conferência 11/11: 250 kg -> Medido: 250 kg = 8 sacos e 10 kg (2.500 g/cab/dia).
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov11 = LocalDate.of(2026, 11, 11);
        LocalDate nov15 = LocalDate.of(2026, 11, 15);

        ConsumptionMetricProfile storeBase =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("store-racao", nov01, EventAuthor.SELLER);
        ConsumptionMetricProfile storeMetric = storeBase.customizeBySeller(
                nov01, EventAuthor.SELLER, "1,0% PV na loja", Mass.ofGrams(1_000L), storeBase.brackets());
        ConsumptionMetricProfile clientOverride = new ConsumptionMetricProfile(
                "client-racao",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.CLIENT_OVERRIDE,
                "1,5% PV acordado no lote",
                false,
                MatterBasis.AS_FED,
                Mass.ofGrams(1_000L),
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(150L)),
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(150L)))));
        // Perfil medido gerado por conferência não pode contaminar os pilares loja nem cliente
        ConsumptionMetricProfile measuredIgnored = storeMetric.withMeasuredFixedPerHead(
                nov11, EventAuthor.PRODUCER, "Medido 2,5 kg/cab/dia", Mass.ofGrams(2_500L));

        List<StockEvent> stock = List.of(
                new StockEvent.PurchaseOrdered(
                        "p1", KEY_FEED, nov01, nov01, Mass.ofKilograms(600L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(500L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov11, Mass.ofKilograms(250L), EventAuthor.PRODUCER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1",
                nov01,
                "lote-novilhas",
                KEY_FEED,
                10,
                Mass.ofKilograms(200L),
                Mass.ofGrams(1_000L),
                EventAuthor.PRODUCER));

        ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                KEY_FEED, nov15, SACK_30, stock, herd, List.of(storeMetric, clientOverride, measuredIgnored), CALENDAR);

        assertEquals(ConsumptionReportStatus.COMPLETE_MEASURED_HISTORY, report.status());
        assertFalse(report.hasUnresolvedInconsistency());
        assertEquals(1, report.measuredPeriodsCount());
        assertEquals(0, report.inconsistentPeriodsCount());
        assertEquals(0, report.incompletePeriodsCount());
        assertEquals(100L, report.totalMeasuredHeadDays());
        assertEquals(Mass.ofKilograms(250L), report.totalMeasuredMass().orElseThrow());
        assertEquals("8 sacos e 10 kg", report.formatTotalMeasuredPtBr());
        assertEquals("2,5 kg/cab/dia", report.formatOverallMeasuredPerHeadPtBr());
        assertEquals(Optional.of(nov01), report.firstStockEventDate());
        assertEquals(Optional.of(nov11), report.lastPhysicalCheckDate());

        ConsumptionComparisonPeriod closed = report.closedPeriods().get(0);
        assertEquals(ComparisonPeriodStatus.MEASURED, closed.status());
        assertFalse(closed.openPeriod());
        assertEquals(10L, closed.elapsedDays());
        assertEquals(10L, closed.activeHerdDays());
        assertEquals(100L, closed.headDays());
        assertEquals(
                Mass.ofGrams(204_500L), closed.storeProjected().minTotalMass().orElseThrow());
        assertEquals("Projeção: 6 sacos e 24,5 kg", closed.storeProjected().formatTotalPtBr());
        assertEquals("Projeção: 2,045 kg/cab/dia", closed.storeProjected().formatPerHeadPtBr());
        assertEquals(
                "Métrica do vendedor (v2 · Matéria natural (produto tal qual))",
                closed.storeProjected().formatSourceSummaryPtBr());
        assertEquals(
                Mass.ofGrams(306_750L), closed.clientDeclared().minTotalMass().orElseThrow());
        assertEquals("Projeção: 10 sacos e 6,75 kg", closed.clientDeclared().formatTotalPtBr());
        assertEquals("Projeção: 3,068 kg/cab/dia", closed.clientDeclared().formatPerHeadPtBr());
        assertEquals(
                "Sobrescrito/declarado no cliente (v1 · Matéria natural (produto tal qual))",
                closed.clientDeclared().formatSourceSummaryPtBr());
        assertEquals("8 sacos e 10 kg", closed.measured().formatConsumedPtBr());
        assertEquals("2,5 kg/cab/dia", closed.measured().formatPerHeadPtBr());

        ConsumptionVariance vsStore = closed.measuredVsStoreVariance().orElseThrow();
        assertEquals(ConsumptionVarianceStatus.ABOVE_PROJECTED, vsStore.status());
        assertFalse(vsStore.againstAdLibitumRange());
        assertEquals(45_500L, vsStore.differenceGrams());
        assertEquals(2_225L, vsStore.divergenceBasisPoints());
        assertEquals("+22,25% acima do projetado (+45,5 kg)", vsStore.summaryPtBr());

        ConsumptionVariance vsClient = closed.measuredVsClientVariance().orElseThrow();
        assertEquals(ConsumptionVarianceStatus.BELOW_PROJECTED, vsClient.status());
        assertEquals(-56_750L, vsClient.differenceGrams());
        assertEquals(-1_850L, vsClient.divergenceBasisPoints());
        assertEquals("-18,50% abaixo do projetado (-56,75 kg)", vsClient.summaryPtBr());

        assertEquals(PillarAvailability.AVAILABLE, report.storeAggregate().availability());
        assertEquals("Projeção: 6 sacos e 24,5 kg", report.storeAggregate().formatProjectedTotalPtBr());
        assertEquals("Projeção: 2,045 kg/cab/dia", report.storeAggregate().formatProjectedPerHeadPtBr());
        assertEquals("8 sacos e 10 kg", report.storeAggregate().formatComparableMeasuredTotalPtBr());
        assertEquals("2,5 kg/cab/dia", report.storeAggregate().formatComparableMeasuredPerHeadPtBr());
        assertEquals(
                "Métrica do vendedor (v2 · Matéria natural (produto tal qual))",
                report.storeAggregate().formatSourceSummaryPtBr());

        assertTrue(report.openPeriod().isPresent());
        ConsumptionComparisonPeriod open = report.openPeriod().get();
        assertTrue(open.openPeriod());
        assertEquals(ComparisonPeriodStatus.OPEN_AWAITING_CHECK, open.status());
        assertEquals(nov11, open.startDate());
        assertEquals(nov15, open.endDate());
        assertEquals(4L, open.elapsedDays());
        assertEquals(PillarAvailability.AWAITING_PHYSICAL_CHECK, open.measured().availability());
        assertEquals("Aguardando conferência física", open.measured().formatConsumedPtBr());
        assertEquals("—", open.measured().formatPerHeadPtBr());
    }

    @Test
    void evaluatesAdLibitumRangesAcrossSeasonTransitionWithoutCollapsingToSingleNumber() {
        // Transição seca (30/09) -> águas (01/10): 2 dias na seca + 2 dias nas águas = 4 dias, 10 cabeças = 40 cab-dia.
        // Sal mineral ad libitum (100g/cab/dia na seca? usando valores explícitos:
        // Seca: 80–120 g/cab/dia; Águas: 50–80 g/cab/dia).
        // Mínimo projetado = 10 * (2*80 + 2*50) = 2.600 g; Máximo projetado = 10 * (2*120 + 2*80) = 4.000 g.
        LocalDate sep29 = LocalDate.of(2026, 9, 29);
        LocalDate oct03 = LocalDate.of(2026, 10, 3);
        LocalDate oct07 = LocalDate.of(2026, 10, 7);

        ConsumptionMetricProfile adLibStore = new ConsumptionMetricProfile(
                "store-sal",
                1,
                sep29,
                EventAuthor.SELLER,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                "Sal mineral ad libitum sazonal",
                true,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(50L), Mass.ofGrams(80L)),
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(80L), Mass.ofGrams(120L)))));

        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", sep29, "pasto-1", KEY_SAL, 10, Mass.ofKilograms(400L), Mass.ZERO, EventAuthor.PRODUCER));

        // Período 1 (29/09 a 03/10): entrega 25 kg, sobra 21,5 kg -> medido 3.500 g (DENTRO da faixa 2.600–4.000 g)
        // Período 2 (03/10 a 07/10, só águas: 40*50=2.000 g a 40*80=3.200 g): entrega +5 kg (disp. 26,5 kg),
        // sobra 22,5 kg -> medido 4.000 g (ACIMA do máximo 3.200 g em +800 g = +25%)
        List<StockEvent> stock = List.of(
                new StockEvent.StockDelivered("d1", KEY_SAL, sep29, Mass.ofKilograms(25L), SACK_25, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_SAL, oct03, Mass.ofGrams(21_500L), EventAuthor.PRODUCER),
                new StockEvent.StockDelivered(
                        "d2", KEY_SAL, oct05(oct03), Mass.ofKilograms(5L), SACK_25, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c2", KEY_SAL, oct07, Mass.ofGrams(22_500L), EventAuthor.PRODUCER));

        ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                KEY_SAL, oct07, SACK_25, stock, herd, List.of(adLibStore), CALENDAR);

        assertEquals(2, report.measuredPeriodsCount());
        ConsumptionComparisonPeriod p1 = report.closedPeriods().get(0);
        assertTrue(p1.storeProjected().adLibitum());
        assertEquals("Projeção: entre 2,6 kg e 4 kg", p1.storeProjected().formatTotalPtBr());
        assertEquals("Projeção: 0,065 kg a 0,1 kg/cab/dia", p1.storeProjected().formatPerHeadPtBr());
        assertEquals(
                ConsumptionVarianceStatus.WITHIN_EXPECTED,
                p1.measuredVsStoreVariance().orElseThrow().status());
        assertTrue(p1.measuredVsStoreVariance().orElseThrow().againstAdLibitumRange());
        assertEquals(
                "Dentro da faixa projetada ad libitum",
                p1.measuredVsStoreVariance().orElseThrow().summaryPtBr());

        ConsumptionComparisonPeriod p2 = report.closedPeriods().get(1);
        assertEquals(
                ConsumptionVarianceStatus.ABOVE_PROJECTED,
                p2.measuredVsStoreVariance().orElseThrow().status());
        assertEquals(
                "+25% acima do máximo da faixa ad libitum (+800 g)",
                p2.measuredVsStoreVariance().orElseThrow().summaryPtBr());

        // Agregado loja: min = 2.600 + 2.000 = 4.600 g; max = 4.000 + 3.200 = 7.200 g; medido = 7.500 g (+4,17% acima)
        assertTrue(report.storeAggregate().anyAdLibitum());
        assertEquals("Projeção: entre 4,6 kg e 7,2 kg", report.storeAggregate().formatProjectedTotalPtBr());
        assertEquals(
                "+4,17% acima do máximo da faixa ad libitum (+300 g)",
                report.storeAggregate().variance().orElseThrow().summaryPtBr());

        // Também testa variação abaixo do mínimo ad libitum diretamente
        ConsumptionVariance below = ConsumptionVariance.between(1_500L, 2_000L, 3_200L, true);
        assertEquals(ConsumptionVarianceStatus.BELOW_PROJECTED, below.status());
        assertEquals("-25% abaixo do mínimo da faixa ad libitum (-500 g)", below.summaryPtBr());

        // E variação controlada exatamente no projetado (0%)
        ConsumptionVariance exact = ConsumptionVariance.between(5_000L, 5_000L, 5_000L, false);
        assertEquals(ConsumptionVarianceStatus.WITHIN_EXPECTED, exact.status());
        assertEquals("Exatamente no projetado (0%)", exact.summaryPtBr());
    }

    @Test
    void restrictsAggregateComparisonToComparablePeriodsOnlyAndHandlesPartialCoverage() {
        // Período 1 (01/11 a 06/11): somente métrica da loja vigente a partir de 03/11 -> cobertura parcial (3/5 dias).
        // Período 2 (06/11 a 11/11): loja v1 -> v2 em 08/11 + cliente override vigente desde 06/11.
        // Garante que o agregado da loja e do cliente só somam o Período 2 (25 kg medidos, nunca os 40 kg totais!).
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov03 = LocalDate.of(2026, 11, 3);
        LocalDate nov06 = LocalDate.of(2026, 11, 6);
        LocalDate nov08 = LocalDate.of(2026, 11, 8);
        LocalDate nov11 = LocalDate.of(2026, 11, 11);

        ConsumptionMetricProfile storeV1 =
                ReferenceConsumptionDefaults.fixedCorePerHead("store-fix", nov03, EventAuthor.SELLER, 1_000L);
        ConsumptionMetricProfile storeV2 = storeV1.customizeBySeller(
                nov08,
                EventAuthor.SELLER,
                "Ajuste v2 para 2 kg/cab/dia",
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_000L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_000L)))));
        ConsumptionMetricProfile clientOverride = new ConsumptionMetricProfile(
                "client-fix",
                1,
                nov06,
                EventAuthor.SELLER,
                MetricSource.CLIENT_OVERRIDE,
                "Sobrescrita 2,5 kg/cab/dia",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_500L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_500L)))));

        List<StockEvent> stock = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(60L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov06, Mass.ofKilograms(45L), EventAuthor.PRODUCER),
                new StockEvent.PhysicalInventoryCheck(
                        "c2", KEY_FEED, nov11, Mass.ofKilograms(20L), EventAuthor.PRODUCER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", KEY_FEED, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                KEY_FEED, nov11, SACK_30, stock, herd, List.of(storeV1, storeV2, clientOverride), CALENDAR);

        assertEquals(2, report.measuredPeriodsCount());
        // Total medido global: (60 - 45) + (45 - 20) = 15 + 25 = 40 kg
        assertEquals(Mass.ofKilograms(40L), report.totalMeasuredMass().orElseThrow());

        ConsumptionComparisonPeriod p1 = report.closedPeriods().get(0);
        assertEquals(PillarAvailability.PARTIAL_COVERAGE, p1.storeProjected().availability());
        assertEquals(3L, p1.storeProjected().coveredActiveDays());
        assertEquals(5L, p1.storeProjected().totalActiveDays());
        assertTrue(p1.measuredVsStoreVariance().isEmpty());
        assertEquals(PillarAvailability.NOT_DECLARED, p1.clientDeclared().availability());
        assertEquals("—", p1.storeProjected().formatPerHeadPtBr());
        assertEquals("Cobertura parcial no período", p1.storeProjected().formatTotalPtBr());

        ConsumptionComparisonPeriod p2 = report.closedPeriods().get(1);
        assertEquals(PillarAvailability.AVAILABLE, p2.storeProjected().availability());
        assertTrue(p2.storeProjected().multipleVersionsInPeriod());
        assertTrue(p2.storeProjected().formatSourceSummaryPtBr().contains("múltiplas versões no período"));
        // P2 loja: 2 dias * 2 cab * 1 kg + 3 dias * 2 cab * 2 kg = 4 + 12 = 16 kg
        assertEquals(Mass.ofKilograms(16L), p2.storeProjected().minTotalMass().orElseThrow());
        // P2 cliente: 5 dias * 2 cab * 2,5 kg = 25 kg -> exatamente no projetado (0%)!
        assertEquals(Mass.ofKilograms(25L), p2.clientDeclared().minTotalMass().orElseThrow());
        assertEquals(
                ConsumptionVarianceStatus.WITHIN_EXPECTED,
                p2.measuredVsClientVariance().orElseThrow().status());

        // Agregados têm apenas 1 de 2 períodos comparáveis (25 kg medidos, nunca 40 kg)
        assertEquals(
                PillarAvailability.PARTIAL_COVERAGE, report.storeAggregate().availability());
        assertEquals(1, report.storeAggregate().comparableMeasuredPeriods());
        assertEquals(2, report.storeAggregate().totalMeasuredPeriods());
        assertEquals(
                Mass.ofKilograms(25L),
                report.storeAggregate().comparableMeasuredMass().orElseThrow());
        assertEquals(
                Mass.ofKilograms(16L),
                report.storeAggregate().minProjectedMass().orElseThrow());

        assertEquals(
                PillarAvailability.PARTIAL_COVERAGE,
                report.clientDeclaredAggregate().availability());
        assertEquals(1, report.clientDeclaredAggregate().comparableMeasuredPeriods());
        assertEquals(
                Mass.ofKilograms(25L),
                report.clientDeclaredAggregate().comparableMeasuredMass().orElseThrow());
        assertEquals(
                ConsumptionVarianceStatus.WITHIN_EXPECTED,
                report.clientDeclaredAggregate().variance().orElseThrow().status());
    }

    @Test
    void handlesIncompleteDataNoHerdZeroDaysAndPurchaseOnlyWithoutFabricatingProjection() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);

        // 1. Apenas compra pendente -> PurchaseOrdered não soma estoque -> INSUFFICIENT_DATA
        ConsumptionHistoryReport purchaseOnly = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(new StockEvent.PurchaseOrdered(
                        "p1", KEY_FEED, nov01, nov05, Mass.ofKilograms(300L), SACK_30, EventAuthor.SELLER)),
                List.of(),
                List.of(),
                CALENDAR);
        assertEquals(ConsumptionReportStatus.INSUFFICIENT_DATA, purchaseOnly.status());
        assertEquals("Sem medição física", purchaseOnly.formatTotalMeasuredPtBr());
        assertEquals("—", purchaseOnly.formatOverallMeasuredPerHeadPtBr());
        assertEquals(
                PillarAvailability.NOT_CONFIGURED, purchaseOnly.storeAggregate().availability());
        assertEquals(
                PillarAvailability.NOT_DECLARED,
                purchaseOnly.clientDeclaredAggregate().availability());

        // 2. Entrega sem conferência e sem métrica -> OPEN_PROJECTION_ONLY com estados explícitos
        ConsumptionHistoryReport openOnly = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER)),
                List.of(new HerdEvent.LotDeclared(
                        "h1", nov01, "lote-1", KEY_FEED, 5, Mass.ofKilograms(250L), Mass.ZERO, EventAuthor.PRODUCER)),
                List.of(),
                CALENDAR);
        assertEquals(ConsumptionReportStatus.OPEN_PROJECTION_ONLY, openOnly.status());
        assertEquals(
                PillarAvailability.AWAITING_PHYSICAL_CHECK,
                openOnly.storeAggregate().availability());
        ConsumptionComparisonPeriod open = openOnly.openPeriod().orElseThrow();
        assertEquals(PillarAvailability.NOT_CONFIGURED, open.storeProjected().availability());
        assertEquals(PillarAvailability.NOT_DECLARED, open.clientDeclared().availability());

        // 3. Conferência no mesmo dia da entrega (ZERO_ELAPSED_DAYS) + período seguinte sem rebanho (NO_HERD_IN_PERIOD)
        ConsumptionHistoryReport noHerdAndSameDay = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c0", KEY_FEED, nov01, Mass.ofKilograms(90L), EventAuthor.PRODUCER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(80L), EventAuthor.PRODUCER)),
                List.of(),
                List.of(),
                CALENDAR);
        assertEquals(2, noHerdAndSameDay.incompletePeriodsCount());
        assertEquals(
                ComparisonPeriodStatus.ZERO_ELAPSED_DAYS,
                noHerdAndSameDay.closedPeriods().get(0).status());
        assertEquals(
                ComparisonPeriodStatus.NO_HERD_IN_PERIOD,
                noHerdAndSameDay.closedPeriods().get(1).status());
        assertEquals(ConsumptionReportStatus.OPEN_PROJECTION_ONLY, noHerdAndSameDay.status());
    }

    @Test
    void surfacesPhysicalInconsistenciesAndExcludesThemFromMeasuredTotals() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov04 = LocalDate.of(2026, 11, 4);
        LocalDate nov08 = LocalDate.of(2026, 11, 8);
        ConsumptionMetricProfile storeMetric =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-fix", nov01, EventAuthor.SELLER, 1_000L);

        // 1. Contagem maior que disponível -> INCONSISTENT_STOCK_INCREASE e período subsequente suspenso (L2-02)
        // + openPeriod suspenso com availability = INCONSISTENT
        LocalDate nov10 = LocalDate.of(2026, 11, 10);
        List<StockEvent> stock = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov04, Mass.ofKilograms(120L), EventAuthor.PRODUCER),
                new StockEvent.PhysicalInventoryCheck(
                        "c2", KEY_FEED, nov08, Mass.ofKilograms(70L), EventAuthor.PRODUCER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", KEY_FEED, 5, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                KEY_FEED, nov10, SACK_30, stock, herd, List.of(storeMetric), CALENDAR);

        assertEquals(ConsumptionReportStatus.UNRESOLVED_INCONSISTENCY, report.status());
        assertTrue(report.hasUnresolvedInconsistency());
        assertEquals(0, report.measuredPeriodsCount());
        assertEquals(2, report.inconsistentPeriodsCount());
        assertTrue(report.totalMeasuredMass().isEmpty());
        assertEquals(PillarAvailability.INCONSISTENT, report.storeAggregate().availability());
        assertEquals(
                ComparisonPeriodStatus.INCONSISTENT_STOCK_INCREASE,
                report.closedPeriods().get(0).status());
        assertEquals(
                ComparisonPeriodStatus.SUSPENDED_BY_PRIOR_INCONSISTENCY,
                report.closedPeriods().get(1).status());
        assertEquals(
                PillarAvailability.INCONSISTENT,
                report.closedPeriods().get(1).measured().availability());
        assertTrue(report.closedPeriods().get(1).measuredVsStoreVariance().isEmpty());
        assertEquals(
                PillarAvailability.INCONSISTENT,
                report.openPeriod().orElseThrow().measured().availability());

        // 2. Consumo zerado com rebanho ativo -> INCONSISTENT_ZERO_CONSUMPTION
        ConsumptionHistoryReport zeroConsReport = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "dz", KEY_FEED, nov01, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "cz", KEY_FEED, nov08, Mass.ofKilograms(90L), EventAuthor.PRODUCER)),
                herd,
                List.of(storeMetric),
                CALENDAR);
        assertEquals(
                ComparisonPeriodStatus.INCONSISTENT_ZERO_CONSUMPTION,
                zeroConsReport.closedPeriods().get(0).status());
        assertEquals(1, zeroConsReport.inconsistentPeriodsCount());
    }

    @Test
    void avoidsDoubleCountingAcrossLotTransfersAndOrdersReportsDeterministically() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov04 = LocalDate.of(2026, 11, 4);
        LocalDate nov07 = LocalDate.of(2026, 11, 7);
        ConsumptionMetricProfile storeMetric =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-fix", nov01, EventAuthor.SELLER, 1_000L);

        // 10 cabeças no lote A (KEY_FEED); em 04/11 transfere 4 cabeças para lote B (KEY_SAL) -> 6 cab em KEY_FEED.
        // Dias 01, 02, 03: 10 cab * 3 = 30 cab-dia. Dias 04, 05, 06: 6 cab * 3 = 18 cab-dia. Total = 48 cab-dia!
        List<HerdEvent> herd = List.of(
                new HerdEvent.LotDeclared(
                        "h1", nov01, "lote-a", KEY_FEED, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER),
                new HerdEvent.LotDeclared(
                        "h2", nov01, "lote-b", KEY_SAL, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER),
                new HerdEvent.AnimalsTransferred("h3", nov04, "lote-a", "lote-b", 4, EventAuthor.PRODUCER));
        List<StockEvent> stock = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(100L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov07, Mass.ofKilograms(52L), EventAuthor.PRODUCER));

        ConsumptionHistoryReport measured = ConsumptionHistoryReportEngine.generate(
                KEY_FEED, nov07, SACK_30, stock, herd, List.of(storeMetric), CALENDAR);
        assertEquals(48L, measured.totalMeasuredHeadDays());
        assertEquals(
                Mass.ofKilograms(48L),
                measured.storeAggregate().minProjectedMass().orElseThrow());
        assertEquals(
                ConsumptionVarianceStatus.WITHIN_EXPECTED,
                measured.storeAggregate().variance().orElseThrow().status());

        // Ordenação determinística: INCONSISTENCY > MEASURED (check mais recente primeiro) > OPEN > INSUFFICIENT
        ConsumptionHistoryReport inconsistent = ConsumptionHistoryReportEngine.generate(
                KEY_OTHER,
                nov07,
                SACK_30,
                List.of(new StockEvent.PhysicalInventoryCheck(
                        "cx", KEY_OTHER, nov04, Mass.ofKilograms(30L), EventAuthor.PRODUCER)),
                List.of(),
                List.of(),
                CALENDAR);
        ConsumptionHistoryReport insufficient =
                ConsumptionHistoryReportEngine.generate(KEY_SAL, nov07, SACK_25, List.of(), herd, List.of(), CALENDAR);

        List<ConsumptionHistoryReport> sorted =
                ConsumptionHistoryReportEngine.sortForReport(List.of(insufficient, measured, inconsistent));
        assertEquals(KEY_OTHER, sorted.get(0).stockKey());
        assertEquals(KEY_FEED, sorted.get(1).stockKey());
        assertEquals(KEY_SAL, sorted.get(2).stockKey());

        // Validações defensivas
        List<StockEvent> dupEvents = List.of(
                new StockEvent.StockDelivered(
                        "dup", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "dup", KEY_FEED, nov04, Mass.ofKilograms(10L), EventAuthor.PRODUCER));
        assertThrows(
                IllegalArgumentException.class,
                () -> ConsumptionHistoryReportEngine.generate(
                        KEY_FEED, nov07, SACK_30, dupEvents, herd, List.of(), CALENDAR));
        assertThrows(IllegalArgumentException.class, () -> ConsumptionVariance.between(100L, 200L, 150L, true));
    }

    @Test
    void coversFormattingBoundariesTieBreakersAndMixedTimelineEdgeCases() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov03 = LocalDate.of(2026, 11, 3);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        LocalDate nov08 = LocalDate.of(2026, 11, 8);
        LocalDate nov10 = LocalDate.of(2026, 11, 10);

        // Todos os rótulos dos novos enums e formatação de gramas zero/limite 999g vs 1000g
        for (ConsumptionReportStatus st : ConsumptionReportStatus.values()) {
            assertFalse(st.labelPtBr().isBlank());
        }
        for (ComparisonPeriodStatus st : ComparisonPeriodStatus.values()) {
            assertFalse(st.labelPtBr().isBlank());
        }
        for (PillarAvailability av : PillarAvailability.values()) {
            assertFalse(av.labelPtBr().isBlank());
        }
        for (ConsumptionVarianceStatus vs : ConsumptionVarianceStatus.values()) {
            assertFalse(vs.labelPtBr().isBlank());
        }
        assertEquals("0 kg", MetricPillarConsumption.formatGramsPerHead(0L));
        assertEquals("0,999 kg", MetricPillarConsumption.formatGramsPerHead(999L));
        assertEquals("1 kg", MetricPillarConsumption.formatGramsPerHead(1_000L));

        // Fronteiras exatas da faixa ad libitum e projeção zerada
        assertEquals(
                ConsumptionVarianceStatus.WITHIN_EXPECTED,
                ConsumptionVariance.between(2_000L, 2_000L, 3_000L, true).status());
        assertEquals(
                ConsumptionVarianceStatus.WITHIN_EXPECTED,
                ConsumptionVariance.between(3_000L, 2_000L, 3_000L, true).status());
        ConsumptionVariance zeroProjected = ConsumptionVariance.between(100L, 0L, 0L, false);
        assertEquals(0L, zeroProjected.divergenceBasisPoints());
        assertEquals("+100 g acima do projetado (base projetada 0 kg; % indefinido)", zeroProjected.summaryPtBr());

        // Múltiplas entregas na data inicial + entrega na data da conferência + eventos de outro estoque e futuro
        ConsumptionMetricProfile storeA =
                ReferenceConsumptionDefaults.fixedCorePerHead("store-a", nov03, EventAuthor.SELLER, 1_000L);
        ConsumptionMetricProfile storeB =
                ReferenceConsumptionDefaults.fixedCorePerHead("store-b", nov05, EventAuthor.SELLER, 2_000L);
        List<StockEvent> mixedStock = List.of(
                new StockEvent.StockDelivered(
                        "other-1", KEY_OTHER, nov01, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d2", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d3", KEY_FEED, nov05, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov05, Mass.ofKilograms(75L), EventAuthor.PRODUCER),
                new StockEvent.PhysicalInventoryCheck(
                        "future-check", KEY_FEED, nov10, Mass.ofKilograms(10L), EventAuthor.PRODUCER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", KEY_FEED, 5, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        // Corte em nov05 (asOfDate == lastCheckDate -> sem openPeriod), loja com cobertura parcial (nov03..nov05)
        ConsumptionHistoryReport partialReport = ConsumptionHistoryReportEngine.generate(
                KEY_FEED, nov05, SACK_30, mixedStock, herd, List.of(storeA, storeB), CALENDAR);
        assertTrue(partialReport.openPeriod().isEmpty());
        assertEquals(1, partialReport.measuredPeriodsCount());
        assertEquals(Mass.ofKilograms(15L), partialReport.totalMeasuredMass().orElseThrow());
        assertEquals(
                PillarAvailability.PARTIAL_COVERAGE,
                partialReport.storeAggregate().availability());
        assertEquals(
                "Cobertura parcial no período", partialReport.storeAggregate().formatProjectedTotalPtBr());
        assertEquals("—", partialReport.storeAggregate().formatProjectedPerHeadPtBr());
        assertEquals("—", partialReport.storeAggregate().formatComparableMeasuredTotalPtBr());
        assertEquals("—", partialReport.storeAggregate().formatComparableMeasuredPerHeadPtBr());
        assertTrue(partialReport.storeAggregate().formatSourceSummaryPtBr().contains("Cobertura parcial"));
        assertEquals(
                "Cobertura parcial no período",
                partialReport.summaryNotePtBr().contains("Loja: Cobertura parcial")
                        ? partialReport.storeAggregate().availability().labelPtBr()
                        : "");
        assertTrue(partialReport.summaryNotePtBr().contains("Cliente: Não declarada"));

        // Verifica troca de profileId diferente quando janela completa existe (05/11 a 08/11)
        List<StockEvent> multiProfileStock = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov03, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov08, Mass.ofKilograms(55L), EventAuthor.PRODUCER));
        ConsumptionHistoryReport multiProfileReport = ConsumptionHistoryReportEngine.generate(
                KEY_FEED, nov08, SACK_30, multiProfileStock, herd, List.of(storeA, storeB), CALENDAR);
        assertTrue(multiProfileReport.closedPeriods().get(0).storeProjected().multipleVersionsInPeriod());
        assertTrue(multiProfileReport.summaryNotePtBr().contains("Loja:"));

        // Inconsistência contendo texto de excedente e summaryNote de inconsistência
        ConsumptionHistoryReport incWithSurplus = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(60L), EventAuthor.PRODUCER)),
                herd,
                List.of(storeA),
                CALENDAR);
        assertTrue(incWithSurplus
                .closedPeriods()
                .get(0)
                .measured()
                .explanationPtBr()
                .contains("excedente de 30 kg"));
        assertTrue(incWithSurplus.summaryNotePtBr().contains("período(s) com inconsistência física"));
        assertEquals(
                "Suspenso por inconsistência física",
                incWithSurplus.closedPeriods().get(0).measured().formatConsumedPtBr());
        assertEquals("—", incWithSurplus.closedPeriods().get(0).measured().formatPerHeadPtBr());

        // Período fechado sem openPeriod (NO_HERD_IN_PERIOD em asOfDate == checkDate)
        ConsumptionHistoryReport closedNoOpen = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(20L), EventAuthor.PRODUCER)),
                List.of(),
                List.of(),
                CALENDAR);
        assertTrue(closedNoOpen.openPeriod().isEmpty());
        assertEquals(ConsumptionReportStatus.OPEN_PROJECTION_ONLY, closedNoOpen.status());
        assertTrue(closedNoOpen.summaryNotePtBr().contains("sem janela de consumo medido"));
        assertEquals(
                "Sem rebanho ativo declarado entre 2026-11-01 e 2026-11-05.",
                closedNoOpen.closedPeriods().get(0).storeProjected().formatSourceSummaryPtBr());

        // Desempates completos de sortForReport (mesmo status -> check mais recente -> clientId -> productId ->
        // troughId)
        StockKey k1 = new StockKey("cli-a", "prod-1", "cocho-1");
        StockKey k2 = new StockKey("cli-a", "prod-1", "cocho-2");
        StockKey k3 = new StockKey("cli-a", "prod-2", "cocho-1");
        StockKey k4 = new StockKey("cli-b", "prod-1", "cocho-1");
        ConsumptionHistoryReport rOlder = ConsumptionHistoryReportEngine.generate(
                k4,
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "da", k4, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "ca", k4, nov05, Mass.ofKilograms(20L), EventAuthor.PRODUCER)),
                List.of(new HerdEvent.LotDeclared(
                        "ha", nov01, "la", k4, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER)),
                List.of(),
                CALENDAR);
        ConsumptionHistoryReport rReallyOlder = ConsumptionHistoryReportEngine.generate(
                new StockKey("cli-0", "prod-0", "cocho-0"),
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d0",
                                new StockKey("cli-0", "prod-0", "cocho-0"),
                                nov01,
                                Mass.ofKilograms(30L),
                                SACK_30,
                                EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c0",
                                new StockKey("cli-0", "prod-0", "cocho-0"),
                                nov03,
                                Mass.ofKilograms(20L),
                                EventAuthor.PRODUCER)),
                List.of(new HerdEvent.LotDeclared(
                        "h0",
                        nov01,
                        "l0",
                        new StockKey("cli-0", "prod-0", "cocho-0"),
                        2,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER)),
                List.of(),
                CALENDAR);
        ConsumptionHistoryReport rNewer1 = ConsumptionHistoryReportEngine.generate(
                k1,
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "db", k1, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "cb", k1, nov05, Mass.ofKilograms(20L), EventAuthor.PRODUCER)),
                List.of(new HerdEvent.LotDeclared(
                        "hb", nov01, "lb", k1, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER)),
                List.of(),
                CALENDAR);
        ConsumptionHistoryReport rNewer2 = ConsumptionHistoryReportEngine.generate(
                k2,
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "dc", k2, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "cc", k2, nov05, Mass.ofKilograms(20L), EventAuthor.PRODUCER)),
                List.of(new HerdEvent.LotDeclared(
                        "hc", nov01, "lc", k2, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER)),
                List.of(),
                CALENDAR);
        ConsumptionHistoryReport rNewer3 = ConsumptionHistoryReportEngine.generate(
                k3,
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "dd", k3, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "cd", k3, nov05, Mass.ofKilograms(20L), EventAuthor.PRODUCER)),
                List.of(new HerdEvent.LotDeclared(
                        "hd", nov01, "ld", k3, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER)),
                List.of(),
                CALENDAR);
        List<ConsumptionHistoryReport> tieSorted =
                ConsumptionHistoryReportEngine.sortForReport(List.of(rOlder, rNewer2, rNewer3, rNewer1, rReallyOlder));
        assertEquals(k1, tieSorted.get(0).stockKey());
        assertEquals(k2, tieSorted.get(1).stockKey());
        assertEquals(k3, tieSorted.get(2).stockKey());
        assertEquals(k4, tieSorted.get(3).stockKey());
        assertEquals(
                new StockKey("cli-0", "prod-0", "cocho-0"), tieSorted.get(4).stockKey());
    }

    @Test
    void coversSameDateMetricPrecedenceZeroDayCheckAndAllAggregateSummaryBranches() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov03 = LocalDate.of(2026, 11, 3);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        LocalDate nov07 = LocalDate.of(2026, 11, 7);

        // 1. Mesmo effectiveDate E mesma versão (1): SELLER_METRIC vence REFERENCE_DEFAULT_ACCEPTED pela precedência
        ConsumptionMetricProfile refDefault =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-ref", nov01, EventAuthor.SELLER, 1_000L);
        ConsumptionMetricProfile sellerSameDay = new ConsumptionMetricProfile(
                "m-sel-same-v1",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Regra loja 2 kg/cab/dia",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_000L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(2_000L)))));
        ConsumptionMetricProfile clientPartial = new ConsumptionMetricProfile(
                "c-part",
                1,
                nov03,
                EventAuthor.SELLER,
                MetricSource.CLIENT_OVERRIDE,
                "Cliente parcial",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_500L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_500L)))));

        // Entrega e check no mesmo dia inicial (nov01) + período fechado (nov01->nov05) + período aberto com remoção
        // total em nov06
        List<StockEvent> stock = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(60L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c0", KEY_FEED, nov01, Mass.ofKilograms(60L), EventAuthor.PRODUCER),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov05, Mass.ofKilograms(44L), EventAuthor.PRODUCER));
        List<HerdEvent> herd = List.of(
                new HerdEvent.LotDeclared(
                        "h1", nov01, "lote-1", KEY_FEED, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER),
                new HerdEvent.AnimalsRemoved("h2", nov05, "lote-1", 2, "Venda total", EventAuthor.PRODUCER));

        // Passa sellerSameDay antes de refDefault para garantir que sort pela precedência é que decide
        ConsumptionHistoryReport report = ConsumptionHistoryReportEngine.generate(
                KEY_FEED, nov07, SACK_30, stock, herd, List.of(sellerSameDay, refDefault, clientPartial), CALENDAR);
        assertEquals(2, report.closedPeriods().size());
        assertEquals(
                ComparisonPeriodStatus.ZERO_ELAPSED_DAYS,
                report.closedPeriods().get(0).status());
        assertEquals(
                ComparisonPeriodStatus.MEASURED, report.closedPeriods().get(1).status());
        // Loja em nov01..nov05: 2 cab * 4 dias * 2 kg = 16 kg -> medido = 60 - 44 = 16 kg (0%)
        assertEquals(
                Mass.ofKilograms(16L),
                report.closedPeriods().get(1).storeProjected().minTotalMass().orElseThrow());
        assertEquals(
                MetricSource.SELLER_METRIC,
                report.closedPeriods()
                        .get(1)
                        .storeProjected()
                        .appliedMetricSource()
                        .orElseThrow());
        assertFalse(report.storeAggregate().anyAdLibitum());
        assertFalse(report.storeAggregate().multipleVersions());
        assertEquals(
                "Comparável em todos os 1 período(s) medido(s).",
                report.storeAggregate().notePtBr());
        assertEquals(
                PillarAvailability.PARTIAL_COVERAGE,
                report.clientDeclaredAggregate().availability());
        assertTrue(report.clientDeclaredAggregate().notePtBr().contains("Cobertura parcial nos períodos medidos"));
        assertTrue(report.summaryNotePtBr().contains("Loja: Exatamente no projetado (0%)"));
        assertTrue(report.summaryNotePtBr().contains("Cliente: Cobertura parcial no período"));

        // Período aberto sem rebanho ativo após saída total em nov05
        ConsumptionComparisonPeriod openNoHerd = report.openPeriod().orElseThrow();
        assertEquals(ComparisonPeriodStatus.NO_HERD_IN_PERIOD, openNoHerd.status());
        assertEquals(
                PillarAvailability.NO_HERD_IN_PERIOD,
                openNoHerd.storeProjected().availability());
        assertEquals(
                PillarAvailability.NO_HERD_IN_PERIOD,
                openNoHerd.clientDeclared().availability());

        // 2. Período aberto com parte dos dias sem rebanho (saída de animais no meio da janela aberta)
        List<HerdEvent> partialOpenHerd = List.of(
                new HerdEvent.LotDeclared(
                        "hp1", nov01, "lote-p", KEY_FEED, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER),
                new HerdEvent.AnimalsRemoved("hp2", nov03, "lote-p", 2, "Venda", EventAuthor.PRODUCER));
        ConsumptionHistoryReport openPartialHerd = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "dp1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER)),
                partialOpenHerd,
                List.of(sellerSameDay),
                CALENDAR);
        assertEquals(ConsumptionReportStatus.OPEN_PROJECTION_ONLY, openPartialHerd.status());
        assertEquals(2L, openPartialHerd.openPeriod().orElseThrow().activeHerdDays());
        assertEquals(4L, openPartialHerd.openPeriod().orElseThrow().elapsedDays());
        assertEquals(
                PillarAvailability.AWAITING_PHYSICAL_CHECK,
                openPartialHerd.storeAggregate().availability());
        assertTrue(openPartialHerd.storeAggregate().notePtBr().contains("Acompanhe".toLowerCase())
                || openPartialHerd.storeAggregate().notePtBr().contains("acompanhe"));
        assertTrue(openPartialHerd.clientDeclaredAggregate().notePtBr().contains("acompanhe"));
        assertTrue(openPartialHerd.summaryNotePtBr().contains("período em aberto desde 2026-11-01 (4 dia(s))"));

        // 3. Relatório só com período fechado sem rebanho (sem openPeriod): verificar notePtBr dos agregados
        ConsumptionHistoryReport closedOnlyNoHerd = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "dn1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "cn1", KEY_FEED, nov05, Mass.ofKilograms(25L), EventAuthor.PRODUCER)),
                List.of(),
                List.of(),
                CALENDAR);
        assertEquals(
                "Sem períodos medidos com métrica da loja vigente.",
                closedOnlyNoHerd.storeAggregate().notePtBr());
        assertEquals(
                "Sem períodos medidos com sobrescrita do cliente vigente.",
                closedOnlyNoHerd.clientDeclaredAggregate().notePtBr());

        // 4. Relatório com inconsistência: verificar notePtBr de storeAggregate e clientDeclaredAggregate
        ConsumptionHistoryReport incReport = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(new StockEvent.PhysicalInventoryCheck(
                        "ci1", KEY_FEED, nov03, Mass.ofKilograms(10L), EventAuthor.PRODUCER)),
                List.of(),
                List.of(),
                CALENDAR);
        assertEquals(
                "Agregado suspenso até resolução da inconsistência física pendente.",
                incReport.storeAggregate().notePtBr());
        assertEquals(
                "Agregado suspenso até resolução da inconsistência física pendente.",
                incReport.clientDeclaredAggregate().notePtBr());

        // 5. Loja e cliente sem cobertura em período medido (NOT_CONFIGURED / NOT_DECLARED) -> verificar notePtBr
        ConsumptionHistoryReport noMetricMeasured = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "dm1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "cm1", KEY_FEED, nov05, Mass.ofKilograms(20L), EventAuthor.PRODUCER)),
                List.of(new HerdEvent.LotDeclared(
                        "hm1", nov01, "lm1", KEY_FEED, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER)),
                List.of(),
                CALENDAR);
        assertTrue(noMetricMeasured.storeAggregate().notePtBr().contains("Nenhuma métrica da loja"));
        assertTrue(noMetricMeasured.clientDeclaredAggregate().notePtBr().contains("Nenhuma sobrescrita"));
    }

    @Test
    void enforcesMixedHistoryInconsistencyBoundaryMixedMatterBasisAndPartialCoverageTransparency() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov03 = LocalDate.of(2026, 11, 3);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        LocalDate nov08 = LocalDate.of(2026, 11, 8);
        LocalDate nov10 = LocalDate.of(2026, 11, 10);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", KEY_FEED, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        // 1. Histórico misto: Período 1 MEASURED (nov01..nov05) -> Período 2 INCONSISTENT_STOCK_INCREASE (nov05..nov08)
        //    -> Período 3 SUSPENDED_BY_PRIOR_INCONSISTENCY (nov08..nov10). Apenas Período 1 entra no agregado!
        ConsumptionMetricProfile storeV1 =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-mix", nov01, EventAuthor.SELLER, 1_000L);
        ConsumptionHistoryReport mixedInconsistency = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov10,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(100L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(90L), EventAuthor.PRODUCER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c2", KEY_FEED, nov08, Mass.ofKilograms(110L), EventAuthor.PRODUCER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c3", KEY_FEED, nov10, Mass.ofKilograms(80L), EventAuthor.PRODUCER)),
                herd,
                List.of(storeV1),
                CALENDAR);
        assertEquals(ConsumptionReportStatus.UNRESOLVED_INCONSISTENCY, mixedInconsistency.status());
        assertEquals(1, mixedInconsistency.measuredPeriodsCount());
        assertEquals(2, mixedInconsistency.inconsistentPeriodsCount());
        assertEquals(
                Mass.ofKilograms(10L), mixedInconsistency.totalMeasuredMass().orElseThrow());
        assertEquals(1, mixedInconsistency.storeAggregate().comparableMeasuredPeriods());
        assertEquals(
                Mass.ofKilograms(8L),
                mixedInconsistency.storeAggregate().minProjectedMass().orElseThrow());

        // 2. Entrega na própria asOfDate sem conferência (openPeriod vazio, closedPeriods vazio) -> INSUFFICIENT_DATA
        ConsumptionHistoryReport deliveredOnAsOf = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov01,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "d-same", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER)),
                herd,
                List.of(storeV1),
                CALENDAR);
        assertEquals(ConsumptionReportStatus.INSUFFICIENT_DATA, deliveredOnAsOf.status());
        assertTrue(deliveredOnAsOf.openPeriod().isEmpty());

        // 3. Mistura de MatterBasis (AS_FED -> DRY_MATTER) dentro de um período e entre períodos -> MIXED_MATTER_BASIS
        ConsumptionMetricProfile dryMetric = new ConsumptionMetricProfile(
                "m-dry",
                1,
                nov03,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Base seca",
                false,
                MatterBasis.DRY_MATTER,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_500L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_500L)))));
        ConsumptionHistoryReport mixedInsidePeriod = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(60L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(50L), EventAuthor.PRODUCER)),
                herd,
                List.of(storeV1, dryMetric),
                CALENDAR);
        MetricPillarConsumption mixedPillar =
                mixedInsidePeriod.closedPeriods().get(0).storeProjected();
        assertEquals(PillarAvailability.MIXED_MATTER_BASIS, mixedPillar.availability());
        assertTrue(mixedPillar.formatSourceSummaryPtBr().contains("Matéria natural e Matéria seca"));
        assertEquals(
                PillarAvailability.MIXED_MATTER_BASIS,
                mixedInsidePeriod.storeAggregate().availability());

        // Mistura de MatterBasis entre dois períodos distintos (Período 1 AS_FED, Período 2 DRY_MATTER)
        ConsumptionMetricProfile dryFromNov05 = new ConsumptionMetricProfile(
                "m-dry-2",
                1,
                nov05,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Base seca P2",
                false,
                MatterBasis.DRY_MATTER,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_500L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_500L)))));
        ConsumptionHistoryReport mixedAcrossPeriods = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(80L), EventAuthor.PRODUCER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c2", KEY_FEED, nov08, Mass.ofKilograms(70L), EventAuthor.PRODUCER)),
                herd,
                List.of(storeV1, dryFromNov05),
                CALENDAR);
        assertEquals(
                PillarAvailability.MIXED_MATTER_BASIS,
                mixedAcrossPeriods.storeAggregate().availability());

        // 4. Múltiplas versões/origens entre períodos e alternância ad libitum (true -> false) com mesma MatterBasis
        ConsumptionMetricProfile adLibP1 = new ConsumptionMetricProfile(
                "m-adlib",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                "AdLib P1",
                true,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(800L), Mass.ofGrams(1_200L)),
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(800L), Mass.ofGrams(1_200L)))));
        ConsumptionMetricProfile ctrlP2 = new ConsumptionMetricProfile(
                "m-ctrl",
                1,
                nov05,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Ctrl P2",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_000L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_000L)))));
        ConsumptionHistoryReport multiVersionAndAdLib = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov08,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(90L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(82L), EventAuthor.PRODUCER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c2", KEY_FEED, nov08, Mass.ofKilograms(76L), EventAuthor.PRODUCER)),
                herd,
                List.of(adLibP1, ctrlP2),
                CALENDAR);
        assertTrue(multiVersionAndAdLib.storeAggregate().anyAdLibitum());
        assertTrue(multiVersionAndAdLib.storeAggregate().multipleVersions());
        assertTrue(
                multiVersionAndAdLib.storeAggregate().formatSourceSummaryPtBr().contains("múltiplas versões/origens"));
    }

    private static LocalDate oct05(LocalDate oct03) {
        return oct03.plusDays(2L);
    }

    @Test
    void coversDomainMathBoundariesProfileIdTieBreakerAndCompleteSummaryWithoutStoreVariance() {
        assertEquals(0L, DomainMathSupport.computeDivergenceBasisPoints(100L, 0L));
        assertEquals(0L, DomainMathSupport.computeDivergenceBasisPoints(100L, -10L));
        assertEquals(0L, DomainMathSupport.computeDivergenceBasisPoints(100L, 100L));
        assertEquals(500L, DomainMathSupport.computeDivergenceBasisPoints(105L, 100L));
        assertEquals(-500L, DomainMathSupport.computeDivergenceBasisPoints(95L, 100L));
        assertEquals(3L, DomainMathSupport.computeDivergenceBasisPoints(10_003L, 10_000L));
        assertEquals(50L, DomainMathSupport.computeDivergenceBasisPoints(201L, 200L));
        assertEquals(-50L, DomainMathSupport.computeDivergenceBasisPoints(199L, 200L));
        assertEquals(1L, DomainMathSupport.computeDivergenceBasisPoints(20_001L, 20_000L));
        assertEquals(-1L, DomainMathSupport.computeDivergenceBasisPoints(19_999L, 20_000L));
        assertThrows(
                ArithmeticException.class, () -> DomainMathSupport.computeDivergenceBasisPoints(Long.MAX_VALUE, 1L));
        assertEquals(2L, DomainMathSupport.roundedDivide(3L, 2L));
        assertThrows(ArithmeticException.class, () -> DomainMathSupport.roundedDivide(Long.MAX_VALUE, 2L));

        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h-tie", nov01, "lote-tie", KEY_FEED, 2, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        // Mesmo effectiveDate, mesma source e mesma version (1): profileId "p-b" vence "p-a" por ordem lexical
        ConsumptionMetricProfile pA = new ConsumptionMetricProfile(
                "p-a",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Regra A",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(500L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(500L)))));
        ConsumptionMetricProfile pB = new ConsumptionMetricProfile(
                "p-b",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Regra B",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_000L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(1_000L)))));
        ConsumptionHistoryReport tied = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(22L), EventAuthor.PRODUCER)),
                herd,
                List.of(pB, pA),
                CALENDAR);
        assertEquals(
                "p-b",
                tied.closedPeriods().get(0).storeProjected().appliedProfileId().orElseThrow());

        // COMPLETE_MEASURED_HISTORY sem nenhuma métrica da loja usa disponibilidade no summaryNotePtBr
        ConsumptionHistoryReport noStoreMetric = ConsumptionHistoryReportEngine.generate(
                KEY_FEED,
                nov05,
                SACK_30,
                List.of(
                        new StockEvent.StockDelivered(
                                "d1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                        new StockEvent.PhysicalInventoryCheck(
                                "c1", KEY_FEED, nov05, Mass.ofKilograms(22L), EventAuthor.PRODUCER)),
                herd,
                List.of(),
                CALENDAR);
        assertEquals(ConsumptionReportStatus.COMPLETE_MEASURED_HISTORY, noStoreMetric.status());
        assertTrue(noStoreMetric.summaryNotePtBr().contains("Loja: Não configurada / não aceita"));
        assertTrue(noStoreMetric.summaryNotePtBr().contains("Cliente: Não declarada no cliente"));
        assertEquals(
                "Nenhuma métrica da loja ou padrão aceito cobriu integralmente os períodos medidos.",
                noStoreMetric.storeAggregate().notePtBr());
    }
}
