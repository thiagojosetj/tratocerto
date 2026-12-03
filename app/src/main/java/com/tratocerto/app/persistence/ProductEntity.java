package com.tratocerto.app.persistence;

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
import java.util.Objects;
import org.springframework.data.domain.Persistable;

/** Produto comercial de suplemento ou ração com unidade comercial de embalagem. */
@Entity
@Table(name = "products")
public class ProductEntity implements Persistable<String> {

    @Id
    @Column(name = "id", nullable = false, length = 64)
    private String id;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "packaging_label", nullable = false, length = 80)
    private String packagingLabel;

    @Enumerated(EnumType.STRING)
    @Column(name = "packaging_type", nullable = false, length = 20)
    private PackagingType packagingType;

    @Column(name = "packaging_unit_grams", nullable = false)
    private long packagingUnitGrams;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Transient
    private boolean isNew = true;

    protected ProductEntity() {}

    /** Cria cadastro de produto. */
    public ProductEntity(
            String id,
            String name,
            String packagingLabel,
            PackagingType packagingType,
            long packagingUnitGrams,
            Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name");
        this.packagingLabel = Objects.requireNonNull(packagingLabel, "packagingLabel");
        this.packagingType = Objects.requireNonNull(packagingType, "packagingType");
        this.packagingUnitGrams = packagingUnitGrams;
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

    public String getName() {
        return name;
    }

    public String getPackagingLabel() {
        return packagingLabel;
    }

    public PackagingType getPackagingType() {
        return packagingType;
    }

    public long getPackagingUnitGrams() {
        return packagingUnitGrams;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
