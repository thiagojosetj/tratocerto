package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConsumptionMetricProfileTest {

    private static final LocalDate BASE_DATE = LocalDate.of(2026, 11, 1);

    @Test
    void calculatesWeightProportionalIntakeWithHalfUpRounding() {
        LiveWeightRate onePercent = LiveWeightRate.ofPercentBasisPoints(100L);
        assertEquals(10_000L, onePercent.mgPerKgPerDay());
        assertEquals(LiveWeightRate.ofGramsPerKg(10L), onePercent);
        assertEquals(Mass.ofGrams(2_000L), onePercent.dailyIntakeFor(Mass.ofKilograms(200L)));
        assertEquals(Mass.ofGrams(2_720L), onePercent.dailyIntakeFor(Mass.ofKilograms(272L)));

        // 150 mg/kg * 203 kg -> 30,45 g -> 30 g; 150 mg/kg * 204 kg -> 30,60 g -> 31 g
        LiveWeightRate mineralRate = LiveWeightRate.ofMgPerKg(150L);
        assertEquals(Mass.ofGrams(30L), mineralRate.dailyIntakeFor(Mass.ofKilograms(203L)));
        assertEquals(Mass.ofGrams(31L), mineralRate.dailyIntakeFor(Mass.ofKilograms(204L)));
        assertEquals(Mass.ofGrams(31L), mineralRate.dailyIntakeFor(Mass.ofGrams(203_334L)));
    }

    @Test
    void supportsSellerCustomizationClientOverrideAndAppendOnlyVersioningWithOpenEndedTop() {
        ConsumptionMetricProfile reference =
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight("p-racao", BASE_DATE, EventAuthor.SELLER);
        assertEquals(1, reference.version());
        assertEquals(BASE_DATE, reference.effectiveDate());
        assertEquals(EventAuthor.SELLER, reference.author());
        assertEquals(MetricSource.REFERENCE_DEFAULT_ACCEPTED, reference.source());
        assertEquals(MatterBasis.AS_FED, reference.matterBasis());
        assertEquals(
                "Matéria natural (produto tal qual)", reference.matterBasis().labelPtBr());
        assertEquals("Matéria seca", MatterBasis.DRY_MATTER.labelPtBr());

        WeightBracketRule lightAnimals = new WeightBracketRule(
                Mass.ZERO,
                Mass.ofKilograms(250L),
                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(120L)),
                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(140L)));
        WeightBracketRule heavyAnimals = WeightBracketRule.openEnded(
                Mass.ofKilograms(250L),
                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(100L)),
                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(110L)));

        ConsumptionMetricProfile sellerEdited = reference.customizeBySeller(
                BASE_DATE.plusDays(2L),
                EventAuthor.SELLER,
                "Regra da loja: 1,2% PV até 250 kg; 1,0% acima",
                Mass.ofGrams(850L),
                List.of(lightAnimals, heavyAnimals));

        assertEquals(2, sellerEdited.version());
        assertEquals(MetricSource.SELLER_METRIC, sellerEdited.source());
        assertEquals(Mass.ofGrams(850L), sellerEdited.defaultDailyWeightGain());
        assertEquals(1, reference.version());
        assertEquals(
                Mass.ofGrams(2_000L),
                reference.dailyIntakeFor(Mass.ofKilograms(200L), Season.WATERS).minPerHead());

        // Faixa [0, 250) usa 1,2% nas águas e 1,4% na seca; [250, +inf) cobre inclusive 950 kg
        DailyIntakeRange lightWaters = sellerEdited.dailyIntakeFor(Mass.ofKilograms(200L), Season.WATERS);
        DailyIntakeRange lightDry = sellerEdited.dailyIntakeFor(Mass.ofKilograms(200L), Season.DRY);
        DailyIntakeRange boundaryHeavy = sellerEdited.dailyIntakeFor(Mass.ofKilograms(250L), Season.WATERS);
        DailyIntakeRange veryHeavy = sellerEdited.dailyIntakeFor(Mass.ofKilograms(950L), Season.WATERS);
        assertFalse(lightWaters.isRange());
        assertEquals(Mass.ofGrams(2_400L), lightWaters.minPerHead());
        assertEquals(Mass.ofGrams(2_800L), lightDry.maxPerHead());
        assertEquals(Mass.ofGrams(2_500L), boundaryHeavy.minPerHead());
        assertEquals(Mass.ofGrams(9_500L), veryHeavy.minPerHead());

        ConsumptionMetricProfile clientOverride = sellerEdited.overrideForClient(
                BASE_DATE.plusDays(5L),
                EventAuthor.PRODUCER,
                "Acordo cliente Fazenda Boa Vista: 1,5% PV",
                Mass.ofGrams(900L),
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(150L)),
                        IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(150L)))));
        assertEquals(3, clientOverride.version());
        assertEquals(EventAuthor.PRODUCER, clientOverride.author());
        assertEquals(MetricSource.CLIENT_OVERRIDE, clientOverride.source());

        assertTrue(MetricSource.MEASURED_CHECK.outranks(MetricSource.CLIENT_OVERRIDE));
        assertTrue(MetricSource.CLIENT_OVERRIDE.outranks(MetricSource.SELLER_METRIC));
        assertTrue(MetricSource.SELLER_METRIC.outranks(MetricSource.REFERENCE_DEFAULT_ACCEPTED));
        assertFalse(MetricSource.SELLER_METRIC.outranks(MetricSource.SELLER_METRIC));
        assertEquals(4, MetricSource.MEASURED_CHECK.precedence());
    }

    @Test
    void enforcesAdLibitumRangePreservationAndAllReferenceDefaults() {
        ConsumptionMetricProfile mineral =
                ReferenceConsumptionDefaults.mineralSaltAdLibitum("p-sal", BASE_DATE, EventAuthor.SELLER);
        ConsumptionMetricProfile protein =
                ReferenceConsumptionDefaults.proteinSupplementAdLibitum("p-prot", BASE_DATE, EventAuthor.SELLER);
        ConsumptionMetricProfile core =
                ReferenceConsumptionDefaults.fixedCorePerHead("p-nucleo", BASE_DATE, EventAuthor.SELLER, 120L);
        ConsumptionMetricProfile silage =
                ReferenceConsumptionDefaults.silageAsFedPercentLiveWeight("p-silagem", BASE_DATE, EventAuthor.SELLER);

        DailyIntakeRange mineralWaters = mineral.dailyIntakeFor(Mass.ofKilograms(400L), Season.WATERS);
        DailyIntakeRange mineralDry = mineral.dailyIntakeFor(Mass.ofKilograms(400L), Season.DRY);
        assertTrue(mineral.adLibitum());
        assertTrue(mineralWaters.isRange());
        assertEquals(Mass.ofGrams(60L), mineralWaters.minPerHead());
        assertEquals(Mass.ofGrams(100L), mineralWaters.maxPerHead());
        assertEquals(Mass.ofGrams(100L), mineralDry.minPerHead());
        assertEquals(Mass.ofGrams(180L), mineralDry.maxPerHead());

        // Recalibração ad libitum preserva faixa mín-máx e transição águas x seca (§2.7)
        ConsumptionMetricProfile scaledProtein = protein.withMeasuredAdLibitumRatio(
                BASE_DATE.plusDays(10L), EventAuthor.PRODUCER, "Medido 20% a mais", 120_000L, 100_000L);
        assertTrue(scaledProtein.adLibitum());
        assertEquals(MetricSource.MEASURED_CHECK, scaledProtein.source());
        DailyIntakeRange scaledWaters = scaledProtein.dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS);
        DailyIntakeRange scaledDry = scaledProtein.dailyIntakeFor(Mass.ofKilograms(300L), Season.DRY);
        assertTrue(scaledWaters.isRange());
        assertTrue(scaledDry.isRange());
        assertEquals(Mass.ofGrams(360L), scaledWaters.minPerHead());
        assertEquals(Mass.ofGrams(540L), scaledWaters.maxPerHead());
        assertEquals(Mass.ofGrams(720L), scaledDry.minPerHead());
        assertEquals(Mass.ofGrams(1_080L), scaledDry.maxPerHead());

        // Recalibração ad libitum de dose fixa e com projected==0 preserva faixa
        ConsumptionMetricProfile fixedAdLib = new ConsumptionMetricProfile(
                "p-adlib-fixed",
                1,
                BASE_DATE,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "faixa fixa",
                true,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(100L), Mass.ofGrams(150L)),
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(200L), Mass.ofGrams(300L)))));
        ConsumptionMetricProfile scaledFixedAdLib =
                fixedAdLib.withMeasuredAdLibitumRatio(BASE_DATE.plusDays(5L), EventAuthor.SELLER, "dobro", 200L, 100L);
        assertEquals(
                Mass.ofGrams(200L),
                scaledFixedAdLib
                        .dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS)
                        .minPerHead());
        assertEquals(
                Mass.ofGrams(600L),
                scaledFixedAdLib
                        .dailyIntakeFor(Mass.ofKilograms(300L), Season.DRY)
                        .maxPerHead());

        ConsumptionMetricProfile zeroProjAdLib =
                fixedAdLib.withMeasuredAdLibitumRatio(BASE_DATE.plusDays(5L), EventAuthor.SELLER, "sem base", 100L, 0L);
        assertEquals(
                Mass.ofGrams(100L),
                zeroProjAdLib
                        .dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS)
                        .minPerHead());

        // Se taxa min e max colapsarem por arredondamento mínimo, max é elevado em +1 para manter faixa estrita
        ConsumptionMetricProfile tinyAdLib = new ConsumptionMetricProfile(
                "p-tiny",
                1,
                BASE_DATE,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "faixa mínima",
                true,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(WeightBracketRule.openEnded(
                        Mass.ZERO,
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(1L), Mass.ofGrams(2L)),
                        new IntakeFormula.FixedPerHead(Mass.ofGrams(1L), Mass.ofGrams(2L)))));
        ConsumptionMetricProfile scaledTiny =
                tinyAdLib.withMeasuredAdLibitumRatio(BASE_DATE.plusDays(2L), EventAuthor.SELLER, "reduzido", 1L, 100L);
        assertTrue(
                scaledTiny.dailyIntakeFor(Mass.ofKilograms(100L), Season.WATERS).isRange());

        assertThrows(
                IllegalStateException.class,
                () -> core.withMeasuredAdLibitumRatio(BASE_DATE, EventAuthor.SELLER, "erro", 100L, 100L));

        assertFalse(core.adLibitum());
        assertEquals(
                Mass.ofGrams(120L),
                core.dailyIntakeFor(Mass.ofKilograms(400L), Season.DRY).minPerHead());
        assertEquals(
                Mass.ofGrams(15_000L),
                silage.dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS).minPerHead());

        DailyIntakeRange fixedRange = DailyIntakeRange.fixed(Mass.ofGrams(250L));
        assertFalse(fixedRange.isRange());
        assertEquals(Mass.ofGrams(250L), fixedRange.maxPerHead());

        IntakeFormula singleRate = IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofGramsPerKg(1L));
        IntakeFormula rangeRate = new IntakeFormula.ProportionalToWeight(
                LiveWeightRate.ofGramsPerKg(1L), LiveWeightRate.ofGramsPerKg(2L));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "bad-adlib",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "inválido",
                        true,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(WeightBracketRule.openEnded(Mass.ZERO, singleRate, singleRate))));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "bad-adlib-dry",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "inválido seca",
                        true,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(WeightBracketRule.openEnded(Mass.ZERO, rangeRate, singleRate))));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "bad-adlib-waters",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "inválido águas",
                        true,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(WeightBracketRule.openEnded(Mass.ZERO, singleRate, rangeRate))));

        IntakeFormula fixedSingle = IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(100L));
        IntakeFormula rangedFixed = new IntakeFormula.FixedPerHead(Mass.ofGrams(100L), Mass.ofGrams(200L));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "bad-ctrl",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "inválido",
                        false,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(WeightBracketRule.openEnded(Mass.ZERO, rangedFixed, rangedFixed))));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "bad-ctrl-dry",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "inválido seca",
                        false,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(WeightBracketRule.openEnded(Mass.ZERO, fixedSingle, rangedFixed))));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "bad-ctrl-waters",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "inválido águas",
                        false,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(WeightBracketRule.openEnded(Mass.ZERO, rangedFixed, fixedSingle))));
    }

    @Test
    void enforcesContiguousBracketsWithoutGapsOrInvalidOrder() {
        IntakeFormula fixed = IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(500L));
        WeightBracketRule first = new WeightBracketRule(Mass.ZERO, Mass.ofKilograms(300L), fixed, fixed);
        WeightBracketRule gapBracket =
                new WeightBracketRule(Mass.ofKilograms(350L), Mass.ofKilograms(600L), fixed, fixed);
        WeightBracketRule openFirst = WeightBracketRule.openEnded(Mass.ZERO, fixed, fixed);

        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "gap",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "lacuna",
                        false,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(first, gapBracket)));

        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "open-not-last",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "aberta no meio",
                        false,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of(openFirst, gapBracket)));

        assertThrows(
                IllegalArgumentException.class,
                () -> new ConsumptionMetricProfile(
                        "empty",
                        1,
                        BASE_DATE,
                        EventAuthor.SELLER,
                        MetricSource.SELLER_METRIC,
                        "vazio",
                        false,
                        MatterBasis.AS_FED,
                        Mass.ZERO,
                        List.of()));

        WeightBracketRule middle = new WeightBracketRule(Mass.ofKilograms(100L), Mass.ofKilograms(300L), fixed, fixed);
        assertFalse(middle.matches(Mass.ofKilograms(99L)));
        assertTrue(middle.matches(Mass.ofKilograms(100L)));
        assertFalse(middle.matches(Mass.ofKilograms(300L)));

        ConsumptionMetricProfile narrow = new ConsumptionMetricProfile(
                "narrow",
                1,
                BASE_DATE,
                EventAuthor.SELLER,
                MetricSource.SELLER_METRIC,
                "apenas até 300 kg",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(first));
        assertThrows(IllegalStateException.class, () -> narrow.dailyIntakeFor(Mass.ofKilograms(300L), Season.WATERS));

        assertThrows(
                IllegalArgumentException.class,
                () -> new WeightBracketRule(Mass.ofKilograms(200L), Mass.ofKilograms(200L), fixed, fixed));
        assertThrows(
                IllegalArgumentException.class, () -> new DailyIntakeRange(Mass.ofGrams(200L), Mass.ofGrams(100L)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IntakeFormula.ProportionalToWeight(
                        LiveWeightRate.ofGramsPerKg(2L), LiveWeightRate.ofGramsPerKg(1L)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IntakeFormula.FixedPerHead(Mass.ofGrams(200L), Mass.ofGrams(100L)));
    }
}
