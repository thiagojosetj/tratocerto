package com.tratocerto.app.persistence;

import com.tratocerto.domain.EventAuthor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/** Evento append-only de concessão ou revogação de consentimento LGPD pelo produtor. */
@Entity
@Table(name = "lgpd_consent_events")
public class LgpdConsentEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "producer_id", nullable = false, length = 64)
    private String producerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private LgpdConsentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "author", nullable = false, length = 20)
    private EventAuthor author;

    @Column(name = "note", length = 240)
    private String note;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected LgpdConsentEventEntity() {}

    /** Registra decisão imutável de consentimento do produtor. */
    public LgpdConsentEventEntity(
            String producerId, LgpdConsentStatus status, EventAuthor author, String note, Instant recordedAt) {
        this.producerId = Objects.requireNonNull(producerId, "producerId");
        this.status = Objects.requireNonNull(status, "status");
        this.author = Objects.requireNonNull(author, "author");
        if (author != EventAuthor.PRODUCER) {
            throw new IllegalArgumentException("LGPD consent events must be authored by PRODUCER");
        }
        this.note = note;
        this.recordedAt = Objects.requireNonNull(recordedAt, "recordedAt");
    }

    public Long getId() {
        return id;
    }

    public String getProducerId() {
        return producerId;
    }

    public LgpdConsentStatus getStatus() {
        return status;
    }

    public EventAuthor getAuthor() {
        return author;
    }

    public String getNote() {
        return note;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
