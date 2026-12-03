package com.tratocerto.app.persistence;

import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.MatterBasis;
import com.tratocerto.domain.MetricSource;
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

/** Versão imutável e append-only de perfil de consumo por peso vivo (loja ou sobrescrita no cliente). */
@Entity
@Table(name = "consumption_metric_profiles")
public class ConsumptionMetricProfileEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "profile_id", nullable = false, length = 64)
    private String profileId;

    @Column(name = "version", nullable = false)
    private int version;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 20)
    private MetricScopeType scopeType;

    @Column(name = "product_id", nullable = false, length = 64)
    private String productId;

    @Column(name = "stock_account_id", length = 64)
    private String stockAccountId;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "author", nullable = false, length = 20)
    private EventAuthor author;

    @Enumerated(EnumType.STRING)
    @Column(name = "metric_source", nullable = false, length = 32)
    private MetricSource metricSource;

    @Column(name = "rule_description", nullable = false, length = 240)
    private String ruleDescription;

    @Column(name = "ad_libitum", nullable = false)
    private boolean adLibitum;

    @Enumerated(EnumType.STRING)
    @Column(name = "matter_basis", nullable = false, length = 20)
    private MatterBasis matterBasis;

    @Column(name = "default_daily_weight_gain_grams", nullable = false)
    private long defaultDailyWeightGainGrams;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected ConsumptionMetricProfileEntity() {}

    /** Constrói versão append-only de perfil de consumo. */
    public ConsumptionMetricProfileEntity(
            String profileId,
            int version,
            MetricScopeType scopeType,
            String productId,
            String stockAccountId,
            LocalDate effectiveDate,
            EventAuthor author,
            MetricSource metricSource,
            String ruleDescription,
            boolean adLibitum,
            MatterBasis matterBasis,
            long defaultDailyWeightGainGrams,
            Instant recordedAt) {
        this.profileId = Objects.requireNonNull(profileId, "profileId");
        this.version = version;
        this.scopeType = Objects.requireNonNull(scopeType, "scopeType");
        this.productId = Objects.requireNonNull(productId, "productId");
        this.stockAccountId = stockAccountId;
        this.effectiveDate = Objects.requireNonNull(effectiveDate, "effectiveDate");
        this.author = Objects.requireNonNull(author, "author");
        this.metricSource = Objects.requireNonNull(metricSource, "metricSource");
        this.ruleDescription = Objects.requireNonNull(ruleDescription, "ruleDescription");
        this.adLibitum = adLibitum;
        this.matterBasis = Objects.requireNonNull(matterBasis, "matterBasis");
        this.defaultDailyWeightGainGrams = defaultDailyWeightGainGrams;
        this.recordedAt = Objects.requireNonNull(recordedAt, "recordedAt");
    }

    public Long getId() {
        return id;
    }

    public String getProfileId() {
        return profileId;
    }

    public int getVersion() {
        return version;
    }

    public MetricScopeType getScopeType() {
        return scopeType;
    }

    public String getProductId() {
        return productId;
    }

    public String getStockAccountId() {
        return stockAccountId;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public EventAuthor getAuthor() {
        return author;
    }

    public MetricSource getMetricSource() {
        return metricSource;
    }

    public String getRuleDescription() {
        return ruleDescription;
    }

    public boolean isAdLibitum() {
        return adLibitum;
    }

    public MatterBasis getMatterBasis() {
        return matterBasis;
    }

    public long getDefaultDailyWeightGainGrams() {
        return defaultDailyWeightGainGrams;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
