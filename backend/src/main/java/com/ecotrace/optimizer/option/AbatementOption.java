package com.ecotrace.optimizer.option;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** Một giải pháp giảm phát thải và số liệu kinh tế trên mỗi đơn vị đầu tư (D1) — bảng abatement_option. */
@Entity
@Table(name = "abatement_option")
public class AbatementOption extends AuditableEntity {

    /** Ràng buộc vật lý giới hạn số đơn vị có thể đầu tư. */
    public enum ConstraintType { ROOF_AREA_M2 }

    @Column(nullable = false, length = 48, unique = true)
    private String code;

    @Column(name = "name_vi", nullable = false)
    private String nameVi;

    @Column(name = "name_en", nullable = false)
    private String nameEn;

    @Column(nullable = false, length = 32)
    private String unit;

    @Enumerated(EnumType.STRING)
    @Column(name = "affected_category", nullable = false, length = 32)
    private ActivityCategory affectedCategory;

    @Column(name = "capex_per_unit_vnd", nullable = false, precision = 18, scale = 2)
    private BigDecimal capexPerUnitVnd;

    @Column(name = "annual_saving_per_unit_vnd", nullable = false, precision = 18, scale = 2)
    private BigDecimal annualSavingPerUnitVnd;

    @Column(name = "annual_co2e_reduction_kg_per_unit", nullable = false, precision = 18, scale = 4)
    private BigDecimal annualCo2eReductionKgPerUnit;

    @Column(name = "lifetime_years", nullable = false)
    private int lifetimeYears;

    @Column(name = "max_units", precision = 18, scale = 4)
    private BigDecimal maxUnits;

    @Enumerated(EnumType.STRING)
    @Column(name = "constraint_type", length = 32)
    private ConstraintType constraintType;

    @Column(name = "constraint_per_unit", precision = 18, scale = 4)
    private BigDecimal constraintPerUnit;

    @Column(nullable = false)
    private String assumptions;

    @Column(nullable = false)
    private String source;

    @Column(name = "is_assumption", nullable = false)
    private boolean assumption = true;

    protected AbatementOption() {
    }

    public String getCode() {
        return code;
    }

    public String getNameVi() {
        return nameVi;
    }

    public String getNameEn() {
        return nameEn;
    }

    public String getUnit() {
        return unit;
    }

    public ActivityCategory getAffectedCategory() {
        return affectedCategory;
    }

    public BigDecimal getCapexPerUnitVnd() {
        return capexPerUnitVnd;
    }

    public BigDecimal getAnnualSavingPerUnitVnd() {
        return annualSavingPerUnitVnd;
    }

    public BigDecimal getAnnualCo2eReductionKgPerUnit() {
        return annualCo2eReductionKgPerUnit;
    }

    public int getLifetimeYears() {
        return lifetimeYears;
    }

    public BigDecimal getMaxUnits() {
        return maxUnits;
    }

    public ConstraintType getConstraintType() {
        return constraintType;
    }

    public BigDecimal getConstraintPerUnit() {
        return constraintPerUnit;
    }

    public String getAssumptions() {
        return assumptions;
    }

    public String getSource() {
        return source;
    }

    public boolean isAssumption() {
        return assumption;
    }
}
