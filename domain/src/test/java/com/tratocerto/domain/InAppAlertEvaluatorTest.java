package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class InAppAlertEvaluatorTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 11, 10);
    private static final PackagingUnit SACK_30 = PackagingUnit.sack(30);
    private static final StockKey KEY_A = new StockKey("cli-a", "prod-1", "cocho-1");
    private static final StockKey KEY_B = new StockKey("cli-b", "prod-1", "cocho-1");

    @Test
    void returnsEmptyWhenProjectedDaysExceedThresholdAndTriggersAtExactBoundary() {
        ReorderPolicy policy = new ReorderPolicy(5, 2);
        ProjectionBasis basis = sampleBasis(120_000L, 40);

        ProjectionResult safeResult = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.OK,
                false,
                Optional.of(8),
                Optional.of(8),
                Optional.of(AS_OF.plusDays(8)),
                Optional.of(AS_OF.plusDays(8)),
                Optional.of(AS_OF.plusDays(1)),
                basis,
                "Projeção: ≈8 dias");
        assertTrue(InAppAlertEvaluator.evaluate(safeResult, policy).isEmpty());

        ProjectionResult boundaryResult = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.REORDER_NOW,
                false,
                Optional.of(7),
                Optional.of(7),
                Optional.of(AS_OF.plusDays(7)),
                Optional.of(AS_OF.plusDays(7)),
                Optional.empty(),
                basis,
                "Projeção: ≈7 dias");
        InAppAlert alert = InAppAlertEvaluator.evaluate(boundaryResult, policy).orElseThrow();
        assertEquals(InAppAlertCategory.REORDER_POINT_REACHED, alert.category());
        assertEquals(ReorderAlertLevel.REORDER_NOW, alert.alertLevel());
        assertTrue(alert.category().isReorderTrigger());
        assertEquals("Projeção: ≈7 dias", alert.formatDaysRemainingPtBr());
        assertEquals("Projeção: ≈7 dias — ponto de reposição atingido", alert.headlinePtBr());
        assertEquals(AS_OF, alert.reorderDate().orElseThrow());
        assertEquals("Entrega 5 d + folga 2 d = 7 dias", alert.formatReorderWindowPtBr());
        assertTrue(alert.triggerBasisPtBr().contains("7 dias ≤ entrega (5 d) + folga (2 d) = 7 d."));
        assertEquals("REORDER|CTRL|2026-11-17|2026-11-17|2026-11-10|N|M2v1|5+2", alert.conditionFingerprint());

        // L2-07: política do parâmetro prevalece mesmo se result.reorderDate() vier desatualizado
        ReorderPolicy updatedPolicy = new ReorderPolicy(6, 2);
        ProjectionResult stalePolicyResult = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.REORDER_NOW,
                false,
                Optional.of(7),
                Optional.of(7),
                Optional.of(AS_OF.plusDays(7)),
                Optional.of(AS_OF.plusDays(7)),
                Optional.of(AS_OF.plusDays(2)),
                basis,
                "Projeção: ≈7 dias");
        InAppAlert recalculated =
                InAppAlertEvaluator.evaluate(stalePolicyResult, updatedPolicy).orElseThrow();
        assertEquals(AS_OF.minusDays(1), recalculated.reorderDate().orElseThrow());
    }

    @Test
    void handlesSingularOneDayZeroWindowAndAdLibitumRangesHonestly() {
        ReorderPolicy oneDayPolicy = new ReorderPolicy(1, 0);
        ProjectionBasis adLibBasis = sampleBasis(60_000L, 20);

        ProjectionResult oneDayControlled = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.REORDER_NOW,
                false,
                Optional.of(1),
                Optional.of(1),
                Optional.of(AS_OF.plusDays(1)),
                Optional.of(AS_OF.plusDays(1)),
                Optional.of(AS_OF),
                sampleBasis(30_000L, 10),
                "Projeção: ≈1 dia");
        InAppAlert oneDayAlert =
                InAppAlertEvaluator.evaluate(oneDayControlled, oneDayPolicy).orElseThrow();
        assertEquals("Projeção: ≈1 dia", oneDayAlert.formatDaysRemainingPtBr());
        assertEquals("Entrega 1 d + folga 0 d = 1 dia", oneDayAlert.formatReorderWindowPtBr());
        assertTrue(oneDayAlert.triggerBasisPtBr().contains("1 dia ≤ entrega (1 d) + folga (0 d) = 1 d."));

        // L3-07: REORDER_POINT_REACHED com adLibitum=true (faixa fechada e faixa aberta)
        ProjectionResult adLibReorderClosed = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.REORDER_NOW,
                true,
                Optional.of(1),
                Optional.of(3),
                Optional.of(AS_OF.plusDays(1)),
                Optional.of(AS_OF.plusDays(3)),
                Optional.of(AS_OF),
                adLibBasis,
                "Projeção: entre 1 e 3 dias");
        InAppAlert adLibReorderAlert = InAppAlertEvaluator.evaluate(adLibReorderClosed, new ReorderPolicy(2, 1))
                .orElseThrow();
        assertEquals("Projeção: entre 1 e 3 dias", adLibReorderAlert.formatDaysRemainingPtBr());
        assertTrue(adLibReorderAlert.triggerBasisPtBr().contains("limite conservador de 1 dia (faixa 1–3 dias)"));

        ProjectionResult adLibReorderOpenOneDay = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.REORDER_NOW,
                true,
                Optional.of(1),
                Optional.empty(),
                Optional.of(AS_OF.plusDays(1)),
                Optional.empty(),
                Optional.of(AS_OF),
                adLibBasis,
                "Projeção: a partir de 1 dia");
        InAppAlert adLibOpenOne = InAppAlertEvaluator.evaluate(adLibReorderOpenOneDay, new ReorderPolicy(2, 1))
                .orElseThrow();
        assertEquals("Projeção: a partir de 1 dia", adLibOpenOne.formatDaysRemainingPtBr());
        assertTrue(adLibOpenOne.triggerBasisPtBr().contains("limite conservador de 1 dia (a partir de 1 dia)"));

        ProjectionResult zeroWindowSafe = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.OK,
                false,
                Optional.of(1),
                Optional.of(1),
                Optional.of(AS_OF.plusDays(1)),
                Optional.of(AS_OF.plusDays(1)),
                Optional.of(AS_OF.plusDays(1)),
                sampleBasis(30_000L, 10),
                "Projeção: ≈1 dia");
        assertTrue(InAppAlertEvaluator.evaluate(zeroWindowSafe, new ReorderPolicy(0, 0))
                .isEmpty());

        ProjectionResult depletedControlled = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.DEPLETED,
                false,
                Optional.of(0),
                Optional.of(0),
                Optional.of(AS_OF),
                Optional.of(AS_OF),
                Optional.of(AS_OF.minusDays(1)),
                sampleBasis(0L, 10),
                "Projeção: ≈0 dias");
        InAppAlert depletedCtrlAlert =
                InAppAlertEvaluator.evaluate(depletedControlled, oneDayPolicy).orElseThrow();
        assertEquals(InAppAlertCategory.STOCK_DEPLETED, depletedCtrlAlert.category());
        assertEquals(ReorderAlertLevel.DEPLETED, depletedCtrlAlert.alertLevel());
        assertTrue(depletedCtrlAlert.category().isReorderTrigger());
        assertEquals(
                "Projeção: estoque zerado ou insuficiente para hoje (0 dias restantes)",
                depletedCtrlAlert.headlinePtBr());
        assertEquals("DEPLETED|CTRL|ZERO|10|0|N|M2v1|1+0", depletedCtrlAlert.conditionFingerprint());

        // L2-06: avanço do dia à meia-noite sem mudança real preserva o fingerprint de STOCK_DEPLETED
        LocalDate nextDay = AS_OF.plusDays(1);
        ProjectionResult depletedNextDay = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.DEPLETED,
                false,
                Optional.of(0),
                Optional.of(0),
                Optional.of(nextDay),
                Optional.of(nextDay),
                Optional.of(nextDay.minusDays(1)),
                sampleBasisOn(nextDay, 0L, 0L, 10, Optional.empty(), Optional.of(MetricSource.SELLER_METRIC), 1),
                "Projeção: ≈0 dias");
        InAppAlert depletedNextDayAlert =
                InAppAlertEvaluator.evaluate(depletedNextDay, oneDayPolicy).orElseThrow();
        assertEquals(depletedCtrlAlert.conditionFingerprint(), depletedNextDayAlert.conditionFingerprint());

        ProjectionResult depletedAdLibOneDayMax = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.DEPLETED,
                true,
                Optional.of(0),
                Optional.of(1),
                Optional.of(AS_OF),
                Optional.of(AS_OF.plusDays(1)),
                Optional.of(AS_OF.minusDays(1)),
                adLibBasis,
                "Projeção: entre 0 e 1 dia");
        InAppAlert adLibDepletedOneMax = InAppAlertEvaluator.evaluate(depletedAdLibOneDayMax, oneDayPolicy)
                .orElseThrow();
        assertEquals(
                "Projeção: estoque zerado/insuficiente hoje (faixa entre 0 e 1 dia)",
                adLibDepletedOneMax.headlinePtBr());
        assertEquals("Projeção: entre 0 e 1 dia", adLibDepletedOneMax.formatDaysRemainingPtBr());
        assertEquals("DEPLETED|ADLIB|2026-11-11|20|60000|N|M2v1|1+0", adLibDepletedOneMax.conditionFingerprint());
        assertTrue(adLibDepletedOneMax.triggerBasisPtBr().contains("limite conservador de 0 dias (faixa 0–1 dia)"));

        ProjectionResult depletedAdLibOpen = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.DEPLETED,
                true,
                Optional.of(0),
                Optional.empty(),
                Optional.of(AS_OF),
                Optional.empty(),
                Optional.of(AS_OF.minusDays(1)),
                adLibBasis,
                "Projeção: a partir de 0 dias");
        InAppAlert adLibDepletedOpen =
                InAppAlertEvaluator.evaluate(depletedAdLibOpen, oneDayPolicy).orElseThrow();
        assertEquals(
                "Projeção: estoque zerado/insuficiente hoje (a partir de 0 dias)", adLibDepletedOpen.headlinePtBr());
        assertEquals("Projeção: a partir de 0 dias", adLibDepletedOpen.formatDaysRemainingPtBr());
        assertTrue(adLibDepletedOpen.conditionFingerprint().contains("|OPEN|"));

        ProjectionResult depletedAdLibMultiMax = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.DEPLETED,
                true,
                Optional.of(0),
                Optional.of(3),
                Optional.of(AS_OF),
                Optional.of(AS_OF.plusDays(3)),
                Optional.of(AS_OF.minusDays(1)),
                adLibBasis,
                "Projeção: entre 0 e 3 dias");
        InAppAlert adLibDepletedMulti = InAppAlertEvaluator.evaluate(depletedAdLibMultiMax, oneDayPolicy)
                .orElseThrow();
        assertEquals(
                "Projeção: estoque zerado/insuficiente hoje (faixa entre 0 e 3 dias)",
                adLibDepletedMulti.headlinePtBr());
    }

    @Test
    void evaluatesInconsistencyDataPendingAndExceedsHorizonStates() {
        ReorderPolicy policy = new ReorderPolicy(3, 2);

        ProjectionResult exceeds = new ProjectionResult(
                KEY_A,
                ProjectionStatus.EXCEEDS_HORIZON,
                ReorderAlertLevel.OK,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                sampleBasis(500_000L, 5),
                "Excede horizonte");
        assertTrue(InAppAlertEvaluator.evaluate(exceeds, policy).isEmpty());

        CheckReconciliationResult reconciliation = new CheckReconciliationResult(
                CheckReconciliationStatus.INCONSISTENT_STOCK_INCREASE,
                AS_OF.minusDays(5),
                AS_OF,
                Mass.ofGrams(60_000L),
                Mass.ofGrams(120_000L),
                60_000L,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                "Saldo contado acima do máximo possível sem entrega.");
        ProjectionBasis incBasis = new ProjectionBasis(
                true,
                AS_OF,
                10,
                Mass.ofGrams(60_000L),
                Mass.ofGrams(60_000L),
                FormattedStock.from(Mass.ofGrams(60_000L), SACK_30),
                FormattedStock.from(Mass.ofGrams(60_000L), SACK_30),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(AS_OF),
                Optional.of(reconciliation),
                Optional.empty());
        ProjectionResult inconsistencyWithDetails = new ProjectionResult(
                KEY_A,
                ProjectionStatus.UNRESOLVED_INCONSISTENCY,
                ReorderAlertLevel.ATTENTION_REQUIRED,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                incBasis,
                "Resumo inconsistência");
        InAppAlert incAlert =
                InAppAlertEvaluator.evaluate(inconsistencyWithDetails, policy).orElseThrow();
        assertEquals(InAppAlertCategory.UNRESOLVED_INCONSISTENCY, incAlert.category());
        assertFalse(incAlert.category().isReorderTrigger());
        assertEquals(ProjectionStatus.UNRESOLVED_INCONSISTENCY.labelPtBr(), incAlert.formatDaysRemainingPtBr());
        assertEquals("Saldo contado acima do máximo possível sem entrega.", incAlert.triggerBasisPtBr());
        assertEquals("INC|2026-11-10|60000|120000|10|60000|2026-11-10|N", incAlert.conditionFingerprint());

        ProjectionResult inconsistencyFallback = new ProjectionResult(
                KEY_A,
                ProjectionStatus.UNRESOLVED_INCONSISTENCY,
                ReorderAlertLevel.ATTENTION_REQUIRED,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                sampleBasis(60_000L, 10),
                "Resumo fallback inconsistência");
        InAppAlert incFallbackAlert =
                InAppAlertEvaluator.evaluate(inconsistencyFallback, policy).orElseThrow();
        assertEquals("Resumo fallback inconsistência", incFallbackAlert.triggerBasisPtBr());
        assertEquals("INC|NONE|10|60000|N|M2v1", incFallbackAlert.conditionFingerprint());

        ProjectionResult noHerdRangeStock = new ProjectionResult(
                KEY_A,
                ProjectionStatus.NO_HERD_DECLARED,
                ReorderAlertLevel.ATTENTION_REQUIRED,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                sampleBasisOn(AS_OF, 90_000L, 110_000L, 0, Optional.empty(), Optional.empty(), 0),
                "Sem projeção: rebanho não declarado.");
        InAppAlert noHerdAlert =
                InAppAlertEvaluator.evaluate(noHerdRangeStock, policy).orElseThrow();
        assertEquals(InAppAlertCategory.DATA_PENDING, noHerdAlert.category());
        assertEquals("Sem projeção: rebanho não declarado", noHerdAlert.headlinePtBr());
        assertEquals("DP|NO_HERD|90000-110000|N|N", noHerdAlert.conditionFingerprint());
        assertEquals("Sem projeção: rebanho não declarado.", noHerdAlert.triggerBasisPtBr());

        // L2-01: MISSING_CONSUMPTION_METRIC inclui saldo e conferência no fingerprint
        ProjectionResult missingMetricBeforeDelivery = new ProjectionResult(
                KEY_A,
                ProjectionStatus.MISSING_CONSUMPTION_METRIC,
                ReorderAlertLevel.ATTENTION_REQUIRED,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                sampleBasisOn(AS_OF, 90_000L, 90_000L, 18, Optional.empty(), Optional.empty(), 0),
                "Sem projeção: métrica ausente.");
        ProjectionResult missingMetricAfterDelivery = new ProjectionResult(
                KEY_A,
                ProjectionStatus.MISSING_CONSUMPTION_METRIC,
                ReorderAlertLevel.ATTENTION_REQUIRED,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                sampleBasisOn(AS_OF, 590_000L, 590_000L, 18, Optional.of(AS_OF), Optional.empty(), 0),
                "Sem projeção: métrica ausente.");
        InAppAlert missingBefore = InAppAlertEvaluator.evaluate(missingMetricBeforeDelivery, policy)
                .orElseThrow();
        InAppAlert missingAfter =
                InAppAlertEvaluator.evaluate(missingMetricAfterDelivery, policy).orElseThrow();
        assertEquals("Sem projeção: métrica de consumo não configurada/aceita", missingBefore.headlinePtBr());
        assertEquals("DP|NO_METRIC|18|90000|N|N", missingBefore.conditionFingerprint());
        assertNotEquals(missingBefore.conditionFingerprint(), missingAfter.conditionFingerprint());
    }

    @Test
    void changesFingerprintOnMetricOrCheckChangeAndSortsAllFourCategories() {
        ReorderPolicy policy = new ReorderPolicy(5, 2);
        ProjectionBasis basisV1 = sampleBasisOn(
                AS_OF, 60_000L, 60_000L, 15, Optional.empty(), Optional.of(MetricSource.SELLER_METRIC), 1);
        ProjectionBasis basisV2WithCheck = sampleBasisOn(
                AS_OF, 60_000L, 60_000L, 15, Optional.of(AS_OF), Optional.of(MetricSource.SELLER_METRIC), 2);

        InAppAlert reorderEarly = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                KEY_B,
                                ProjectionStatus.PROJECTED,
                                ReorderAlertLevel.REORDER_NOW,
                                false,
                                Optional.of(5),
                                Optional.of(5),
                                Optional.of(AS_OF.plusDays(5)),
                                Optional.of(AS_OF.plusDays(5)),
                                Optional.of(AS_OF.minusDays(2)),
                                basisV1,
                                "Projeção: ≈5 dias"),
                        policy)
                .orElseThrow();
        InAppAlert reorderSameDatesNewPremises = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                KEY_B,
                                ProjectionStatus.PROJECTED,
                                ReorderAlertLevel.REORDER_NOW,
                                false,
                                Optional.of(5),
                                Optional.of(5),
                                Optional.of(AS_OF.plusDays(5)),
                                Optional.of(AS_OF.plusDays(5)),
                                Optional.of(AS_OF.minusDays(2)),
                                basisV2WithCheck,
                                "Projeção: ≈5 dias"),
                        policy)
                .orElseThrow();
        assertNotEquals(reorderEarly.conditionFingerprint(), reorderSameDatesNewPremises.conditionFingerprint());

        InAppAlert reorderLater = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                KEY_A,
                                ProjectionStatus.PROJECTED,
                                ReorderAlertLevel.REORDER_NOW,
                                false,
                                Optional.of(6),
                                Optional.of(6),
                                Optional.of(AS_OF.plusDays(6)),
                                Optional.of(AS_OF.plusDays(6)),
                                Optional.of(AS_OF.minusDays(1)),
                                basisV1,
                                "Projeção: ≈6 dias"),
                        policy)
                .orElseThrow();

        InAppAlert depleted = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-z", "prod-1", "cocho-1"),
                                ProjectionStatus.PROJECTED,
                                ReorderAlertLevel.DEPLETED,
                                false,
                                Optional.of(0),
                                Optional.of(0),
                                Optional.of(AS_OF),
                                Optional.of(AS_OF),
                                Optional.of(AS_OF.minusDays(7)),
                                basisV1,
                                "Projeção: ≈0 dias"),
                        policy)
                .orElseThrow();

        InAppAlert inconsistency = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                KEY_A,
                                ProjectionStatus.UNRESOLVED_INCONSISTENCY,
                                ReorderAlertLevel.ATTENTION_REQUIRED,
                                false,
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                basisV2WithCheck,
                                "Inconsistência"),
                        policy)
                .orElseThrow();

        InAppAlert dataPending = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                KEY_A,
                                ProjectionStatus.NO_HERD_DECLARED,
                                ReorderAlertLevel.ATTENTION_REQUIRED,
                                false,
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                sampleBasis(30_000L, 0),
                                "Rebanho não declarado"),
                        policy)
                .orElseThrow();

        assertNotEquals(reorderEarly.conditionFingerprint(), depleted.conditionFingerprint());
        assertNotEquals(reorderEarly.conditionFingerprint(), reorderLater.conditionFingerprint());

        InAppAlert sameDateFewerDays = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-z", "prod-1", "cocho-1"),
                                ProjectionStatus.PROJECTED,
                                ReorderAlertLevel.REORDER_NOW,
                                false,
                                Optional.of(3),
                                Optional.of(3),
                                Optional.of(AS_OF.plusDays(3)),
                                Optional.of(AS_OF.plusDays(3)),
                                Optional.of(AS_OF.minusDays(2)),
                                basisV1,
                                "Projeção: ≈3 dias"),
                        policy)
                .orElseThrow();
        InAppAlert pendingB = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-b", "prod-2", "cocho-1"),
                                ProjectionStatus.NO_HERD_DECLARED,
                                ReorderAlertLevel.ATTENTION_REQUIRED,
                                false,
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                sampleBasis(30_000L, 0),
                                "Rebanho não declarado"),
                        policy)
                .orElseThrow();
        InAppAlert pendingAProd2 = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-a", "prod-2", "cocho-1"),
                                ProjectionStatus.NO_HERD_DECLARED,
                                ReorderAlertLevel.ATTENTION_REQUIRED,
                                false,
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                sampleBasis(30_000L, 0),
                                "Rebanho não declarado"),
                        policy)
                .orElseThrow();
        InAppAlert pendingAProd1Trough2 = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-a", "prod-1", "cocho-2"),
                                ProjectionStatus.NO_HERD_DECLARED,
                                ReorderAlertLevel.ATTENTION_REQUIRED,
                                false,
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                sampleBasis(30_000L, 0),
                                "Rebanho não declarado"),
                        policy)
                .orElseThrow();

        List<InAppAlert> sorted = InAppAlertEvaluator.sortAlerts(List.of(
                pendingB,
                reorderLater,
                inconsistency,
                pendingAProd2,
                depleted,
                reorderEarly,
                pendingAProd1Trough2,
                sameDateFewerDays,
                dataPending));
        assertEquals(
                List.of(
                        depleted,
                        sameDateFewerDays,
                        reorderEarly,
                        reorderLater,
                        inconsistency,
                        dataPending,
                        pendingAProd1Trough2,
                        pendingAProd2,
                        pendingB),
                sorted);

        assertEquals(0, InAppAlertCategory.STOCK_DEPLETED.priorityRank());
        assertEquals(1, InAppAlertCategory.REORDER_POINT_REACHED.priorityRank());
        assertEquals(2, InAppAlertCategory.UNRESOLVED_INCONSISTENCY.priorityRank());
        assertEquals(3, InAppAlertCategory.DATA_PENDING.priorityRank());
        assertEquals("Estoque zerado / insuficiente hoje", InAppAlertCategory.STOCK_DEPLETED.labelPtBr());
        assertEquals("Ponto de reposição atingido", InAppAlertCategory.REORDER_POINT_REACHED.labelPtBr());
        assertEquals("Inconsistência física pendente", InAppAlertCategory.UNRESOLVED_INCONSISTENCY.labelPtBr());
        assertEquals("Dado pendente para projeção", InAppAlertCategory.DATA_PENDING.labelPtBr());
    }

    @Test
    void enforcesInvariantsAndRejectsInvalidArguments() {
        ProjectionBasis basis = sampleBasis(30_000L, 10);
        assertThrows(
                IllegalArgumentException.class,
                () -> new InAppAlert(
                        KEY_A,
                        InAppAlertCategory.REORDER_POINT_REACHED,
                        ReorderAlertLevel.REORDER_NOW,
                        ProjectionStatus.PROJECTED,
                        AS_OF,
                        new ReorderPolicy(3, 1),
                        true,
                        Optional.of(4),
                        Optional.of(2),
                        Optional.of(AS_OF.plusDays(4)),
                        Optional.of(AS_OF.plusDays(2)),
                        Optional.of(AS_OF),
                        basis,
                        "Projeção",
                        "Regra",
                        "fp"));

        assertThrows(
                IllegalArgumentException.class,
                () -> new InAppAlert(
                        KEY_A,
                        InAppAlertCategory.REORDER_POINT_REACHED,
                        ReorderAlertLevel.REORDER_NOW,
                        ProjectionStatus.PROJECTED,
                        AS_OF,
                        new ReorderPolicy(3, 1),
                        false,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(AS_OF.plusDays(1)),
                        Optional.empty(),
                        Optional.of(AS_OF),
                        basis,
                        "Projeção",
                        "Regra",
                        "fp"));

        assertThrows(
                IllegalArgumentException.class,
                () -> new InAppAlert(
                        KEY_A,
                        InAppAlertCategory.REORDER_POINT_REACHED,
                        ReorderAlertLevel.REORDER_NOW,
                        ProjectionStatus.PROJECTED,
                        AS_OF,
                        new ReorderPolicy(3, 1),
                        false,
                        Optional.of(1),
                        Optional.of(1),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(AS_OF),
                        basis,
                        "Projeção",
                        "Regra",
                        "fp"));

        ProjectionResult brokenProjected = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.REORDER_NOW,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                basis,
                "Incompleto");
        assertThrows(
                IllegalStateException.class,
                () -> InAppAlertEvaluator.evaluate(brokenProjected, new ReorderPolicy(2, 1)));

        ProjectionResult brokenMissingDate = new ProjectionResult(
                KEY_A,
                ProjectionStatus.PROJECTED,
                ReorderAlertLevel.REORDER_NOW,
                false,
                Optional.of(2),
                Optional.of(2),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                basis,
                "Sem data");
        assertThrows(
                IllegalStateException.class,
                () -> InAppAlertEvaluator.evaluate(brokenMissingDate, new ReorderPolicy(2, 1)));
    }

    private static ProjectionBasis sampleBasis(long grams, int heads) {
        return sampleBasisOn(AS_OF, grams, grams, heads, Optional.empty(), Optional.of(MetricSource.SELLER_METRIC), 1);
    }

    private static ProjectionBasis sampleBasisOn(
            LocalDate asOfDate,
            long minGrams,
            long maxGrams,
            int heads,
            Optional<LocalDate> lastCheck,
            Optional<MetricSource> source,
            int version) {
        Mass minStock = Mass.ofGrams(minGrams);
        Mass maxStock = Mass.ofGrams(maxGrams);
        return new ProjectionBasis(
                true,
                asOfDate,
                heads,
                minStock,
                maxStock,
                FormattedStock.from(minStock, SACK_30),
                FormattedStock.from(maxStock, SACK_30),
                source.map(ignored -> "prof-1"),
                source,
                source.map(ignored -> EventAuthor.SELLER),
                source.map(ignored -> MatterBasis.AS_FED),
                source.map(ignored -> "Regra teste"),
                source.map(ignored -> version),
                lastCheck,
                Optional.empty(),
                Optional.empty());
    }

    @Test
    void breaksAlertSortTiesByCategoryReorderDateDaysRemainingAndStockKey() {
        ReorderPolicy policy = new ReorderPolicy(5, 2);
        InAppAlert moreDays = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-1", "prod-1", "cocho-a"),
                                ProjectionStatus.PROJECTED,
                                ReorderAlertLevel.REORDER_NOW,
                                false,
                                Optional.of(5),
                                Optional.of(5),
                                Optional.of(AS_OF.plusDays(5L)),
                                Optional.of(AS_OF.plusDays(5L)),
                                Optional.of(AS_OF.minusDays(2L)),
                                sampleBasis(50_000L, 5),
                                "5 dias"),
                        policy)
                .orElseThrow();
        InAppAlert fewerDays = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-1", "prod-1", "cocho-b"),
                                ProjectionStatus.PROJECTED,
                                ReorderAlertLevel.REORDER_NOW,
                                false,
                                Optional.of(2),
                                Optional.of(2),
                                Optional.of(AS_OF.plusDays(2L)),
                                Optional.of(AS_OF.plusDays(2L)),
                                Optional.of(AS_OF.minusDays(2L)),
                                sampleBasis(20_000L, 5),
                                "2 dias"),
                        policy)
                .orElseThrow();
        InAppAlert dataPending = InAppAlertEvaluator.evaluate(
                        new ProjectionResult(
                                new StockKey("cli-0", "prod-0", "cocho-0"),
                                ProjectionStatus.NO_HERD_DECLARED,
                                ReorderAlertLevel.ATTENTION_REQUIRED,
                                false,
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                sampleBasis(10_000L, 0),
                                "Sem rebanho"),
                        policy)
                .orElseThrow();

        // reorderDate iguais via construtor direto para isolar desempate por dias restantes
        InAppAlert sameReorder5d = new InAppAlert(
                new StockKey("cli-1", "prod-1", "cocho-a"),
                InAppAlertCategory.REORDER_POINT_REACHED,
                ReorderAlertLevel.REORDER_NOW,
                ProjectionStatus.PROJECTED,
                AS_OF,
                policy,
                false,
                Optional.of(5),
                Optional.of(5),
                Optional.of(AS_OF.plusDays(5L)),
                Optional.of(AS_OF.plusDays(5L)),
                Optional.of(AS_OF.minusDays(1L)),
                moreDays.basis(),
                "5d",
                "trigger",
                "FP-A");
        InAppAlert sameReorder2d = new InAppAlert(
                new StockKey("cli-1", "prod-1", "cocho-b"),
                InAppAlertCategory.REORDER_POINT_REACHED,
                ReorderAlertLevel.REORDER_NOW,
                ProjectionStatus.PROJECTED,
                AS_OF,
                policy,
                false,
                Optional.of(2),
                Optional.of(2),
                Optional.of(AS_OF.plusDays(2L)),
                Optional.of(AS_OF.plusDays(2L)),
                Optional.of(AS_OF.minusDays(1L)),
                fewerDays.basis(),
                "2d",
                "trigger",
                "FP-B");

        List<InAppAlert> sorted = InAppAlertEvaluator.sortAlerts(List.of(dataPending, sameReorder5d, sameReorder2d));
        assertEquals(sameReorder2d.stockKey(), sorted.get(0).stockKey());
        assertEquals(sameReorder5d.stockKey(), sorted.get(1).stockKey());
        assertEquals(dataPending.stockKey(), sorted.get(2).stockKey());
    }
}
