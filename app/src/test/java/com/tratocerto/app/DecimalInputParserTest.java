package com.tratocerto.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tratocerto.app.service.DecimalInputParser;
import com.tratocerto.app.service.OperationalValidationException;
import com.tratocerto.domain.IntakeFormula;
import com.tratocerto.domain.LiveWeightRate;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.WeightBracketRule;
import org.junit.jupiter.api.Test;

class DecimalInputParserTest {

    @Test
    void parsesKilogramsWithCommaOrDotWithoutFloatingPointLoss() {
        assertEquals(12_500L, DecimalInputParser.parseKilogramsToGrams("12,5", "Peso", false));
        assertEquals(12_500L, DecimalInputParser.parseKilogramsToGrams("12.5", "Peso", false));
        assertEquals(250_005L, DecimalInputParser.parseKilogramsToGrams("250,005", "Peso", false));
        assertEquals(0L, DecimalInputParser.parseKilogramsToGrams("0", "Peso", true));
        assertEquals(0L, DecimalInputParser.parseOptionalExtraKgToGrams(null, "Extra"));
        assertEquals(0L, DecimalInputParser.parseOptionalExtraKgToGrams("   ", "Extra"));
        assertEquals(5_000L, DecimalInputParser.parseOptionalExtraKgToGrams("5", "Extra"));

        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("0", "Peso", false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("-1,5", "Peso", true));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("1,2345", "Peso", false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("abc", "Peso", false));
    }

    @Test
    void rejectsScientificNotationOversizedAndOverflowInputsWithoutCpuOrMemoryDoS() {
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("1e100000000", "Peso", false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("1E5", "Peso", false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("99999999999999999999", "Peso", false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseKilogramsToGrams("1".repeat(33), "Peso", false));
    }

    @Test
    void parsesPackagingPlusExtraKgAndPercentLiveWeightExactlyAndFormatsSummaries() {
        PackagingUnit sack30 = PackagingUnit.sack(30);
        assertEquals(372_000L, DecimalInputParser.parsePackagingAndExtraToGrams(12L, "12", sack30, false));
        assertEquals(0L, DecimalInputParser.parsePackagingAndExtraToGrams(0L, "", sack30, true));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parsePackagingAndExtraToGrams(0L, "", sack30, false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parsePackagingAndExtraToGrams(-1L, "5", sack30, true));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parsePackagingAndExtraToGrams(1_000_000_000L, "0", sack30, false));

        assertEquals(10_000L, DecimalInputParser.parsePercentLiveWeightToMgPerKg("1,00", "Taxa"));
        assertEquals(150L, DecimalInputParser.parsePercentLiveWeightToMgPerKg("0,015", "Taxa"));
        assertEquals(1_500L, DecimalInputParser.parsePercentLiveWeightToMgPerKg("0.15", "Taxa"));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parsePercentLiveWeightToMgPerKg("-0,1", "Taxa"));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parsePercentLiveWeightToMgPerKg("100,01", "Taxa"));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parsePercentLiveWeightToMgPerKg("0,12345", "Taxa"));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parsePercentLiveWeightToMgPerKg("", "Taxa"));

        assertEquals("0,015", DecimalInputParser.formatMgPerKgAsPercentPtBr(150L));
        assertEquals("1,00", DecimalInputParser.formatMgPerKgAsPercentPtBr(10_000L));
        assertEquals("12,5", DecimalInputParser.formatGramsAsKgPtBr(12_500L));
        assertEquals("12.5", DecimalInputParser.formatGramsAsKgInput(12_500L));
        assertEquals("12,5 kg", DecimalInputParser.formatMassAsKgLabel(Mass.ofGrams(12_500L)));

        WeightBracketRule closedBracket = new WeightBracketRule(
                Mass.ZERO,
                Mass.ofKilograms(250L),
                IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(100L)),
                new IntakeFormula.FixedPerHead(Mass.ofGrams(100L), Mass.ofGrams(200L)));
        String summary = DecimalInputParser.formatBracketSummaryPtBr(closedBracket);
        assertTrue(summary.contains("0 kg a < 250 kg"));
        assertTrue(summary.contains("1,00% PV/dia"));
        assertTrue(summary.contains("100–200 g/cab/dia"));
    }

    @Test
    void rejectsFractionalOrInvalidWholeGrams() {
        assertEquals(120L, DecimalInputParser.parseNonNegativeWholeLong("120", "Dose", false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseNonNegativeWholeLong("120,5", "Dose", false));
        assertThrows(
                OperationalValidationException.class,
                () -> DecimalInputParser.parseNonNegativeWholeLong("0", "Dose", false));
    }
}
