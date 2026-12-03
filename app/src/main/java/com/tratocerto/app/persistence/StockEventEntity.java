package com.tratocerto.app.persistence;

import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.PackagingType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.data.domain.Persistable;

/** Registro append-only de compra, entrega ou conferência física de estoque. */
@Entity
@Table(name = "stock_events")
public class StockEventEntity implements Persistable<String> {

    @Id
    @Column(name = "event_id", nullable = false, length = 64)
    private String eventId;

    @Column(name = "stock_account_id", nullable = false, length = 64)
    private String stockAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 32)
    private StockEventType eventType;

    @Column(name = "event_date", nullable = false)
    private LocalDate eventDate;

    @Column(name = "expected_delivery_date")
    private LocalDate expectedDeliveryDate;

    @Column(name = "mass_grams", nullable = false)
    private long massGrams;

    @Column(name = "packaging_label", length = 80)
    private String packagingLabel;

    @Enumerated(EnumType.STRING)
    @Column(name = "packaging_type", length = 20)
    private PackagingType packagingType;

    @Column(name = "packaging_unit_grams")
    private Long packagingUnitGrams;

    @Enumerated(EnumType.STRING)
    @Column(name = "author", nullable = false, length = 20)
    private EventAuthor author;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Transient
    private boolean isNew = true;

    protected StockEventEntity() {}

    /** Constrói registro imutável de evento de estoque. */
    public StockEventEntity(
            String eventId,
            String stockAccountId,
            StockEventType eventType,
            LocalDate eventDate,
            LocalDate expectedDeliveryDate,
            long massGrams,
            String packagingLabel,
            PackagingType packagingType,
            Long packagingUnitGrams,
            EventAuthor author,
            Instant recordedAt) {
        this.eventId = Objects.requireNonNull(eventId, "eventId");
        this.stockAccountId = Objects.requireNonNull(stockAccountId, "stockAccountId");
        this.eventType = Objects.requireNonNull(eventType, "eventType");
        this.eventDate = Objects.requireNonNull(eventDate, "eventDate");
        this.expectedDeliveryDate = expectedDeliveryDate;
        this.massGrams = massGrams;
        this.packagingLabel = packagingLabel;
        this.packagingType = packagingType;
        this.packagingUnitGrams = packagingUnitGrams;
        this.author = Objects.requireNonNull(author, "author");
        this.recordedAt = Objects.requireNonNull(recordedAt, "recordedAt");
    }

    @Override
    public String getId() {
        return eventId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    public String getEventId() {
        return eventId;
    }

    public String getStockAccountId() {
        return stockAccountId;
    }

    public StockEventType getEventType() {
        return eventType;
    }

    public LocalDate getEventDate() {
        return eventDate;
    }

    public LocalDate getExpectedDeliveryDate() {
        return expectedDeliveryDate;
    }

    public long getMassGrams() {
        return massGrams;
    }

    public String getPackagingLabel() {
        return packagingLabel;
    }

    public PackagingType getPackagingType() {
        return packagingType;
    }

    public Long getPackagingUnitGrams() {
        return packagingUnitGrams;
    }

    public EventAuthor getAuthor() {
        return author;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
