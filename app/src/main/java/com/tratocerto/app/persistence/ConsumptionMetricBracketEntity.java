package com.tratocerto.app.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/** Faixa de peso append-only associada a uma versão de {@link ConsumptionMetricProfileEntity}. */
@Entity
@Table(name = "consumption_metric_brackets")
public class ConsumptionMetricBracketEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "metric_profile_row_id", nullable = false)
    private long metricProfileRowId;

    @Column(name = "bracket_order", nullable = false)
    private int bracketOrder;

    @Column(name = "min_weight_grams", nullable = false)
    private long minWeightGrams;

    @Column(name = "max_weight_exclusive_grams")
    private Long maxWeightExclusiveGrams;

    @Enumerated(EnumType.STRING)
    @Column(name = "waters_formula_type", nullable = false, length = 24)
    private FormulaType watersFormulaType;

    @Column(name = "waters_min_value", nullable = false)
    private long watersMinValue;

    @Column(name = "waters_max_value", nullable = false)
    private long watersMaxValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "dry_formula_type", nullable = false, length = 24)
    private FormulaType dryFormulaType;

    @Column(name = "dry_min_value", nullable = false)
    private long dryMinValue;

    @Column(name = "dry_max_value", nullable = false)
    private long dryMaxValue;

    protected ConsumptionMetricBracketEntity() {}

    /** Constrói faixa de peso imutável vinculada a uma versão persistida de métrica. */
    public ConsumptionMetricBracketEntity(
            long metricProfileRowId,
            int bracketOrder,
            long minWeightGrams,
            Long maxWeightExclusiveGrams,
            FormulaType watersFormulaType,
            long watersMinValue,
            long watersMaxValue,
            FormulaType dryFormulaType,
            long dryMinValue,
            long dryMaxValue) {
        this.metricProfileRowId = metricProfileRowId;
        this.bracketOrder = bracketOrder;
        this.minWeightGrams = minWeightGrams;
        this.maxWeightExclusiveGrams = maxWeightExclusiveGrams;
        this.watersFormulaType = Objects.requireNonNull(watersFormulaType, "watersFormulaType");
        this.watersMinValue = watersMinValue;
        this.watersMaxValue = watersMaxValue;
        this.dryFormulaType = Objects.requireNonNull(dryFormulaType, "dryFormulaType");
        this.dryMinValue = dryMinValue;
        this.dryMaxValue = dryMaxValue;
    }

    public Long getId() {
        return id;
    }

    public long getMetricProfileRowId() {
        return metricProfileRowId;
    }

    public int getBracketOrder() {
        return bracketOrder;
    }

    public long getMinWeightGrams() {
        return minWeightGrams;
    }

    public Long getMaxWeightExclusiveGrams() {
        return maxWeightExclusiveGrams;
    }

    public FormulaType getWatersFormulaType() {
        return watersFormulaType;
    }

    public long getWatersMinValue() {
        return watersMinValue;
    }

    public long getWatersMaxValue() {
        return watersMaxValue;
    }

    public FormulaType getDryFormulaType() {
        return dryFormulaType;
    }

    public long getDryMinValue() {
        return dryMinValue;
    }

    public long getDryMaxValue() {
        return dryMaxValue;
    }
}
