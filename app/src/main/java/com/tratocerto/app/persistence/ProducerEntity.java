package com.tratocerto.app.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.Objects;
import org.springframework.data.domain.Persistable;

/** Produtor rural cadastrado sem exposição desnecessária de PII. */
@Entity
@Table(name = "producers")
public class ProducerEntity implements Persistable<String> {

    @Id
    @Column(name = "id", nullable = false, length = 64)
    private String id;

    @Column(name = "operational_label", nullable = false, length = 120)
    private String operationalLabel;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Transient
    private boolean isNew = true;

    protected ProducerEntity() {}

    /** Cria registro de produtor. */
    public ProducerEntity(String id, String operationalLabel, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.operationalLabel = Objects.requireNonNull(operationalLabel, "operationalLabel");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    @Override
    public String getId() {
        return id;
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

    public String getOperationalLabel() {
        return operationalLabel;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
