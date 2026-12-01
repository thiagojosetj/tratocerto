package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PreconditionsTest {

    @Test
    void requireNonNullReturnsValueWhenPresentAndRejectsNull() {
        assertEquals("ok", Preconditions.requireNonNull("ok", "field"));

        IllegalArgumentException exception =
                assertThrows(IllegalArgumentException.class, () -> Preconditions.requireNonNull(null, "field"));
        assertEquals("field must not be null", exception.getMessage());
    }

    @Test
    void requireNonBlankReturnsValueWhenValidAndRejectsNullEmptyOrWhitespace() {
        assertEquals("tratocerto", Preconditions.requireNonBlank("tratocerto", "name"));

        IllegalArgumentException nullEx =
                assertThrows(IllegalArgumentException.class, () -> Preconditions.requireNonBlank(null, "name"));
        assertEquals("name must not be blank", nullEx.getMessage());

        IllegalArgumentException emptyEx =
                assertThrows(IllegalArgumentException.class, () -> Preconditions.requireNonBlank("", "name"));
        assertEquals("name must not be blank", emptyEx.getMessage());

        IllegalArgumentException blankEx =
                assertThrows(IllegalArgumentException.class, () -> Preconditions.requireNonBlank("   \t\n ", "name"));
        assertEquals("name must not be blank", blankEx.getMessage());
    }

    @Test
    void requirePositiveAcceptsOneAndRejectsZeroAndNegative() {
        assertEquals(1L, Preconditions.requirePositive(1L, "grams"));
        assertEquals(42L, Preconditions.requirePositive(42L, "grams"));

        IllegalArgumentException zeroEx =
                assertThrows(IllegalArgumentException.class, () -> Preconditions.requirePositive(0L, "grams"));
        assertEquals("grams must be positive", zeroEx.getMessage());

        IllegalArgumentException negativeEx =
                assertThrows(IllegalArgumentException.class, () -> Preconditions.requirePositive(-1L, "grams"));
        assertEquals("grams must be positive", negativeEx.getMessage());
    }

    @Test
    void requireNonNegativeAcceptsZeroAndPositiveAndRejectsNegative() {
        assertEquals(0L, Preconditions.requireNonNegative(0L, "offset"));
        assertEquals(10L, Preconditions.requireNonNegative(10L, "offset"));

        IllegalArgumentException negativeEx =
                assertThrows(IllegalArgumentException.class, () -> Preconditions.requireNonNegative(-1L, "offset"));
        assertEquals("offset must not be negative", negativeEx.getMessage());
    }
}
