package com.ecotrace.optimizer.constraint;

import com.ecotrace.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Ràng buộc của nhà máy cho bộ lập kế hoạch giảm phát thải (D2) — bảng facility_optimizer_constraint. */
@Entity
@Table(name = "facility_optimizer_constraint")
public class FacilityOptimizerConstraint extends AuditableEntity {

    @Column(name = "facility_id", nullable = false, unique = true)
    private UUID facilityId;

    @Column(name = "roof_area_m2", precision = 18, scale = 2)
    private BigDecimal roofAreaM2;

    @Column(name = "budget_vnd", precision = 18, scale = 2)
    private BigDecimal budgetVnd;

    @Column(name = "target_reduction_pct", precision = 5, scale = 2)
    private BigDecimal targetReductionPct;

    @Column(name = "target_year")
    private Integer targetYear;

    @Column
    private String note;

    protected FacilityOptimizerConstraint() {
    }

    public FacilityOptimizerConstraint(UUID facilityId) {
        this.facilityId = facilityId;
    }

    public void update(BigDecimal roofAreaM2, BigDecimal budgetVnd, BigDecimal targetReductionPct, Integer targetYear,
                       String note) {
        this.roofAreaM2 = roofAreaM2;
        this.budgetVnd = budgetVnd;
        this.targetReductionPct = targetReductionPct;
        this.targetYear = targetYear;
        this.note = note;
    }

    public UUID getFacilityId() {
        return facilityId;
    }

    public BigDecimal getRoofAreaM2() {
        return roofAreaM2;
    }

    public BigDecimal getBudgetVnd() {
        return budgetVnd;
    }

    public BigDecimal getTargetReductionPct() {
        return targetReductionPct;
    }

    public Integer getTargetYear() {
        return targetYear;
    }

    public String getNote() {
        return note;
    }
}
