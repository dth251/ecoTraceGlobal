package com.ecotrace.reconciliation.domain;

import com.ecotrace.common.domain.CreatedEntity;
import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.domain.NormMetric;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** Định mức mặc định của ngành (B2) — bảng industry_norm. */
@Entity
@Table(name = "industry_norm")
public class IndustryNorm extends CreatedEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "industry_code", nullable = false, length = 32)
    private Industry industry;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 48)
    private NormMetric metric;

    @Column(name = "min_value", nullable = false, precision = 18, scale = 6)
    private BigDecimal minValue;

    @Column(name = "typical_value", nullable = false, precision = 18, scale = 6)
    private BigDecimal typicalValue;

    @Column(name = "max_value", nullable = false, precision = 18, scale = 6)
    private BigDecimal maxValue;

    @Column(nullable = false)
    private String source;

    @Column(name = "is_assumption", nullable = false)
    private boolean assumption = true;

    protected IndustryNorm() {
    }

    public Industry getIndustry() {
        return industry;
    }

    public NormMetric getMetric() {
        return metric;
    }

    public BigDecimal getMinValue() {
        return minValue;
    }

    public BigDecimal getTypicalValue() {
        return typicalValue;
    }

    public BigDecimal getMaxValue() {
        return maxValue;
    }

    public String getSource() {
        return source;
    }

    public boolean isAssumption() {
        return assumption;
    }
}
