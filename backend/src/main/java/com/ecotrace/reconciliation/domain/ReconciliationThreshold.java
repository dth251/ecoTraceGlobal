package com.ecotrace.reconciliation.domain;

import com.ecotrace.common.domain.CreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** Ngưỡng kiểm tra theo ngành (B2) — bảng reconciliation_threshold; industry_code = DEFAULT là mặc định chung. */
@Entity
@Table(name = "reconciliation_threshold")
public class ReconciliationThreshold extends CreatedEntity {

    public static final String DEFAULT_INDUSTRY = "DEFAULT";

    @Column(name = "industry_code", nullable = false, length = 32)
    private String industryCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "threshold_key", nullable = false, length = 48)
    private ThresholdKey key;

    @Column(nullable = false, precision = 18, scale = 6)
    private BigDecimal value;

    @Column
    private String note;

    protected ReconciliationThreshold() {
    }

    public String getIndustryCode() {
        return industryCode;
    }

    public ThresholdKey getKey() {
        return key;
    }

    public BigDecimal getValue() {
        return value;
    }

    public String getNote() {
        return note;
    }
}
