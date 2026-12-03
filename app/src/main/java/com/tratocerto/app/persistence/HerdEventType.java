package com.tratocerto.app.persistence;

/** Discriminador persistido para os eventos append-only de {@code HerdEvent}. */
public enum HerdEventType {
    LOT_DECLARED,
    ANIMALS_ADDED,
    ANIMALS_REMOVED,
    ANIMALS_TRANSFERRED,
    LOT_STOCK_CHANGED,
    LOT_WEIGHT_UPDATED
}
