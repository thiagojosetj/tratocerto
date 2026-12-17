package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class StockProjectionEngineTest {

    private static final StockKey KEY_FEED = new StockKey("cli-1", "prod-racao", "cocho-1");
    private static final StockKey KEY_MINERAL = new StockKey("cli-1", "prod-sal", "cocho-pasto");
    private static final StockKey KEY_OTHER_CLIENT = new StockKey("cli-2", "prod-sal", "cocho-1");
    private static final PackagingUnit SACK_30 = PackagingUnit.sack(30);
    private static final PackagingUnit SACK_40 = PackagingUnit.sack(40);
    private static final SeasonCalendar CALENDAR = SeasonCalendar.centralBrazilDefault();

    @Test
    void provesDayByDayIntegrationDivergesFromSimpleDivisionForGrowingHeifers() {
        // Caso real do §3.1: novilha de 200 kg com GMD de 0,8 kg/dia e consumo de 1% do PV/dia.
        LocalDate start = LocalDate.of(2026, 10, 1);
        ConsumptionMetricProfile profile =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("m-racao", start, EventAuthor.SELLER);
        List<StockEvent> stock = List.of(new StockEvent.StockDelivered(
                "d1", KEY_FEED, start, Mass.ofKilograms(240L), SACK_40, EventAuthor.SELLER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1",
                start,
                "novilhas",
                KEY_FEED,
                1,
                Mass.ofKilograms(200L),
                Mass.ofGrams(800L),
                EventAuthor.PRODUCER));

        ProjectionResult result = StockProjectionEngine.project(
                KEY_FEED, start, SACK_40, stock, herd, profile, CALENDAR, new ReorderPolicy(7, 3), 365);

        assertEquals(ProjectionStatus.PROJECTED, result.status());
        assertTrue(result.basis().projection());
        assertFalse(result.adLibitum());
        assertEquals(100, result.minDaysRemaining().orElseThrow());
        assertEquals(100, result.maxDaysRemaining().orElseThrow());
        assertEquals(start.plusDays(100L), result.earliestDepletionDate().orElseThrow());
        assertEquals(start.plusDays(90L), result.reorderDate().orElseThrow());
        assertEquals(ReorderAlertLevel.OK, result.alertLevel());
        assertEquals("Projeção: ≈100 dias", result.formatDaysRemainingPtBr());
        assertTrue(result.summaryNotePtBr().contains("Projeção: ≈100 dias (até 2027-01-09) — 1 cabeça,"));
        assertTrue(result.summaryNotePtBr().contains("Padrão de referência (aceito)"));
        assertEquals("6 sacos", result.basis().formattedStock().formatPtBr());
        assertEquals(MatterBasis.AS_FED, result.basis().matterBasis().orElseThrow());
        assertEquals("m-racao", result.basis().metricProfileId().orElseThrow());
        assertEquals(EventAuthor.SELLER, result.basis().metricAuthor().orElseThrow());
    }

    @Test
    void deductsProjectedConsumptionBetweenDeliveryAndFutureAsOfDate() {
        // Entrega em 01/11 (100 kg), 10 cabeças comendo 1 kg/cab/dia (10 kg/dia).
        // Sem entrada diária de trato, ao consultar em 06/11 (5 dias decorridos), restam 50 kg (5 dias).
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov06 = LocalDate.of(2026, 11, 6);
        LocalDate nov15 = LocalDate.of(2026, 11, 15);
        ConsumptionMetricProfile fixed1kg =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-1kg", nov01, EventAuthor.SELLER, 1_000L);
        List<StockEvent> stock = List.of(new StockEvent.StockDelivered(
                "d1", KEY_FEED, nov01, Mass.ofKilograms(100L), SACK_30, EventAuthor.SELLER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", KEY_FEED, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        ProjectionResult onNov06 = StockProjectionEngine.project(
                KEY_FEED, nov06, SACK_30, stock, herd, fixed1kg, CALENDAR, new ReorderPolicy(3, 2), 90);
        assertEquals(Mass.ofKilograms(50L), onNov06.basis().startingStock());
        assertEquals(5, onNov06.minDaysRemaining().orElseThrow());
        assertEquals(ReorderAlertLevel.REORDER_NOW, onNov06.alertLevel());

        // Em 15/11 (14 dias após entrega de 100 kg a 10 kg/dia), o saldo projetado já zerou -> DEPLETED!
        ProjectionResult onNov15 = StockProjectionEngine.project(
                KEY_FEED, nov15, SACK_30, stock, herd, fixed1kg, CALENDAR, new ReorderPolicy(3, 2), 90);
        assertEquals(Mass.ZERO, onNov15.basis().startingStock());
        assertEquals(0, onNov15.minDaysRemaining().orElseThrow());
        assertEquals(ReorderAlertLevel.DEPLETED, onNov15.alertLevel());
    }

    @Test
    void appliesSellerWeightBracketsAndClientOverrideAfterOlderPhysicalCheck() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov04 = LocalDate.of(2026, 11, 4);
        LocalDate nov06 = LocalDate.of(2026, 11, 6);
        ConsumptionMetricProfile reference =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("m-racao", nov01, EventAuthor.SELLER);

        // Vendedor customiza faixas em 01/11: [0, 220 kg) -> 1,0% PV; [220, +inf) -> 1,5% PV
        ConsumptionMetricProfile sellerProfile = reference.customizeBySeller(
                nov01,
                EventAuthor.SELLER,
                "Curva da loja por faixa de peso",
                Mass.ofGrams(1_000L),
                List.of(
                        new WeightBracketRule(
                                Mass.ZERO,
                                Mass.ofKilograms(220L),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(100L)),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(100L))),
                        WeightBracketRule.openEnded(
                                Mass.ofKilograms(220L),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(150L)),
                                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(150L)))));

        List<StockEvent> stock = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c-old", KEY_FEED, nov04, Mass.ofKilograms(23L), EventAuthor.PRODUCER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1",
                nov01,
                "lote-1",
                KEY_FEED,
                1,
                Mass.ofKilograms(215L),
                Mass.ofGrams(1_000L),
                EventAuthor.PRODUCER));

        ProjectionResult sellerRes = StockProjectionEngine.project(
                KEY_FEED,
                nov01,
                SACK_30,
                List.of(stock.get(0)),
                herd,
                sellerProfile,
                CALENDAR,
                new ReorderPolicy(3, 2),
                60);
        assertEquals(10, sellerRes.minDaysRemaining().orElseThrow());
        assertEquals(
                MetricSource.SELLER_METRIC, sellerRes.basis().metricSource().orElseThrow());
        assertEquals(2, sellerRes.basis().metricVersion().orElseThrow());

        // Sobrescrita no cliente em 06/11 (DEPOIS da conferência antiga de 04/11) deve passar a vigorar em 06/11!
        ConsumptionMetricProfile clientOverrideAfterCheck = sellerProfile.overrideForClient(
                nov06,
                EventAuthor.PRODUCER,
                "Cliente alterou dieta em 06/11 para 2,0% PV",
                Mass.ofGrams(1_000L),
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(200L)),
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(200L)))));

        ProjectionResult onNov06 = StockProjectionEngine.project(
                KEY_FEED,
                nov06,
                SACK_30,
                stock,
                herd,
                List.of(sellerProfile, clientOverrideAfterCheck),
                CALENDAR,
                new ReorderPolicy(3, 2),
                60);

        assertEquals(
                MetricSource.CLIENT_OVERRIDE, onNov06.basis().metricSource().orElseThrow());
        assertEquals(3, onNov06.basis().metricVersion().orElseThrow());
        assertEquals(EventAuthor.PRODUCER, onNov06.basis().metricAuthor().orElseThrow());

        // Métrica de vendedor editada após conferência também supera a conferência antiga
        ConsumptionMetricProfile sellerAfterCheck = sellerProfile.customizeBySeller(
                nov06,
                EventAuthor.SELLER,
                "Vendedor atualizou após conferência",
                Mass.ofGrams(1_000L),
                sellerProfile.brackets());
        ProjectionResult sellerWinsAfterCheck = StockProjectionEngine.project(
                KEY_FEED,
                nov06,
                SACK_30,
                stock,
                herd,
                List.of(sellerProfile, sellerAfterCheck),
                CALENDAR,
                new ReorderPolicy(3, 2),
                60);
        assertEquals(
                MetricSource.SELLER_METRIC,
                sellerWinsAfterCheck.basis().metricSource().orElseThrow());
        assertEquals(
                sellerAfterCheck,
                sellerWinsAfterCheck.basis().activeMetricProfile().orElseThrow());

        // Padrão de referência com data posterior NÃO derruba medição física anterior
        ConsumptionMetricProfile laterRef =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("m-racao", nov06, EventAuthor.SELLER);
        ProjectionResult measuredBeatsLaterRef = StockProjectionEngine.project(
                KEY_FEED,
                nov06,
                SACK_30,
                stock,
                herd,
                List.of(sellerProfile, laterRef),
                CALENDAR,
                new ReorderPolicy(3, 2),
                60);
        assertEquals(
                MetricSource.MEASURED_CHECK,
                measuredBeatsLaterRef.basis().metricSource().orElseThrow());
        assertEquals(
                MetricSource.MEASURED_CHECK,
                measuredBeatsLaterRef
                        .basis()
                        .activeMetricProfile()
                        .orElseThrow()
                        .source());

        // Segunda conferência no mesmo dia sem janela de consumo mantém activeMetricProfile medido ativo
        List<StockEvent> withSameDayCheck = new java.util.ArrayList<>(stock);
        withSameDayCheck.add(new StockEvent.PhysicalInventoryCheck(
                "z-check-same-day", KEY_FEED, nov04, Mass.ofKilograms(23L), EventAuthor.PRODUCER));
        ProjectionResult afterSameDayCheck = StockProjectionEngine.project(
                KEY_FEED,
                nov06,
                SACK_30,
                withSameDayCheck,
                herd,
                List.of(sellerProfile),
                CALENDAR,
                new ReorderPolicy(3, 2),
                60);
        assertEquals(
                CheckReconciliationStatus.NO_ELAPSED_CONSUMPTION_WINDOW,
                afterSameDayCheck.basis().lastReconciliation().orElseThrow().status());
        assertTrue(afterSameDayCheck
                .basis()
                .lastReconciliation()
                .orElseThrow()
                .recalibratedProfile()
                .isEmpty());
        assertEquals(
                MetricSource.MEASURED_CHECK,
                afterSameDayCheck.basis().activeMetricProfile().orElseThrow().source());

        // Sem métrica configurada, activeMetricProfile permanece vazio
        ProjectionResult withoutMetric = StockProjectionEngine.project(
                KEY_FEED, nov06, SACK_30, stock, herd, List.of(), CALENDAR, new ReorderPolicy(3, 2), 60);
        assertTrue(withoutMetric.basis().activeMetricProfile().isEmpty());

        // Mesma data de vigência: CLIENT_OVERRIDE (v1) deve vencer SELLER_METRIC (v5),
        // e na mesma origem/data a versão maior (v2) vence a menor (v1).
        ConsumptionMetricProfile highVersionSellerSameDay = new ConsumptionMetricProfile(
                "m-seller-v5",
                5,
                nov01,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "Métrica loja v5",
                false,
                MatterBasis.AS_FED,
                Mass.ofGrams(1_000L),
                sellerProfile.brackets());
        ConsumptionMetricProfile lowVersionClientSameDay = new ConsumptionMetricProfile(
                "m-client-v1",
                1,
                nov01,
                EventAuthor.SELLER,
                MetricSource.CLIENT_OVERRIDE,
                "Sobrescrita cliente v1",
                false,
                MatterBasis.AS_FED,
                Mass.ofGrams(1_000L),
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(200L)),
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(200L)))));
        ProjectionResult overrideWinsSameDateOverHigherSellerVersion = StockProjectionEngine.project(
                KEY_FEED,
                nov01,
                SACK_30,
                List.of(stock.get(0)),
                herd,
                List.of(lowVersionClientSameDay, highVersionSellerSameDay),
                CALENDAR,
                new ReorderPolicy(3, 2),
                60);
        assertEquals(
                MetricSource.CLIENT_OVERRIDE,
                overrideWinsSameDateOverHigherSellerVersion
                        .basis()
                        .metricSource()
                        .orElseThrow());
        assertEquals(
                "m-client-v1",
                overrideWinsSameDateOverHigherSellerVersion
                        .basis()
                        .metricProfileId()
                        .orElseThrow());

        ConsumptionMetricProfile lowVersionClientSameDayV2 = lowVersionClientSameDay.overrideForClient(
                nov01,
                EventAuthor.SELLER,
                "Sobrescrita cliente v2",
                Mass.ofGrams(1_000L),
                lowVersionClientSameDay.brackets());
        ProjectionResult newerVersionSameSourceWins = StockProjectionEngine.project(
                KEY_FEED,
                nov01,
                SACK_30,
                List.of(stock.get(0)),
                herd,
                List.of(lowVersionClientSameDayV2, lowVersionClientSameDay),
                CALENDAR,
                new ReorderPolicy(3, 2),
                60);
        assertEquals(2, newerVersionSameSourceWins.basis().metricVersion().orElseThrow());
    }

    @Test
    void calculatesAdLibitumRangeAndDrySeasonTransitionMidProjection() {
        LocalDate apr16 = LocalDate.of(2026, 4, 16);
        ConsumptionMetricProfile protein =
                ReferenceConsumptionDefaults.proteinSupplementAdLibitum("m-prot", apr16, EventAuthor.SELLER);

        List<StockEvent> stock = List.of(new StockEvent.StockDelivered(
                "d1", KEY_MINERAL, apr16, Mass.ofKilograms(150L), SACK_30, EventAuthor.SELLER));
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", apr16, "lote-pasto", KEY_MINERAL, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        ProjectionResult result = StockProjectionEngine.project(
                KEY_MINERAL, apr16, SACK_30, stock, herd, protein, CALENDAR, new ReorderPolicy(20, 5), 120);

        assertEquals(ProjectionStatus.PROJECTED, result.status());
        assertTrue(result.adLibitum());
        assertEquals(24, result.minDaysRemaining().orElseThrow());
        assertEquals(32, result.maxDaysRemaining().orElseThrow());
        assertEquals("Projeção: entre 24 e 32 dias", result.formatDaysRemainingPtBr());
        assertTrue(result.summaryNotePtBr().contains("Projeção: entre 24 e 32 dias — 10 cabeças, saldo 5 sacos,"));
        assertEquals(ReorderAlertLevel.REORDER_NOW, result.alertLevel());
        assertEquals(apr16.plusDays(24L), result.earliestDepletionDate().orElseThrow());
        assertEquals(apr16.plusDays(32L), result.latestDepletionDate().orElseThrow());
    }

    @Test
    void keepsRangeForAdLibitumAfterCheckAndDetectsPriorInconsistencyRegardlessOfSameDayOrder() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov05 = LocalDate.of(2026, 11, 5);
        LocalDate nov10 = LocalDate.of(2026, 11, 10);

        // 1. Ordem na mesma data: Check listado ANTES de Delivery em nov01 não gera falso positivo nem dupla contagem!
        ConsumptionMetricProfile fixed =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-core", nov01, EventAuthor.SELLER, 500L);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", KEY_FEED, 100, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));
        List<StockEvent> unorderedSameDay = List.of(
                new StockEvent.PhysicalInventoryCheck(
                        "c0", KEY_FEED, nov01, Mass.ofKilograms(900L), EventAuthor.PRODUCER),
                new StockEvent.StockDelivered(
                        "d0", KEY_FEED, nov01, Mass.ofKilograms(1_000L), SACK_30, EventAuthor.SELLER));
        ProjectionResult sameDayConsistent = StockProjectionEngine.project(
                KEY_FEED, nov01, SACK_30, unorderedSameDay, herd, fixed, CALENDAR, new ReorderPolicy(5, 2), 90);
        assertEquals(ProjectionStatus.PROJECTED, sameDayConsistent.status());
        assertEquals(Mass.ofKilograms(900L), sameDayConsistent.basis().startingStock());

        // 2. Compra antes da entrega não entra no saldo; entrega em nov10, conferência em nov15 vence projeção
        LocalDate nov15 = LocalDate.of(2026, 11, 15);
        List<StockEvent> eventsBeforeDelivery = List.of(
                new StockEvent.PurchaseOrdered(
                        "p1", KEY_FEED, nov01, nov10, Mass.ofKilograms(1_000L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov10, Mass.ofKilograms(1_000L), SACK_30, EventAuthor.SELLER));

        ProjectionResult onNov05 = StockProjectionEngine.project(
                KEY_FEED, nov05, SACK_30, eventsBeforeDelivery, herd, fixed, CALENDAR, new ReorderPolicy(5, 2), 90);
        assertEquals(Mass.ZERO, onNov05.basis().startingStock());
        assertEquals(0, onNov05.minDaysRemaining().orElseThrow());
        assertEquals(ReorderAlertLevel.DEPLETED, onNov05.alertLevel());

        List<StockEvent> eventsWithCheck = List.of(
                eventsBeforeDelivery.get(0),
                eventsBeforeDelivery.get(1),
                new StockEvent.PhysicalInventoryCheck(
                        "c1", KEY_FEED, nov15, Mass.ofKilograms(600L), EventAuthor.PRODUCER));
        ProjectionResult onNov15 = StockProjectionEngine.project(
                KEY_FEED, nov15, SACK_30, eventsWithCheck, herd, fixed, CALENDAR, new ReorderPolicy(5, 2), 90);
        assertEquals(Mass.ofKilograms(600L), onNov15.basis().startingStock());
        assertEquals(MetricSource.MEASURED_CHECK, onNov15.basis().metricSource().orElseThrow());
        assertEquals(nov15, onNov15.basis().lastPhysicalCheckDate().orElseThrow());
        assertEquals(7, onNov15.minDaysRemaining().orElseThrow());
        assertEquals(ReorderAlertLevel.REORDER_NOW, onNov15.alertLevel());

        // 3. Inconsistência anterior (nov05) NÃO é apagada por conferência posterior (nov10)!
        List<StockEvent> maskedInconsistencyEvents = List.of(
                new StockEvent.StockDelivered(
                        "da", KEY_FEED, nov01, Mass.ofKilograms(500L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c-bad", KEY_FEED, nov05, Mass.ofKilograms(600L), EventAuthor.PRODUCER),
                new StockEvent.PhysicalInventoryCheck(
                        "c-later", KEY_FEED, nov10, Mass.ofKilograms(100L), EventAuthor.PRODUCER));
        ProjectionResult preservesInconsistency = StockProjectionEngine.project(
                KEY_FEED,
                nov10,
                SACK_30,
                maskedInconsistencyEvents,
                herd,
                fixed,
                CALENDAR,
                new ReorderPolicy(5, 2),
                90);
        assertEquals(ProjectionStatus.UNRESOLVED_INCONSISTENCY, preservesInconsistency.status());
        assertEquals(
                CheckReconciliationStatus.INCONSISTENT_STOCK_INCREASE,
                preservesInconsistency
                        .basis()
                        .lastReconciliation()
                        .orElseThrow()
                        .status());

        // 4. Ad libitum após conferência física continua exibindo faixa mín–máx (e estoque até asOfDate em faixa)
        ConsumptionMetricProfile protein =
                ReferenceConsumptionDefaults.proteinSupplementAdLibitum("m-prot", nov01, EventAuthor.SELLER);
        List<StockEvent> adLibEvents = List.of(
                new StockEvent.StockDelivered(
                        "dl1", KEY_MINERAL, nov01, Mass.ofKilograms(100L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "cl1", KEY_MINERAL, nov05, Mass.ofKilograms(80L), EventAuthor.PRODUCER));
        List<HerdEvent> adLibHerd = List.of(new HerdEvent.LotDeclared(
                "hl1", nov01, "l-min", KEY_MINERAL, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));
        ProjectionResult adLibAfterCheck = StockProjectionEngine.project(
                KEY_MINERAL, nov10, SACK_30, adLibEvents, adLibHerd, protein, CALENDAR, new ReorderPolicy(3, 2), 60);
        assertEquals(ProjectionStatus.PROJECTED, adLibAfterCheck.status());
        assertTrue(adLibAfterCheck.adLibitum());
        assertTrue(adLibAfterCheck.formatDaysRemainingPtBr().startsWith("Projeção: entre "));
        // Entre nov01 e nov05 (4 dias): projetado médio 15 kg (3,75 kg/dia); medido 20 kg (5,0 kg/dia = +33,33%).
        // Faixa águas recalibrada (4/3): [1333 mg/kg, 2000 mg/kg] -> 4,0 a 6,0 kg/dia para 10 cab * 300 kg.
        // Saldo de 80 kg em nov05 após 5 dias até nov10:
        // minRemaining = 80 - 5*6,0 = 50,0 kg (1 saco e 20 kg); maxRemaining = 80 - 5*4,0 = 60,0 kg (2 sacos).
        assertEquals(Mass.ofKilograms(50L), adLibAfterCheck.basis().minStartingStock());
        assertEquals(Mass.ofKilograms(60L), adLibAfterCheck.basis().maxStartingStock());
        assertTrue(adLibAfterCheck.summaryNotePtBr().contains("saldo entre 1 saco e 20 kg e 2 sacos"));
    }

    @Test
    void handlesZeroHerdMissingMetricInconsistencyHorizonExceededZeroRateAndQueueSorting() {
        LocalDate today = LocalDate.of(2026, 11, 10);
        ConsumptionMetricProfile core =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-core", today, EventAuthor.SELLER, 100L);

        List<StockEvent> stockEvents = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, today, Mass.ofKilograms(300L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d2", KEY_MINERAL, today, Mass.ofKilograms(600L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d3", KEY_OTHER_CLIENT, today, Mass.ofKilograms(100L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c-bad", KEY_OTHER_CLIENT, today, Mass.ofKilograms(150L), EventAuthor.PRODUCER));

        List<HerdEvent> herdEvents = List.of(
                new HerdEvent.LotDeclared(
                        "h1",
                        today,
                        "lote-min",
                        KEY_MINERAL,
                        10,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.SELLER),
                new HerdEvent.LotDeclared(
                        "h2",
                        today,
                        "lote-other",
                        KEY_OTHER_CLIENT,
                        10,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.SELLER));

        ConsumptionMetricProfile adLibProfile =
                ReferenceConsumptionDefaults.mineralSaltAdLibitum("m-sal-nh", today, EventAuthor.SELLER);
        ProjectionResult noHerd = StockProjectionEngine.project(
                KEY_FEED, today, SACK_30, stockEvents, herdEvents, adLibProfile, CALENDAR, new ReorderPolicy(5, 2), 90);
        assertEquals(ProjectionStatus.NO_HERD_DECLARED, noHerd.status());
        assertTrue(noHerd.adLibitum());
        assertEquals("Sem projeção: rebanho não declarado", noHerd.formatDaysRemainingPtBr());
        assertEquals(ReorderAlertLevel.ATTENTION_REQUIRED, noHerd.alertLevel());
        assertEquals(
                "Atenção: pendente de dado ou resolução", noHerd.alertLevel().labelPtBr());

        ProjectionResult noMetric = StockProjectionEngine.project(
                KEY_MINERAL, today, SACK_30, stockEvents, herdEvents, List.of(), CALENDAR, new ReorderPolicy(5, 2), 90);
        assertEquals(ProjectionStatus.MISSING_CONSUMPTION_METRIC, noMetric.status());
        assertEquals(ReorderAlertLevel.ATTENTION_REQUIRED, noMetric.alertLevel());

        // Conferência exatamente igual ao disponível sem métrica não é inconsistência de aumento!
        List<StockEvent> equalCheckWithoutMetric = List.of(
                new StockEvent.StockDelivered(
                        "de1", KEY_FEED, today, Mass.ofKilograms(50L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "ce1", KEY_FEED, today, Mass.ofKilograms(50L), EventAuthor.PRODUCER));
        ProjectionResult consistentNoMetric = StockProjectionEngine.project(
                KEY_FEED,
                today,
                SACK_30,
                equalCheckWithoutMetric,
                List.of(new HerdEvent.LotDeclared(
                        "he1", today, "l-eq", KEY_FEED, 5, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.SELLER)),
                (ConsumptionMetricProfile) null,
                CALENDAR,
                new ReorderPolicy(5, 2),
                90);
        assertEquals(ProjectionStatus.MISSING_CONSUMPTION_METRIC, consistentNoMetric.status());

        ProjectionResult inconsistentNoMetric = StockProjectionEngine.project(
                KEY_OTHER_CLIENT,
                today,
                SACK_30,
                stockEvents,
                herdEvents,
                List.of(),
                CALENDAR,
                new ReorderPolicy(5, 2),
                90);
        assertEquals(ProjectionStatus.UNRESOLVED_INCONSISTENCY, inconsistentNoMetric.status());
        assertEquals(
                50_000L,
                inconsistentNoMetric.basis().lastReconciliation().orElseThrow().differenceGrams());

        // Histórico ativo antes da primeira métrica configurada também resulta em MISSING_CONSUMPTION_METRIC
        ConsumptionMetricProfile lateMetric =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-late", today, EventAuthor.SELLER, 100L);
        ProjectionResult missingPastMetric = StockProjectionEngine.project(
                KEY_MINERAL,
                today,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "d-early",
                        KEY_MINERAL,
                        today.minusDays(2L),
                        Mass.ofKilograms(100L),
                        SACK_30,
                        EventAuthor.SELLER)),
                List.of(new HerdEvent.LotDeclared(
                        "h-early",
                        today.minusDays(2L),
                        "l-early",
                        KEY_MINERAL,
                        10,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER)),
                lateMetric,
                CALENDAR,
                new ReorderPolicy(5, 2),
                30);
        assertEquals(ProjectionStatus.MISSING_CONSUMPTION_METRIC, missingPastMetric.status());

        // Entrega ocorre antes de haver rebanho e métrica (nov01..nov04 sem rebanho); rebanho + métrica entram em
        // nov05:
        // projeção em nov10 funciona normalmente (não falha por dia sem rebanho antes de nov05!)
        LocalDate nov01 = today.minusDays(9L);
        LocalDate nov05 = today.minusDays(5L);
        ConsumptionMetricProfile metricFromNov05 =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-nov05", nov05, EventAuthor.SELLER, 1_000L);
        ProjectionResult herdStartsLater = StockProjectionEngine.project(
                KEY_MINERAL,
                today,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "d-before-herd", KEY_MINERAL, nov01, Mass.ofKilograms(100L), SACK_30, EventAuthor.SELLER)),
                List.of(new HerdEvent.LotDeclared(
                        "h-later",
                        nov05,
                        "l-later",
                        KEY_MINERAL,
                        10,
                        Mass.ofKilograms(300L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER)),
                metricFromNov05,
                CALENDAR,
                new ReorderPolicy(3, 2),
                30);
        assertEquals(ProjectionStatus.PROJECTED, herdStartsLater.status());
        assertEquals(Mass.ofKilograms(50L), herdStartsLater.basis().startingStock());

        ProjectionResult inconsistent = StockProjectionEngine.project(
                KEY_OTHER_CLIENT, today, SACK_30, stockEvents, herdEvents, core, CALENDAR, new ReorderPolicy(5, 2), 90);
        assertEquals(ProjectionStatus.UNRESOLVED_INCONSISTENCY, inconsistent.status());
        assertFalse(inconsistent.adLibitum());
        assertEquals(ReorderAlertLevel.ATTENTION_REQUIRED, inconsistent.alertLevel());
        assertTrue(inconsistent.basis().lastReconciliation().isPresent());

        ProjectionResult boundaryOneDayHorizon = StockProjectionEngine.project(
                KEY_MINERAL,
                today,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "d-1exact", KEY_MINERAL, today, Mass.ofKilograms(1L), SACK_30, EventAuthor.SELLER)),
                herdEvents,
                core,
                CALENDAR,
                new ReorderPolicy(5, 2),
                1);
        assertEquals(ProjectionStatus.EXCEEDS_HORIZON, boundaryOneDayHorizon.status());

        ProjectionResult exceeds = StockProjectionEngine.project(
                KEY_MINERAL, today, SACK_30, stockEvents, herdEvents, core, CALENDAR, new ReorderPolicy(5, 2), 30);
        assertEquals(ProjectionStatus.EXCEEDS_HORIZON, exceeds.status());
        assertEquals("Projeção: estoque excede o horizonte máximo simulado", exceeds.formatDaysRemainingPtBr());
        assertTrue(exceeds.summaryNotePtBr().contains("20 sacos"));
        assertTrue(exceeds.summaryNotePtBr().contains("Padrão de referência (aceito)"));
        assertTrue(exceeds.summaryNotePtBr().contains("estoque ainda não conferido fisicamente"));
        assertEquals(ReorderAlertLevel.OK, exceeds.alertLevel());

        // Estoque zero com taxa 0 g/dia ainda deve ser DEPLETED (nunca EXCEEDS_HORIZON)
        IntakeFormula zeroFormula = IntakeFormula.FixedPerHead.fixed(Mass.ZERO);
        ConsumptionMetricProfile zeroMetric = new ConsumptionMetricProfile(
                "m-zero",
                1,
                today,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "taxa zero",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(Mass.ZERO, zeroFormula, zeroFormula)));
        ProjectionResult zeroStockZeroRate = StockProjectionEngine.project(
                KEY_MINERAL, today, SACK_30, List.of(), herdEvents, zeroMetric, CALENDAR, new ReorderPolicy(5, 2), 10);
        assertEquals(ReorderAlertLevel.DEPLETED, zeroStockZeroRate.alertLevel());
        assertEquals(0, zeroStockZeroRate.minDaysRemaining().orElseThrow());

        ProjectionResult depleted = StockProjectionEngine.project(
                KEY_MINERAL, today, SACK_30, List.of(), herdEvents, core, CALENDAR, new ReorderPolicy(5, 2), 30);
        assertEquals("Projeção: ≈0 dias", depleted.formatDaysRemainingPtBr());
        assertTrue(depleted.summaryNotePtBr().contains("Projeção: ≈0 dias (até 2026-11-10)"));
        assertTrue(depleted.summaryNotePtBr().contains("estoque ainda não conferido fisicamente"));

        ProjectionResult oneDayLeft = StockProjectionEngine.project(
                KEY_MINERAL,
                today,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "d-1day", KEY_MINERAL, today, Mass.ofKilograms(1L), SACK_30, EventAuthor.SELLER)),
                herdEvents,
                core,
                CALENDAR,
                new ReorderPolicy(5, 2),
                30);
        assertEquals("Projeção: ≈1 dia", oneDayLeft.formatDaysRemainingPtBr());
        assertTrue(oneDayLeft.summaryNotePtBr().contains("Projeção: ≈1 dia (até 2026-11-11)"));

        ProjectionResult urgentLater = StockProjectionEngine.project(
                KEY_MINERAL,
                today,
                SACK_30,
                List.of(new StockEvent.StockDelivered(
                        "d-small", KEY_MINERAL, today, Mass.ofKilograms(6L), SACK_30, EventAuthor.SELLER)),
                herdEvents,
                core,
                CALENDAR,
                new ReorderPolicy(5, 2),
                30);

        StockKey tieKeyA = new StockKey("cli-a", "prod-a", "cocho-a");
        StockKey tieKeyB = new StockKey("cli-a", "prod-a", "cocho-b");
        StockKey tieKeyC = new StockKey("cli-a", "prod-b", "cocho-a");
        StockKey tieKeyD = new StockKey("cli-b", "prod-a", "cocho-a");
        List<HerdEvent> tieHerd = List.of(
                new HerdEvent.LotDeclared(
                        "ha", today, "la", tieKeyA, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.SELLER),
                new HerdEvent.LotDeclared(
                        "hb", today, "lb", tieKeyB, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.SELLER),
                new HerdEvent.LotDeclared(
                        "hc", today, "lc", tieKeyC, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.SELLER),
                new HerdEvent.LotDeclared(
                        "hd", today, "ld", tieKeyD, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.SELLER));
        List<StockEvent> tieStocks = List.of(
                new StockEvent.StockDelivered("sa", tieKeyA, today, Mass.ofKilograms(4L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered("sb", tieKeyB, today, Mass.ofKilograms(4L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered("sc", tieKeyC, today, Mass.ofKilograms(4L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered("sd", tieKeyD, today, Mass.ofKilograms(4L), SACK_30, EventAuthor.SELLER));

        ProjectionResult pD = StockProjectionEngine.project(
                tieKeyD, today, SACK_30, tieStocks, tieHerd, core, CALENDAR, new ReorderPolicy(5, 2), 30);
        ProjectionResult pC = StockProjectionEngine.project(
                tieKeyC, today, SACK_30, tieStocks, tieHerd, core, CALENDAR, new ReorderPolicy(5, 2), 30);
        ProjectionResult pB = StockProjectionEngine.project(
                tieKeyB, today, SACK_30, tieStocks, tieHerd, core, CALENDAR, new ReorderPolicy(5, 2), 30);
        ProjectionResult pA = StockProjectionEngine.project(
                tieKeyA, today, SACK_30, tieStocks, tieHerd, core, CALENDAR, new ReorderPolicy(5, 2), 30);

        List<ProjectionResult> sorted =
                ReorderQueue.sortForSeller(List.of(exceeds, noMetric, urgentLater, depleted, pD, pC, pB, pA));
        assertEquals(ReorderAlertLevel.DEPLETED, sorted.get(0).alertLevel());
        assertEquals(tieKeyA, sorted.get(1).stockKey());
        assertEquals(tieKeyB, sorted.get(2).stockKey());
        assertEquals(tieKeyC, sorted.get(3).stockKey());
        assertEquals(tieKeyD, sorted.get(4).stockKey());
        assertEquals(KEY_MINERAL, sorted.get(5).stockKey());
        assertEquals(ReorderAlertLevel.ATTENTION_REQUIRED, sorted.get(6).alertLevel());
        assertEquals(ReorderAlertLevel.OK, sorted.get(7).alertLevel());
    }

    @Test
    void handlesMultipleDeliveriesMeasuredChecksOpenEndedAdLibitumAndRejectsDuplicateEventIds() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        LocalDate nov06 = LocalDate.of(2026, 11, 6);
        LocalDate nov10 = LocalDate.of(2026, 11, 10);

        ConsumptionMetricProfile fixed1kg =
                ReferenceConsumptionDefaults.fixedCorePerHead("m-1kg", nov01, EventAuthor.SELLER, 1_000L);
        List<HerdEvent> herd = List.of(new HerdEvent.LotDeclared(
                "h1", nov01, "lote-1", KEY_FEED, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        ConsumptionMetricProfile sellerFixed = fixed1kg.customizeBySeller(
                nov01,
                EventAuthor.SELLER,
                "Regra loja 1 kg/cab/dia",
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.FixedPerHead.fixed(Mass.ofKilograms(1L)),
                        IntakeFormula.FixedPerHead.fixed(Mass.ofKilograms(1L)))));
        List<StockEvent> events = List.of(
                new StockEvent.StockDelivered(
                        "d1", KEY_FEED, nov01, Mass.ofKilograms(50L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d1-same", KEY_FEED, nov01, Mass.ofKilograms(10L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d2", KEY_FEED, nov01.plusDays(1L), Mass.ofKilograms(40L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "d-other-key", KEY_OTHER_CLIENT, nov06, Mass.ofKilograms(99L), SACK_30, EventAuthor.SELLER),
                new StockEvent.PhysicalInventoryCheck(
                        "c2-ok", KEY_FEED, nov06, Mass.ofKilograms(25L), EventAuthor.PRODUCER),
                new StockEvent.StockDelivered(
                        "d-fut", KEY_FEED, nov10, Mass.ofKilograms(30L), SACK_30, EventAuthor.SELLER));

        ProjectionResult recalibratedProj = StockProjectionEngine.project(
                KEY_FEED, nov06, SACK_30, events, herd, sellerFixed, CALENDAR, new ReorderPolicy(2, 1), 30);
        assertEquals(ProjectionStatus.PROJECTED, recalibratedProj.status());
        assertEquals(
                MetricSource.MEASURED_CHECK,
                recalibratedProj.basis().metricSource().orElseThrow());
        assertEquals(
                1_500L,
                recalibratedProj
                        .basis()
                        .lastReconciliation()
                        .orElseThrow()
                        .measuredAvgGramsPerHeadPerDay()
                        .orElseThrow());
        assertEquals(1, recalibratedProj.minDaysRemaining().orElseThrow());
        assertTrue(recalibratedProj.summaryNotePtBr().contains("última conferência física em 2026-11-06"));

        // Quando perfil MEASURED_CHECK já é fornecido diretamente, não é autossincronizado contra si mesmo
        ConsumptionMetricProfile preMeasured2kg =
                fixed1kg.withMeasuredFixedPerHead(nov01, EventAuthor.SELLER, "medido 2 kg", Mass.ofKilograms(2L));
        ProjectionResult keepPreMeasured = StockProjectionEngine.project(
                KEY_FEED, nov06, SACK_30, events, herd, preMeasured2kg, CALENDAR, new ReorderPolicy(2, 1), 30);
        assertEquals("medido 2 kg", keepPreMeasured.basis().metricDescription().orElseThrow());
        assertTrue(keepPreMeasured.basis().lastReconciliation().isEmpty());

        // Ad libitum com horizonte curto onde minDays é atingido mas maxDays supera horizonte
        ConsumptionMetricProfile adLib =
                ReferenceConsumptionDefaults.proteinSupplementAdLibitum("m-prot", nov01, EventAuthor.SELLER);
        List<StockEvent> adLibSplit = List.of(
                new StockEvent.StockDelivered(
                        "da", KEY_MINERAL, nov01, Mass.ofKilograms(8L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "da-fut-1", KEY_MINERAL, nov01.plusDays(1L), Mass.ofKilograms(3L), SACK_30, EventAuthor.SELLER),
                new StockEvent.StockDelivered(
                        "da-fut-3",
                        KEY_MINERAL,
                        nov01.plusDays(3L),
                        Mass.ofKilograms(9L),
                        SACK_30,
                        EventAuthor.SELLER));
        List<HerdEvent> adLibHerd = List.of(new HerdEvent.LotDeclared(
                "ha", nov01, "l-min", KEY_MINERAL, 10, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));
        ProjectionResult openEndedAdLib = StockProjectionEngine.project(
                KEY_MINERAL, nov01, SACK_30, adLibSplit, adLibHerd, adLib, CALENDAR, new ReorderPolicy(1, 1), 4);
        assertEquals(ProjectionStatus.PROJECTED, openEndedAdLib.status());
        assertEquals(2, openEndedAdLib.minDaysRemaining().orElseThrow());
        assertTrue(openEndedAdLib.maxDaysRemaining().isEmpty());
        assertEquals("Projeção: a partir de 2 dias", openEndedAdLib.formatDaysRemainingPtBr());
        assertTrue(openEndedAdLib.summaryNotePtBr().contains("Projeção: a partir de 2 dias"));

        // ID duplicado em StockEvent é rejeitado
        StockEvent dupDelivery = new StockEvent.StockDelivered(
                "dup", KEY_FEED, nov01, Mass.ofKilograms(10L), SACK_30, EventAuthor.SELLER);
        assertThrows(
                IllegalArgumentException.class,
                () -> StockProjectionEngine.project(
                        KEY_FEED,
                        nov01,
                        SACK_30,
                        List.of(dupDelivery, dupDelivery),
                        herd,
                        fixed1kg,
                        CALENDAR,
                        new ReorderPolicy(2, 1),
                        10));
    }

    @Test
    void enforcesProjectionBasisAndResultInvariants() {
        ProjectionBasis validBasis = new ProjectionBasis(
                true,
                LocalDate.of(2026, 11, 1),
                10,
                Mass.ofKilograms(30L),
                Mass.ofKilograms(30L),
                FormattedStock.from(Mass.ofKilograms(30L), SACK_30),
                FormattedStock.from(Mass.ofKilograms(30L), SACK_30),
                java.util.Optional.empty(),
                java.util.Optional.empty(),
                java.util.Optional.empty(),
                java.util.Optional.empty(),
                java.util.Optional.empty(),
                java.util.Optional.empty(),
                java.util.Optional.empty(),
                java.util.Optional.empty(),
                java.util.Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProjectionBasis(
                        true,
                        LocalDate.of(2026, 11, 1),
                        10,
                        Mass.ZERO,
                        Mass.ZERO,
                        FormattedStock.from(Mass.ZERO, SACK_30),
                        FormattedStock.from(Mass.ZERO, SACK_30),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        null));

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProjectionBasis(
                        false,
                        LocalDate.of(2026, 11, 1),
                        10,
                        Mass.ZERO,
                        Mass.ZERO,
                        FormattedStock.from(Mass.ZERO, SACK_30),
                        FormattedStock.from(Mass.ZERO, SACK_30),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty()));

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProjectionBasis(
                        true,
                        LocalDate.of(2026, 11, 1),
                        10,
                        Mass.ofKilograms(40L),
                        Mass.ofKilograms(30L),
                        FormattedStock.from(Mass.ofKilograms(40L), SACK_30),
                        FormattedStock.from(Mass.ofKilograms(30L), SACK_30),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty()));

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProjectionResult(
                        KEY_FEED,
                        ProjectionStatus.PROJECTED,
                        ReorderAlertLevel.OK,
                        true,
                        java.util.Optional.of(10),
                        java.util.Optional.of(5),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        java.util.Optional.empty(),
                        validBasis,
                        "inválido"));

        assertThrows(IllegalArgumentException.class, () -> new ReorderPolicy(-1, 2));
        assertThrows(IllegalArgumentException.class, () -> new ReorderPolicy(2, -1));
    }
}
