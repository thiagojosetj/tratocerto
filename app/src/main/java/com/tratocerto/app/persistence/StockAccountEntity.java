package com.tratocerto.app.persistence;

import com.tratocerto.domain.ReorderPolicy;
import com.tratocerto.domain.SeasonCalendar;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.time.MonthDay;
import java.util.Objects;
import org.springframework.data.domain.Persistable;

/** Conta independente de estoque por produtor, produto e cocho com política de reposição e calendário sazonal. */
@Entity
@Table(name = "stock_accounts")
public class StockAccountEntity implements Persistable<String> {

    @Id
    @Column(name = "id", nullable = false, length = 64)
    private String id;

    @Column(name = "producer_id", nullable = false, length = 64)
    private String producerId;

    @Column(name = "product_id", nullable = false, length = 64)
    private String productId;

    @Column(name = "trough_id", nullable = false, length = 64)
    private String troughId;

    @Column(name = "delivery_lead_time_days", nullable = false)
    private int deliveryLeadTimeDays;

    @Column(name = "safety_buffer_days", nullable = false)
    private int safetyBufferDays;

    @Column(name = "dry_season_start_month", nullable = false)
    private int drySeasonStartMonth;

    @Column(name = "dry_season_start_day", nullable = false)
    private int drySeasonStartDay;

    @Column(name = "waters_season_start_month", nullable = false)
    private int watersSeasonStartMonth;

    @Column(name = "waters_season_start_day", nullable = false)
    private int watersSeasonStartDay;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Transient
    private boolean isNew = true;

    protected StockAccountEntity() {}

    /** Cria conta independente de estoque validando política de reposição e marcos sazonais no domínio. */
    public StockAccountEntity(
            String id,
            String producerId,
            String productId,
            String troughId,
            int deliveryLeadTimeDays,
            int safetyBufferDays,
            int drySeasonStartMonth,
            int drySeasonStartDay,
            int watersSeasonStartMonth,
            int watersSeasonStartDay,
            Instant createdAt) {
        new ReorderPolicy(deliveryLeadTimeDays, safetyBufferDays);
        new SeasonCalendar(
                MonthDay.of(drySeasonStartMonth, drySeasonStartDay),
                MonthDay.of(watersSeasonStartMonth, watersSeasonStartDay));
        this.id = Objects.requireNonNull(id, "id");
        this.producerId = Objects.requireNonNull(producerId, "producerId");
        this.productId = Objects.requireNonNull(productId, "productId");
        this.troughId = Objects.requireNonNull(troughId, "troughId");
        this.deliveryLeadTimeDays = deliveryLeadTimeDays;
        this.safetyBufferDays = safetyBufferDays;
        this.drySeasonStartMonth = drySeasonStartMonth;
        this.drySeasonStartDay = drySeasonStartDay;
        this.watersSeasonStartMonth = watersSeasonStartMonth;
        this.watersSeasonStartDay = watersSeasonStartDay;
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

    public String getProducerId() {
        return producerId;
    }

    public String getProductId() {
        return productId;
    }

    public String getTroughId() {
        return troughId;
    }

    public int getDeliveryLeadTimeDays() {
        return deliveryLeadTimeDays;
    }

    public int getSafetyBufferDays() {
        return safetyBufferDays;
    }

    public int getDrySeasonStartMonth() {
        return drySeasonStartMonth;
    }

    public int getDrySeasonStartDay() {
        return drySeasonStartDay;
    }

    public int getWatersSeasonStartMonth() {
        return watersSeasonStartMonth;
    }

    public int getWatersSeasonStartDay() {
        return watersSeasonStartDay;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
