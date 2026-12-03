package com.tratocerto.app.persistence;

/** Discriminador persistido para os eventos append-only de {@code StockEvent}. */
public enum StockEventType {
    PURCHASE_ORDERED,
    STOCK_DELIVERED,
    PHYSICAL_INVENTORY_CHECK
}
