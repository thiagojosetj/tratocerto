package com.tratocerto.app.persistence;

import com.tratocerto.domain.InAppAlertCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/** Registro append-only de ciência de um aviso interno no aplicativo por vendedor ou produtor. */
@Entity
@Table(name = "alert_acknowledgements")
public class AlertAcknowledgementEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "stock_account_id", nullable = false, length = 64)
    private String stockAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_role", nullable = false, length = 20)
    private UserRole recipientRole;

    @Column(name = "acknowledged_by_user_id", nullable = false, length = 64)
    private String acknowledgedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_category", nullable = false, length = 32)
    private InAppAlertCategory alertCategory;

    @Column(name = "condition_fingerprint", nullable = false, length = 128)
    private String conditionFingerprint;

    @Column(name = "as_of_date", nullable = false)
    private LocalDate asOfDate;

    @Column(name = "note", length = 240)
    private String note;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected AlertAcknowledgementEntity() {}

    /** Cria registro imutável de ciência para a condição específica de um aviso interno. */
    public AlertAcknowledgementEntity(
            String stockAccountId,
            UserRole recipientRole,
            String acknowledgedByUserId,
            InAppAlertCategory alertCategory,
            String conditionFingerprint,
            LocalDate asOfDate,
            String note,
            Instant recordedAt) {
        this.stockAccountId = Objects.requireNonNull(stockAccountId, "stockAccountId");
        this.recipientRole = Objects.requireNonNull(recipientRole, "recipientRole");
        this.acknowledgedByUserId = Objects.requireNonNull(acknowledgedByUserId, "acknowledgedByUserId");
        this.alertCategory = Objects.requireNonNull(alertCategory, "alertCategory");
        this.conditionFingerprint = Objects.requireNonNull(conditionFingerprint, "conditionFingerprint");
        this.asOfDate = Objects.requireNonNull(asOfDate, "asOfDate");
        this.note = note;
        this.recordedAt = Objects.requireNonNull(recordedAt, "recordedAt");
    }

    public Long getId() {
        return id;
    }

    public String getStockAccountId() {
        return stockAccountId;
    }

    public UserRole getRecipientRole() {
        return recipientRole;
    }

    public String getAcknowledgedByUserId() {
        return acknowledgedByUserId;
    }

    public InAppAlertCategory getAlertCategory() {
        return alertCategory;
    }

    public String getConditionFingerprint() {
        return conditionFingerprint;
    }

    public LocalDate getAsOfDate() {
        return asOfDate;
    }

    public String getNote() {
        return note;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
