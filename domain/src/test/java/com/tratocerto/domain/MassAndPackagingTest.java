package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MassAndPackagingTest {

    @Test
    void performsExactIntegerGramArithmeticWithoutFloatingPoint() {
        Mass a = Mass.ofKilograms(30L);
        Mass b = Mass.ofGrams(500L);
        Mass tonne = Mass.ofTonnes(1L);

        assertEquals(30_000L, a.grams());
        assertEquals(1_000_000L, tonne.grams());
        assertEquals(Mass.ofGrams(30_500L), a.plus(b));
        assertEquals(Mass.ofGrams(29_500L), a.minus(b));
        assertEquals(Mass.ofKilograms(90L), a.times(3L));
        assertEquals(Mass.ZERO, a.minus(a));
        assertTrue(Mass.ZERO.isZero());
        assertFalse(a.isZero());
        assertTrue(a.isPositive());
        assertFalse(Mass.ZERO.isPositive());
        assertTrue(a.isGreaterThan(b));
        assertFalse(a.isGreaterThan(a));
        assertTrue(b.isLessThan(a));
        assertFalse(a.isLessThan(a));
        assertTrue(a.compareTo(b) > 0);
        assertEquals(0, a.compareTo(a));
        assertTrue(b.compareTo(a) < 0);
    }

    @Test
    void rejectsNegativeMassAndUnderflowSubtractionAndOverflow() {
        assertThrows(IllegalArgumentException.class, () -> Mass.ofGrams(-1L));
        assertThrows(IllegalArgumentException.class, () -> Mass.ofKilograms(-1L));
        assertThrows(IllegalArgumentException.class, () -> Mass.ofTonnes(-1L));
        IllegalArgumentException subEx = assertThrows(
                IllegalArgumentException.class, () -> Mass.ofGrams(100L).minus(Mass.ofGrams(101L)));
        assertEquals("cannot subtract larger mass from smaller mass", subEx.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Mass.ofGrams(100L).times(-1L));
        assertThrows(
                ArithmeticException.class, () -> Mass.ofGrams(Long.MAX_VALUE).plus(Mass.ofGrams(1L)));
        assertThrows(
                ArithmeticException.class, () -> Mass.ofGrams(Long.MAX_VALUE).times(2L));
    }

    @Test
    void convertsPackagingUnitsAndFormatsExactEuclideanRemainderPerAdr008() {
        PackagingUnit sack30 = PackagingUnit.sack(30);
        PackagingUnit bag500 = PackagingUnit.bigBag(500);
        PackagingUnit bulk = PackagingUnit.bulkTonne();

        assertEquals(Mass.ofKilograms(360L), sack30.massForUnits(12L));
        assertEquals(Mass.ofKilograms(1_000L), bag500.massForUnits(2L));
        assertEquals(Mass.ofTonnes(3L), bulk.massForUnits(3L));

        assertEquals("saco", PackagingType.SACK.singularLabel());
        assertEquals("sacos", PackagingType.SACK.pluralLabel());
        assertEquals(
                "12 sacos e 12 kg",
                FormattedStock.from(Mass.ofKilograms(372L), sack30).formatPtBr());
        assertEquals(
                "1 saco", FormattedStock.from(Mass.ofKilograms(30L), sack30).formatPtBr());
        assertEquals("0 sacos", FormattedStock.from(Mass.ZERO, sack30).formatPtBr());
        assertEquals("12 kg", FormattedStock.from(Mass.ofKilograms(12L), sack30).formatPtBr());
        assertEquals("500 g", FormattedStock.from(Mass.ofGrams(500L), sack30).formatPtBr());
        assertEquals("999 g", FormattedStock.from(Mass.ofGrams(999L), sack30).formatPtBr());
        assertEquals("1 kg", FormattedStock.from(Mass.ofGrams(1_000L), sack30).formatPtBr());
        assertEquals(
                "1 saco e 12,5 kg",
                FormattedStock.from(Mass.ofGrams(42_500L), sack30).formatPtBr());
        assertEquals(
                "1 saco e 12,1 kg",
                FormattedStock.from(Mass.ofGrams(42_100L), sack30).formatPtBr());
        assertEquals(
                "1 saco e 12,05 kg",
                FormattedStock.from(Mass.ofGrams(42_050L), sack30).formatPtBr());
        assertEquals(
                "1 big bag e 25 kg",
                FormattedStock.from(Mass.ofKilograms(525L), bag500).formatPtBr());
        assertEquals(
                "2 toneladas e 100 kg",
                FormattedStock.from(Mass.ofKilograms(2_100L), bulk).formatPtBr());

        FormattedStock split = FormattedStock.from(Mass.ofGrams(42_505L), sack30);
        assertEquals(1L, split.wholeUnits());
        assertEquals(12_505L, split.remainderGrams());
        assertEquals(12L, split.remainderWholeKilograms());
        assertEquals(505L, split.remainderSubKilogramGrams());
        assertEquals("1 saco e 12,505 kg", split.formatPtBr());
    }

    @Test
    void validatesPackagingAndFormattedStockInvariants() {
        PackagingUnit sack30 = PackagingUnit.sack(30);
        assertThrows(IllegalArgumentException.class, () -> PackagingUnit.sack(0));
        assertThrows(IllegalArgumentException.class, () -> PackagingUnit.bigBag(0));
        assertThrows(IllegalArgumentException.class, () -> new PackagingUnit(" ", PackagingType.SACK, 30_000L));
        assertThrows(IllegalArgumentException.class, () -> new PackagingUnit("saco", PackagingType.SACK, 0L));
        assertThrows(IllegalArgumentException.class, () -> new FormattedStock(0L, 30_000L, sack30));
        assertThrows(IllegalArgumentException.class, () -> new FormattedStock(-1L, 0L, sack30));
        assertThrows(IllegalArgumentException.class, () -> sack30.massForUnits(-1L));
    }
}
