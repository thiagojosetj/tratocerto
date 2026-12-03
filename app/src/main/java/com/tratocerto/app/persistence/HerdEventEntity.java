package com.tratocerto.app.persistence;

import com.tratocerto.domain.EventAuthor;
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

/** Registro append-only de eventos de rebanho por produtor. */
@Entity
@Table(name = "herd_events")
public class HerdEventEntity implements Persistable<String> {

    @Id
    @Column(name = "event_id", nullable = false, length = 64)
    private String eventId;

    @Column(name = "producer_id", nullable = false, length = 64)
    private String producerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 32)
    private HerdEventType eventType;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Column(name = "lot_id", nullable = false, length = 64)
    private String lotId;

    @Column(name = "target_lot_id", length = 64)
    private String targetLotId;

    @Column(name = "stock_account_id", length = 64)
    private String stockAccountId;

    @Column(name = "head_count")
    private Integer headCount;

    @Column(name = "average_weight_grams")
    private Long averageWeightGrams;

    @Column(name = "daily_weight_gain_grams")
    private Long dailyWeightGainGrams;

    @Column(name = "reason", length = 160)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "author", nullable = false, length = 20)
    private EventAuthor author;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Transient
    private boolean isNew = true;

    protected HerdEventEntity() {}

    /** Constrói registro imutável de evento de rebanho. */
    public HerdEventEntity(
            String eventId,
            String producerId,
            HerdEventType eventType,
            LocalDate effectiveDate,
            String lotId,
            String targetLotId,
            String stockAccountId,
            Integer headCount,
            Long averageWeightGrams,
            Long dailyWeightGainGrams,
            String reason,
            EventAuthor author,
            Instant recordedAt) {
        this.eventId = Objects.requireNonNull(eventId, "eventId");
        this.producerId = Objects.requireNonNull(producerId, "producerId");
        this.eventType = Objects.requireNonNull(eventType, "eventType");
        this.effectiveDate = Objects.requireNonNull(effectiveDate, "effectiveDate");
        this.lotId = Objects.requireNonNull(lotId, "lotId");
        this.targetLotId = targetLotId;
        this.stockAccountId = stockAccountId;
        this.headCount = headCount;
        this.averageWeightGrams = averageWeightGrams;
        this.dailyWeightGainGrams = dailyWeightGainGrams;
        this.reason = reason;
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

    public String getProducerId() {
        return producerId;
    }

    public HerdEventType getEventType() {
        return eventType;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public String getLotId() {
        return lotId;
    }

    public String getTargetLotId() {
        return targetLotId;
    }

    public String getStockAccountId() {
        return stockAccountId;
    }

    public Integer getHeadCount() {
        return headCount;
    }

    public Long getAverageWeightGrams() {
        return averageWeightGrams;
    }

    public Long getDailyWeightGainGrams() {
        return dailyWeightGainGrams;
    }

    public String getReason() {
        return reason;
    }

    public EventAuthor getAuthor() {
        return author;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
