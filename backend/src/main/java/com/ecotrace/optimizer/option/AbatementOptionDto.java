package com.ecotrace.optimizer.option;

import com.ecotrace.activity.domain.ActivityCategory;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Giải pháp giảm phát thải kèm hai chỉ số tính sẵn cho bộ giải MILP (D3) và đường cong MACC (D4):
 * <ul>
 *   <li>{@code simplePaybackYears} = chi phí đầu tư ÷ tiền tiết kiệm mỗi năm (null nếu không tiết kiệm được tiền).</li>
 *   <li>{@code costPerTonneCo2eVnd} = (chi phí đầu tư chia đều theo tuổi thọ − tiền tiết kiệm mỗi năm) ÷ tấn CO2e giảm mỗi năm;
 *       số âm nghĩa là vừa giảm phát thải vừa có lãi. Chưa chiết khấu dòng tiền.</li>
 * </ul>
 */
public record AbatementOptionDto(
        String code,
        String nameVi,
        String nameEn,
        String unit,
        ActivityCategory affectedCategory,
        BigDecimal capexPerUnitVnd,
        BigDecimal annualSavingPerUnitVnd,
        BigDecimal annualCo2eReductionKgPerUnit,
        int lifetimeYears,
        BigDecimal maxUnits,
        AbatementOption.ConstraintType constraintType,
        BigDecimal constraintPerUnit,
        BigDecimal simplePaybackYears,
        BigDecimal costPerTonneCo2eVnd,
        String assumptions,
        String source,
        boolean assumption) {

    public static AbatementOptionDto from(AbatementOption o) {
        BigDecimal saving = o.getAnnualSavingPerUnitVnd();
        BigDecimal payback = saving.signum() > 0
                ? o.getCapexPerUnitVnd().divide(saving, 2, RoundingMode.HALF_UP) : null;
        BigDecimal tonnes = o.getAnnualCo2eReductionKgPerUnit().divide(BigDecimal.valueOf(1000), MathContext.DECIMAL64);
        BigDecimal annualCapex = o.getCapexPerUnitVnd().divide(BigDecimal.valueOf(o.getLifetimeYears()), MathContext.DECIMAL64);
        BigDecimal costPerTonne = tonnes.signum() > 0
                ? annualCapex.subtract(saving).divide(tonnes, 0, RoundingMode.HALF_UP) : null;
        return new AbatementOptionDto(o.getCode(), o.getNameVi(), o.getNameEn(), o.getUnit(), o.getAffectedCategory(),
                o.getCapexPerUnitVnd(), saving, o.getAnnualCo2eReductionKgPerUnit(), o.getLifetimeYears(), o.getMaxUnits(),
                o.getConstraintType(), o.getConstraintPerUnit(), payback, costPerTonne, o.getAssumptions(), o.getSource(),
                o.isAssumption());
    }
}
