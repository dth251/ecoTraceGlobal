package com.ecotrace.optimizer.constraint;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/** DTO ràng buộc nhà máy cho bộ lập kế hoạch (D2). Trường null nghĩa là chưa khai báo (bộ giải bỏ qua ràng buộc đó). */
public final class OptimizerConstraintDtos {

    private OptimizerConstraintDtos() {
    }

    public record OptimizerConstraintDto(UUID facilityId, BigDecimal roofAreaM2, BigDecimal budgetVnd,
                                         BigDecimal targetReductionPct, Integer targetYear, String note) {
        public static OptimizerConstraintDto from(FacilityOptimizerConstraint c) {
            return new OptimizerConstraintDto(c.getFacilityId(), c.getRoofAreaM2(), c.getBudgetVnd(),
                    c.getTargetReductionPct(), c.getTargetYear(), c.getNote());
        }

        public static OptimizerConstraintDto empty(UUID facilityId) {
            return new OptimizerConstraintDto(facilityId, null, null, null, null, null);
        }
    }

    public record UpdateOptimizerConstraintRequest(
            @DecimalMin("0") BigDecimal roofAreaM2,
            @DecimalMin("0") BigDecimal budgetVnd,
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("100") BigDecimal targetReductionPct,
            @Min(2025) @Max(2100) Integer targetYear,
            @Size(max = 1000) String note) {
    }
}
